package com.example.nestyourdailyemotionalcompanion.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.nestyourdailyemotionalcompanion.data.local.dao.WellnessDao
import com.example.nestyourdailyemotionalcompanion.data.local.entity.*

@Database(
    entities = [
        EmotionRecord::class,
        SurveyResponse::class,
        ConversationMessage::class,
        Conversation::class,
        Task::class,
        Event::class,
        Memory::class
    ],
    version = 5,
    exportSchema = false
)
abstract class NestDatabase : RoomDatabase() {
    abstract fun wellnessDao(): WellnessDao

    companion object {
        @Volatile
        private var INSTANCE: NestDatabase? = null

        fun getDatabase(context: Context): NestDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    NestDatabase::class.java,
                    "nest_database"
                )
                .addMigrations(MIGRATION_3_4, MIGRATION_4_5)
                .build()
                INSTANCE = instance
                instance
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE chat_logs ADD COLUMN sessionId TEXT NOT NULL DEFAULT ''")
            }
        }

        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Create new tables
                db.execSQL("CREATE TABLE IF NOT EXISTS `conversations` (`sessionId` TEXT NOT NULL, `userId` TEXT NOT NULL, `title` TEXT NOT NULL, `startedAt` INTEGER NOT NULL, `endedAt` INTEGER, `duration` INTEGER NOT NULL, `type` TEXT NOT NULL, `audioUri` TEXT, `summary` TEXT, PRIMARY KEY(`sessionId`))")
                db.execSQL("CREATE TABLE IF NOT EXISTS `tasks` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `userId` TEXT NOT NULL, `title` TEXT NOT NULL, `description` TEXT NOT NULL, `dueAt` INTEGER, `isCompleted` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL)")
                db.execSQL("CREATE TABLE IF NOT EXISTS `events` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `userId` TEXT NOT NULL, `title` TEXT NOT NULL, `description` TEXT NOT NULL, `startAt` INTEGER NOT NULL, `endAt` INTEGER, `createdAt` INTEGER NOT NULL)")
                db.execSQL("CREATE TABLE IF NOT EXISTS `memories` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `userId` TEXT NOT NULL, `content` TEXT NOT NULL, `category` TEXT NOT NULL, `createdAt` INTEGER NOT NULL)")

                // Rebuild instead of RENAME COLUMN so migration works with the older SQLite
                // versions shipped on Android 7-9. Existing rows and primary keys are retained.
                db.execSQL("CREATE TABLE IF NOT EXISTS `chat_logs_new` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `userId` TEXT NOT NULL, `conversationId` TEXT NOT NULL, `role` TEXT NOT NULL, `content` TEXT NOT NULL, `timestamp` INTEGER NOT NULL)")
                db.execSQL("INSERT INTO `chat_logs_new` (`id`, `userId`, `conversationId`, `role`, `content`, `timestamp`) SELECT `id`, `userId`, `sessionId`, CASE WHEN LOWER(`role`) IN ('model', 'assistant') THEN 'ASSISTANT' ELSE 'USER' END, `content`, `timestamp` FROM `chat_logs`")
                db.execSQL("DROP TABLE `chat_logs`")
                db.execSQL("ALTER TABLE `chat_logs_new` RENAME TO `chat_logs`")
            }
        }
    }
}
