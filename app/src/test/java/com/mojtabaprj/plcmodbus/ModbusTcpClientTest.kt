package com.mojtabaprj.plcmodbus

import com.mojtabaprj.plcmodbus.modbus.ModbusException
import com.mojtabaprj.plcmodbus.modbus.ModbusTcpClient
import com.mojtabaprj.plcmodbus.modbus.RegisterCodec
import com.mojtabaprj.plcmodbus.modbus.RegisterValueType
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.ServerSocket
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread

class ModbusTcpClientTest {

    private class FakeServer(
        private val responder: (pdu: ByteArray, unitId: Int, transactionId: Int) -> ByteArray,
    ) : AutoCloseable {
        private val server = ServerSocket(0)
        private val failure = AtomicReference<Throwable?>()
        val port: Int = server.localPort

        private val worker = thread(name = "fake-modbus-server") {
            try {
                server.accept().use { socket ->
                    val input = DataInputStream(socket.getInputStream())
                    val output = DataOutputStream(socket.getOutputStream())
                    while (true) {
                        val header = ByteArray(7)
                        if (!readFully(input, header)) return@use
                        val transactionId =
                            ((header[0].toInt() and 0xFF) shl 8) or (header[1].toInt() and 0xFF)
                        val unitId = header[6].toInt() and 0xFF
                        val length =
                            ((header[4].toInt() and 0xFF) shl 8) or (header[5].toInt() and 0xFF)
                        val pdu = ByteArray(length - 1)
                        if (!readFully(input, pdu)) return@use
                        val responsePdu = responder(pdu, unitId, transactionId)
                        val responseLength = responsePdu.size + 1
                        output.write(header, 0, 2)
                        output.write(0)
                        output.write(0)
                        output.write((responseLength ushr 8) and 0xFF)
                        output.write(responseLength and 0xFF)
                        output.write(unitId)
                        output.write(responsePdu)
                        output.flush()
                    }
                }
            } catch (t: Throwable) {
                if (t !is java.net.SocketException) failure.set(t)
            }
        }

        override fun close() {
            runCatching { server.close() }
            worker.join(2000)
            failure.get()?.let { throw AssertionError("Fake Modbus server failed", it) }
        }

        private fun readFully(input: DataInputStream, buffer: ByteArray): Boolean {
            var offset = 0
            while (offset < buffer.size) {
                val read = input.read(buffer, offset, buffer.size - offset)
                if (read < 0) return false
                offset += read
            }
            return true
        }
    }

    @Test
    fun readHoldingRegistersParsesWords() = runBlocking {
        FakeServer { pdu, _, _ ->
            assertEquals(0x03, pdu[0].toInt() and 0xFF)
            byteArrayOf(0x03, 0x04, 0x12, 0x34, 0xAB.toByte(), 0xCD.toByte())
        }.use { server ->
            val client = ModbusTcpClient()
            client.connect("127.0.0.1", server.port, 1)
            val values = client.readHoldingRegisters(0, 2)
            assertArrayEquals(intArrayOf(0x1234, 0xABCD), values)
            client.disconnect()
        }
    }

    @Test
    fun readCoilsUnpacksLeastSignificantBitFirst() = runBlocking {
        FakeServer { pdu, _, _ ->
            assertEquals(0x01, pdu[0].toInt() and 0xFF)
            byteArrayOf(0x01, 0x01, 0b00000101)
        }.use { server ->
            val client = ModbusTcpClient()
            client.connect("127.0.0.1", server.port, 1)
            val coils = client.readCoils(0, 3)
            assertArrayEquals(booleanArrayOf(true, false, true), coils)
            client.disconnect()
        }
    }

    @Test
    fun writeSingleRegisterSendsFc6AndVerifiesEcho() = runBlocking {
        FakeServer { pdu, _, _ ->
            assertEquals(0x06, pdu[0].toInt() and 0xFF)
            assertEquals(0x0003, ((pdu[1].toInt() and 0xFF) shl 8) or (pdu[2].toInt() and 0xFF))
            assertEquals(0xBEEF, ((pdu[3].toInt() and 0xFF) shl 8) or (pdu[4].toInt() and 0xFF))
            pdu
        }.use { server ->
            val client = ModbusTcpClient()
            client.connect("127.0.0.1", server.port, 1)
            client.writeSingleRegister(3, 0xBEEF)
            client.disconnect()
        }
    }

    @Test
    fun writeMultipleRegistersSendsFc16Payload() = runBlocking {
        FakeServer { pdu, _, _ ->
            assertEquals(0x10, pdu[0].toInt() and 0xFF)
            assertEquals(2, pdu[4].toInt() and 0xFF)
            assertEquals(4, pdu[5].toInt() and 0xFF)
            assertEquals(0x1234, ((pdu[6].toInt() and 0xFF) shl 8) or (pdu[7].toInt() and 0xFF))
            assertEquals(0x5678, ((pdu[8].toInt() and 0xFF) shl 8) or (pdu[9].toInt() and 0xFF))
            byteArrayOf(0x10, pdu[1], pdu[2], pdu[3], pdu[4])
        }.use { server ->
            val client = ModbusTcpClient()
            client.connect("127.0.0.1", server.port, 1)
            client.writeMultipleRegisters(2, intArrayOf(0x1234, 0x5678))
            client.disconnect()
        }
    }

    @Test
    fun exceptionResponseIsReportedWithCode() = runBlocking {
        FakeServer { _, _, _ ->
            byteArrayOf(0x83.toByte(), 0x02)
        }.use { server ->
            val client = ModbusTcpClient()
            client.connect("127.0.0.1", server.port, 1)
            try {
                client.readHoldingRegisters(0, 1)
                fail("Expected ModbusException")
            } catch (e: ModbusException) {
                assertEquals(2, e.exceptionCode)
            }
            client.disconnect()
        }
    }

    @Test
    fun readWriteMultipleRegistersSendsFc23AndParsesResponse() = runBlocking {
        FakeServer { pdu, _, _ ->
            assertEquals(0x17, pdu[0].toInt() and 0xFF)
            assertEquals(0, ((pdu[1].toInt() and 0xFF) shl 8) or (pdu[2].toInt() and 0xFF))
            assertEquals(2, ((pdu[3].toInt() and 0xFF) shl 8) or (pdu[4].toInt() and 0xFF))
            assertEquals(5, ((pdu[5].toInt() and 0xFF) shl 8) or (pdu[6].toInt() and 0xFF))
            assertEquals(1, ((pdu[7].toInt() and 0xFF) shl 8) or (pdu[8].toInt() and 0xFF))
            assertEquals(2, pdu[9].toInt() and 0xFF)
            assertEquals(0xBEEF, ((pdu[10].toInt() and 0xFF) shl 8) or (pdu[11].toInt() and 0xFF))
            byteArrayOf(0x17, 0x04, 0x11, 0x22, 0x33, 0x44)
        }.use { server ->
            val client = ModbusTcpClient()
            client.connect("127.0.0.1", server.port, 1)
            val values = client.readWriteMultipleRegisters(5, intArrayOf(0xBEEF), 0, 2)
            assertArrayEquals(intArrayOf(0x1122, 0x3344), values)
            client.disconnect()
        }
    }

    @Test
    fun readWriteMultipleRegistersRejectsBadByteCount() = runBlocking {
        FakeServer { _, _, _ ->
            byteArrayOf(0x17, 0x02, 0x11, 0x22)
        }.use { server ->
            val client = ModbusTcpClient()
            client.connect("127.0.0.1", server.port, 1)
            try {
                client.readWriteMultipleRegisters(5, intArrayOf(1), 0, 2)
                fail("Expected ModbusException")
            } catch (e: ModbusException) {
                assertTrue(e.message!!.contains("طول داده"))
            }
            client.disconnect()
        }
    }

    @Test
    fun dint32AndReal32EncodingUsesHighWordFirst() {
        val dint = RegisterCodec.encode(RegisterValueType.DINT32, "-2").getOrThrow()
        assertEquals(listOf(0xFFFF, 0xFFFE), dint)

        val real = RegisterCodec.encode(RegisterValueType.REAL32, "1.0").getOrThrow()
        assertEquals(listOf(0x3F80, 0x0000), real)

        val realNegative = RegisterCodec.encode(RegisterValueType.REAL32, "-2.5").getOrThrow()
        assertEquals(listOf(0xC020, 0x0000), realNegative)
    }

    @Test
    fun codecRejectsOutOfRangeValues() {
        assertTrue(RegisterCodec.encode(RegisterValueType.UINT16, "70000").isFailure)
        assertTrue(RegisterCodec.encode(RegisterValueType.INT16, "-40000").isFailure)
        assertTrue(RegisterCodec.encode(RegisterValueType.HEX16, "0x10000").isFailure)
        assertEquals(listOf(0xABCD), RegisterCodec.encode(RegisterValueType.HEX16, "ABCD").getOrThrow())
        assertEquals(listOf(0xFFFE), RegisterCodec.encode(RegisterValueType.INT16, "-2").getOrThrow())
    }

    @Test
    fun uint32EncodingSpansTwoRegisters() {
        assertEquals(
            listOf(0xFFFF, 0xFFFE),
            RegisterCodec.encode(RegisterValueType.UINT32, "4294967294").getOrThrow(),
        )
        assertEquals(listOf(0x0000, 0x0001), RegisterCodec.encode(RegisterValueType.UINT32, "1").getOrThrow())
        assertTrue(RegisterCodec.encode(RegisterValueType.UINT32, "4294967296").isFailure)
        assertTrue(RegisterCodec.encode(RegisterValueType.UINT32, "-1").isFailure)
    }
}
