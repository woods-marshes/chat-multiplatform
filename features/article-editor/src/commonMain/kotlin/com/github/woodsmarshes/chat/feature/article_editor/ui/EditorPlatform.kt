package com.github.woodsmarshes.chat.feature.articleeditor.ui

/**
 * Whether the editor uses the Pure Writer style floating chrome.
 *
 * Touch/IME-driven Android uses the minimal floating layout and floating quick bar, while
 * keyboard-driven desktop and web targets keep the original editor chrome with persistent
 * toolbars, quick bar and status row.
 */
internal expect fun isImeDrivenEditorPlatform(): Boolean

/** Android's IME-driven chrome keeps the optional format toolbar off until the user enables it. */
internal fun defaultFormatToolbarVisible(imeDrivenPlatform: Boolean): Boolean = !imeDrivenPlatform
