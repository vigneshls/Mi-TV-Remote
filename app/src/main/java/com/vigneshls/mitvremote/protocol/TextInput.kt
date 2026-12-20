package com.vigneshls.mitvremote.protocol

/**
 * Typing text on the TV. Two ways:
 * - Key events (works on any paired TV, no setup): letters, digits, space and common punctuation,
 *   sent as the same key presses a USB keyboard makes. Apps like YouTube accept these in their search box.
 * - ADB `input text` (when Open apps with ADB is on): faster and keeps capital letters.
 */
object TextInput {
    const val KEYCODE_SPACE = 62
    const val KEYCODE_ENTER = 66
    const val KEYCODE_DEL = 67
    const val KEYCODE_SEARCH = 84

    private val punctuation = mapOf(
        ' ' to KEYCODE_SPACE,
        ',' to 55, '.' to 56, '\'' to 75, '/' to 76, '@' to 77, '-' to 69, '=' to 70,
        ';' to 74, '[' to 71, ']' to 72, '+' to 81,
    )

    /** Key codes for [text]; characters with no key (e.g. Tamil letters, emoji) are dropped. */
    fun keyCodes(text: String): List<Int> = text.mapNotNull { c ->
        when (c.lowercaseChar()) {
            in 'a'..'z' -> 29 + (c.lowercaseChar() - 'a')
            in '0'..'9' -> 7 + (c - '0')
            else -> punctuation[c]
        }
    }

    /** True when every character can be typed with key events. */
    fun fullyTypeable(text: String): Boolean = keyCodes(text).size == text.length

    /**
     * The `input text` shell command for [text], or null if it holds characters `input text`
     * can't type (anything outside printable ASCII). Spaces become %s, as `input` expects, and
     * the argument is single-quoted so the shell passes it through unchanged.
     */
    fun adbInputTextCommand(text: String): String? {
        if (text.isEmpty() || text.any { it.code !in 0x20..0x7E }) return null
        val arg = text.replace("%", "\\%").replace(" ", "%s").replace("'", "'\\''")
        return "input text '$arg'"
    }
}
