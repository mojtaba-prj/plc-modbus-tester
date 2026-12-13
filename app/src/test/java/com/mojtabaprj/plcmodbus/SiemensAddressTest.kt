package com.mojtabaprj.plcmodbus

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SiemensAddressTest {

    @Test
    fun parsesCoilBitAddresses() {
        assertEquals(0, SiemensAddress.parseBit("Q0.0", 'Q').getOrThrow())
        assertEquals(21, SiemensAddress.parseBit("Q2.5", 'Q').getOrThrow())
        assertEquals(12, SiemensAddress.parseBit("q1.4", 'Q').getOrThrow())
        assertEquals(40, SiemensAddress.parseBit("Q5", 'Q').getOrThrow())
    }

    @Test
    fun rejectsWrongAreaAndMalformedBits() {
        assertTrue(SiemensAddress.parseBit("I0.0", 'Q').isFailure)
        assertTrue(SiemensAddress.parseBit("Q0.8", 'Q').isFailure)
        assertTrue(SiemensAddress.parseBit("X0.0", 'Q').isFailure)
        assertTrue(SiemensAddress.parseBit("", 'I').isFailure)
        assertTrue(SiemensAddress.parseBit("I0.0", 'I').isSuccess)
    }

    @Test
    fun formatsBitAddresses() {
        assertEquals("Q2.5", SiemensAddress.formatBit('Q', 21))
        assertEquals("I0.0", SiemensAddress.formatBit('I', 0))
    }

    @Test
    fun parsesInputWords() {
        assertEquals(32, SiemensAddress.parseInputWord("IW64").getOrThrow())
        assertEquals(32, SiemensAddress.parseInputWord("AIW64").getOrThrow())
        assertEquals(0, SiemensAddress.parseInputWord("iw0").getOrThrow())
        assertTrue(SiemensAddress.parseInputWord("IW63").isFailure)
        assertTrue(SiemensAddress.parseInputWord("MW10").isFailure)
    }

    @Test
    fun parsesHoldingWords() {
        assertEquals(5, SiemensAddress.parseHoldingWord("DBW10").getOrThrow())
        assertEquals(5, SiemensAddress.parseHoldingWord("DB1.DBW10").getOrThrow())
        assertEquals(5, SiemensAddress.parseHoldingWord("dbw10").getOrThrow())
        assertTrue(SiemensAddress.parseHoldingWord("DBW11").isFailure)
    }

    @Test
    fun holdingInputAcceptsIndexOrDbw() {
        assertEquals(0, SiemensAddress.parseHoldingInput("0").getOrThrow())
        assertEquals(5, SiemensAddress.parseHoldingInput("5").getOrThrow())
        assertEquals(5, SiemensAddress.parseHoldingInput("DBW10").getOrThrow())
        assertTrue(SiemensAddress.parseHoldingInput("DBX").isFailure)
        assertTrue(SiemensAddress.parseHoldingInput("70000").isFailure)
        assertTrue(SiemensAddress.parseHoldingInput("").isFailure)
    }

    @Test
    fun defaultsMapToZeroBasedModbus() {
        val config = AddressConfig()
        assertEquals(0, config.coilStart)
        assertEquals(0, config.diStart)
        assertEquals(0, config.irStart)
        assertEquals(0, config.hrStart)
        assertNull(config.validationError())
    }

    @Test
    fun siemensBasesMapToModbusIndexes() {
        val config = AddressConfig(
            coilBase = "Q2.5",
            diBase = "I1.7",
            irBase = "IW64",
            hrBase = "DBW10",
        )
        assertEquals(21, config.coilStart)
        assertEquals(15, config.diStart)
        assertEquals(32, config.irStart)
        assertEquals(5, config.hrStart)
        assertNull(config.validationError())
    }

    @Test
    fun invalidBaseIsReported() {
        assertNotNull(AddressConfig(coilBase = "Q0.8").validationError())
        assertNotNull(AddressConfig(diBase = "Q0.0").validationError())
        assertNotNull(AddressConfig(irBase = "IW63").validationError())
        assertNotNull(AddressConfig(hrBase = "DBW11").validationError())
    }
}
