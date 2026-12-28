package com.peekit.engine.ocr.di

import com.peekit.engine.ocr.MlKitTextEngine
import com.peekit.engine.ocr.TextEngine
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
