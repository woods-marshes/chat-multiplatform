package com.github.woodsmarshes.chat.feature.article.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.github.woodsmarshes.chat.core.contract.dto.article.AnnotationTarget
import com.github.woodsmarshes.chat.core.contract.dto.article.AnnotationView
import com.github.woodsmarshes.chat.core.contract.serialization.ProjectJson
import com.github.woodsmarshes.chat.core.data.repository.ArticleAnnotationRepository
import com.github.woodsmarshes.chat.core.data.repository.ArticleAnnotationSession
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import kotlin.uuid.Uuid

@Composable
internal fun ArticleReader(
    content: String,
    target: AnnotationTarget?,
    actor: Uuid?,
    modifier: Modifier,
) {
    if (target == null) {
        TiptapViewerWebView(content, {}, {}, modifier)
        return
    }
    val repository = koinInject<ArticleAnnotationRepository>()
    key(target, actor) {
        val controller = remember(repository) { ArticleAnnotationSession(repository, target) }
        val view by controller.state.collectAsStateWithLifecycle()
        val scope = rememberCoroutineScope()
        val clipboard = LocalClipboardManager.current
        val share = rememberArticleSystemShare()
        LaunchedEffect(controller) { controller.perform("refresh") }
        TiptapViewerWebView(
            content,
            {},
            {},
            modifier,
            annotationJson = remember(view) { ProjectJson.encodeToString(AnnotationView.serializer(), view) },
            onAnnotation = { command, reply ->
                scope.launch {
                    val success =
                        when (command) {
                            "copy-link", "system-share" -> {
                                val url = controller.state.value.shareUrl
                                if (url == null) {
                                    false
                                } else {
                                    runCatching {
                                        if (command != "system-share" || !share(url)) clipboard.setText(AnnotatedString(url))
                                    }.isSuccess
                                }
                            }

                            else -> {
                                controller.perform(command)
                            }
                        }
                    reply(success)
                }
            },
        )
    }
}

@Composable
internal expect fun rememberArticleSystemShare(): (String) -> Boolean
