package com.github.woodsmarshes.chat.feature.articleeditor.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.window.DialogProperties

/**
 * Dialog window properties shared by the history and proposal workspaces.
 *
 * Android lets these workspaces paint behind system bars so the sheet surface, rather than the
 * dimmed editor behind the dialog, colors the status and navigation bar strips.
 */
internal expect fun articleWorkspaceDialogProperties(): DialogProperties

/** Matches system bar icon appearance to the workspace sheet surface inside its dialog window. */
@Composable
internal expect fun WorkspaceDialogSystemBars()
