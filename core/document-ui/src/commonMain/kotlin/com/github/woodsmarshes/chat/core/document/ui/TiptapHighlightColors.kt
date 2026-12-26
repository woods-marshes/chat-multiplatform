package com.github.woodsmarshes.chat.core.document.ui

import androidx.compose.ui.graphics.Color

/**
 * Maps Tiptap highlight colors persisted from the web editor (`var(--tt-color-highlight-*)`)
 * to native Compose colors for light and dark themes.
 */
internal object TiptapHighlightColors {
    private const val YELLOW_KEY = "var(--tt-color-highlight-yellow)"

    private val lightPalette: Map<String, Color> =
        mapOf(
            "var(--tt-color-highlight-yellow)" to Color(0xFFFEF9C3),
            "var(--tt-color-highlight-green)" to Color(0xFFDCFCE7),
            "var(--tt-color-highlight-blue)" to Color(0xFFE0F2FE),
            "var(--tt-color-highlight-purple)" to Color(0xFFF3E8FF),
            "var(--tt-color-highlight-red)" to Color(0xFFFFE4E6),
            "var(--tt-color-highlight-gray)" to Color(0xFFF8F8F7),
            "var(--tt-color-highlight-brown)" to Color(0xFFF4EEEE),
            "var(--tt-color-highlight-orange)" to Color(0xFFFBECDD),
            "var(--tt-color-highlight-pink)" to Color(0xFFFCF1F6),
        )

    private val darkPalette: Map<String, Color> =
        mapOf(
            "var(--tt-color-highlight-yellow)" to Color(0xFF6B6524),
            "var(--tt-color-highlight-green)" to Color(0xFF509568),
            "var(--tt-color-highlight-blue)" to Color(0xFF6E92AA),
            "var(--tt-color-highlight-purple)" to Color(0xFF583E74),
            "var(--tt-color-highlight-red)" to Color(0xFF743E42),
            "var(--tt-color-highlight-gray)" to Color(0xFF2F2F2F),
            "var(--tt-color-highlight-brown)" to Color(0xFF4A3228),
            "var(--tt-color-highlight-orange)" to Color(0xFF5C3B23),
            "var(--tt-color-highlight-pink)" to Color(0xFF4E2C3C),
        )

    fun palette(isDark: Boolean): Map<String, Color> = if (isDark) darkPalette else lightPalette

    fun defaultHighlight(isDark: Boolean): Color = (if (isDark) darkPalette else lightPalette).getValue(YELLOW_KEY)

    fun resolve(
        value: String?,
        palette: Map<String, Color>,
        default: Color,
    ): Color {
        val raw = value?.trim().orEmpty()
        if (raw.isEmpty() || raw.equals("none", ignoreCase = true)) return default
        palette[raw]?.let { return it }
        palette.entries.firstOrNull { it.key.equals(raw, ignoreCase = true) }?.let { return it.value }
        return parseCssColor(raw) ?: default
    }

    internal fun parseCssColor(value: String): Color? {
        val raw = value.trim()
        if (raw.isEmpty()) return null
        if (raw.equals("transparent", ignoreCase = true)) return Color.Transparent
        if (raw.startsWith("#")) return parseHexColor(raw.substring(1))
        return parseRgbColor(raw)
    }

    private fun parseHexColor(hex: String): Color? {
        if (hex.length !in setOf(3, 4, 6, 8) || hex.any { it.digitToIntOrNull(16) == null }) return null
        val expanded =
            if (hex.length <= 4) {
                hex.map { "$it$it" }.joinToString("")
            } else {
                hex
            }
        val red = expanded.substring(0, 2).toInt(16) / 255f
        val green = expanded.substring(2, 4).toInt(16) / 255f
        val blue = expanded.substring(4, 6).toInt(16) / 255f
        val alpha = if (expanded.length == 8) expanded.substring(6, 8).toInt(16) / 255f else 1f
        return Color(red = red, green = green, blue = blue, alpha = alpha)
    }

    private fun parseRgbColor(value: String): Color? {
        val match = RGB_REGEX.matchEntire(value) ?: return null
        val parts = match.groupValues[2].split(',').map { it.trim() }
        if (parts.size !in 3..4) return null
        val red = parseChannel(parts[0]) ?: return null
        val green = parseChannel(parts[1]) ?: return null
        val blue = parseChannel(parts[2]) ?: return null
        val alpha = parts.getOrNull(3)?.let { parseAlpha(it) } ?: 1f
        return Color(red = red, green = green, blue = blue, alpha = alpha)
    }

    private fun parseChannel(value: String): Float? {
        val percent = value.endsWith("%")
        val numeric = value.removeSuffix("%").trim().toFloatOrNull() ?: return null
        val normalized = if (percent) numeric / 100f else numeric / 255f
        return normalized.coerceIn(0f, 1f)
    }

    private fun parseAlpha(value: String): Float? {
        val percent = value.endsWith("%")
        val numeric = value.removeSuffix("%").trim().toFloatOrNull() ?: return null
        val normalized = if (percent) numeric / 100f else numeric
        return normalized.coerceIn(0f, 1f)
    }

    private val RGB_REGEX = Regex("^(rgba?)\\(([^)]*)\\)$", RegexOption.IGNORE_CASE)
}
