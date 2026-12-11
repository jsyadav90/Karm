package com.offline.reminder.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(entities = [ReminderEntity::class], version = 3, exportSchema = false)
abstract class ReminderDatabase : RoomDatabase() {
    abstract fun reminderDao(): ReminderDao

    companion object {
        @Volatile private var instance: ReminderDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE reminders ADD COLUMN dueAt INTEGER")
                db.execSQL("ALTER TABLE reminders ADD COLUMN ringtoneUri TEXT")
                db.execSQL("ALTER TABLE reminders ADD COLUMN completedOccurrenceCount INTEGER NOT NULL DEFAULT 0")
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE reminders ADD COLUMN snoozeCount INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATIONS: Array<Migration> = arrayOf(MIGRATION_1_2, MIGRATION_2_3)

        fun get(context: Context): ReminderDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, ReminderDatabase::class.java, "offline_reminders.db")
                .addMigrations(*MIGRATIONS)
                .fallbackToDestructiveMigration(false)
                .build().also { instance = it }
        }

        fun clearAll(context: Context) {
            synchronized(this) {
                instance?.close()
                instance = null
            }
            context.deleteDatabase("offline_reminders.db")
            context.getSharedPreferences("reminder_settings", Context.MODE_PRIVATE).edit().clear().apply()
            context.cacheDir.deleteRecursively()
            context.filesDir.deleteRecursively()
        }
    }
}
