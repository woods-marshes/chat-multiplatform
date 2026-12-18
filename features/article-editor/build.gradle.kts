plugins {
    alias(libs.plugins.project.kotlinMultiplatform)
    alias(libs.plugins.project.composeMultiplatform)
    alias(libs.plugins.kotlin.plugin.serialization)
    alias(libs.plugins.project.tiptapWebview)
}

kotlin {
    if (project.extra["enableAndroid"] as Boolean) {
        extensions.configure<com.android.build.api.dsl.KotlinMultiplatformAndroidLibraryExtension> {
            namespace = "com.github.woodsmarshes.chat.feature.articleeditor"
        }
    }

    sourceSets {
        commonMain {
            dependencies {
                implementation(projects.core.ui)
                implementation(projects.core.common)
                implementation(projects.core.data)
                implementation(projects.core.datastore)
                implementation(projects.core.model)
                implementation(projects.core.network)
                implementation(projects.core.navigation)

                implementation(libs.kotlinx.coroutines.core)
                implementation(libs.kotlinx.serialization.json)
                implementation(libs.androidx.paging.compose)
            }
        }
        commonTest {
            dependencies {
                implementation(libs.kotlin.test)
                implementation(libs.kotlinx.coroutines.test)
            }
        }
        jvmMain.dependencies { implementation(libs.nucleus.webview) }
        matching { it.name == "androidMain" }.configureEach {
            dependencies {
                implementation(libs.nucleus.webview)
                implementation(libs.androidx.activity.compose)
            }
        }
        wasmJsMain.dependencies { implementation(libs.nucleus.webview) }
    }
}

compose.resources {
    publicResClass = true
    packageOfResClass = "com.github.woodsmarshes.chat.features.articleeditor.resources"
    generateResClass = always
}

tiptapWebview {
    npmScript = "build:webview:editor"
    viteConfig = "vite.webview.editor.config.js"
    outputDirName = "dist-webview/editor"
    includeFiles = listOf("editor.html")
    copyInto = "src/commonMain/composeResources/files"
    hookTaskPrefixes = listOf("generateComposeResClass", "copyNonXmlValueResourcesForCommonMain")
}
