package com.mojtabaprj.plcmodbus.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.mojtabaprj.plcmodbus.MonitorArea
import com.mojtabaprj.plcmodbus.MonitorTag
import com.mojtabaprj.plcmodbus.PlcUiState
import com.mojtabaprj.plcmodbus.PlcViewModel
import com.mojtabaprj.plcmodbus.SiemensAddress
import com.mojtabaprj.plcmodbus.TagArea
import com.mojtabaprj.plcmodbus.decodeMonitorTag
import com.mojtabaprj.plcmodbus.tagKey

private val TAB_TITLES = listOf("خروجی", "ورودی", "آنالوگ", "حافظه", "تگ‌ها", "لاگ")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlcScreen(viewModel: PlcViewModel = viewModel()) {
    val state by viewModel.state.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }

    var showGuide by rememberSaveable { mutableStateOf(false) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var showProfiles by rememberSaveable { mutableStateOf(false) }
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var writeAddress by remember { mutableStateOf<Int?>(null) }
    var tagTarget by remember { mutableStateOf<Pair<TagArea, Int>?>(null) }
    var writeTagTarget by remember { mutableStateOf<MonitorTag?>(null) }
    var editTagTarget by remember { mutableStateOf<MonitorTag?>(null) }

    val context = LocalContext.current
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { }
    val connectWithPermission = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        viewModel.connect()
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri != null) viewModel.exportProfiles(uri)
    }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) viewModel.importProfiles(uri)
    }
    val importTagsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) viewModel.importTagTable(uri)
    }

    LaunchedEffect(Unit) {
        viewModel.events.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("PLC I/O TEST", style = MaterialTheme.typography.titleLarge)
                        Text(
                            buildString {
                                append(state.activeProfileName)
                                if (state.monitorTags.isNotEmpty()) {
                                    append(" • ${state.monitorTags.size} تگ TIA")
                                }
                                append(" • S7-1200 / S7-1500 • Modbus TCP")
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                ),
                actions = {
                    IconButton(onClick = { showProfiles = true }) {
                        Icon(Icons.Default.Person, contentDescription = "پروفایل‌ها")
                    }
                    IconButton(onClick = { showGuide = true }) {
                        Icon(Icons.Default.Info, contentDescription = "راهنما")
                    }
                    IconButton(onClick = { showSettings = true }) {
                        Icon(Icons.Default.Settings, contentDescription = "تنظیمات")
                    }
                    IconButton(
                        onClick = {
                            viewModel.shutdown()
                            val activity = context.findActivity()
                            activity?.finishAndRemoveTask() ?: activity?.finish()
                        },
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ExitToApp, contentDescription = "خروج")
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 12.dp),
        ) {
            ConnectionCard(
                state = state,
                onConfigChange = viewModel::updateConfig,
                onConnect = connectWithPermission,
                onDisconnect = viewModel::disconnect,
                onOpenGuide = { showGuide = true },
            )

            if (state.connected) {
                DataToolbar(
                    state = state,
                    onRefresh = viewModel::refreshNow,
                    onAutoRefresh = viewModel::setAutoRefresh,
                )
            } else {
                Spacer(Modifier.height(6.dp))
            }

            PlcTabBar(
                selectedIndex = selectedTab,
                onSelect = { selectedTab = it },
            )

            Spacer(Modifier.height(6.dp))
            Box(Modifier.weight(1f)) {
                when (selectedTab) {
                    0 -> CoilsTab(
                        state = state,
                        onToggle = viewModel::toggleCoil,
                        onToggleTag = { tag, target -> viewModel.toggleMonitorCoil(tag, target) },
                        onEditTag = { tag -> editTagTarget = tag },
                    )
                    1 -> DiscreteInputsTab(
                        state = state,
                        onEditTag = { tag -> editTagTarget = tag },
                    )
                    2 -> AnalogTab(
                        state = state,
                        onWriteHolding = { address -> writeAddress = address },
                        onEditTag = { area, address -> tagTarget = area to address },
                        onEditMonitorTag = { tag -> editTagTarget = tag },
                    )
                    3 -> MemoryTab(
                        state = state,
                        onWrite = viewModel::writeRegister,
                        onWriteTag = { tag -> writeTagTarget = tag },
                        onEditMonitorTag = { tag -> editTagTarget = tag },
                    )
                    4 -> TagsTab(
                        state = state,
                        onImport = {
                            importTagsLauncher.launch(
                                arrayOf(
                                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                                    "text/csv",
                                    "text/comma-separated-values",
                                    "text/plain",
                                    "application/octet-stream",
                                ),
                            )
                        },
                        onClear = viewModel::clearMonitorTags,
                        onToggleCoil = { tag, target -> viewModel.toggleMonitorCoil(tag, target) },
                        onWriteTag = { tag -> writeTagTarget = tag },
                        onEditTag = { tag -> editTagTarget = tag },
                    )
                    else -> LogTab(
                        logs = state.logs,
                        onClear = viewModel::clearLog,
                    )
                }
            }
        }
    }

    if (showGuide) {
        GuideDialog(onDismiss = { showGuide = false })
    }

    if (showSettings) {
        SettingsDialog(
            addresses = state.addresses,
            pollIntervalMs = state.pollIntervalMs,
            autoRefresh = state.autoRefresh,
            onDismiss = { showSettings = false },
            onApply = { addresses, poll, auto ->
                val error = viewModel.applySettings(addresses, poll, auto)
                if (error == null) writeAddress = null
                error
            },
        )
    }

    writeAddress?.let { address ->
        val initial = state.holdingRegisters.getOrNull(address - state.addresses.hrStart) ?: 0
        WriteRegisterDialog(
            address = address,
            initialValue = initial,
            connected = state.connected,
            writing = state.writing,
            onDismiss = { writeAddress = null },
            onWrite = viewModel::writeRegister,
        )
    }

    if (showProfiles) {
        ProfilesDialog(
            profiles = state.profiles,
            activeId = state.activeProfileId,
            onActivate = viewModel::activateProfile,
            onCreate = viewModel::createProfile,
            onRename = viewModel::renameProfile,
            onDelete = viewModel::deleteProfile,
            onBackup = {
                showProfiles = false
                exportLauncher.launch("plc-profiles-backup.json")
            },
            onRestore = {
                importLauncher.launch(
                    arrayOf("application/json", "text/plain", "application/octet-stream"),
                )
            },
            onDismiss = { showProfiles = false },
        )
    }

    tagTarget?.let { (area, address) ->
        val rawValue = when (area) {
            TagArea.IR -> state.inputRegisters.getOrNull(address - state.addresses.irStart)
            TagArea.HR -> state.holdingRegisters.getOrNull(address - state.addresses.hrStart)
        } ?: 0
        val label = when (area) {
            TagArea.IR -> "${SiemensAddress.formatInputWord(address)} • IR $address"
            TagArea.HR -> "${SiemensAddress.formatHoldingWord(address)} • HR $address"
        }
        AnalogTagDialog(
            title = label,
            rawValue = rawValue,
            existing = state.tags[tagKey(area, address)],
            onDismiss = { tagTarget = null },
            onSave = { tag ->
                viewModel.setTag(area, address, tag)
                tagTarget = null
            },
        )
    }

    writeTagTarget?.let { tag ->
        val analog = when (tag.area) {
            MonitorArea.IR -> state.tags[tagKey(TagArea.IR, tag.address)]
            MonitorArea.HR -> state.tags[tagKey(TagArea.HR, tag.address)]
            else -> null
        }
        val initial = when {
            !state.hasData -> ""
            tag.isDoubleWord -> decodeMonitorTag(
                tag = tag,
                addresses = state.addresses,
                coils = state.coils,
                discreteInputs = state.discreteInputs,
                inputRegisters = state.inputRegisters,
                holdingRegisters = state.holdingRegisters,
            ).orEmpty()
            else -> state.holdingRegisters
                .getOrNull(tag.address - state.addresses.hrStart)
                ?.toString()
                .orEmpty()
        }
        MonitorTagWriteDialog(
            tag = tag,
            initialText = initial,
            scaledNote = analog != null,
            connected = state.connected,
            writing = state.writing,
            onDismiss = { writeTagTarget = null },
            onWrite = { raw -> viewModel.writeMonitorTag(tag, raw) },
        )
    }

    editTagTarget?.let { tag ->
        val analog = when (tag.area) {
            MonitorArea.IR -> state.tags[tagKey(TagArea.IR, tag.address)]
            MonitorArea.HR -> state.tags[tagKey(TagArea.HR, tag.address)]
            else -> null
        }
        MonitorTagDialog(
            tag = tag,
            existingAnalog = analog,
            onDismiss = { editTagTarget = null },
            onSave = { name, dataType, newAnalog ->
                viewModel.updateMonitorTag(tag, name, dataType, newAnalog)
            },
        )
    }
}

@Composable
private fun ConnectionCard(
    state: PlcUiState,
    onConfigChange: (String, String, String) -> Unit,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onOpenGuide: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        if (state.connected) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StatusDot(active = true)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        "متصل",
                        style = MaterialTheme.typography.titleMedium,
                        color = ConnectedGreen,
                    )
                    Text(
                        "${state.config.ip}:${state.config.port} • Unit ${state.config.unitId}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontFamily = FontFamily.Monospace,
                    )
                }
                OutlinedButton(onClick = onDisconnect) {
                    Text("قطع")
                }
            }
        } else {
            Column(Modifier.padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StatusDot(active = false)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        when {
                            state.connecting -> "در حال اتصال به PLC..."
                            state.reconnecting -> "قطع ارتباط؛ تلاش مجدد خودکار"
                            else -> "اتصال به PLC"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f),
                    )
                    if (state.reconnecting) {
                        OutlinedButton(onClick = onDisconnect) {
                            Text("توقف")
                        }
                    } else {
                        TextButton(onClick = onOpenGuide) {
                            Text("راهنما")
                        }
                    }
                }
                if (state.reconnecting) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "${state.config.ip}:${state.config.port} • تلاش مجدد با فاصلهٔ فزاینده (۱ تا ۳۰ ثانیه)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontFamily = FontFamily.Monospace,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "پُلینگ پس از برقراری ارتباط خودکار از سر گرفته می‌شود.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = state.config.ip,
                            onValueChange = {
                                onConfigChange(it, state.config.port, state.config.unitId)
                            },
                            modifier = Modifier.weight(1.7f),
                            label = { Text("IP PLC") },
                            placeholder = { Text("192.168.0.1") },
                            singleLine = true,
                            enabled = !state.connecting,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                            textStyle = MaterialTheme.typography.bodyMedium.copy(
                                fontFamily = FontFamily.Monospace,
                            ),
                        )
                        OutlinedTextField(
                            value = state.config.port,
                            onValueChange = {
                                onConfigChange(
                                    state.config.ip,
                                    it.filter { ch -> ch.isDigit() }.take(5),
                                    state.config.unitId,
                                )
                            },
                            modifier = Modifier.weight(0.7f),
                            label = { Text("پورت") },
                            singleLine = true,
                            enabled = !state.connecting,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            textStyle = MaterialTheme.typography.bodyMedium.copy(
                                fontFamily = FontFamily.Monospace,
                            ),
                        )
                        OutlinedTextField(
                            value = state.config.unitId,
                            onValueChange = {
                                onConfigChange(
                                    state.config.ip,
                                    state.config.port,
                                    it.filter { ch -> ch.isDigit() }.take(3),
                                )
                            },
                            modifier = Modifier.weight(0.75f),
                            label = { Text("Unit") },
                            singleLine = true,
                            enabled = !state.connecting,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            textStyle = MaterialTheme.typography.bodyMedium.copy(
                                fontFamily = FontFamily.Monospace,
                            ),
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = onConnect,
                        enabled = !state.connecting,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        if (state.connecting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                            Spacer(Modifier.width(8.dp))
                        }
                        Text(if (state.connecting) "در حال اتصال..." else "اتصال")
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Unit ID باید با MB_UNIT_ID در PLC یکسان باشد.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun DataToolbar(
    state: PlcUiState,
    onRefresh: () -> Unit,
    onAutoRefresh: (Boolean) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = state.lastUpdate?.let { "آخرین به‌روزرسانی: $it" } ?: "در انتظار داده...",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            "خودکار",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Switch(
            checked = state.autoRefresh,
            onCheckedChange = onAutoRefresh,
            modifier = Modifier.padding(horizontal = 2.dp),
        )
        IconButton(onClick = onRefresh) {
            Icon(
                Icons.Default.Refresh,
                contentDescription = "به‌روزرسانی",
                tint = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
private fun PlcTabBar(selectedIndex: Int, onSelect: (Int) -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(48.dp)
                .selectableGroup(),
        ) {
            TAB_TITLES.forEachIndexed { index, title ->
                val selected = index == selectedIndex
                val textColor by animateColorAsState(
                    targetValue = if (selected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    label = "tabTextColor",
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .selectable(
                            selected = selected,
                            role = Role.Tab,
                            onClick = { onSelect(index) },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        title,
                        maxLines = 1,
                        color = textColor,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        style = MaterialTheme.typography.titleSmall,
                    )
                    if (selected) {
                        Box(
                            Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth(0.55f)
                                .height(3.dp)
                                .clip(RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp))
                                .background(MaterialTheme.colorScheme.primary),
                        )
                    }
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    }
}

private fun Context.findActivity(): Activity? {
    var current: Context = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}
