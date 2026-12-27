package com.github.woodsmarshes.chat.feature.articleeditor.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.CallMerge
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.PendingActions
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.RadioButtonChecked
import androidx.compose.material.icons.outlined.RateReview
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SyncProblem
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.github.woodsmarshes.chat.core.document.ui.TiptapDocumentContent
import com.github.woodsmarshes.chat.core.document.ui.rememberTiptapDocumentStyle
import com.github.woodsmarshes.chat.core.ui.components.AppHorizontalDivider
import com.github.woodsmarshes.chat.core.ui.components.AppProgressIndicator
import com.github.woodsmarshes.chat.core.ui.components.AppTooltip
import com.github.woodsmarshes.chat.core.ui.components.AppTooltipPosition
import com.github.woodsmarshes.chat.core.ui.components.ButtonSize
import com.github.woodsmarshes.chat.core.ui.components.ButtonStyle
import com.github.woodsmarshes.chat.core.ui.components.ChatAppButton
import com.github.woodsmarshes.chat.core.ui.resources.LocalStrings

/**
 * Gives the outer dialog a single place to route back/escape requests so inner overlays and
 * compact detail panes can consume them before the dialog closes.
 */
@Stable
internal class ArticleWorkspaceBackDispatcher {
    var isBusy: Boolean = false
    var onBack: (() -> Unit)? = null

    fun dispatch(fallback: () -> Unit) {
        if (isBusy) return
        val handler = onBack
        if (handler != null) handler() else fallback()
    }
}

/**
 * Full-height workspace sheet on the trailing edge for wide windows and a full-window surface on
 * narrow or medium windows. Backdrop taps flow through the same layered dispatcher as Escape.
 */
@Composable
internal fun ArticleWorkspaceShell(
    paneTitle: String,
    onDismissRequest: () -> Unit,
    content: @Composable (Modifier) -> Unit,
) {
    Dialog(
        onDismissRequest = onDismissRequest,
        properties =
            DialogProperties(
                dismissOnBackPress = true,
                dismissOnClickOutside = false,
                usePlatformDefaultWidth = false,
            ),
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val fullWindow = maxWidth <= WORKSPACE_SHEET_MAX_WIDTH
            val sheetWidth = if (fullWindow) maxWidth else WORKSPACE_SHEET_MAX_WIDTH
            val shape =
                if (fullWindow) {
                    RectangleShape
                } else {
                    val corner = workspaceSheetCornerRadius()
                    RoundedCornerShape(topStart = corner, bottomStart = corner)
                }
            val focusRequester = remember { FocusRequester() }
            LaunchedEffect(Unit) { focusRequester.requestFocus() }
            if (!fullWindow) {
                Box(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = onDismissRequest,
                            ),
                )
            }
            Surface(
                modifier =
                    Modifier
                        .align(Alignment.CenterEnd)
                        .width(sheetWidth)
                        .fillMaxHeight()
                        .pointerInput(Unit) { detectTapGestures(onTap = {}) }
                        .focusRequester(focusRequester)
                        .onPreviewKeyEvent { event ->
                            if (event.type == KeyEventType.KeyDown && event.key == Key.Escape) {
                                onDismissRequest()
                                true
                            } else {
                                false
                            }
                        }.focusable()
                        .semantics { this.paneTitle = paneTitle },
                shape = shape,
                color = workspaceSheetColor(),
                contentColor = MaterialTheme.colorScheme.onSurface,
                tonalElevation = 0.dp,
                shadowElevation = if (fullWindow) 0.dp else 6.dp,
            ) {
                Box(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .windowInsetsPadding(WindowInsets.safeDrawing)
                            .imePadding(),
                ) {
                    content(Modifier.fillMaxSize())
                }
            }
        }
    }
}

private val WORKSPACE_SHEET_MAX_WIDTH = 1080.dp

@Composable
internal fun ArticleWorkspaceHeader(
    title: String,
    subtitle: String? = null,
    leading: (@Composable () -> Unit)? = null,
    busy: Boolean = false,
    loading: Boolean = false,
    onRefresh: (() -> Unit)? = null,
    actions: (@Composable RowScope.() -> Unit)? = null,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val strings = LocalStrings.current
    Row(
        modifier = modifier.fillMaxWidth().heightIn(min = 58.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        leading?.invoke()
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = workspaceHeaderTitleStyle(),
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = workspaceLabelStyle(),
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (loading || busy) {
            AppProgressIndicator(
                size = 18.dp,
                strokeWidth = 2.dp,
                modifier =
                    Modifier.semantics {
                        contentDescription =
                            if (busy) {
                                strings.articleHistoryWorkspaceProcessing
                            } else {
                                strings.articleHistoryWorkspaceLoading
                            }
                    },
            )
        }
        actions?.invoke(this)
        if (onRefresh != null) {
            AppTooltip(text = strings.articleHistoryWorkspaceRefresh, position = AppTooltipPosition.Below) {
                WorkspaceIconButton(
                    icon = Icons.Outlined.Refresh,
                    contentDescription = strings.articleHistoryWorkspaceRefresh,
                    onClick = onRefresh,
                    enabled = !busy && !loading,
                )
            }
        }
        AppTooltip(text = strings.dismiss, position = AppTooltipPosition.Below) {
            WorkspaceIconButton(
                icon = Icons.Filled.Close,
                contentDescription = strings.dismiss,
                onClick = onClose,
                enabled = !busy,
            )
        }
    }
}

@Composable
internal fun BackHeaderButton(
    enabled: Boolean,
    onClick: () -> Unit,
    contentDescription: String? = null,
) {
    val label = contentDescription ?: LocalStrings.current.backCd
    AppTooltip(text = label, position = AppTooltipPosition.Below) {
        WorkspaceIconButton(
            icon = Icons.AutoMirrored.Filled.ArrowBack,
            contentDescription = label,
            onClick = onClick,
            enabled = enabled,
            tint = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
internal fun StatusBanner(
    message: String,
    isError: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val container = if (isError) colors.errorContainer else workspaceControlTrackColor()
    val content = if (isError) colors.onErrorContainer else colors.onSurface
    Surface(
        color = container,
        contentColor = content,
        shape = MaterialTheme.shapes.medium,
        tonalElevation = 0.dp,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = if (isError) Icons.Outlined.ErrorOutline else Icons.Outlined.Info,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = content,
            )
            Text(
                text = message,
                style = workspaceSmallStyle(),
                color = content,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

internal enum class BadgeTone {
    Neutral,
    Positive,
    Attention,
}

@Composable
internal fun MiniBadge(
    text: String,
    icon: ImageVector? = null,
    tone: BadgeTone = BadgeTone.Neutral,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val diffColors = workspaceDiffColors()
    val container =
        when (tone) {
            BadgeTone.Neutral -> workspaceControlTrackColor()
            BadgeTone.Positive -> diffColors.addedContainer
            BadgeTone.Attention -> workspaceWarningContainerColor()
        }
    val content =
        when (tone) {
            BadgeTone.Neutral -> colors.onSurfaceVariant
            BadgeTone.Positive -> diffColors.addedContent
            BadgeTone.Attention -> workspaceWarningContentColor()
        }
    Surface(
        color = container,
        contentColor = content,
        shape = RoundedCornerShape(6.dp),
        tonalElevation = 0.dp,
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(12.dp),
                    tint = content,
                )
            }
            Text(
                text = text,
                style = workspaceLabelStyle(),
                fontWeight = FontWeight.Medium,
                color = content,
                maxLines = 1,
            )
        }
    }
}

@Composable
internal fun ProposalStatusBadge(
    status: ProposalStatus,
    modifier: Modifier = Modifier,
) {
    val strings = LocalStrings.current
    val icon: ImageVector =
        when (status) {
            ProposalStatus.DRAFT -> Icons.Outlined.EditNote
            ProposalStatus.PENDING -> Icons.Outlined.PendingActions
            ProposalStatus.CHANGES_REQUESTED -> Icons.Outlined.RateReview
            ProposalStatus.APPROVED -> Icons.Outlined.TaskAlt
            ProposalStatus.OUTDATED -> Icons.Outlined.SyncProblem
            ProposalStatus.WITHDRAWN -> Icons.AutoMirrored.Outlined.Undo
            ProposalStatus.MERGED -> Icons.AutoMirrored.Outlined.CallMerge
        }
    val tone =
        when (status) {
            ProposalStatus.PENDING,
            ProposalStatus.APPROVED,
            ProposalStatus.MERGED,
            -> BadgeTone.Positive

            ProposalStatus.CHANGES_REQUESTED -> BadgeTone.Attention

            ProposalStatus.DRAFT,
            ProposalStatus.OUTDATED,
            ProposalStatus.WITHDRAWN,
            -> BadgeTone.Neutral
        }
    MiniBadge(text = status.label(strings), icon = icon, tone = tone, modifier = modifier)
}

@Composable
internal fun RevisionStateBadges(
    revision: RevisionSummary,
    currentHeadId: String?,
    publishedRevisionId: String?,
    includeMerge: Boolean,
    modifier: Modifier = Modifier,
) {
    val strings = LocalStrings.current
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (revision.id == currentHeadId) {
            MiniBadge(
                text = strings.articleHistoryBadgeCurrent,
                icon = Icons.Outlined.RadioButtonChecked,
                tone = BadgeTone.Positive,
            )
        }
        if (revision.id == publishedRevisionId) {
            MiniBadge(
                text = strings.articleStatusPublished,
                icon = Icons.Outlined.Public,
                tone = BadgeTone.Positive,
            )
        }
        if (includeMerge && revision.mergeParentId != null) {
            MiniBadge(
                text = strings.articleHistoryBadgeMerged,
                icon = Icons.AutoMirrored.Outlined.CallMerge,
                tone = BadgeTone.Neutral,
            )
        }
    }
}

@Composable
internal fun SkeletonBlock(
    modifier: Modifier = Modifier,
    cornerRadius: Int = 8,
) {
    Box(
        modifier =
            modifier
                .clip(RoundedCornerShape(cornerRadius.dp))
                .background(workspaceControlTrackColor()),
    )
}

@Composable
internal fun HistoryLoadingSkeleton(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxWidth().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        repeat(5) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SkeletonBlock(Modifier.fillMaxWidth(0.55f).height(16.dp))
                SkeletonBlock(Modifier.fillMaxWidth().height(12.dp))
                SkeletonBlock(Modifier.fillMaxWidth(0.7f).height(12.dp))
            }
        }
    }
}

@Composable
internal fun SnapshotLoadingSkeleton(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxWidth().padding(vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        SkeletonBlock(Modifier.fillMaxWidth(0.4f).height(20.dp))
        repeat(4) {
            SkeletonBlock(Modifier.fillMaxWidth().height(14.dp))
        }
        SkeletonBlock(Modifier.fillMaxWidth(0.75f).height(14.dp))
    }
}

@Composable
internal fun CenteredStatePane(
    icon: ImageVector,
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    actionEnabled: Boolean = true,
    secondaryLabel: String? = null,
    onSecondary: (() -> Unit)? = null,
    onAction: (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(32.dp),
            tint = colors.onSurfaceVariant,
        )
        Text(
            text = title,
            style = workspaceSectionTitleStyle(),
            color = colors.onSurface,
            textAlign = TextAlign.Center,
        )
        Text(
            text = message,
            style = workspaceBodyStyle(),
            color = colors.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 420.dp),
        )
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(4.dp))
            ChatAppButton(
                onClick = onAction,
                label = actionLabel,
                style = ButtonStyle.PRIMARY,
                size = ButtonSize.MD,
                enabled = actionEnabled,
            )
        }
        if (secondaryLabel != null && onSecondary != null) {
            ChatAppButton(
                onClick = onSecondary,
                label = secondaryLabel,
                style = ButtonStyle.TEXT,
                size = ButtonSize.SM,
            )
        }
    }
}

@Composable
internal fun RevisionSnapshotCard(
    snapshot: RevisionSnapshot,
    modifier: Modifier = Modifier,
    showTitle: Boolean = true,
) {
    val style = rememberTiptapDocumentStyle()
    Column(
        modifier = modifier.fillMaxWidth().padding(vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (showTitle && snapshot.title.isNotBlank()) {
            Text(
                text = snapshot.title,
                style =
                    style.heading(1).copy(
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                    ),
                color = style.colors.content,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        SelectionContainer {
            TiptapDocumentContent(
                document = snapshot.document,
                style = style,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
internal fun RevisionDiffLineRow(
    line: RevisionDiffLine,
    modifier: Modifier = Modifier,
) {
    val diffColors = workspaceDiffColors()
    val background: Color
    val foreground: Color
    val prefix: String
    when (line.kind) {
        RevisionDiffKind.REMOVED -> {
            background = diffColors.removedContainer
            foreground = diffColors.removedContent
            prefix = "−"
        }

        RevisionDiffKind.ADDED -> {
            background = diffColors.addedContainer
            foreground = diffColors.addedContent
            prefix = "+"
        }

        RevisionDiffKind.NOTE -> {
            background = diffColors.noteContainer
            foreground = diffColors.noteContent
            prefix = "!"
        }
    }
    Row(
        modifier =
            modifier
                .clip(RoundedCornerShape(8.dp))
                .background(background)
                .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = prefix,
            style = workspaceSmallStyle().copy(fontWeight = FontWeight.Bold),
            color = foreground,
            modifier = Modifier.width(18.dp),
        )
        Text(
            text = line.text,
            style = workspaceBodyStyle(),
            color = foreground,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
internal fun RevisionDiffContent(
    baseLabel: String,
    targetLabel: String,
    lines: List<RevisionDiffLine>,
    emptyText: String,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val strings = LocalStrings.current
    val addedCount = remember(lines) { lines.count { it.kind == RevisionDiffKind.ADDED } }
    val removedCount = remember(lines) { lines.count { it.kind == RevisionDiffKind.REMOVED } }
    var visibleCount by remember(lines) { mutableIntStateOf(minOf(lines.size, DIFF_PAGE_SIZE)) }
    Column(
        modifier = modifier.fillMaxWidth().padding(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "$baseLabel → $targetLabel",
                    style = workspaceSectionTitleStyle(),
                    color = colors.onSurface,
                )
                Text(
                    text =
                        buildString {
                            if (addedCount > 0 || removedCount > 0) {
                                append(
                                    strings.articleHistoryDiffChangeCounts(
                                        addedCount.toString(),
                                        removedCount.toString(),
                                    ),
                                )
                                append(" · ")
                            }
                            append(strings.articleHistoryDiffLegend)
                        },
                    style = workspaceSmallStyle(),
                    color = colors.onSurfaceVariant,
                )
            }
            action?.invoke()
        }
        if (lines.isEmpty()) {
            Text(
                text = emptyText,
                style = workspaceBodyStyle(),
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 16.dp),
            )
        } else {
            SelectionContainer {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    lines.take(visibleCount).forEach { line ->
                        RevisionDiffLineRow(line = line, modifier = Modifier.fillMaxWidth())
                    }
                    if (visibleCount < lines.size) {
                        ChatAppButton(
                            onClick = { visibleCount = (visibleCount + DIFF_PAGE_SIZE).coerceAtMost(lines.size) },
                            label = strings.articleHistoryDiffShowMore,
                            style = ButtonStyle.SECONDARY,
                            size = ButtonSize.SM,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }
}

private const val DIFF_PAGE_SIZE = 200

@Composable
internal fun ArticleConfirmOverlay(
    title: String,
    message: String,
    confirmLabel: String,
    busy: Boolean,
    error: String?,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    dismissLabel: String? = null,
    formContent: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val strings = LocalStrings.current
    val resolvedDismissLabel = dismissLabel ?: strings.cancel
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }
    Box(
        modifier =
            modifier
                .fillMaxSize()
                .background(workspaceScrimColor())
                .pointerInput(busy) {
                    detectTapGestures(
                        onTap = {
                            if (!busy) onDismiss()
                        },
                    )
                }.semantics { paneTitle = title },
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            color = workspaceOverlaySurfaceColor(),
            contentColor = colors.onSurface,
            tonalElevation = 0.dp,
            shadowElevation = 12.dp,
            modifier =
                Modifier
                    .padding(horizontal = 24.dp, vertical = 24.dp)
                    .widthIn(max = 460.dp)
                    .fillMaxWidth()
                    .focusRequester(focusRequester)
                    .focusable()
                    .pointerInput(Unit) { detectTapGestures(onTap = {}) },
        ) {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = title,
                    style = workspaceSectionTitleStyle(),
                    color = colors.onSurface,
                )
                Text(
                    text = message,
                    style = workspaceBodyStyle(),
                    color = colors.onSurfaceVariant,
                )
                formContent?.invoke(this)
                if (!error.isNullOrBlank()) {
                    StatusBanner(message = error, isError = true)
                }
                AppHorizontalDivider()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ChatAppButton(
                        onClick = onDismiss,
                        label = resolvedDismissLabel,
                        style = ButtonStyle.TEXT,
                        size = ButtonSize.MD,
                        enabled = !busy,
                    )
                    Spacer(Modifier.width(8.dp))
                    ChatAppButton(
                        onClick = onConfirm,
                        label = if (busy) strings.articleHistoryConfirmBusy else confirmLabel,
                        style = ButtonStyle.PRIMARY,
                        size = ButtonSize.MD,
                        enabled = !busy,
                        isLoading = busy,
                    )
                }
            }
        }
    }
}
