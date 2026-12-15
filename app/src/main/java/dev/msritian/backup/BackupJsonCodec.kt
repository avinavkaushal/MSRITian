package dev.msritian.backup

/**
 * Pure-Kotlin strict RFC-8259 JSON parser and serializer so backup envelopes and payloads run
 * identically in JVM unit tests and Android runtime without org.json stubbing or external deps.
 */
internal sealed interface JsonValue {
    data object Null : JsonValue
    data class Bool(val value: Boolean) : JsonValue
    data class Num(val raw: String, val doubleValue: Double) : JsonValue
    data class Str(val value: String) : JsonValue
    data class Arr(val items: List<JsonValue>) : JsonValue
    data class Obj(val entries: Map<String, JsonValue>) : JsonValue
}

internal class JsonFormatException(message: String) : IllegalArgumentException(message)

internal object BackupJsonCodec {
    private const val MAX_DEPTH = 32
    private const val MAX_STRING_LEN = 1_048_576
    private const val MAX_COLLECTION_SIZE = 50_000

    fun encode(value: JsonValue): String = buildString(1024) {
        writeValue(this, value)
    }

    fun parse(text: String): JsonValue {
        val reader = Reader(text)
        reader.skipWhitespace()
        val root = reader.readValue(0)
        reader.skipWhitespace()
        if (!reader.eof()) {
            throw JsonFormatException("Unexpected trailing characters in JSON.")
        }
        return root
    }

    fun obj(vararg pairs: Pair<String, JsonValue?>): JsonValue.Obj {
        val map = LinkedHashMap<String, JsonValue>(pairs.size)
        for ((k, v) in pairs) {
            map[k] = v ?: JsonValue.Null
        }
        return JsonValue.Obj(map)
    }

    fun arr(items: List<JsonValue>): JsonValue.Arr = JsonValue.Arr(items)
    fun str(value: String?): JsonValue = if (value == null) JsonValue.Null else JsonValue.Str(value)
    fun bool(value: Boolean?): JsonValue = if (value == null) JsonValue.Null else JsonValue.Bool(value)
    fun num(value: Int?): JsonValue = if (value == null) JsonValue.Null else JsonValue.Num(value.toString(), value.toDouble())
    fun num(value: Long?): JsonValue = if (value == null) JsonValue.Null else JsonValue.Num(value.toString(), value.toDouble())
    fun num(value: Double?): JsonValue {
        if (value == null) return JsonValue.Null
        require(value.isFinite()) { "Non-finite numbers are not allowed in JSON." }
        return JsonValue.Num(value.toString(), value)
    }

    private fun writeValue(sb: StringBuilder, value: JsonValue) {
        when (value) {
            JsonValue.Null -> sb.append("null")
            is JsonValue.Bool -> sb.append(if (value.value) "true" else "false")
            is JsonValue.Num -> sb.append(value.raw)
            is JsonValue.Str -> writeEscapedString(sb, value.value)
            is JsonValue.Arr -> {
                sb.append('[')
                value.items.forEachIndexed { index, item ->
                    if (index > 0) sb.append(',')
                    writeValue(sb, item)
                }
                sb.append(']')
            }
            is JsonValue.Obj -> {
                sb.append('{')
                var first = true
                for ((k, v) in value.entries) {
                    if (!first) sb.append(',')
                    first = false
                    writeEscapedString(sb, k)
                    sb.append(':')
                    writeValue(sb, v)
                }
                sb.append('}')
            }
        }
    }

    private fun writeEscapedString(sb: StringBuilder, raw: String) {
        sb.append('"')
        for (ch in raw) {
            when (ch) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> {
                    if (ch.code < 0x20) {
                        sb.append("\\u%04x".format(ch.code))
                    } else {
                        sb.append(ch)
                    }
                }
            }
        }
        sb.append('"')
    }

    private class Reader(private val src: String) {
        private var pos = 0

        fun eof(): Boolean = pos >= src.length

        fun skipWhitespace() {
            while (pos < src.length) {
                when (src[pos]) {
                    ' ', '\t', '\r', '\n' -> pos++
                    else -> return
                }
            }
        }

        fun readValue(depth: Int): JsonValue {
            if (depth > MAX_DEPTH) throw JsonFormatException("JSON nesting depth exceeded.")
            skipWhitespace()
            if (eof()) throw JsonFormatException("Unexpected end of JSON input.")
            return when (val c = src[pos]) {
                '{' -> readObject(depth)
                '[' -> readArray(depth)
                '"' -> JsonValue.Str(readString())
                't' -> {
                    expectLiteral("true")
                    JsonValue.Bool(true)
                }
                'f' -> {
                    expectLiteral("false")
                    JsonValue.Bool(false)
                }
                'n' -> {
                    expectLiteral("null")
                    JsonValue.Null
                }
                '-', in '0'..'9' -> readNumber()
                else -> throw JsonFormatException("Unexpected character '$c' at offset $pos.")
            }
        }

        private fun readObject(depth: Int): JsonValue.Obj {
            pos++ // '{'
            skipWhitespace()
            val map = LinkedHashMap<String, JsonValue>()
            if (peek('}')) {
                pos++
                return JsonValue.Obj(map)
            }
            while (true) {
                skipWhitespace()
                if (!peek('"')) throw JsonFormatException("Expected object key at offset $pos.")
                val key = readString()
                if (map.containsKey(key)) throw JsonFormatException("Duplicate JSON key '$key'.")
                skipWhitespace()
                expectChar(':')
                val value = readValue(depth + 1)
                if (map.size >= MAX_COLLECTION_SIZE) throw JsonFormatException("JSON object too large.")
                map[key] = value
                skipWhitespace()
                when {
                    peek(',') -> pos++
                    peek('}') -> {
                        pos++
                        return JsonValue.Obj(map)
                    }
                    else -> throw JsonFormatException("Expected ',' or '}' at offset $pos.")
                }
            }
        }

        private fun readArray(depth: Int): JsonValue.Arr {
            pos++ // '['
            skipWhitespace()
            val list = ArrayList<JsonValue>()
            if (peek(']')) {
                pos++
                return JsonValue.Arr(list)
            }
            while (true) {
                val value = readValue(depth + 1)
                if (list.size >= MAX_COLLECTION_SIZE) throw JsonFormatException("JSON array too large.")
                list.add(value)
                skipWhitespace()
                when {
                    peek(',') -> pos++
                    peek(']') -> {
                        pos++
                        return JsonValue.Arr(list)
                    }
                    else -> throw JsonFormatException("Expected ',' or ']' at offset $pos.")
                }
            }
        }

        private fun readString(): String {
            expectChar('"')
            val out = StringBuilder()
            while (pos < src.length) {
                val c = src[pos++]
                if (c == '"') return out.toString()
                if (c.code < 0x20) throw JsonFormatException("Unescaped control char in JSON string.")
                if (c == '\\') {
                    if (eof()) throw JsonFormatException("Unterminated escape in JSON string.")
                    when (val esc = src[pos++]) {
                        '"' -> out.append('"')
                        '\\' -> out.append('\\')
                        '/' -> out.append('/')
                        'b' -> out.append('\b')
                        'f' -> out.append('\u000C')
                        'n' -> out.append('\n')
                        'r' -> out.append('\r')
                        't' -> out.append('\t')
                        'u' -> {
                            if (pos + 4 > src.length) throw JsonFormatException("Invalid unicode escape.")
                            val hex = src.substring(pos, pos + 4)
                            val code = hex.toIntOrNull(16)
                                ?: throw JsonFormatException("Invalid unicode hex '$hex'.")
                            out.append(code.toChar())
                            pos += 4
                        }
                        else -> throw JsonFormatException("Invalid escape '\\$esc'.")
                    }
                } else {
                    out.append(c)
                }
                if (out.length > MAX_STRING_LEN) throw JsonFormatException("JSON string too long.")
            }
            throw JsonFormatException("Unterminated JSON string.")
        }

        private fun readNumber(): JsonValue.Num {
            val start = pos
            if (peek('-')) pos++
            if (eof()) throw JsonFormatException("Invalid number at offset $start.")
            if (peek('0')) {
                pos++
                if (!eof() && src[pos] in '0'..'9') {
                    throw JsonFormatException("Leading zero in JSON number at offset $start.")
                }
            } else if (!eof() && src[pos] in '1'..'9') {
                while (!eof() && src[pos] in '0'..'9') pos++
            } else {
                throw JsonFormatException("Invalid number at offset $start.")
            }
            if (!eof() && src[pos] == '.') {
                pos++
                if (eof() || src[pos] !in '0'..'9') {
                    throw JsonFormatException("Invalid decimal fraction at offset $start.")
                }
                while (!eof() && src[pos] in '0'..'9') pos++
            }
            if (!eof() && (src[pos] == 'e' || src[pos] == 'E')) {
                pos++
                if (!eof() && (src[pos] == '+' || src[pos] == '-')) pos++
                if (eof() || src[pos] !in '0'..'9') {
                    throw JsonFormatException("Invalid exponent at offset $start.")
                }
                while (!eof() && src[pos] in '0'..'9') pos++
            }
            val raw = src.substring(start, pos)
            val d = raw.toDoubleOrNull()
                ?: throw JsonFormatException("Invalid number '$raw'.")
            if (!d.isFinite()) throw JsonFormatException("Non-finite number '$raw'.")
            return JsonValue.Num(raw, d)
        }

        private fun peek(expected: Char): Boolean = !eof() && src[pos] == expected

        private fun expectChar(expected: Char) {
            if (eof() || src[pos] != expected) {
                throw JsonFormatException("Expected '$expected' at offset $pos.")
            }
            pos++
        }

        private fun expectLiteral(literal: String) {
            if (!src.startsWith(literal, pos)) {
                throw JsonFormatException("Expected '$literal' at offset $pos.")
            }
            pos += literal.length
        }
    }
}

internal fun JsonValue.asObj(): JsonValue.Obj =
    this as? JsonValue.Obj ?: throw JsonFormatException("Expected JSON object.")

internal fun JsonValue.asArr(): JsonValue.Arr =
    this as? JsonValue.Arr ?: throw JsonFormatException("Expected JSON array.")

internal fun JsonValue.asStr(): String =
    (this as? JsonValue.Str)?.value ?: throw JsonFormatException("Expected JSON string.")

internal fun JsonValue.asBool(): Boolean =
    (this as? JsonValue.Bool)?.value ?: throw JsonFormatException("Expected JSON boolean.")

internal fun JsonValue.asInt(): Int {
    val num = this as? JsonValue.Num ?: throw JsonFormatException("Expected integer.")
    if (num.raw.contains('.') || num.raw.contains('e', ignoreCase = true)) {
        throw JsonFormatException("Expected integer, got '${num.raw}'.")
    }
    return num.raw.toIntOrNull() ?: throw JsonFormatException("Integer out of range: '${num.raw}'.")
}

internal fun JsonValue.asLong(): Long {
    val num = this as? JsonValue.Num ?: throw JsonFormatException("Expected integer.")
    if (num.raw.contains('.') || num.raw.contains('e', ignoreCase = true)) {
        throw JsonFormatException("Expected integer, got '${num.raw}'.")
    }
    return num.raw.toLongOrNull() ?: throw JsonFormatException("Long out of range: '${num.raw}'.")
}

internal fun JsonValue.asDouble(): Double =
    (this as? JsonValue.Num)?.doubleValue ?: throw JsonFormatException("Expected number.")

internal fun JsonValue.Obj.req(key: String): JsonValue =
    entries[key] ?: throw JsonFormatException("Missing required field '$key'.")

internal fun JsonValue.Obj.optStr(key: String): String? =
    when (val v = entries[key]) {
        null, JsonValue.Null -> null
        else -> v.asStr()
    }

internal fun JsonValue.Obj.optInt(key: String): Int? =
    when (val v = entries[key]) {
        null, JsonValue.Null -> null
        else -> v.asInt()
    }

internal fun JsonValue.Obj.optLong(key: String): Long? =
    when (val v = entries[key]) {
        null, JsonValue.Null -> null
        else -> v.asLong()
    }

internal fun JsonValue.Obj.optDouble(key: String): Double? =
    when (val v = entries[key]) {
        null, JsonValue.Null -> null
        else -> v.asDouble()
    }
