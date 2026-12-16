package com.mojtabaprj.plcmodbus

import android.content.Context
import com.mojtabaprj.plcmodbus.modbus.ModbusException
import com.mojtabaprj.plcmodbus.modbus.ModbusTcpClient
import com.mojtabaprj.plcmodbus.modbus.RegisterCodec
import com.mojtabaprj.plcmodbus.modbus.RegisterValueType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

data class SessionState(
    val connected: Boolean = false,
    val connecting: Boolean = false,
    val reconnecting: Boolean = false,
    val endpoint: String = "",
    val coils: List<Boolean> = emptyList(),
    val discreteInputs: List<Boolean> = emptyList(),
    val inputRegisters: List<Int> = emptyList(),
    val holdingRegisters: List<Int> = emptyList(),
    val hasData: Boolean = false,
    val lastUpdate: String? = null,
    val writing: Boolean = false,
    val autoRefresh: Boolean = true,
    val pollIntervalMs: Int = 1000,
)

private enum class PollArea(val title: String) {
    COIL("خروجی دیجیتال"),
    DI("ورودی دیجیتال"),
    IR("ورودی آنالوگ"),
    HR("Holding Register"),
}

private fun AddressConfig.countFor(area: PollArea): Int = when (area) {
    PollArea.COIL -> coilCount
    PollArea.DI -> diCount
    PollArea.IR -> irCount
    PollArea.HR -> hrCount
}

private fun AddressConfig.startFor(area: PollArea): Int = when (area) {
    PollArea.COIL -> coilStart
    PollArea.DI -> diStart
    PollArea.IR -> irStart
    PollArea.HR -> hrStart
}

private fun AddressConfig.withCount(area: PollArea, count: Int): AddressConfig = when (area) {
    PollArea.COIL -> copy(coilCount = count)
    PollArea.DI -> copy(diCount = count)
    PollArea.IR -> copy(irCount = count)
    PollArea.HR -> copy(hrCount = count)
}

/**
 * Process-wide Modbus session. It owns the socket and the polling loop so that
 * data keeps flowing while the activity is in background (kept alive by
 * PlcPollingService) and survives activity recreation.
 */
class PlcSession private constructor(private val context: Context) {

    companion object {
        @Volatile
        private var instance: PlcSession? = null

        fun get(context: Context): PlcSession =
            instance ?: synchronized(this) {
                instance ?: PlcSession(context.applicationContext).also { instance = it }
            }

        private const val MAX_RETRY_MS = 30_000L
        private const val KEY_LOG = "connection_log"
    }

    private val prefs = context.getSharedPreferences("plc_modbus_tester", Context.MODE_PRIVATE)
    private val client = ModbusTcpClient()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val _state = MutableStateFlow(SessionState())
    val state: StateFlow<SessionState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 32)
    val events: SharedFlow<String> = _events.asSharedFlow()

    private val _logs = MutableStateFlow(ConnectionLog.decode(prefs.getString(KEY_LOG, null)))
    val logs: StateFlow<List<LogEntry>> = _logs.asStateFlow()
    private val logLock = Any()

    /** Serializes connection establishment and teardown across generation changes. */
    private val lifecycleMutex = Mutex()
    private val generation = AtomicLong(0)

    private var addresses = AddressConfig()
    private var autoRefresh = true
    private var pollIntervalMs = 1000

    private var host = ""
    private var port = 502
    private var unitId = 1

    private var pollJob: Job? = null
    private var reconnectJob: Job? = null
    private var manualDisconnect = false

    /** Called when an unsupported area range was clamped to the last valid address. */
    @Volatile
    var onAddressesAdjusted: ((AddressConfig) -> Unit)? = null

    private val reportedAreaErrors = mutableSetOf<String>()

    @Volatile
    private var fc23Unsupported = false

    fun log(level: LogLevel, message: String) {
        synchronized(logLock) {
            val updated = ConnectionLog.add(_logs.value, level, message)
            _logs.value = updated
            prefs.edit().putString(KEY_LOG, ConnectionLog.encode(updated)).apply()
        }
    }

    fun clearLog() {
        synchronized(logLock) {
            _logs.value = emptyList()
            prefs.edit().putString(KEY_LOG, "[]").apply()
        }
    }

    fun configureRuntime(
        addresses: AddressConfig,
        pollIntervalMs: Int,
        autoRefresh: Boolean,
    ) {
        val addressesChanged = this.addresses != addresses
        this.addresses = addresses
        this.pollIntervalMs = pollIntervalMs
        this.autoRefresh = autoRefresh
        reportedAreaErrors.clear()
        _state.update {
            it.copy(
                autoRefresh = autoRefresh,
                pollIntervalMs = pollIntervalMs,
                coils = if (addressesChanged) emptyList() else it.coils,
                discreteInputs = if (addressesChanged) emptyList() else it.discreteInputs,
                inputRegisters = if (addressesChanged) emptyList() else it.inputRegisters,
                holdingRegisters = if (addressesChanged) emptyList() else it.holdingRegisters,
                hasData = if (addressesChanged) false else it.hasData,
                lastUpdate = if (addressesChanged) null else it.lastUpdate,
            )
        }
        if (addressesChanged && _state.value.connected) {
            stopPolling()
            scope.launch { if (pollOnce(showError = true)) startPolling() }
        } else if (_state.value.connected) {
            if (autoRefresh) startPolling() else stopPolling()
        }
    }

    fun setAutoRefresh(enabled: Boolean) {
        autoRefresh = enabled
        _state.update { it.copy(autoRefresh = enabled) }
        if (_state.value.connected) {
            if (enabled) startPolling() else stopPolling()
        }
    }

    fun connect(ip: String, portValue: Int, unit: Int) {
        val current = _state.value
        if (current.connected || current.connecting || current.reconnecting) return
        host = ip
        port = portValue
        unitId = unit
        manualDisconnect = false
        reconnectJob?.cancel()
        reconnectJob = null
        val gen = generation.incrementAndGet()
        _state.update { it.copy(connecting = true, reconnecting = false) }
        log(LogLevel.INFO, "تلاش برای اتصال به $ip:$portValue (Unit $unit)")
        scope.launch {
            val established = try {
                lifecycleMutex.withLock {
                    if (generation.get() != gen) return@withLock false
                    client.connect(host, port, unitId)
                    if (generation.get() != gen) {
                        client.disconnect()
                        return@withLock false
                    }
                    _state.update {
                        it.copy(
                            connected = true,
                            connecting = false,
                            reconnecting = false,
                            endpoint = "$host:$port",
                            hasData = false,
                            lastUpdate = null,
                        )
                    }
                    log(LogLevel.SUCCESS, "اتصال به $host:$port برقرار شد")
                    emit("اتصال به $host:$port برقرار شد")
                    true
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (generation.get() == gen) {
                    _state.update { it.copy(connected = false, connecting = false) }
                    log(LogLevel.ERROR, "اتصال به $host:$port ناموفق بود: ${e.message ?: "خطای نامشخص"}")
                    emit(e.message ?: "اتصال ناموفق بود")
                }
                return@launch
            }
            if (!established || generation.get() != gen) return@launch
            startForegroundServiceSafe()
            if (pollOnce(showError = true)) startPolling()
        }
    }

    fun disconnect() {
        val current = _state.value
        val wasActive = current.connected || current.connecting || current.reconnecting
        manualDisconnect = true
        val gen = generation.incrementAndGet()
        reconnectJob?.cancel()
        reconnectJob = null
        stopPolling()
        _state.update {
            it.copy(
                connected = false,
                connecting = false,
                reconnecting = false,
                hasData = false,
                writing = false,
            )
        }
        if (wasActive) {
            log(LogLevel.INFO, if (current.reconnecting) "تلاش مجدد اتصال متوقف شد" else "اتصال به PLC قطع شد")
            emit("اتصال قطع شد")
        }
        scope.launch {
            lifecycleMutex.withLock {
                if (generation.get() == gen) client.disconnect()
            }
            if (generation.get() == gen) PlcPollingService.stop(context)
        }
    }

    fun refreshNow() {
        if (!_state.value.connected) {
            emit("ابتدا به PLC متصل شوید")
            return
        }
        scope.launch { pollOnce(showError = true) }
    }

    fun toggleCoil(index: Int) {
        val current = _state.value
        val previous = current.coils.getOrNull(index) ?: return
        if (!current.connected) {
            emit("ابتدا به PLC متصل شوید")
            return
        }
        setCoil(addresses.coilStart + index, !previous, label = null)
    }

    fun setCoil(address: Int, target: Boolean, label: String?) {
        val current = _state.value
        if (!current.connected) {
            emit("ابتدا به PLC متصل شوید")
            return
        }
        val index = address - addresses.coilStart
        val inside = index in 0 until addresses.coilCount && index in current.coils.indices
        val previous = if (inside) current.coils[index] else null
        if (inside) {
            _state.update { state ->
                state.copy(coils = state.coils.toMutableList().also { it[index] = target })
            }
        }
        scope.launch {
            try {
                client.writeSingleCoil(address, target)
                val who = label?.let { "«$it»" } ?: "Coil $address"
                emit("$who ${if (target) "روشن" else "خاموش"} شد")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (inside && previous != null) {
                    _state.update { state ->
                        state.copy(
                            coils = state.coils.toMutableList().also {
                                if (index in it.indices) it[index] = previous
                            },
                        )
                    }
                }
                val failMessage = "نوشتن خروجی ناموفق: ${e.message}"
                emit(failMessage)
                log(LogLevel.ERROR, "نوشتن خروجی $address ناموفق بود: ${e.message}")
                if (e is ModbusException && e.exceptionCode == null) {
                    handleConnectionLost(e.message ?: "خطای ارتباط")
                }
            }
        }
    }

    fun writeRegister(
        type: RegisterValueType,
        address: Int,
        rawValue: String,
        successMessage: String? = null,
        label: String? = null,
    ) {
        val current = _state.value
        if (!current.connected) {
            emit("ابتدا به PLC متصل شوید")
            return
        }
        if (current.writing) return
        if (address !in 0..65535) {
            emit("آدرس رجیستر باید بین 0 تا 65535 باشد")
            log(LogLevel.WARN, "نوشتن ناموفق: آدرس رجیستر $address خارج از محدوده است")
            return
        }
        val words = RegisterCodec.encode(type, rawValue).getOrElse {
            val message = it.message ?: "مقدار واردشده نامعتبر است"
            emit(message)
            log(LogLevel.WARN, "نوشتن ناموفق در آدرس $address: $message")
            return
        }
        if (address + words.size > 65536) {
            val message = "محدوده آدرس از فضای Modbus بیرون می‌زند"
            emit(message)
            log(LogLevel.WARN, "نوشتن ناموفق در آدرس $address: $message")
            return
        }

        _state.update { it.copy(writing = true) }
        scope.launch {
            try {
                writeHoldingRangeAware(address, words, label)
                emit(successMessage ?: "${type.title} در آدرس $address نوشته شد")
            } catch (e: CancellationException) {
                throw e
            } catch (e: ModbusException) {
                if (e.exceptionCode == 2) {
                    clampHoldingWindow()
                    val message = unsupportedWriteMessage(address, words.size, label)
                    emit(message)
                    log(LogLevel.WARN, message)
                } else {
                    emit("نوشتن ناموفق: ${e.message}")
                    log(LogLevel.ERROR, "نوشتن در آدرس $address ناموفق بود: ${e.message}")
                    if (e.exceptionCode == null) handleConnectionLost(e.message ?: "خطای ارتباط")
                }
            } catch (e: Exception) {
                emit("نوشتن ناموفق: ${e.message}")
                log(LogLevel.ERROR, "نوشتن در آدرس $address ناموفق بود: ${e.message}")
            } finally {
                _state.update { it.copy(writing = false) }
            }
        }
    }

    /**
     * A write that reaches outside the holding window learned from polling is
     * probed first: the PLC may since have been reprogrammed with a larger
     * MB_HOLD_REG area, in which case the window grows and the write proceeds.
     * Otherwise the window is clamped and the user gets the exact missing words
     * instead of a raw Modbus exception.
     */
    private suspend fun writeHoldingRangeAware(address: Int, words: List<Int>, label: String?) {
        val a = addresses
        val requiredEnd = address + words.size
        if (address >= a.hrStart && requiredEnd <= a.hrStart + a.hrCount) {
            writeHoldingWords(address, words)
            return
        }
        val probeStart = minOf(a.hrStart, address)
        val spanNeeded = requiredEnd - probeStart
        val maxValid = maxValidCount(PollArea.HR, probeStart, maxOf(spanNeeded, a.hrCount))
        if (maxValid >= spanNeeded) {
            val expanded = a.copy(
                hrBase = SiemensAddress.formatHoldingWord(probeStart).removePrefix("%"),
                hrCount = spanNeeded,
            )
            addresses = expanded
            onAddressesAdjusted?.invoke(expanded)
            writeHoldingWords(address, words)
            return
        }
        if (probeStart == a.hrStart && maxValid < a.hrCount) {
            val clamped = a.copy(hrCount = maxValid)
            addresses = clamped
            onAddressesAdjusted?.invoke(clamped)
        }
        emit(unsupportedWriteMessage(address, words.size, label))
    }

    private suspend fun clampHoldingWindow() {
        val a = addresses
        if (a.hrCount <= 0) return
        val maxValid = maxValidCount(PollArea.HR, a.hrStart, a.hrCount)
        if (maxValid < a.hrCount) {
            val clamped = a.copy(hrCount = maxValid)
            addresses = clamped
            onAddressesAdjusted?.invoke(clamped)
            _state.update { it.copy(holdingRegisters = emptyList()) }
        }
    }

    private fun unsupportedWriteMessage(address: Int, wordCount: Int, label: String?): String {
        val a = addresses
        val lastWord = address + wordCount - 1
        val who = label?.let { "«$it»" } ?: "مقدار"
        val available = if (a.hrCount > 0) {
            "PLC فعلی فقط HR${a.hrStart}..HR${a.hrStart + a.hrCount - 1} " +
                "(%DBW${a.hrStart * 2}..%DBW${(a.hrStart + a.hrCount) * 2 - 2}) را پشتیبانی می‌کند"
        } else {
            "هیچ کلمه‌ای در ناحیهٔ Holding پذیرفته نمی‌شود"
        }
        return "نوشتن $who ممکن نیست: به HR$address..HR$lastWord نیاز دارد اما $available؛ " +
            "ناحیهٔ MB_HOLD_REG در TIA را حداقل به ${lastWord + 1} کلمه گسترش دهید و دوباره تلاش کنید."
    }

    /**
     * FC23 writes the value and returns the fresh holding-register block in one
     * transaction. Falls back to FC6/FC16 + FC3 when the server rejects FC23.
     */
    private suspend fun writeHoldingWords(address: Int, words: List<Int>) {
        val current = _state.value
        val canCombine = !fc23Unsupported &&
            current.connected &&
            current.autoRefresh &&
            words.size in 1..121 &&
            addresses.hrCount in 1..125
        if (canCombine) {
            try {
                val registers = client.readWriteMultipleRegisters(
                    writeAddress = address,
                    writeValues = words.toIntArray(),
                    readAddress = addresses.hrStart,
                    readCount = addresses.hrCount,
                )
                _state.update {
                    it.copy(holdingRegisters = registers.toList(), lastUpdate = timestamp())
                }
                return
            } catch (e: ModbusException) {
                if (e.exceptionCode != 1) throw e
                fc23Unsupported = true
            }
        }
        if (words.size == 1) {
            client.writeSingleRegister(address, words[0])
        } else {
            client.writeMultipleRegisters(address, words.toIntArray())
        }
        refreshHoldingRegisters()
    }

    private fun startPolling() {
        pollJob?.cancel()
        val current = _state.value
        if (!current.connected || !autoRefresh) return
        pollJob = scope.launch {
            while (isActive && client.isConnected) {
                delay(pollIntervalMs.toLong())
                if (!pollOnce(showError = true)) break
            }
        }
    }

    private fun stopPolling() {
        pollJob?.cancel()
        pollJob = null
    }

    private suspend fun pollOnce(showError: Boolean): Boolean {
        val gen = generation.get()
        if (!client.isConnected) {
            handleConnectionLost("اتصال به PLC برقرار نیست", gen)
            return false
        }
        val a = addresses
        val failed = LinkedHashMap<PollArea, ModbusException>()

        suspend fun <T> tryRead(area: PollArea, block: suspend () -> List<T>): List<T>? =
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: ModbusException) {
                if (e.exceptionCode == null) throw e
                failed[area] = e
                null
            }

        return try {
            val coils = if (a.coilCount > 0) {
                tryRead(PollArea.COIL) { client.readCoils(a.coilStart, a.coilCount).toList() }
            } else {
                emptyList()
            }
            val inputs = if (a.diCount > 0) {
                tryRead(PollArea.DI) { client.readDiscreteInputs(a.diStart, a.diCount).toList() }
            } else {
                emptyList()
            }
            val inputRegisters = if (a.irCount > 0) {
                tryRead(PollArea.IR) { client.readInputRegisters(a.irStart, a.irCount).toList() }
            } else {
                emptyList()
            }
            val holdingRegisters = if (a.hrCount > 0) {
                tryRead(PollArea.HR) { client.readHoldingRegisters(a.hrStart, a.hrCount).toList() }
            } else {
                emptyList()
            }

            if (generation.get() != gen) return false
            val didRead = (a.coilCount > 0 && coils != null) ||
                (a.diCount > 0 && inputs != null) ||
                (a.irCount > 0 && inputRegisters != null) ||
                (a.hrCount > 0 && holdingRegisters != null)

            _state.update {
                it.copy(
                    coils = coils ?: it.coils,
                    discreteInputs = inputs ?: it.discreteInputs,
                    inputRegisters = inputRegisters ?: it.inputRegisters,
                    holdingRegisters = holdingRegisters ?: it.holdingRegisters,
                    hasData = it.hasData || didRead,
                    connected = true,
                    reconnecting = false,
                    lastUpdate = if (didRead) timestamp() else it.lastUpdate,
                )
            }
            if (failed.isNotEmpty()) {
                handleInvalidAreas(failed, a, showError)
            }
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: ModbusException) {
            handleConnectionLost(e.message ?: "خطای ارتباط", gen)
            false
        } catch (e: Exception) {
            handleConnectionLost(e.message ?: "خطای نامشخص", gen)
            false
        }
    }

    /**
     * An exception response for one area does not mean the whole poll failed.
     * If the PLC rejects the range (code 2) the count is binary-searched down to
     * the last valid address so polling continues with the largest usable block.
     */
    private suspend fun handleInvalidAreas(
        failed: Map<PollArea, ModbusException>,
        snapshot: AddressConfig,
        showError: Boolean,
    ) {
        var adjusted = addresses
        var changed = false
        failed.forEach { (area, error) ->
            if (error.exceptionCode != 2) {
                if (showError && reportedAreaErrors.add(area.name)) {
                    val message = "${area.title}: ${error.message}"
                    emit(message)
                    log(LogLevel.WARN, message)
                }
                return@forEach
            }
            val requested = snapshot.countFor(area)
            val maxValid = maxValidCount(area, snapshot.startFor(area), requested)
            if (maxValid < requested) {
                adjusted = adjusted.withCount(area, maxValid)
                changed = true
                reportedAreaErrors.remove(area.name)
                val message = if (maxValid == 0) {
                    "محدودهٔ ${area.title} روی PLC معتبر نیست؛ این ناحیه غیرفعال شد"
                } else {
                    "محدودهٔ ${area.title} روی PLC کامل پشتیبانی نمی‌شود؛ " +
                        "تعداد از $requested به $maxValid کاهش یافت"
                }
                emit(message)
                log(LogLevel.WARN, message)
            } else if (showError && reportedAreaErrors.add(area.name)) {
                val message = "${area.title}: ${error.message}"
                emit(message)
                log(LogLevel.WARN, message)
            }
        }
        if (changed) {
            addresses = adjusted
            onAddressesAdjusted?.invoke(adjusted)
        }
    }

    private suspend fun maxValidCount(area: PollArea, start: Int, requested: Int): Int {
        if (requested <= 0) return 0

        suspend fun works(count: Int): Boolean = try {
            when (area) {
                PollArea.COIL -> client.readCoils(start, count)
                PollArea.DI -> client.readDiscreteInputs(start, count)
                PollArea.IR -> client.readInputRegisters(start, count)
                PollArea.HR -> client.readHoldingRegisters(start, count)
            }
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: ModbusException) {
            if (e.exceptionCode == null) throw e
            false
        }

        if (!works(1)) return 0
        var low = 1
        var high = requested
        while (low < high) {
            val mid = (low + high + 1) / 2
            if (works(mid)) low = mid else high = mid - 1
        }
        return low
    }

    private suspend fun refreshHoldingRegisters() {
        val current = _state.value
        if (!current.connected) return
        runCatching {
            client.readHoldingRegisters(addresses.hrStart, addresses.hrCount).toList()
        }.onSuccess { registers ->
            _state.update { it.copy(holdingRegisters = registers, lastUpdate = timestamp()) }
        }
    }

    private fun handleConnectionLost(reason: String, gen: Long = generation.get()) {
        stopPolling()
        if (manualDisconnect || generation.get() != gen) return
        if (!_state.value.connected) return
        _state.update {
            it.copy(connected = false, connecting = false, reconnecting = true, hasData = false)
        }
        log(LogLevel.ERROR, "ارتباط قطع شد: $reason")
        emit("ارتباط قطع شد ($reason)؛ تلاش مجدد خودکار...")
        scheduleReconnect(gen)
    }

    private fun scheduleReconnect(gen: Long) {
        if (manualDisconnect) return
        reconnectJob?.cancel()
        reconnectJob = scope.launch {
            var waitMs = 1000L
            var attempt = 0
            var lastLogAt = 0L
            while (isActive && !manualDisconnect && generation.get() == gen) {
                delay(waitMs)
                if (manualDisconnect || generation.get() != gen) return@launch
                try {
                    val ok = lifecycleMutex.withLock {
                        if (manualDisconnect || generation.get() != gen) return@withLock false
                        client.connect(host, port, unitId)
                        if (manualDisconnect || generation.get() != gen) {
                            client.disconnect()
                            return@withLock false
                        }
                        _state.update {
                            it.copy(
                                connected = true,
                                connecting = false,
                                reconnecting = false,
                                hasData = false,
                                lastUpdate = null,
                            )
                        }
                        true
                    }
                    if (!ok) return@launch
                    log(LogLevel.SUCCESS, "اتصال مجدد به $host:$port برقرار شد")
                    emit("اتصال مجدد به PLC برقرار شد")
                    startForegroundServiceSafe()
                    startPolling()
                    return@launch
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    attempt++
                    val now = System.currentTimeMillis()
                    if (attempt == 1 || now - lastLogAt >= 60_000L) {
                        lastLogAt = now
                        log(
                            LogLevel.WARN,
                            "تلاش مجدد اتصال به $host:$port ناموفق بود: ${e.message ?: "خطای نامشخص"}",
                        )
                    }
                    waitMs = (waitMs * 2).coerceAtMost(MAX_RETRY_MS)
                }
            }
        }
    }

    private fun startForegroundServiceSafe() {
        if (!_state.value.connected) return
        runCatching { PlcPollingService.start(context) }
    }

    private fun timestamp(): String =
        SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())

    private fun emit(message: String) {
        _events.tryEmit(message)
    }
}
