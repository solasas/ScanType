package com.example.barcodekb

/** One key press: HID modifier bits and key code. */
data class KeyPress(val modifier: Int, val code: Int)

/** US keyboard layout. Pure Kotlin, no Android types. */
object KeyMap {
    private const val SHIFT = 0x02

    /** Returns null if the character can't be typed. */
    fun keyFor(c: Char): KeyPress? = when (c) {
        in 'a'..'z' -> KeyPress(0, 4 + (c - 'a'))
        in 'A'..'Z' -> KeyPress(SHIFT, 4 + (c - 'A'))
        in '1'..'9' -> KeyPress(0, 30 + (c - '1'))
        '0' -> KeyPress(0, 39)
        '\n' -> KeyPress(0, 40)
        '\t' -> KeyPress(0, 43)
        ' ' -> KeyPress(0, 44)
        else -> symbol(c)
    }

    private fun symbol(c: Char): KeyPress? {
        val rows = listOf(
            Triple("-=[]\\", 0, 45), Triple("_+{}|", SHIFT, 45),
            Triple(";'`,./", 0, 51), Triple(":\"~<>?", SHIFT, 51),
            Triple("!@#$%^&*()", SHIFT, 30)
        )
        for ((chars, modifier, first) in rows) {
            val i = chars.indexOf(c)
            if (i >= 0) return KeyPress(modifier, first + i)
        }
        return null
    }
}
