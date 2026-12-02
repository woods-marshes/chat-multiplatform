package com.github.woodsmarshes.chat.feature.settings.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.github.woodsmarshes.chat.core.contract.dto.auth.AuthSessionInfo
import com.github.woodsmarshes.chat.core.ui.components.AppAlertDialog
import com.github.woodsmarshes.chat.core.ui.components.AppHorizontalDivider
import com.github.woodsmarshes.chat.core.ui.components.AppProgressIndicator
import com.github.woodsmarshes.chat.core.ui.components.ButtonStyle
import com.github.woodsmarshes.chat.core.ui.components.ChatAppButton
import com.github.woodsmarshes.chat.core.ui.resources.LocalStrings
import com.github.woodsmarshes.chat.core.ui.utils.formatMessageTime
import org.koin.compose.viewmodel.koinViewModel
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun DeviceSessionsContent(viewModel: DeviceSessionsViewModel = koinViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val strings = LocalStrings.current
    val generation = state.generation
    val sessions = state.sessions
    val currentId = sessions?.currentSessionId
    var pendingAction by remember(generation, sessions) { mutableStateOf<DeviceRevocation?>(null) }
    val action = pendingAction
    val canManage = !state.busy && state.error == null && generation != null && currentId != null
    val devices =
        sessions?.items.orEmpty().sortedWith(
            compareByDescending<AuthSessionInfo> { it.isCurrent || it.id == currentId }.thenByDescending { it.lastUsedAt ?: it.createdAt },
        )
    LazyColumn(
        modifier = Modifier.widthIn(max = 720.dp).fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(strings.deviceSessionsDescription)
                if (state.busy) AppProgressIndicator()
                when (state.error) {
                    DeviceSessionsError.LOAD -> Text(strings.deviceSessionsLoadFailed)
                    DeviceSessionsError.REVOKE -> Text(strings.deviceSessionsRevokeFailed)
                    null -> if (sessions != null && devices.isEmpty()) Text(strings.deviceSessionsEmpty)
                }
                if (generation != null && !state.busy) {
                    ChatAppButton(
                        onClick = viewModel::refresh,
                        label = if (state.error == null) strings.deviceSessionsRefresh else strings.retry,
                        style = ButtonStyle.TEXT,
                    )
                }
                if (currentId != null && devices.any { !it.isCurrent && it.id != currentId }) {
                    ChatAppButton(
                        onClick = { pendingAction = DeviceRevocation.Others },
                        label = strings.deviceSessionsRevokeOthers,
                        enabled = canManage,
                        style = ButtonStyle.SECONDARY,
                    )
                }
            }
        }
        items(devices, key = { it.id.toString() }) { device ->
            val current = device.isCurrent || device.id == currentId
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                AppHorizontalDivider()
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        val name =
                            device.deviceName?.takeIf(String::isNotBlank)
                                ?: device.ipAddress?.takeIf(String::isNotBlank)
                                ?: strings.deviceSessionsUnknown
                        Text(name, maxLines = 2)
                        if (current) Text(strings.deviceSessionsCurrent, color = MiuixTheme.colorScheme.primary)
                        val time = formatMessageTime(device.lastUsedAt ?: device.createdAt, strings)
                        Text(
                            if (device.lastUsedAt !=
                                null
                            ) {
                                strings.deviceSessionsLastActive(time)
                            } else {
                                strings.deviceSessionsSignedIn(time)
                            },
                        )
                    }
                    if (!current && currentId != null) {
                        ChatAppButton(
                            onClick = { pendingAction = DeviceRevocation.One(device.id) },
                            label = strings.deviceSessionsRevoke,
                            style = ButtonStyle.TEXT,
                            enabled = canManage,
                        )
                    }
                }
            }
        }
    }
    AppAlertDialog(
        show = action != null && canManage,
        onDismissRequest = { pendingAction = null },
        title = if (action == DeviceRevocation.Others) strings.deviceSessionsRevokeOthers else strings.deviceSessionsRevoke,
        summary = if (action == DeviceRevocation.Others) strings.deviceSessionsConfirmOthers else strings.deviceSessionsConfirmOne,
        confirmLabel = strings.confirm,
        confirmDanger = true,
        onConfirm = {
            pendingAction = null
            if (action != null && generation != null) viewModel.confirm(generation, action)
        },
        dismissLabel = strings.cancel,
        onDismiss = { pendingAction = null },
    )
}
