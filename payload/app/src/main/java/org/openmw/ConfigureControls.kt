package org.openmw

import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.ComposeView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import org.openmw.ui.controls.MouseCursor
import org.openmw.ui.controls.ScaleView
import org.openmw.ui.controls.UIStateManager
import org.openmw.ui.controls.UIStateManager.addButtonView
import org.openmw.ui.controls.UIStateManager.createdButtons
import org.openmw.ui.controls.loadButtonState
import org.openmw.ui.controls.setupButtons
import org.openmw.ui.controls.setupDummyThumbstick
import org.openmw.ui.overlay.GridOverlay
import org.openmw.ui.overlay.OverlayUI
import org.openmw.utils.BouncingBackground

class ConfigureControls : AppCompatActivity() { // Use AppCompatActivity for simplicity
    private lateinit var sdlView: View
    private lateinit var scaleView: ScaleView
    private var isScaled = false
    private var selectedImageUri: Uri? = null
    private var gridSize = UIStateManager.gridSize
    private val isThumbDragging = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        UIStateManager.configureControls = true
        setContentView(R.layout.engine_activity)
        // Initialize placeholder SDL View
        sdlView = View(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
            setBackgroundColor(Color.WHITE)
        }

        WindowCompat.setDecorFitsSystemWindows(window, false)
        // Hide the system bars
        WindowInsetsControllerCompat(window, window.decorView).let { controller ->
            controller.hide(WindowInsetsCompat.Type.systemBars())
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }

        val mouseCursor: MouseCursor? = null

        // Reference the sdlContainer and scaleView
        val sdlContainer = findViewById<FrameLayout>(R.id.sdl_container)
        // Remove sdlView from its parent if necessary
        (sdlView.parent as? ViewGroup)?.removeView(sdlView)
        sdlContainer.addView(sdlView, 0)

        scaleView = findViewById(R.id.scaleView)

        // Set sdlView in scaleView and scale it
        scaleView.sdlView = sdlView
        scaleView.scaleSdlView(isScaled)

        // Load UI saved buttons, 99 is the Thumbstick. Without these 3 lines the button loader will read 99
        // from the UI.cfg file and create a duplicate as a button
        val allButtons = loadButtonState(this@ConfigureControls)
        val thumbstick = allButtons.find { it.id == 99 }
        createdButtons.addAll(allButtons.filter { it.id != 99 })

        // Setup Compose overlay for buttons
        val composeViewUI = findViewById<ComposeView>(R.id.compose_overlayUI)
        (composeViewUI.parent as? ViewGroup)?.removeView(composeViewUI)
        (scaleView.parent as? ViewGroup)?.removeView(scaleView)
        sdlContainer.addView(scaleView)
        sdlContainer.addView(composeViewUI, 2)

        // Add your buttons or other UI elements
        composeViewUI.setContent {
            val snapX = remember { mutableStateOf<Float?>(null) }
            val snapY = remember { mutableStateOf<Float?>(null) }
            val gridVisible = remember { mutableStateOf(false) }
            val gridAlpha = remember { mutableFloatStateOf(0.25f) }
            BouncingBackground()

            if (UIStateManager.editMode && gridVisible.value) {
                GridOverlay(gridSize = gridSize.intValue, snapX = snapX.value, snapY = snapY.value, alpha = gridAlpha.floatValue)
            }

            OverlayUI(
                context = this,
                editMode = UIStateManager.editMode,
                createdButtons = createdButtons,
                sdlView = sdlView,
                sdlContainer = sdlContainer,
                scaleView = scaleView,
                mouseCursor = mouseCursor,
                addButtonView = ::addButtonView,
                gridVisible = gridVisible,
                gridSize = gridSize,
                gridAlpha = gridAlpha
            )
        }

        // This is needed to add all the buttons to the UI.
        setupButtons(this, createdButtons = createdButtons, sdlContainer, gridSize.intValue)
        // End of buttons

        // This is needed to add the Left Thumbstick to the UI.
        setupDummyThumbstick(
            context = this,
            thumbstick = thumbstick,
            sdlContainer = sdlContainer,
            isThumbDragging = isThumbDragging,
            gridSize = gridSize.intValue
        )
        // End of Left Thumbstick code
    }
}
