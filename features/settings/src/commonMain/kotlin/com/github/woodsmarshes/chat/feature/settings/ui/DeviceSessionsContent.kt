package com.github.woodsmarshes.chat.feature.settings.ui

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Computer
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.github.woodsmarshes.chat.core.contract.dto.auth.AuthSessionInfo
import com.github.woodsmarshes.chat.core.ui.components.AppAlertDialog
import com.github.woodsmarshes.chat.core.ui.components.AppHorizontalDivider
import com.github.woodsmarshes.chat.core.ui.components.AppProgressIndicator
import com.github.woodsmarshes.chat.core.ui.components.ButtonSize
import com.github.woodsmarshes.chat.core.ui.components.ButtonStyle
import com.github.woodsmarshes.chat.core.ui.components.ChatAppButton
import com.github.woodsmarshes.chat.core.ui.components.ChatAppCard
import com.github.woodsmarshes.chat.core.ui.components.item.SectionHeader
import com.github.woodsmarshes.chat.core.ui.resources.LocalStrings
import com.github.woodsmarshes.chat.core.ui.utils.formatMessageTime
import com.github.woodsmarshes.chat.lyricist.Strings
import org.koin.compose.viewmodel.koinViewModel

@Composable
internal fun DeviceSessionsContent(viewModel: DeviceSessionsViewModel = koinViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val strings = LocalStrings.current
    val generation = state.generation
    val sessions = state.sessions
    val currentId = sessions?.currentSessionId
    var pendingAction by remember(generation, sessions) { mutableStateOf<DeviceRevocation?>(null) }
    val action = pendingAction
    val devices =
        sessions?.items.orEmpty().sortedWith(
            compareByDescending<AuthSessionInfo> { it.isCurrent || it.id == currentId }
                .thenByDescending { it.lastUsedAt ?: it.createdAt },
        )
    val currentDevice = devices.firstOrNull { it.isCurrent || it.id == currentId }
    val otherDevices = devices.filterNot { it.isCurrent || it.id == currentId }
    val canRefresh = generation != null && !state.busy
    val canManage = !state.busy && state.error == null && generation != null && currentId != null
    val canRevokeOthers = canManage && otherDevices.isNotEmpty()
    val refreshLabel = if (state.error == null) strings.deviceSessionsRefresh else strings.retry

    LazyColumn(
        modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "device_sessions_actions") {
            DeviceSessionsActionCard(
                description = strings.deviceSessionsDescription,
                refreshLabel = refreshLabel,
                canRefresh = canRefresh,
                onRefresh = viewModel::refresh,
                revokeOthersLabel = strings.deviceSessionsRevokeOthers,
                canRevokeOthers = canRevokeOthers,
                onRevokeOthers = { pendingAction = DeviceRevocation.Others },
            )
        }
        if (state.busy) {
            item(key = "device_sessions_loading") {
                DeviceSessionsLoadingState(message = strings.deviceSessionsLoading)
            }
        } else {
            state.error?.let { error ->
                item(key = "device_sessions_error") {
                    DeviceSessionsErrorCard(message = errorMessage(error, strings))
                }
            }
            if (sessions != null) {
                if (devices.isEmpty()) {
                    item(key = "device_sessions_empty") {
                        DeviceSessionsEmptyState(message = strings.deviceSessionsEmpty)
                    }
                } else {
                    if (currentDevice != null) {
                        item(key = "device_sessions_current_header") {
                            SectionHeader(
                                title = strings.deviceSessionsCurrentSection,
                                modifier = Modifier.padding(horizontal = 0.dp),
                            )
                        }
                        item(key = "device_sessions_current") {
                            CurrentDeviceCard(
                                device = currentDevice,
                                strings = strings,
                            )
                        }
                    }
                    if (otherDevices.isNotEmpty()) {
                        item(key = "device_sessions_others_header") {
                            SectionHeader(
                                title = strings.deviceSessionsOthersSectionFmt(otherDevices.size.toString()),
                                modifier = Modifier.padding(horizontal = 0.dp),
                            )
                        }
                        item(key = "device_sessions_others") {
                            OtherDevicesCard(
                                devices = otherDevices,
                                canManage = canManage,
                                strings = strings,
                                onRevoke = { pendingAction = DeviceRevocation.One(it.id) },
                            )
                        }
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

@Composable
private fun DeviceSessionsActionCard(
    description: String,
    refreshLabel: String,
    canRefresh: Boolean,
    onRefresh: () -> Unit,
    revokeOthersLabel: String,
    canRevokeOthers: Boolean,
    onRevokeOthers: () -> Unit,
) {
    val primary = MaterialTheme.colorScheme.primary
    ChatAppCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier =
                        Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(primary.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Devices,
                        contentDescription = null,
                        tint = primary,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
            }
            AppHorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
            Row(
                modifier = Modifier.fillMaxWidth().padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ChatAppButton(
                    onClick = onRefresh,
                    label = refreshLabel,
                    modifier = Modifier.weight(1f),
                    style = ButtonStyle.SECONDARY,
                    size = ButtonSize.SM,
                    enabled = canRefresh,
                )
                ChatAppButton(
                    onClick = onRevokeOthers,
                    label = revokeOthersLabel,
                    modifier = Modifier.weight(1f),
                    style = ButtonStyle.DANGER,
                    size = ButtonSize.SM,
                    enabled = canRevokeOthers,
                )
            }
        }
    }
}

@Composable
private fun DeviceSessionsLoadingState(message: String) {
    Box(
        modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AppProgressIndicator(size = 28.dp)
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun DeviceSessionsErrorCard(message: String) {
    ChatAppCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.ErrorOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(22.dp),
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun DeviceSessionsEmptyState(message: String) {
    Box(
        modifier = Modifier.fillMaxWidth().padding(vertical = 40.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier =
                    Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Outlined.Devices,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.72f),
                    modifier = Modifier.size(24.dp),
                )
            }
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun CurrentDeviceCard(
    device: AuthSessionInfo,
    strings: Strings,
) {
    val primary = MaterialTheme.colorScheme.primary
    val name = device.deviceName?.takeIf(String::isNotBlank) ?: strings.deviceSessionsUnknown
    val time = formatMessageTime(device.lastUsedAt ?: device.createdAt, strings)
    ChatAppCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            DeviceIconTile(device = device, tint = primary)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = name,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = primary.copy(alpha = 0.12f),
                    ) {
                        Text(
                            text = strings.deviceSessionsCurrent,
                            style = MaterialTheme.typography.bodySmall,
                            color = primary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                }
                DeviceMetadata(device = device, time = time, strings = strings)
            }
        }
    }
}

@Composable
private fun OtherDevicesCard(
    devices: List<AuthSessionInfo>,
    canManage: Boolean,
    strings: Strings,
    onRevoke: (AuthSessionInfo) -> Unit,
) {
    ChatAppCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.fillMaxWidth()) {
            devices.forEachIndexed { index, device ->
                OtherDeviceRow(
                    device = device,
                    canManage = canManage,
                    strings = strings,
                    onRevoke = { onRevoke(device) },
                )
                if (index != devices.lastIndex) {
                    AppHorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                }
            }
        }
    }
}

@Composable
private fun OtherDeviceRow(
    device: AuthSessionInfo,
    canManage: Boolean,
    strings: Strings,
    onRevoke: () -> Unit,
) {
    val name = device.deviceName?.takeIf(String::isNotBlank) ?: strings.deviceSessionsUnknown
    val time = formatMessageTime(device.lastUsedAt ?: device.createdAt, strings)
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        DeviceIconTile(device = device, tint = MaterialTheme.colorScheme.primary)
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                text = name,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            DeviceMetadata(device = device, time = time, strings = strings)
        }
        ChatAppButton(
            onClick = onRevoke,
            label = strings.deviceSessionsRevokeAction,
            style = ButtonStyle.TEXT_DANGER,
            size = ButtonSize.SM,
            enabled = canManage,
        )
    }
}

@Composable
private fun DeviceMetadata(
    device: AuthSessionInfo,
    time: String,
    strings: Strings,
) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    device.ipAddress?.takeIf(String::isNotBlank)?.let { ip ->
        Text(
            text = strings.deviceSessionsIp(ip),
            style = MaterialTheme.typography.bodySmall,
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
        style = MaterialTheme.typography.bodySmall,
        color = muted,
    )
}

@Composable
private fun DeviceIconTile(
    device: AuthSessionInfo,
    tint: Color,
) {
    Surface(
        modifier = Modifier.size(42.dp),
        shape = RoundedCornerShape(14.dp),
        color = tint.copy(alpha = 0.12f),
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Icon(
                imageVector = sessionDeviceIcon(device),
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(21.dp),
            )
        }
    }
}

private fun errorMessage(
    error: DeviceSessionsError,
    strings: Strings,
): String =
    when (error) {
        DeviceSessionsError.LOAD -> strings.deviceSessionsLoadFailed
        DeviceSessionsError.REVOKE -> strings.deviceSessionsRevokeFailed
    }

private fun sessionDeviceIcon(device: AuthSessionInfo): ImageVector {
    val name = device.deviceName.orEmpty().lowercase()
    val agent = device.userAgent.orEmpty().lowercase()
    return when {
        name == "web" || name.startsWith("web ") -> Icons.Outlined.Language

        name.contains("android") ||
            name.contains("iphone") ||
            name.contains("ipad") ||
            agent.contains("android") ||
            agent.contains("iphone") ||
            agent.contains("ipad") -> Icons.Outlined.Smartphone

        name.startsWith("desktop") ||
            name.contains("windows") ||
            name.contains("macos") ||
            name.contains("mac os") ||
            name.contains("linux") ||
            agent.contains("windows") ||
            agent.contains("macintosh") ||
            agent.contains("linux") -> Icons.Outlined.Computer

        agent.contains("mozilla") ||
            agent.contains("chrome") ||
            agent.contains("safari") ||
            agent.contains("firefox") -> Icons.Outlined.Language

        else -> Icons.Outlined.Devices
    }
}
