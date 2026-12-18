package com.github.woodsmarshes.chat.routes

import com.auth0.jwt.JWT
import com.auth0.jwt.algorithms.Algorithm
import com.github.michaelbull.result.Err
import com.github.woodsmarshes.chat.base.jwt.TokenClaim
import com.github.woodsmarshes.chat.base.jwt.TokenConfig
import com.github.woodsmarshes.chat.base.jwt.TokenServiceImpl
import com.github.woodsmarshes.chat.core.contract.serialization.ProjectJson
import com.github.woodsmarshes.chat.core.model.ImageContent
import com.github.woodsmarshes.chat.core.model.MessageCategory
import com.github.woodsmarshes.chat.core.model.MessageRenderType
import com.github.woodsmarshes.chat.core.model.error.UserError
import com.github.woodsmarshes.chat.events.ContactEvent
import com.github.woodsmarshes.chat.events.ConversationEvent
import com.github.woodsmarshes.chat.events.EventBus
import com.github.woodsmarshes.chat.events.MessageEvent
import com.github.woodsmarshes.chat.repository.AuthSessionSourceImpl
import com.github.woodsmarshes.chat.repository.ConversationDataSourceImpl
import com.github.woodsmarshes.chat.repository.ConversationParticipantDataSourceImpl
import com.github.woodsmarshes.chat.repository.GroupProfileDataSourceImpl
import com.github.woodsmarshes.chat.repository.MessageDataSourceImpl
import com.github.woodsmarshes.chat.repository.database.schema.GroupProfiles
import com.github.woodsmarshes.chat.service.ConversationSettingsService
import com.github.woodsmarshes.chat.service.UserService
import com.github.woodsmarshes.chat.support.TestDb
import com.github.woodsmarshes.chat.utils.Keys
import io.ktor.client.call.body
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.forms.MultiPartFormDataContent
import io.ktor.client.request.forms.formData
import io.ktor.client.request.get
import io.ktor.client.request.head
import io.ktor.client.request.header
import io.ktor.client.request.options
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationStarted
import io.ktor.server.config.ApplicationConfig
import io.ktor.server.testing.testApplication
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.koin.dsl.module
import org.koin.ktor.ext.getKoin
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.uuid.Uuid

class FileRoutesTest {
    private val tokenConfig =
        TokenConfig(
            issuer = "chat-server-test",
            audience = "API-test",
            realm = "Ktor Server Test",
            expiresIn = 3_600_000,
            secret = "test-secret-key-for-unit-tests-only",
        )

    private suspend fun tokenFor(userId: Uuid? = null): String {
        val owner = userId ?: TestDb.user("upload-${Uuid.random()}")
        val sessionId = assertNotNull(AuthSessionSourceImpl().createSession(owner, Uuid.random().toString(), Clock.System.now() + 1.days))
        return TokenServiceImpl().generateToken(
            tokenConfig,
            TokenClaim(Keys.USER_ID, owner.toString()),
            TokenClaim(Keys.SESSION_ID, sessionId.toString()),
        )
    }

    private fun smallPng(): ByteArray =
        ByteArrayOutputStream().use { out ->
            ImageIO.write(BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB), "png", out)
            out.toByteArray()
        }

    @Test
    fun privateMediaSupportsRangeAndHeadAndTheTicketStopsWorkingAfterWithdrawal() =
        testApplication {
            environment { config = ApplicationConfig("application-test.conf") }
            startApplication()
            val author = TestDb.user("media-author")
            val member = TestDb.user("media-member")
            val outsider = TestDb.user("media-outsider")
            val conversation = TestDb.privateConversation(author, member)
            val memberToken = tokenFor(member)
            val outsiderToken = tokenFor(outsider)
            val key = "test-${Uuid.random()}.jpg"
            val original = File("private-uploads/file", key)
            val thumb = File(original.parentFile, "thumb_$key")
            try {
                original.writeBytes(byteArrayOf(3, 4, 5, 6))
                thumb.writeBytes(byteArrayOf(7, 8, 9))
                val repo = MessageDataSourceImpl()
                val message =
                    assertNotNull(
                        repo.insertMessage(
                            conversation,
                            author,
                            ImageContent(
                                "/v1/files/content/$key",
                                "private.jpg",
                                1,
                                1,
                                4,
                                thumbnailUrl = "/v1/files/content/$key?variant=preview",
                            ),
                            MessageCategory.NORMAL,
                            MessageRenderType.IMAGE,
                            null,
                            Uuid.random(),
                        ),
                    ).first
                val scope = "conversationId=$conversation&variant=preview"
                val ticketPath = "/v1/files/content/$key/ticket?$scope"
                assertEquals(HttpStatusCode.NotFound, client.post(ticketPath) { bearerAuth(outsiderToken) }.status)
                assertEquals(HttpStatusCode.Unauthorized, client.get("/v1/files/content/$key?$scope").status)
                val ticket = client.post(ticketPath) { bearerAuth(memberToken) }.bodyAsText()
                val url = "/v1/files/play/$key?$scope&ticket=$ticket"
                val issued = JWT.decode(ticket)
                val expired =
                    JWT
                        .create()
                        .withIssuer(tokenConfig.issuer)
                        .withAudience("${tokenConfig.audience}:chat-media")
                        .withSubject(issued.subject)
                        .withClaim("scope", issued.getClaim("scope").asString())
                        .withClaim("sid", issued.getClaim("sid").asString())
                        .withExpiresAt(
                            java.time.Instant
                                .now()
                                .minusSeconds(1),
                        ).sign(Algorithm.HMAC256(tokenConfig.secret))
                assertEquals(HttpStatusCode.NotFound, client.get(url.replace(ticket, expired)).status)
                val range = client.get(url) { header(HttpHeaders.Range, "bytes=1-2") }
                assertEquals(HttpStatusCode.PartialContent, range.status)
                assertEquals("bytes 1-2/3", range.headers[HttpHeaders.ContentRange])
                assertContentEquals(byteArrayOf(8, 9), range.body<ByteArray>())
                assertEquals(HttpStatusCode.OK, client.head(url).status)
                assertEquals(HttpStatusCode.NotFound, client.get(url.replace("variant=preview", "variant=original")).status)
                val renewal = client.post(ticketPath) { bearerAuth(memberToken) }
                assertEquals(HttpStatusCode.OK, renewal.status)
                assertEquals(HttpStatusCode.OK, client.get(url.replace(ticket, renewal.bodyAsText())).status)

                val sid = Uuid.parse(issued.getClaim("sid").asString())
                assertTrue(AuthSessionSourceImpl().revokeById(sid, member))
                assertEquals(HttpStatusCode.NotFound, client.get(url).status)
                assertEquals(HttpStatusCode.Unauthorized, client.post(ticketPath) { bearerAuth(memberToken) }.status)

                val activeToken = tokenFor(member)
                val activeTicket = client.post(ticketPath) { bearerAuth(activeToken) }.bodyAsText()
                assertTrue(repo.revokeMessage(message.id))
                assertEquals(HttpStatusCode.NotFound, client.get(url.replace(ticket, activeTicket)).status)
                assertEquals(HttpStatusCode.NotFound, client.post(ticketPath) { bearerAuth(activeToken) }.status)
            } finally {
                original.delete()
                thumb.delete()
            }
        }

    @Test
    fun oversizedUploadIsRejectedWithPayloadTooLarge() =
        testApplication {
            environment { config = ApplicationConfig("application-test.conf") }
            startApplication()

            val imageDir = File("uploads/image").apply { mkdirs() }
            val before = imageDir.listFiles()?.size ?: 0
            val oversizedImage = ByteArray(5 * 1024 * 1024 + 1)

            val response =
                client.post("/v1/files/upload?type=IMAGE") {
                    bearerAuth(tokenFor())
                    setBody(
                        MultiPartFormDataContent(
                            formData {
                                append(
                                    key = "file",
                                    value = oversizedImage,
                                    headers =
                                        Headers.build {
                                            append(HttpHeaders.ContentType, ContentType.Image.PNG.toString())
                                            append(HttpHeaders.ContentDisposition, "filename=\"big.png\"")
                                        },
                                )
                            },
                        ),
                    )
                }

            assertEquals(HttpStatusCode.PayloadTooLarge, response.status)
            // The cap trips after part of the body is already on disk; the
            // half-written file must not survive the rejected request.
            assertEquals(before, imageDir.listFiles()?.size ?: 0)
        }

    @Test
    fun secondFilePartIsRejectedWithBadRequest() =
        testApplication {
            environment { config = ApplicationConfig("application-test.conf") }
            startApplication()

            val bytes = smallPng()
            val response =
                client.post("/v1/files/upload?type=FILE") {
                    bearerAuth(tokenFor())
                    setBody(
                        MultiPartFormDataContent(
                            formData {
                                append(
                                    "file",
                                    bytes,
                                    Headers.build {
                                        append(HttpHeaders.ContentType, ContentType.Application.OctetStream.toString())
                                        append(HttpHeaders.ContentDisposition, "filename=\"one.bin\"")
                                    },
                                )
                                append(
                                    "file",
                                    bytes,
                                    Headers.build {
                                        append(HttpHeaders.ContentType, ContentType.Application.OctetStream.toString())
                                        append(HttpHeaders.ContentDisposition, "filename=\"two.bin\"")
                                    },
                                )
                            },
                        ),
                    )
                }

            // The first part used to be fully processed and silently overwritten
            // by the second; now the request itself is refused.
            assertEquals(HttpStatusCode.BadRequest, response.status)
        }

    @Test
    fun groupAvatarForNonParticipantWritesNoFile() =
        testApplication {
            environment { config = ApplicationConfig("application-test.conf") }
            startApplication()

            val avatarDir = File("uploads/avatar").apply { mkdirs() }
            val before = avatarDir.listFiles()?.size ?: 0

            val response =
                client.post("/v1/files/avatar?isGroup=true&targetId=${Uuid.random()}") {
                    bearerAuth(tokenFor())
                    setBody(
                        MultiPartFormDataContent(
                            formData {
                                append(
                                    "file",
                                    smallPng(),
                                    Headers.build {
                                        append(HttpHeaders.ContentType, ContentType.Image.PNG.toString())
                                        append(HttpHeaders.ContentDisposition, "filename=\"avatar.jpg\"")
                                    },
                                )
                            },
                        ),
                    )
                }

            // The permission precheck runs before any bytes are written, so a
            // refused upload leaves no orphaned avatar behind.
            assertEquals(HttpStatusCode.Forbidden, response.status)
            assertEquals(before, avatarDir.listFiles()?.size ?: 0)
        }

    @Test
    fun secondAvatarPartRemovesTheFirstAvatarFromDisk() =
        testApplication {
            environment { config = ApplicationConfig("application-test.conf") }
            startApplication()

            val avatarDir = File("uploads/avatar").apply { mkdirs() }
            val before = avatarDir.listFiles()?.size ?: 0
            val bytes = smallPng()

            val response =
                client.post("/v1/files/avatar?isGroup=false") {
                    bearerAuth(tokenFor())
                    setBody(
                        MultiPartFormDataContent(
                            formData {
                                append(
                                    "file",
                                    bytes,
                                    Headers.build {
                                        append(HttpHeaders.ContentType, ContentType.Image.PNG.toString())
                                        append(HttpHeaders.ContentDisposition, "filename=\"avatar.jpg\"")
                                    },
                                )
                                append(
                                    "file",
                                    bytes,
                                    Headers.build {
                                        append(HttpHeaders.ContentType, ContentType.Image.PNG.toString())
                                        append(HttpHeaders.ContentDisposition, "filename=\"avatar.jpg\"")
                                    },
                                )
                            },
                        ),
                    )
                }

            // The first avatar was fully written before the second part was
            // refused; avatars are excluded from the temp store, so the route
            // must delete the orphan itself.
            assertEquals(HttpStatusCode.BadRequest, response.status)
            assertEquals(before, avatarDir.listFiles()?.size ?: 0)
        }

    @Test
    fun avatarReferenceUpdateErrRemovesTheFile() =
        testApplication {
            environment { config = ApplicationConfig("application-test.conf") }

            val avatarDir = File("uploads/avatar").apply { mkdirs() }
            val before = avatarDir.listFiles()?.size ?: 0

            val rejectingUserService = mockk<UserService>()
            coEvery { rejectingUserService.updateProfile(any(), any()) } returns Err(UserError.NotFound)
            application {
                monitor.subscribe(ApplicationStarted) { app ->
                    app.getKoin().loadModules(listOf(module { single { rejectingUserService } }))
                }
            }
            startApplication()
            val response =
                client.post("/v1/files/avatar?isGroup=false") {
                    bearerAuth(tokenFor())
                    setBody(
                        MultiPartFormDataContent(
                            formData {
                                append(
                                    "file",
                                    smallPng(),
                                    Headers.build {
                                        append(HttpHeaders.ContentType, ContentType.Image.PNG.toString())
                                        append(HttpHeaders.ContentDisposition, "filename=\"avatar.jpg\"")
                                    },
                                )
                            },
                        ),
                    )
                }

            assertEquals(HttpStatusCode.InternalServerError, response.status)
            assertEquals(before, avatarDir.listFiles()?.size ?: 0)
        }

    @Test
    fun avatarReferenceUpdateCrashKeepsTheFileForReconciliation() =
        testApplication {
            environment { config = ApplicationConfig("application-test.conf") }

            // A thrown exception does NOT prove the reference failed to commit —
            // commit-phase failures are indeterminate — so the route keeps the
            // file for reconciliation instead of risking a dangling reference.
            val crashingUserService = mockk<UserService>()
            coEvery { crashingUserService.updateProfile(any(), any()) } throws IllegalStateException("repository exploded")
            application {
                // Swap UserService once the app's Koin is fully installed; the
                // route resolves its dependency lazily per call, so the avatar
                // request below sees the crashing fake.
                monitor.subscribe(ApplicationStarted) { app ->
                    app.getKoin().loadModules(listOf(module { single { crashingUserService } }))
                }
            }

            val avatarDir = File("uploads/avatar").apply { mkdirs() }
            val before = avatarDir.listFiles()?.size ?: 0

            startApplication()
            val response =
                client.post("/v1/files/avatar?isGroup=false") {
                    bearerAuth(tokenFor())
                    setBody(
                        MultiPartFormDataContent(
                            formData {
                                append(
                                    "file",
                                    smallPng(),
                                    Headers.build {
                                        append(HttpHeaders.ContentType, ContentType.Image.PNG.toString())
                                        append(HttpHeaders.ContentDisposition, "filename=\"avatar.jpg\"")
                                    },
                                )
                            },
                        ),
                    )
                }

            assertEquals(HttpStatusCode.InternalServerError, response.status)
            assertEquals(before + 1, avatarDir.listFiles()?.size ?: 0)
        }

    @Test
    fun articleImageUploadUsesImageLimitServesPublicUrlAndAllowsWebViewOrigins() =
        testApplication {
            environment { config = ApplicationConfig("application-test.conf") }
            startApplication()
            val token = tokenFor()
            val articleDir = File("uploads/article").apply { mkdirs() }
            val before = articleDir.listFiles()?.size ?: 0
            val png = smallPng()

            val preflight =
                client.options("/v1/files/article-image") {
                    header("Origin", "null")
                    header("Access-Control-Request-Method", "POST")
                    header("Access-Control-Request-Headers", "authorization")
                }
            assertEquals(HttpStatusCode.OK, preflight.status)
            assertEquals("*", preflight.headers["Access-Control-Allow-Origin"])

            val response =
                client.post("/v1/files/article-image") {
                    header("Origin", "null")
                    header(HttpHeaders.Accept, ContentType.Application.Json.toString())
                    bearerAuth(token)
                    setBody(
                        MultiPartFormDataContent(
                            formData {
                                append(
                                    "file",
                                    png,
                                    Headers.build {
                                        append(HttpHeaders.ContentType, ContentType.Image.PNG.toString())
                                        append(HttpHeaders.ContentDisposition, "filename=\"article.png\"")
                                    },
                                )
                            },
                        ),
                    )
                }
            assertEquals(HttpStatusCode.OK, response.status)
            val image = ProjectJson.decodeFromString(ImageContent.serializer(), response.bodyAsText())
            assertTrue(image.url.endsWith(".png"), "upload should return the public image URL")
            val servedPath =
                if (image.url.startsWith("http://") || image.url.startsWith("https://")) {
                    java.net.URI(image.url).path
                } else {
                    image.url
                }
            val served = client.get(servedPath)
            assertEquals(HttpStatusCode.OK, served.status)
            assertContentEquals(png, served.body<ByteArray>())
            val uploadedName = servedPath.substringAfterLast('/')
            val uploadedFile = File("uploads/article", uploadedName)
            assertTrue(uploadedFile.isFile)
            uploadedFile.delete()

            val oversized =
                client.post("/v1/files/article-image") {
                    bearerAuth(token)
                    setBody(
                        MultiPartFormDataContent(
                            formData {
                                append(
                                    "file",
                                    ByteArray(5 * 1024 * 1024 + 1),
                                    Headers.build {
                                        append(HttpHeaders.ContentType, ContentType.Image.PNG.toString())
                                        append(HttpHeaders.ContentDisposition, "filename=\"huge.png\"")
                                    },
                                )
                            },
                        ),
                    )
                }
            assertEquals(HttpStatusCode.PayloadTooLarge, oversized.status, oversized.bodyAsText())

            val invalid =
                client.post("/v1/files/article-image") {
                    bearerAuth(token)
                    setBody(
                        MultiPartFormDataContent(
                            formData {
                                append(
                                    "file",
                                    "not an image".toByteArray(),
                                    Headers.build {
                                        append(HttpHeaders.ContentType, ContentType.Image.PNG.toString())
                                        append(HttpHeaders.ContentDisposition, "filename=\"broken.png\"")
                                    },
                                )
                            },
                        ),
                    )
                }
            assertEquals(HttpStatusCode.UnsupportedMediaType, invalid.status, invalid.bodyAsText())

            assertEquals(before, articleDir.listFiles()?.size ?: 0)
        }

    @Test
    fun groupAvatarEventFailureAfterCommitKeepsFileAndReference() =
        testApplication {
            environment { config = ApplicationConfig("application-test.conf") }

            // Seed the owner and their group before boot; the app shares this
            // JVM's in-memory H2 instance.
            TestDb.reset()
            val owner = TestDb.user("group-owner")
            val conversationId = TestDb.groupConversation(owner, emptyList())

            // Real repositories + an event bus that explodes AFTER the profile
            // row has committed: the exception surfaces while the reference is
            // already in the database, so the file must NOT be cleaned up —
            // deleting it would leave a dangling reference.
            val crashingSettings =
                ConversationSettingsService(
                    conversationRepository = ConversationDataSourceImpl(),
                    conversationParticipantRepository = ConversationParticipantDataSourceImpl(),
                    groupProfileRepository = GroupProfileDataSourceImpl(),
                    eventBus = ExplodingConversationEventBus(),
                )
            application {
                monitor.subscribe(ApplicationStarted) { app ->
                    app.getKoin().loadModules(listOf(module { single { crashingSettings } }))
                }
            }

            val avatarDir = File("uploads/avatar").apply { mkdirs() }
            val before = avatarDir.listFiles()?.size ?: 0

            startApplication()
            val response =
                client.post("/v1/files/avatar?isGroup=true&targetId=$conversationId") {
                    bearerAuth(tokenFor(owner))
                    setBody(
                        MultiPartFormDataContent(
                            formData {
                                append(
                                    "file",
                                    smallPng(),
                                    Headers.build {
                                        append(HttpHeaders.ContentType, ContentType.Image.PNG.toString())
                                        append(HttpHeaders.ContentDisposition, "filename=\"avatar.jpg\"")
                                    },
                                )
                            },
                        ),
                    )
                }

            assertEquals(HttpStatusCode.InternalServerError, response.status)
            // The file survives: the exception does not prove non-commit.
            assertEquals(before + 1, avatarDir.listFiles()?.size ?: 0)

            val avatarUrl =
                transaction(TestDb.database) {
                    GroupProfiles
                        .selectAll()
                        .where { GroupProfiles.conversationId eq conversationId }
                        .single()[GroupProfiles.avatarUrl]
                }
            assertNotNull(avatarUrl)
            assertTrue(File(avatarUrl.removePrefix("/")).isFile, "the referenced avatar file must survive")
        }
}

/**
 * Named class on purpose: anonymous `object : X by Y {}` declarations crash
 * the Ktor OpenAPI compiler extension.
 */
private class ExplodingConversationEventBus : EventBus {
    override val contactEvents: SharedFlow<ContactEvent> = MutableSharedFlow()
    override val conversationEvents: SharedFlow<ConversationEvent> = MutableSharedFlow()
    override val messageEvents: SharedFlow<MessageEvent> = MutableSharedFlow()

    override fun publishContactEvent(event: ContactEvent) {}

    override fun publishConversationEvent(event: ConversationEvent) = error("event bus exploded after commit")

    override fun publishMessageEvent(event: MessageEvent) {}
}
