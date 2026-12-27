package dev.msritian.portal

/**
 * CTC symbol table for the bundled specialized portal CRNN (`portal_crnn_int8.onnx`).
 * Index 0 is the CTC blank; indices 1..26 are A-Z and 27..36 are 0-9.
 */
internal object PortalCrnnCharset {
    const val CHARSET_SIZE = 37
    const val BLANK_INDEX = 0
    const val NON_ALNUM_CHAR = '\uFFFF'

    val TABLE: CharArray = CharArray(CHARSET_SIZE) { index ->
        when (index) {
            0 -> '\u0000'
            in 1..26 -> ('A' + (index - 1))
            in 27..36 -> ('0' + (index - 27))
            else -> NON_ALNUM_CHAR
        }
    }
}
