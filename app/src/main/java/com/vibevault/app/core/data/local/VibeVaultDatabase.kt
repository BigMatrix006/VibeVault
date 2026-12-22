package com.vibevault.app.core.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        TrackEntity::class,
        TrackFtsEntity::class,
        PlaylistEntity::class,
        PlaylistTrackCrossRef::class,
        PlaybackHistoryEntity::class,
        QueueItemEntity::class
    ],
    version = 2,
    exportSchema = true
)
abstract class VibeVaultDatabase : RoomDatabase() {
    abstract fun dao(): VibeVaultDao

    companion object {
        fun build(context: Context): VibeVaultDatabase = Room.databaseBuilder(
            context.applicationContext,
            VibeVaultDatabase::class.java,
            "vibevault.db"
        )
            // Write-ahead logging: concurrent reads (search / library flows) never block behind writes.
            .setJournalMode(RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)
            .fallbackToDestructiveMigration()
            .build()
    }
}
