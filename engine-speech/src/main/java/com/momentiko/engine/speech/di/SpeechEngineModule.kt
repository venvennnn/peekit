package com.momentiko.engine.speech.di

import com.momentiko.engine.speech.SpeechEngine
import com.momentiko.engine.speech.WhisperSpeechEngine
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
