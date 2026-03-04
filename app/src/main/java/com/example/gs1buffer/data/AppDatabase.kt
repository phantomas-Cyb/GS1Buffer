package com.example.gs1buffer.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [ScanEntity::class, SavedExportEntity::class],
    version = 2,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun scanDao(): ScanDao
    abstract fun savedExportDao(): SavedExportDao

    companion object {
        fun build(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "gs1buffer.db")
                .fallbackToDestructiveMigration(dropAllTables = true) // <-- simplest; wipes old DB on schema change
                .build()
    }
}