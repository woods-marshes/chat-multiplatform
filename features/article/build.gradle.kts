plugins {
    alias(libs.plugins.project.kotlinMultiplatform)
    alias(libs.plugins.project.composeMultiplatform)
    alias(libs.plugins.kotlin.plugin.serialization)
    alias(libs.plugins.project.tiptapWebview)
}

kotlin {
    if (project.extra["enableAndroid"] as Boolean) {
        extensions.configure<com.android.build.api.dsl.KotlinMultiplatformAndroidLibraryExtension> {
            namespace = "com.github.woodsmarshes.chat.feature.article"
        }
    }

    sourceSets {
        commonMain {
            dependencies {
                implementation(projects.core.ui)
                implementation(projects.core.common)
                implementation(projects.core.data)
                implementation(projects.core.contract)
                implementation(projects.core.model)
                implementation(projects.core.network)
                implementation(projects.core.navigation)

                implementation(libs.kotlinx.coroutines.core)
                implementation(libs.kotlinx.serialization.json)
                implementation(libs.kotlinx.datetime)
                implementation(libs.androidx.paging.compose)
            }
        }
        commonTest {
            dependencies {
                implementation(libs.kotlin.test)
                implementation(libs.kotlinx.coroutines.test)
            }
        }
        // Offscreen Compose rendering only exists on the JVM target, so the UI tests that
        // would otherwise never render the rebuilt space screens live here.
        jvmTest {
            dependencies {
                implementation(libs.kotlin.test)
                implementation(libs.kotlinx.coroutines.test)
                implementation(libs.compose.ui.test)
                implementation(libs.compose.ui.test.junit4)
            }
        }
        jvmMain.dependencies {
            implementation(libs.nucleus.webview)
            implementation(libs.nucleus.application)
        }
        matching { it.name == "androidMain" }.configureEach { dependencies { implementation(libs.nucleus.webview) } }
        wasmJsMain.dependencies { implementation(libs.nucleus.webview) }
    }
}

compose.resources {
    publicResClass = true
    packageOfResClass = "com.github.woodsmarshes.chat.features.article.resources"
    generateResClass = always
}

tiptapWebview {
    npmScript = "build:webview:viewer"
    viteConfig = "vite.webview.viewer.config.js"
    outputDirName = "dist-webview/viewer"
    includeFiles = listOf("viewer.html")
    copyInto = "src/commonMain/composeResources/files"
    hookTaskPrefixes = listOf("generateComposeResClass", "copyNonXmlValueResourcesForCommonMain")
}
