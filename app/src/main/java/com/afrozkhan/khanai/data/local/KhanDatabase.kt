package com.afrozkhan.khanai.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        ChatSessionEntity::class,
        ChatMessageEntity::class,
        LocalModelEntity::class,
        DocumentEntity::class,
        DocumentChunkEntity::class,
        ImageModelEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class KhanDatabase : RoomDatabase() {
    abstract fun chatDao(): ChatDao
    abstract fun modelDao(): ModelDao
    abstract fun documentDao(): DocumentDao
    abstract fun imageModelDao(): ImageModelDao

    companion object {
        fun build(context: Context): KhanDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                KhanDatabase::class.java,
                "khan_ai_local.db"
            ).fallbackToDestructiveMigration().build()
    }
}
