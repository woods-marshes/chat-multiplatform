import dev.nucleusframework.desktop.application.dsl.TargetFormat
import org.gradle.api.tasks.compile.JavaCompile
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.nucleus)
}

kotlin {
    target {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_25)
        }
    }
}

tasks.withType<JavaCompile>().configureEach {
    options.release.set(25)
}

dependencies {
    implementation(projects.composeApp)
    implementation(projects.core.common)
    implementation(projects.core.document)
    implementation(projects.features.articleEditor)
    implementation(ktorLibs.client.core)
    implementation(ktorLibs.client.cio)
    implementation(ktorLibs.client.websockets)

    implementation(libs.compose.runtime)
    implementation(libs.compose.foundation)
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.compose.components.resources)
    implementation(libs.compose.ui.tooling)
    implementation(libs.kotlinx.coroutines.swing)
    implementation(libs.logback.classic)
    implementation(libs.koin.core)
    implementation(libs.filekit.dialogs)
    implementation(libs.zoomimage.coil3)

    implementation(libs.nucleus.application)
}

tasks.register<JavaExec>("runEditorDemo") {
    group = "application"
    description = "Runs the standalone native article editor demo window."
    dependsOn("classes")
    mainClass.set("com.github.woodsmarshes.chat.EditorDemoMainKt")
    classpath = sourceSets["main"].runtimeClasspath
    workingDir = rootProject.projectDir
    jvmArgs(
        "--enable-native-access=ALL-UNNAMED",
        "--add-exports=java.base/sun.nio.ch=ALL-UNNAMED",
    )
}

nucleus.application {
    mainClass = "com.github.woodsmarshes.chat.MainKt"

    buildTypes.release.proguard {
        isEnabled.set(false)
    }

    jvmArgs(
        "--enable-native-access=ALL-UNNAMED",
        "--add-exports=java.base/sun.nio.ch=ALL-UNNAMED",
    )

    nativeDistributions {
        targetFormats(TargetFormat.Dmg, TargetFormat.Msi, TargetFormat.Deb)
        appName = "Chat"
        packageName = "Chat"
        packageVersion = libs.versions.appVersion.get()
        vendor = "woods-marshes"
        homepage = "https://github.com/woods-marshes/chat-multiplatform"
        // SQLDelight's JDBC SQLite driver needs java.sql; Nucleus's media HeaderProxy needs
        // jdk.httpserver even for direct URLs. jlink's default desktop modules omit both.
        modules("java.sql", "jdk.httpserver")

        macOS {
            bundleID = "com.github.woodsmarshes.chat"
            iconFile.set(project.file("icons/icon.icns"))
        }
        windows {
            iconFile.set(project.file("icons/icon.ico"))
            // Keep the MSI upgrade identity stable across releases.
            upgradeUuid = "328FBDF2-F3D7-5373-8A42-39CAD5F4662A"
        }
        linux {
            iconFile.set(project.file("icons/icon.png"))
            debMaintainer = "woods-marshes <woods-marshes@users.noreply.github.com>"
        }
    }
}
