package com.github.woodsmarshes.web.pages

import com.github.woodsmarshes.chat.core.contract.dto.auth.AuthSessionInfo
import com.github.woodsmarshes.chat.core.contract.dto.auth.AuthSessionListResponse
import com.github.woodsmarshes.chat.core.network.api.rest.AuthApi
import com.github.woodsmarshes.web.Router
import com.github.woodsmarshes.web.koinInject
import com.github.woodsmarshes.web.state.useCurrentContext
import kotlinx.browser.window
import kotlinx.coroutines.CancellationException
import react.FC
import react.Key
import react.Props
import react.dom.html.ReactHTML.button
import react.dom.html.ReactHTML.div
import react.dom.html.ReactHTML.h1
import react.dom.html.ReactHTML.h2
import react.dom.html.ReactHTML.li
import react.dom.html.ReactHTML.p
import react.dom.html.ReactHTML.strong
import react.dom.html.ReactHTML.ul
import react.useEffect
import react.useState
import web.cssom.ClassName
import kotlin.js.Date
import kotlin.uuid.Uuid

private sealed interface DeviceAction {
    data object List : DeviceAction

    data object Others : DeviceAction

    data class One(
        val id: Uuid,
    ) : DeviceAction
}

private external interface DeviceSessionsProps : Props {
    var generation: Long
}

val SettingsPage =
    FC<Props> {
        val status = useCurrentContext()
        div {
            className = ClassName("settings-page")
            div {
                className = ClassName("settings-card")
                h1 { +"账号与安全" }
                when {
                    !status.initialized -> {
                        p { +"正在读取登录状态…" }
                    }

                    !status.isLoggedIn -> {
                        button {
                            className = ClassName("btn btn-primary")
                            onClick = { Router.navigate("/login?returnUrl=/settings") }
                            +"登录后管理设备"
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
        var action by useState<DeviceAction?>(DeviceAction.List)
        var error by useState<String?>(null)

        useEffect(action) {
            val request = action ?: return@useEffect
            error = null
            var updating = request != DeviceAction.List
            try {
                when (request) {
                    DeviceAction.List -> Unit
                    DeviceAction.Others -> api.revokeOtherSessions(generation)
                    is DeviceAction.One -> api.revokeSession(generation, request.id)
                }
                updating = false
                sessions = api.listSessions(generation)
                action = null
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                sessions = null
                error = if (updating) "未能确认设备已退出，请刷新列表后核对。" else "无法加载登录设备，请重试。"
                action = null
            }
        }

        val list = sessions
        val currentId = list?.currentSessionId
        val busy = action != null
        h2 { +"登录设备" }
        p { +"退出其他设备不会影响当前设备。" }
        if (busy) p { +"正在更新登录设备…" }
        error?.let { message -> p { +message } }
        button {
            className = ClassName("btn btn-secondary")
            disabled = busy
            onClick = { action = DeviceAction.List }
            +if (error == null) "刷新列表" else "重试"
        }
        val devices =
            list?.items.orEmpty().sortedWith(
                compareByDescending<AuthSessionInfo> { it.isCurrent || it.id == currentId }
                    .thenByDescending { it.lastUsedAt ?: it.createdAt },
            )
        if (currentId != null && devices.any { !it.isCurrent && it.id != currentId }) {
            button {
                className = ClassName("btn btn-secondary")
                disabled = busy
                onClick = {
                    if (window.confirm("除当前设备外，其他设备都需要重新登录。确定要退出吗？")) action = DeviceAction.Others
                }
                +"退出所有其他设备"
            }
        }
        if (list != null && devices.isEmpty()) p { +"没有活动的登录设备" }
        if (devices.isNotEmpty()) {
            ul {
                className = ClassName("device-sessions-list")
                devices.forEach { device ->
                    val current = device.isCurrent || device.id == currentId
                    li {
                        key = Key(device.id.toString())
                        val name =
                            device.deviceName?.takeIf(String::isNotBlank)
                                ?: device.ipAddress?.takeIf(String::isNotBlank)
                                ?: "未命名设备"
                        strong { +name }
                        if (current) p { +"当前设备" }
                        device.ipAddress?.takeIf(String::isNotBlank)?.let { ip -> p { +"IP：$ip" } }
                        val time = Date((device.lastUsedAt ?: device.createdAt).toEpochMilliseconds().toDouble()).toLocaleString()
                        p { +(if (device.lastUsedAt != null) "最近活动：$time" else "登录时间：$time") }
                        if (!current && currentId != null) {
                            button {
                                className = ClassName("btn btn-secondary")
                                disabled = busy
                                onClick = {
                                    if (window.confirm("退出「$name」？此设备需要重新登录才能继续使用。")) {
                                        action = DeviceAction.One(device.id)
                                    }
                                }
                                +"退出此设备"
                            }
                        }
                    }
                }
            }
        }
    }
