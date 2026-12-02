package com.github.woodsmarshes.chat.storage

import io.ktor.http.ContentType
import io.ktor.http.content.OutgoingContent
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.writeFully
import io.ktor.utils.io.writer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import software.amazon.awssdk.core.checksums.RequestChecksumCalculation
import software.amazon.awssdk.core.checksums.ResponseChecksumValidation
import software.amazon.awssdk.core.sync.RequestBody
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient
import software.amazon.awssdk.regions.Region
import software.amazon.awssdk.services.s3.S3Client
import software.amazon.awssdk.services.s3.model.S3Exception
import java.io.File
import java.net.URI
import java.time.Duration

internal class S3AttachmentStorage(
    private val client: S3Client,
    private val bucket: String,
) : AttachmentStorage {
    override suspend fun put(
        name: String,
        source: File,
    ) {
        withContext(Dispatchers.IO) { client.putObject({ it.bucket(bucket).key(name) }, RequestBody.fromFile(source)) }
    }

    override suspend fun exists(name: String): Boolean = length(name) != null

    private suspend fun length(name: String): Long? =
        withContext(Dispatchers.IO) {
            try {
                client.headObject { it.bucket(bucket).key(name) }.contentLength()
            } catch (e: S3Exception) {
                if (e.statusCode() == 404) null else throw e
            }
        }

    override suspend fun content(
        name: String,
        type: ContentType,
        scope: CoroutineScope,
    ): OutgoingContent.ReadChannelContent? {
        val size = length(name) ?: return null
        return object : OutgoingContent.ReadChannelContent() {
            override val contentType = type
            override val contentLength = size

            override fun readFrom(): ByteReadChannel = stream(null)

            override fun readFrom(range: LongRange): ByteReadChannel =
                if (range.isEmpty()) ByteReadChannel.Empty else stream("bytes=${range.first}-${range.last}")

            private fun stream(range: String?): ByteReadChannel =
                scope
                    .writer(Dispatchers.IO, autoFlush = true) {
                        ensureActive()
                        val input =
                            client.getObject { request ->
                                request.bucket(bucket).key(name)
                                if (range != null) request.range(range)
                            }
                        try {
                            val buffer = ByteArray(64 * 1024)
                            while (true) {
                                ensureActive()
                                val count = input.read(buffer)
                                if (count < 0) break
                                channel.writeFully(buffer, 0, count)
                            }
                        } catch (e: Throwable) {
                            input.abort()
                            throw e
                        } finally {
                            input.close()
                        }
                    }.channel
        }
    }

    override suspend fun delete(name: String) {
        withContext(Dispatchers.IO) { client.deleteObject { it.bucket(bucket).key(name) } }
    }

    override fun close() = client.close()
}

internal fun s3Client(
    region: String,
    endpoint: URI?,
    pathStyle: Boolean,
): S3Client =
    S3Client
        .builder()
        .region(Region.of(region))
        .httpClientBuilder(UrlConnectionHttpClient.builder().connectionTimeout(Duration.ofSeconds(5)).socketTimeout(Duration.ofSeconds(30)))
        .overrideConfiguration { it.apiCallTimeout(Duration.ofMinutes(2)) }
        .forcePathStyle(pathStyle)
        .requestChecksumCalculation(RequestChecksumCalculation.WHEN_REQUIRED)
        .responseChecksumValidation(ResponseChecksumValidation.WHEN_REQUIRED)
        .apply { if (endpoint != null) endpointOverride(endpoint) }
        .build()
