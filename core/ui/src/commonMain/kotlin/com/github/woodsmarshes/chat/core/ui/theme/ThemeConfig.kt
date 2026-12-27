package com.github.woodsmarshes.chat.core.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import com.github.woodsmarshes.chat.core.model.DarkThemeConfig
import com.github.woodsmarshes.chat.core.model.ThemeBrand

@Immutable
data class ThemeConfig(
    val themeBrand: ThemeBrand = ThemeBrand.MIUIX,
    val darkThemeConfig: DarkThemeConfig = DarkThemeConfig.FOLLOW_SYSTEM,
) {
    val isMiuix: Boolean
        get() = themeBrand != ThemeBrand.MATERIAL3
}

val LocalThemeConfig = compositionLocalOf { ThemeConfig() }

@Composable
@ReadOnlyComposable
fun isMiuixTheme(): Boolean = LocalThemeConfig.current.isMiuix

fun webViewThemeScript(dark: Boolean): String {
    val mode = if (dark) "dark" else "light"
    return "document.documentElement.dataset.hostTheme='$mode';document.documentElement.classList.toggle('dark',$dark);"
}
