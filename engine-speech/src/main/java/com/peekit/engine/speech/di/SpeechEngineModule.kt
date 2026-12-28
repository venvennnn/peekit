package com.peekit.engine.speech.di

import com.peekit.engine.speech.SpeechEngine
import com.peekit.engine.speech.WhisperSpeechEngine
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class SpeechEngineModule {
    @Binds
    @Singleton
    abstract fun bindSpeechEngine(impl: WhisperSpeechEngine): SpeechEngine
}
