package com.github.woodsmarshes.chat.core.database.di

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DatabasePathTest {
    @Test
    fun databaseFileUsesWritableUserDataDirectory() {
        val file = jvmDatabaseFile("chat_test.db")

        assertTrue(file.isAbsolute)
        assertEquals(File(System.getProperty("user.home"), ".chat-multiplatform"), file.parentFile)
        assertTrue(file.parentFile.isDirectory)
    }
}
