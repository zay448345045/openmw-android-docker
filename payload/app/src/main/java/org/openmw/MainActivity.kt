package org.openmw

import android.content.Context
import android.os.Build
import android.os.Bundle
import android.os.Process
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
import androidx.lifecycle.lifecycleScope
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.openmw.EngineActivity.Companion.resolutionX
import org.openmw.EngineActivity.Companion.resolutionY
import org.openmw.ui.controls.UIStateManager
import org.openmw.ui.controls.UIStateManager.isAppLoggingEnabled
import org.openmw.ui.controls.UIStateManager.launchedActivity
import org.openmw.ui.theme.OpenMWTheme
import org.openmw.utils.CaptureCrash
import org.openmw.utils.GameFilesPreferences.readCodeGroup
import org.openmw.utils.LogRepository
import org.openmw.utils.LogsBox
import org.openmw.utils.ModValue
import org.openmw.utils.PermissionHelper
import org.openmw.utils.getScreenWidthAndHeight
import org.openmw.utils.initializePreferences
import org.openmw.utils.readAndSaveResolutionFromConfig
import org.openmw.utils.readModValues
import org.openmw.utils.updateResolutionInConfig

@ExperimentalMaterial3Api
class MainActivity : ComponentActivity() {
    private val scope = CoroutineScope(Dispatchers.Main)
    private val uiScope = CoroutineScope(Dispatchers.Main)

    @OptIn(DelicateCoroutinesApi::class)
    @ExperimentalFoundationApi
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        PermissionHelper.getManageExternalStoragePermission(this@MainActivity)
        PermissionHelper.getInternetPermission(this@MainActivity)
        Thread.setDefaultUncaughtExceptionHandler(CaptureCrash())
        val modValues = readModValues()

        scope.launch {
            initializePreferences(this@MainActivity)
        }

        if (!launchedActivity) {
            fetchResolution()
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val (width, height) = getScreenWidthAndHeight(applicationContext)
            updateResolutionInConfig(width, height)
        }

        // Set the activity to fullscreen
        WindowCompat.setDecorFitsSystemWindows(window, false)

        // Hide the system bars
        WindowInsetsControllerCompat(window, window.decorView).let { controller ->
            controller.hide(WindowInsetsCompat.Type.systemBars())
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }

        startObservingCodeGroup(this, uiScope)

        setContent {
            OpenMWTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    App(applicationContext, modValues)
                    if (isAppLoggingEnabled){
                        LogsBox(LogRepository.logs)
                    }
                }
            }
        }
    }

    private fun fetchResolution() {
        lifecycleScope.launch(Dispatchers.IO) {
            while (isActive) {
                readAndSaveResolutionFromConfig(this@MainActivity)
                val (width, height) = readAndSaveResolutionFromConfig(this@MainActivity)
                resolutionX = width
                resolutionY = height
                delay(1000) // Run the task every second (adjust as needed)
            }
        }
    }

    public override fun onDestroy() {
        finish()
        Process.killProcess(Process.myPid())
        super.onDestroy()
        uiScope.cancel()
    }
}

fun startObservingCodeGroup(context: Context, scope: CoroutineScope) {
    scope.launch {
        readCodeGroup(context).collect { codeGroup ->
            UIStateManager.tempCodeGroup = codeGroup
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

