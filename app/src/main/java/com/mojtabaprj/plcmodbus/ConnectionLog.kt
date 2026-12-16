package com.mojtabaprj.plcmodbus

import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class LogLevel(val label: String) {
    INFO("اطلاع"),
    SUCCESS("موفق"),
    WARN("هشدار"),
    ERROR("خطا"),
}

data class LogEntry(
    val timestamp: Long,
    val level: LogLevel,
    val message: String,
) {
    fun formattedTime(): String =
        SimpleDateFormat("yyyy/MM/dd HH:mm:ss", Locale.US).format(Date(timestamp))
}

object ConnectionLog {
    const val MAX_ENTRIES = 300

    /** Prepends [message] so the newest entry is first and keeps only [MAX_ENTRIES]. */
    fun add(
        existing: List<LogEntry>,
        level: LogLevel,
        message: String,
        now: Long = System.currentTimeMillis(),
    ): List<LogEntry> = (listOf(LogEntry(now, level, message)) + existing).take(MAX_ENTRIES)

    fun encode(entries: List<LogEntry>): String {
        val array = JSONArray()
        entries.forEach { entry ->
            array.put(
                JSONObject()
                    .put("t", entry.timestamp)
                    .put("l", entry.level.name)
                    .put("m", entry.message),
            )
        }
        return array.toString()
    }

    fun decode(json: String?): List<LogEntry> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(json)
            val entries = ArrayList<LogEntry>(array.length())
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val message = obj.optString("m", "")
                if (message.isEmpty()) continue
                val level = runCatching { LogLevel.valueOf(obj.optString("l")) }
                    .getOrDefault(LogLevel.INFO)
                entries.add(LogEntry(obj.optLong("t", 0L), level, message))
            }
            entries.take(MAX_ENTRIES)
        }.getOrDefault(emptyList())
    }
}
