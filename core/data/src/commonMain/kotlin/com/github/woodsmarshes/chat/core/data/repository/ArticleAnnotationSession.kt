package com.github.woodsmarshes.chat.core.data.repository

import com.github.woodsmarshes.chat.core.contract.dto.article.AnnotationCommand
import com.github.woodsmarshes.chat.core.contract.dto.article.AnnotationTarget
import com.github.woodsmarshes.chat.core.contract.dto.article.AnnotationView
import com.github.woodsmarshes.chat.core.contract.serialization.ProjectJson
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.uuid.Uuid

class ArticleAnnotationSession(
    private val repository: ArticleAnnotationRepository,
    private val target: AnnotationTarget,
) {
    private val requests = Mutex()
    private val mutable = MutableStateFlow(AnnotationView(emptyList()))
    private val loadedState = MutableStateFlow(false)
    val state = mutable.asStateFlow()

    /** Becomes true once the initial refresh settles so UI can avoid a partial placeholder bar. */
    val loaded = loadedState.asStateFlow()

    // Groups and their participant counts must not depend on the comment-list cursor.
    private suspend fun withAllThreads(first: AnnotationView): AnnotationView {
        if (first.older == null) return first
        val rows = first.annotations.associateByTo(linkedMapOf()) { it.id }
        var page = first
        while (true) {
            val cursor = page.older ?: break
            page = repository.list(target, cursor)
            check(page.older == null || page.older != cursor)
            page.annotations.forEach { mark -> rows.getOrPut(mark.id) { mark } }
        }
        return first.copy(annotations = rows.values.toList(), older = null)
    }

    suspend fun perform(payload: String): Boolean =
        requests.withLock {
            try {
                if (payload == "share-ready") {
                    val fresh = repository.list(target)
                    val allowed = fresh.shareUrl != null && fresh.shareUrl == mutable.value.shareUrl
                    if (!allowed) mutable.value = fresh
                    return@withLock allowed
                }
                mutable.value =
                    when (payload) {
                        "refresh" -> {
                            withAllThreads(repository.list(target))
                        }

                        "conversations" -> {
                            mutable.value.copy(conversations = repository.conversations())
                        }

                        "older" -> {
                            val current = mutable.value
                            val cursor = current.older ?: return@withLock true
                            val page = repository.list(target, cursor)
                            page.copy(
                                annotations = (current.annotations + page.annotations).distinctBy { it.id },
                                conversations = current.conversations,
                            )
                        }

                        else -> {
                            if (payload.startsWith("replies:")) {
                                val id = Uuid.parse(payload.removePrefix("replies:"))
                                val view = mutable.value
                                val thread = view.annotations.find { it.id == id } ?: return@withLock false
                                val cursor = thread.olderMessage ?: return@withLock true
                                val older = repository.replies(target, id, cursor)
                                view.copy(
                                    annotations =
                                        view.annotations.map {
                                            if (it.id != id) {
                                                it
                                            } else {
                                                it.copy(
                                                    messages = (older.messages + it.messages).distinctBy { reply -> reply.id },
                                                    olderMessage = older.next,
                                                )
                                            }
                                        },
                                )
                            } else {
                                val command = ProjectJson.decodeFromString(AnnotationCommand.serializer(), payload)
                                withAllThreads(repository.apply(target, command)).copy(conversations = mutable.value.conversations)
                            }
                        }
                    }
                if (payload == "refresh") loadedState.value = true
                true
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                if (payload == "refresh") {
                    mutable.value = AnnotationView(emptyList())
                    loadedState.value = true
                }
                false
            }
        }
}
