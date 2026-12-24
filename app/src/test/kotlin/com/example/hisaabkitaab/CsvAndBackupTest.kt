package com.example.hisaabkitaab

import com.example.hisaabkitaab.core.security.BackupCrypto
import com.example.hisaabkitaab.core.security.BackupException
import com.example.hisaabkitaab.data.importexport.Csv
import com.example.hisaabkitaab.data.importexport.CsvException
import org.junit.Assert.*
import org.junit.Test
import java.io.StringReader

class CsvAndBackupTest {
    private fun read(s: String) = Csv.read(StringReader(s))
    private fun csvFails(r: CsvException.Reason, f: () -> Unit) = assertEquals(r, assertThrows(CsvException::class.java) { f() }.reason)

    @Test fun readsQuotedNotionStyleRows() = assertEquals(
        listOf(listOf("Name", "Amount", "Date"), listOf("Tea, \"special\"", "1,250.00", "a\nb"), listOf("Bus", "50", "")),
        read("\uFEFFName,Amount,Date\r\n\"Tea, \"\"special\"\"\",\"1,250.00\",\"a\nb\"\r\n\r\nBus,50,\r\n"))
    @Test fun detectsDelimiterOutsideQuotes() = assertEquals(listOf("a,b,c", "x"), read("\"a,b,c\";x\n1;2")[0])
    @Test fun keepsIdenticalRows() = assertEquals(3, read("a,b\n1,2\n1,2").size)
    @Test fun rejectsBadFiles() {
        csvFails(CsvException.Reason.UNCLOSED_QUOTE) { read("a,\"b\n1,2") }
        csvFails(CsvException.Reason.EMPTY) { read(" \n ") }
        csvFails(CsvException.Reason.TOO_LARGE) { Csv.read(StringReader("abcdef"), maxChars = 5) }
        csvFails(CsvException.Reason.TOO_MANY_ROWS) { Csv.read(StringReader("a\nb\nc"), maxRows = 2) }
        csvFails(CsvException.Reason.TOO_MANY_COLUMNS) { read("a" + ",".repeat(300)) }
    }
    @Test fun neutralisesFormulas() {
        listOf("=1+1", "+1", "-1", "@x", "  =x").forEach { assertTrue(it, Csv.text(it).startsWith("'")) }
        assertEquals("\"'=HYPERLINK(\"\"x\"\",1)\"", Csv.text("=HYPERLINK(\"x\",1)"))
        assertEquals("Plain", Csv.text("Plain")); assertEquals("-1250.05", Csv.amount(-125005)); assertEquals("0.07", Csv.amount(7))
    }

    private val pass = "fictional passphrase".toCharArray()
    private fun backupFails(r: BackupException.Reason, data: ByteArray, p: CharArray = pass) =
        assertEquals(r, assertThrows(BackupException::class.java) { BackupCrypto.decrypt(data, p) }.reason)
    @Test fun backupRoundTripAndFailures() {
        val plain = "Fictional ledger".toByteArray()
        val a = BackupCrypto.encrypt(plain, pass)
        assertArrayEquals(plain, BackupCrypto.decrypt(a, pass))
        assertFalse(a.contentEquals(BackupCrypto.encrypt(plain, pass)))
        assertFalse(String(a, Charsets.ISO_8859_1).contains("Fictional"))
        val bad = BackupException.Reason.WRONG_PASSPHRASE_OR_DAMAGED
        backupFails(bad, a, "another passphrase".toCharArray())
        backupFails(bad, a.copyOf(a.size - 1))
        listOf(12, 30, a.size - 1).forEach { i -> backupFails(bad, a.clone().also { it[i] = (it[i].toInt() xor 1).toByte() }) }
        backupFails(BackupException.Reason.UNSUPPORTED_VERSION, a.clone().also { it[4] = 9 })
        backupFails(BackupException.Reason.UNSUPPORTED_VERSION, a.clone().also { it[5] = 0x7f })
        backupFails(BackupException.Reason.NOT_A_BACKUP, ByteArray(100))
        assertThrows(BackupException::class.java) { BackupCrypto.encrypt(plain, "short".toCharArray()) }
    }
}
