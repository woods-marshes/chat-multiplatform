plugins {
    alias(libs.plugins.project.kotlinMultiplatform)
    alias(libs.plugins.kotlin.plugin.serialization)
    alias(libs.plugins.sqlDelight)
}

kotlin {
    if (project.extra["enableAndroid"] as Boolean) {
        extensions.configure<com.android.build.api.dsl.KotlinMultiplatformAndroidLibraryExtension> {
            namespace = "com.github.woodsmarshes.chat.core.database"
        }
    }

    sourceSets {
        commonMain {
            dependencies {
                implementation(projects.core.common)
                implementation(projects.core.model)

                implementation(libs.kotlinx.serialization.json)

                implementation(libs.sqldelight.runtime)
                implementation(libs.sqldelight.coroutines.extensions)
                implementation(libs.sqldelight.primitive.adapters)
                implementation(libs.sqldelight.async.extensions)

                implementation(libs.androidx.paging.common)
                implementation(libs.sqldelight.androidx.paging3.extensions)
            }
        }

        commonTest {
            dependencies {
                implementation(libs.kotlin.test)
            }
        }

        matching { it.name == "androidMain" }.configureEach {
            dependencies {
                implementation(libs.sqldelight.android.driver)
            }
        }

        jvmTest.dependencies {
            implementation(libs.kotlinx.coroutines.test)
        }

        jvmMain {
            dependencies {
                implementation(libs.sqldelight.sqlite.driver)
            }
        }

        webMain {
            dependencies {
                implementation(libs.sqldelight.web.driver)
                npm("@cashapp/sqldelight-sqljs-worker", libs.versions.sqlDelight.get())
                npm("sql.js", libs.versions.sqlJs.get())
                npmDev("copy-webpack-plugin", "9.1.0") /* must not be passed to the implementation(...) or api(...) calls */

                implementation(libs.kotlinx.browser)
            }
        }

    }
}

sqldelight {
    databases {
        register("ChatDatabase") {
            generateAsync = true
            packageName.set("io.github.woodsmarshes.chat.db")
            dialect("app.cash.sqldelight:sqlite-3-38-dialect:${libs.versions.sqlDelight.get()}")
            // Keep the initial .db snapshot and append numbered .sqm migrations.
            // Verification checks that replaying the chain reaches the current schema.
            schemaOutputDirectory = file("src/commonMain/sqldelight/schema")
            verifyMigrations.set(true)
        }
    }
}