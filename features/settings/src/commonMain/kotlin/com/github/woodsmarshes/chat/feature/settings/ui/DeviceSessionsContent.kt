package com.github.woodsmarshes.chat.feature.settings.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Computer
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.github.woodsmarshes.chat.core.contract.dto.auth.AuthSessionInfo
import com.github.woodsmarshes.chat.core.ui.components.AppAlertDialog
import com.github.woodsmarshes.chat.core.ui.components.AppProgressIndicator
import com.github.woodsmarshes.chat.core.ui.components.ButtonSize
import com.github.woodsmarshes.chat.core.ui.components.ButtonStyle
import com.github.woodsmarshes.chat.core.ui.components.ChatAppButton
import com.github.woodsmarshes.chat.core.ui.components.ChatAppCard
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
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = strings.deviceSessionsDescription,
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                if (state.busy) AppProgressIndicator()
                when (state.error) {
                    DeviceSessionsError.LOAD -> {
                        Text(
                            text = strings.deviceSessionsLoadFailed,
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.error,
                        )
                    }

                    DeviceSessionsError.REVOKE -> {
                        Text(
                            text = strings.deviceSessionsRevokeFailed,
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.error,
                        )
                    }

                    null -> {
                        if (sessions != null && devices.isEmpty()) {
                            Text(
                                text = strings.deviceSessionsEmpty,
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                    }
                }
                if (generation != null && !state.busy) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ChatAppButton(
                            onClick = viewModel::refresh,
                            label = if (state.error == null) strings.deviceSessionsRefresh else strings.retry,
                            style = ButtonStyle.TEXT,
                            size = ButtonSize.SM,
                        )
                        if (currentId != null && devices.any { !it.isCurrent && it.id != currentId }) {
                            ChatAppButton(
                                onClick = { pendingAction = DeviceRevocation.Others },
                                label = strings.deviceSessionsRevokeOthers,
                                enabled = canManage,
                                style = ButtonStyle.SECONDARY,
                                size = ButtonSize.SM,
                            )
                        }
                    }
                }
            }
        }
        items(devices, key = { it.id.toString() }) { device ->
            val current = device.isCurrent || device.id == currentId
            DeviceSessionCard(
                device = device,
                current = current,
                canManage = canManage,
                strings = strings,
                onRevoke = { pendingAction = DeviceRevocation.One(device.id) },
            )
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

@Composable
private fun DeviceSessionCard(
    device: AuthSessionInfo,
    current: Boolean,
    canManage: Boolean,
    strings: com.github.woodsmarshes.chat.lyricist.Strings,
    onRevoke: () -> Unit,
) {
    val muted = MiuixTheme.colorScheme.onSurfaceVariantSummary
    val primary = MiuixTheme.colorScheme.primary
    val name =
        device.deviceName?.takeIf(String::isNotBlank)
            ?: strings.deviceSessionsUnknown
    val time = formatMessageTime(device.lastUsedAt ?: device.createdAt, strings)

    ChatAppCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(
                modifier = Modifier.size(40.dp),
                shape = CircleShape,
                color = primary.copy(alpha = 0.12f),
            ) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = sessionDeviceIcon(device),
                        contentDescription = null,
                        tint = primary,
                        modifier = Modifier.size(21.dp),
                    )
                }
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = name,
                        style = MiuixTheme.textStyles.body1,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (current) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = primary.copy(alpha = 0.12f),
                        ) {
                            Text(
                                text = strings.deviceSessionsCurrent,
                                style = MiuixTheme.textStyles.footnote1,
                                color = primary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
                device.ipAddress?.takeIf(String::isNotBlank)?.let { ip ->
                    Text(
                        text = strings.deviceSessionsIp(ip),
                        style = MiuixTheme.textStyles.footnote1,
                        color = muted,
                    )
                }
                Text(
                    text =
                        if (device.lastUsedAt != null) {
                            strings.deviceSessionsLastActive(time)
                        } else {
                            strings.deviceSessionsSignedIn(time)
                        },
                    style = MiuixTheme.textStyles.footnote1,
                    color = muted,
                )
            }
            if (!current && canManage) {
                ChatAppButton(
                    onClick = onRevoke,
                    label = strings.deviceSessionsRevoke,
                    style = ButtonStyle.TEXT,
                    size = ButtonSize.SM,
                )
            }
        }
    }
}

private fun sessionDeviceIcon(device: AuthSessionInfo): ImageVector {
    val name = device.deviceName.orEmpty().lowercase()
    val agent = device.userAgent.orEmpty().lowercase()
    return when {
        name.startsWith("desktop") || agent.contains("windows") || agent.contains("macintosh") || agent.contains("linux") -> {
            Icons.Outlined.Computer
        }

        name == "web" || agent.contains("mozilla") || agent.contains("chrome") || agent.contains("safari") || agent.contains("firefox") -> {
            Icons.Outlined.Language
        }

        name.contains("android") || agent.contains("android") -> {
            Icons.Outlined.Smartphone
        }

        else -> {
            Icons.Outlined.Devices
        }
    }
}
