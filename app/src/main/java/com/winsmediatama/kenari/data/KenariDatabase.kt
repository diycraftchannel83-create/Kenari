package com.winsmediatama.kenari.data

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(entities = [BirdEntity::class, BreedingAlarmEntity::class], version = 4, exportSchema = false)
abstract class KenariDatabase : RoomDatabase() {
    abstract fun birdDao(): BirdDao
    abstract fun breedingAlarmDao(): BreedingAlarmDao

    companion object {
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("CREATE TABLE IF NOT EXISTS breeding_alarms (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, eggDate INTEGER NOT NULL, fatherId INTEGER NOT NULL, motherId INTEGER NOT NULL, note TEXT NOT NULL DEFAULT '', createdAt INTEGER NOT NULL)")
            }
        }
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE birds ADD COLUMN cage TEXT NOT NULL DEFAULT ''")
            }
        }

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE birds ADD COLUMN category TEXT NOT NULL DEFAULT 'INDUKAN'")
            }
        }
    }
}
