package dev.msritian.portal

/**
 * CTC symbol tables for upstream MIT-licensed DdddOCR (`common_old.onnx` and `common.onnx`).
 * Index 0 is the CTC blank token; only ASCII alphanumeric indices are needed because valid
 * security codes must match `[A-Za-z0-9]{5}`, while all other 8,147 indices map to a
 * sentinel character so softmax confidence and non-alphanumeric rejections stay exact.
 */
internal object DdddOcrCharsets {
    const val CHARSET_SIZE = 8210
    const val BLANK_INDEX = 0
    const val NON_ALNUM_CHAR = '\uFFFF'

    private val OLD_ALNUM_ENTRIES: Array<Pair<Int, Char>> = arrayOf(
        78 to '2', 357 to 'F', 409 to '7', 687 to 'D', 747 to 'M', 761 to 'C',
        806 to 'r', 821 to 'Y', 1066 to 'b', 1107 to 'c', 1583 to 'J', 1614 to 'I',
        1638 to 'f', 1769 to 'v', 2041 to 'i', 2089 to 'l', 2203 to 'B', 2525 to 'E',
        2663 to 'u', 2879 to '9', 3072 to 'k', 3466 to 's', 3930 to 'P', 3963 to 'Z',
        4050 to 'n', 4410 to '1', 4488 to 'G', 4617 to 'm', 4666 to 'K', 4730 to 'z',
        4771 to 'A', 4810 to 'W', 5027 to 'p', 5046 to 'T', 5162 to ' ', 5225 to 'X',
        5418 to 'O', 5554 to 'H', 5726 to 'd', 5734 to 'V', 5806 to '4', 5961 to '6',
        6185 to 'j', 6216 to 'N', 6257 to 'e', 6386 to 'S', 6601 to 'Q', 6612 to 'y',
        6672 to 'L', 6736 to 'x', 6749 to '0', 6939 to 'o', 6977 to '5', 6979 to '8',
        7136 to 'w', 7198 to 'a', 7262 to 'R', 7284 to 'U', 7405 to 'q', 7554 to '\u3000',
        7721 to '3', 7723 to 't', 8119 to 'g', 8196 to 'h',
    )

    private val BETA_ALNUM_ENTRIES: Array<Pair<Int, Char>> = arrayOf(
        13 to '6', 55 to 'f', 209 to 'p', 210 to 'L', 297 to 'Y', 306 to 'w',
        309 to '3', 311 to 'F', 320 to 'm', 521 to 'X', 598 to 'G', 689 to 'x',
        782 to 'i', 897 to 'T', 901 to 'N', 982 to ' ', 1073 to 'v', 1151 to 'c',
        1204 to 'B', 1503 to 'n', 1849 to 'Q', 1965 to 'H', 2113 to 'K', 2185 to 'W',
        2341 to 'P', 2376 to 'r', 2457 to 'l', 2547 to 'E', 2621 to 'Z', 2714 to 's',
        2851 to '2', 3073 to 'z', 3128 to 'D', 3157 to 'O', 3606 to '4', 4018 to '1',
        4088 to '\u3000', 4102 to 't', 4393 to 'b', 4429 to 'o', 4588 to 'u',
        4725 to '9', 4730 to 'j', 4733 to '0', 4919 to '8', 5223 to '5', 5428 to 'e',
        5461 to 'A', 5629 to 'R', 5690 to 'g', 5737 to 'k', 5855 to 'S', 6554 to 'I',
        6794 to '7', 6810 to 'd', 6887 to 'V', 7216 to 'J', 7266 to 'a', 7412 to 'h',
        7576 to 'q', 7712 to 'U', 7844 to 'M', 7877 to 'y', 7961 to 'C',
    )

    val OLD_TABLE: CharArray = buildTable(OLD_ALNUM_ENTRIES)
    val BETA_TABLE: CharArray = buildTable(BETA_ALNUM_ENTRIES)

    private fun buildTable(entries: Array<Pair<Int, Char>>): CharArray {
        val table = CharArray(CHARSET_SIZE) { NON_ALNUM_CHAR }
        table[BLANK_INDEX] = '\u0000'
        for ((index, ch) in entries) {
            require(index in 1 until CHARSET_SIZE) { "Invalid charset index $index" }
            table[index] = ch
        }
        return table
    }
}
