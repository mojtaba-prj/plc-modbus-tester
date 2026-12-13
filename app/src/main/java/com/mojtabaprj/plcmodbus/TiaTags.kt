package com.mojtabaprj.plcmodbus

import com.mojtabaprj.plcmodbus.modbus.RegisterValueType
import org.w3c.dom.Document
import java.io.ByteArrayInputStream
import java.util.Locale
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory

enum class MonitorArea { COIL, DI, IR, HR }

data class MonitorTag(
    val name: String,
    val area: MonitorArea,
    val address: Int,
    val dataType: String = "Word",
    val source: String = "",
    val slot: String = "",
    val channel: String = "",
) {
    val isDoubleWord: Boolean
        get() = isDoubleWordTypeName(dataType)
}

fun isDoubleWordTypeName(dataType: String): Boolean =
    dataType.lowercase(Locale.US).let { type ->
        listOf("real", "dint", "dword", "udint", "time", "ltime", "lint", "ulint", "lreal")
            .any { type.contains(it) }
    }

val MONITOR_WORD_TYPES = listOf("Int", "UInt", "Word", "Real", "DInt", "DWord")

fun monitorTagDataTypes(area: MonitorArea): List<String> =
    if (area == MonitorArea.COIL || area == MonitorArea.DI) {
        listOf("Bool")
    } else {
        MONITOR_WORD_TYPES
    }

/** نوع نوشتن رجیستر بر پایه dataType تگ؛ فقط برای Holding Register مقدار دارد. */
fun registerValueTypeFor(tag: MonitorTag): RegisterValueType? {
    if (tag.area != MonitorArea.HR) return null
    val type = tag.dataType.trim().lowercase(Locale.US)
    return when {
        type.contains("lreal") || type.contains("lint") -> null
        type.contains("real") || type.contains("float") -> RegisterValueType.REAL32
        type.contains("dword") || type.contains("udint") -> RegisterValueType.UINT32
        type.contains("dint") -> RegisterValueType.DINT32
        type.contains("uint") || type == "word" -> RegisterValueType.UINT16
        type.contains("int") || type == "sint" -> RegisterValueType.INT16
        type == "bool" -> RegisterValueType.UINT16
        else -> null
    }
}

fun monitorTagWritable(tag: MonitorTag): Boolean =
    tag.area == MonitorArea.COIL || registerValueTypeFor(tag) != null

/** گسترش محدودهٔ پُلینگ تا همهٔ تگ‌های واردشده پوشش داده شوند؛ محدودهٔ فعلی کوچک نمی‌شود. */
fun AddressConfig.coveringTags(tags: List<MonitorTag>): AddressConfig {
    if (tags.isEmpty()) return this

    fun span(
        start: Int,
        count: Int,
        addresses: List<Int>,
        extraWords: Int,
        maxCount: Int,
    ): Pair<Int, Int>? {
        if (addresses.isEmpty()) return null
        val newStart = minOf(start, addresses.min())
        val neededEnd = maxOf(start + count, addresses.max() + 1 + extraWords)
        return newStart to (neededEnd - newStart).coerceAtMost(maxCount)
    }

    val coils = tags.filter { it.area == MonitorArea.COIL }.map { it.address }
    val inputs = tags.filter { it.area == MonitorArea.DI }.map { it.address }
    val inputWords = tags.filter { it.area == MonitorArea.IR }
    val holdingWords = tags.filter { it.area == MonitorArea.HR }

    var result = this
    span(coilStart, coilCount, coils, 0, 2000)?.let { (start, count) ->
        result = result.copy(
            coilBase = SiemensAddress.formatBit('Q', start).removePrefix("%"),
            coilCount = count,
        )
    }
    span(diStart, diCount, inputs, 0, 2000)?.let { (start, count) ->
        result = result.copy(
            diBase = SiemensAddress.formatBit('I', start).removePrefix("%"),
            diCount = count,
        )
    }
    span(
        irStart,
        irCount,
        inputWords.map { it.address },
        if (inputWords.any { it.isDoubleWord }) 1 else 0,
        125,
    )?.let { (start, count) ->
        result = result.copy(
            irBase = SiemensAddress.formatInputWord(start).removePrefix("%"),
            irCount = count,
        )
    }
    span(
        hrStart,
        hrCount,
        holdingWords.map { it.address },
        if (holdingWords.any { it.isDoubleWord }) 1 else 0,
        125,
    )?.let { (start, count) ->
        result = result.copy(
            hrBase = SiemensAddress.formatHoldingWord(start).removePrefix("%"),
            hrCount = count,
        )
    }
    return result
}


data class TagTableParseResult(
    val tags: List<MonitorTag>,
    val skipped: List<String> = emptyList(),
)

fun monitorTagAddressLabel(tag: MonitorTag): String {
    val siemens = tag.source.trim().ifBlank {
        when (tag.area) {
            MonitorArea.COIL -> SiemensAddress.formatBit('Q', tag.address)
            MonitorArea.DI -> SiemensAddress.formatBit('I', tag.address)
            MonitorArea.IR -> SiemensAddress.formatInputWord(tag.address)
            MonitorArea.HR -> SiemensAddress.formatHoldingWord(tag.address)
        }
    }
    val modbus = when (tag.area) {
        MonitorArea.COIL -> "Coil ${tag.address}"
        MonitorArea.DI -> "DI ${tag.address}"
        MonitorArea.IR -> "IR ${tag.address}"
        MonitorArea.HR -> "HR ${tag.address}"
    }
    val slotChannel = buildList {
        if (tag.slot.isNotBlank()) add("Slot ${tag.slot}")
        if (tag.channel.isNotBlank()) {
            val channel = tag.channel.trim()
            add(if (channel.startsWith("CH", ignoreCase = true)) channel else "CH $channel")
        }
    }
    return listOf(siemens, modbus, slotChannel.joinToString(" • "))
        .filter { it.isNotBlank() }
        .joinToString(" • ")
}

fun decodeMonitorTag(
    tag: MonitorTag,
    addresses: AddressConfig,
    coils: List<Boolean>,
    discreteInputs: List<Boolean>,
    inputRegisters: List<Int>,
    holdingRegisters: List<Int>,
    analog: AnalogTag? = null,
): String? {
    return when (tag.area) {
        MonitorArea.COIL -> {
            val index = tag.address - addresses.coilStart
            if (index !in coils.indices) null else if (coils[index]) "1" else "0"
        }

        MonitorArea.DI -> {
            val index = tag.address - addresses.diStart
            if (index !in discreteInputs.indices) null else if (discreteInputs[index]) "1" else "0"
        }

        MonitorArea.IR, MonitorArea.HR -> {
            val list = if (tag.area == MonitorArea.IR) inputRegisters else holdingRegisters
            val start = if (tag.area == MonitorArea.IR) addresses.irStart else addresses.hrStart
            val index = tag.address - start
            if (index !in list.indices) return null
            val word0 = list[index] and 0xFFFF
            if (!tag.isDoubleWord) {
                return analog?.formatted(word0) ?: word0.toString()
            }
            if (index + 1 !in list.indices) return null
            val combined = (word0 shl 16) or (list[index + 1] and 0xFFFF)
            val type = tag.dataType.lowercase(Locale.US)
            when {
                type.contains("lreal") && !type.contains("real") || type == "lreal" -> combined.toString()
                type.contains("real") -> {
                    val text = String.format(Locale.US, "%.3f", Float.fromBits(combined))
                    text.trimEnd('0').trimEnd('.')
                }

                type.contains("dword") || type.contains("udint") ->
                    (combined.toLong() and 0xFFFFFFFFL).toString()

                else -> combined.toString()
            }
        }
    }
}

object TiaTagParser {

    fun parse(bytes: ByteArray, fileName: String = ""): Result<TagTableParseResult> = runCatching {
        if (isZip(bytes)) {
            parseXlsx(bytes).getOrThrow()
        } else {
            parseCsv(decodeText(bytes)).getOrThrow()
        }
    }

    fun parseCsv(text: String): Result<TagTableParseResult> = runCatching {
        val lines = text.removePrefix("\uFEFF")
            .lineSequence()
            .map { it.trimEnd('\r') }
            .filter { it.isNotBlank() }
            .toList()
        require(lines.isNotEmpty()) { "فایل خالی است" }
        val delimiter = detectDelimiter(lines.take(5))
        val rows = lines.map { splitDelimited(it, delimiter) }
        parseRows(rows)
    }

    fun parseXlsx(bytes: ByteArray): Result<TagTableParseResult> = runCatching {
        val shared = mutableListOf<String>()
        var sheet: ByteArray? = null
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                when {
                    entry.name == "xl/sharedStrings.xml" -> readSharedStrings(zip.readBytes(), shared)
                    entry.name == "xl/worksheets/sheet1.xml" -> sheet = zip.readBytes()
                    sheet == null && entry.name.startsWith("xl/worksheets/") && entry.name.endsWith(".xml") ->
                        sheet = zip.readBytes()
                }
            }
        }
        val sheetXml = sheet ?: error("شیت اکسل پیدا نشد")
        parseRows(readSheetRows(sheetXml, shared))
    }

    private fun isZip(bytes: ByteArray): Boolean =
        bytes.size > 4 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()

    private fun decodeText(bytes: ByteArray): String {
        fun startsWith(vararg values: Int): Boolean =
            bytes.size >= values.size && values.indices.all { (bytes[it].toInt() and 0xFF) == values[it] }

        return when {
            startsWith(0xFF, 0xFE) ->
                String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)

            startsWith(0xFE, 0xFF) ->
                String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)

            else -> String(bytes, Charsets.UTF_8)
        }
    }

    private fun detectDelimiter(lines: List<String>): Char {
        val candidates = listOf(';', ',', '\t')
        val counts = candidates.map { delimiter -> lines.sumOf { line -> line.count { it == delimiter } } }
        val best = counts.maxOrNull() ?: 0
        return if (best == 0) ',' else candidates[counts.indexOf(best)]
    }

    private fun splitDelimited(line: String, delimiter: Char): List<String> {
        val cells = mutableListOf<String>()
        val buffer = StringBuilder()
        var inQuotes = false
        var index = 0
        while (index < line.length) {
            val ch = line[index]
            when {
                ch == '"' -> {
                    if (inQuotes && index + 1 < line.length && line[index + 1] == '"') {
                        buffer.append('"')
                        index++
                    } else {
                        inQuotes = !inQuotes
                    }
                }

                ch == delimiter && !inQuotes -> {
                    cells += buffer.toString()
                    buffer.clear()
                }

                else -> buffer.append(ch)
            }
            index++
        }
        cells += buffer.toString()
        return cells
    }

    private val NAME_KEYWORDS = listOf("name", "نام")
    private val ADDRESS_KEYWORDS = listOf("logical address", "address", "آدرس")
    private val TYPE_KEYWORDS = listOf("data type", "datatype", "type", "نوع")

    private fun normalizeHeader(cell: String): String =
        cell.trim().lowercase(Locale.US).replace('_', ' ')

    private fun findColumn(header: List<String>, keywords: List<String>): Int =
        header.indexOfFirst { cell ->
            val normalized = normalizeHeader(cell)
            keywords.any { normalized.contains(it) }
        }

    private fun findSlotColumn(header: List<String>): Int =
        header.indexOfFirst { cell ->
            val normalized = normalizeHeader(cell)
            normalized.contains("slot") || normalized.contains("اسلات")
        }

    private fun findChannelColumn(header: List<String>): Int =
        header.indexOfFirst { cell ->
            val normalized = normalizeHeader(cell)
            normalized == "ch" || normalized.startsWith("ch ") || normalized.startsWith("ch(") ||
                normalized.startsWith("ch.") || normalized.contains("channel") ||
                normalized.contains("کانال")
        }

    private fun parseRows(rows: List<List<String>>): TagTableParseResult {
        val headerIndex = rows.indexOfFirst { row ->
            findColumn(row, NAME_KEYWORDS) >= 0 && findColumn(row, ADDRESS_KEYWORDS) >= 0
        }
        require(headerIndex >= 0) {
            "سربرگ جدول تگ پیدا نشد؛ ستون‌های Name/نام و Logical address/آدرس لازم است"
        }
        val header = rows[headerIndex]
        val nameIndex = findColumn(header, NAME_KEYWORDS)
        val addressIndex = findColumn(header, ADDRESS_KEYWORDS)
        val typeIndex = findColumn(header, TYPE_KEYWORDS)
        val slotIndex = findSlotColumn(header)
        val channelIndex = findChannelColumn(header)

        val skipped = mutableListOf<String>()
        val tags = LinkedHashMap<String, MonitorTag>()

        rows.drop(headerIndex + 1).forEach { row ->
            val name = row.getOrNull(nameIndex)?.trim().orEmpty()
            if (name.isBlank()) return@forEach
            val rawAddress = row.getOrNull(addressIndex)?.trim().orEmpty()
            val parsed = parseLogicalAddress(rawAddress)
            if (parsed == null) {
                skipped += "$name ($rawAddress)"
                return@forEach
            }
            val (area, address) = parsed
            val dataType = row.getOrNull(typeIndex)?.trim().takeUnless { it.isNullOrBlank() }
                ?: if (area == MonitorArea.COIL || area == MonitorArea.DI) "Bool" else "Word"
            val key = "${area.name}:$address"
            if (tags.containsKey(key)) return@forEach
            tags[key] = MonitorTag(
                name = name,
                area = area,
                address = address,
                dataType = dataType,
                source = rawAddress,
                slot = row.getOrNull(slotIndex)?.trim().orEmpty(),
                channel = row.getOrNull(channelIndex)?.trim().orEmpty(),
            )
        }
        return TagTableParseResult(tags.values.toList(), skipped)
    }

    private val BIT_ADDRESS = Regex("^([QIM])(\\d{1,4})(?:\\.([0-7]))?$")
    private val INPUT_WORD = Regex("^IW(\\d{1,6})$")
    private val HOLDING_WORD = Regex("^(?:DB\\d+\\.)?DBW(\\d{1,6})$")
    private val M_WORD = Regex("^MW(\\d{1,6})$")
    private val HOLDING_DWORD = Regex("^(?:DB\\d+\\.)?DBD(\\d{1,6})$")
    private val M_DWORD = Regex("^MD(\\d{1,6})$")

    private fun parseLogicalAddress(text: String): Pair<MonitorArea, Int>? {
        val address = text.trim().uppercase(Locale.US).replace(" ", "").removePrefix("%")
        if (address.isEmpty()) return null

        BIT_ADDRESS.matchEntire(address)?.let { match ->
            val area = when (match.groupValues[1]) {
                "Q" -> MonitorArea.COIL
                "I" -> MonitorArea.DI
                else -> return null
            }
            val byte = match.groupValues[2].toIntOrNull() ?: return null
            val bit = match.groupValues[3].toIntOrNull() ?: 0
            val index = byte * 8 + bit
            return if (index <= 65535) area to index else null
        }
        INPUT_WORD.matchEntire(address)?.let { match ->
            return evenWord(match.groupValues[1])?.let { MonitorArea.IR to it }
        }
        HOLDING_WORD.matchEntire(address)?.let { match ->
            return evenWord(match.groupValues[1])?.let { MonitorArea.HR to it }
        }
        M_WORD.matchEntire(address)?.let { match ->
            return evenWord(match.groupValues[1])?.let { MonitorArea.HR to it }
        }
        HOLDING_DWORD.matchEntire(address)?.let { match ->
            return evenWord(match.groupValues[1])?.let { MonitorArea.HR to it }
        }
        M_DWORD.matchEntire(address)?.let { match ->
            return evenWord(match.groupValues[1])?.let { MonitorArea.HR to it }
        }
        return null
    }

    private fun evenWord(byteText: String): Int? {
        val byte = byteText.toIntOrNull() ?: return null
        if (byte < 0 || byte % 2 != 0) return null
        val word = byte / 2
        return if (word in 0..65535) word else null
    }

    private fun document(bytes: ByteArray): Document {
        val factory = DocumentBuilderFactory.newInstance()
        // TIA exports prefix elements (x:row, x:si, ...); namespace-aware lookups by local name handle both forms.
        factory.isNamespaceAware = true
        runCatching {
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        }
        runCatching { factory.setFeature("http://javax.xml.XMLConstants/feature/secure-processing", true) }
        return factory.newDocumentBuilder().parse(ByteArrayInputStream(bytes))
    }

    private fun readSharedStrings(bytes: ByteArray, target: MutableList<String>) {
        val doc = document(bytes)
        val items = doc.getElementsByTagNameNS("*", "si")
        for (index in 0 until items.length) {
            val texts = items.item(index).let { si ->
                (si as? org.w3c.dom.Element)?.getElementsByTagNameNS("*", "t")
            }
            val value = StringBuilder()
            if (texts != null) {
                for (t in 0 until texts.length) value.append(texts.item(t).textContent.orEmpty())
            }
            target += value.toString()
        }
    }

    private fun readSheetRows(bytes: ByteArray, shared: List<String>): List<List<String>> {
        val doc = document(bytes)
        val rows = doc.getElementsByTagNameNS("*", "row")
        val result = mutableListOf<List<String>>()
        for (rowIndex in 0 until rows.length) {
            val row = rows.item(rowIndex) as? org.w3c.dom.Element ?: continue
            val cells = row.getElementsByTagNameNS("*", "c")
            val values = mutableListOf<String>()
            var nextColumn = 0
            for (cellIndex in 0 until cells.length) {
                val cell = cells.item(cellIndex) as? org.w3c.dom.Element ?: continue
                val reference = cell.getAttribute("r")
                val column = if (reference.isNotEmpty()) columnIndex(reference) else nextColumn
                nextColumn = column + 1
                while (values.size < column) values += ""
                val type = cell.getAttribute("t")
                val raw = when (type) {
                    "s" -> cell.getElementsByTagNameNS("*", "v")
                        .item(0)?.textContent?.trim()?.toIntOrNull()
                        ?.let { shared.getOrNull(it) }.orEmpty()

                    "inlineStr" -> cell.getElementsByTagNameNS("*", "t")
                        .item(0)?.textContent.orEmpty()

                    else -> cell.getElementsByTagNameNS("*", "v")
                        .item(0)?.textContent.orEmpty()
                }
                values += raw
            }
            result += values
        }
        return result
    }

    private fun columnIndex(reference: String): Int {
        var column = 0
        for (ch in reference) {
            if (!ch.isLetter()) break
            column = column * 26 + (ch.uppercaseChar() - 'A' + 1)
        }
        return (column - 1).coerceAtLeast(0)
    }
}
