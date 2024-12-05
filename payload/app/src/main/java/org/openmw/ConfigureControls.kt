package org.openmw

import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.openmw.EngineActivity
import org.openmw.ui.controls.ResizableDraggableButton
import org.openmw.ui.controls.ResizableDraggableRightThumbstick
import org.openmw.ui.controls.ResizableDraggableThumbstick
import org.openmw.ui.controls.ScaleView
import org.openmw.ui.controls.UIStateManager
import org.openmw.ui.controls.UIStateManager.createdButtons
import org.openmw.ui.controls.UIStateManager.editMode
import org.openmw.ui.controls.UIStateManager.enableRightThumb
import org.openmw.ui.controls.UIStateManager.gridAlpha
import org.openmw.ui.controls.UIStateManager.gridVisible
import org.openmw.ui.overlay.GridOverlay
import org.openmw.ui.overlay.OverlayUI
import org.openmw.utils.BouncingBackground
import kotlin.math.roundToInt

class ConfigureControls : AppCompatActivity() {
    private lateinit var sdlView: View
    private lateinit var scaleView: ScaleView
    private var isScaled = false
    private val offsetX = mutableFloatStateOf(0f)
    private val offsetY = mutableFloatStateOf(0f)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        UIStateManager.configureControls = true
        setContentView(R.layout.engine_activity)
        val sdlContainer = findViewById<FrameLayout>(R.id.sdl_container)

        WindowCompat.setDecorFitsSystemWindows(window, false)
        // Hide the system bars
        WindowInsetsControllerCompat(window, window.decorView).let { controller ->
            controller.hide(WindowInsetsCompat.Type.systemBars())
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }

        sdlView = View(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }

        // Remove sdlView from its parent if necessary
        (sdlView.parent as? ViewGroup)?.removeView(sdlView)
        sdlContainer.addView(sdlView, 0)

        scaleView = findViewById(R.id.scaleView)

        // Set sdlView in scaleView and scale it
        scaleView.sdlView = sdlView
        scaleView.scaleSdlView(isScaled)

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

        // Setup Compose overlay for buttons
        val composeViewUI = findViewById<ComposeView>(R.id.compose_overlayUI)
        (composeViewUI.parent as? ViewGroup)?.removeView(composeViewUI)
        (scaleView.parent as? ViewGroup)?.removeView(scaleView)
        sdlContainer.addView(scaleView)
        sdlContainer.addView(composeViewUI)

        // Add your buttons or other UI elements
        composeViewUI.setContent {
            val snapX = remember { mutableStateOf<Float?>(null) }
            val snapY = remember { mutableStateOf<Float?>(null) }

            BouncingBackground()

            if (editMode && gridVisible.value) {
                GridOverlay(
                    gridSize = UIStateManager.gridSize.intValue,
                    snapX = snapX.value,
                    snapY = snapY.value,
                    alpha = gridAlpha.floatValue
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
}
