package org.openmw

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.provider.MediaStore
import android.system.ErrnoException
import android.system.Os
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.setContent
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
import kotlinx.coroutines.launch
import org.libsdl.app.SDLActivity
import org.openmw.MainActivity
import org.openmw.navigation.NavmeshScreen
import org.openmw.ui.controls.Mouse
import org.openmw.ui.controls.ResizableDraggableButton
import org.openmw.ui.controls.ResizableDraggableRightThumbstick
import org.openmw.ui.controls.ResizableDraggableThumbstick
import org.openmw.ui.controls.ScaleView
import org.openmw.ui.controls.UIStateManager
import org.openmw.ui.controls.UIStateManager.REQUEST_CODE_PICK_IMAGE
import org.openmw.ui.controls.UIStateManager.createdButtons
import org.openmw.ui.controls.UIStateManager.editMode
import org.openmw.ui.controls.UIStateManager.enableRightThumb
import org.openmw.ui.controls.UIStateManager.gridAlpha
import org.openmw.ui.controls.UIStateManager.gridVisible
import org.openmw.ui.controls.UIStateManager.isCursorEnabled
import org.openmw.ui.overlay.GridOverlay
import org.openmw.ui.overlay.OverlayUI
import org.openmw.utils.BouncingBackground
import org.openmw.utils.enableLogcat
import org.openmw.utils.getScreenWidthAndHeight
import org.openmw.utils.updateResolutionInConfig
import kotlin.math.roundToInt

class EngineActivity : SDLActivity() {
    private lateinit var scaleView: ScaleView
    private lateinit var sdlView: View
    private var isScaled = false
    private val offsetX = mutableFloatStateOf(0f)
    private val offsetY = mutableFloatStateOf(0f)

    init {
        setEnvironmentVariables()
    }

    companion object {
        private const val TAG = "OpenMW-Launcher"

        var resolutionX = 0
        var resolutionY = 0

        // Initialize from DataStore
        suspend fun initResolutions(context: Context) {
            val resolutionX = GameFilesPreferences.loadResolutionX(context)
            val resolutionY = GameFilesPreferences.loadResolutionY(context)

            if (resolutionX != 0) {
                this.resolutionX = resolutionX
            }
            if (resolutionY != 0) {
                this.resolutionY = resolutionY
            }
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_CODE_PICK_IMAGE && resultCode == RESULT_OK) {
            val imageUri = data?.data
            if (imageUri != null) {
                val filePath = getRealPathFromURI(this, imageUri)
                Log.d("ImagePicker", "Selected Image URI: $imageUri")
                Log.d("ImagePicker", "Selected Image Path: $filePath")
            }
        }
    }

    fun getRealPathFromURI(context: Context, uri: Uri): String? {
        var result: String? = null
        val cursor = context.contentResolver.query(uri, null, null, null, null)
        if (cursor != null) {
            cursor.moveToFirst()
            val idx = cursor.getColumnIndex(MediaStore.Images.ImageColumns.DATA)
            if (idx >= 0) {
                result = cursor.getString(idx)
            }
            cursor.close()
        }
        return result
    }

    override fun getLibraries(): Array<String> {
        return if (UIStateManager.useNavmesh) {
            jniLibsArray
            //jniLibsArrayNavmesh
        } else {
            try {
                Log.d("EngineActivity", "Loading libraries: ${jniLibsArray.joinToString(", ")}")
                jniLibsArray
            } catch (e: Exception) {
                Log.e("EngineActivity", "Error loading libraries", e)
                emptyArray()
            }
        }
    }

    override fun getMainSharedObject(): String {
        return if (UIStateManager.useNavmesh) {
            OPENMW_MAIN_LIB
            //OPENMW_NAVMESH_LIB
        } else {
            OPENMW_MAIN_LIB
        }
    }

    @OptIn(ExperimentalComposeUiApi::class)
    @RequiresApi(Build.VERSION_CODES.O)
    @SuppressLint("ClickableViewAccessibility")
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        UIStateManager.configureControls = false

        val (width, height) = getScreenWidthAndHeight(applicationContext)
        updateResolutionInConfig(width, height)

        lifecycleScope.launch {
            EngineActivity.initResolutions(this@EngineActivity)

        }

        if (UIStateManager.useNavmesh) {
            // Log the start of the Navmesh operations
            Log.d("EngineActivity", "Running Navmesh Operations")

            // Run JNI path retrieval
            getPathToJni(filesDir.parent!!, Constants.USER_FILE_STORAGE)

            setContent {
                BouncingBackground()
                NavmeshScreen(onComplete = { /* Handle completion logic */ })
            }

            generateNavmesh()

        } else {
            setContentView(R.layout.engine_activity)
            sdlView = getContentView()

            // Set sdlView in scaleView and scale it
            scaleView = findViewById(R.id.scaleView)
            scaleView.sdlView = sdlView
            scaleView.scaleSdlView(isScaled)

            // Ensure the correct initial state of the cursor
            setupInitialScaleState()

            // Load UI saved buttons, 99 and 98 is the Thumbstick. Without these 3 lines the button loader will read 99
            // from the UI.cfg file and create a duplicate as a button
            // Clear previously created buttons and state
            createdButtons.clear()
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

            // Remove sdlView from its parent if necessary
            (sdlView.parent as? ViewGroup)?.removeView(sdlView)
            sdlContainer.addView(sdlView) // Add SDL view to the sdl_container
            (scaleView.parent as? ViewGroup)?.removeView(scaleView)
            sdlContainer.addView(scaleView)


            WindowCompat.setDecorFitsSystemWindows(window, false)
            // Hide the system bars
            WindowInsetsControllerCompat(window, window.decorView).let { controller ->
                controller.hide(WindowInsetsCompat.Type.systemBars())
                controller.systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }

            getPathToJni(filesDir.parent!!, Constants.USER_FILE_STORAGE)

            if (UIStateManager.isLogcatEnabled) {
                enableLogcat()
            }

            // Setup Compose overlay for buttons
            val composeViewUI = findViewById<ComposeView>(R.id.compose_overlayUI)
            (composeViewUI.parent as? ViewGroup)?.removeView(composeViewUI)
            sdlContainer.addView(composeViewUI)

            // Adds Overlay menu for buttons and edit mode
            composeViewUI.setContent {
                val snapX = remember { mutableStateOf<Float?>(null) }
                val snapY = remember { mutableStateOf<Float?>(null) }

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
                    scaleView = scaleView
                )

                createdButtons.forEach { button ->
                    ResizableDraggableButton(
                        context = this,
                        id = button.id,
                        keyCode = button.keyCode,
                        onDelete = {
                            UIStateManager.removeButtonState(
                                button.id,
                                context = this
                            )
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
        }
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

    private fun setEnvironmentVariables() {
        try {
            Os.setenv("OSG_TEXT_SHADER_TECHNIQUE", "ALL", true)
        } catch (e: ErrnoException) {
            Log.e("OpenMW", "Failed setting environment variables.")
            e.printStackTrace()
        }

        Os.setenv("OSG_VERTEX_BUFFER_HINT", "VBO", true)
        Os.setenv("OPENMW_USER_FILE_STORAGE", Constants.USER_FILE_STORAGE + "/", true)
        if (UIStateManager.useNavmesh) {
            Os.setenv("OPENMW_GENERATE_NAVMESH_CACHE", "1", true)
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

    private fun generateNavmesh() {
        CoroutineScope(Dispatchers.IO).launch {
            // Simulate navmesh generation process
            var progress = 0
            while (progress < 100) {
                Os.setenv("NAVMESHTOOL_MESSAGE", progress.toString(), true)
                progress += 1
                delay(100) // Simulating processing time
            }
            Os.setenv("NAVMESHTOOL_MESSAGE", "Done", true)
        }
    }
}
