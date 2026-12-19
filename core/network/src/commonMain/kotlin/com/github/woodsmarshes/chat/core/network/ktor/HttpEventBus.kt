package com.github.woodsmarshes.chat.core.network.ktor

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow

interface HttpEventBus {
    suspend fun sendError(event: HttpErrorEvent)

    val errorEvents: Flow<HttpErrorEvent>
}

class HttpEventBusImpl : HttpEventBus {
    // Bounded to cap memory on persistent error bursts; slow collectors keep
    // the newest events instead of blocking the HTTP request pipeline.
    private val events =
        MutableSharedFlow<HttpErrorEvent>(
            replay = 0,
            extraBufferCapacity = ERROR_BUFFER_CAPACITY,
            onBufferOverflow = BufferOverflow.DROP_OLDEST,
        )

    override val errorEvents: Flow<HttpErrorEvent> = events.asSharedFlow()

    override suspend fun sendError(event: HttpErrorEvent) {
        events.tryEmit(event)
    }

    private companion object {
        const val ERROR_BUFFER_CAPACITY = 64
    }
}
