package com.github.woodsmarshes.chat.core.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Tab
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults.Indicator
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.github.woodsmarshes.chat.core.ui.theme.isMiuixTheme
import kotlinx.coroutines.withTimeoutOrNull
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.window.WindowBottomSheet
import top.yukonga.miuix.kmp.window.WindowDialog
import androidx.compose.material3.ButtonDefaults as M3ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator as M3CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton as M3ExtendedFloatingActionButton
import androidx.compose.material3.FloatingActionButton as M3FloatingActionButton
import androidx.compose.material3.HorizontalDivider as M3HorizontalDivider
import androidx.compose.material3.Icon as M3Icon
import androidx.compose.material3.Text as M3Text
import androidx.compose.material3.TextButton as M3TextButton
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState as rememberM3PullToRefreshState
import top.yukonga.miuix.kmp.basic.ButtonDefaults as MiuixButtonDefaults
import top.yukonga.miuix.kmp.basic.FloatingActionButton as MiuixFloatingActionButton
import top.yukonga.miuix.kmp.basic.HorizontalDivider as MiuixHorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon as MiuixIcon
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator as MiuixInfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.PullToRefresh as MiuixPullToRefresh
import top.yukonga.miuix.kmp.basic.TabRow as MiuixTabRow
import top.yukonga.miuix.kmp.basic.TabRowWithContour as MiuixTabRowWithContour
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.basic.TextButton as MiuixTextButton
import top.yukonga.miuix.kmp.basic.TextField as MiuixTextField
import top.yukonga.miuix.kmp.basic.TextFieldDefaults as MiuixTextFieldDefaults
import top.yukonga.miuix.kmp.basic.rememberPullToRefreshState as rememberMiuixPullToRefreshState

/**
 * Dual-style progress indicator: renders Miuix's [MiuixInfiniteProgressIndicator]
 * in Miuix mode and Material 3's [M3CircularProgressIndicator] in M3 mode.
 */
@Composable
fun AppProgressIndicator(
    modifier: Modifier = Modifier,
    size: Dp = 28.dp,
    strokeWidth: Dp = 2.5.dp,
    color: Color = Color.Unspecified,
) {
    if (isMiuixTheme()) {
        val resolvedColor = if (color != Color.Unspecified) color else MiuixTheme.colorScheme.primary
        MiuixInfiniteProgressIndicator(
            modifier = modifier,
            size = size,
            strokeWidth = strokeWidth,
            color = resolvedColor,
        )
    } else {
        val resolvedColor = if (color != Color.Unspecified) color else MaterialTheme.colorScheme.primary
        M3CircularProgressIndicator(
            modifier = modifier.size(size),
            strokeWidth = strokeWidth,
            color = resolvedColor,
        )
    }
}

/**
 * Dual-style FloatingActionButton: renders Miuix's [MiuixFloatingActionButton]
 * in Miuix mode and Material 3's [M3FloatingActionButton] in M3 mode.
 */
@Composable
fun AppFloatingActionButton(
    onClick: () -> Unit,
    icon: ImageVector,
    contentDescription: String?,
    modifier: Modifier = Modifier,
) {
    if (isMiuixTheme()) {
        MiuixFloatingActionButton(
            onClick = onClick,
            modifier = modifier,
            containerColor = MiuixTheme.colorScheme.primary,
            minWidth = 56.dp,
            minHeight = 56.dp,
        ) {
            MiuixIcon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = MiuixTheme.colorScheme.onPrimary,
            )
        }
    } else {
        M3FloatingActionButton(
            onClick = onClick,
            modifier = modifier,
        ) {
            M3Icon(
                imageVector = icon,
                contentDescription = contentDescription,
            )
        }
    }
}

/**
 * Dual-style ExtendedFloatingActionButton.
 */
@Composable
fun AppExtendedFloatingActionButton(
    onClick: () -> Unit,
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
) {
    if (isMiuixTheme()) {
        MiuixFloatingActionButton(
            onClick = onClick,
            modifier = modifier,
            containerColor = MiuixTheme.colorScheme.primary,
            minWidth = 96.dp,
            minHeight = 52.dp,
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MiuixIcon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MiuixTheme.colorScheme.onPrimary,
                )
                Spacer(modifier = Modifier.width(8.dp))
                MiuixText(
                    text = label,
                    color = MiuixTheme.colorScheme.onPrimary,
                    style = MiuixTheme.textStyles.button,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    } else {
        M3ExtendedFloatingActionButton(
            onClick = onClick,
            modifier = modifier,
            icon = { M3Icon(icon, contentDescription = null) },
            text = { M3Text(label) },
        )
    }
}

/**
 * Dual-style TabRow: renders Miuix's [MiuixTabRowWithContour] (or [MiuixTabRow])
 * in Miuix mode and Material 3's [PrimaryTabRow] / [SecondaryTabRow] in M3 mode.
 */
@Composable
fun AppTabRow(
    tabs: List<String>,
    selectedTabIndex: Int,
    onTabSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
    withContour: Boolean = true,
) {
    if (isMiuixTheme()) {
        if (withContour) {
            MiuixTabRowWithContour(
                tabs = tabs,
                selectedTabIndex = selectedTabIndex,
                onTabSelected = onTabSelected,
                modifier = modifier.fillMaxWidth(),
            )
        } else {
            MiuixTabRow(
                tabs = tabs,
                selectedTabIndex = selectedTabIndex,
                onTabSelected = onTabSelected,
                modifier = modifier.fillMaxWidth(),
            )
        }
    } else {
        if (withContour) {
            SecondaryTabRow(
                selectedTabIndex = selectedTabIndex,
                modifier = modifier.fillMaxWidth(),
                containerColor = Color.Transparent,
                divider = {},
            ) {
                tabs.forEachIndexed { index, title ->
                    Tab(
                        selected = selectedTabIndex == index,
                        onClick = { onTabSelected(index) },
                        text = { M3Text(title) },
                    )
                }
            }
        } else {
            PrimaryTabRow(
                selectedTabIndex = selectedTabIndex,
                modifier = modifier.fillMaxWidth(),
            ) {
                tabs.forEachIndexed { index, title ->
                    Tab(
                        selected = selectedTabIndex == index,
                        onClick = { onTabSelected(index) },
                        text = { M3Text(title) },
                    )
                }
            }
        }
    }
}

/**
 * Dual-style PullToRefresh container: renders Miuix's [MiuixPullToRefresh]
 * in Miuix mode and Material 3's [PullToRefreshBox] in M3 mode.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppPullToRefreshBox(
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    if (isMiuixTheme()) {
        val state = rememberMiuixPullToRefreshState()
        MiuixPullToRefresh(
            isRefreshing = isRefreshing,
            onRefresh = onRefresh,
            modifier = modifier.fillMaxSize(),
            pullToRefreshState = state,
            color = MiuixTheme.colorScheme.primary,
            content = content,
        )
    } else {
        val state = rememberM3PullToRefreshState()
        PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = onRefresh,
            modifier = modifier.fillMaxSize(),
            state = state,
            indicator = {
                Indicator(
                    modifier = Modifier.align(Alignment.TopCenter),
                    isRefreshing = isRefreshing,
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    state = state,
                )
            },
        ) {
            content()
        }
    }
}

private const val IME_HIDE_TIMEOUT_MILLIS = 600L

/**
 * Dual-style BottomSheet: renders Miuix's [WindowBottomSheet] in Miuix mode
 * and Material 3's [ModalBottomSheet] in M3 mode.
 *
 * On Android, mounting either sheet while the IME is visible steals focus and makes the
 * keyboard collapse after the sheet appears. Wait for the keyboard to finish hiding before
 * mounting a newly shown sheet.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppModalBottomSheet(
    show: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    title: String? = null,
    onDismissFinished: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val ime = rememberImeSheetAnimation()
    val density = LocalDensity.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    var imeReady by remember { mutableStateOf(false) }

    LaunchedEffect(show) {
        if (!show) {
            imeReady = false
            return@LaunchedEffect
        }
        if (ime.isActive) {
            imeReady = false
            focusManager.clearFocus(force = true)
            keyboardController?.hide()
            withTimeoutOrNull(IME_HIDE_TIMEOUT_MILLIS) {
                ime.awaitHidden(density)
            }
        }
        imeReady = true
    }

    val sheetShown = show && imeReady
    val currentOnDismissRequest by rememberUpdatedState(onDismissRequest)
    val currentOnDismissFinished by rememberUpdatedState(onDismissFinished)

    if (isMiuixTheme()) {
        WindowBottomSheet(
            show = sheetShown,
            onDismissRequest = currentOnDismissRequest,
            onDismissFinished = { currentOnDismissFinished?.invoke() },
            modifier = modifier,
            title = title,
        ) {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(bottom = 16.dp),
                content = content,
            )
        }
    } else {
        val sheetState = rememberBottomSheetState(initialValue = SheetValue.Hidden)
        var isMounted by remember { mutableStateOf(false) }
        var hasShown by remember { mutableStateOf(false) }
        var finishPending by remember { mutableStateOf(false) }

        LaunchedEffect(sheetState) {
            snapshotFlow { sheetState.isVisible || sheetState.targetValue != SheetValue.Hidden }
                .collect { visible ->
                    if (visible) hasShown = true
                }
        }

        // Hide in the effect's own coroutine: a new `sheetShown` value or leaving composition
        // cancels the pending hide before it can unmount or finish the sheet.
        LaunchedEffect(sheetShown) {
            if (sheetShown) {
                if (isMounted) {
                    // A hide was cancelled mid-flight; the sheet's own show effect already ran.
                    sheetState.show()
                } else {
                    isMounted = true
                }
            } else if (isMounted) {
                if (sheetState.isVisible || sheetState.targetValue != SheetValue.Hidden) {
                    hasShown = true
                }
                sheetState.hide()
                if (!sheetState.isVisible) {
                    isMounted = false
                    if (hasShown) {
                        finishPending = true
                        hasShown = false
                    }
                }
            }
        }

        // Report dismissal only after the recomposition that unmounted the sheet was applied.
        LaunchedEffect(isMounted, finishPending) {
            if (!isMounted && finishPending) {
                finishPending = false
                currentOnDismissFinished?.invoke()
            }
        }

        if (isMounted) {
            ModalBottomSheet(
                // Only forward the request; the parent owns `show`. Unmounting here would
                // fake a dismissal when the parent defers or rejects it.
                onDismissRequest = { currentOnDismissRequest() },
                modifier = modifier,
                sheetState = sheetState,
                shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
            ) {
                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 16.dp),
                ) {
                    if (title != null) {
                        M3Text(
                            text = title,
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                    }
                    content()
                }
            }
        }
    }
}

/**
 * Dual-style Dialog: renders Miuix's [WindowDialog] with Miuix [MiuixTextButton]
 * actions in Miuix mode, and Material 3's [AlertDialog] in M3 mode.
 */
@Composable
fun AppAlertDialog(
    show: Boolean,
    onDismissRequest: () -> Unit,
    title: String,
    modifier: Modifier = Modifier,
    summary: String? = null,
    confirmLabel: String? = null,
    onConfirm: (() -> Unit)? = null,
    confirmEnabled: Boolean = true,
    confirmDanger: Boolean = false,
    dismissLabel: String? = null,
    onDismiss: (() -> Unit)? = null,
    dismissEnabled: Boolean = true,
    content: (@Composable ColumnScope.() -> Unit)? = null,
) {
    if (isMiuixTheme()) {
        WindowDialog(
            show = show,
            onDismissRequest = onDismissRequest,
            modifier = modifier,
            title = title,
            summary = summary,
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                if (content != null) {
                    Column(
                        modifier =
                            Modifier
                                .weight(1f, fill = false)
                                .fillMaxWidth(),
                    ) {
                        content()
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                }
                if (dismissLabel != null || confirmLabel != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (dismissLabel != null && onDismiss != null) {
                            MiuixTextButton(
                                text = dismissLabel,
                                onClick = onDismiss,
                                enabled = dismissEnabled,
                                modifier = Modifier.weight(1f),
                                colors = MiuixButtonDefaults.textButtonColors(),
                            )
                        }
                        if (confirmLabel != null && onConfirm != null) {
                            val confirmColors =
                                if (confirmDanger) {
                                    MiuixButtonDefaults.textButtonColors(
                                        color = MiuixTheme.colorScheme.error,
                                        textColor = MiuixTheme.colorScheme.onError,
                                    )
                                } else {
                                    MiuixButtonDefaults.textButtonColorsPrimary()
                                }
                            MiuixTextButton(
                                text = confirmLabel,
                                onClick = onConfirm,
                                enabled = confirmEnabled,
                                modifier = Modifier.weight(1f),
                                colors = confirmColors,
                            )
                        }
                    }
                }
            }
        }
    } else if (show) {
        AlertDialog(
            onDismissRequest = onDismissRequest,
            modifier = modifier,
            title = { M3Text(title) },
            text = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    if (summary != null) {
                        M3Text(summary)
                        if (content != null) {
                            Spacer(modifier = Modifier.height(12.dp))
                        }
                    }
                    content?.invoke(this)
                }
            },
            confirmButton = {
                if (confirmLabel != null && onConfirm != null) {
                    M3TextButton(
                        onClick = onConfirm,
                        enabled = confirmEnabled,
                        colors =
                            if (confirmDanger) {
                                M3ButtonDefaults.textButtonColors(
                                    contentColor = MaterialTheme.colorScheme.error,
                                )
                            } else {
                                M3ButtonDefaults.textButtonColors()
                            },
                    ) {
                        M3Text(confirmLabel)
                    }
                }
            },
            dismissButton =
                if (dismissLabel != null && onDismiss != null) {
                    {
                        M3TextButton(
                            onClick = onDismiss,
                            enabled = dismissEnabled,
                        ) {
                            M3Text(dismissLabel)
                        }
                    }
                } else {
                    null
                },
        )
    }
}

/** Tracks local edits so delayed parent emissions cannot roll back newer typing. */
internal class TextFieldSyncTracker(
    initialText: String,
) {
    private var appliedParentText: String = initialText
    private var lastObservedText: String = initialText
    private val recentInternalTexts = ArrayDeque<String>()

    /** Records a state observation and returns whether it is a new local edit. */
    fun onInternalTextChanged(text: String): Boolean {
        if (text == lastObservedText) return false
        lastObservedText = text
        if (text == appliedParentText) return false
        if (recentInternalTexts.lastOrNull() != text) {
            if (recentInternalTexts.size >= MAX_RECENT_INTERNAL_TEXTS) recentInternalTexts.removeFirst()
            recentInternalTexts.addLast(text)
        }
        return true
    }

    /** Returns whether a parent value should be written into the field state. */
    fun shouldApplyParentText(
        value: String,
        currentText: String,
    ): Boolean {
        if (value == currentText) {
            appliedParentText = value
            return false
        }
        if (value != appliedParentText && value in recentInternalTexts) return false
        appliedParentText = value
        return true
    }

    private companion object {
        const val MAX_RECENT_INTERNAL_TEXTS = 16
    }
}

/**
 * Selection for an externally pushed text value: keep a collapsed-at-start caret at the end
 * when growing from empty, otherwise clamp the existing selection into the new text.
 */
internal fun selectionForExternalText(
    oldText: String,
    selection: TextRange,
    newText: String,
): TextRange {
    if (oldText.isEmpty() && selection.start == 0 && selection.end == 0) {
        return TextRange(newText.length)
    }
    val start = selection.start.coerceIn(0, newText.length)
    val end = selection.end.coerceIn(0, newText.length)
    return if (start <= end) TextRange(start, end) else TextRange(end, start)
}

@Composable
private fun rememberSyncedTextFieldState(
    value: String,
    onValueChange: (String) -> Unit,
): TextFieldState {
    // The parent stays authoritative across recreation: a saveable TextFieldState would
    // restore old text and push it into the parent before the current value applies.
    val state = remember { TextFieldState(initialText = value) }
    val latestValue = rememberUpdatedState(value)
    val latestOnValueChange = rememberUpdatedState(onValueChange)
    val sync = remember(state) { TextFieldSyncTracker(initialText = value) }

    LaunchedEffect(state) {
        snapshotFlow { state.text.toString() }.collect { text ->
            if (!sync.onInternalTextChanged(text)) return@collect
            if (text != latestValue.value) latestOnValueChange.value(text)
        }
    }
    LaunchedEffect(state, value) {
        val currentText = state.text.toString()
        if (!sync.shouldApplyParentText(value, currentText)) return@LaunchedEffect
        val targetSelection = selectionForExternalText(currentText, state.selection, value)
        state.edit {
            replace(0, length, value)
            selection = targetSelection
        }
    }
    return state
}

private fun Modifier.fieldErrorSemantics(
    isError: Boolean,
    errorText: String?,
): Modifier {
    val message = errorText?.takeIf { isError && it.isNotBlank() } ?: return this
    return semantics { error(message) }
}

/**
 * Miuix text field with shared placeholder, error text, and icon slots.
 *
 * Miuix [top.yukonga.miuix.kmp.basic.TextField] only supports a single label slot. When a
 * [placeholder] is supplied the label is rendered as a caption above the field and the
 * placeholder takes the inner label slot; the field keeps the label as its accessible name.
 */
@Composable
private fun MiuixTextFieldBlock(
    state: TextFieldState,
    label: String,
    placeholder: String?,
    modifier: Modifier,
    enabled: Boolean,
    isError: Boolean,
    errorText: String?,
    leadingIcon: (@Composable () -> Unit)?,
    trailingIcon: (@Composable () -> Unit)?,
    keyboardOptions: KeyboardOptions,
    onKeyboardAction: KeyboardActionHandler?,
    lineLimits: TextFieldLineLimits,
    outputTransformation: OutputTransformation? = null,
    inputTransformation: InputTransformation? = null,
) {
    Column(modifier = modifier) {
        val borderColor =
            if (isError) {
                MiuixTheme.colorScheme.error
            } else {
                MiuixTheme.colorScheme.primary
            }
        if (placeholder != null) {
            MiuixText(
                text = label,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                style = MiuixTheme.textStyles.footnote1,
                modifier = Modifier.padding(start = 12.dp, bottom = 4.dp),
            )
        }
        MiuixTextField(
            state = state,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .fieldErrorSemantics(isError, errorText)
                    .then(
                        if (placeholder != null) {
                            Modifier.semantics { contentDescription = label }
                        } else {
                            Modifier
                        },
                    ),
            label = placeholder ?: label,
            useLabelAsPlaceholder = true,
            insideMargin = DpSize(16.dp, 14.dp),
            colors =
                MiuixTextFieldDefaults.textFieldColors(
                    borderColor = borderColor,
                ),
            enabled = enabled,
            leadingIcon =
                leadingIcon?.let { icon ->
                    {
                        Box(modifier = Modifier.padding(start = 14.dp)) {
                            icon()
                        }
                    }
                },
            trailingIcon =
                trailingIcon?.let { icon ->
                    {
                        Box(modifier = Modifier.padding(end = 14.dp)) {
                            icon()
                        }
                    }
                },
            keyboardOptions = keyboardOptions,
            onKeyboardAction = onKeyboardAction,
            lineLimits = lineLimits,
            inputTransformation = inputTransformation,
            outputTransformation = outputTransformation,
        )
        if (isError && !errorText.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(4.dp))
            MiuixText(
                text = errorText,
                color = MiuixTheme.colorScheme.error,
                style = MiuixTheme.textStyles.footnote1,
                modifier = Modifier.padding(start = 12.dp),
            )
        }
    }
}

/**
 * Dual-style TextField: renders Miuix's [MiuixTextField] in Miuix mode and
 * Material 3's [OutlinedTextField] in M3 mode.
 */
@Composable
fun AppTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    enabled: Boolean = true,
    isError: Boolean = false,
    errorText: String? = null,
    singleLine: Boolean = false,
    minLines: Int = 1,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    onKeyboardAction: KeyboardActionHandler? = null,
    inputTransformation: InputTransformation? = null,
) {
    val state = rememberSyncedTextFieldState(value, onValueChange)
    val hint = placeholder?.takeIf { it.isNotEmpty() }
    val lineLimits =
        if (singleLine) {
            TextFieldLineLimits.SingleLine
        } else {
            TextFieldLineLimits.MultiLine(
                minHeightInLines = minLines.coerceAtLeast(1),
                maxHeightInLines = maxLines.coerceAtLeast(minLines.coerceAtLeast(1)),
            )
        }

    if (isMiuixTheme()) {
        MiuixTextFieldBlock(
            state = state,
            label = label,
            placeholder = hint,
            modifier = modifier,
            enabled = enabled,
            isError = isError,
            errorText = errorText,
            leadingIcon = leadingIcon,
            trailingIcon = trailingIcon,
            keyboardOptions = keyboardOptions,
            onKeyboardAction = onKeyboardAction,
            lineLimits = lineLimits,
            inputTransformation = inputTransformation,
        )
    } else {
        OutlinedTextField(
            state = state,
            label = { M3Text(label) },
            placeholder = hint?.let { value -> { M3Text(value) } },
            modifier = modifier.fieldErrorSemantics(isError, errorText),
            enabled = enabled,
            isError = isError,
            supportingText =
                if (isError && !errorText.isNullOrBlank()) {
                    { M3Text(errorText) }
                } else {
                    null
                },
            leadingIcon = leadingIcon,
            trailingIcon = trailingIcon,
            keyboardOptions = keyboardOptions,
            onKeyboardAction = onKeyboardAction,
            lineLimits = lineLimits,
            inputTransformation = inputTransformation,
        )
    }
}

private object PasswordOutputTransformation : OutputTransformation {
    override fun TextFieldBuffer.transformOutput() {
        val count = length
        if (count > 0) replace(0, count, "•".repeat(count))
    }
}

/**
 * Dual-style password field backed by [TextFieldState], since the value-based TextField flavors
 * cannot mask input without the deprecated VisualTransformation.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppPasswordField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isError: Boolean = false,
    errorText: String? = null,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    visible: Boolean = false,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    onKeyboardAction: KeyboardActionHandler? = null,
    placeholder: String? = null,
    inputTransformation: InputTransformation? = null,
) {
    val state = rememberSyncedTextFieldState(value, onValueChange)
    val hint = placeholder?.takeIf { it.isNotEmpty() }
    val outputTransformation = if (visible) null else PasswordOutputTransformation

    if (isMiuixTheme()) {
        MiuixTextFieldBlock(
            state = state,
            label = label,
            placeholder = hint,
            modifier = modifier,
            enabled = enabled,
            isError = isError,
            errorText = errorText,
            leadingIcon = leadingIcon,
            trailingIcon = trailingIcon,
            keyboardOptions = keyboardOptions,
            onKeyboardAction = onKeyboardAction,
            lineLimits = TextFieldLineLimits.SingleLine,
            outputTransformation = outputTransformation,
            inputTransformation = inputTransformation,
        )
    } else {
        OutlinedSecureTextField(
            state = state,
            modifier = modifier.fieldErrorSemantics(isError, errorText),
            enabled = enabled,
            label = { M3Text(label) },
            placeholder = hint?.let { value -> { M3Text(value) } },
            leadingIcon = leadingIcon,
            trailingIcon = trailingIcon,
            supportingText =
                if (isError && !errorText.isNullOrBlank()) {
                    { M3Text(errorText) }
                } else {
                    null
                },
            isError = isError,
            textObfuscationMode = if (visible) TextObfuscationMode.Visible else TextObfuscationMode.Hidden,
            keyboardOptions = keyboardOptions,
            onKeyboardAction = onKeyboardAction,
            inputTransformation = inputTransformation,
        )
    }
}

/**
 * Dual-style horizontal divider.
 */
@Composable
fun AppHorizontalDivider(
    modifier: Modifier = Modifier,
    thickness: Dp = 0.5.dp,
) {
    if (isMiuixTheme()) {
        MiuixHorizontalDivider(
            modifier = modifier,
            thickness = thickness,
            color = MiuixTheme.colorScheme.dividerLine,
        )
    } else {
        M3HorizontalDivider(
            modifier = modifier,
            thickness = thickness,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
        )
    }
}

/**
 * Refined popup menu container with clean surface color, subtle border, and
 * rounded corners (avoiding M3's muddy tonal overlay and edge-to-edge item
 * highlight bars).
 */
@Composable
fun AppDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val isMiuix = isMiuixTheme()
    val containerColor =
        if (isMiuix) {
            MiuixTheme.colorScheme.surface
        } else {
            MaterialTheme.colorScheme.surface
        }
    val borderColor =
        if (isMiuix) {
            MiuixTheme.colorScheme.dividerLine
        } else {
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
        }

    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        modifier = modifier.widthIn(min = 156.dp),
        shape = RoundedCornerShape(14.dp),
        containerColor = containerColor,
        tonalElevation = 0.dp,
        shadowElevation = 8.dp,
        border = BorderStroke(0.5.dp, borderColor),
        content = content,
    )
}

/**
 * Inset rounded-pill menu item for [AppDropdownMenu]. Keyboard focusable so
 * desktop and switch-access users can move through and activate menu items.
 */
@Composable
fun AppDropdownMenuItem(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    leadingIcon: ImageVector? = null,
    enabled: Boolean = true,
    danger: Boolean = false,
) {
    val isMiuix = isMiuixTheme()
    val contentColor =
        when {
            !enabled -> {
                if (isMiuix) {
                    MiuixTheme.colorScheme.disabledOnSecondaryVariant
                } else {
                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                }
            }

            danger -> {
                if (isMiuix) MiuixTheme.colorScheme.error else MaterialTheme.colorScheme.error
            }

            else -> {
                if (isMiuix) MiuixTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface
            }
        }
    val iconColor =
        when {
            !enabled -> contentColor
            danger -> contentColor
            isMiuix -> MiuixTheme.colorScheme.onSurfaceVariantActions
            else -> MaterialTheme.colorScheme.onSurfaceVariant
        }

    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 2.dp),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (leadingIcon != null) {
                M3Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = iconColor,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(modifier = Modifier.width(12.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                M3Text(
                    text = text,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = contentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!subtitle.isNullOrBlank()) {
                    M3Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = contentColor.copy(alpha = 0.65f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
