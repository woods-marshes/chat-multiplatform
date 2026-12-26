plugins {
    alias(libs.plugins.project.kotlinMultiplatform)
}

kotlin {
    if (project.extra["enableAndroid"] as Boolean) {
        extensions.configure<com.android.build.api.dsl.KotlinMultiplatformAndroidLibraryExtension> {
            namespace = "com.github.woodsmarshes.chat.core.collab"
        }
    }

    sourceSets {
        commonMain {
            dependencies {
                api(projects.core.yjs)
                api(projects.core.document)
                api(projects.core.documentCollab)
                implementation(libs.kotlinx.coroutines.core)
                implementation(ktorLibs.client.core)
                implementation(ktorLibs.client.websockets)
            }
        }

        commonTest {
            dependencies {
                implementation(libs.kotlin.test)
                implementation(libs.kotlinx.coroutines.test)
            }
        }

        jvmTest {
            dependencies {
                implementation(libs.kotlin.test)
                implementation(ktorLibs.client.cio)
            }
        }
    }
}
