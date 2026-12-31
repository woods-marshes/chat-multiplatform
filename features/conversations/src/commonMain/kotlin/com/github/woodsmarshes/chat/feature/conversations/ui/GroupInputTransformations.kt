package com.github.woodsmarshes.chat.feature.conversations.ui

import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.byValue

/** Applies the same handle cleanup as the ViewModel before the text reaches the field state. */
internal fun groupHandleInputTransformation(): InputTransformation =
    InputTransformation.byValue { _, proposed ->
        val text = proposed.toString()
        val cleaned = text.trim().removePrefix("@")
        if (cleaned == text) proposed else cleaned
    }
