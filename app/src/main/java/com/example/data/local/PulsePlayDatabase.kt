package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import com.example.data.model.LinkedFolderEntity
import com.example.data.model.MediaItemEntity
import com.example.data.model.MediaType
import com.example.data.model.PlaylistEntity
import com.example.data.model.PlaylistEntryEntity

class MediaTypeConverters {
    @TypeConverter
    fun fromMediaType(value: MediaType): String = value.name

    @TypeConverter
    fun toMediaType(value: String): MediaType =
        runCatching { MediaType.valueOf(value) }.getOrDefault(MediaType.AUDIO)
}

@Database(
    entities = [
        MediaItemEntity::class,
        LinkedFolderEntity::class,
        PlaylistEntity::class,
        PlaylistEntryEntity::class
    ],
    version = 1,
    exportSchema = false
)
@TypeConverters(MediaTypeConverters::class)
abstract class PulsePlayDatabase : RoomDatabase() {
    abstract fun mediaDao(): MediaDao

    companion object {
        @Volatile
        private var INSTANCE: PulsePlayDatabase? = null

        fun getInstance(context: Context): PulsePlayDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    PulsePlayDatabase::class.java,
                    "pulseplay_database"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
