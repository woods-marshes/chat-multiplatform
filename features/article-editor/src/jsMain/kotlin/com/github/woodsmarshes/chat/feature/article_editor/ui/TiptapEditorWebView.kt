package com.github.woodsmarshes.chat.feature.articleeditor.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier

@Composable
actual fun TiptapEditorWebView(
    initialTitle: String,
    initialJsonStr: String,
    saveRequestId: String?,
    publishRequested: Boolean,
    onSaveReady: (Boolean) -> Unit,
    onSaveResult: (String, String?) -> Unit,
    onMainRoomChanged: (String) -> Unit,
    collabUrl: String?,
    roomId: String?,
    token: String?,
    userInfoName: String?,
    userInfoColor: String?,
    modifier: Modifier,
    recoveryActor: String?,
    recoveryInstance: String?,
    offlineEntry: Boolean,
) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(com.github.woodsmarshes.chat.core.ui.resources.LocalStrings.current.webEditorHint)
    }
}
