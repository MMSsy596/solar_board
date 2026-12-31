package com.pawboard.keyboard.config

/**
 * Tiny pure-Kotlin JSON parser/writer (zero Android/third-party deps) so
 * ConfigJsonCodec runs identically on Android and in standalone JVM tests.
 */
internal object MinimalJson {
    sealed class Value {
        data class Obj(val map: LinkedHashMap<String, Value>) : Value()
        data class Arr(val items: List<Value>) : Value()
        data class Str(val value: String) : Value()
        data class Num(val value: Double) : Value()
        data class Bool(val value: Boolean) : Value()
        data object Null : Value()
    }

    class JsonSyntaxException(message: String) : RuntimeException(message)

    fun parse(input: String): Value {
        val parser = Parser(input)
        val value = parser.parseValue()
        parser.skipWhitespace()
        if (!parser.isEnd()) {
            throw JsonSyntaxException("Unexpected trailing character at index ${parser.pos}")
        }
        return value
    }

    fun stringify(value: Value, pretty: Boolean = true): String {
        val sb = StringBuilder()
        write(value, sb, pretty, 0)
        return sb.toString()
    }

    private fun write(value: Value, sb: StringBuilder, pretty: Boolean, depth: Int) {
        when (value) {
            is Value.Null -> sb.append("null")
            is Value.Bool -> sb.append(if (value.value) "true" else "false")
            is Value.Num -> {
                require(value.value.isFinite()) { "Cannot serialize non-finite number" }
                val asLong = value.value.toLong()
                if (value.value == asLong.toDouble()) sb.append(asLong) else sb.append(value.value)
            }
            is Value.Str -> writeString(value.value, sb)
            is Value.Arr -> {
                if (value.items.isEmpty()) {
                    sb.append("[]")
                    return
                }
                sb.append('[')
                value.items.forEachIndexed { idx, item ->
                    if (idx > 0) sb.append(',')
                    if (pretty) {
                        sb.append('\n')
                        repeat(depth + 1) { sb.append("  ") }
                    }
                    write(item, sb, pretty, depth + 1)
                }
                if (pretty) {
                    sb.append('\n')
                    repeat(depth) { sb.append("  ") }
                }
                sb.append(']')
            }
            is Value.Obj -> {
                if (value.map.isEmpty()) {
                    sb.append("{}")
                    return
                }
                sb.append('{')
                var first = true
                for ((k, v) in value.map) {
                    if (!first) sb.append(',')
                    first = false
                    if (pretty) {
                        sb.append('\n')
                        repeat(depth + 1) { sb.append("  ") }
                    }
                    writeString(k, sb)
                    sb.append(if (pretty) ": " else ":")
                    write(v, sb, pretty, depth + 1)
                }
                if (pretty) {
                    sb.append('\n')
                    repeat(depth) { sb.append("  ") }
                }
                sb.append('}')
            }
        }
    }

    private fun writeString(s: String, sb: StringBuilder) {
        sb.append('"')
        for (ch in s) {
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

    private class Parser(private val src: String) {
        var pos = 0

        fun isEnd(): Boolean = pos >= src.length

        fun skipWhitespace() {
            while (pos < src.length && src[pos].isWhitespace()) pos++
        }

        fun parseValue(): Value {
            skipWhitespace()
            if (isEnd()) throw JsonSyntaxException("Unexpected end of JSON")
            return when (val ch = src[pos]) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> Value.Str(parseString())
                't' -> expectLiteral("true", Value.Bool(true))
                'f' -> expectLiteral("false", Value.Bool(false))
                'n' -> expectLiteral("null", Value.Null)
                '-', in '0'..'9' -> parseNumber()
                else -> throw JsonSyntaxException("Unexpected character '$ch' at index $pos")
            }
        }

        private fun parseObject(): Value.Obj {
            pos++ // '{'
            val map = LinkedHashMap<String, Value>()
            skipWhitespace()
            if (!isEnd() && src[pos] == '}') {
                pos++
                return Value.Obj(map)
            }
            while (true) {
                skipWhitespace()
                if (isEnd() || src[pos] != '"') {
                    throw JsonSyntaxException("Expected object key string at index $pos")
                }
                val key = parseString()
                skipWhitespace()
                if (isEnd() || src[pos] != ':') {
                    throw JsonSyntaxException("Expected ':' after key '$key' at index $pos")
                }
                pos++
                map[key] = parseValue()
                skipWhitespace()
                if (isEnd()) throw JsonSyntaxException("Unterminated object")
                when (src[pos]) {
                    ',' -> pos++
                    '}' -> {
                        pos++
                        return Value.Obj(map)
                    }
                    else -> throw JsonSyntaxException("Expected ',' or '}' at index $pos")
                }
            }
        }

        private fun parseArray(): Value.Arr {
            pos++ // '['
            val items = mutableListOf<Value>()
            skipWhitespace()
            if (!isEnd() && src[pos] == ']') {
                pos++
                return Value.Arr(items)
            }
            while (true) {
                items.add(parseValue())
                skipWhitespace()
                if (isEnd()) throw JsonSyntaxException("Unterminated array")
                when (src[pos]) {
                    ',' -> pos++
                    ']' -> {
                        pos++
                        return Value.Arr(items)
                    }
                    else -> throw JsonSyntaxException("Expected ',' or ']' at index $pos")
                }
            }
        }

        private fun parseString(): String {
            pos++ // '"'
            val sb = StringBuilder()
            while (pos < src.length) {
                val ch = src[pos++]
                when (ch) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (pos >= src.length) throw JsonSyntaxException("Unterminated escape sequence")
                        when (val esc = src[pos++]) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (pos + 4 > src.length) throw JsonSyntaxException("Invalid unicode escape")
                                val hex = src.substring(pos, pos + 4)
                                val code = hex.toIntOrNull(16)
                                    ?: throw JsonSyntaxException("Invalid unicode escape \\u$hex")
                                sb.append(code.toChar())
                                pos += 4
                            }
                            else -> throw JsonSyntaxException("Invalid escape '\\$esc'")
                        }
                    }
                    else -> {
                        if (ch.code < 0x20) throw JsonSyntaxException("Unescaped control character in string")
                        sb.append(ch)
                    }
                }
            }
            throw JsonSyntaxException("Unterminated string")
        }

        private fun parseNumber(): Value.Num {
            val start = pos
            if (src[pos] == '-') pos++
            if (pos >= src.length || !src[pos].isDigit()) {
                throw JsonSyntaxException("Invalid number at index $start")
            }
            if (src[pos] == '0') {
                pos++
            } else {
                while (pos < src.length && src[pos].isDigit()) pos++
            }
            if (pos < src.length && src[pos] == '.') {
                pos++
                if (pos >= src.length || !src[pos].isDigit()) {
                    throw JsonSyntaxException("Invalid fraction at index $start")
                }
                while (pos < src.length && src[pos].isDigit()) pos++
            }
            if (pos < src.length && (src[pos] == 'e' || src[pos] == 'E')) {
                pos++
                if (pos < src.length && (src[pos] == '+' || src[pos] == '-')) pos++
                if (pos >= src.length || !src[pos].isDigit()) {
                    throw JsonSyntaxException("Invalid exponent at index $start")
                }
                while (pos < src.length && src[pos].isDigit()) pos++
            }
            val parsed = src.substring(start, pos).toDoubleOrNull()
                ?: throw JsonSyntaxException("Invalid number literal at index $start")
            if (!parsed.isFinite()) throw JsonSyntaxException("Non-finite number at index $start")
            return Value.Num(parsed)
        }

        private fun expectLiteral(literal: String, result: Value): Value {
            if (!src.startsWith(literal, pos)) {
                throw JsonSyntaxException("Expected '$literal' at index $pos")
            }
            pos += literal.length
            return result
        }
    }
}
