package com.quaytaphoa.app.domain

/** Money is integer VND (Long), never negative in valid domain values. */
object Money {
    /** Format as `57.500 đ` with dot thousands separator. */
    fun format(vnd: Long): String {
        val negative = vnd < 0
        val digits = kotlin.math.abs(vnd).toString()
        val sb = StringBuilder()
        var count = 0
        for (i in digits.length - 1 downTo 0) {
            sb.append(digits[i])
            count++
            if (count % 3 == 0 && i != 0) sb.append('.')
        }
        val grouped = sb.reverse().toString()
        return (if (negative) "-" else "") + grouped + " đ"
    }

    /** Định dạng ngay khi gõ: chỉ giữ chữ số, nhóm hàng nghìn, bỏ số 0 đầu. */
    fun groupedInput(input: String): String {
        val digits = input.filter { it.isDigit() }
        if (digits.isEmpty()) return ""
        val trimmed = digits.trimStart('0')
        if (trimmed.isEmpty()) return "0"
        val value = trimmed.toLongOrNull() ?: return trimmed
        return format(value).removeSuffix(" đ")
    }

    /** Parse user input: accepts digits, dots, spaces, trailing "đ"/"d". Returns null if invalid. */
    fun parse(input: String): Long? {
        val cleaned = input.trim().lowercase()
            .removeSuffix("đ").removeSuffix("d").trim()
            .replace(".", "").replace(",", "").replace(" ", "")
        if (cleaned.isEmpty()) return null
        if (!cleaned.all { it.isDigit() }) return null
        return cleaned.toLongOrNull()
    }

    /** Checked multiplication; returns null on overflow. */
    fun multiplyChecked(a: Long, b: Long): Long? = try {
        Math.multiplyExact(a, b)
    } catch (e: ArithmeticException) {
        null
    }

    fun addChecked(a: Long, b: Long): Long? = try {
        Math.addExact(a, b)
    } catch (e: ArithmeticException) {
        null
    }
}
