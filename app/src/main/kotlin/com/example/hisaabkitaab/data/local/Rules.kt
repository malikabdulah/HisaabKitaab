package com.example.hisaabkitaab.data.local

import androidx.room.*
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable
import java.text.Normalizer

/**
 * Remembers a choice. All conditions that are set must hold; each action that is set is only a suggestion.
 * [merchant] holds normalized text. A rule needs a merchant or an account hint, so it can never match everything.
 */
@Entity(tableName = "rule")
@Serializable
data class RuleEntity(
    @PrimaryKey val id: String, val merchant: String? = null, val prefix: Boolean = false, val income: Boolean? = null,
    val minMinor: Long? = null, val maxMinor: Long? = null, val accountHint: String? = null, val source: String? = null,
    val categoryId: String? = null, val accountId: String? = null, val fundId: String? = null, val title: String? = null,
    val enabled: Boolean = true, val createdAt: Long,
) {
    val isUsable get() = (!merchant.isNullOrBlank() || !accountHint.isNullOrBlank()) && listOf(categoryId, accountId, fundId, title).any { it != null }
}

data class RuleInput(val merchant: String?, val income: Boolean?, val amountMinor: Long? = null, val accountHint: String? = null, val source: String? = null)
enum class RuleField { CATEGORY, ACCOUNT, FUND, TITLE }
/** [by] names the rule behind each value. [conflicts] lists fields left blank because equally specific rules disagree. */
data class RuleSuggestion(val values: Map<RuleField, String> = emptyMap(), val by: Map<RuleField, RuleEntity> = emptyMap(), val conflicts: Set<RuleField> = emptySet()) {
    operator fun get(f: RuleField) = values[f]
}

object RuleEngine {
    /** Lower case, punctuation as spaces, and number-only words dropped, so "CAFE-XYZ #1234" equals "cafe xyz". */
    fun normalize(text: String): String = Normalizer.normalize(text.take(200), Normalizer.Form.NFKC).lowercase()
        .map { if (it.isLetterOrDigit()) it else ' ' }.joinToString("").split(' ').filter { w -> w.isNotEmpty() && !w.all(Char::isDigit) }.joinToString(" ")

    fun matches(r: RuleEntity, i: RuleInput): Boolean {
        if (!r.enabled || !r.isUsable) return false
        if (r.income != null && r.income != i.income) return false
        if (r.minMinor != null && (i.amountMinor == null || i.amountMinor < r.minMinor)) return false
        if (r.maxMinor != null && (i.amountMinor == null || i.amountMinor > r.maxMinor)) return false
        if (r.accountHint != null && r.accountHint != i.accountHint) return false
        if (r.source != null && r.source != i.source) return false
        if (r.merchant == null) return true
        val m = normalize(i.merchant ?: return false)
        // A prefix must end at a word, so "car" never matches "careem".
        return m == r.merchant || r.prefix && m.startsWith(r.merchant + " ")
    }

    /** Whole-name rules beat prefixes, longer prefixes beat shorter, then rules with more conditions win. */
    private val specificity = compareBy<RuleEntity>({ it.merchant != null }, { it.merchant != null && !it.prefix }, { it.merchant?.length ?: 0 },
        { r -> listOf(r.minMinor, r.maxMinor, r.accountHint, r.source).count { it != null } }, { it.income != null })

    fun suggest(rules: List<RuleEntity>, i: RuleInput): RuleSuggestion {
        val hits = rules.filter { matches(it, i) }
        val values = HashMap<RuleField, String>(); val by = HashMap<RuleField, RuleEntity>(); val conflicts = HashSet<RuleField>()
        for (f in RuleField.entries) {
            fun value(r: RuleEntity) = when (f) { RuleField.CATEGORY -> r.categoryId; RuleField.ACCOUNT -> r.accountId; RuleField.FUND -> r.fundId; RuleField.TITLE -> r.title }
            val setting = hits.filter { value(it) != null }
            val best = setting.maxWithOrNull(specificity) ?: continue
            val top = setting.filter { specificity.compare(it, best) == 0 }
            if (top.map(::value).distinct().size > 1) conflicts += f else { values[f] = value(best)!!; by[f] = top.minBy { it.createdAt } }
        }
        return RuleSuggestion(values, by, conflicts)
    }
}

data class RuleTarget(val id: String, val title: String, val income: Boolean, val amountMinor: Long, val epochDay: Long, val categoryId: String, val categoryName: String)

@Dao
interface RuleDao {
    @Upsert suspend fun save(r: RuleEntity)
    @Query("DELETE FROM rule WHERE id = :id") suspend fun delete(id: String)
    @Query("SELECT * FROM rule ORDER BY enabled DESC, merchant, createdAt") fun rules(): Flow<List<RuleEntity>>
    @Query("SELECT * FROM rule") suspend fun all(): List<RuleEntity>
    @Insert suspend fun put(rows: List<RuleEntity>)
    @Query("DELETE FROM rule") suspend fun clear()

    /** Current expenses and income a rule could recategorise. Archived accounts are left alone. */
    @Query("""SELECT e.id, e.title, e.type = 'INCOME' AS income, ABS(p.signedMinor) AS amountMinor, e.epochDay, c.id AS categoryId, c.name AS categoryName
        FROM entry e JOIN posting p ON p.entryId = e.id JOIN category c ON c.id = p.categoryId
        WHERE e.type IN ('EXPENSE','INCOME') AND e.title != '' AND e.reversesId IS NULL AND NOT EXISTS (SELECT 1 FROM entry r WHERE r.reversesId = e.id)
          AND NOT EXISTS (SELECT 1 FROM posting q JOIN account a ON a.id = q.accountId WHERE q.entryId = e.id AND a.archived = 1)
        ORDER BY e.epochDay DESC""")
    suspend fun targets(): List<RuleTarget>
}
