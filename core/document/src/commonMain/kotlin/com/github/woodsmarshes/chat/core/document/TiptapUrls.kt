package com.github.woodsmarshes.chat.core.document

import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive

/**
 * URL safety checks mirrored from `collab-server/article-document.js`.
 *
 * This is a scheme-level guard, not a full WHATWG URL parser. Relative values resolve to the
 * synthetic HTTPS base, so they are accepted just like the JavaScript implementation accepts them.
 */
internal object TiptapUrls {
    private val dataImageRegex =
        Regex(
            pattern = "^data:image/(?:png|jpe?g|gif|webp|avif);base64,[a-z0-9+/=]+$",
            option = RegexOption.IGNORE_CASE,
        )
    private val linkSchemes = setOf("http", "https", "mailto", "tel")
    private val mediaSchemes = setOf("http", "https")

    fun isSafeLink(value: String?): Boolean {
        if (value == null) return false
        val scheme = schemeOf(value) ?: return true
        return scheme in linkSchemes
    }

    fun isSafeMedia(value: String?): Boolean {
        if (value == null) return false
        if (dataImageRegex.matches(value)) return true
        val scheme = schemeOf(value) ?: return true
        return scheme in mediaSchemes
    }

    fun isValidImageDimension(value: JsonPrimitive): Boolean {
        if (value is JsonNull) return false
        if (value.isString) return true
        return value.content.toDoubleOrNull()?.isFinite() == true
    }

    private fun schemeOf(value: String): String? {
        val cleaned =
            value
                .trim { it <= ' ' }
                .replace("\t", "")
                .replace("\n", "")
                .replace("\r", "")
        if (cleaned.isEmpty() || !cleaned[0].isAsciiLetter()) return null
        var index = 1
        while (index < cleaned.length) {
            val char = cleaned[index]
            if (char == ':') return cleaned.substring(0, index).lowercase()
            if (!char.isAsciiLetterOrDigit() && char != '+' && char != '-' && char != '.') return null
            index++
        }
        return null
    }

    private fun Char.isAsciiLetter(): Boolean = this in 'a'..'z' || this in 'A'..'Z'

    private fun Char.isAsciiLetterOrDigit(): Boolean = isAsciiLetter() || this in '0'..'9'
}
