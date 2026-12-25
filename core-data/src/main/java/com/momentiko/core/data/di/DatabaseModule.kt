package com.momentiko.core.data.di

import android.content.Context
import androidx.room.Room
import com.momentiko.core.data.db.IndexJobDao
import com.momentiko.core.data.db.MediaDao
import com.momentiko.core.data.db.MomentikoDatabase
import com.momentiko.core.data.db.RecentSearchDao
import com.momentiko.core.data.db.SavedLinkDao
import com.momentiko.core.data.db.ScreenTextDao
import com.momentiko.core.data.db.SpeechSegmentDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): MomentikoDatabase =
        Room.databaseBuilder(
            context,
            MomentikoDatabase::class.java,
            MomentikoDatabase.DATABASE_NAME,
        )
            // Never silently wipe user's index on upgrade; real migrations must be registered here.
            .build()

    @Provides fun provideMediaDao(db: MomentikoDatabase): MediaDao = db.mediaDao()
    @Provides fun provideIndexJobDao(db: MomentikoDatabase): IndexJobDao = db.indexJobDao()
    @Provides fun provideSpeechSegmentDao(db: MomentikoDatabase): SpeechSegmentDao = db.speechSegmentDao()
    @Provides fun provideScreenTextDao(db: MomentikoDatabase): ScreenTextDao = db.screenTextDao()
    @Provides fun provideSavedLinkDao(db: MomentikoDatabase): SavedLinkDao = db.savedLinkDao()
    @Provides fun provideRecentSearchDao(db: MomentikoDatabase): RecentSearchDao = db.recentSearchDao()
}
