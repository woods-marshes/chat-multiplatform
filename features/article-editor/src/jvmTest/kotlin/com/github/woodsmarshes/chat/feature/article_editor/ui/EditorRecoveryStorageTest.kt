package com.github.woodsmarshes.chat.feature.articleeditor.ui

import kotlinx.coroutines.test.runTest
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertContains

class EditorRecoveryStorageTest {
    @Test
    fun acknowledgedWriteSurvivesReopenAndStaleWriterCannotReplaceIt() =
        runTest {
            val directory = Files.createTempDirectory("editor-recovery-test")
            try {
                val key = "instance-account-generation"
                val first = EditorRecoveryRequest(1, "YWJj", "")
                assertContains(handleEditorRecovery(directory, key, first), "1, true, null,")
                val stale = EditorRecoveryRequest(2, "ZGVm", "")
                assertContains(handleEditorRecovery(directory, key, stale), "2, true, null, null")
                val read = EditorRecoveryRequest(3, null, null)
                assertContains(handleEditorRecovery(directory, key, read), "3, true, \"YWJj\"")
                assertContains(handleEditorRecovery(directory, "another-generation", read), "3, true, null, \"\"")
            } finally {
                directory.toFile().deleteRecursively()
            }
        }
}
