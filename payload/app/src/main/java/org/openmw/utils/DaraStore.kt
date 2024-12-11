package org.openmw.utils

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "game_files_prefs")

object GameFilesPreferences {
    val GAME_FILES_URI_KEY = stringPreferencesKey("game_files_uri")
    val UI_HIDDEN_STATE_KEY = stringPreferencesKey("ui_hidden_state")
    val MATCH_ICON_COLOR_KEY = stringPreferencesKey("match_icon_color")
    val RESOLUTION_X_KEY = intPreferencesKey("resolution_x")
    val RESOLUTION_Y_KEY = intPreferencesKey("resolution_y")
    val ICON_GLOW_KEY = booleanPreferencesKey("icon_glow")

    fun getGameFilesUri(context: Context): String? {
        val dataStoreKey = GAME_FILES_URI_KEY
        val dataStore = context.dataStore
        return runBlocking {
            val preferences = dataStore.data.first()
            preferences[dataStoreKey]
        }
    }

    fun getAbsolutePathFromUri(context: Context, uri: Uri): String? {
        val documentFile = DocumentFile.fromTreeUri(context, uri)
        val path = documentFile?.uri?.path?.replace("/tree/primary:", "/storage/emulated/0/")
        return path?.substringBeforeLast("/document")
    }

    suspend fun storeGameFilesPath(context: Context, path: String) {
        context.dataStore.edit { preferences ->
            preferences[GAME_FILES_URI_KEY] = path
        }
    }

    suspend fun saveResolutionX(context: Context, resolutionX: Int) {
        context.dataStore.edit { preferences ->
            preferences[RESOLUTION_X_KEY] = resolutionX
        }
    }

    suspend fun loadResolutionX(context: Context): Int {
        val preferences = context.dataStore.data.first()
        return preferences[RESOLUTION_X_KEY] ?: 0
    }

    suspend fun saveResolutionY(context: Context, resolutionY: Int) {
        context.dataStore.edit { preferences ->
            preferences[RESOLUTION_Y_KEY] = resolutionY
        }
    }

    suspend fun loadResolutionY(context: Context): Int {
        val preferences = context.dataStore.data.first()
        return preferences[RESOLUTION_Y_KEY] ?: 0
    }

    suspend fun saveUIState(context: Context, isHidden: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[UI_HIDDEN_STATE_KEY] = isHidden.toString()
        }
    }

    suspend fun loadUIState(context: Context): Boolean {
        val preferences = context.dataStore.data.first()
        return preferences[UI_HIDDEN_STATE_KEY]?.toBoolean() ?: false
    }

    suspend fun saveMatchIconColorState(context: Context, isEnabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[MATCH_ICON_COLOR_KEY] = isEnabled.toString()
        }
    }

    suspend fun loadMatchIconColorState(context: Context): Boolean {
        val preferences = context.dataStore.data.first()
        return preferences[MATCH_ICON_COLOR_KEY]?.toBoolean() ?: false
    }

    suspend fun getAllPreferences(context: Context): Map<String, String> {
        val preferences = context.dataStore.data.first()
        return preferences.asMap().mapKeys { it.key.name }.mapValues { it.value.toString() }
    }

    suspend fun saveIconGlow(context: Context, iconGlow: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[ICON_GLOW_KEY] = iconGlow
            Log.d("DataStore", "Saved iconGlow: $iconGlow")
        }
    }

    suspend fun loadIconGlow(context: Context): Boolean {
        val preferences = context.dataStore.data.first()
        val iconGlow = preferences[ICON_GLOW_KEY] ?: false
        Log.d("DataStore", "Loaded iconGlow: $iconGlow")
        return iconGlow
    }
}
