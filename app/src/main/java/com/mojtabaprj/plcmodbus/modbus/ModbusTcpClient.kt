package com.mojtabaprj.plcmodbus.modbus

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.ConnectException
import java.net.InetSocketAddress
import java.net.NoRouteToHostException
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.atomic.AtomicInteger

class ModbusException(
    message: String,
    val exceptionCode: Int? = null,
    cause: Throwable? = null,
) : IOException(message, cause)

/**
 * Minimal Modbus TCP master used by the tester.
 * Supports FC1, FC2, FC3, FC4, FC5, FC6, FC16 and FC23.
 */
class ModbusTcpClient {

    private val requestMutex = Mutex()
    private val transactionIds = AtomicInteger(1)

    @Volatile
    private var socket: Socket? = null

    @Volatile
    private var input: InputStream? = null

    @Volatile
    private var output: OutputStream? = null

    @Volatile
    private var unitId = 1

    val isConnected: Boolean
        get() = socket?.let { !it.isClosed && it.isConnected } == true

    suspend fun connect(host: String, port: Int, unitId: Int, timeoutMs: Int = 4000) {
        requestMutex.withLock {
            closeSocket()
            withContext(Dispatchers.IO) {
                val newSocket = Socket()
                try {
                    newSocket.connect(InetSocketAddress(host, port), timeoutMs)
                    newSocket.tcpNoDelay = true
                    newSocket.soTimeout = timeoutMs
                    socket = newSocket
                    input = newSocket.getInputStream().buffered()
                    output = newSocket.getOutputStream().buffered()
                    this@ModbusTcpClient.unitId = unitId and 0xFF
                } catch (t: Throwable) {
                    runCatching { newSocket.close() }
                    throw ModbusException(describeConnectError(t), cause = t)
                }
            }
        }
    }

    suspend fun disconnect() {
        requestMutex.withLock {
            withContext(Dispatchers.IO) { closeSocket() }
        }
    }

    suspend fun readCoils(address: Int, count: Int): BooleanArray =
        readBits(function = 0x01, name = "coil", address = address, count = count)

    suspend fun readDiscreteInputs(address: Int, count: Int): BooleanArray =
        readBits(function = 0x02, name = "discrete input", address = address, count = count)

    suspend fun readHoldingRegisters(address: Int, count: Int): IntArray =
        readRegisters(function = 0x03, address = address, count = count)

    suspend fun readInputRegisters(address: Int, count: Int): IntArray =
        readRegisters(function = 0x04, address = address, count = count)

    suspend fun writeSingleCoil(address: Int, value: Boolean) = execute {
        requireAddress("coil", address)
        val payload = if (value) 0xFF00 else 0x0000
        val response = exchange(functionPdu(0x05, address, payload))
        if (response.size < 5 ||
            readWord(response, 1) != address ||
            readWord(response, 3) != payload
        ) {
            throw ModbusException("پاسخ PLC با درخواست نوشتن هم‌خوانی ندارد")
        }
    }

    suspend fun writeSingleRegister(address: Int, value: Int) = execute {
        requireAddress("register", address)
        val response = exchange(functionPdu(0x06, address, value and 0xFFFF))
        if (response.size < 5 ||
            readWord(response, 1) != address ||
            readWord(response, 3) != (value and 0xFFFF)
        ) {
            throw ModbusException("پاسخ PLC با درخواست نوشتن هم‌خوانی ندارد")
        }
    }

    suspend fun writeMultipleRegisters(address: Int, values: IntArray) = execute {
        requireAddress("register", address)
        if (values.isEmpty() || values.size > 123) {
            throw IllegalArgumentException("تعداد رجیستر برای نوشتن باید بین 1 و 123 باشد")
        }
        if (address + values.size > MODBUS_SPACE) {
            throw IllegalArgumentException("محدوده آدرس از فضای Modbus بیرون می‌زند")
        }
        val pdu = ByteArray(6 + values.size * 2)
        pdu[0] = 0x10.toByte()
        pdu[1] = (address ushr 8).toByte()
        pdu[2] = address.toByte()
        pdu[3] = (values.size ushr 8).toByte()
        pdu[4] = values.size.toByte()
        pdu[5] = (values.size * 2).toByte()
        values.forEachIndexed { index, value ->
            pdu[6 + index * 2] = (value ushr 8).toByte()
            pdu[7 + index * 2] = value.toByte()
        }
        val response = exchange(pdu)
        if (response.size < 5 ||
            readWord(response, 1) != address ||
            readWord(response, 3) != values.size
        ) {
            throw ModbusException("پاسخ PLC با درخواست نوشتن هم‌خوانی ندارد")
        }
    }

    /**
     * FC23: writes holding registers and reads a holding register block in one
     * transaction. Read and write ranges must not overlap per Modbus spec, but
     * overlap prevents nothing on most servers; callers keep them disjoint.
     */
    suspend fun readWriteMultipleRegisters(
        writeAddress: Int,
        writeValues: IntArray,
        readAddress: Int,
        readCount: Int,
    ): IntArray = execute {
        requireAddress("register", writeAddress)
        requireAddress("register", readAddress)
        if (writeValues.isEmpty() || writeValues.size > 121) {
            throw IllegalArgumentException("تعداد رجیستر نوشتن FC23 باید بین 1 و 121 باشد")
        }
        if (readCount !in 1..125) {
            throw IllegalArgumentException("تعداد رجیستر خواندن FC23 باید بین 1 و 125 باشد")
        }
        if (writeAddress + writeValues.size > MODBUS_SPACE || readAddress + readCount > MODBUS_SPACE) {
            throw IllegalArgumentException("محدوده آدرس از فضای Modbus بیرون می‌زند")
        }
        val pdu = ByteArray(10 + writeValues.size * 2)
        pdu[0] = 0x17.toByte()
        pdu[1] = (readAddress ushr 8).toByte()
        pdu[2] = readAddress.toByte()
        pdu[3] = (readCount ushr 8).toByte()
        pdu[4] = readCount.toByte()
        pdu[5] = (writeAddress ushr 8).toByte()
        pdu[6] = writeAddress.toByte()
        pdu[7] = (writeValues.size ushr 8).toByte()
        pdu[8] = writeValues.size.toByte()
        pdu[9] = (writeValues.size * 2).toByte()
        writeValues.forEachIndexed { index, value ->
            pdu[10 + index * 2] = (value ushr 8).toByte()
            pdu[11 + index * 2] = value.toByte()
        }
        val response = exchange(pdu)
        if (response.size < 2) throw ModbusException("پاسخ PLC کوتاه است")
        val byteCount = response[1].toInt() and 0xFF
        if (byteCount != readCount * 2 || response.size < 2 + byteCount) {
            throw ModbusException("طول داده در پاسخ PLC نامعتبر است")
        }
        IntArray(readCount) { index -> readWord(response, 2 + index * 2) }
    }

    private suspend fun readBits(
        function: Int,
        name: String,
        address: Int,
        count: Int,
    ): BooleanArray = execute {
        requireAddress(name, address)
        if (count !in 1..2000) throw IllegalArgumentException("تعداد $name باید بین 1 و 2000 باشد")
        if (address + count > MODBUS_SPACE) {
            throw IllegalArgumentException("محدوده آدرس از فضای Modbus بیرون می‌زند")
        }
        val response = exchange(functionPdu(function, address, count))
        if (response.size < 2) throw ModbusException("پاسخ PLC کوتاه است")
        val byteCount = response[1].toInt() and 0xFF
        val expected = (count + 7) / 8
        if (byteCount != expected || response.size < 2 + byteCount) {
            throw ModbusException("طول داده در پاسخ PLC نامعتبر است")
        }
        BooleanArray(count) { index ->
            ((response[2 + index / 8].toInt() shr (index % 8)) and 0x01) == 1
        }
    }

    private suspend fun readRegisters(
        function: Int,
        address: Int,
        count: Int,
    ): IntArray = execute {
        requireAddress("register", address)
        if (count !in 1..125) throw IllegalArgumentException("تعداد رجیستر باید بین 1 و 125 باشد")
        if (address + count > MODBUS_SPACE) {
            throw IllegalArgumentException("محدوده آدرس از فضای Modbus بیرون می‌زند")
        }
        val response = exchange(functionPdu(function, address, count))
        if (response.size < 2) throw ModbusException("پاسخ PLC کوتاه است")
        val byteCount = response[1].toInt() and 0xFF
        if (byteCount != count * 2 || response.size < 2 + byteCount) {
            throw ModbusException("طول داده در پاسخ PLC نامعتبر است")
        }
        IntArray(count) { index -> readWord(response, 2 + index * 2) }
    }

    private suspend fun <T> execute(block: () -> T): T = requestMutex.withLock {
        try {
            withContext(Dispatchers.IO) { block() }
        } catch (e: ModbusException) {
            if (e.exceptionCode == null) closeSocket()
            throw e
        } catch (e: IOException) {
            closeSocket()
            throw ModbusException("خطای ارتباط با PLC: ${e.message ?: "نامشخص"}", cause = e)
        }
    }

    private fun exchange(pdu: ByteArray): ByteArray {
        val out = output ?: throw ModbusException("اتصال Modbus برقرار نیست")
        val inp = input ?: throw ModbusException("اتصال Modbus برقرار نیست")

        val transactionId = nextTransactionId()
        val request = ByteArray(7 + pdu.size)
        request[0] = (transactionId ushr 8).toByte()
        request[1] = transactionId.toByte()
        request[2] = 0.toByte()
        request[3] = 0.toByte()
        val length = pdu.size + 1
        request[4] = (length ushr 8).toByte()
        request[5] = length.toByte()
        request[6] = unitId.toByte()
        pdu.copyInto(request, 7)

        try {
            out.write(request)
            out.flush()

            val header = ByteArray(7)
            readFully(inp, header)
            val responseTransactionId = readWord(header, 0)
            val protocolId = readWord(header, 2)
            val responseLength = readWord(header, 4)

            if (protocolId != 0) throw ModbusException("پاسخ نامعتبر: شناسه پروتکل غیرصفر است")
            if (responseLength < 2 || responseLength > 260) {
                throw ModbusException("طول پاسخ Modbus نامعتبر است")
            }
            if (responseTransactionId != transactionId) {
                throw ModbusException("شناسه تراکنش پاسخ مطابقت ندارد")
            }

            val responsePdu = ByteArray(responseLength - 1)
            readFully(inp, responsePdu)

            val function = responsePdu[0].toInt() and 0xFF
            if (function and 0x80 != 0) {
                val code = if (responsePdu.size > 1) responsePdu[1].toInt() and 0xFF else 0
                throw ModbusException(
                    "PLC خطای Modbus برگرداند (کد $code: ${exceptionName(code)})",
                    exceptionCode = code,
                )
            }
            if (function != (pdu[0].toInt() and 0xFF)) {
                throw ModbusException("کد تابع در پاسخ PLC نامعتبر است")
            }
            return responsePdu
        } catch (e: ModbusException) {
            throw e
        } catch (e: SocketTimeoutException) {
            throw ModbusException("زمان انتظار پاسخ PLC تمام شد", cause = e)
        } catch (e: EOFException) {
            throw ModbusException("ارتباط توسط PLC قطع شد", cause = e)
        } catch (e: IOException) {
            throw ModbusException("خطای شبکه: ${e.message ?: "نامشخص"}", cause = e)
        }
    }

    private fun closeSocket() {
        val current = socket
        socket = null
        input = null
        output = null
        if (current != null) runCatching { current.close() }
    }

    private fun nextTransactionId(): Int =
        transactionIds.updateAndGet { if (it >= 0xFFFF) 1 else it + 1 }

    private fun functionPdu(function: Int, address: Int, value: Int): ByteArray = byteArrayOf(
        function.toByte(),
        (address ushr 8).toByte(),
        address.toByte(),
        (value ushr 8).toByte(),
        value.toByte(),
    )

    private fun readFully(source: InputStream, buffer: ByteArray) {
        var offset = 0
        while (offset < buffer.size) {
            val read = source.read(buffer, offset, buffer.size - offset)
            if (read < 0) throw EOFException("پایان غیرمنتظره جریان داده")
            offset += read
        }
    }

    private fun readWord(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 0xFF) shl 8) or (bytes[offset + 1].toInt() and 0xFF)

    private fun requireAddress(name: String, address: Int) {
        if (address !in 0 until MODBUS_SPACE) {
            throw IllegalArgumentException("آدرس $name نامعتبر است")
        }
    }

    private fun describeConnectError(error: Throwable): String = when (error) {
        is SocketTimeoutException -> "زمان اتصال به PLC تمام شد (IP و شبکه را بررسی کنید)"
        is UnknownHostException -> "آدرس مقصد یافت نشد"
        is ConnectException -> "اتصال رد شد (IP، پورت 502 و فایروال PLC را بررسی کنید)"
        is NoRouteToHostException -> "مسیر شبکه به PLC وجود ندارد"
        else -> "اتصال برقرار نشد: ${error.message ?: error.javaClass.simpleName}"
    }

    companion object {
        private const val MODBUS_SPACE = 65536

        private fun exceptionName(code: Int): String = when (code) {
            1 -> "تابع پشتیبانی نمی‌شود"
            2 -> "آدرس داده نامعتبر است"
            3 -> "مقدار داده نامعتبر است"
            4 -> "خطای داخلی سرور"
            5 -> "درخواست پذیرفته شد (Acknowledge)"
            6 -> "سرور مشغول است"
            10 -> "مسیر Gateway در دسترس نیست"
            11 -> "دستگاه مقصد پاسخ نداد"
            else -> "خطای ناشناخته"
        }
    }
}
