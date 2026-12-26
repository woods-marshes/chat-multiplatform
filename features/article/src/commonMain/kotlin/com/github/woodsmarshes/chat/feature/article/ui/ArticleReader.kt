package com.github.woodsmarshes.chat.feature.article.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboard
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.github.woodsmarshes.chat.core.contract.dto.article.AnnotationTarget
import com.github.woodsmarshes.chat.core.contract.dto.article.TextSelection
import com.github.woodsmarshes.chat.core.data.repository.ArticleAnnotationRepository
import com.github.woodsmarshes.chat.core.data.repository.ArticleAnnotationSession
import com.github.woodsmarshes.chat.core.document.TiptapCodec
import com.github.woodsmarshes.chat.core.document.TiptapDocumentException
import com.github.woodsmarshes.chat.core.ui.resources.LocalStrings
import com.github.woodsmarshes.chat.core.ui.utils.setPlainText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement
import org.koin.compose.koinInject
import kotlin.uuid.Uuid

@Composable
internal fun ArticleReader(
    content: JsonElement,
    target: AnnotationTarget?,
    actor: Uuid?,
    modifier: Modifier,
    title: String,
    author: String,
    date: String?,
) {
    val document =
        remember(content) {
            try {
                TiptapCodec.decode(content)
            } catch (_: TiptapDocumentException) {
                null
            }
        }
    if (document == null) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = LocalStrings.current.articleLoadFailed,
                color = MaterialTheme.colorScheme.error,
            )
        }
        return
    }
    if (target == null) {
        NativeTiptapArticleReader(
            document = document,
            title = title,
            author = author,
            date = date,
            modifier = modifier,
        )
        return
    }
    val repository = koinInject<ArticleAnnotationRepository>()
    key(target, actor) {
        val controller = remember(repository) { ArticleAnnotationSession(repository, target) }
        val view by controller.state.collectAsStateWithLifecycle()
        val loaded by controller.loaded.collectAsStateWithLifecycle()
        val scope = rememberCoroutineScope()
        val clipboard = LocalClipboard.current
        val share = rememberArticleSystemShare()
        LaunchedEffect(controller) { controller.perform("refresh") }
        NativeArticleDiscussion(
            modifier = modifier,
            view = view,
            annotationsLoaded = loaded,
            execute = { command ->
                if (command == "system-share" || command == "copy-link") {
                    val url = controller.state.value.shareUrl
                    url != null && controller.perform("share-ready") &&
                        try {
                            if (command == "copy-link" || !share(url)) clipboard.setPlainText(url)
                            true
                        } catch (error: CancellationException) {
                            throw error
                        } catch (_: Exception) {
                            false
                        }
                } else {
                    controller.perform(command)
                }
            },
        ) { readerModifier, onBarVisible, onTool, onOpenComments ->
            val barCallback = rememberUpdatedState(onBarVisible)
            val toolCallback = rememberUpdatedState(onTool)
            val openCommentsCallback = rememberUpdatedState(onOpenComments)
            val stableBarVisible = remember { { visible: Boolean -> barCallback.value(visible) } }
            val stableTool = remember { { value: PassageTool? -> toolCallback.value(value) } }
            val stableOpenComments = remember { { range: TextSelection -> openCommentsCallback.value(range) } }
            NativeTiptapArticleReader(
                document = document,
                title = title,
                author = author,
                date = date,
                modifier = readerModifier,
                annotations = view.annotations,
                interactive = true,
                onBarVisible = stableBarVisible,
                onTool = stableTool,
                onOpenComments = stableOpenComments,
            )
        }
    }
}

@Composable
internal expect fun rememberArticleSystemShare(): (String) -> Boolean
