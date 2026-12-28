package com.peekit.core.data.prefs

import android.app.ActivityManager
import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.peekit.core.data.model.SpeechModelOption
import com.peekit.core.data.scope.ProcessingSpeed
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.peekitDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "peekit_settings"
)

data class UserSettings(
    val onboardingComplete: Boolean = false,
    val selectedFolders: Set<String> = emptySet(),
    val chargeOnlyVideos: Boolean = true,
    val autoIndexingEnabled: Boolean = true,
    val preferredLanguage: String = "auto",
    val speechModel: SpeechModelOption = SpeechModelOption.BASE,
    /** False: only the latest photos and videos. True: everything in the chosen folders. */
    val includeEverything: Boolean = false,
    val currentEngineVersion: Int = 1,
    val stalledWorkerNoticeDismissed: Boolean = false,
)

@Singleton
class UserPreferencesRepository @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private object Keys {
        val ONBOARDING_COMPLETE = booleanPreferencesKey("onboarding_complete")
        val SELECTED_FOLDERS = stringSetPreferencesKey("selected_folders")
        val CHARGE_ONLY = booleanPreferencesKey("charge_only_videos")
        val AUTO_INDEXING = booleanPreferencesKey("auto_indexing_enabled")
        val PREFERRED_LANGUAGE = stringPreferencesKey("preferred_language")
        val SPEECH_MODEL = stringPreferencesKey("speech_model")
        val INCLUDE_EVERYTHING = booleanPreferencesKey("include_everything")
        val PHOTO_MS = floatPreferencesKey("speed_photo_ms")
        val VIDEO_RATIO = floatPreferencesKey("speed_video_ratio")
        val ENGINE_VERSION = intPreferencesKey("engine_version")
        val STALLED_DISMISSED = booleanPreferencesKey("stalled_notice_dismissed")
    }

    private val defaultModelForDevice: SpeechModelOption = run {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mem = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        if (am.isLowRamDevice || mem.totalMem <= 4L * 1024L * 1024L * 1024L) {
            SpeechModelOption.TINY
        } else {
            SpeechModelOption.BASE
        }
    }

    val settingsFlow: Flow<UserSettings> = context.peekitDataStore.data.map { prefs ->
        val modelName = prefs[Keys.SPEECH_MODEL]
        val model = SpeechModelOption.entries.firstOrNull { it.name == modelName }
            ?: defaultModelForDevice
        UserSettings(
            onboardingComplete = prefs[Keys.ONBOARDING_COMPLETE] ?: false,
            selectedFolders = prefs[Keys.SELECTED_FOLDERS] ?: emptySet(),
            chargeOnlyVideos = prefs[Keys.CHARGE_ONLY] ?: true,
            autoIndexingEnabled = prefs[Keys.AUTO_INDEXING] ?: true,
            preferredLanguage = prefs[Keys.PREFERRED_LANGUAGE] ?: "auto",
            speechModel = model,
            includeEverything = prefs[Keys.INCLUDE_EVERYTHING] ?: false,
            currentEngineVersion = prefs[Keys.ENGINE_VERSION] ?: 1,
            stalledWorkerNoticeDismissed = prefs[Keys.STALLED_DISMISSED] ?: false,
        )
    }.distinctUntilChanged()

    /** Kept apart from [settingsFlow], so a new measurement does not redraw every screen. */
    val speedFlow: Flow<ProcessingSpeed> = context.peekitDataStore.data.map { prefs ->
        ProcessingSpeed(photoMs = prefs[Keys.PHOTO_MS], videoRatio = prefs[Keys.VIDEO_RATIO])
    }.distinctUntilChanged()

    /** Blends a new measurement into what is already known about this phone. */
    suspend fun recordSpeed(photoMs: Float?, videoRatio: Float?) {
        if (photoMs == null && videoRatio == null) return
        context.peekitDataStore.edit { prefs ->
            photoMs?.let { new -> prefs[Keys.PHOTO_MS] = prefs[Keys.PHOTO_MS]?.let { it * 0.6f + new * 0.4f } ?: new }
            videoRatio?.let { new -> prefs[Keys.VIDEO_RATIO] = prefs[Keys.VIDEO_RATIO]?.let { it * 0.6f + new * 0.4f } ?: new }
        }
    }

    suspend fun completeOnboarding(selectedFolders: Set<String>, chargeOnlyVideos: Boolean) {
        context.peekitDataStore.edit { prefs ->
            prefs[Keys.ONBOARDING_COMPLETE] = true
            prefs[Keys.SELECTED_FOLDERS] = selectedFolders
            prefs[Keys.CHARGE_ONLY] = chargeOnlyVideos
        }
    }

    suspend fun setSelectedFolders(folders: Set<String>) {
        context.peekitDataStore.edit { it[Keys.SELECTED_FOLDERS] = folders }
    }

    suspend fun setChargeOnlyVideos(enabled: Boolean) {
        context.peekitDataStore.edit { it[Keys.CHARGE_ONLY] = enabled }
    }

    suspend fun setAutoIndexingEnabled(enabled: Boolean) {
        context.peekitDataStore.edit { it[Keys.AUTO_INDEXING] = enabled }
    }

    suspend fun setPreferredLanguage(languageCode: String) {
        context.peekitDataStore.edit { it[Keys.PREFERRED_LANGUAGE] = languageCode }
    }

    suspend fun setSpeechModel(model: SpeechModelOption) {
        context.peekitDataStore.edit { it[Keys.SPEECH_MODEL] = model.name }
    }

    suspend fun setIncludeEverything(everything: Boolean) {
        context.peekitDataStore.edit { it[Keys.INCLUDE_EVERYTHING] = everything }
    }
}
