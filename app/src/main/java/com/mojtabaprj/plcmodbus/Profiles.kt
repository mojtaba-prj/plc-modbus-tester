package com.mojtabaprj.plcmodbus

import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

enum class TagArea { IR, HR }

fun tagKey(area: TagArea, address: Int): String = "${area.name}:$address"

/** نام و اسکیل خطی دو نقطه‌ای یک رجیستر آنالوگ: rawMin..rawMax → engMin..engMax */
data class AnalogTag(
    val name: String = "",
    val unit: String = "",
    val rawMin: Double = 0.0,
    val rawMax: Double = 27648.0,
    val engMin: Double = 0.0,
    val engMax: Double = 100.0,
    val decimals: Int = 1,
) {
    val isScaled: Boolean get() = rawMax != rawMin

    fun scale(raw: Int): Double {
        if (!isScaled) return engMin
        return engMin + (raw - rawMin) * (engMax - engMin) / (rawMax - rawMin)
    }

    fun formatted(raw: Int): String {
        val number = String.format(Locale.US, "%.${decimals.coerceIn(0, 4)}f", scale(raw))
        return if (unit.isBlank()) number else "$number $unit"
    }
}

data class PlcProfile(
    val id: String,
    val name: String,
    val config: ConnectionConfig,
    val addresses: AddressConfig,
    val pollIntervalMs: Int,
    val autoRefresh: Boolean,
    val tags: Map<String, AnalogTag> = emptyMap(),
    val monitorTags: List<MonitorTag> = emptyList(),
)

data class ProfileSummary(val id: String, val name: String, val tagCount: Int = 0)

data class ProfilesSnapshot(val profiles: List<PlcProfile>, val activeId: String)

object ProfilesJson {

    private const val VERSION = 1

    fun encode(
        profiles: List<PlcProfile>,
        activeId: String,
        withMetadata: Boolean = false,
    ): String {
        val root = JSONObject()
        root.put("version", VERSION)
        if (withMetadata) {
            root.put(
                "exportedAt",
                SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date()),
            )
        }
        root.put("activeProfileId", activeId)

        val array = JSONArray()
        profiles.forEach { profile ->
            val item = JSONObject()
            item.put("id", profile.id)
            item.put("name", profile.name)
            item.put("ip", profile.config.ip)
            item.put("port", profile.config.port)
            item.put("unitId", profile.config.unitId)
            item.put("pollIntervalMs", profile.pollIntervalMs)
            item.put("autoRefresh", profile.autoRefresh)
            item.put("coilBase", profile.addresses.coilBase)
            item.put("coilCount", profile.addresses.coilCount)
            item.put("diBase", profile.addresses.diBase)
            item.put("diCount", profile.addresses.diCount)
            item.put("irBase", profile.addresses.irBase)
            item.put("irCount", profile.addresses.irCount)
            item.put("hrBase", profile.addresses.hrBase)
            item.put("hrCount", profile.addresses.hrCount)

            val tags = JSONArray()
            profile.tags.forEach { (key, tag) ->
                tags.put(
                    JSONObject().apply {
                        put("key", key)
                        put("name", tag.name)
                        put("unit", tag.unit)
                        put("rawMin", tag.rawMin)
                        put("rawMax", tag.rawMax)
                        put("engMin", tag.engMin)
                        put("engMax", tag.engMax)
                        put("decimals", tag.decimals)
                    },
                )
            }
            item.put("tags", tags)

            val monitorTags = JSONArray()
            profile.monitorTags.forEach { tag ->
                monitorTags.put(
                    JSONObject().apply {
                        put("name", tag.name)
                        put("area", tag.area.name)
                        put("address", tag.address)
                        put("dataType", tag.dataType)
                        put("source", tag.source)
                        put("slot", tag.slot)
                        put("channel", tag.channel)
                    },
                )
            }
            item.put("monitorTags", monitorTags)
            array.put(item)
        }
        root.put("profiles", array)
        return root.toString(2)
    }

    fun decode(text: String): Result<ProfilesSnapshot> = runCatching {
        val root = try {
            JSONObject(text)
        } catch (e: Exception) {
            throw IllegalArgumentException("فایل پشتیبان معتبر نیست (JSON نامعتبر)")
        }
        val profilesArray = root.optJSONArray("profiles")
            ?: throw IllegalArgumentException("فایل پشتیبان معتبر نیست (بخش profiles پیدا نشد)")
        require(profilesArray.length() > 0) { "فایل پشتیبان هیچ پروفایلی ندارد" }

        val decoded = (0 until profilesArray.length()).map { index ->
            val o = profilesArray.getJSONObject(index)
            val tagsArray = o.optJSONArray("tags") ?: JSONArray()
            val tags = (0 until tagsArray.length()).associate { tagIndex ->
                val t = tagsArray.getJSONObject(tagIndex)
                t.getString("key") to AnalogTag(
                    name = t.optString("name"),
                    unit = t.optString("unit"),
                    rawMin = t.optDouble("rawMin", 0.0),
                    rawMax = t.optDouble("rawMax", 27648.0),
                    engMin = t.optDouble("engMin", 0.0),
                    engMax = t.optDouble("engMax", 100.0),
                    decimals = t.optInt("decimals", 1).coerceIn(0, 4),
                )
            }
            val monitorArray = o.optJSONArray("monitorTags") ?: JSONArray()
            val monitorTags = (0 until monitorArray.length()).mapNotNull { tagIndex ->
                val t = monitorArray.optJSONObject(tagIndex) ?: return@mapNotNull null
                val area = runCatching { MonitorArea.valueOf(t.optString("area")) }.getOrNull()
                    ?: return@mapNotNull null
                val address = t.optInt("address", -1)
                if (address !in 0..65535) return@mapNotNull null
                MonitorTag(
                    name = t.optString("name").ifBlank { "تگ" },
                    area = area,
                    address = address,
                    dataType = t.optString("dataType", "Word"),
                    source = t.optString("source"),
                    slot = t.optString("slot"),
                    channel = t.optString("channel"),
                )
            }.distinctBy { "${it.area.name}:${it.address}" }
            PlcProfile(
                id = o.optString("id").ifBlank { UUID.randomUUID().toString() },
                name = o.optString("name").ifBlank { "پروفایل" },
                config = ConnectionConfig(
                    ip = o.optString("ip", "192.168.0.1"),
                    port = o.optString("port", "502"),
                    unitId = o.optString("unitId", "1"),
                ),
                addresses = AddressConfig(
                    coilBase = o.optString("coilBase", "Q0.0"),
                    coilCount = o.optInt("coilCount", 16),
                    diBase = o.optString("diBase", "I0.0"),
                    diCount = o.optInt("diCount", 16),
                    irBase = o.optString("irBase", "IW0"),
                    irCount = o.optInt("irCount", 8),
                    hrBase = o.optString("hrBase", "DBW0"),
                    hrCount = o.optInt("hrCount", 16),
                ),
                pollIntervalMs = o.optInt("pollIntervalMs", 1000).coerceIn(500, 5000),
                autoRefresh = o.optBoolean("autoRefresh", true),
                tags = tags,
                monitorTags = monitorTags,
            )
        }

        val unique = decoded.distinctBy { it.id }
        val activeId = root.optString("activeProfileId")
            .takeIf { id -> unique.any { it.id == id } }
            ?: unique.first().id
        ProfilesSnapshot(unique, activeId)
    }
}
