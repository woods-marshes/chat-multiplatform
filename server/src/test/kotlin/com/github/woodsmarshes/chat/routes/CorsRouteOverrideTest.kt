package com.github.woodsmarshes.chat.routes

import io.ktor.client.request.header
import io.ktor.client.request.options
import io.ktor.client.request.post
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.install
import io.ktor.server.config.MapApplicationConfig
import io.ktor.server.plugins.cors.routing.CORS
import io.ktor.server.response.respondText
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import io.ktor.server.testing.testApplication
import kotlin.test.Test
import kotlin.test.assertEquals

class CorsRouteOverrideTest {
    @Test
    fun articleImageRouteAllowsWebViewOriginWhileRestrictedRoutesKeepProductionPolicy() =
        testApplication {
            environment { config = MapApplicationConfig() }
            application {
                routing {
                    install(CORS) {
                        allowHost("localhost")
                        allowHeader(HttpHeaders.Authorization)
                        allowMethod(HttpMethod.Options)
                        allowMethod(HttpMethod.Post)
                    }
                    route("/restricted") {
                        post { call.respondText("ok") }
                    }
                    route("/v1/files/article-image") {
                        install(CORS) {
                            anyHost()
                            allowHeader(HttpHeaders.Authorization)
                            allowHeader(HttpHeaders.ContentType)
                            allowMethod(HttpMethod.Post)
                            allowMethod(HttpMethod.Options)
                        }
                        post { call.respondText("ok") }
                    }
                }
            }

            val upload =
                client.options("/v1/files/article-image") {
                    header("Origin", "null")
                    header("Access-Control-Request-Method", "POST")
                    header("Access-Control-Request-Headers", "authorization")
                }
            assertEquals(HttpStatusCode.OK, upload.status)
            assertEquals("*", upload.headers["Access-Control-Allow-Origin"])

            val restricted =
                client.options("/restricted") {
                    header("Origin", "null")
                    header("Access-Control-Request-Method", "POST")
                }
            assertEquals(io.ktor.http.HttpStatusCode.Forbidden, restricted.status)
        }
}
