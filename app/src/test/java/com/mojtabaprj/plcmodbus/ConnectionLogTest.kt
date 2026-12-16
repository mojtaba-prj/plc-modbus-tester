package com.mojtabaprj.plcmodbus

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ConnectionLogTest {

    @Test
    fun encodeDecodeRoundTrip() {
        val entries = listOf(
            LogEntry(1_700_000_000_000L, LogLevel.ERROR, "اتصال ناموفق بود"),
            LogEntry(1_699_999_999_000L, LogLevel.SUCCESS, "اتصال برقرار شد"),
            LogEntry(1_699_999_998_000L, LogLevel.INFO, "تلاش برای اتصال"),
            LogEntry(1_699_999_997_000L, LogLevel.WARN, "هشدار"),
        )
        val decoded = ConnectionLog.decode(ConnectionLog.encode(entries))
        assertEquals(entries, decoded)
    }

    @Test
    fun decodeInvalidOrEmptyReturnsEmpty() {
        assertTrue(ConnectionLog.decode(null).isEmpty())
        assertTrue(ConnectionLog.decode("").isEmpty())
        assertTrue(ConnectionLog.decode("not json").isEmpty())
        assertTrue(ConnectionLog.decode("{\"a\":1}").isEmpty())
    }

    @Test
    fun decodeSkipsEmptyMessagesAndUnknownLevelsFallBackToInfo() {
        val json = """
            [
              {"t": 5, "l": "BOGUS", "m": "سلام"},
              {"t": 4, "l": "ERROR", "m": ""},
              "garbage"
            ]
        """.trimIndent()
        val decoded = ConnectionLog.decode(json)
        assertEquals(1, decoded.size)
        assertEquals(LogLevel.INFO, decoded[0].level)
        assertEquals("سلام", decoded[0].message)
        assertEquals(5L, decoded[0].timestamp)
    }

    @Test
    fun addPrependsNewestAndCapsHistory() {
        var entries = emptyList<LogEntry>()
        val total = ConnectionLog.MAX_ENTRIES + 5
        for (i in 1..total) {
            entries = ConnectionLog.add(entries, LogLevel.INFO, "msg $i", now = i.toLong())
        }
        assertEquals(ConnectionLog.MAX_ENTRIES, entries.size)
        assertEquals("msg $total", entries.first().message)
        assertEquals("msg 6", entries.last().message)
        assertTrue(entries.zipWithNext().all { (a, b) -> a.timestamp > b.timestamp })
    }

    @Test
    fun decodeCapsOversizedHistory() {
        val entries = (1..(ConnectionLog.MAX_ENTRIES + 10)).map {
            LogEntry(it.toLong(), LogLevel.INFO, "e$it")
        }
        val decoded = ConnectionLog.decode(ConnectionLog.encode(entries))
        assertEquals(ConnectionLog.MAX_ENTRIES, decoded.size)
        assertEquals("e1", decoded.first().message)
    }
}
