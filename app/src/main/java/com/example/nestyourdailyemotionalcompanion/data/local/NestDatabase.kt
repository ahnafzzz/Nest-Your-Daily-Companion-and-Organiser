package com.example.nestyourdailyemotionalcompanion.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import com.example.nestyourdailyemotionalcompanion.data.local.dao.WellnessDao
import com.example.nestyourdailyemotionalcompanion.data.local.entity.ChatLog
import com.example.nestyourdailyemotionalcompanion.data.local.entity.EmotionRecord
import com.example.nestyourdailyemotionalcompanion.data.local.entity.SurveyResponse

@Database(entities = [EmotionRecord::class, SurveyResponse::class, ChatLog::class], version = 4, exportSchema = false)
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
                ).addMigrations(MIGRATION_3_4).build()
                INSTANCE = instance
                instance
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE chat_logs ADD COLUMN sessionId TEXT NOT NULL DEFAULT ''")
            }
        }
    }
}
