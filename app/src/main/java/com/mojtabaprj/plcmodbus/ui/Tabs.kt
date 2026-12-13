package com.mojtabaprj.plcmodbus.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Create
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.mojtabaprj.plcmodbus.MonitorArea
import com.mojtabaprj.plcmodbus.MonitorTag
import com.mojtabaprj.plcmodbus.PlcUiState
import com.mojtabaprj.plcmodbus.SiemensAddress
import com.mojtabaprj.plcmodbus.TagArea
import com.mojtabaprj.plcmodbus.decodeMonitorTag
import com.mojtabaprj.plcmodbus.modbus.RegisterCodec
import com.mojtabaprj.plcmodbus.modbus.RegisterValueType
import com.mojtabaprj.plcmodbus.monitorTagAddressLabel
import com.mojtabaprj.plcmodbus.registerValueTypeFor
import com.mojtabaprj.plcmodbus.tagKey

@Composable
fun CoilsTab(
    state: PlcUiState,
    onToggle: (Int) -> Unit,
    onToggleTag: (MonitorTag, Boolean) -> Unit,
    onEditTag: (MonitorTag) -> Unit,
) {
    val tags = state.monitorTags.filter { it.area == MonitorArea.COIL }
    if (tags.isNotEmpty()) {
        MonitorTagList(
            state = state,
            headerTitle = "خروجی‌های دیجیتال (Coil)",
            headerSubtitle = "FC1/FC5 • ${tags.size} تگ واردشده از TIA",
            tags = tags,
            onToggleTag = onToggleTag,
            onWriteTag = null,
            onEditTag = onEditTag,
        )
        return
    }
    Column(Modifier.fillMaxSize()) {
        SectionHeader(
            title = "خروجی‌های دیجیتال (Coil)",
            subtitle = "FC1/FC5 • ناحیه Q در PLC • پایه ${state.addresses.coilBase}",
        )
        if (state.addresses.coilCount == 0) {
            EmptyHint("این ناحیه در تنظیمات غیرفعال شده است (تعداد = 0).")
        } else if (!state.hasData || state.coils.size != state.addresses.coilCount) {
            EmptyHint(
                if (state.connected) {
                    "در حال خواندن مقادیر خروجی از PLC..."
                } else {
                    "برای نمایش مقادیر، ابتدا به PLC متصل شوید"
                },
            )
        } else {
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 16.dp),
            ) {
                itemsIndexed(state.coils) { index, value ->
                    CoilRow(
                        address = state.addresses.coilStart + index,
                        value = value,
                        enabled = state.connected,
                        onToggle = { onToggle(index) },
                    )
                    ThinDivider()
                }
            }
        }
    }
}

@Composable
fun DiscreteInputsTab(state: PlcUiState, onEditTag: (MonitorTag) -> Unit) {
    val tags = state.monitorTags.filter { it.area == MonitorArea.DI }
    if (tags.isNotEmpty()) {
        MonitorTagList(
            state = state,
            headerTitle = "ورودی‌های دیجیتال (Discrete Input)",
            headerSubtitle = "FC2 • ${tags.size} تگ واردشده از TIA",
            tags = tags,
            onToggleTag = null,
            onWriteTag = null,
            onEditTag = onEditTag,
        )
        return
    }
    Column(Modifier.fillMaxSize()) {
        SectionHeader(
            title = "ورودی‌های دیجیتال (Discrete Input)",
            subtitle = "FC2 • ناحیه I در PLC • پایه ${state.addresses.diBase}",
        )
        if (state.addresses.diCount == 0) {
            EmptyHint("این ناحیه در تنظیمات غیرفعال شده است (تعداد = 0).")
        } else if (!state.hasData || state.discreteInputs.size != state.addresses.diCount) {
            EmptyHint(
                if (state.connected) {
                    "در حال خواندن مقادیر ورودی از PLC..."
                } else {
                    "برای نمایش مقادیر، ابتدا به PLC متصل شوید"
                },
            )
        } else {
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 16.dp),
            ) {
                itemsIndexed(state.discreteInputs) { index, value ->
                    DiscreteInputRow(
                        address = state.addresses.diStart + index,
                        value = value,
                    )
                    ThinDivider()
                }
            }
        }
    }
}

@Composable
fun AnalogTab(
    state: PlcUiState,
    onWriteHolding: (Int) -> Unit,
    onEditTag: (TagArea, Int) -> Unit,
    onEditMonitorTag: (MonitorTag) -> Unit,
) {
    val irTags = state.monitorTags.filter { it.area == MonitorArea.IR }
    val hrTags = state.monitorTags.filter { it.area == MonitorArea.HR }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 20.dp),
    ) {
        item {
            SectionHeader(
                title = "ورودی آنالوگ (Input Register)",
                subtitle = if (irTags.isNotEmpty()) {
                    "FC4 • ${irTags.size} تگ واردشده از TIA"
                } else {
                    "FC4 • خواندن کلمات ورودی • پایه ${state.addresses.irBase}"
                },
            )
        }
        if (irTags.isNotEmpty()) {
            if (!state.hasData) {
                item {
                    EmptyHint(
                        if (state.connected) {
                            "در حال خواندن ورودی‌های آنالوگ..."
                        } else {
                            "برای نمایش مقادیر، ابتدا به PLC متصل شوید"
                        },
                    )
                }
            }
            items(irTags) { tag ->
                MonitorTagItem(
                    state = state,
                    tag = tag,
                    onToggleTag = null,
                    onWriteTag = null,
                    onEditTag = onEditMonitorTag,
                )
            }
        } else if (state.addresses.irCount == 0) {
            item {
                EmptyHint("ورودی آنالوگ در تنظیمات غیرفعال شده است (تعداد = 0).")
            }
        } else if (!state.hasData || state.inputRegisters.size != state.addresses.irCount) {
            item {
                EmptyHint(
                    if (state.connected) {
                        "در حال خواندن ورودی‌های آنالوگ..."
                    } else {
                        "برای نمایش مقادیر، ابتدا به PLC متصل شوید"
                    },
                )
            }
        } else {
            itemsIndexed(state.inputRegisters) { index, value ->
                val address = state.addresses.irStart + index
                RegisterRow(
                    label = SiemensAddress.formatInputWord(address),
                    plcLabel = "IR $address",
                    value = value,
                    tag = state.tags[tagKey(TagArea.IR, address)],
                    onEditTag = { onEditTag(TagArea.IR, address) },
                )
                ThinDivider()
            }
        }

        if (hrTags.isEmpty()) {
            item {
                Spacer(Modifier.height(10.dp))
                SectionHeader(
                    title = "حافظه/خروجی آنالوگ (Holding Register)",
                    subtitle = "FC3 • پایه ${state.addresses.hrBase} در MB_HOLD_REG • برای نوشتن، دکمه ویرایش را بزنید",
                )
            }
            if (state.addresses.hrCount == 0) {
                item {
                    EmptyHint("Holding Register در تنظیمات غیرفعال شده است (تعداد = 0).")
                }
            } else if (!state.hasData || state.holdingRegisters.size != state.addresses.hrCount) {
                item {
                    EmptyHint(
                        if (state.connected) {
                            "در حال خواندن Holding Register‌ها..."
                        } else {
                            "برای نمایش مقادیر، ابتدا به PLC متصل شوید"
                        },
                    )
                }
            } else {
                itemsIndexed(state.holdingRegisters) { index, value ->
                    val address = state.addresses.hrStart + index
                    RegisterRow(
                        label = SiemensAddress.formatHoldingWord(address),
                        plcLabel = "HR $address",
                        value = value,
                        tag = state.tags[tagKey(TagArea.HR, address)],
                        onEdit = if (state.connected) {
                            { onWriteHolding(address) }
                        } else {
                            null
                        },
                        onEditTag = { onEditTag(TagArea.HR, address) },
                    )
                    ThinDivider()
                }
            }
        } else {
            item {
                Spacer(Modifier.height(10.dp))
                Text(
                    "تگ‌های Holding Register (${hrTags.size} تگ) در تب «حافظه» نمایش داده می‌شوند.",
                    Modifier.padding(horizontal = 4.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MemoryTab(
    state: PlcUiState,
    onWrite: (RegisterValueType, Int, String) -> Unit,
    onWriteTag: (MonitorTag) -> Unit,
    onEditMonitorTag: (MonitorTag) -> Unit,
) {
    var addressText by rememberSaveable { mutableStateOf("0") }
    var valueText by rememberSaveable { mutableStateOf("") }
    var typeIndex by rememberSaveable { mutableIntStateOf(0) }

    val type = RegisterValueType.entries[typeIndex.coerceIn(0, RegisterValueType.entries.lastIndex)]
    val parsedAddress = SiemensAddress.parseHoldingInput(addressText)
    val address = parsedAddress.getOrNull()
    val hasValue = valueText.isNotBlank()
    val encoded = RegisterCodec.encode(type, valueText)
    val valueError = if (hasValue) encoded.exceptionOrNull()?.message else null
    val addressValid = address != null
    val canWrite = state.connected && addressValid && hasValue && encoded.isSuccess && !state.writing
    val hrTags = state.monitorTags.filter { it.area == MonitorArea.HR }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
    ) {
        if (hrTags.isNotEmpty()) {
            SectionHeader(
                title = "تگ‌های حافظه (Holding Register)",
                subtitle = "FC3 • ${hrTags.size} تگ واردشده از TIA • لمس ردیف = نوشتن",
            )
            if (!state.connected) {
                Text(
                    "برای نمایش و نوشتن مقادیر، ابتدا به PLC متصل شوید.",
                    Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            hrTags.forEach { tag ->
                MonitorTagItem(
                    state = state,
                    tag = tag,
                    onToggleTag = null,
                    onWriteTag = onWriteTag,
                    onEditTag = onEditMonitorTag,
                )
            }
            Spacer(Modifier.height(12.dp))
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        ) {
            Column(Modifier.padding(16.dp)) {
                Text("نوشتن در حافظه PLC", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(10.dp))

                Text(
                    "نوع مقدار",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(6.dp))
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    RegisterValueType.entries.forEachIndexed { index, item ->
                        FilterChip(
                            selected = index == typeIndex,
                            onClick = {
                                typeIndex = index
                                valueText = ""
                            },
                            label = { Text(item.title) },
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    OutlinedTextField(
                        value = addressText,
                        onValueChange = {
                            addressText = it
                                .filter { ch -> ch.isLetterOrDigit() || ch == '.' }
                                .take(14)
                                .uppercase()
                        },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("آدرس حافظه (DBW یا ایندکس)") },
                        placeholder = { Text("DBW10") },
                        singleLine = true,
                        isError = addressText.isNotBlank() && !addressValid,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                        supportingText = {
                            when {
                                addressValid -> Text(
                                    "Holding Register $address • DBW ${address * 2} در MB_HOLD_REG",
                                )

                                addressText.isBlank() -> Text("مثال: DBW10 (معادل HR 5)")

                                else -> Text(
                                    parsedAddress.exceptionOrNull()?.message ?: "آدرس نامعتبر است",
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                        },
                        textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                    )
                }

                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = valueText,
                    onValueChange = { valueText = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("مقدار (${type.title})") },
                    placeholder = { Text(type.hint) },
                    singleLine = true,
                    isError = valueError != null,
                    supportingText = {
                        when {
                            valueError != null -> Text(
                                valueError,
                                color = MaterialTheme.colorScheme.error,
                            )

                            hasValue && encoded.isSuccess -> Text(
                                "تعداد رجیستر نوشته‌شده: ${encoded.getOrThrow().size}",
                            )

                            else -> Text("محدوده مجاز: ${type.hint}")
                        }
                    },
                    textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                )

                Spacer(Modifier.height(16.dp))
                Button(
                    onClick = { if (address != null) onWrite(type, address, valueText) },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = canWrite,
                ) {
                    if (state.writing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                        Spacer(Modifier.size(8.dp))
                    }
                    Text(if (state.writing) "در حال نوشتن..." else "نوشتن در PLC")
                }
                if (!state.connected) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "برای نوشتن، ابتدا به PLC متصل شوید",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        InfoCard(
            title = "نکته‌های نوشتن",
            lines = listOf(
                "آدرس را می‌توانید سی‌یمنسی وارد کنید: DBW10 یعنی پنجمین WORD از ابتدای MB_HOLD_REG (معادل HR 5). ایندکس خالص صفرمبنا هم پذیرفته می‌شود.",
                "مقادیر 32 بیتی (DINT/REAL) در دو رجیستر متوالی و با کلمهٔ پرارزش اول نوشته می‌شوند.",
                "نوشتن مستقیم خروجی آنالوگ (QW) با Modbus ممکن نیست؛ MB_HOLD_REG را بنویسید و در برنامه PLC به QW منتقل کنید.",
                "برای روشن/خاموش کردن خروجی دیجیتال از تب «خروجی» استفاده کنید (FC5).",
            ),
        )
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
fun TagsTab(
    state: PlcUiState,
    onImport: () -> Unit,
    onClear: () -> Unit,
    onToggleCoil: (MonitorTag, Boolean) -> Unit,
    onWriteTag: (MonitorTag) -> Unit,
    onEditTag: (MonitorTag) -> Unit,
) {
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 20.dp),
    ) {
        item {
            SectionHeader(
                title = "لیست مانیتورینگ تگ‌ها",
                subtitle = "ورود جدول تگ TIA Portal (Excel یا CSV) • ${state.monitorTags.size} تگ",
            )
        }
        item {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Button(onClick = onImport, modifier = Modifier.weight(1f)) {
                    Text("ورود از TIA")
                }
                if (state.monitorTags.isNotEmpty()) {
                    OutlinedButton(onClick = onClear) {
                        Text("پاک کردن")
                    }
                }
            }
        }
        if (state.monitorTags.isEmpty()) {
            item {
                EmptyHint(
                    "جدول تگ PLC را از TIA Portal به‌صورت Excel (xlsx) یا CSV خارج کنید و اینجا وارد کنید. همهٔ تگ‌ها با نام خودشان به این لیست اضافه می‌شوند.",
                )
            }
        } else {
            if (!state.connected) {
                item {
                    Text(
                        "برای نمایش و نوشتن مقدار تگ‌ها، ابتدا به PLC متصل شوید.",
                        Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            itemsIndexed(state.monitorTags) { _, tag ->
                val analog = when (tag.area) {
                    MonitorArea.IR -> state.tags[tagKey(TagArea.IR, tag.address)]
                    MonitorArea.HR -> state.tags[tagKey(TagArea.HR, tag.address)]
                    else -> null
                }
                val value = if (state.hasData) {
                    decodeMonitorTag(
                        tag = tag,
                        addresses = state.addresses,
                        coils = state.coils,
                        discreteInputs = state.discreteInputs,
                        inputRegisters = state.inputRegisters,
                        holdingRegisters = state.holdingRegisters,
                        analog = analog,
                    )
                } else {
                    null
                }
                MonitorTagRow(
                    tag = tag,
                    value = value,
                    hasData = state.hasData,
                    connected = state.connected,
                    onToggleCoil = if (tag.area == MonitorArea.COIL) {
                        { target -> onToggleCoil(tag, target) }
                    } else {
                        null
                    },
                    onWrite = if (tag.area == MonitorArea.HR && registerValueTypeFor(tag) != null) {
                        { onWriteTag(tag) }
                    } else {
                        null
                    },
                    onEdit = { onEditTag(tag) },
                )
                ThinDivider()
            }
        }
    }
}

@Composable
private fun MonitorTagList(
    state: PlcUiState,
    headerTitle: String,
    headerSubtitle: String,
    tags: List<MonitorTag>,
    onToggleTag: ((MonitorTag, Boolean) -> Unit)?,
    onWriteTag: ((MonitorTag) -> Unit)?,
    onEditTag: (MonitorTag) -> Unit,
) {
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 16.dp),
    ) {
        item {
            SectionHeader(title = headerTitle, subtitle = headerSubtitle)
        }
        if (!state.connected) {
            item {
                Text(
                    "برای نمایش و نوشتن مقادیر، ابتدا به PLC متصل شوید.",
                    Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        items(tags) { tag ->
            MonitorTagItem(
                state = state,
                tag = tag,
                onToggleTag = onToggleTag,
                onWriteTag = onWriteTag,
                onEditTag = onEditTag,
            )
        }
    }
}

@Composable
private fun MonitorTagItem(
    state: PlcUiState,
    tag: MonitorTag,
    onToggleTag: ((MonitorTag, Boolean) -> Unit)?,
    onWriteTag: ((MonitorTag) -> Unit)?,
    onEditTag: (MonitorTag) -> Unit,
) {
    val analog = when (tag.area) {
        MonitorArea.IR -> state.tags[tagKey(TagArea.IR, tag.address)]
        MonitorArea.HR -> state.tags[tagKey(TagArea.HR, tag.address)]
        else -> null
    }
    val value = if (state.hasData) {
        decodeMonitorTag(
            tag = tag,
            addresses = state.addresses,
            coils = state.coils,
            discreteInputs = state.discreteInputs,
            inputRegisters = state.inputRegisters,
            holdingRegisters = state.holdingRegisters,
            analog = analog,
        )
    } else {
        null
    }
    MonitorTagRow(
        tag = tag,
        value = value,
        hasData = state.hasData,
        connected = state.connected,
        onToggleCoil = if (tag.area == MonitorArea.COIL && onToggleTag != null) {
            { target -> onToggleTag(tag, target) }
        } else {
            null
        },
        onWrite = if (tag.area == MonitorArea.HR && onWriteTag != null && registerValueTypeFor(tag) != null) {
            { onWriteTag(tag) }
        } else {
            null
        },
        onEdit = { onEditTag(tag) },
    )
    ThinDivider()
}

@Composable
private fun MonitorTagRow(
    tag: MonitorTag,
    value: String?,
    hasData: Boolean,
    connected: Boolean,
    onToggleCoil: ((Boolean) -> Unit)?,
    onWrite: (() -> Unit)?,
    onEdit: () -> Unit,
) {
    val clickableToWrite = connected && onWrite != null
    Row(
        Modifier
            .fillMaxWidth()
            .then(
                if (clickableToWrite) Modifier.clickable { onWrite?.invoke() } else Modifier,
            )
            .padding(start = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                tag.name,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                monitorTagAddressLabel(tag),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
            )
        }
        if (tag.area == MonitorArea.DI) {
            InputStateDot(value)
            Spacer(Modifier.size(8.dp))
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(
                value ?: if (hasData) "—" else "…",
                style = MaterialTheme.typography.titleMedium,
                fontFamily = FontFamily.Monospace,
                color = if (value != null) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    tag.dataType,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary,
                    fontFamily = FontFamily.Monospace,
                )
                if (clickableToWrite) {
                    Text(
                        " • لمس = نوشتن",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
        if (onToggleCoil != null) {
            Switch(
                checked = value == "1",
                onCheckedChange = onToggleCoil,
                enabled = connected,
                modifier = Modifier.padding(start = 10.dp),
            )
        }
        IconButton(onClick = onEdit) {
            Icon(
                Icons.Default.Create,
                contentDescription = "ویرایش تگ",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
