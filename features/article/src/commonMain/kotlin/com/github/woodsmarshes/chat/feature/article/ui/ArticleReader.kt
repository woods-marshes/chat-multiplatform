package com.github.woodsmarshes.chat.feature.article.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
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
        LaunchedEffect(controller) { controller.perform("refresh") }
        TiptapViewerWebView(
            content,
            {},
            {},
            modifier,
            annotationJson = remember(view) { ProjectJson.encodeToString(AnnotationView.serializer(), view) },
            onAnnotation = { command, reply -> scope.launch { reply(controller.perform(command)) } },
        )
    }
}
