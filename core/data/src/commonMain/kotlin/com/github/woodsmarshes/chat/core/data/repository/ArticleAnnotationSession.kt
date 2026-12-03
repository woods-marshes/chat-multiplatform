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

class ArticleAnnotationSession(
    private val repository: ArticleAnnotationRepository,
    private val target: AnnotationTarget,
) {
    private val requests = Mutex()
    private val mutable = MutableStateFlow(AnnotationView(emptyList()))
    val state = mutable.asStateFlow()

    suspend fun perform(payload: String): Boolean =
        requests.withLock {
            try {
                mutable.value =
                    if (payload == "refresh") {
                        repository.list(target)
                    } else {
                        val command = ProjectJson.decodeFromString(AnnotationCommand.serializer(), payload)
                        repository.apply(target, command)
                    }
                true
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                if (payload == "refresh") mutable.value = AnnotationView(emptyList())
                false
            }
        }
}
