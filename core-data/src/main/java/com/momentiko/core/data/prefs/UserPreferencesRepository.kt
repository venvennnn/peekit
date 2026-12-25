package com.momentiko.core.data.prefs

import android.app.ActivityManager
import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.momentiko.core.data.model.SpeechModelOption
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.momentikoDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "momentiko_settings"
)

data class UserSettings(
    val onboardingComplete: Boolean = false,
    val selectedFolders: Set<String> = emptySet(),
    val chargeOnlyVideos: Boolean = false,
    val autoIndexingEnabled: Boolean = true,
    val preferredLanguage: String = "auto",
    val speechModel: SpeechModelOption = SpeechModelOption.TINY,
    val isUnlockedOffline: Boolean = false,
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
        val UNLOCKED_OFFLINE = booleanPreferencesKey("unlocked_offline")
        val ENGINE_VERSION = intPreferencesKey("engine_version")
        val STALLED_DISMISSED = booleanPreferencesKey("stalled_notice_dismissed")
    }

    private val defaultModelForDevice: SpeechModelOption = SpeechModelOption.TINY

    val settingsFlow: Flow<UserSettings> = context.momentikoDataStore.data.map { prefs ->
        val modelName = prefs[Keys.SPEECH_MODEL]
        val model = SpeechModelOption.entries.firstOrNull { it.name == modelName }
            ?: defaultModelForDevice
        UserSettings(
            onboardingComplete = prefs[Keys.ONBOARDING_COMPLETE] ?: false,
            selectedFolders = prefs[Keys.SELECTED_FOLDERS] ?: emptySet(),
            chargeOnlyVideos = false,
            autoIndexingEnabled = prefs[Keys.AUTO_INDEXING] ?: true,
            preferredLanguage = prefs[Keys.PREFERRED_LANGUAGE] ?: "auto",
            speechModel = model,
            isUnlockedOffline = prefs[Keys.UNLOCKED_OFFLINE] ?: false,
            currentEngineVersion = prefs[Keys.ENGINE_VERSION] ?: 1,
            stalledWorkerNoticeDismissed = prefs[Keys.STALLED_DISMISSED] ?: false,
        )
    }

    suspend fun completeOnboarding(selectedFolders: Set<String>, chargeOnlyVideos: Boolean) {
        context.momentikoDataStore.edit { prefs ->
            prefs[Keys.ONBOARDING_COMPLETE] = true
            prefs[Keys.SELECTED_FOLDERS] = selectedFolders
            prefs[Keys.CHARGE_ONLY] = chargeOnlyVideos
        }
    }

    suspend fun setSelectedFolders(folders: Set<String>) {
        context.momentikoDataStore.edit { it[Keys.SELECTED_FOLDERS] = folders }
    }

    suspend fun setChargeOnlyVideos(enabled: Boolean) {
        context.momentikoDataStore.edit { it[Keys.CHARGE_ONLY] = enabled }
    }

    suspend fun setAutoIndexingEnabled(enabled: Boolean) {
        context.momentikoDataStore.edit { it[Keys.AUTO_INDEXING] = enabled }
    }

    suspend fun setPreferredLanguage(languageCode: String) {
        context.momentikoDataStore.edit { it[Keys.PREFERRED_LANGUAGE] = languageCode }
    }

    suspend fun setSpeechModel(model: SpeechModelOption) {
        context.momentikoDataStore.edit { it[Keys.SPEECH_MODEL] = model.name }
    }

    suspend fun setUnlockedOffline(unlocked: Boolean) {
        context.momentikoDataStore.edit { it[Keys.UNLOCKED_OFFLINE] = unlocked }
    }
}
