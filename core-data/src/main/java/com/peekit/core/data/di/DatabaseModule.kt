package com.peekit.core.data.di

import android.content.Context
import androidx.room.Room
import com.peekit.core.data.db.IndexJobDao
import com.peekit.core.data.db.MediaDao
import com.peekit.core.data.db.PeekitDatabase
import com.peekit.core.data.db.RecentSearchDao
import com.peekit.core.data.db.SavedLinkDao
import com.peekit.core.data.db.ScreenTextDao
import com.peekit.core.data.db.SpeechSegmentDao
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
    fun provideDatabase(@ApplicationContext context: Context): PeekitDatabase =
        Room.databaseBuilder(
            context,
            PeekitDatabase::class.java,
            PeekitDatabase.DATABASE_NAME,
        )
            // Never silently wipe user's index on upgrade; real migrations must be registered here.
            .build()

    @Provides fun provideMediaDao(db: PeekitDatabase): MediaDao = db.mediaDao()
    @Provides fun provideIndexJobDao(db: PeekitDatabase): IndexJobDao = db.indexJobDao()
    @Provides fun provideSpeechSegmentDao(db: PeekitDatabase): SpeechSegmentDao = db.speechSegmentDao()
    @Provides fun provideScreenTextDao(db: PeekitDatabase): ScreenTextDao = db.screenTextDao()
    @Provides fun provideSavedLinkDao(db: PeekitDatabase): SavedLinkDao = db.savedLinkDao()
    @Provides fun provideRecentSearchDao(db: PeekitDatabase): RecentSearchDao = db.recentSearchDao()
}
