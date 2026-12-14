package com.example.parsley.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [ScanEntity::class, ScanFieldEntity::class, SavedExportEntity::class],
    version = 3,
    exportSchema = true
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun scanDao(): ScanDao
    abstract fun savedExportDao(): SavedExportDao

    companion object {
        /** Historical name; lives in this app's private storage, so it never meets the old app's file. */
        const val FILE_NAME = "gs1buffer.db"

        fun build(context: Context): AppDatabase =
            // No destructive fallback: every version bump must ship a Migration (and a test).
            // A missing migration crashes instead of silently wiping buffered scans.
            // File name predates the Parsley rename; renaming it would orphan existing scans.
            Room.databaseBuilder(context, AppDatabase::class.java, FILE_NAME)
                .addMigrations(*Migrations.ALL)
                .build()
    }
}
