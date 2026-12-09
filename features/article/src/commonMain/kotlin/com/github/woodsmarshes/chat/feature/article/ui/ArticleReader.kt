package com.github.woodsmarshes.chat.feature.article.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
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
    title: String,
    author: String,
    date: String?,
) {
    val header =
        remember(title, author, date) {
            ProjectJson.encodeToString(mapOf("title" to title, "author" to author, "date" to date))
        }
    if (target == null) {
        TiptapViewerWebView(content, header, modifier)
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
        val marks = remember(view.annotations) { ProjectJson.encodeToString(AnnotationView(annotations = view.annotations)) }
        var glass by remember { mutableStateOf<List<Float>?>(null) }
        ReaderLayers {
            NativeArticleDiscussion(
                modifier = modifier,
                view = view,
                onGlass = { glass = it },
                execute = { command ->
                    if (command == "system-share" || command == "copy-link") {
                        val url = controller.state.value.shareUrl
                        url != null && controller.perform("share-ready") &&
                            runCatching {
                                if (command == "copy-link" || !share(url)) clipboard.setText(AnnotatedString(url))
                            }.isSuccess
                    } else {
                        controller.perform(command)
                    }
                },
            ) { readerModifier, onEvent ->
                TiptapViewerWebView(
                    content,
                    header,
                    readerModifier,
                    annotationJson = marks,
                    glassBounds = glass,
                    onAnnotation = { event, reply -> reply(onEvent(event)) },
                )
            }
        }
    }
}

@Composable
internal expect fun ReaderLayers(content: @Composable () -> Unit)

@Composable
internal expect fun rememberArticleSystemShare(): (String) -> Boolean
