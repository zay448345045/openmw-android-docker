package org.openmw

import android.content.Context
import android.os.Build
import android.os.Bundle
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
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.launch
import org.openmw.ui.controls.UIStateManager
import org.openmw.ui.theme.OpenMWTheme
import org.openmw.utils.CaptureCrash
import org.openmw.utils.ModValue
import org.openmw.utils.PermissionHelper
import org.openmw.utils.getScreenWidthAndHeight
import org.openmw.utils.readModValues
import org.openmw.utils.updateResolutionInConfig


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
        val modValues = readModValues()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val (width, height) = getScreenWidthAndHeight(applicationContext)
            updateResolutionInConfig(width, height)
        }

        WindowCompat.setDecorFitsSystemWindows(window, false)
        // Hide the system bars
        WindowInsetsControllerCompat(window, window.decorView).let { controller ->
            controller.hide(WindowInsetsCompat.Type.systemBars())
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }

        lifecycleScope.launch {
            EngineActivity.initResolutions(this@MainActivity)
            UIStateManager.saveIconGlow(this@MainActivity)
            UIStateManager.loadIconGlow(this@MainActivity)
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
