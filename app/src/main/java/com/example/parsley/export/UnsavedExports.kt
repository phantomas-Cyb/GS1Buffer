package com.example.parsley.export

import java.io.File

/**
 * CSV files written with "Export only" have no saved record. After an export the scans leave
 * the list, so such a file can be the only copy (e.g. when the share was cancelled). They are
 * listed in the Exports screen for [KEEP_DAYS] days and then deleted automatically.
 *
 * An export file is "unsaved" when no saved record points to it; its age is the file's
 * modification time. No database state is needed.
 */
object UnsavedExports {

    const val KEEP_DAYS = 7
    const val KEEP_MILLIS: Long = KEEP_DAYS * 24L * 60 * 60 * 1000

    data class Unsaved(val file: File, val createdAtEpochMillis: Long) {
        val deleteAfterEpochMillis: Long get() = createdAtEpochMillis + KEEP_MILLIS
    }

    /** CSV files in [dir] that no saved record ([savedPaths], absolute paths) refers to, newest first. */
    fun list(dir: File, savedPaths: Collection<String>): List<Unsaved> {
        val saved = savedPaths.mapTo(HashSet()) { File(it).absolutePath }
        return dir.listFiles { f -> f.isFile && f.name.endsWith(".csv", ignoreCase = true) }
            .orEmpty()
            .filter { it.absolutePath !in saved }
            .map { Unsaved(it, it.lastModified()) }
            .sortedByDescending { it.createdAtEpochMillis }
    }

    /** Deletes unsaved files older than [KEEP_DAYS] days; returns what is left. */
    fun purgeExpired(dir: File, savedPaths: Collection<String>, now: Long): List<Unsaved> =
        list(dir, savedPaths).filterNot { it.deleteAfterEpochMillis <= now && it.file.delete() }
}
