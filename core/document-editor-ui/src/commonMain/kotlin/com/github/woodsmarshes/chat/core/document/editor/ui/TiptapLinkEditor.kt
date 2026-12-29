package com.github.woodsmarshes.chat.core.document.editor.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndSelectAll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardReturn
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.github.woodsmarshes.chat.core.document.TiptapDocumentException
import com.github.woodsmarshes.chat.core.document.TiptapMark
import com.github.woodsmarshes.chat.core.document.editor.removeActiveLink
import com.github.woodsmarshes.chat.core.document.editor.removeLink
import com.github.woodsmarshes.chat.core.document.editor.setLink
import com.github.woodsmarshes.chat.core.document.editor.updateActiveLink
import com.github.woodsmarshes.chat.core.ui.components.AppTooltip
import com.github.woodsmarshes.chat.core.ui.components.AppTooltipPosition
import com.github.woodsmarshes.chat.core.ui.resources.LocalStrings
import com.github.woodsmarshes.chat.lyricist.Strings
import kotlinx.coroutines.flow.drop
import kotlin.math.roundToInt

private val LINK_EDITOR_WIDTH = 320.dp
private val LINK_EDITOR_HORIZONTAL_PADDING = 8.dp
private val LINK_EDITOR_ACTION_SPACING = 2.dp
private val LINK_EDITOR_ANCHOR_GAP = 4.dp
private val LINK_EDITOR_SCREEN_MARGIN = 8.dp

private val ALLOWED_LINK_SCHEMES = setOf("http", "https", "mailto", "tel")

private enum class LinkEditorError {
    SCHEME,
    APPLY,
    OPEN_SCHEME,
    OPEN_FAILED,
}

private fun linkEditorErrorMessage(
    error: LinkEditorError,
    strings: Strings,
): String =
    when (error) {
        LinkEditorError.SCHEME -> strings.editorLinkErrorScheme
        LinkEditorError.APPLY -> strings.editorLinkErrorApply
        LinkEditorError.OPEN_SCHEME -> strings.editorLinkErrorOpenScheme
        LinkEditorError.OPEN_FAILED -> strings.editorLinkErrorOpenFailed
    }

/** One-shot request from the editor surface or toolbar to open/toggle the link editor. */
data class LinkEditorRequest(
    val id: Long,
    val href: String,
    val autoFocusInput: Boolean = false,
    val toggle: Boolean = false,
)

/**
 * In-window floating link editor modeled after the web editor's link popover.
 *
 * It stays inside the editor composition so opening it from a link click does not steal focus
 * from the document; the URL field is only focused automatically when explicitly requested (for
 * example from the toolbar link button) or when the user clicks it.
 */
@Composable
fun TiptapLinkEditorOverlay(
    binding: TiptapEditorBinding,
    enabled: Boolean,
    request: LinkEditorRequest?,
    onRequestHandled: () -> Unit,
    pointerDownId: Long,
    pointerDownPosition: Offset,
    dismissRequestId: Long,
    anchorInRoot: Rect?,
    hostOriginInRoot: IntOffset,
    hostSize: IntSize,
    onVisibleChanged: (Boolean) -> Unit,
    editorFocusRequester: FocusRequester?,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val uriHandler = LocalUriHandler.current
    val activeLink =
        binding.snapshot.let {
            binding.engine.activeMarks
                .filterIsInstance<TiptapMark.Link>()
                .firstOrNull()
        }
    var open by remember(binding) { mutableStateOf(false) }
    val inputState = remember(binding) { TextFieldState() }
    var error by remember(binding) { mutableStateOf<LinkEditorError?>(null) }
    var autoFocusInput by remember(binding) { mutableStateOf(false) }
    var focusRequestKey by remember(binding) { mutableLongStateOf(0L) }
    var popupBoundsInRoot by remember(binding) { mutableStateOf<Rect?>(null) }
    var popupSize by remember(binding) { mutableStateOf(IntSize.Zero) }
    val lastHandledPointerDown = remember(binding) { mutableLongStateOf(0L) }
    val lastHandledRequest = remember(binding) { mutableLongStateOf(0L) }
    val lastHandledDismiss = remember(binding) { mutableLongStateOf(0L) }

    fun close(restoreFocus: Boolean) {
        if (!open) return
        open = false
        error = null
        if (restoreFocus) editorFocusRequester?.requestFocus()
    }

    fun openEditor(
        href: String,
        focusInput: Boolean,
    ) {
        inputState.setTextAndSelectAll(href)
        error = null
        autoFocusInput = focusInput
        focusRequestKey += 1L
        open = true
    }

    fun applyLink() {
        if (!enabled || !open) return
        val href = inputState.text.toString().trim()
        if (href.isEmpty()) return
        if (!isSafeEditorLinkHref(href)) {
            error = LinkEditorError.SCHEME
            return
        }
        val currentLink =
            binding.engine.activeMarks
                .filterIsInstance<TiptapMark.Link>()
                .firstOrNull()
        try {
            binding.performCommand {
                if (currentLink != null) {
                    val updated =
                        updateActiveLink(
                            href = href,
                            target = currentLink.target,
                            rel = currentLink.rel,
                            className = currentLink.className,
                            title = currentLink.title,
                        )
                    if (!updated) {
                        setLink(
                            href = href,
                            target = currentLink.target,
                            rel = currentLink.rel,
                            className = currentLink.className,
                            title = currentLink.title,
                        )
                    }
                } else {
                    setLink(href)
                }
            }
        } catch (_: TiptapDocumentException) {
            error = LinkEditorError.APPLY
            return
        }
        close(restoreFocus = true)
    }

    fun removeLink() {
        if (!enabled || !open) return
        if (binding.engine.activeMarks.none { it is TiptapMark.Link }) return
        binding.performCommand {
            if (!removeActiveLink()) removeLink()
        }
        close(restoreFocus = true)
    }

    fun openLinkInBrowser() {
        val href = inputState.text.toString().trim()
        if (!isOpenableEditorLinkHref(href)) {
            error = LinkEditorError.OPEN_SCHEME
            return
        }
        try {
            uriHandler.openUri(href)
        } catch (_: Exception) {
            error = LinkEditorError.OPEN_FAILED
        }
    }

    LaunchedEffect(enabled) {
        if (!enabled) close(restoreFocus = false)
    }

    LaunchedEffect(open) {
        onVisibleChanged(open)
        if (!open) popupBoundsInRoot = null
    }

    LaunchedEffect(enabled, pointerDownId, request?.id) {
        if (pointerDownId != 0L && pointerDownId != lastHandledPointerDown.longValue) {
            lastHandledPointerDown.longValue = pointerDownId
            val bounds = popupBoundsInRoot
            if (open && bounds != null) {
                val point =
                    Offset(
                        x = pointerDownPosition.x + hostOriginInRoot.x,
                        y = pointerDownPosition.y + hostOriginInRoot.y,
                    )
                if (!bounds.contains(point)) {
                    open = false
                    error = null
                }
            }
        }
        val pending = request
        if (pending != null && pending.id != lastHandledRequest.longValue) {
            lastHandledRequest.longValue = pending.id
            if (enabled) {
                if (pending.toggle && open) {
                    close(restoreFocus = true)
                } else {
                    openEditor(pending.href, pending.autoFocusInput)
                }
            }
            onRequestHandled()
        }
    }

    LaunchedEffect(inputState) {
        snapshotFlow { inputState.text.toString() }.drop(1).collect { error = null }
    }

    LaunchedEffect(dismissRequestId) {
        if (dismissRequestId != 0L && dismissRequestId != lastHandledDismiss.longValue) {
            lastHandledDismiss.longValue = dismissRequestId
            close(restoreFocus = true)
        }
    }

    val anchor = anchorInRoot
    if (!open || anchor == null) return

    val marginPx = with(density) { LINK_EDITOR_SCREEN_MARGIN.roundToPx() }
    val gapPx = with(density) { LINK_EDITOR_ANCHOR_GAP.roundToPx() }
    val availableWidthPx = (hostSize.width - marginPx * 2).coerceAtLeast(1)
    val popupWidthPx = minOf(with(density) { LINK_EDITOR_WIDTH.roundToPx() }, availableWidthPx)
    val maxX = maxOf(marginPx, hostSize.width - popupWidthPx - marginPx)
    val offsetX = (anchor.left - hostOriginInRoot.x).roundToInt().coerceIn(marginPx, maxX)
    val anchorTop = (anchor.top - hostOriginInRoot.y).roundToInt()
    val anchorBottom = (anchor.bottom - hostOriginInRoot.y).roundToInt()
    val belowY = anchorBottom + gapPx
    val aboveY = anchorTop - gapPx - popupSize.height
    val maxY = maxOf(marginPx, hostSize.height - popupSize.height - marginPx)
    val offsetY =
        when {
            popupSize.height <= 0 -> belowY
            belowY <= maxY -> belowY
            aboveY >= marginPx -> aboveY
            else -> belowY.coerceIn(marginPx, maxY)
        }

    Surface(
        modifier =
            modifier
                .offset { IntOffset(offsetX, offsetY) }
                .zIndex(2f)
                .width(with(density) { popupWidthPx.toDp() })
                .onGloballyPositioned { coordinates ->
                    if (popupSize != coordinates.size) popupSize = coordinates.size
                    val origin = coordinates.positionInRoot()
                    val bounds =
                        Rect(
                            left = origin.x,
                            top = origin.y,
                            right = origin.x + coordinates.size.width,
                            bottom = origin.y + coordinates.size.height,
                        )
                    if (popupBoundsInRoot != bounds) popupBoundsInRoot = bounds
                }.pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            awaitPointerEvent()
                        }
                    }
                },
        shape = RoundedCornerShape(16.dp),
        color = colors.surfaceContainerHigh,
        tonalElevation = 1.dp,
        shadowElevation = 8.dp,
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.5f)),
    ) {
        LinkEditorContent(
            inputState = inputState,
            error = error,
            canApply = enabled && inputState.text.isNotBlank(),
            canOpen = enabled && isOpenableEditorLinkHref(inputState.text.toString()),
            canRemove = enabled && activeLink != null,
            autoFocusInput = autoFocusInput,
            focusRequestKey = focusRequestKey,
            onDismissRequest = { close(restoreFocus = true) },
            onApply = ::applyLink,
            onOpen = ::openLinkInBrowser,
            onRemove = ::removeLink,
        )
    }
}

@Composable
private fun LinkEditorContent(
    inputState: TextFieldState,
    error: LinkEditorError?,
    canApply: Boolean,
    canOpen: Boolean,
    canRemove: Boolean,
    autoFocusInput: Boolean,
    focusRequestKey: Long,
    onDismissRequest: () -> Unit,
    onApply: () -> Unit,
    onOpen: () -> Unit,
    onRemove: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val strings = LocalStrings.current
    val errorMessage = error?.let { linkEditorErrorMessage(it, strings) }
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(focusRequestKey, autoFocusInput) {
        if (autoFocusInput) {
            focusRequester.requestFocus()
        }
    }
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = LINK_EDITOR_HORIZONTAL_PADDING, vertical = 8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(LINK_EDITOR_ACTION_SPACING),
        ) {
            OutlinedTextField(
                state = inputState,
                modifier =
                    Modifier
                        .weight(1f)
                        .focusRequester(focusRequester)
                        .onPreviewKeyEvent { event ->
                            if (event.type != KeyEventType.KeyDown) {
                                return@onPreviewKeyEvent false
                            }
                            when (event.key) {
                                Key.Enter,
                                Key.NumPadEnter,
                                -> {
                                    if (canApply) onApply()
                                    true
                                }

                                Key.Escape -> {
                                    onDismissRequest()
                                    true
                                }

                                else -> {
                                    false
                                }
                            }
                        }.semantics { contentDescription = strings.editorLinkAddressCd },
                placeholder = { Text(strings.editorLinkPlaceholder, maxLines = 1) },
                lineLimits = TextFieldLineLimits.SingleLine,
                textStyle = MaterialTheme.typography.bodyMedium,
                shape = RoundedCornerShape(10.dp),
                isError = errorMessage != null,
                keyboardOptions =
                    KeyboardOptions(
                        keyboardType = KeyboardType.Uri,
                        imeAction = ImeAction.Done,
                        autoCorrectEnabled = false,
                    ),
                onKeyboardAction = KeyboardActionHandler { if (canApply) onApply() },
            )
            LinkEditorActionButton(
                icon = Icons.AutoMirrored.Outlined.KeyboardReturn,
                label = strings.editorLinkApply,
                enabled = canApply,
                onClick = onApply,
            )
            Box(
                modifier =
                    Modifier
                        .padding(horizontal = 2.dp)
                        .width(1.dp)
                        .height(24.dp)
                        .background(colors.outlineVariant.copy(alpha = 0.5f)),
            )
            LinkEditorActionButton(
                icon = Icons.AutoMirrored.Outlined.OpenInNew,
                label = strings.editorLinkOpen,
                enabled = canOpen,
                onClick = onOpen,
            )
            LinkEditorActionButton(
                icon = Icons.Outlined.Delete,
                label = strings.editorLinkRemove,
                enabled = canRemove,
                onClick = onRemove,
            )
        }
        if (!errorMessage.isNullOrBlank()) {
            Text(
                text = errorMessage,
                style = MaterialTheme.typography.labelSmall,
                color = colors.error,
                modifier =
                    Modifier
                        .padding(start = 8.dp, top = 4.dp)
                        .semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
    }
}

@Composable
private fun LinkEditorActionButton(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    AppTooltip(text = label, position = AppTooltipPosition.Above) {
        IconButton(
            onClick = onClick,
            enabled = enabled,
            modifier = Modifier.size(40.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint =
                    if (enabled) {
                        colors.onSurfaceVariant
                    } else {
                        colors.onSurface.copy(alpha = 0.38f)
                    },
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/** Mirrors the document model's scheme guard for immediate UI validation. */
internal fun isSafeEditorLinkHref(value: String): Boolean {
    val trimmed = value.trim()
    if (trimmed.isEmpty()) return false
    val scheme = editorLinkScheme(trimmed) ?: return true
    return scheme in ALLOWED_LINK_SCHEMES
}

internal fun isOpenableEditorLinkHref(value: String): Boolean {
    val scheme = editorLinkScheme(value.trim()) ?: return false
    return scheme in ALLOWED_LINK_SCHEMES
}

private fun editorLinkScheme(value: String): String? {
    val cleaned =
        value
            .trim { it <= ' ' }
            .replace("\t", "")
            .replace("\n", "")
            .replace("\r", "")
    if (cleaned.isEmpty() || !cleaned[0].isAsciiLinkLetter()) return null
    var index = 1
    while (index < cleaned.length) {
        val char = cleaned[index]
        if (char == ':') return cleaned.substring(0, index).lowercase()
        if (!char.isAsciiLinkLetterOrDigit() && char != '+' && char != '-' && char != '.') return null
        index++
    }
    return null
}

private fun Char.isAsciiLinkLetter(): Boolean = this in 'a'..'z' || this in 'A'..'Z'

private fun Char.isAsciiLinkLetterOrDigit(): Boolean = isAsciiLinkLetter() || this in '0'..'9'
