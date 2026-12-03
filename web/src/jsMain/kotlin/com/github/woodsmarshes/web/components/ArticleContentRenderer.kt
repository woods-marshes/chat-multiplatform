package com.github.woodsmarshes.web.components

import com.github.woodsmarshes.chat.core.contract.dto.article.AnnotationTarget
import com.github.woodsmarshes.chat.core.contract.dto.article.AnnotationView
import com.github.woodsmarshes.chat.core.contract.serialization.ProjectJson
import com.github.woodsmarshes.chat.core.data.repository.ArticleAnnotationRepository
import com.github.woodsmarshes.chat.core.data.repository.ArticleAnnotationSession
import com.github.woodsmarshes.web.koinInject
import com.github.woodsmarshes.web.state.useCurrentContext
import com.github.woodsmarshes.web.wrapper.tiptap.AnnotatedArticle
import com.github.woodsmarshes.web.wrapper.tiptap.renderArticleContent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.promise
import kotlinx.serialization.json.JsonElement
import react.FC
import react.Props
import react.dom.html.ReactHTML.div
import react.useEffect
import react.useRef
import react.useState
import web.cssom.ClassName
import kotlin.js.Promise

external interface ArticleContentRendererProps : Props {
    var content: JsonElement
    var annotationTarget: AnnotationTarget?
}

val ArticleContentRenderer =
    FC<ArticleContentRendererProps> { props ->
        val session = useCurrentContext()
        val repository = koinInject<ArticleAnnotationRepository>()
        val target = props.annotationTarget
        val key = "$target:${session.generation}:${session.isLoggedIn}"
        val cached = useRef<Pair<String, ArticleAnnotationSession>>()
        val controller =
            target?.let {
                cached.current?.takeIf { it.first == key }?.second
                    ?: ArticleAnnotationSession(repository, target).also { cached.current = key to it }
            }
        var latest by useState<Pair<ArticleAnnotationSession, AnnotationView>?>(null)
        val scope = useRef<CoroutineScope>()
        useEffect(key, session.initialized) {
            if (controller == null || !session.initialized) return@useEffect
            scope.current = this
            launch { controller.state.collect { latest = controller to it } }
            controller.perform("refresh")
        }
        if (controller != null) {
            val view = latest?.takeIf { it.first === controller }?.second ?: controller.state.value
            AnnotatedArticle {
                contentJson = ProjectJson.encodeToString(JsonElement.serializer(), props.content)
                annotationJson = ProjectJson.encodeToString(AnnotationView.serializer(), view)
                onCommand = { request -> scope.current?.promise { controller.perform(request) } ?: Promise.resolve(false) }
            }
            return@FC
        }
        div {
            className = ClassName("article-content")
            try {
                // 将 Kotlin JsonElement 序列化为字符串后再 parse 成 JS 动态对象，
                // 交给 tiptap-bridge 的静态渲染器（内部注入与编辑器一致的扩展列表）。
                val serializedStr = ProjectJson.encodeToString(JsonElement.serializer(), props.content)
                val jsJson = JSON.parse<dynamic>(serializedStr)

                +renderArticleContent(jsJson)
            } catch (e: Exception) {
                +("Failed to render content: ${e.message}")
            }
        }
    }
