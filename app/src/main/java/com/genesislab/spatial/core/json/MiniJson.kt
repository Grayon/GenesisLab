package com.genesislab.spatial.core.json

import java.math.BigDecimal
import java.math.BigInteger

/** JSON objects preserve insertion order. Integral tokens prefer Long, other numbers retain precision. */
object MiniJson {
    private const val MAX_DEPTH = 128

    fun parse(text: String): Any? = Parser(text).parse()

    fun stringify(value: Any?): String = buildString { writeValue(value, 0) }

    private fun StringBuilder.writeValue(value: Any?, depth: Int) {
        require(depth <= MAX_DEPTH) { "JSON nesting exceeds $MAX_DEPTH" }
        when (value) {
            null, is Boolean, is Byte, is Short, is Int, is Long, is BigInteger, is BigDecimal -> append(value)
            is Float, is Double -> {
                require((value as Number).toDouble().isFinite()) { "Non-finite JSON number: $value" }
                append(value)
            }
            is String -> writeString(value)
            is Map<*, *> -> {
                append('{')
                value.entries.forEachIndexed { index, (key, item) ->
                    require(key is String) { "JSON object keys must be strings" }
                    if (index > 0) append(',')
                    writeString(key)
                    append(':')
                    writeValue(item, depth + 1)
                }
                append('}')
            }
            is Array<*> -> writeValue(value.asList(), depth)
            is Iterable<*> -> {
                append('[')
                value.forEachIndexed { index, item ->
                    if (index > 0) append(',')
                    writeValue(item, depth + 1)
                }
                append(']')
            }
            else -> throw IllegalArgumentException("Unsupported JSON value: ${value.javaClass.name}")
        }
    }

    private fun StringBuilder.writeString(value: String) {
        append('"')
        for (ch in value) {
            when (ch) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\b' -> append("\\b")
                '\u000c' -> append("\\f")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (ch < ' ' || ch.isSurrogate()) {
                    append("\\u").append(ch.code.toString(16).padStart(4, '0'))
                } else {
                    append(ch)
                }
            }
        }
        append('"')
    }

    private class Parser(private val text: String) {
        private var pos = 0

        fun parse(): Any? {
            val result = value(0)
            whitespace()
            if (pos != text.length) fail("Unexpected trailing content")
            return result
        }

        private fun value(depth: Int): Any? {
            whitespace()
            if (depth > MAX_DEPTH) fail("Nesting exceeds $MAX_DEPTH")
            return when (peek()) {
                '{' -> readObject(depth)
                '[' -> readArray(depth)
                '"' -> readString()
                't' -> literal("true", true)
                'f' -> literal("false", false)
                'n' -> literal("null", null)
                '-', in '0'..'9' -> number()
                else -> fail("Expected a value")
            }
        }

        private fun readObject(depth: Int): Map<String, Any?> {
            pos++
            whitespace()
            val fields = linkedMapOf<String, Any?>()
            if (take('}')) return fields
            do {
                whitespace()
                val key = readString()
                if (key in fields) fail("Duplicate key '$key'")
                whitespace()
                expect(':')
                fields[key] = value(depth + 1)
                whitespace()
            } while (take(','))
            expect('}')
            return fields
        }

        private fun readArray(depth: Int): List<Any?> {
            pos++
            whitespace()
            val items = mutableListOf<Any?>()
            if (take(']')) return items
            do {
                items.add(value(depth + 1))
                whitespace()
            } while (take(','))
            expect(']')
            return items
        }

        private fun readString(): String {
            expect('"')
            val result = StringBuilder()
            while (pos < text.length) {
                when (val ch = text[pos++]) {
                    '"' -> return result.toString()
                    '\\' -> result.append(escape())
                    in '\u0000'..'\u001f' -> fail("Unescaped control character")
                    else -> result.append(ch)
                }
            }
            fail("Unterminated string")
        }

        private fun escape(): Char {
            if (pos == text.length) fail("Incomplete escape")
            return when (val ch = text[pos++]) {
                '"', '\\', '/' -> ch
                'b' -> '\b'
                'f' -> '\u000c'
                'n' -> '\n'
                'r' -> '\r'
                't' -> '\t'
                'u' -> {
                    var code = 0
                    repeat(4) {
                        val digit = peek()
                        if (digit !in "0123456789abcdefABCDEF") fail("Invalid Unicode escape")
                        code = code * 16 + digit.digitToInt(16)
                        pos++
                    }
                    code.toChar()
                }
                else -> fail("Invalid escape '$ch'")
            }
        }

        private fun number(): Number {
            val start = pos
            take('-')
            if (!take('0')) digits()
            if (take('.')) digits()
            if (take('e') || take('E')) {
                if (!take('-')) take('+')
                digits()
            }
            val raw = text.substring(start, pos)
            return raw.toLongOrNull() ?: raw.toBigDecimalOrNull() ?: fail("Invalid number")
        }

        private fun digits() {
            val start = pos
            while (peek() in '0'..'9') pos++
            if (pos == start) fail("Expected digit")
        }

        private fun literal(token: String, result: Any?): Any? {
            if (!text.startsWith(token, pos)) fail("Expected $token")
            pos += token.length
            return result
        }

        private fun whitespace() {
            while (peek() in " \t\r\n") pos++
        }

        private fun peek(): Char = text.getOrNull(pos) ?: '\u0000'

        private fun take(ch: Char): Boolean {
            if (peek() != ch) return false
            pos++
            return true
        }

        private fun expect(ch: Char) {
            if (!take(ch)) fail("Expected '$ch'")
        }

        private fun fail(message: String): Nothing =
            throw IllegalArgumentException("JSON at offset $pos: $message")
    }
}

// Shared strict field readers keep bad saves and bad content out of the domain model.
internal fun Any?.jsonObject(path: String): Map<*, *> =
    this as? Map<*, *> ?: throw IllegalArgumentException("$path must be an object")

internal fun Any?.jsonArray(path: String): List<*> =
    this as? List<*> ?: throw IllegalArgumentException("$path must be an array")

internal fun Any?.jsonString(path: String): String =
    (this as? String)?.takeIf { it.isNotBlank() }
        ?: throw IllegalArgumentException("$path must be a non-empty string")

internal fun Map<*, *>.strings(key: String): List<String> =
    this[key].jsonArray(key).mapIndexed { i, value -> value.jsonString("$key[$i]") }

internal fun Map<*, *>.long(key: String): Long =
    this[key] as? Long ?: throw IllegalArgumentException("$key must be a Long")

internal fun Map<*, *>.int(key: String): Int = Math.toIntExact(long(key))

internal fun Map<*, *>.boolean(key: String): Boolean =
    this[key] as? Boolean ?: throw IllegalArgumentException("$key must be a boolean")
