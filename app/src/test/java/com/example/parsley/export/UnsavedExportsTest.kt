package com.example.parsley.export

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class UnsavedExportsTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val day = 24L * 60 * 60 * 1000
    private val now = 100 * day

    private fun csv(name: String, ageDays: Double): File =
        tmp.root.resolve(name).apply {
            writeText("x")
            setLastModified(now - (ageDays * day).toLong())
        }

    @Test
    fun onlyCsvFilesWithoutSavedRecordAreUnsaved() {
        val saved = csv("saved.csv", 1.0)
        csv("unsaved.csv", 2.0)
        tmp.root.resolve("notes.txt").writeText("x")

        val list = UnsavedExports.list(tmp.root, listOf(saved.absolutePath))
        assertEquals(listOf("unsaved.csv"), list.map { it.file.name })
        assertEquals(now - 2 * day + UnsavedExports.KEEP_MILLIS, list.single().deleteAfterEpochMillis)
    }

    @Test
    fun expiredUnsavedFilesAreDeletedSavedOnesNever() {
        val savedOld = csv("saved_old.csv", 30.0)
        val fresh = csv("fresh.csv", 6.9)
        val expired = csv("expired.csv", 7.0)

        val left = UnsavedExports.purgeExpired(tmp.root, listOf(savedOld.absolutePath), now)

        assertEquals(listOf(fresh), left.map { it.file })
        assertFalse(expired.exists())
        assertTrue(fresh.exists())
        assertTrue(savedOld.exists())
    }

    @Test
    fun newestFirst() {
        csv("a.csv", 3.0)
        csv("b.csv", 1.0)
        assertEquals(listOf("b.csv", "a.csv"), UnsavedExports.list(tmp.root, emptyList()).map { it.file.name })
    }

    @Test
    fun missingDirectoryIsEmpty() {
        assertTrue(UnsavedExports.list(tmp.root.resolve("nope"), emptyList()).isEmpty())
    }
}
