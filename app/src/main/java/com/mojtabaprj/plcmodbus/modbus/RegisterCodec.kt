package com.mojtabaprj.plcmodbus.modbus

enum class RegisterValueType(val title: String, val hint: String) {
    UINT16("UINT16", "0 تا 65535"),
    INT16("INT16", "-32768 تا 32767"),
    HEX16("HEX16", "مثال: 0xABCD"),
    DINT32("DINT32", "-2147483648 تا 2147483647"),
    UINT32("UINT32", "0 تا 4294967295"),
    REAL32("REAL32", "مثال: 12.5"),
}

object RegisterCodec {

    fun encode(type: RegisterValueType, raw: String): Result<List<Int>> {
        val text = raw.trim()
        return try {
            val words = when (type) {
                RegisterValueType.UINT16 -> {
                    val value = text.toLongOrNull() ?: fail("یک عدد صحیح وارد کنید")
                    if (value !in 0..65535) fail("مقدار UINT16 باید بین 0 تا 65535 باشد")
                    listOf(value.toInt())
                }

                RegisterValueType.INT16 -> {
                    val value = text.toLongOrNull() ?: fail("یک عدد صحیح وارد کنید")
                    if (value !in -32768..32767) fail("مقدار INT16 باید بین -32768 تا 32767 باشد")
                    listOf(value.toInt() and 0xFFFF)
                }

                RegisterValueType.HEX16 -> {
                    val cleaned = text.removePrefix("0x").removePrefix("0X").trim()
                    val value = cleaned.toLongOrNull(16)
                        ?: fail("مقدار هگزادسیمال نامعتبر است (مثال: 0xABCD)")
                    if (value !in 0..0xFFFF) fail("مقدار HEX باید حداکثر 0xFFFF باشد")
                    listOf(value.toInt())
                }

                RegisterValueType.DINT32 -> {
                    val value = text.toLongOrNull() ?: fail("یک عدد صحیح وارد کنید")
                    if (value < Int.MIN_VALUE || value > Int.MAX_VALUE) {
                        fail("مقدار DINT32 باید بین -2147483648 تا 2147483647 باشد")
                    }
                    val bits = value.toInt()
                    listOf((bits ushr 16) and 0xFFFF, bits and 0xFFFF)
                }

                RegisterValueType.UINT32 -> {
                    val value = text.toLongOrNull() ?: fail("یک عدد صحیح وارد کنید")
                    if (value !in 0..0xFFFFFFFFL) {
                        fail("مقدار UINT32 باید بین 0 تا 4294967295 باشد")
                    }
                    listOf(((value ushr 16) and 0xFFFF).toInt(), (value and 0xFFFF).toInt())
                }

                RegisterValueType.REAL32 -> {
                    val value = text.toFloatOrNull() ?: fail("یک عدد اعشاری معتبر وارد کنید")
                    if (!value.isFinite()) fail("مقدار REAL باید متناهی باشد")
                    val bits = java.lang.Float.floatToIntBits(value)
                    listOf((bits ushr 16) and 0xFFFF, bits and 0xFFFF)
                }
            }
            Result.success(words)
        } catch (e: IllegalArgumentException) {
            Result.failure(e)
        }
    }

    private fun fail(message: String): Nothing = throw IllegalArgumentException(message)
}
