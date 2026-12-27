package com.github.woodsmarshes.web.pages

import com.github.woodsmarshes.chat.core.contract.dto.auth.AuthSessionInfo
import com.github.woodsmarshes.chat.core.contract.dto.auth.AuthSessionListResponse
import com.github.woodsmarshes.chat.core.network.api.rest.AuthApi
import com.github.woodsmarshes.web.Router
import com.github.woodsmarshes.web.koinInject
import com.github.woodsmarshes.web.state.useCurrentContext
import com.github.woodsmarshes.web.wrapper.tiptap.articleText
import kotlinx.browser.window
import kotlinx.coroutines.CancellationException
import react.FC
import react.Key
import react.Props
import react.dom.html.ReactHTML.button
import react.dom.html.ReactHTML.div
import react.dom.html.ReactHTML.h1
import react.dom.html.ReactHTML.h2
import react.dom.html.ReactHTML.p
import react.dom.html.ReactHTML.span
import react.useEffect
import react.useState
import web.cssom.ClassName
import kotlin.js.Date
import kotlin.uuid.Uuid

private sealed interface DeviceAction {
    data object Load : DeviceAction

    data object Others : DeviceAction

    data class One(
        val id: Uuid,
    ) : DeviceAction
}

private enum class DeviceSessionsError { LOAD, REVOKE }

private external interface DeviceSessionsProps : Props {
    var generation: Long
}

val SettingsPage =
    FC<Props> {
        val status = useCurrentContext()
        div {
            className = ClassName("settings-page")
            div {
                className = ClassName("settings-shell")
                h1 {
                    className = ClassName("settings-title")
                    +articleText("Sign-in devices")
                }
                when {
                    !status.initialized -> {
                        div {
                            className = ClassName("settings-card")
                            p {
                                className = ClassName("settings-placeholder")
                                +articleText("Reading sign-in status…")
                            }
                        }
                    }

                    !status.isLoggedIn -> {
                        div {
                            className = ClassName("settings-card")
                            button {
                                className = ClassName("btn btn-primary")
                                onClick = { Router.navigate("/login?returnUrl=/settings") }
                                +articleText("Sign in to manage devices")
                            }
                        }
                    }

                    else -> {
                        DeviceSessions {
                            key = Key(status.generation.toString())
                            generation = status.generation
                        }
                    }
                }
            }
        }
    }

private val DeviceSessions =
    FC<DeviceSessionsProps> { props ->
        val generation = props.generation
        val api = koinInject<AuthApi>()
        var sessions by useState<AuthSessionListResponse?>(null)
        var action by useState<DeviceAction?>(DeviceAction.Load)
        var error by useState<DeviceSessionsError?>(null)

        useEffect(action) {
            val request = action ?: return@useEffect
            error = null
            if (request != DeviceAction.Load) {
                try {
                    when (request) {
                        DeviceAction.Load -> Unit
                        DeviceAction.Others -> api.revokeOtherSessions(generation)
                        is DeviceAction.One -> api.revokeSession(generation, request.id)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    error = DeviceSessionsError.REVOKE
                    action = null
                    return@useEffect
                }
            }
            try {
                sessions = api.listSessions(generation)
                action = null
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                error = DeviceSessionsError.LOAD
                action = null
            }
        }

        val list = sessions
        val currentId = list?.currentSessionId
        val busy = action != null
        val devices =
            list?.items.orEmpty().sortedWith(
                compareByDescending<AuthSessionInfo> { it.isCurrent || it.id == currentId }
                    .thenByDescending { it.lastUsedAt ?: it.createdAt },
            )
        val currentDevice = devices.firstOrNull { it.isCurrent || it.id == currentId }
        val otherDevices = devices.filterNot { it.isCurrent || it.id == currentId }
        val canManage = !busy && error == null && currentId != null
        val canRevokeOthers = canManage && otherDevices.isNotEmpty()
        val refreshLabel = if (error == null) articleText("Refresh list") else articleText("Retry")

        div {
            className = ClassName("device-sessions")
            div {
                className = ClassName("device-sessions-card")
                div {
                    className = ClassName("device-sessions-action-head")
                    div { className = ClassName("device-icon-tile device-icon-tile-devices") }
                    p {
                        className = ClassName("device-sessions-description")
                        +articleText("Review devices that are still signed in. Signing out other devices does not affect this one.")
                    }
                }
                div { className = ClassName("device-sessions-divider") }
                div {
                    className = ClassName("device-sessions-actions")
                    button {
                        className = ClassName("btn btn-secondary")
                        disabled = busy
                        onClick = { action = DeviceAction.Load }
                        +refreshLabel
                    }
                    button {
                        className = ClassName("btn btn-danger")
                        disabled = !canRevokeOthers
                        onClick = {
                            if (window.confirm(articleText("Other devices will need to sign in again. Sign out all other devices?"))) {
                                action = DeviceAction.Others
                            }
                        }
                        +articleText("Sign out all other devices")
                    }
                }
            }
            if (busy) {
                div {
                    className = ClassName("device-sessions-state")
                    div { className = ClassName("loading-spinner") }
                    p { +articleText("Loading sign-in devices…") }
                }
            } else {
                error?.let { currentError ->
                    div {
                        className = ClassName("device-sessions-card device-sessions-error")
                        div { className = ClassName("device-icon-tile device-icon-tile-error") }
                        p {
                            +if (currentError == DeviceSessionsError.LOAD) {
                                articleText("Could not load sign-in devices. Try again.")
                            } else {
                                articleText("Could not confirm the device was signed out. Refresh the list to check.")
                            }
                        }
                    }
                }
                if (list != null) {
                    if (devices.isEmpty()) {
                        div {
                            className = ClassName("device-sessions-empty")
                            div { className = ClassName("device-icon-tile device-icon-tile-lg device-icon-tile-devices") }
                            p { +articleText("No active sign-in devices") }
                        }
                    } else {
                        currentDevice?.let { device ->
                            h2 {
                                className = ClassName("device-sessions-section-title")
                                +articleText("Current device")
                            }
                            div {
                                className = ClassName("device-sessions-card")
                                div {
                                    className = ClassName("device-session-row")
                                    div { className = ClassName("device-icon-tile ${deviceIconClass(device)}") }
                                    div {
                                        className = ClassName("device-session-info")
                                        div {
                                            className = ClassName("device-session-name-row")
                                            span {
                                                className = ClassName("device-session-name")
                                                +deviceName(device)
                                            }
                                            span {
                                                className = ClassName("device-session-badge")
                                                +articleText("Current device")
                                            }
                                        }
                                        div {
                                            className = ClassName("device-session-meta")
                                            device.ipAddress?.takeIf(String::isNotBlank)?.let { ip ->
                                                p {
                                                    +articleText("IP: {ip}").replace("{ip}", ip)
                                                }
                                            }
                                            p { +deviceMetadataText(device) }
                                        }
                                    }
                                }
                            }
                        }
                        if (otherDevices.isNotEmpty()) {
                            h2 {
                                className = ClassName("device-sessions-section-title")
                                +articleText("Other devices ({count})")
                                    .replace("{count}", otherDevices.size.toString())
                            }
                            div {
                                className = ClassName("device-sessions-card")
                                otherDevices.forEachIndexed { index, device ->
                                    val name = deviceName(device)
                                    div {
                                        key = Key(device.id.toString())
                                        className = ClassName("device-session-row device-session-row-other")
                                        div { className = ClassName("device-icon-tile ${deviceIconClass(device)}") }
                                        div {
                                            className = ClassName("device-session-info")
                                            span {
                                                className = ClassName("device-session-name")
                                                +name
                                            }
                                            div {
                                                className = ClassName("device-session-meta")
                                                device.ipAddress?.takeIf(String::isNotBlank)?.let { ip ->
                                                    p {
                                                        +articleText("IP: {ip}").replace("{ip}", ip)
                                                    }
                                                }
                                                p { +deviceMetadataText(device) }
                                            }
                                        }
                                        button {
                                            className = ClassName("device-session-revoke")
                                            disabled = !canManage
                                            onClick = {
                                                val confirmMessage =
                                                    articleText(
                                                        "Sign out “{name}”? This device will need to sign in again. Sign out?",
                                                    ).replace("{name}", name)
                                                if (window.confirm(confirmMessage)) {
                                                    action = DeviceAction.One(device.id)
                                                }
                                            }
                                            +articleText("Sign out")
                                        }
                                    }
                                    if (index != otherDevices.lastIndex) {
                                        div { className = ClassName("device-sessions-divider") }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

private fun deviceName(device: AuthSessionInfo): String = device.deviceName?.takeIf(String::isNotBlank) ?: articleText("Unnamed device")

private fun deviceTime(device: AuthSessionInfo): String =
    Date((device.lastUsedAt ?: device.createdAt).toEpochMilliseconds().toDouble()).toLocaleString()

private fun deviceMetadataText(device: AuthSessionInfo): String {
    val time = deviceTime(device)
    return if (device.lastUsedAt != null) {
        articleText("Last active: {time}").replace("{time}", time)
    } else {
        articleText("Signed in: {time}").replace("{time}", time)
    }
}

private fun deviceIconClass(device: AuthSessionInfo): String {
    val name = device.deviceName.orEmpty().lowercase()
    val agent = device.userAgent.orEmpty().lowercase()
    return when {
        name == "web" || name.startsWith("web ") -> "device-icon-tile-web"

        name.contains("android") ||
            name.contains("iphone") ||
            name.contains("ipad") ||
            agent.contains("android") ||
            agent.contains("iphone") ||
            agent.contains("ipad") -> "device-icon-tile-phone"

        name.startsWith("desktop") ||
            name.contains("windows") ||
            name.contains("macos") ||
            name.contains("mac os") ||
            name.contains("linux") ||
            agent.contains("windows") ||
            agent.contains("macintosh") ||
            agent.contains("linux") -> "device-icon-tile-desktop"

        agent.contains("mozilla") ||
            agent.contains("chrome") ||
            agent.contains("safari") ||
            agent.contains("firefox") -> "device-icon-tile-web"

        else -> "device-icon-tile-devices"
    }
}
