package com.github.woodsmarshes.chat.feature.articleeditor.ui

/**
 * Whether the floating quick bar should follow the soft keyboard visibility.
 *
 * Android shows the bar only while the IME is visible; keyboard-driven desktop and web targets
 * keep it available while editing.
 */
internal expect fun isImeDrivenEditorPlatform(): Boolean
