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
                implementation(projects.core.document)
                implementation(projects.core.documentUi)
                implementation(projects.core.documentEditor)
                implementation(projects.core.documentEditorUi)
                implementation(projects.core.documentCollab)
                implementation(projects.core.collab)

                implementation(libs.kotlinx.coroutines.core)
                implementation(libs.kotlinx.datetime)
                implementation(libs.kotlinx.serialization.json)
                implementation(libs.androidx.datastore.preferences.core)
                implementation(libs.androidx.paging.compose)
                implementation(libs.filekit.core)
                implementation(libs.filekit.dialogs)
                implementation(libs.filekit.dialogs.compose)
                implementation(ktorLibs.client.core)
            }
        }
        commonTest {
            dependencies {
                implementation(libs.kotlin.test)
                implementation(libs.kotlinx.coroutines.test)
            }
        }
        jvmMain.dependencies { implementation(libs.nucleus.webview) }
        jvmTest.dependencies {
            implementation(ktorLibs.client.cio)
            implementation(ktorLibs.client.okhttp)
            implementation(libs.compose.ui.test)
            implementation(libs.compose.ui.test.junit4)
        }
        jsMain.dependencies { implementation(libs.kotlinx.browser) }
        matching { it.name == "androidMain" }.configureEach {
            dependencies {
                implementation(libs.nucleus.webview)
                implementation(libs.androidx.activity.compose)
            }
        }
        wasmJsMain.dependencies {
            implementation(libs.nucleus.webview)
            implementation(libs.kotlinx.browser)
        }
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
