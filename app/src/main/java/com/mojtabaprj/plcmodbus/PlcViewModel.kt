package com.mojtabaprj.plcmodbus

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.mojtabaprj.plcmodbus.modbus.RegisterValueType
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.UUID

data class ConnectionConfig(
    val ip: String = "192.168.0.1",
    val port: String = "502",
    val unitId: String = "1",
)

data class AddressConfig(
    val coilBase: String = "Q0.0",
    val coilCount: Int = 16,
    val diBase: String = "I0.0",
    val diCount: Int = 16,
    val irBase: String = "IW0",
    val irCount: Int = 8,
    val hrBase: String = "DBW0",
    val hrCount: Int = 16,
) {
    val coilStart: Int get() = SiemensAddress.parseBit(coilBase, 'Q').getOrDefault(0)
    val diStart: Int get() = SiemensAddress.parseBit(diBase, 'I').getOrDefault(0)
    val irStart: Int get() = SiemensAddress.parseInputWord(irBase).getOrDefault(0)
    val hrStart: Int get() = SiemensAddress.parseHoldingWord(hrBase).getOrDefault(0)

    fun validationError(): String? {
        SiemensAddress.parseBit(coilBase, 'Q').exceptionOrNull()?.let {
            return "آدرس پایهٔ خروجی دیجیتال نامعتبر است: ${it.message}"
        }
        if (coilCount !in 0..2000) return "تعداد خروجی دیجیتال باید بین 0 تا 2000 باشد (0 = غیرفعال)"
        if (coilStart + coilCount > SiemensAddress.MAX_MODBUS_ADDRESS + 1) {
            return "محدودهٔ خروجی دیجیتال از فضای Modbus بیرون می‌زند"
        }
        SiemensAddress.parseBit(diBase, 'I').exceptionOrNull()?.let {
            return "آدرس پایهٔ ورودی دیجیتال نامعتبر است: ${it.message}"
        }
        if (diCount !in 0..2000) return "تعداد ورودی دیجیتال باید بین 0 تا 2000 باشد (0 = غیرفعال)"
        if (diStart + diCount > SiemensAddress.MAX_MODBUS_ADDRESS + 1) {
            return "محدودهٔ ورودی دیجیتال از فضای Modbus بیرون می‌زند"
        }
        SiemensAddress.parseInputWord(irBase).exceptionOrNull()?.let {
            return "آدرس پایهٔ ورودی آنالوگ نامعتبر است: ${it.message}"
        }
        if (irCount !in 0..125) return "تعداد ورودی آنالوگ باید بین 0 تا 125 باشد (0 = غیرفعال)"
        if (irStart + irCount > SiemensAddress.MAX_MODBUS_ADDRESS + 1) {
            return "محدودهٔ ورودی آنالوگ از فضای Modbus بیرون می‌زند"
        }
        SiemensAddress.parseHoldingWord(hrBase).exceptionOrNull()?.let {
            return "آدرس پایهٔ حافظه (MB_HOLD_REG) نامعتبر است: ${it.message}"
        }
        if (hrCount !in 0..125) return "تعداد Holding Register باید بین 0 تا 125 باشد (0 = غیرفعال)"
        if (hrStart + hrCount > SiemensAddress.MAX_MODBUS_ADDRESS + 1) {
            return "محدودهٔ Holding Register از فضای Modbus بیرون می‌زند"
        }
        return null
    }
}

data class PlcUiState(
    val config: ConnectionConfig = ConnectionConfig(),
    val addresses: AddressConfig = AddressConfig(),
    val connected: Boolean = false,
    val connecting: Boolean = false,
    val reconnecting: Boolean = false,
    val autoRefresh: Boolean = true,
    val pollIntervalMs: Int = 1000,
    val coils: List<Boolean> = emptyList(),
    val discreteInputs: List<Boolean> = emptyList(),
    val inputRegisters: List<Int> = emptyList(),
    val holdingRegisters: List<Int> = emptyList(),
    val hasData: Boolean = false,
    val lastUpdate: String? = null,
    val writing: Boolean = false,
    val tags: Map<String, AnalogTag> = emptyMap(),
    val monitorTags: List<MonitorTag> = emptyList(),
    val profiles: List<ProfileSummary> = emptyList(),
    val activeProfileId: String = "",
    val activeProfileName: String = "",
    val logs: List<LogEntry> = emptyList(),
)

class PlcViewModel(application: Application) : AndroidViewModel(application) {

    private val prefs =
        application.getSharedPreferences("plc_modbus_tester", Context.MODE_PRIVATE)

    private var profiles: List<PlcProfile>
    private var activeProfileId: String

    private val session = PlcSession.get(application)

    private val _state: MutableStateFlow<PlcUiState>

    init {
        val snapshot = loadProfiles()
        profiles = snapshot.profiles
        activeProfileId = snapshot.activeId
        val active = profiles.first { it.id == activeProfileId }
        session.configureRuntime(active.addresses, active.pollIntervalMs, active.autoRefresh)
        _state = MutableStateFlow(
            PlcUiState(
                config = active.config,
                addresses = active.addresses,
                autoRefresh = active.autoRefresh,
                pollIntervalMs = active.pollIntervalMs,
                tags = active.tags,
                monitorTags = active.monitorTags,
                profiles = summaries(),
                activeProfileId = active.id,
                activeProfileName = active.name,
                logs = session.logs.value,
            ),
        )
        session.onAddressesAdjusted = { adjusted ->
            _state.update { it.copy(addresses = adjusted) }
            persist()
        }
        viewModelScope.launch {
            session.state.collect { runtime ->
                _state.update { current ->
                    current.copy(
                        connected = runtime.connected,
                        connecting = runtime.connecting,
                        reconnecting = runtime.reconnecting,
                        coils = runtime.coils,
                        discreteInputs = runtime.discreteInputs,
                        inputRegisters = runtime.inputRegisters,
                        holdingRegisters = runtime.holdingRegisters,
                        hasData = runtime.hasData,
                        lastUpdate = runtime.lastUpdate,
                        writing = runtime.writing,
                        autoRefresh = runtime.autoRefresh,
                        pollIntervalMs = runtime.pollIntervalMs,
                    )
                }
            }
        }
        viewModelScope.launch {
            session.events.collect { _events.tryEmit(it) }
        }
        viewModelScope.launch {
            session.logs.collect { entries ->
                _state.update { it.copy(logs = entries) }
            }
        }
    }

    val state = _state.asStateFlow()

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 32)
    val events = _events.asSharedFlow()

    private fun summaries(): List<ProfileSummary> =
        profiles.map { ProfileSummary(it.id, it.name, it.monitorTags.size) }

    private fun loadProfiles(): ProfilesSnapshot {
        prefs.getString(KEY_PROFILES, null)?.let { json ->
            ProfilesJson.decode(json).getOrNull()?.let { return it }
        }
        val poll = prefs.getInt(KEY_POLL, 1000).let { if (it in 500..5000) it else 1000 }
        val default = PlcProfile(
            id = UUID.randomUUID().toString(),
            name = "پروفایل پیش‌فرض",
            config = ConnectionConfig(
                ip = prefs.getString(KEY_IP, "192.168.0.1") ?: "192.168.0.1",
                port = prefs.getString(KEY_PORT, "502") ?: "502",
                unitId = prefs.getString(KEY_UNIT, "1") ?: "1",
            ),
            addresses = AddressConfig(
                coilBase = prefs.getString(KEY_COIL_BASE, null)
                    ?: SiemensAddress.formatBit('Q', prefs.getInt(LEGACY_KEY_COIL_START, 0)),
                coilCount = prefs.getInt(KEY_COIL_COUNT, 16),
                diBase = prefs.getString(KEY_DI_BASE, null)
                    ?: SiemensAddress.formatBit('I', prefs.getInt(LEGACY_KEY_DI_START, 0)),
                diCount = prefs.getInt(KEY_DI_COUNT, 16),
                irBase = prefs.getString(KEY_IR_BASE, null)
                    ?: SiemensAddress.formatInputWord(prefs.getInt(LEGACY_KEY_IR_START, 0)),
                irCount = prefs.getInt(KEY_IR_COUNT, 8),
                hrBase = prefs.getString(KEY_HR_BASE, null)
                    ?: SiemensAddress.formatHoldingWord(prefs.getInt(LEGACY_KEY_HR_START, 0)),
                hrCount = prefs.getInt(KEY_HR_COUNT, 16),
            ),
            pollIntervalMs = poll,
            autoRefresh = prefs.getBoolean(KEY_AUTO, true),
        )
        return ProfilesSnapshot(listOf(default), default.id)
    }

    private fun persist() {
        val current = _state.value
        profiles = profiles.map { profile ->
            if (profile.id == activeProfileId) {
                profile.copy(
                    config = current.config,
                    addresses = current.addresses,
                    pollIntervalMs = current.pollIntervalMs,
                    autoRefresh = current.autoRefresh,
                    tags = current.tags,
                    monitorTags = current.monitorTags,
                )
            } else {
                profile
            }
        }
        prefs.edit()
            .putString(KEY_PROFILES, ProfilesJson.encode(profiles, activeProfileId))
            .apply()
        val fresh = summaries()
        if (_state.value.profiles != fresh) {
            _state.update { it.copy(profiles = fresh) }
        }
    }

    fun updateConfig(ip: String, port: String, unitId: String) {
        _state.update { it.copy(config = ConnectionConfig(ip = ip, port = port, unitId = unitId)) }
    }

    fun connect() {
        val current = _state.value
        if (current.connected || current.connecting) return
        val ip = current.config.ip.trim()
        val port = current.config.port.toIntOrNull()
        val unitId = current.config.unitId.toIntOrNull()

        if (!IPV4_REGEX.matches(ip)) {
            val message = "آدرس IP معتبر نیست (مثال: 192.168.0.1)"
            log(LogLevel.ERROR, "اتصال ناموفق: $message")
            emit(message)
            return
        }
        if (port == null || port !in 1..65535) {
            val message = "پورت باید بین 1 تا 65535 باشد"
            log(LogLevel.ERROR, "اتصال ناموفق: $message")
            emit(message)
            return
        }
        if (unitId == null || unitId !in 0..255) {
            val message = "Unit ID باید بین 0 تا 255 باشد"
            log(LogLevel.ERROR, "اتصال ناموفق: $message")
            emit(message)
            return
        }

        persist()
        session.configureRuntime(current.addresses, current.pollIntervalMs, current.autoRefresh)
        session.connect(ip, port, unitId)
    }

    fun disconnect() {
        session.disconnect()
    }

    fun clearLog() {
        session.clearLog()
    }

    fun shutdown() {
        log(LogLevel.INFO, "خروج از برنامه")
        session.disconnect()
    }

    fun refreshNow() {
        session.refreshNow()
    }

    fun setAutoRefresh(enabled: Boolean) {
        _state.update { it.copy(autoRefresh = enabled) }
        persist()
        session.setAutoRefresh(enabled)
    }

    fun toggleCoil(index: Int) {
        session.toggleCoil(index)
    }

    fun writeRegister(type: RegisterValueType, address: Int, rawValue: String) {
        session.writeRegister(type, address, rawValue)
    }

    fun toggleMonitorCoil(tag: MonitorTag, target: Boolean) {
        if (tag.area != MonitorArea.COIL) return
        session.setCoil(tag.address, target, tag.name)
    }

    fun writeMonitorTag(tag: MonitorTag, rawValue: String) {
        if (tag.area != MonitorArea.HR) {
            emit("این تگ فقط خواندنی است")
            return
        }
        val type = registerValueTypeFor(tag)
        if (type == null) {
            emit("نوع داده «${tag.dataType}» برای نوشتن پشتیبانی نمی‌شود")
            return
        }
        session.writeRegister(
            type,
            tag.address,
            rawValue,
            successMessage = "تگ «${tag.name}» نوشته شد",
            label = tag.name,
        )
    }

    fun updateMonitorTag(
        original: MonitorTag,
        name: String,
        dataType: String,
        analog: AnalogTag?,
    ) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) {
            emit("نام تگ را وارد کنید")
            return
        }
        val key = "${original.area.name}:${original.address}"
        _state.update { current ->
            var tags = current.tags
            if (original.area == MonitorArea.IR || original.area == MonitorArea.HR) {
                val tagArea = if (original.area == MonitorArea.IR) TagArea.IR else TagArea.HR
                val mapKey = tagKey(tagArea, original.address)
                tags = tags.toMutableMap().also { map ->
                    if (analog == null) map.remove(mapKey) else map[mapKey] = analog.copy(name = trimmed)
                }
            }
            current.copy(
                monitorTags = current.monitorTags.map {
                    if ("${it.area.name}:${it.address}" == key) {
                        it.copy(name = trimmed, dataType = dataType)
                    } else {
                        it
                    }
                },
                tags = tags,
            )
        }
        persist()
        emit("تگ «$trimmed» ذخیره شد")
    }

    fun applySettings(
        addresses: AddressConfig,
        pollIntervalMs: Int,
        autoRefresh: Boolean,
    ): String? {
        addresses.validationError()?.let { return it }
        if (pollIntervalMs !in 500..5000) return "فاصله به‌روزرسانی باید بین 500 تا 5000 میلی‌ثانیه باشد"

        _state.update {
            it.copy(
                addresses = addresses,
                pollIntervalMs = pollIntervalMs,
                autoRefresh = autoRefresh,
            )
        }
        persist()
        session.configureRuntime(addresses, pollIntervalMs, autoRefresh)
        return null
    }

    fun setTag(area: TagArea, address: Int, tag: AnalogTag?) {
        val key = tagKey(area, address)
        _state.update { current ->
            val updated = current.tags.toMutableMap()
            if (tag == null) updated.remove(key) else updated[key] = tag
            current.copy(tags = updated)
        }
        persist()
        emit(if (tag == null) "نام/اسکیل حذف شد" else "نام و اسکیل ذخیره شد")
    }

    fun importTagTable(uri: Uri) {
        viewModelScope.launch {
            val result = runCatching {
                val resolver = getApplication<Application>().contentResolver
                val bytes = resolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: error("امکان خواندن فایل نیست")
                TiaTagParser.parse(bytes, uri.lastPathSegment.orEmpty()).getOrThrow()
            }
            result.onSuccess { parsed ->
                if (parsed.tags.isEmpty()) {
                    emit("هیچ تگ قابل مانیتورینی در فایل پیدا نشد")
                    return@onSuccess
                }
                val merged = LinkedHashMap<String, MonitorTag>()
                val current = _state.value
                current.monitorTags.forEach { merged["${it.area.name}:${it.address}"] = it }
                parsed.tags.forEach { merged["${it.area.name}:${it.address}"] = it }
                val expanded = current.addresses.coveringTags(parsed.tags)
                _state.update {
                    it.copy(monitorTags = merged.values.toList(), addresses = expanded)
                }
                persist()
                if (expanded != current.addresses) {
                    session.configureRuntime(expanded, current.pollIntervalMs, current.autoRefresh)
                }
                val skipped = if (parsed.skipped.isEmpty()) {
                    ""
                } else {
                    "؛ ${parsed.skipped.size} تگ پشتیبانی نشد"
                }
                val profileName = _state.value.activeProfileName
                emit(
                    "${parsed.tags.size} تگ در پروفایل «$profileName» ذخیره شد " +
                        "(مجموع: ${merged.size})$skipped",
                )
            }.onFailure {
                emit("ورود جدول تگ ناموفق: ${it.message}")
                log(LogLevel.ERROR, "ورود جدول تگ ناموفق: ${it.message}")
            }
        }
    }

    fun clearMonitorTags() {
        if (_state.value.monitorTags.isEmpty()) return
        _state.update { it.copy(monitorTags = emptyList()) }
        persist()
        emit("لیست تگ‌های مانیتورینگ پاک شد")
    }

    fun createProfile(name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) {
            emit("نام پروفایل را وارد کنید")
            return
        }
        persist()
        val current = _state.value
        val profile = PlcProfile(
            id = UUID.randomUUID().toString(),
            name = trimmed,
            config = current.config,
            addresses = AddressConfig(),
            pollIntervalMs = current.pollIntervalMs,
            autoRefresh = current.autoRefresh,
            tags = emptyMap(),
            monitorTags = emptyList(),
        )
        profiles = profiles + profile
        activeProfileId = profile.id
        _state.update {
            it.copy(
                addresses = profile.addresses,
                tags = emptyMap(),
                monitorTags = emptyList(),
                profiles = summaries(),
                activeProfileId = profile.id,
                activeProfileName = profile.name,
            )
        }
        persist()
        session.configureRuntime(profile.addresses, profile.pollIntervalMs, profile.autoRefresh)
        emit("پروفایل «$trimmed» ساخته شد؛ فایل تگ‌های TIA را داخل همین پروفایل وارد کنید")
        log(LogLevel.INFO, "پروفایل «$trimmed» ساخته و فعال شد")
        autoConnectActiveProfile()
    }

    fun renameProfile(id: String, newName: String) {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) {
            emit("نام پروفایل را وارد کنید")
            return
        }
        profiles = profiles.map { if (it.id == id) it.copy(name = trimmed) else it }
        _state.update {
            it.copy(
                profiles = summaries(),
                activeProfileName = if (it.activeProfileId == id) trimmed else it.activeProfileName,
            )
        }
        persist()
        emit("نام پروفایل تغییر کرد")
    }

    fun deleteProfile(id: String) {
        if (profiles.size <= 1) {
            emit("حداقل یک پروفایل باید باقی بماند")
            return
        }
        val wasActive = id == activeProfileId
        profiles = profiles.filterNot { it.id == id }
        if (wasActive) {
            val next = profiles.first()
            activeProfileId = next.id
            stopConnectionForProfileSwitch()
            applySnapshotToState(next)
            emit("پروفایل حذف شد؛ پروفایل «${next.name}» فعال شد")
            log(LogLevel.INFO, "پروفایل حذف شد؛ پروفایل «${next.name}» فعال شد")
            persist()
            autoConnectActiveProfile()
            return
        } else {
            _state.update { it.copy(profiles = summaries()) }
            emit("پروفایل حذف شد")
            log(LogLevel.INFO, "پروفایل حذف شد")
        }
        persist()
    }

    fun activateProfile(id: String) {
        val target = profiles.firstOrNull { it.id == id } ?: return
        if (id != activeProfileId) {
            persist()
            activeProfileId = id
            stopConnectionForProfileSwitch()
            applySnapshotToState(target)
            persist()
            emit("پروفایل «${target.name}» فعال شد")
        }
        autoConnectActiveProfile()
    }

    private fun autoConnectActiveProfile() {
        val current = _state.value
        if (current.connected || current.connecting || current.reconnecting) return
        log(
            LogLevel.INFO,
            "پروفایل «${current.activeProfileName}» انتخاب شد؛ اتصال خودکار به " +
                "${current.config.ip}:${current.config.port}",
        )
        connect()
    }

    fun exportProfiles(uri: Uri) {
        viewModelScope.launch {
            runCatching {
                persist()
                val json = ProfilesJson.encode(profiles, activeProfileId, withMetadata = true)
                val resolver = getApplication<Application>().contentResolver
                resolver.openOutputStream(uri)?.use { out ->
                    out.write(json.toByteArray(Charsets.UTF_8))
                } ?: error("امکان نوشتن فایل نیست")
            }.onSuccess {
                emit("پشتیبان‌گیری انجام شد (${profiles.size} پروفایل)")
            }.onFailure {
                emit("پشتیبان‌گیری ناموفق: ${it.message}")
                log(LogLevel.ERROR, "پشتیبان‌گیری ناموفق: ${it.message}")
            }
        }
    }

    fun importProfiles(uri: Uri) {
        viewModelScope.launch {
            val decoded = runCatching {
                val resolver = getApplication<Application>().contentResolver
                val text = resolver.openInputStream(uri)?.use {
                    it.readBytes().toString(Charsets.UTF_8)
                } ?: error("امکان خواندن فایل نیست")
                ProfilesJson.decode(text).getOrThrow()
            }
            decoded.onSuccess { snapshot ->
                stopConnectionForProfileSwitch()
                profiles = snapshot.profiles
                activeProfileId = snapshot.activeId
                applySnapshotToState(profiles.first { it.id == activeProfileId })
                persist()
                emit("بازیابی انجام شد: ${profiles.size} پروفایل")
                log(LogLevel.INFO, "بازیابی پروفایل‌ها انجام شد: ${profiles.size} پروفایل")
                autoConnectActiveProfile()
            }.onFailure {
                emit("بازیابی ناموفق: ${it.message}")
                log(LogLevel.ERROR, "بازیابی ناموفق: ${it.message}")
            }
        }
    }

    private fun applySnapshotToState(profile: PlcProfile) {
        _state.update {
            it.copy(
                config = profile.config,
                addresses = profile.addresses,
                pollIntervalMs = profile.pollIntervalMs,
                autoRefresh = profile.autoRefresh,
                tags = profile.tags,
                monitorTags = profile.monitorTags,
                connected = false,
                connecting = false,
                reconnecting = false,
                hasData = false,
                coils = emptyList(),
                discreteInputs = emptyList(),
                inputRegisters = emptyList(),
                holdingRegisters = emptyList(),
                lastUpdate = null,
                profiles = summaries(),
                activeProfileId = profile.id,
                activeProfileName = profile.name,
            )
        }
        session.configureRuntime(profile.addresses, profile.pollIntervalMs, profile.autoRefresh)
    }

    private fun stopConnectionForProfileSwitch() {
        session.disconnect()
    }

    private fun emit(message: String) {
        _events.tryEmit(message)
    }

    private fun log(level: LogLevel, message: String) {
        session.log(level, message)
    }

    companion object {
        private val IPV4_REGEX = Regex(
            "^((25[0-5]|2[0-4]\\d|[01]?\\d?\\d)\\.){3}(25[0-5]|2[0-4]\\d|[01]?\\d?\\d)$",
        )

        private const val KEY_PROFILES = "profiles_json"
        private const val KEY_IP = "ip"
        private const val KEY_PORT = "port"
        private const val KEY_UNIT = "unit"
        private const val KEY_COIL_BASE = "coil_base"
        private const val KEY_COIL_COUNT = "coil_count"
        private const val KEY_DI_BASE = "di_base"
        private const val KEY_DI_COUNT = "di_count"
        private const val KEY_IR_BASE = "ir_base"
        private const val KEY_IR_COUNT = "ir_count"
        private const val KEY_HR_BASE = "hr_base"
        private const val KEY_HR_COUNT = "hr_count"
        private const val LEGACY_KEY_COIL_START = "coil_start"
        private const val LEGACY_KEY_DI_START = "di_start"
        private const val LEGACY_KEY_IR_START = "ir_start"
        private const val LEGACY_KEY_HR_START = "hr_start"
        private const val KEY_POLL = "poll_ms"
        private const val KEY_AUTO = "auto_refresh"
    }
}
