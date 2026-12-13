package com.mojtabaprj.plcmodbus.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Create
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.mojtabaprj.plcmodbus.AddressConfig
import com.mojtabaprj.plcmodbus.AnalogTag
import com.mojtabaprj.plcmodbus.MonitorArea
import com.mojtabaprj.plcmodbus.MonitorTag
import com.mojtabaprj.plcmodbus.ProfileSummary
import com.mojtabaprj.plcmodbus.R
import com.mojtabaprj.plcmodbus.SiemensAddress
import com.mojtabaprj.plcmodbus.isDoubleWordTypeName
import com.mojtabaprj.plcmodbus.modbus.RegisterCodec
import com.mojtabaprj.plcmodbus.modbus.RegisterValueType
import com.mojtabaprj.plcmodbus.monitorTagAddressLabel
import com.mojtabaprj.plcmodbus.monitorTagDataTypes
import com.mojtabaprj.plcmodbus.registerValueTypeFor

@Composable
fun GuideDialog(onDismiss: () -> Unit) {
    val uriHandler = LocalUriHandler.current
    val developerEmail = stringResource(R.string.developer_email)
    val developerGithub = stringResource(R.string.developer_github)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("راهنمای اتصال و مپینگ") },
        text = {
            Column(
                Modifier
                    .heightIn(max = 440.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                GuideSection(
                    "۱) شبکه و اتصال",
                    "IP کنترلر را وارد کنید (مثلاً 192.168.0.1). پورت Modbus TCP معمولاً 502 است. Unit ID باید با پارامتر MB_UNIT_ID در PLC برابر باشد (پیش‌فرض 1).",
                )
                GuideSection(
                    "۲) فعال‌سازی سرور در TIA Portal",
                    "بلوک MB_SERVER را در OB1 فراخوانی کنید. پارامتر CONNECT از نوع TCON_IP_v4 با LocalPort = 502 و ActiveEstablished = FALSE بسازید. ورودی Enable را دائماً TRUE نگه دارید و با REQ یک پالس بدهید. MB_HOLD_REG را روی یک DB با دسترسی غیر Optimized قرار دهید.",
                )
                Text(
                    "۳) مپینگ تابع‌های Modbus در S7-1200/1500",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.height(4.dp))
                GuideBullet("FC1 / FC5 / FC15 → خروجی‌های Q (بیت‌ها) — Q0.0 = Coil 0")
                GuideBullet("FC2 → ورودی‌های دیجیتال I (بیت‌ها) — I0.0 = DI 0")
                GuideBullet("FC4 → ورودی‌های آنالوگ IW (کلمه‌ها) — IW0 = IR 0")
                GuideBullet("FC3 / FC6 / FC16 → MB_HOLD_REG (کلمات DB) — DBW0 = HR 0")
                Spacer(Modifier.height(10.dp))
                GuideSection(
                    "۴) محدودیت DB",
                    "Optimized Access را خاموش کنید. نوع داده باید WORD، INT، UINT، DWORD، DINT یا REAL باشد؛ طول DB را زوج نگه دارید. FC3/6/16 فقط از ابتدای MB_HOLD_REG کار می‌کنند.",
                )
                GuideSection(
                    "۵) آدرس‌دهی سی‌یمنسی",
                    "در تنظیمات و تب حافظه می‌توانید آدرس استاندارد S7 وارد کنید و برنامه آن را به آدرس صفرمبنای Modbus تبدیل می‌کند: Q2.5 → Coil 21، I1.7 → DI 15، IW64 → IR 32، DBW10 → HR 5. آدرس کلمه‌ها باید بایت زوج باشد (IW64، DBW10).",
                )
                GuideSection(
                    "۶) خطاهای رایج",
                    "کد 2 یعنی آدرس در PLC تعریف نشده است، کد 3 یعنی مقدار نامعتبر است و Timeout معمولاً یعنی IP/پورت اشتباه یا فایروال/شبکه. اگر اتصال برقرار شد ولی خواندن خطا داد، تنظیمات آدرس‌ها را در بخش تنظیمات بررسی کنید.",
                )
                GuideSection(
                    "۷) خروجی آنالوگ",
                    "نوشتن مستقیم QW از طریق Modbus انجام نمی‌شود. مقدار را در MB_HOLD_REG بنویسید و در برنامه PLC آن را به خروجی آنالوگ منتقل کنید.",
                )
                GuideSection(
                    "۸) ورود جدول تگ TIA Portal",
                    "در TIA Portal روی جدول تگ‌ها راست‌کلیک کنید و Export as Excel (xlsx) یا ذخیره به CSV بگیرید. در تب «تگ‌ها» دکمه «ورود از TIA» را بزنید؛ ستون‌های Name/نام و Logical address/آدرس منطقی خوانده می‌شوند و همهٔ تگ‌ها با نام خودشان به لیست مانیتورینگ اضافه می‌شوند. تگ‌های واردشده در همان پروفایل فعال ذخیره می‌شوند؛ با ساخت یک پروفایل برای هر PLC، فایل تگ‌ها را یک بار در آن وارد کنید تا در دفعات بعد با انتخاب پروفایل، تگ‌ها و محدودهٔ آدرس‌ها بازگردند. نگاشت: Qx.y → Coil، Ix.y → DI، IWn → IR و DBWn/MWn → HR. مواردی مثل QW، M بیتی و DBX پشتیبانی نمی‌شوند. تگ‌های REAL/DINT از دو کلمهٔ متوالی خوانده می‌شوند.",
                )
                GuideSection(
                    "۹) نوشتن و ویرایش تگ‌ها",
                    "در تب «تگ‌ها» تگ‌های Bool با کلید کنار ردیف نوشته می‌شوند (FC5). ردیف تگ‌های Holding قابل نوشتن (Int/Word/Real/DInt/DWord) را لمس کنید تا دیالوگ نوشتن باز شود؛ نوع مقدار از روی Data type تگ انتخاب می‌شود و ۳۲ بیتی‌ها در دو رجیستر نوشته می‌شوند. با دکمهٔ ویرایش هر ردیف می‌توانید نام، نوع داده، واحد و بازهٔ اسکیل مهندسی را تغییر دهید؛ این تنظیمات در پروفایل ذخیره می‌شوند.",
                )
                GuideSection(
                    "۱۰) اتصال پایدار و پس‌زمینه",
                    "اگر ارتباط با PLC قطع شود، برنامه به‌صورت خودکار با فاصلهٔ فزاینده (1 تا 30 ثانیه) دوباره وصل می‌شود. هنگام اتصال یک سرویس Foreground فعال می‌شود تا پُلینگ با خاموش‌شدن صفحه ادامه یابد؛ وضعیت اتصال در اعلان نمایش داده می‌شود. برای کاهش ترافیک Modbus می‌توانید تعداد هر ناحیه را در تنظیمات صفر کنید تا آن ناحیه خوانده نشود، و نوشتن Holding Register از یک تراکنش ترکیبی FC23 استفاده می‌کند.",
                )
                Spacer(Modifier.height(2.dp))
                ThinDivider()
                Spacer(Modifier.height(10.dp))
                Text(
                    "درباره",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    stringResource(R.string.app_name),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    "تستر Modbus TCP برای S7-1200 / S7-1500",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "سازنده: ${stringResource(R.string.developer_name)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    "ایمیل: $developerEmail",
                    modifier = Modifier.clickable {
                        runCatching { uriHandler.openUri("mailto:$developerEmail") }
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontFamily = FontFamily.Monospace,
                    textDecoration = TextDecoration.Underline,
                )
                Text(
                    "GitHub: $developerGithub",
                    modifier = Modifier.clickable {
                        runCatching { uriHandler.openUri(developerGithub) }
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontFamily = FontFamily.Monospace,
                    textDecoration = TextDecoration.Underline,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("بستن") }
        },
    )
}

@Composable
private fun GuideSection(title: String, body: String) {
    Text(
        title,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
    )
    Spacer(Modifier.height(3.dp))
    Text(
        body,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(12.dp))
}

@Composable
private fun GuideBullet(text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("•", color = MaterialTheme.colorScheme.primary)
        Text(
            text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    Spacer(Modifier.height(4.dp))
}

@Composable
fun SettingsDialog(
    addresses: AddressConfig,
    pollIntervalMs: Int,
    autoRefresh: Boolean,
    onDismiss: () -> Unit,
    onApply: (AddressConfig, Int, Boolean) -> String?,
) {
    var coilBase by remember { mutableStateOf(addresses.coilBase) }
    var coilCount by remember { mutableStateOf(addresses.coilCount.toString()) }
    var diBase by remember { mutableStateOf(addresses.diBase) }
    var diCount by remember { mutableStateOf(addresses.diCount.toString()) }
    var irBase by remember { mutableStateOf(addresses.irBase) }
    var irCount by remember { mutableStateOf(addresses.irCount.toString()) }
    var hrBase by remember { mutableStateOf(addresses.hrBase) }
    var hrCount by remember { mutableStateOf(addresses.hrCount.toString()) }
    var poll by remember { mutableIntStateOf(pollIntervalMs) }
    var auto by remember { mutableStateOf(autoRefresh) }
    var errorText by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("تنظیمات") },
        text = {
            Column(
                Modifier
                    .heightIn(max = 480.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                Text(
                    "آدرس‌های استاندارد S7 (به Modbus تبدیل می‌شوند)",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(6.dp))
                AddressPair(
                    title = "خروجی دیجیتال — Qx.y",
                    base = coilBase,
                    count = coilCount,
                    hint = "Q0.0",
                    example = "برای دیدن Q4.0، مقدار Q4.0 را وارد کنید",
                    parsed = SiemensAddress.parseBit(coilBase, 'Q'),
                    mapping = { "معادل Coil $it (صفرمبنا)" },
                    onBaseChange = { coilBase = it },
                    onCountChange = { coilCount = it },
                )
                AddressPair(
                    title = "ورودی دیجیتال — Ix.y",
                    base = diBase,
                    count = diCount,
                    hint = "I0.0",
                    example = "برای دیدن I1.7، مقدار I1.7 را وارد کنید",
                    parsed = SiemensAddress.parseBit(diBase, 'I'),
                    mapping = { "معادل DI $it (صفرمبنا)" },
                    onBaseChange = { diBase = it },
                    onCountChange = { diCount = it },
                )
                AddressPair(
                    title = "ورودی آنالوگ — IWn (بایت زوج)",
                    base = irBase,
                    count = irCount,
                    hint = "IW64",
                    example = "ورودی آنالوگ داخلی CPU معمولاً از IW64 شروع می‌شود",
                    parsed = SiemensAddress.parseInputWord(irBase),
                    mapping = { "معادل IR $it (صفرمبنا)" },
                    onBaseChange = { irBase = it },
                    onCountChange = { irCount = it },
                )
                AddressPair(
                    title = "حافظه — DBWn (MB_HOLD_REG)",
                    base = hrBase,
                    count = hrCount,
                    hint = "DBW0",
                    example = "آفست کلمه در DB متصل به MB_HOLD_REG",
                    parsed = SiemensAddress.parseHoldingWord(hrBase),
                    mapping = { "معادل HR $it (صفرمبنا)" },
                    onBaseChange = { hrBase = it },
                    onCountChange = { hrCount = it },
                )

                Spacer(Modifier.height(10.dp))
                Text(
                    "فاصله به‌روزرسانی خودکار",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(500, 1000, 2000).forEach { interval ->
                        FilterChip(
                            selected = poll == interval,
                            onClick = { poll = interval },
                            label = { Text("$interval ms") },
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "به‌روزرسانی خودکار فعال",
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Switch(checked = auto, onCheckedChange = { auto = it })
                }

                if (errorText != null) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        errorText!!,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val config = AddressConfig(
                        coilBase = coilBase.trim(),
                        coilCount = coilCount.toIntOrNull() ?: -1,
                        diBase = diBase.trim(),
                        diCount = diCount.toIntOrNull() ?: -1,
                        irBase = irBase.trim(),
                        irCount = irCount.toIntOrNull() ?: -1,
                        hrBase = hrBase.trim(),
                        hrCount = hrCount.toIntOrNull() ?: -1,
                    )
                    val error = onApply(config, poll, auto)
                    if (error == null) onDismiss() else errorText = error
                },
            ) {
                Text("ذخیره")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("انصراف") }
        },
    )
}

@Composable
private fun AddressPair(
    title: String,
    base: String,
    count: String,
    hint: String,
    example: String,
    parsed: Result<Int>,
    mapping: (Int) -> String,
    onBaseChange: (String) -> Unit,
    onCountChange: (String) -> Unit,
) {
    Text(
        title,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            OutlinedTextField(
                value = base,
                onValueChange = {
                    onBaseChange(
                        it.filter { ch -> ch.isLetterOrDigit() || ch == '.' }
                            .take(14)
                            .uppercase(),
                    )
                },
                label = { Text("آدرس پایه") },
                placeholder = { Text(hint) },
                singleLine = true,
                isError = parsed.isFailure,
                supportingText = { Text(parsed.map(mapping).getOrElse { example }) },
                modifier = Modifier.weight(2f),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
            )
            OutlinedTextField(
                value = count,
                onValueChange = { onCountChange(it.filter { ch -> ch.isDigit() }.take(3)) },
                label = { Text("تعداد") },
                singleLine = true,
                modifier = Modifier.weight(1f),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            )
        }
    }
    Spacer(Modifier.height(6.dp))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WriteRegisterDialog(
    address: Int,
    initialValue: Int,
    connected: Boolean,
    writing: Boolean,
    onDismiss: () -> Unit,
    onWrite: (RegisterValueType, Int, String) -> Unit,
) {
    var valueText by remember { mutableStateOf(initialValue.toString()) }
    var typeIndex by remember { mutableIntStateOf(0) }
    val type = RegisterValueType.entries[typeIndex.coerceIn(0, RegisterValueType.entries.lastIndex)]
    val encoded = RegisterCodec.encode(type, valueText)
    val error = if (valueText.isNotBlank()) encoded.exceptionOrNull()?.message else null
    val canWrite = connected && valueText.isNotBlank() && encoded.isSuccess && !writing

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("نوشتن در ${SiemensAddress.formatHoldingWord(address)}") },
        text = {
            Column {
                Text(
                    "HR $address در MB_HOLD_REG",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontFamily = FontFamily.Monospace,
                )
                Spacer(Modifier.height(10.dp))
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
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = valueText,
                    onValueChange = { valueText = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("مقدار (${type.title})") },
                    placeholder = { Text(type.hint) },
                    singleLine = true,
                    isError = error != null,
                    supportingText = {
                        Text(error ?: type.hint)
                    },
                    textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onWrite(type, address, valueText)
                    onDismiss()
                },
                enabled = canWrite,
            ) {
                Text("نوشتن")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("انصراف") }
        },
    )
}

@Composable
fun AnalogTagDialog(
    title: String,
    rawValue: Int,
    existing: AnalogTag?,
    onDismiss: () -> Unit,
    onSave: (AnalogTag?) -> Unit,
) {
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var unit by remember { mutableStateOf(existing?.unit ?: "") }
    var rawMin by remember { mutableStateOf(existing?.rawMin?.plainText() ?: "0") }
    var rawMax by remember { mutableStateOf(existing?.rawMax?.plainText() ?: "27648") }
    var engMin by remember { mutableStateOf(existing?.engMin?.plainText() ?: "0") }
    var engMax by remember { mutableStateOf(existing?.engMax?.plainText() ?: "100") }
    var decimals by remember { mutableIntStateOf(existing?.decimals ?: 1) }

    val raw = rawValue and 0xFFFF
    val rawMinValue = rawMin.toDoubleOrNull()
    val rawMaxValue = rawMax.toDoubleOrNull()
    val engMinValue = engMin.toDoubleOrNull()
    val engMaxValue = engMax.toDoubleOrNull()
    val error = when {
        rawMinValue == null || rawMaxValue == null || engMinValue == null || engMaxValue == null ->
            "همهٔ مقادیر عددی را وارد کنید"

        rawMinValue == rawMaxValue -> "کمینه و بیشینه خام نباید برابر باشند"
        else -> null
    }
    val previewTag = if (error == null) {
        AnalogTag(
            name = name.trim(),
            unit = unit.trim(),
            rawMin = rawMinValue!!,
            rawMax = rawMaxValue!!,
            engMin = engMinValue!!,
            engMax = engMaxValue!!,
            decimals = decimals,
        )
    } else {
        null
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("نام و اسکیل") },
        text = {
            Column(
                Modifier
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                Text(
                    title,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontFamily = FontFamily.Monospace,
                )
                Text(
                    "مقدار خام فعلی: $raw  •  ${hex16(raw)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontFamily = FontFamily.Monospace,
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        modifier = Modifier.weight(1.6f),
                        label = { Text("نام دلخواه") },
                        placeholder = { Text("مثلاً دمای کوره") },
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = unit,
                        onValueChange = { unit = it.take(8) },
                        modifier = Modifier.weight(1f),
                        label = { Text("واحد") },
                        placeholder = { Text("°C") },
                        singleLine = true,
                    )
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    "محدوده خام (خروجی ADC) و محدوده مهندسی",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(6.dp))
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TagNumberField(
                            label = "کمینه خام",
                            value = rawMin,
                            modifier = Modifier.weight(1f),
                            onValueChange = { rawMin = it },
                        )
                        TagNumberField(
                            label = "بیشینه خام",
                            value = rawMax,
                            modifier = Modifier.weight(1f),
                            onValueChange = { rawMax = it },
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TagNumberField(
                            label = "کمینه مهندسی",
                            value = engMin,
                            modifier = Modifier.weight(1f),
                            onValueChange = { engMin = it },
                        )
                        TagNumberField(
                            label = "بیشینه مهندسی",
                            value = engMax,
                            modifier = Modifier.weight(1f),
                            onValueChange = { engMax = it },
                        )
                    }
                }
                TextButton(
                    onClick = {
                        rawMin = "0"
                        rawMax = "27648"
                        engMin = "0"
                        engMax = "100"
                        decimals = 1
                    },
                ) {
                    Text("پیش‌فرض Siemens: 0..27648 → 0..100")
                }
                Text(
                    "تعداد اعشار نمایش",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(0, 1, 2, 3).forEach { option ->
                        FilterChip(
                            selected = decimals == option,
                            onClick = { decimals = option },
                            label = { Text("$option") },
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                if (previewTag != null) {
                    Text(
                        "پیش‌نمایش: ${previewTag.formatted(raw)}",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                } else if (error != null) {
                    Text(
                        error,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                if (existing != null) {
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = {
                            onSave(null)
                            onDismiss()
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("حذف نام و اسکیل")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    previewTag?.let(onSave)
                    onDismiss()
                },
                enabled = previewTag != null,
            ) {
                Text("ذخیره")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("انصراف") }
        },
    )
}

@Composable
private fun TagNumberField(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    onValueChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = value,
        onValueChange = { input ->
            onValueChange(input.filter { it.isDigit() || it == '-' || it == '.' }.take(10))
        },
        modifier = modifier,
        label = { Text(label, maxLines = 1) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
    )
}

private fun Double.plainText(): String =
    if (this % 1.0 == 0.0) toLong().toString() else toString()

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MonitorTagDialog(
    tag: MonitorTag,
    existingAnalog: AnalogTag?,
    onDismiss: () -> Unit,
    onSave: (name: String, dataType: String, analog: AnalogTag?) -> Unit,
) {
    var name by remember { mutableStateOf(tag.name) }
    val typeOptions = (monitorTagDataTypes(tag.area) + tag.dataType).distinct()
    var dataType by remember {
        mutableStateOf(tag.dataType.takeIf { it in typeOptions } ?: typeOptions.first())
    }
    val supportsAnalog = tag.area == MonitorArea.IR || tag.area == MonitorArea.HR
    val wordType = !isDoubleWordTypeName(dataType)
    var scalingEnabled by remember { mutableStateOf(existingAnalog != null && wordType) }
    var unit by remember { mutableStateOf(existingAnalog?.unit ?: "") }
    var rawMin by remember { mutableStateOf(existingAnalog?.rawMin?.plainText() ?: "0") }
    var rawMax by remember { mutableStateOf(existingAnalog?.rawMax?.plainText() ?: "27648") }
    var engMin by remember { mutableStateOf(existingAnalog?.engMin?.plainText() ?: "0") }
    var engMax by remember { mutableStateOf(existingAnalog?.engMax?.plainText() ?: "100") }
    var decimals by remember { mutableIntStateOf(existingAnalog?.decimals ?: 1) }

    val analogActive = supportsAnalog && wordType && scalingEnabled
    val rawMinValue = rawMin.toDoubleOrNull()
    val rawMaxValue = rawMax.toDoubleOrNull()
    val engMinValue = engMin.toDoubleOrNull()
    val engMaxValue = engMax.toDoubleOrNull()
    val scalingError = if (analogActive) {
        when {
            rawMinValue == null || rawMaxValue == null ||
                engMinValue == null || engMaxValue == null -> "همهٔ مقادیر اسکیل را وارد کنید"

            rawMinValue == rawMaxValue -> "کمینه و بیشینه خام نباید برابر باشند"
            else -> null
        }
    } else {
        null
    }
    val nameError = if (name.isBlank()) "نام تگ را وارد کنید" else null
    val canSave = nameError == null && scalingError == null
    val analogResult = if (analogActive && scalingError == null) {
        AnalogTag(
            name = name.trim(),
            unit = unit.trim(),
            rawMin = rawMinValue!!,
            rawMax = rawMaxValue!!,
            engMin = engMinValue!!,
            engMax = engMaxValue!!,
            decimals = decimals,
        )
    } else {
        null
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("ویرایش تگ") },
        text = {
            Column(
                Modifier
                    .heightIn(max = 480.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                Text(
                    monitorTagAddressLabel(tag),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontFamily = FontFamily.Monospace,
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        modifier = Modifier.weight(1.6f),
                        label = { Text("نام تگ") },
                        singleLine = true,
                        isError = nameError != null && name.isNotEmpty(),
                    )
                    if (analogActive) {
                        OutlinedTextField(
                            value = unit,
                            onValueChange = { unit = it.take(8) },
                            modifier = Modifier.weight(1f),
                            label = { Text("واحد") },
                            placeholder = { Text("°C") },
                            singleLine = true,
                        )
                    }
                }
                if (nameError != null && name.isNotEmpty()) {
                    Text(
                        nameError,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    "نوع داده",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(6.dp))
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    typeOptions.forEach { option ->
                        FilterChip(
                            selected = dataType == option,
                            onClick = { dataType = option },
                            label = { Text(option) },
                        )
                    }
                }
                if (supportsAnalog) {
                    Spacer(Modifier.height(10.dp))
                    if (!wordType) {
                        Text(
                            "تگ ۳۲ بیتی است؛ اسکیل مهندسی فقط برای تگ‌های تک‌کلمه‌ای اعمال می‌شود.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Switch(checked = scalingEnabled, onCheckedChange = { scalingEnabled = it })
                            Spacer(Modifier.width(8.dp))
                            Text(
                                "نمایش با اسکیل مهندسی",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        if (scalingEnabled) {
                            Spacer(Modifier.height(6.dp))
                            CompositionLocalProvider(
                                LocalLayoutDirection provides LayoutDirection.Ltr,
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    TagNumberField(
                                        label = "کمینه خام",
                                        value = rawMin,
                                        modifier = Modifier.weight(1f),
                                        onValueChange = { rawMin = it },
                                    )
                                    TagNumberField(
                                        label = "بیشینه خام",
                                        value = rawMax,
                                        modifier = Modifier.weight(1f),
                                        onValueChange = { rawMax = it },
                                    )
                                }
                                Spacer(Modifier.height(6.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    TagNumberField(
                                        label = "کمینه مهندسی",
                                        value = engMin,
                                        modifier = Modifier.weight(1f),
                                        onValueChange = { engMin = it },
                                    )
                                    TagNumberField(
                                        label = "بیشینه مهندسی",
                                        value = engMax,
                                        modifier = Modifier.weight(1f),
                                        onValueChange = { engMax = it },
                                    )
                                }
                            }
                            Text(
                                "تعداد اعشار",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf(0, 1, 2, 3).forEach { option ->
                                    FilterChip(
                                        selected = decimals == option,
                                        onClick = { decimals = option },
                                        label = { Text("$option") },
                                    )
                                }
                            }
                            if (scalingError != null) {
                                Text(
                                    scalingError,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onSave(name.trim(), dataType, analogResult)
                    onDismiss()
                },
                enabled = canSave,
            ) {
                Text("ذخیره")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("انصراف") }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MonitorTagWriteDialog(
    tag: MonitorTag,
    initialText: String,
    scaledNote: Boolean,
    connected: Boolean,
    writing: Boolean,
    onDismiss: () -> Unit,
    onWrite: (String) -> Unit,
) {
    val type = registerValueTypeFor(tag)
    var text by remember { mutableStateOf(initialText) }
    val encoded = if (type != null) {
        RegisterCodec.encode(type, text)
    } else {
        Result.failure(IllegalArgumentException("نوع داده پشتیبانی نمی‌شود"))
    }
    val error = when {
        type == null -> "نوع داده «${tag.dataType}» قابل نوشتن نیست"
        text.isBlank() -> null
        else -> encoded.exceptionOrNull()?.message
    }
    val canWrite = connected && type != null && text.isNotBlank() &&
        encoded.isSuccess && !writing

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("نوشتن «${tag.name}»") },
        text = {
            Column {
                Text(
                    monitorTagAddressLabel(tag),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontFamily = FontFamily.Monospace,
                )
                Text(
                    "نوع: ${tag.dataType}${type?.let { " (${it.title})" } ?: ""}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary,
                    fontFamily = FontFamily.Monospace,
                )
                if (scaledNote) {
                    Text(
                        "این تگ اسکیل مهندسی دارد؛ مقدار خام (پیش از اسکیل) نوشته می‌شود.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(10.dp))
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    OutlinedTextField(
                        value = text,
                        onValueChange = { text = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("مقدار") },
                        placeholder = { Text(type?.hint ?: "") },
                        singleLine = true,
                        isError = error != null,
                        supportingText = {
                            Text(error ?: type?.hint ?: "")
                        },
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            fontFamily = FontFamily.Monospace,
                        ),
                    )
                }
                if (!connected) {
                    Text(
                        "برای نوشتن، ابتدا به PLC متصل شوید",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onWrite(text)
                    onDismiss()
                },
                enabled = canWrite,
            ) {
                Text(if (writing) "در حال نوشتن..." else "نوشتن")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("انصراف") }
        },
    )
}


@Composable
fun ProfilesDialog(
    profiles: List<ProfileSummary>,
    activeId: String,
    onActivate: (String) -> Unit,
    onCreate: (String) -> Unit,
    onRename: (String, String) -> Unit,
    onDelete: (String) -> Unit,
    onBackup: () -> Unit,
    onRestore: () -> Unit,
    onDismiss: () -> Unit,
) {
    var createOpen by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<ProfileSummary?>(null) }
    var deleteTarget by remember { mutableStateOf<ProfileSummary?>(null) }
    var confirmRestore by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("پروفایل‌های PLC") },
        text = {
            Column(
                Modifier
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                Text(
                    "هر پروفایل تنظیمات اتصال، آدرس‌ها و تگ‌های واردشده از TIA را جداگانه نگه می‌دارد.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                profiles.forEach { summary ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { onActivate(summary.id) },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = summary.id == activeId,
                            onClick = { onActivate(summary.id) },
                        )
                        Column(Modifier.weight(1f)) {
                            Text(
                                summary.name,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Text(
                                if (summary.tagCount > 0) {
                                    "${summary.tagCount} تگ TIA ذخیره‌شده"
                                } else {
                                    "بدون تگ TIA"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(onClick = { renameTarget = summary }) {
                            Icon(
                                Icons.Default.Create,
                                contentDescription = "تغییر نام",
                                tint = MaterialTheme.colorScheme.secondary,
                            )
                        }
                        IconButton(
                            onClick = { deleteTarget = summary },
                            enabled = profiles.size > 1,
                        ) {
                            Icon(
                                Icons.Default.Delete,
                                contentDescription = "حذف",
                                tint = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                    ThinDivider()
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { createOpen = true },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("پروفایل جدید")
                }
                Spacer(Modifier.height(14.dp))
                Text(
                    "پشتیبان‌گیری همهٔ پروفایل‌ها در یک فایل JSON",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = onBackup,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("پشتیبان‌گیری")
                    }
                    OutlinedButton(
                        onClick = { confirmRestore = true },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("بازگردانی")
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "بازگردانی، پروفایل‌های فعلی را با محتوای فایل جایگزین می‌کند.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("بستن") }
        },
    )

    if (createOpen) {
        NameInputDialog(
            title = "پروفایل جدید",
            initial = "",
            onDismiss = { createOpen = false },
            onConfirm = { name ->
                onCreate(name)
                createOpen = false
            },
        )
    }

    renameTarget?.let { target ->
        NameInputDialog(
            title = "تغییر نام پروفایل",
            initial = target.name,
            onDismiss = { renameTarget = null },
            onConfirm = { name ->
                onRename(target.id, name)
                renameTarget = null
            },
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("حذف پروفایل") },
            text = { Text("پروفایل «${target.name}» حذف شود؟ این کار قابل بازگشت نیست.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDelete(target.id)
                        deleteTarget = null
                    },
                ) {
                    Text("حذف")
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("انصراف") }
            },
        )
    }

    if (confirmRestore) {
        AlertDialog(
            onDismissRequest = { confirmRestore = false },
            title = { Text("بازگردانی از فایل") },
            text = {
                Text("همهٔ پروفایل‌های فعلی با محتوای فایل پشتیبان جایگزین می‌شوند. ادامه می‌دهید؟")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmRestore = false
                        onRestore()
                        onDismiss()
                    },
                ) {
                    Text("انتخاب فایل")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmRestore = false }) { Text("انصراف") }
            },
        )
    }
}

@Composable
private fun NameInputDialog(
    title: String,
    initial: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("نام پروفایل") },
                singleLine = true,
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(text.trim()) },
                enabled = text.isNotBlank(),
            ) {
                Text("ذخیره")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("انصراف") }
        },
    )
}
