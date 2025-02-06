@file:OptIn(DelicateCoroutinesApi::class)

package org.openmw

import android.annotation.SuppressLint
import android.app.Activity
import android.app.LauncherActivity
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.system.ErrnoException
import android.system.Os
import android.util.Log
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.widget.FrameLayout
import androidx.activity.enableEdgeToEdge
import androidx.annotation.RequiresApi
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.layout.PinnableContainer
import androidx.compose.ui.platform.ComposeView
import androidx.datastore.preferences.core.emptyPreferences
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.InternalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.libsdl.app.SDLActivity
import org.openmw.navigation.NavmeshScreen
import org.openmw.ui.controls.Mouse
import org.openmw.ui.controls.MouseIcon
import org.openmw.ui.controls.ResizableDraggableButton
import org.openmw.ui.controls.ResizableDraggableRightThumbstick
import org.openmw.ui.controls.ResizableDraggableThumbstick
import org.openmw.ui.controls.UIStateManager
import org.openmw.ui.controls.UIStateManager.configureControls
import org.openmw.ui.controls.UIStateManager.editMode
import org.openmw.ui.controls.UIStateManager.enableRightThumb
import org.openmw.ui.controls.UIStateManager.gridAlpha
import org.openmw.ui.controls.UIStateManager.gridVisible
import org.openmw.ui.controls.UIStateManager.isAppLoggingEnabled
import org.openmw.ui.controls.UIStateManager.isCursorEnabled
import org.openmw.ui.controls.UIStateManager.isCursorVisable
import org.openmw.ui.controls.UIStateManager.launchedActivity
import org.openmw.ui.controls.UIStateManager.offsetXFlow
import org.openmw.ui.controls.UIStateManager.offsetYFlow
import org.openmw.ui.controls.UIStateManager.tempIsUIHidden
import org.openmw.ui.overlay.GridOverlay
import org.openmw.ui.overlay.OverlayUI
import org.openmw.utils.BouncingBackground
import org.openmw.utils.GameFilesPreferences
import org.openmw.utils.GameFilesPreferences.getCustomGLDriverPath
import org.openmw.utils.LogRepository
import org.openmw.utils.LogsBox
import org.openmw.utils.dataStore
import org.openmw.utils.enableLogcat
import org.openmw.utils.startMouseStateChecker
import kotlin.math.roundToInt

@InternalCoroutinesApi
class EngineActivity : SDLActivity() {
    private lateinit var sdlView: View

    init {
        setEnvironmentVariables(this@EngineActivity)
    }

    @SuppressLint("UnsafeDynamicallyLoadedCode")
    override fun getLibraries(): Array<String> {
        val customGlDriverPath = getCustomGlDriverPathSync(this)
        val jniLibsArray = if (UIStateManager.tempCodeGroup == "OpenMW") {
            arrayOf("GL", "SDL2", "c++_shared", "openal", "openmw")
        } else if (UIStateManager.tempCodeGroup == "UQM") {
            arrayOf("GL", "SDL2", "SDL2_image", "c++_shared", "openal", "uqm")
        } else {
            emptyArray()  // or provide a default set of libraries
        }

        if (customGlDriverPath != null) {
            System.load(customGlDriverPath)
        } else {
            System.loadLibrary("GL")
        }
        return jniLibsArray
    }

    override fun getMainSharedObject(): String {
        return when (UIStateManager.tempCodeGroup) {
            "OpenMW" -> OPENMW_MAIN_LIB
            "UQM" -> UQM_MAIN_LIB
            else -> ""  // or provide a default main shared object
        }
    }

    @RequiresApi(Build.VERSION_CODES.O)
    @SuppressLint("ClickableViewAccessibility")
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        launchedActivity = true

        setContentView(R.layout.engine_activity)

        if (!configureControls) {
            sdlView = getContentView()
        } else if (configureControls) {
            sdlView = View(this).apply {
                layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
            }
        }

        hideSystemBars(this)

        // Add SDL view programmatically
        val sdlContainer = findViewById<FrameLayout>(R.id.sdl_container)
        (sdlView.parent as? ViewGroup)?.removeView(sdlView)
        sdlContainer.addView(sdlView) // Add SDL view to the sdl_container

        if (UIStateManager.tempCodeGroup == "OpenMW") {
            getPathToJni(filesDir.parent!!, Constants.USER_FILE_STORAGE)
        }

        if (UIStateManager.isLogcatEnabled) {
            enableLogcat()
        }

        // Setup Compose overlay for buttons
        val composeViewUI = findViewById<ComposeView>(R.id.compose_overlayUI)
        (composeViewUI.parent as? ViewGroup)?.removeView(composeViewUI)
        sdlContainer.addView(composeViewUI)

        // Adding a Global Layout Listener to get container dimensions
        sdlContainer.viewTreeObserver.addOnGlobalLayoutListener(object : ViewTreeObserver.OnGlobalLayoutListener {
            override fun onGlobalLayout() {
                val containerWidth = sdlContainer.width.toFloat()
                val containerHeight = sdlContainer.height.toFloat()

                // Load button states into UIStateManager with container dimensions
                UIStateManager.loadButtonState(this@EngineActivity, containerWidth, containerHeight)

        if (!UIStateManager.useNavmesh) {

            // Adds Overlay menu for buttons and edit mode
            composeViewUI.setContent {

                startMouseStateChecker()

                AutoMouseModeComposable(context = this@EngineActivity)
                val snapX = remember { mutableStateOf<Float?>(null) }
                val snapY = remember { mutableStateOf<Float?>(null) }

                if (configureControls) {
                    BouncingBackground()
                    /*

                    val folderPath = "${Constants.USER_FILE_STORAGE}/resources/vfs/mygui/"
                    val layoutFiles = remember { getLayoutFiles(folderPath) }
                    var selectedWidgets by remember { mutableStateOf(emptyList<Widget>()) }

                    Column {
                        LayoutFileDropdown(
                            files = layoutFiles,
                            onFileSelected = { file ->
                                selectedWidgets = parseLayout(file.inputStream())
                            }
                        )
                        DisplayWidgetsFromLayout(selectedWidgets)
                    }

                     */

                }

                if (editMode && gridVisible.value) {
                    GridOverlay(
                        gridSize = UIStateManager.gridSize.intValue,
                        snapX = snapX.value,
                        snapY = snapY.value,
                        alpha = gridAlpha.floatValue
                    )
                }

                if (isAppLoggingEnabled){
                    LogsBox(LogRepository.logs)
                }

                if (isCursorEnabled) {
                    Mouse(
                        context = this@EngineActivity,
                        sdlView = sdlView
                    )
                }

                OverlayUI(
                    context = this@EngineActivity,
                    onKeyEvent = { keyCode -> handleKeyEvent(keyCode) }
                )

                Buttons(context = this@EngineActivity, containerWidth = containerWidth, containerHeight = containerHeight, sdlView = sdlView)

                if (enableRightThumb) {
                    ResizableDraggableRightThumbstick(
                        context = this@EngineActivity,
                        containerWidth = containerWidth,
                        containerHeight = containerHeight
                    )
                }

                if (isCursorVisable) {
                    MouseIcon()
                }
            }

            val composeViewLeftThumb = findViewById<ComposeView>(R.id.compose_leftThumb)
            (composeViewLeftThumb.parent as? ViewGroup)?.removeView(composeViewLeftThumb)

            initializeOffsetsFromStateFlow()

            composeViewLeftThumb.setContent {
                ResizableDraggableThumbstick(
                    context = this@EngineActivity,
                    containerWidth = containerWidth,
                    containerHeight = containerHeight
                )
            }

            sdlContainer.addView(composeViewLeftThumb)
            updateComposeViewPosition(composeViewLeftThumb)
        } else if (UIStateManager.useNavmesh) {
            composeViewUI.setContent {
                BouncingBackground()
                NavmeshScreen(onComplete = { navigateToLauncher() })
            }
        }
                // Remove the Global Layout Listener to prevent multiple calls
                sdlContainer.viewTreeObserver.removeOnGlobalLayoutListener(this)
            }
        })
    }

    private fun getCustomGlDriverPathSync(context: Context): String? {
        var customGlDriverPath: String? = null
        runBlocking {
            customGlDriverPath = getCustomGLDriverPath(context).first()
        }
        return customGlDriverPath
    }

    private fun navigateToLauncher() {
        val intent = Intent(this, LauncherActivity::class.java)
        startActivity(intent)
        finish()
    }

    private fun initializeOffsetsFromStateFlow() {
        lifecycleScope.launch {
            val buttonStates = UIStateManager.buttonStates.value
            buttonStates[99]?.let { state ->
                offsetXFlow.value = state.offsetX
                offsetYFlow.value = state.offsetY
            }
        }
    }

    private fun updateComposeViewPosition(composeViewLeftThumb: ComposeView) {
        lifecycleScope.launch {
            launch {
                offsetXFlow.collect { offsetX ->
                    val params = composeViewLeftThumb.layoutParams as FrameLayout.LayoutParams
                    params.leftMargin = offsetX.roundToInt()
                    composeViewLeftThumb.layoutParams = params
                }
            }
            launch {
                offsetYFlow.collect { offsetY ->
                    val params = composeViewLeftThumb.layoutParams as FrameLayout.LayoutParams
                    params.topMargin = offsetY.roundToInt()
                    composeViewLeftThumb.layoutParams = params
                }
            }
        }
    }

    private suspend fun getCommandLine(context: Context): String {
        return GameFilesPreferences.getCommandLine(context).first() ?: ""
    }

    private fun setEnvironmentVariables(context: Context) {
        if (UIStateManager.tempCodeGroup == "OpenMW") {
            try {
                Os.setenv("OSG_TEXT_SHADER_TECHNIQUE", "ALL", true)
            } catch (e: ErrnoException) {
                Log.e("OpenMW", "Failed setting environment variables.")
                e.printStackTrace()
            }

            Os.setenv("OSG_VERTEX_BUFFER_HINT", "VBO", true)
            Os.setenv("OPENMW_USER_FILE_STORAGE", Constants.USER_FILE_STORAGE + "/", true)

            CoroutineScope(Dispatchers.IO).launch {
                val commandLine: String = getCommandLine(context).toString()
                withContext(Dispatchers.Main) {
                    if (commandLine.isNotEmpty()) {
                        val envs: List<String> = commandLine.split(" ", "\n")
                        var i = 0

                        repeat(envs.count())
                        {
                            val env: List<String> = envs[i].split("=")
                            if (env.count() == 2) Os.setenv(env[0], env[1], true)
                            i = i + 1
                        }
                    }
                }

                GameFilesPreferences.readAvoid16Bits(context).collect { avoid16bits ->
                    if (avoid16bits) {
                        Os.setenv("LIBGL_AVOID16BITS", "1", true)
                    } else {
                        Os.setenv("LIBGL_AVOID16BITS", "0", true)
                    }
                }
                // Set LIBGL_SHRINK based on preference
                GameFilesPreferences.readTextureShrinkingOption(context)
                    .collect { textureShrinkingOption ->
                        when (textureShrinkingOption) {
                            "low" -> Os.setenv("LIBGL_SHRINK", "2", true)
                            "medium" -> Os.setenv("LIBGL_SHRINK", "7", true)
                            "high" -> Os.setenv("LIBGL_SHRINK", "6", true)
                            else -> Os.setenv("LIBGL_SHRINK", "0", true) // Default value
                        }
                    }
            }

            try {
                Os.setenv("OPENMW_GLES_VERSION", "2", true)
                Os.setenv("LIBGL_ES", "2", true)
            } catch (e: ErrnoException) {
                Log.e("OpenMW", "Failed setting environment variables.")
                e.printStackTrace()
            }
        }

        Log.d("EngineActivity", "Environment variables set")
    }
    private external fun getPathToJni(path_global: String, path_user: String)

    private fun handleKeyEvent(keyCode: Int) {
        val keyEventDown = KeyEvent(KeyEvent.ACTION_DOWN, keyCode)
        val keyEventUp = KeyEvent(KeyEvent.ACTION_UP, keyCode)
        dispatchKeyEvent(keyEventDown)
        dispatchKeyEvent(keyEventUp)
        Log.d(TAG, "Sent key event: $keyCode")
    }

    companion object {
        private const val TAG = "OpenMW-Launcher"

        var resolutionX = 0
        var resolutionY = 0
    }

    override fun getArguments(): Array<String> {
        val commandLineArgs = runBlocking {
            GameFilesPreferences.getCommandLine(this@EngineActivity).first() ?: ""
        }

        if (commandLineArgs.isNullOrEmpty() || !commandLineArgs.contains("-")) {
            return super.getArguments()
        }

        return try {
            val args = arrayListOf<String>()
            commandLineArgs.split(" ".toRegex()).forEach {
                if (it.isNotEmpty()) {
                    args.add(it)
                }
            }
            args.toTypedArray()
        } catch (e: Exception) {
            super.getArguments()
        }
    }
}

@Composable
fun AutoMouseModeComposable(context: Context) {
    var autoMouseMode by remember { mutableStateOf("None") }
    val coroutineScope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        coroutineScope.launch {
            try {
                GameFilesPreferences.loadAutoMouseMode(context).collect { option ->
                    autoMouseMode = option ?: "None"
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    when (autoMouseMode) {
        "None" -> {
            if (isCursorVisable) {
                isCursorEnabled = false
                tempIsUIHidden = true
            }
        }

        "Automatic Mouse Mode" -> {
            if (isCursorVisable) {
                isCursorEnabled = true
                tempIsUIHidden = true
            } else {
                isCursorEnabled = false
                tempIsUIHidden = false
            }
        }

        "Hybrid" -> {
            isCursorEnabled = true
            tempIsUIHidden = false
        }

        else -> {
            isCursorEnabled = false
            tempIsUIHidden = false
        }
    }

}

@Composable
fun Buttons(context: Context, containerWidth: Float, containerHeight: Float, sdlView: View) {
    val buttonStates by UIStateManager.buttonStates.collectAsState()
    buttonStates.values
        .filter { it.id !in listOf(99, 98) }
        .forEach { button ->
            ResizableDraggableButton(
                context = context,
                id = button.id,
                keyCode = button.keyCode,
                containerWidth = containerWidth,
                containerHeight = containerHeight,
                sdlView = sdlView,
                onDelete = {
                    UIStateManager.removeButtonState(button.id, context, containerWidth, containerHeight)
                }
            )
        }
}

fun hideSystemBars(activity: Activity) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        activity.window.insetsController?.let {
            it.hide(WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars())
            it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    } else {
        @Suppress("DEPRECATION")
        activity.window.decorView.systemUiVisibility = (
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                        or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        or View.SYSTEM_UI_FLAG_FULLSCREEN
                        or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                        or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        or View.SYSTEM_UI_FLAG_LAYOUT_STABLE)
    }
}
