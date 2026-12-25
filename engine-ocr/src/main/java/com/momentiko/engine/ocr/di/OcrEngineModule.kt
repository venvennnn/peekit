package com.momentiko.engine.ocr.di

import com.momentiko.engine.ocr.MlKitTextEngine
import com.momentiko.engine.ocr.TextEngine
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class OcrEngineModule {
    @Binds
    @Singleton
    abstract fun bindTextEngine(impl: MlKitTextEngine): TextEngine
}
