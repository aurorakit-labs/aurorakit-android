package com.quaytaphoa.app.domain

/**
 * Pure-Kotlin Code 128 encoder (subsets B and C with automatic switching).
 * Produces the module pattern (true = bar) including start, checksum and stop.
 * No Android dependencies so it is unit-testable on the JVM.
 */
object Code128 {

    // Bar/space widths for values 0..106 (Code 128 pattern table).
    private val PATTERNS = arrayOf(
        "212222","222122","222221","121223","121322","131222","122213","122312","132212","221213",
        "221312","231212","112232","122132","122231","113222","123122","123221","223211","221132",
        "221231","213212","223112","312131","311222","321122","321221","312212","322112","322211",
        "212123","212321","232121","111323","131123","131321","112313","132113","132311","211313",
        "231113","231311","112133","112331","132131","113123","113321","133121","313121","211331",
        "231131","213113","213311","213131","311123","311321","331121","312113","312311","332111",
        "314111","221411","431111","111224","111422","121124","121421","141122","141221","112214",
        "112412","122114","122411","142112","142211","241211","221114","413111","241112","134111",
        "111242","121142","121241","114212","124112","124211","411212","421112","421211","212141",
        "214121","412121","111143","111341","131141","114113","114311","411113","411311","113141",
        "114131","311141","411131","211412","211214","211232","2331112"
    )

    private const val START_B = 104
    private const val START_C = 105
    private const val CODE_C = 99
    private const val CODE_B = 100
    private const val STOP = 106

    /** Encoded symbol values (start .. checksum, stop excluded from checksum calc). */
    fun encodeValues(input: String): List<Int> {
        require(input.isNotEmpty()) { "Code128 input must not be empty" }
        val values = mutableListOf<Int>()
        var i = 0
        // Choose start subset: C if input starts with at least 4 digits (or is all digits, even length >=2)
        val leadingDigits = input.takeWhile { it.isDigit() }.length
        var inC: Boolean
        if (leadingDigits >= 4 || (leadingDigits == input.length && leadingDigits >= 2 && leadingDigits % 2 == 0)) {
            values.add(START_C); inC = true
        } else {
            values.add(START_B); inC = false
        }
        while (i < input.length) {
            if (inC) {
                val remaining = input.length - i
                if (remaining >= 2 && input[i].isDigit() && input[i + 1].isDigit()) {
                    values.add(input.substring(i, i + 2).toInt())
                    i += 2
                } else {
                    values.add(CODE_B); inC = false
                }
            } else {
                // Switch to C when 4+ consecutive digits ahead
                var digitRun = 0
                while (i + digitRun < input.length && input[i + digitRun].isDigit()) digitRun++
                if (digitRun >= 4) {
                    if (digitRun % 2 == 1) {
                        // encode one digit in B first so the C run is even
                        values.add(charValueB(input[i])); i++
                    }
                    values.add(CODE_C); inC = true
                } else {
                    values.add(charValueB(input[i])); i++
                }
            }
        }
        // checksum
        var sum = values[0]
        for (idx in 1 until values.size) sum += values[idx] * idx
        values.add(sum % 103)
        values.add(STOP)
        return values
    }

    private fun charValueB(c: Char): Int {
        val code = c.code
        require(code in 32..126) { "Character not supported in Code128 B: $c" }
        return code - 32
    }

    /** Module pattern: true = black bar. Includes quiet zones of [quietModules] on each side. */
    fun encodeModules(input: String, quietModules: Int = 10): BooleanArray {
        val values = encodeValues(input)
        val modules = mutableListOf<Boolean>()
        repeat(quietModules) { modules.add(false) }
        for (v in values) {
            val pattern = PATTERNS[v]
            var bar = true
            for (ch in pattern) {
                repeat(ch.digitToInt()) { modules.add(bar) }
                bar = !bar
            }
        }
        repeat(quietModules) { modules.add(false) }
        return modules.toBooleanArray()
    }
}
