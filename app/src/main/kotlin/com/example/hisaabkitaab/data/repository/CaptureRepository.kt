package com.example.hisaabkitaab.data.repository

import androidx.room.withTransaction
import com.example.hisaabkitaab.data.local.*
import com.example.hisaabkitaab.domain.capture.*
import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneId
import java.util.UUID

sealed interface CaptureResult {
    data class Drafted(val id: String, val balanceOnly: Boolean = false) : CaptureResult
    data object AlreadySeen : CaptureResult
    data class Ignored(val reason: IgnoreReason) : CaptureResult
}

/** [entries] are already recorded, [twin] is another alert for the same payment, [pair] is the other half of a transfer. */
data class DraftMatch(val entries: List<SameEntry> = emptyList(), val twin: CaptureDraftEntity? = null, val pair: CaptureDraftEntity? = null, val usualAccount: String? = null)
private const val HOUR = 3_600_000L

class CaptureRepository(private val db: AppDatabase, private val zone: () -> ZoneId = ZoneId::systemDefault) {
    private val dao = db.capture()
    val pending = dao.pending()

    val balances = dao.balances()

    /** [text] is parsed in memory and then dropped; it is neither stored nor logged. */
    suspend fun ingest(source: String, eventKey: String, text: String, at: Long, channel: Channel = Channel.NOTIFICATION): CaptureResult {
        val o = when (val r = AlertParser.parse(text, at, zone())) {
            is ParseResult.Ignored -> return CaptureResult.Ignored(r.reason)
            is ParseResult.Candidate -> r.observation
            is ParseResult.Balance -> r.observation
        }
        val fingerprint = hash("$source\u001f$eventKey\u001f${AlertParser.normalize(text)}")
        val reference = o.reference?.let { hash("ref\u001f$it") }
        val arrived = Instant.ofEpochMilli(at).atZone(zone())
        val date = o.date ?: arrived.toLocalDate()
        // A time only means something next to the day it belongs to. Without one, an alert that came the same day is close enough.
        val occurred = o.time?.let { date.atTime(it).atZone(zone()).toInstant().toEpochMilli() } ?: at.takeIf { channel != Channel.SHARED && date == arrived.toLocalDate() }
        return db.withTransaction {
            if (dao.seen(fingerprint)) return@withTransaction CaptureResult.AlreadySeen
            val amount = o.amountMinor
            // The same reference, amount and direction from another channel is the same payment. It may still know something new.
            if (reference != null && amount != null && o.direction != null) dao.byReference(reference, amount, o.direction)?.let { old ->
                dao.enrich(old.id, o.merchant, o.accountHint, o.feeMinor, o.balanceMinor, o.balanceType, o.time?.let { occurred }); return@withTransaction CaptureResult.AlreadySeen }
            val day = date.toEpochDay()
            val reasons = if (amount != null && dao.looksDuplicate(amount, reference, at, day)) o.reasons + ReviewReason.POSSIBLE_DUPLICATE else o.reasons
            val id = UUID.randomUUID().toString()
            dao.insert(CaptureDraftEntity(id, fingerprint, reference, source, o.direction, amount, o.feeMinor, o.accountHint, o.merchant,
                reasons.joinToString(",") { it.name }, at, day, DraftStatus.PENDING, AlertParser.VERSION, o.kind, o.balanceMinor, o.balanceType, occurred, channel, template = o.template))
            if (o.kind == AlertKind.BALANCE) dao.replaceBalances(source, o.accountHint, at, id)
            CaptureResult.Drafted(id, o.kind == AlertKind.BALANCE)
        }
    }

    /** What each waiting alert could belong with. Every match is only offered; nothing is joined without the user. */
    suspend fun matches(drafts: List<CaptureDraftEntity>): Map<String, DraftMatch> = drafts.filter { it.kind != AlertKind.BALANCE }.associate { d ->
        val effect = d.amountMinor?.let { if (d.direction == Direction.DEBIT) -it else if (d.direction == Direction.CREDIT) it else null }
        val others = drafts.filter { it.id != d.id && it.amountMinor != null && it.direction != null && d.direction != null }
        // Two channels can be a day and a half apart. In one channel only a quick repeat is suspicious: buying the same thing twice is normal.
        val twin = others.filter { it.amountMinor == d.amountMinor && it.direction == d.direction && (it.accountHint == null || d.accountHint == null || it.accountHint == d.accountHint)
            && !(it.referenceHash != null && d.referenceHash != null) && Math.abs(it.receivedAt - d.receivedAt) < (if (it.source != d.source) 36 * HOUR else HOUR / 6) && (it.receivedAt to it.id).let { (t, i) -> t < d.receivedAt || t == d.receivedAt && i < d.id } }.minByOrNull { Math.abs(it.receivedAt - d.receivedAt) }
        val pair = others.filter { it.direction != d.direction && Math.abs(it.receivedAt - d.receivedAt) < 48 * HOUR && !(it.accountHint != null && it.accountHint == d.accountHint && it.source == d.source) && d.kind != AlertKind.REFUND && it.kind != AlertKind.REFUND
            && (it.amountMinor == d.amountMinor || (if (d.direction == Direction.DEBIT) d else it).let { out -> val into = if (out === d) it else d; out.amountMinor == into.amountMinor!! + (out.feeMinor ?: -1) }) }.minByOrNull { Math.abs(it.receivedAt - d.receivedAt) }
        d.id to DraftMatch(if (effect == null) emptyList() else (dao.sameEntries(effect, d.epochDay) + (d.feeMinor?.let { f -> dao.sameEntries(effect - f, d.epochDay) }.orEmpty())).distinctBy { it.id }, twin, pair, d.accountHint?.let { dao.usualAccount(d.source, it) })
    }

    /** The payment is already in the records, so the alert only points at it. */
    suspend fun link(draftId: String, entryId: String): Boolean = db.withTransaction { db.ledger().entry(entryId)?.takeIf { it.reversesId == null && !db.ledger().isReversed(entryId) }?.let { dao.link(draftId, it.logicalEventId) == 1 } ?: false }
    /** Two alerts about one payment. The one kept takes over anything the other knew. */
    suspend fun merge(draftId: String, into: String): Boolean = db.withTransaction {
        val d = dao.draft(draftId) ?: return@withTransaction false
        if (dao.draft(into)?.status != DraftStatus.PENDING || dao.link(draftId, "draft:$into") != 1) return@withTransaction false
        dao.enrich(into, d.merchant, d.accountHint, d.feeMinor, d.balanceMinor, d.balanceType, d.occurredAt); dao.balanceDone(draftId); true
    }
    suspend fun unlink(draftId: String): Boolean = dao.unlink(draftId) == 1
    suspend fun linkedTo(event: String) = dao.linkedTo(event)
    suspend fun setBalanceAside(d: CaptureDraftEntity) = db.withTransaction { dao.olderBalancesDone(d.source, d.accountHint, d.receivedAt); dao.balanceDone(d.id); if (d.kind == AlertKind.BALANCE) dao.resolve(d.id, DraftStatus.IGNORED) }

    suspend fun ignore(id: String): Boolean = dao.resolve(id, DraftStatus.IGNORED) == 1

    private fun hash(s: String) = MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
}
