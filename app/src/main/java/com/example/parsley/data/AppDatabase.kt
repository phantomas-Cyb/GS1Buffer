package com.example.parsley.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [ScanEntity::class, SavedExportEntity::class],
    version = 2,
    exportSchema = true
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun scanDao(): ScanDao
    abstract fun savedExportDao(): SavedExportDao

    companion object {
        fun build(context: Context): AppDatabase =
            // No destructive fallback: every version bump must ship a Migration (and a test).
            // A missing migration crashes instead of silently wiping buffered scans.
            // File name predates the Parsley rename; renaming it would orphan existing scans.
            Room.databaseBuilder(context, AppDatabase::class.java, "gs1buffer.db")
                .build()
    }
}