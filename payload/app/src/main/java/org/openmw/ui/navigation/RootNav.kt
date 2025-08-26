package org.openmw.ui.navigation

import android.util.Log
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import kotlinx.coroutines.launch
import org.openmw.R
import org.openmw.modDownloader.NexusInfo
import org.openmw.modDownloader.WebViewScreen
import org.openmw.ui.MainScreen
import org.openmw.ui.view.BackgroundAnimation
import org.openmw.ui.view.ProgressDialog
import org.openmw.utils.stringRes
import kotlin.text.compareTo

enum class RootDesc(
    val route: String
) {
    Main("main_screen"),
}

val LocalRootNav = staticCompositionLocalOf<NavHostController> {
    error("LocalRootNav Not Provide")
}

@Composable
fun RootNav() {
    val navController = rememberNavController()
    CompositionLocalProvider(
        LocalRootNav provides navController,
    ) {
        RootNavHost(navController)
    }
}

@Composable
fun RootNavHost(
    rootNavController: NavHostController,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val webViewTabs by NexusInfo.webViewTabsFlow.collectAsState(initial = emptyList())
    var currentTabIndex by rememberSaveable { mutableIntStateOf(0) }
    var showInitingDialog by rememberSaveable { mutableStateOf(false) }
    Log.d("MainActivity", "Current webViewUrls: $webViewTabs, currentTabIndex: $currentTabIndex")
    LaunchedEffect(webViewTabs) {
        if (webViewTabs.isEmpty()) {
            currentTabIndex = 0
        } else if (currentTabIndex >= webViewTabs.size) {
            currentTabIndex = webViewTabs.size - 1
        }
        Log.d("MainActivity", "Updated currentTabIndex: $currentTabIndex, tabs size: ${webViewTabs.size}")
    }
    if (showInitingDialog) {
        ProgressDialog(
            text = stringRes(R.string.loading)
        )
    }
    NavHost(
        navController = rootNavController,
        startDestination = RootDesc.Main.route,
        modifier = modifier,
        enterTransition = {
            slideInHorizontally(initialOffsetX = { it }) + fadeIn()
        },
        exitTransition = {
            slideOutHorizontally(targetOffsetX = { -it }) + fadeOut()
        },
        popEnterTransition = {
            slideInHorizontally(initialOffsetX = { -it }) + fadeIn()
        },
        popExitTransition = {
            slideOutHorizontally(targetOffsetX = { it }) + fadeOut()
        }
    ) {
        composable(route = RootDesc.Main.route) {
            BackgroundAnimation()
            MainScreen()
            if (
                webViewTabs.isNotEmpty() &&
                currentTabIndex in webViewTabs.indices &&
                webViewTabs[currentTabIndex].url.isNotBlank()
            ) {
                Log.d("MainActivity", "Showing WebViewScreen with URL: ${webViewTabs[currentTabIndex].url}")
                WebViewScreen(
                    tabs = webViewTabs,
                    currentTabIndex = currentTabIndex,
                    onTabChange = { index -> currentTabIndex = index },
                    onCloseTab = { tabId ->
                        scope.launch {
                            NexusInfo.closeWebViewTab(tabId)
                        }
                    }
                )
            }
        }
        // other screens
        // ...
    }
}
