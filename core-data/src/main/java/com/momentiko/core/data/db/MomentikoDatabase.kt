package com.momentiko.core.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

@Database(
    entities = [
        MediaItemEntity::class,
        IndexJobEntity::class,
        SpeechSegmentEntity::class,
        SpeechSegmentFts::class,
        ScreenTextEntity::class,
        ScreenTextFts::class,
        SavedLinkEntity::class,
        SavedLinkFts::class,
        RecentSearchEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
@TypeConverters(MomentikoConverters::class)
abstract class MomentikoDatabase : RoomDatabase() {
    abstract fun mediaDao(): MediaDao
    abstract fun indexJobDao(): IndexJobDao
    abstract fun speechSegmentDao(): SpeechSegmentDao
    abstract fun screenTextDao(): ScreenTextDao
    abstract fun savedLinkDao(): SavedLinkDao
    abstract fun recentSearchDao(): RecentSearchDao

    companion object {
        const val DATABASE_NAME = "momentiko_index.db"
    }
}
