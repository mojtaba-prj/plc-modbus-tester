package com.mojtabaprj.plcmodbus

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfilesTest {

    @Test
    fun scalesZeroTo27648IntoZeroTo100() {
        val tag = AnalogTag(rawMin = 0.0, rawMax = 27648.0, engMin = 0.0, engMax = 100.0)
        assertEquals(0.0, tag.scale(0), 0.0001)
        assertEquals(50.0, tag.scale(13824), 0.0001)
        assertEquals(100.0, tag.scale(27648), 0.0001)
        assertEquals("50.0", tag.formatted(13824))
    }

    @Test
    fun scalesWithEngineeringOffset() {
        val tag = AnalogTag(
            rawMin = 0.0,
            rawMax = 27648.0,
            engMin = 4.0,
            engMax = 20.0,
            decimals = 2,
        )
        assertEquals(4.0, tag.scale(0), 0.0001)
        assertEquals(12.0, tag.scale(13824), 0.0001)
        assertEquals(20.0, tag.scale(27648), 0.0001)
        assertEquals("12.00", tag.formatted(13824))
    }

    @Test
    fun formatsWithUnitAndDecimals() {
        val tag = AnalogTag(unit = "°C", rawMin = 0.0, rawMax = 27648.0, decimals = 1)
        assertEquals("100.0 °C", tag.formatted(27648))
        assertEquals("0.0 °C", tag.formatted(0))
    }

    @Test
    fun degenerateRangeIsNotScaled() {
        val tag = AnalogTag(rawMin = 5.0, rawMax = 5.0, engMin = 7.0, engMax = 9.0)
        assertFalse(tag.isScaled)
        assertEquals(7.0, tag.scale(1234), 0.0001)
    }

    @Test
    fun roundTripsProfilesAndTags() {
        val tag = AnalogTag(
            name = "دمای کوره",
            unit = "°C",
            rawMin = 0.0,
            rawMax = 27648.0,
            engMin = 0.0,
            engMax = 1200.0,
            decimals = 0,
        )
        val profile = PlcProfile(
            id = "p1",
            name = "خط تولید ۱",
            config = ConnectionConfig(ip = "10.0.0.5", port = "502", unitId = "3"),
            addresses = AddressConfig(
                coilBase = "Q4.0",
                coilCount = 8,
                diBase = "I1.7",
                diCount = 8,
                irBase = "IW64",
                irCount = 4,
                hrBase = "DBW10",
                hrCount = 6,
            ),
            pollIntervalMs = 2000,
            autoRefresh = false,
            tags = mapOf(tagKey(TagArea.IR, 32) to tag),
            monitorTags = listOf(
                MonitorTag("دمای کوره", MonitorArea.IR, 32, "Int", "%IW64", slot = "1", channel = "5"),
                MonitorTag("پمپ", MonitorArea.COIL, 32, "Bool", "%Q4.0"),
            ),
        )

        val encoded = ProfilesJson.encode(listOf(profile), "p1", withMetadata = true)
        val decoded = ProfilesJson.decode(encoded).getOrThrow()

        assertEquals("p1", decoded.activeId)
        val restored = decoded.profiles.single()
        assertEquals(profile.copy(id = restored.id), restored)
        assertEquals("دمای کوره", restored.tags.getValue("IR:32").name)
        assertEquals(2, restored.monitorTags.size)
        assertEquals("دمای کوره", restored.monitorTags[0].name)
        assertEquals(MonitorArea.IR, restored.monitorTags[0].area)
        assertEquals(32, restored.monitorTags[0].address)
        assertEquals("1", restored.monitorTags[0].slot)
        assertEquals("5", restored.monitorTags[0].channel)
        assertEquals("Q4.0", restored.addresses.coilBase)
        assertEquals(32, restored.addresses.irStart)
        assertEquals(5, restored.addresses.hrStart)
    }

    @Test
    fun rejectsGarbageBackup() {
        val result = ProfilesJson.decode("not json")
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message?.contains("JSON") == true)
    }

    @Test
    fun rejectsBackupWithoutProfiles() {
        assertTrue(ProfilesJson.decode("{\"version\":1,\"profiles\":[]}").isFailure)
    }

    @Test
    fun fallsBackToFirstProfileWhenActiveIdMissing() {
        val profile = PlcProfile(
            id = "only",
            name = "تنها",
            config = ConnectionConfig(),
            addresses = AddressConfig(),
            pollIntervalMs = 1000,
            autoRefresh = true,
        )
        val encoded = ProfilesJson.encode(listOf(profile), "does-not-exist")
        val decoded = ProfilesJson.decode(encoded).getOrThrow()
        assertEquals("only", decoded.activeId)
    }

    @Test
    fun clampsDecimalsWhenDecoding() {
        val json = """
            {
              "version": 1,
              "activeProfileId": "p1",
              "profiles": [
                {
                  "id": "p1",
                  "name": "P",
                  "tags": [
                    {"key": "HR:5", "name": "X", "decimals": 99}
                  ]
                }
              ]
            }
        """.trimIndent()
        val tag = ProfilesJson.decode(json).getOrThrow().profiles.single().tags.getValue("HR:5")
        assertEquals(4, tag.decimals)
    }
}
