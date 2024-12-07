package org.openmw

import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.lifecycle.lifecycleScope
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.openmw.EngineActivity
import org.openmw.ui.controls.UIStateManager
import org.openmw.ui.theme.OpenMWTheme
import org.openmw.utils.CaptureCrash
import org.openmw.utils.ModValue
import org.openmw.utils.PermissionHelper
import org.openmw.utils.getScreenWidthAndHeight
import org.openmw.utils.readModValues
import org.openmw.utils.updateResolutionInConfig
import java.io.FileOutputStream
import java.io.InputStream

val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "game_files_prefs")

object GameFilesPreferences {
    val GAME_FILES_URI_KEY = stringPreferencesKey("game_files_uri")
    val UI_HIDDEN_STATE_KEY = stringPreferencesKey("ui_hidden_state")
    val MATCH_ICON_COLOR_KEY = stringPreferencesKey("match_icon_color")
    val RESOLUTION_X_KEY = intPreferencesKey("resolution_x")
    val RESOLUTION_Y_KEY = intPreferencesKey("resolution_y")
    val ICON_GLOW_KEY = booleanPreferencesKey("icon_glow")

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

    suspend fun exportDataStore(context: Context, destinationUri: Uri) {
        val dataStoreFile = context.preferencesDataStoreFile("game_files_prefs")
        val inputStream: InputStream = dataStoreFile.inputStream()
        withContext(Dispatchers.IO) {
            context.contentResolver.openOutputStream(destinationUri)?.use { outputStream ->
                inputStream.copyTo(outputStream)
            }
        }
    }

    suspend fun importDataStore(context: Context, sourceUri: Uri) {
        val dataStoreFile = context.preferencesDataStoreFile("game_files_prefs")
        withContext(Dispatchers.IO) {
            context.contentResolver.openInputStream(sourceUri)?.use { inputStream ->
                FileOutputStream(dataStoreFile).use { outputStream ->
                    inputStream.copyTo(outputStream)
                }
            }
        }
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

@ExperimentalMaterial3Api
class MainActivity : ComponentActivity() {

    @OptIn(DelicateCoroutinesApi::class)
    @ExperimentalFoundationApi
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        PermissionHelper.getManageExternalStoragePermission(this@MainActivity)
        PermissionHelper.getInternetPermission(this@MainActivity)
        Thread.setDefaultUncaughtExceptionHandler(CaptureCrash())

        val (width, height) = getScreenWidthAndHeight(applicationContext)
        updateResolutionInConfig(width, height)
        val modValues = readModValues()

        lifecycleScope.launch {
            EngineActivity.initResolutions(this@MainActivity)
            UIStateManager.saveIconGlow(this@MainActivity)
            UIStateManager.loadIconGlow(this@MainActivity)
        }

        WindowCompat.setDecorFitsSystemWindows(window, false)
        // Hide the system bars
        WindowInsetsControllerCompat(window, window.decorView).let { controller ->
            controller.hide(WindowInsetsCompat.Type.systemBars())
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }

        setContent {
            OpenMWTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    App(applicationContext, modValues)
                }
            }
        }
    }
}

@DelicateCoroutinesApi
@ExperimentalFoundationApi
@ExperimentalMaterial3Api
@Composable
fun App(context: Context, modValues: List<ModValue>) {
    val navController = rememberNavController()
    NavHost(
        navController = navController,
        startDestination = Screen.Home.route
    ) {
        composable(Screen.Setting.route) {
            SettingScreen(context) {
                navController.navigate(Screen.Home.route)
            }
        }
        composable(Screen.Home.route) {
            HomeScreen(context, modValues) {
                navController.navigate(Screen.Setting.route)
            }
        }
    }
}

private object Route {
    const val SETTINGS = "setting"
    const val HOME = "home"
}

sealed class Screen(val route: String) {
    object Setting: Screen(Route.SETTINGS)
    object Home: Screen(Route.HOME)
}
