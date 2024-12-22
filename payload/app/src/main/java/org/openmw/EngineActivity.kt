package org.openmw

import android.annotation.SuppressLint
import android.app.LauncherActivity
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.system.ErrnoException
import android.system.Os
import android.util.Log
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.enableEdgeToEdge
import androidx.annotation.RequiresApi
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.ComposeView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.libsdl.app.SDLActivity
import org.openmw.navigation.NavmeshScreen
import org.openmw.ui.controls.Mouse
import org.openmw.ui.controls.ResizableDraggableButton
import org.openmw.ui.controls.ResizableDraggableRightThumbstick
import org.openmw.ui.controls.ResizableDraggableThumbstick
import org.openmw.ui.controls.ScaleView
import org.openmw.ui.controls.UIStateManager
import org.openmw.ui.controls.UIStateManager.autoMouseMode
import org.openmw.ui.controls.UIStateManager.configureControls
import org.openmw.ui.controls.UIStateManager.createdButtons
import org.openmw.ui.controls.UIStateManager.editMode
import org.openmw.ui.controls.UIStateManager.enableRightThumb
import org.openmw.ui.controls.UIStateManager.gridAlpha
import org.openmw.ui.controls.UIStateManager.gridVisible
import org.openmw.ui.controls.UIStateManager.isCursorEnabled
import org.openmw.ui.controls.UIStateManager.launchedActivity
import org.openmw.ui.overlay.GridOverlay
import org.openmw.ui.overlay.OverlayUI
import org.openmw.utils.BouncingBackground
import org.openmw.utils.GameFilesPreferences
import org.openmw.utils.GameFilesPreferences.getCustomGLDriverPath
import org.openmw.utils.enableLogcat
import org.openmw.utils.startMouseStateChecker
import kotlin.math.roundToInt

class EngineActivity : SDLActivity() {
    private lateinit var scaleView: ScaleView
    private lateinit var sdlView: View
    private var isScaled = false
    private val offsetX = mutableFloatStateOf(0f)
    private val offsetY = mutableFloatStateOf(0f)

    init {
        setEnvironmentVariables(this@EngineActivity)
    }

    @SuppressLint("UnsafeDynamicallyLoadedCode")
    override fun getLibraries(): Array<String> {
        val customGlDriverPath = getCustomGlDriverPathSync(this)
        val jniLibsArray = arrayOf("GL", "SDL2", "c++_shared", "openal", "openmw")
        // Dynamically load the custom GL driver if specified
        if (customGlDriverPath != null) {
            System.load(customGlDriverPath)
        } else {
            System.loadLibrary("GL")
        }
        return jniLibsArray
    }

    override fun getMainSharedObject(): String {
        return OPENMW_MAIN_LIB
    }

    @OptIn(ExperimentalComposeUiApi::class)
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

        // Set the activity to fullscreen
        WindowCompat.setDecorFitsSystemWindows(window, false)

        // Hide the system bars
        WindowInsetsControllerCompat(window, window.decorView).let { controller ->
            controller.hide(WindowInsetsCompat.Type.systemBars())
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }

        // Set sdlView in scaleView and scale it
        scaleView = findViewById(R.id.scaleView)
        scaleView.sdlView = sdlView
        scaleView.scaleSdlView(isScaled)

        // Ensure the correct initial state of the cursor
        setupInitialScaleState()

        if (autoMouseMode) {
            startMouseStateChecker()
        }

        // Clear previously created buttons and state
        //createdButtons.clear()
        //Log.d("ButtonState", "Initial createdButtons: $createdButtons")
        // Load button states into UIStateManager
        UIStateManager.loadButtonState(this)
        // Collect the latest state of buttonStates from UIStateManager
        val buttonStates = UIStateManager.buttonStates.value

        // Add other buttons to createdButtons
        createdButtons.addAll(
            buttonStates.values
                .filter { it.id !in listOf(99, 98) }
        )

        // Add SDL view programmatically
        val sdlContainer = findViewById<FrameLayout>(R.id.sdl_container)
        sdlContainer.addView(sdlView)
        (sdlView.parent as? ViewGroup)?.removeView(sdlView)
        sdlContainer.addView(sdlView) // Add SDL view to the sdl_container
        (scaleView.parent as? ViewGroup)?.removeView(scaleView)
        sdlContainer.addView(scaleView)

        getPathToJni(filesDir.parent!!, Constants.USER_FILE_STORAGE)

        if (UIStateManager.isLogcatEnabled) {
            enableLogcat()
        }

        // Setup Compose overlay for buttons
        val composeViewUI = findViewById<ComposeView>(R.id.compose_overlayUI)
        (composeViewUI.parent as? ViewGroup)?.removeView(composeViewUI)
        sdlContainer.addView(composeViewUI)

        if (!UIStateManager.useNavmesh) {

            // Adds Overlay menu for buttons and edit mode
            composeViewUI.setContent {
                val snapX = remember { mutableStateOf<Float?>(null) }
                val snapY = remember { mutableStateOf<Float?>(null) }

                if (configureControls) {
                    BouncingBackground()
                }

                if (editMode && gridVisible.value) {
                    GridOverlay(
                        gridSize = UIStateManager.gridSize.intValue,
                        snapX = snapX.value,
                        snapY = snapY.value,
                        alpha = gridAlpha.floatValue
                    )
                }

                if (isCursorEnabled) {
                    Mouse(
                        context = this,
                        sdlView = sdlView
                    )
                }

                OverlayUI(
                    context = this,
                    createdButtons = createdButtons,
                    scaleView = scaleView,
                    onKeyEvent = { keyCode -> handleKeyEvent(keyCode) }
                )

                createdButtons.forEach { button ->
                    //Log.d("AddButton", "Creating button ID: ${button.id}, State: $button")
                    ResizableDraggableButton(
                        context = this,
                        id = button.id,
                        keyCode = button.keyCode,
                        onDelete = {
                            //Log.d("ButtonState", "Before deletion of ID: ${button.id}, createdButtons: $createdButtons")
                            UIStateManager.removeButtonState(button.id, this)
                            //Log.d("ButtonState", "After deletion of ID: ${button.id}, createdButtons: $createdButtons")
                        }
                    )
                }

                if (enableRightThumb) {
                    ResizableDraggableRightThumbstick(
                        context = this
                    )
                }
            }

            val composeViewLeftThumb = findViewById<ComposeView>(R.id.compose_leftThumb)
            (composeViewLeftThumb.parent as? ViewGroup)?.removeView(composeViewLeftThumb)

            initializeOffsetsFromStateFlow()

            composeViewLeftThumb.setContent {
                ResizableDraggableThumbstick(
                    context = this,
                    offsetX = offsetX,
                    offsetY = offsetY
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
                offsetX.floatValue = state.offsetX
                offsetY.floatValue = state.offsetY
            }
        }
    }

    private fun updateComposeViewPosition(composeViewLeftThumb: ComposeView) {
        lifecycleScope.launch {
            while (true) {
                delay(16) // Update position every frame (~60fps)
                val params = composeViewLeftThumb.layoutParams as FrameLayout.LayoutParams
                params.leftMargin = offsetX.floatValue.roundToInt()
                params.topMargin = offsetY.floatValue.roundToInt()
                composeViewLeftThumb.layoutParams = params
            }
        }
    }

    private fun setupInitialScaleState() {
        if (UIStateManager.isScaleView) {
            scaleView.visibility = View.VISIBLE
        } else {
            scaleView.visibility = View.GONE
        }
    }

    private suspend fun getCommandLine(context: Context): String {
        return GameFilesPreferences.getCommandLine(context).first() ?: ""
    }

    private fun setEnvironmentVariables(context: Context) {
        try {
            Os.setenv("OSG_TEXT_SHADER_TECHNIQUE", "ALL", true)
        } catch (e: ErrnoException) {
            Log.e("OpenMW", "Failed setting environment variables.")
            e.printStackTrace()
        }

        Os.setenv("OSG_VERTEX_BUFFER_HINT", "VBO", true)
        Os.setenv("OPENMW_USER_FILE_STORAGE", Constants.USER_FILE_STORAGE + "/", true)

        //val envline: String = GameFilesPreferences.getCommandLine(this).getString("commandLine", "").toString()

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

        Log.d("EngineActivity", "Environment variables set")
    }
    private external fun getPathToJni(path_global: String, path_user: String)

    public override fun onDestroy() {
        finish()
        Process.killProcess(Process.myPid())
        super.onDestroy()
    }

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
