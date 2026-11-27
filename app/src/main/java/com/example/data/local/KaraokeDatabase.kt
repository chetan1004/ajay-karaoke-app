package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.example.data.model.RecordingEntity
import com.example.data.model.SongEntity

@Database(
    entities = [SongEntity::class, RecordingEntity::class],
    version = 1,
    exportSchema = false
)
abstract class KaraokeDatabase : RoomDatabase() {
    abstract fun karaokeDao(): KaraokeDao

    companion object {
        @Volatile
        private var instance: KaraokeDatabase? = null

        fun getInstance(context: Context): KaraokeDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    KaraokeDatabase::class.java,
                    "ajay_thelegend_studio.db"
                ).fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { instance = it }
            }
        }
    }
}
