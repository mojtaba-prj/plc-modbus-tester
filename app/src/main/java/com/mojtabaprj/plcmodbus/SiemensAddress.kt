package com.mojtabaprj.plcmodbus

/**
 * تبدیل آدرس‌های استاندارد S7 (Qx.y، Ix.y، IWn، DBWn) به ایندکس صفرمبنای Modbus
 * مطابق مپینگ MB_SERVER: Coil 0 = Q0.0، DI 0 = I0.0، IR 0 = IW0، HR 0 = DBW0 از MB_HOLD_REG.
 */
object SiemensAddress {

    private val BIT_REGEX = Regex("^([QI])(\\d{1,4})(?:\\.([0-7]))?$", RegexOption.IGNORE_CASE)
    private val INPUT_WORD_REGEX = Regex("^(?:A)?IW(\\d{1,6})$", RegexOption.IGNORE_CASE)
    private val HOLDING_WORD_REGEX = Regex("^(?:DB\\d+\\.)?DBW(\\d{1,6})$", RegexOption.IGNORE_CASE)

    const val MAX_MODBUS_ADDRESS = 65535

    /** Q2.5 → 21؛ area باید 'Q' یا 'I' باشد. */
    fun parseBit(text: String, area: Char): Result<Int> {
        val match = BIT_REGEX.matchEntire(text.trim())
            ?: return Result.failure(IllegalArgumentException("قالب آدرس باید ${area}0.0 باشد"))
        if (match.groupValues[1].first().uppercaseChar() != area.uppercaseChar()) {
            return Result.failure(IllegalArgumentException("در این بخش فقط آدرس ${area}x.y مجاز است"))
        }
        val byte = match.groupValues[2].toInt()
        val bit = match.groupValues[3].ifBlank { "0" }.toInt()
        val index = byte * 8 + bit
        if (index > MAX_MODBUS_ADDRESS) {
            return Result.failure(IllegalArgumentException("آدرس بیت از فضای Modbus بیرون می‌زند"))
        }
        return Result.success(index)
    }

    /** IW64 یا AIW64 → 32 (ایندکس اولین WORD ناحیهٔ ورودی). آدرس بایت باید زوج باشد. */
    fun parseInputWord(text: String): Result<Int> = parseWord(text, INPUT_WORD_REGEX, "IW64")

    /** DBW10 یا DB1.DBW10 → 5 (ایندکس Holding Register). آدرس بایت باید زوج باشد. */
    fun parseHoldingWord(text: String): Result<Int> = parseWord(text, HOLDING_WORD_REGEX, "DBW10")

    /** ورودی تب حافظه: ایندکس عددی خالص یا آدرس DBW. */
    fun parseHoldingInput(text: String): Result<Int> {
        val input = text.trim()
        if (input.isEmpty()) {
            return Result.failure(IllegalArgumentException("آدرس را وارد کنید"))
        }
        if (input.any { it.isLetter() }) {
            return parseHoldingWord(input)
        }
        val value = input.toIntOrNull()
            ?: return Result.failure(IllegalArgumentException("آدرس باید عدد یا DBWn باشد"))
        if (value !in 0..MAX_MODBUS_ADDRESS) {
            return Result.failure(IllegalArgumentException("آدرس باید بین 0 تا $MAX_MODBUS_ADDRESS باشد"))
        }
        return Result.success(value)
    }

    fun formatBit(area: Char, index: Int): String = "$area${index / 8}.${index % 8}"

    fun formatInputWord(wordIndex: Int): String = "IW${wordIndex * 2}"

    fun formatHoldingWord(wordIndex: Int): String = "DBW${wordIndex * 2}"

    private fun parseWord(text: String, regex: Regex, example: String): Result<Int> {
        val match = regex.matchEntire(text.trim())
            ?: return Result.failure(IllegalArgumentException("قالب آدرس باید $example باشد"))
        val byte = match.groupValues[1].toInt()
        if (byte % 2 != 0) {
            return Result.failure(IllegalArgumentException("آدرس کلمه باید زوج باشد (مثلاً $example)"))
        }
        val word = byte / 2
        if (word > MAX_MODBUS_ADDRESS) {
            return Result.failure(IllegalArgumentException("آدرس کلمه از فضای Modbus بیرون می‌زند"))
        }
        return Result.success(word)
    }
}
