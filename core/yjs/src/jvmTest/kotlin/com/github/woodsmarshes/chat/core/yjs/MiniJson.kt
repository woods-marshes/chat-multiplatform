package com.github.woodsmarshes.chat.core.yjs

/** Minimal JSON reader/writer for Node oracle test payloads; jvmTest only. */
internal object MiniJson {
    fun parse(text: String): Any? = Parser(text).parseDocument()

    fun stringify(value: Any?): String =
        buildString {
            when (value) {
                null -> {
                    append("null")
                }

                is Boolean -> {
                    append(if (value) "true" else "false")
                }

                is Int, is Long -> {
                    append(value.toString())
                }

                is Double -> {
                    append(if (value.isFinite()) value.toString() else "null")
                }

                is String -> {
                    appendQuoted(value)
                }

                is Map<*, *> -> {
                    append('{')
                    var first = true
                    value.forEach { (key, nested) ->
                        if (!first) append(',')
                        first = false
                        appendQuoted(requireNotNull(key) { "JSON object keys must not be null" }.toString())
                        append(':')
                        append(stringify(nested))
                    }
                    append('}')
                }

                is Iterable<*> -> {
                    append('[')
                    var first = true
                    for (nested in value) {
                        if (!first) append(',')
                        first = false
                        append(stringify(nested))
                    }
                    append(']')
                }

                is Array<*> -> {
                    append(stringify(value.toList()))
                }

                else -> {
                    appendQuoted(value.toString())
                }
            }
        }

    private fun StringBuilder.appendQuoted(value: String) {
        append('"')
        for (character in value) {
            when (character) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (character.code < 0x20) append("\\u").append(character.code.toString(16).padStart(4, '0')) else append(character)
            }
        }
        append('"')
    }

    @Suppress("UNCHECKED_CAST")
    fun asObject(value: Any?): Map<String, Any?> = value as? Map<String, Any?> ?: error("expected JSON object: $value")

    @Suppress("UNCHECKED_CAST")
    fun asArray(value: Any?): List<Any?> = value as? List<Any?> ?: error("expected JSON array: $value")

    private class Parser(
        private val source: String,
    ) {
        private var index = 0

        fun parseDocument(): Any? {
            val result = parseValue()
            skipWhitespace()
            check(index == source.length) { "trailing JSON content at $index" }
            return result
        }

        private fun parseValue(): Any? {
            skipWhitespace()
            check(index < source.length) { "unexpected end of JSON" }
            return when (val character = source[index]) {
                '{' -> {
                    parseObject()
                }

                '[' -> {
                    parseArray()
                }

                '"' -> {
                    parseString()
                }

                't' -> {
                    expectLiteral("true")
                    true
                }

                'f' -> {
                    expectLiteral("false")
                    false
                }

                'n' -> {
                    expectLiteral("null")
                    null
                }

                else -> {
                    if (character == '-' ||
                        character.isDigit()
                    ) {
                        parseNumber()
                    } else {
                        error("unexpected JSON character '$character' at $index")
                    }
                }
            }
        }

        private fun parseObject(): Map<String, Any?> {
            index++
            val result = linkedMapOf<String, Any?>()
            skipWhitespace()
            if (peek('}')) {
                index++
                return result
            }
            while (true) {
                skipWhitespace()
                val key = parseString()
                skipWhitespace()
                check(source[index] == ':') { "expected ':' at $index" }
                index++
                result[key] = parseValue()
                skipWhitespace()
                when (val separator = source[index++]) {
                    ',' -> continue
                    '}' -> return result
                    else -> error("expected ',' or '}' but found '$separator' at ${index - 1}")
                }
            }
        }

        private fun parseArray(): List<Any?> {
            index++
            val result = mutableListOf<Any?>()
            skipWhitespace()
            if (peek(']')) {
                index++
                return result
            }
            while (true) {
                result.add(parseValue())
                skipWhitespace()
                when (val separator = source[index++]) {
                    ',' -> continue
                    ']' -> return result
                    else -> error("expected ',' or ']' but found '$separator' at ${index - 1}")
                }
            }
        }

        private fun parseString(): String {
            check(source[index] == '"') { "expected string at $index" }
            index++
            val result = StringBuilder()
            while (index < source.length) {
                val character = source[index++]
                when (character) {
                    '"' -> {
                        return result.toString()
                    }

                    '\\' -> {
                        val escaped = source[index++]
                        when (escaped) {
                            '"' -> {
                                result.append('"')
                            }

                            '\\' -> {
                                result.append('\\')
                            }

                            '/' -> {
                                result.append('/')
                            }

                            'b' -> {
                                result.append('\b')
                            }

                            'f' -> {
                                result.append('\u000c')
                            }

                            'n' -> {
                                result.append('\n')
                            }

                            'r' -> {
                                result.append('\r')
                            }

                            't' -> {
                                result.append('\t')
                            }

                            'u' -> {
                                val code = source.substring(index, index + 4).toInt(16)
                                index += 4
                                result.append(code.toChar())
                            }

                            else -> {
                                error("invalid JSON escape '\\$escaped'")
                            }
                        }
                    }

                    else -> {
                        result.append(character)
                    }
                }
            }
            error("unterminated JSON string")
        }

        private fun parseNumber(): Any {
            val start = index
            if (source[index] == '-') index++
            while (index < source.length && source[index].isDigit()) index++
            var floating = false
            if (index < source.length && source[index] == '.') {
                floating = true
                index++
                while (index < source.length && source[index].isDigit()) index++
            }
            if (index < source.length && (source[index] == 'e' || source[index] == 'E')) {
                floating = true
                index++
                if (index < source.length && (source[index] == '+' || source[index] == '-')) index++
                while (index < source.length && source[index].isDigit()) index++
            }
            val token = source.substring(start, index)
            return if (floating) token.toDouble() else token.toLong()
        }

        private fun expectLiteral(literal: String) {
            check(source.startsWith(literal, index)) { "expected '$literal' at $index" }
            index += literal.length
        }

        private fun peek(character: Char): Boolean = index < source.length && source[index] == character

        private fun skipWhitespace() {
            while (index < source.length && source[index].isWhitespace()) index++
        }
    }
}
