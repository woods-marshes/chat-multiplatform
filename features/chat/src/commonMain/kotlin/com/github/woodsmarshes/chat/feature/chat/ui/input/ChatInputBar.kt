package com.github.woodsmarshes.chat.feature.chat.ui.input

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.SentimentSatisfiedAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.github.woodsmarshes.chat.core.model.AudioContent
import com.github.woodsmarshes.chat.core.model.FileContent
import com.github.woodsmarshes.chat.core.model.ImageContent
import com.github.woodsmarshes.chat.core.model.TextContent
import com.github.woodsmarshes.chat.core.model.VideoContent
import com.github.woodsmarshes.chat.core.model.presentation.MessageUiModel
import com.github.woodsmarshes.chat.core.ui.resources.LocalStrings
import com.github.woodsmarshes.chat.core.ui.theme.LocalBubbleColors
import com.github.woodsmarshes.chat.core.ui.theme.isMiuixTheme
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.symbol.Symbol
import kotlin.time.Duration.Companion.milliseconds
import top.yukonga.miuix.kmp.icon.symbol.AddCircle as MiuixAddCircle
import top.yukonga.miuix.kmp.icon.symbol.Mic as MiuixMic
import top.yukonga.miuix.kmp.icon.symbol.Send as MiuixSend

/** Total window allowed for the platform IME to *start* after a handoff request. */
private val KeyboardStartTimeout = 1200.milliseconds

@Composable
private fun ChatInputPlaceholder(
    inputState: TextFieldState,
    text: String,
    color: Color,
) {
    if (inputState.text.isEmpty()) {
        Text(
            text = text,
            style = LocalTextStyle.current.copy(color = color, fontSize = 15.sp),
        )
    }
}

@Composable
private fun ChatInputSendButton(
    inputState: TextFieldState,
    isSending: Boolean,
    enabled: Boolean,
    sendDescription: String,
    voiceDescription: String,
    sendTint: Color,
    iconTint: Color,
    isMiuix: Boolean,
    onSend: () -> Unit,
    onVoiceClick: (() -> Unit)?,
) {
    val hasText = inputState.text.isNotBlank()
    val description = if (hasText) sendDescription else voiceDescription
    val tint = if (hasText) sendTint else iconTint
    IconButton(
        onClick = {
            if (!isSending) {
                if (inputState.text.isNotBlank()) onSend() else onVoiceClick?.invoke()
            }
        },
        enabled = enabled && !isSending,
    ) {
        if (isMiuix) {
            Symbol(
                symbol = if (hasText) MiuixIcons.Symbol.MiuixSend else MiuixIcons.Symbol.MiuixMic,
                contentDescription = description,
                modifier = Modifier.size(24.dp),
                tint = tint,
            )
        } else {
            Icon(
                imageVector = if (hasText) Icons.AutoMirrored.Filled.Send else Icons.Default.Mic,
                contentDescription = description,
                modifier = Modifier.size(24.dp),
                tint = tint,
            )
        }
    }
}

/** Probe interval while waiting for the IME animation to begin. */
private val KeyboardProbeInterval = 60.milliseconds

/** Additional time allowed for a started keyboard animation to settle. */
private val KeyboardFinishTimeout = 1100.milliseconds

@Composable
fun ChatInputBar(
    value: TextFieldValue,
    modifier: Modifier = Modifier,
    onValueChange: (TextFieldValue) -> Unit,
    onSend: () -> Unit,
    replyTo: MessageUiModel? = null,
    onClearReply: (() -> Unit)? = null,
    onImageClick: (() -> Unit)? = null,
    onVideoClick: (() -> Unit)? = null,
    onFileClick: (() -> Unit)? = null,
    onVoiceClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    isSending: Boolean = false,
) {
    val bubbleColors = LocalBubbleColors.current
    val strings = LocalStrings.current
    val isMiuix = isMiuixTheme()
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val textFieldFocusRequester = remember { FocusRequester() }
    var inputFocused by remember { mutableStateOf(false) }
    val localDensity = LocalDensity.current
    val ime = WindowInsets.ime
    val navigationBars = WindowInsets.navigationBars
    val animation = rememberImeAnimationInsets()
    var windowSize by remember { mutableStateOf(IntSize.Zero) }
    // Must survive window resizes: re-creating it would drop an open panel mid-interaction.
    val panelState = remember { InputPanelState() }
    val currentSelector = panelState.selector
    val inputState = rememberTextFieldState(initialText = value.text, initialSelection = value.selection)
    val latestInput = rememberUpdatedState(value)
    val latestOnInputChange = rememberUpdatedState(onValueChange)

    LaunchedEffect(value) {
        if (inputState.text.toString() != value.text || inputState.selection != value.selection) {
            inputState.edit {
                replace(0, length, value.text)
                selection = value.selection
            }
        }
    }
    LaunchedEffect(inputState) {
        snapshotFlow { Triple(inputState.text.toString(), inputState.selection, inputState.composition) }
            .collect { (text, selection, composition) ->
                val current = latestInput.value
                if (text != current.text || selection != current.selection) {
                    latestOnInputChange.value(TextFieldValue(text, selection, composition))
                }
            }
    }

    // Keyboard height depends on orientation/width and density, so only the cache is reset.
    // Height is excluded on purpose: it may change while the keyboard itself animates.
    LaunchedEffect(panelState, windowSize.width, localDensity) {
        panelState.invalidateImeCache()
    }

    LaunchedEffect(panelState, ime, animation, localDensity) {
        snapshotFlow {
            Triple(
                ime.getBottom(localDensity),
                animation.source.getBottom(localDensity),
                animation.target.getBottom(localDensity),
            )
        }.collect { (current, source, target) ->
            panelState.observeIme(current, source, target)
        }
    }

    LaunchedEffect(panelState, panelState.awaitingKeyboard) {
        if (panelState.awaitingKeyboard) {
            // A text-field tap already starts the platform input session.
            // Only panel-button handoff needs an explicit focus request; show()
            // is idempotent, so always issue it — a stale inputFocused flag must
            // not silently skip the request and leave the handoff hanging.
            if (!inputFocused) {
                textFieldFocusRequester.requestFocus()
            }
            keyboardController?.show()
            // Probe repeatedly instead of once: show() races the hide() issued
            // moments earlier by openPanel, so some IMEs start well after a
            // single fixed probe. A false "no keyboard" here releases the
            // reservation, and the bar collapses before the arriving keyboard
            // pushes it back up — visible as a bounce down, then up.
            var started = false
            var waitedMillis = 0L
            while (!started && waitedMillis < KeyboardStartTimeout.inWholeMilliseconds) {
                delay(KeyboardProbeInterval)
                waitedMillis += KeyboardProbeInterval.inWholeMilliseconds
                started = ime.getBottom(localDensity) > 0 ||
                    animation.source.getBottom(localDensity) > 0 ||
                    animation.target.getBottom(localDensity) > 0
            }
            if (!started) {
                // No IME is coming (hardware keyboard / floating IME): release
                // the reservation right away so no phantom gap remains.
                panelState.abandonKeyboardRequest()
                return@LaunchedEffect
            }
            // Failure guard only: successful handoff is driven by actual IME geometry.
            delay(KeyboardFinishTimeout)
            panelState.abandonKeyboardRequest()
        }
    }

    fun openPanel(selector: InputSelector) {
        panelState.openPanel(
            selector = selector,
            currentImePx =
                maxOf(
                    ime.getBottom(localDensity),
                    animation.target.getBottom(localDensity),
                ),
            fallbackPx = with(localDensity) { 270.dp.roundToPx() },
        )
        focusManager.clearFocus(force = true)
        keyboardController?.hide()
    }

    fun switchToKeyboard() {
        panelState.requestKeyboard(animation.reportsImeInsets)
        // Without IME insets the awaitingKeyboard effect never runs, so focus the field here.
        if (!animation.reportsImeInsets) textFieldFocusRequester.requestFocus()
    }

    NavigationBackHandler(
        state = rememberNavigationEventState(NavigationEventInfo.None),
        isBackEnabled = currentSelector != InputSelector.NONE || panelState.awaitingKeyboard,
        onBackCompleted = {
            panelState.close()
            focusManager.clearFocus(force = true)
            keyboardController?.hide()
        },
    )
    Column(
        modifier =
            modifier
                .background(bubbleColors.inputBarBackground)
                .onGloballyPositioned { coordinates ->
                    windowSize = coordinates.findRootCoordinates().size
                },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        replyTo?.let { reply ->
            ReplyPreview(
                message = reply,
                onClear = { onClearReply?.invoke() },
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 12.dp, top = 8.dp),
            )
        }
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = {
                    if (currentSelector == InputSelector.IMAGE) {
                        switchToKeyboard()
                    } else {
                        openPanel(InputSelector.IMAGE)
                    }
                },
                enabled = enabled && !isSending,
            ) {
                val attachmentTint =
                    if (currentSelector == InputSelector.IMAGE) {
                        bubbleColors.inputSendIconTint
                    } else {
                        bubbleColors.inputIconTint
                    }
                if (isMiuix) {
                    Symbol(
                        symbol = MiuixIcons.Symbol.MiuixAddCircle,
                        contentDescription = strings.attachmentCd,
                        modifier = Modifier.size(24.dp),
                        tint = attachmentTint,
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.AddCircle,
                        contentDescription = strings.attachmentCd,
                        modifier = Modifier.size(24.dp),
                        tint = attachmentTint,
                    )
                }
            }

            IconButton(
                onClick = {
                    if (currentSelector == InputSelector.EMOJI) {
                        switchToKeyboard()
                    } else {
                        openPanel(InputSelector.EMOJI)
                    }
                },
                enabled = enabled && !isSending,
            ) {
                Icon(
                    imageVector = Icons.Default.SentimentSatisfiedAlt,
                    contentDescription = strings.emojiCd,
                    tint =
                        if (currentSelector == InputSelector.EMOJI) {
                            bubbleColors.inputSendIconTint
                        } else {
                            bubbleColors.inputIconTint
                        },
                )
            }

            Spacer(modifier = Modifier.width(4.dp))

            BasicTextField(
                state = inputState,
                modifier =
                    Modifier
                        .weight(1f)
                        .focusRequester(textFieldFocusRequester)
                        .semantics { contentDescription = strings.inputPlaceholder }
                        .onFocusChanged {
                            inputFocused = it.isFocused
                            // Focus is already being gained here; calling switchToKeyboard would loop.
                            if (it.isFocused) panelState.requestKeyboard(animation.reportsImeInsets)
                        }.clip(RoundedCornerShape(20.dp))
                        .background(bubbleColors.inputFieldBackground)
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                textStyle =
                    LocalTextStyle.current.copy(
                        color = bubbleColors.inputFieldContent,
                        fontSize = 15.sp,
                    ),
                cursorBrush = SolidColor(bubbleColors.inputSendIconTint),
                enabled = enabled,
                lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = 5),
                decorator = { innerTextField ->
                    ChatInputPlaceholder(
                        inputState = inputState,
                        text = strings.inputPlaceholder,
                        color = bubbleColors.inputFieldPlaceholder,
                    )
                    innerTextField()
                },
            )

            Spacer(modifier = Modifier.width(4.dp))

            ChatInputSendButton(
                inputState = inputState,
                isSending = isSending,
                enabled = enabled,
                sendDescription = strings.sendCd,
                voiceDescription = strings.voiceCd,
                sendTint = bubbleColors.inputSendIconTint,
                iconTint = bubbleColors.inputIconTint,
                isMiuix = isMiuix,
                onSend = onSend,
                onVoiceClick = onVoiceClick,
            )
        }

        InputAreaHost(
            state = panelState,
            ime = ime,
            animation = animation,
            navigationBars = navigationBars,
            modifier = Modifier.fillMaxWidth().background(bubbleColors.panelBackground),
        ) {
            when (currentSelector) {
                InputSelector.NONE -> {
                }

                InputSelector.EMOJI -> {
                    EmojiPanel(
                        onEmojiSelected = { emoji ->
                            val start = inputState.selection.min
                            val end = inputState.selection.max
                            val text = inputState.text.toString()
                            onValueChange(
                                TextFieldValue(
                                    text = text.replaceRange(start, end, emoji),
                                    selection = TextRange(start + emoji.length),
                                ),
                            )
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                else -> {
                    MediaActionPanel(
                        onActionClick = { selector ->
                            panelState.close()
                            when (selector) {
                                InputSelector.IMAGE -> onImageClick?.invoke()
                                InputSelector.VIDEO -> onVideoClick?.invoke()
                                InputSelector.FILE -> onFileClick?.invoke()
                                InputSelector.AUDIO -> onVoiceClick?.invoke()
                                else -> Unit
                            }
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
    }
}

/** Reads animated geometry during measurement rather than recomposing the message screen. */
@Composable
private fun InputAreaHost(
    state: InputPanelState,
    ime: WindowInsets,
    animation: ImeAnimationInsets,
    navigationBars: WindowInsets,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    // IME geometry and panel state are read INSIDE the measure lambda: IME
    // animation frames then invalidate measurement only, never the composition
    // of the input bar or its panel content. Keep the original single
    // reservation and consumed-inset accounting.
    Layout(
        content = content,
        modifier = modifier,
    ) { measurables, constraints ->
        val total =
            state.occupiedHeight(
                current = ime.getBottom(density),
                source = animation.source.getBottom(density),
                target = animation.target.getBottom(density),
                navigation = navigationBars.getBottom(density),
            )
        // The chat bottom bar owns its safe area; ancestor navigation-bar animations
        // must not alter its reservation when returning from a detail entry.
        val navigation = navigationBars.getBottom(density)
        val height = constraints.constrainHeight(total)
        val contentHeight = (height - navigation).coerceAtLeast(0)
        val width = constraints.maxWidth
        val children =
            measurables.map {
                it.measure(Constraints.fixed(width, contentHeight))
            }
        layout(width, height) {
            children.forEach { it.placeRelative(0, 0) }
        }
    }
}

/** Compact preview of the message being replied to, shown above the input field. */
@Composable
private fun ReplyPreview(
    message: MessageUiModel,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bubbleColors = LocalBubbleColors.current
    val strings = LocalStrings.current
    val senderName = message.sender?.displayName ?: message.sender?.username ?: ""
    val excerpt =
        if (message.revokedAt != null) {
            strings.messageRevoked
        } else {
            when (val content = message.content) {
                is TextContent -> content.text
                is ImageContent -> strings.messagePreviewImage
                is VideoContent -> strings.messagePreviewVideo
                is AudioContent -> strings.messagePreviewAudio
                is FileContent -> strings.messagePreviewFile
                else -> ""
            }
        }
    Row(
        modifier =
            modifier
                .clip(RoundedCornerShape(12.dp))
                .background(bubbleColors.inputFieldBackground)
                .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "${strings.reply} $senderName",
                style =
                    LocalTextStyle.current.copy(
                        color = bubbleColors.inputFieldContent,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = excerpt,
                style =
                    LocalTextStyle.current.copy(
                        color = bubbleColors.inputFieldPlaceholder,
                        fontSize = 12.sp,
                    ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onClick = onClear) {
            Icon(
                imageVector = Icons.Default.Close,
                contentDescription = strings.dismiss,
                tint = bubbleColors.inputIconTint,
            )
        }
    }
}
