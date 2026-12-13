package com.mojtabaprj.plcmodbus

import com.mojtabaprj.plcmodbus.modbus.RegisterValueType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class TiaTagsTest {

    private val header = "Name;Path;Data type;Logical address;Comment"

    @Test
    fun parsesTiaCsvWithSemicolon() {
        val csv = listOf(
            header,
            "MotorRun;;Bool;%Q4.0;",
            "LevelSensor;;Int;%IW64;",
            "PressureValue;;Real;%DB1.DBW10;",
            "MeterData;;Word;%MW20;",
            "Marker;;Bool;%M0.0;",
            "OutWord;;Word;%QW64;",
            "OddInput;;Int;%IW63;",
        ).joinToString("\n")

        val result = TiaTagParser.parseCsv(csv).getOrThrow()

        assertEquals(4, result.tags.size)
        assertEquals(3, result.skipped.size)
        val byName = result.tags.associateBy { it.name }
        assertEquals(MonitorArea.COIL, byName.getValue("MotorRun").area)
        assertEquals(32, byName.getValue("MotorRun").address)
        assertEquals(MonitorArea.IR, byName.getValue("LevelSensor").area)
        assertEquals(32, byName.getValue("LevelSensor").address)
        assertEquals(MonitorArea.HR, byName.getValue("PressureValue").area)
        assertEquals(5, byName.getValue("PressureValue").address)
        assertEquals(MonitorArea.HR, byName.getValue("MeterData").area)
        assertEquals(10, byName.getValue("MeterData").address)
    }

    @Test
    fun parsesPersianHeaderWithComma() {
        val csv = listOf(
            "نام,نوع داده,آدرس منطقی",
            "پمپ,BOOL,%Q0.1",
            "سطح,INT,%IW4",
        ).joinToString("\n")

        val result = TiaTagParser.parseCsv(csv).getOrThrow()

        assertEquals(2, result.tags.size)
        assertEquals(MonitorArea.COIL, result.tags[0].area)
        assertEquals(1, result.tags[0].address)
        assertEquals("پمپ", result.tags[0].name)
        assertEquals(MonitorArea.IR, result.tags[1].area)
        assertEquals(2, result.tags[1].address)
    }

    @Test
    fun parsesUtf16Csv() {
        val text = "$header\r\nMotor;;Bool;%Q2.5;\r\n"
        val bytes = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + text.toByteArray(Charsets.UTF_16LE)

        val result = TiaTagParser.parse(bytes).getOrThrow()

        assertEquals(1, result.tags.size)
        assertEquals(21, result.tags[0].address)
    }

    @Test
    fun deduplicatesSameAddress() {
        val csv = listOf(
            header,
            "First;;Bool;%Q0.0;",
            "Second;;Bool;%Q0.0;",
        ).joinToString("\n")

        val result = TiaTagParser.parseCsv(csv).getOrThrow()

        assertEquals(1, result.tags.size)
        assertEquals("First", result.tags[0].name)
    }

    @Test
    fun rejectsTableWithoutHeader() {
        val result = TiaTagParser.parseCsv("MotorRun;;Bool;%Q0.0")
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message?.contains("سربرگ") == true)
    }

    @Test
    fun parsesXlsxExport() {
        val bytes = buildXlsx(
            listOf(
                listOf("Name", "Path", "Data type", "Logical address"),
                listOf("TankLevel", "", "Int", "%IW64"),
                listOf("HeaterOn", "", "Bool", "%Q2.5"),
            ),
        )

        val result = TiaTagParser.parse(bytes).getOrThrow()

        assertEquals(2, result.tags.size)
        assertEquals("TankLevel", result.tags[0].name)
        assertEquals(MonitorArea.IR, result.tags[0].area)
        assertEquals(32, result.tags[0].address)
        assertEquals(MonitorArea.COIL, result.tags[1].area)
        assertEquals(21, result.tags[1].address)
    }

    @Test
    fun parsesSlotAndChannelColumnsWhenPresent() {
        val csv = listOf(
            "Name;Path;Data type;Logical address;Slot;CH;Comment",
            "EMG;;Bool;%I0.0;1;0;",
            "TT4-Dn300;;Int;%IW112;2;CH5;",
        ).joinToString("\n")

        val result = TiaTagParser.parseCsv(csv).getOrThrow()

        assertEquals(2, result.tags.size)
        assertEquals("1", result.tags[0].slot)
        assertEquals("0", result.tags[0].channel)
        assertEquals("2", result.tags[1].slot)
        assertEquals("CH5", result.tags[1].channel)
    }

    @Test
    fun emptiesSlotAndChannelWhenColumnsMissing() {
        val csv = listOf(header, "Motor;;Bool;%Q4.0;").joinToString("\n")

        val tag = TiaTagParser.parseCsv(csv).getOrThrow().tags.single()

        assertEquals("", tag.slot)
        assertEquals("", tag.channel)
    }

    @Test
    fun includesSlotAndChannelInAddressLabel() {
        val tag = MonitorTag(
            "EMG",
            MonitorArea.DI,
            0,
            "Bool",
            "%I0.0",
            slot = "1",
            channel = "0",
        )
        assertEquals("%I0.0 • DI 0 • Slot 1 • CH 0", monitorTagAddressLabel(tag))

        val channelWithPrefix = MonitorTag(
            "TT4",
            MonitorArea.IR,
            56,
            "Int",
            "%IW112",
            slot = "2",
            channel = "CH5",
        )
        assertEquals("%IW112 • IR 56 • Slot 2 • CH5", monitorTagAddressLabel(channelWithPrefix))
    }

    @Test
    fun parsesTiaNamespacedXlsxWithSheetPart() {
        val bytes = buildNamespacedXlsx(
            listOf(
                listOf("Name", "Path", "Data Type", "Logical Address", "Comment"),
                listOf("Tic1_Dn300", "Dn300\\Ai-Dn300", "Int", "%IW124", ""),
                listOf("TT4-Dn300", "Dn300\\Ai-Dn300", "Int", "%IW112", ""),
            ),
        )

        val result = TiaTagParser.parse(bytes).getOrThrow()

        assertEquals(2, result.tags.size)
        assertEquals("Tic1_Dn300", result.tags[0].name)
        assertEquals(MonitorArea.IR, result.tags[0].area)
        assertEquals(62, result.tags[0].address)
        assertEquals("%IW124", result.tags[0].source)
        assertEquals(56, result.tags[1].address)
    }

    @Test
    fun expandsAddressRangesToCoverTags() {
        val expanded = AddressConfig().coveringTags(
            listOf(
                MonitorTag("q", MonitorArea.COIL, 31, "Bool"),
                MonitorTag("i", MonitorArea.DI, 31, "Bool"),
                MonitorTag("ir", MonitorArea.IR, 77, "Int"),
                MonitorTag("md", MonitorArea.HR, 26, "Real"),
            ),
        )

        assertEquals(32, expanded.coilCount)
        assertEquals(32, expanded.diCount)
        assertEquals(78, expanded.irCount)
        assertEquals(28, expanded.hrCount)
        assertEquals("Q0.0", expanded.coilBase)
        assertEquals("I0.0", expanded.diBase)
        assertEquals("IW0", expanded.irBase)
        assertEquals("DBW0", expanded.hrBase)
    }

    @Test
    fun keepsExistingRangeWhenTagsFit() {
        val base = AddressConfig(coilCount = 64, diCount = 64, irCount = 32, hrCount = 32)
        val expanded = base.coveringTags(listOf(MonitorTag("q", MonitorArea.COIL, 5, "Bool")))
        assertEquals(base, expanded)
    }

    @Test
    fun lowersBaseToCoverEarlierTag() {
        val base = AddressConfig(irBase = "IW20", irCount = 4)
        val expanded = base.coveringTags(listOf(MonitorTag("ir", MonitorArea.IR, 5, "Int")))
        assertEquals("IW10", expanded.irBase)
        assertEquals(9, expanded.irCount)
    }

    @Test
    fun decodesBitAndWordValues() {
        val addresses = AddressConfig()
        val coil = MonitorTag("Run", MonitorArea.COIL, 0, "Bool")
        val level = MonitorTag("Level", MonitorArea.IR, 2, "Int")

        assertEquals(
            "1",
            decodeMonitorTag(coil, addresses, listOf(true, false), emptyList(), emptyList(), emptyList()),
        )
        assertEquals(
            "1234",
            decodeMonitorTag(level, addresses, emptyList(), emptyList(), listOf(0, 0, 1234), emptyList()),
        )
        assertEquals(
            "1",
            decodeMonitorTag(
                MonitorTag("DI", MonitorArea.DI, 1, "Bool"),
                addresses,
                emptyList(),
                listOf(false, true),
                emptyList(),
                emptyList(),
            ),
        )
    }

    @Test
    fun decodesDoubleWordValues() {
        val addresses = AddressConfig()
        val real = MonitorTag("Temp", MonitorArea.HR, 0, "Real")
        val dint = MonitorTag("Count", MonitorArea.HR, 0, "DInt")
        val dword = MonitorTag("Bits", MonitorArea.HR, 0, "DWord")

        assertEquals(
            "12.5",
            decodeMonitorTag(real, addresses, emptyList(), emptyList(), emptyList(), listOf(0x4148, 0x0000)),
        )
        assertEquals(
            "-2",
            decodeMonitorTag(dint, addresses, emptyList(), emptyList(), emptyList(), listOf(0xFFFF, 0xFFFE)),
        )
        assertEquals(
            "4294967294",
            decodeMonitorTag(dword, addresses, emptyList(), emptyList(), emptyList(), listOf(0xFFFF, 0xFFFE)),
        )
        assertNull(
            decodeMonitorTag(real, addresses, emptyList(), emptyList(), emptyList(), listOf(0x4148)),
        )
    }

    @Test
    fun appliesAnalogScalingToMonitorValue() {
        val tag = MonitorTag("Temp", MonitorArea.IR, 0, "Int")
        val analog = AnalogTag(rawMin = 0.0, rawMax = 27648.0, engMin = 0.0, engMax = 100.0)

        assertEquals(
            "100.0",
            decodeMonitorTag(
                tag,
                AddressConfig(),
                emptyList(),
                emptyList(),
                listOf(27648),
                emptyList(),
                analog,
            ),
        )
    }

    @Test
    fun formatsMonitorAddressLabels() {
        assertEquals(
            "%Q4.0 • Coil 32",
            monitorTagAddressLabel(MonitorTag("a", MonitorArea.COIL, 32, "Bool", "%Q4.0")),
        )
        assertEquals(
            "IW64 • IR 32",
            monitorTagAddressLabel(MonitorTag("b", MonitorArea.IR, 32, "Int")),
        )
        assertEquals(
            "DBW10 • HR 5",
            monitorTagAddressLabel(MonitorTag("c", MonitorArea.HR, 5, "Int")),
        )
    }

    @Test
    fun mapsWritableRegisterTypes() {
        assertEquals(
            RegisterValueType.REAL32,
            registerValueTypeFor(MonitorTag("a", MonitorArea.HR, 0, "Real")),
        )
        assertEquals(
            RegisterValueType.DINT32,
            registerValueTypeFor(MonitorTag("b", MonitorArea.HR, 0, "DInt")),
        )
        assertEquals(
            RegisterValueType.UINT32,
            registerValueTypeFor(MonitorTag("c", MonitorArea.HR, 0, "DWord")),
        )
        assertEquals(
            RegisterValueType.UINT32,
            registerValueTypeFor(MonitorTag("d", MonitorArea.HR, 0, "UDInt")),
        )
        assertEquals(
            RegisterValueType.UINT16,
            registerValueTypeFor(MonitorTag("e", MonitorArea.HR, 0, "Word")),
        )
        assertEquals(
            RegisterValueType.UINT16,
            registerValueTypeFor(MonitorTag("f", MonitorArea.HR, 0, "Bool")),
        )
        assertNull(registerValueTypeFor(MonitorTag("g", MonitorArea.HR, 0, "LReal")))
        assertNull(registerValueTypeFor(MonitorTag("g2", MonitorArea.HR, 0, "LInt")))
        assertNull(registerValueTypeFor(MonitorTag("h", MonitorArea.IR, 0, "Int")))
        assertTrue(monitorTagWritable(MonitorTag("i", MonitorArea.COIL, 0, "Bool")))
        assertEquals(listOf("Bool"), monitorTagDataTypes(MonitorArea.DI))
        assertTrue(monitorTagDataTypes(MonitorArea.HR).contains("DWord"))
    }

    private fun buildXlsx(rows: List<List<String>>): ByteArray {
        val shared = mutableListOf<String>()
        val sheet = buildString {
            append("""<?xml version="1.0" encoding="UTF-8"?><worksheet><sheetData>""")
            rows.forEachIndexed { rowIndex, cells ->
                append("""<row r="${rowIndex + 1}">""")
                cells.forEachIndexed { columnIndex, value ->
                    val sharedIndex = shared.size
                    shared += value
                    append(
                        """<c r="${columnName(columnIndex)}${rowIndex + 1}" t="s"><v>$sharedIndex</v></c>""",
                    )
                }
                append("</row>")
            }
            append("</sheetData></worksheet>")
        }
        val sharedStrings = buildString {
            append("""<?xml version="1.0" encoding="UTF-8"?><sst>""")
            shared.forEach { append("<si><t>").append(it).append("</t></si>") }
            append("</sst>")
        }
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            zip.putNextEntry(ZipEntry("xl/sharedStrings.xml"))
            zip.write(sharedStrings.toByteArray())
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("xl/worksheets/sheet1.xml"))
            zip.write(sheet.toByteArray())
            zip.closeEntry()
        }
        return output.toByteArray()
    }

    private fun buildNamespacedXlsx(rows: List<List<String>>): ByteArray {
        val ns = "http://schemas.openxmlformats.org/spreadsheetml/2006/main"
        val shared = mutableListOf<String>()
        val sheet = buildString {
            append("""<?xml version="1.0" encoding="UTF-8"?><x:worksheet xmlns:x="$ns"><x:sheetData>""")
            rows.forEachIndexed { rowIndex, cells ->
                append("""<x:row r="${rowIndex + 1}">""")
                cells.forEachIndexed { columnIndex, value ->
                    val sharedIndex = shared.size
                    shared += value
                    append(
                        """<x:c r="${columnName(columnIndex)}${rowIndex + 1}" s="0" t="s"><x:v>$sharedIndex</x:v></x:c>""",
                    )
                }
                append("</x:row>")
            }
            append("</x:sheetData></x:worksheet>")
        }
        val sharedStrings = buildString {
            append("""<?xml version="1.0" encoding="UTF-8"?><x:sst xmlns:x="$ns" uniqueCount="${shared.size}">""")
            shared.forEach {
                append("""<x:si><x:t xml:space="preserve">""").append(it).append("</x:t></x:si>")
            }
            append("</x:sst>")
        }
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            zip.putNextEntry(ZipEntry("xl/sharedStrings.xml"))
            zip.write(sharedStrings.toByteArray())
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("xl/worksheets/sheet.xml"))
            zip.write(sheet.toByteArray())
            zip.closeEntry()
        }
        return output.toByteArray()
    }

    private fun columnName(index: Int): String {
        var current = index
        val name = StringBuilder()
        while (true) {
            name.insert(0, ('A' + current % 26))
            current = current / 26 - 1
            if (current < 0) break
        }
        return name.toString()
    }
}
