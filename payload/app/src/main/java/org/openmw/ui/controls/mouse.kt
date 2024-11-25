package org.openmw.ui.controls

import android.R.attr.height
import android.R.attr.width
import android.content.Context
import android.os.SystemClock
import android.util.Log
import android.view.MotionEvent
import android.view.View
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.IntOffset
import androidx.core.content.ContextCompat
import org.libsdl.app.SDLActivity
import org.openmw.R
import kotlin.math.roundToInt

@Suppress("DEPRECATION")
@Composable
fun Mouse(context: Context, sdlView: View) {
    // State to hold the icon's offset
    val iconOffsetState = remember { mutableStateOf(IntOffset.Zero) }
    var iconOffset by iconOffsetState

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    val displayMetrics = context.resources.displayMetrics
                    val screenWidth = displayMetrics.widthPixels.toFloat()
                    val screenHeight = displayMetrics.widthPixels.toFloat()

                    var startX = SDLActivity.getMouseX().toFloat()
                    var startY = SDLActivity.getMouseY().toFloat()

                    val mouseScalingFactor = 900f // This can be configurable
                    var curX = startX
                    var curY = startY
                    var draggingStarted = false
                    while (true) {
                        val event = awaitPointerEvent()
                        val down = event.changes.firstOrNull()?.pressed == true

                        if (down) {
                            // Record initial touch point
                            val initialX = event.changes.firstOrNull()?.position?.x ?: 0f
                            val initialY = event.changes.firstOrNull()?.position?.y ?: 0f

                            while (true) {
                                val dragEvent = awaitPointerEvent()
                                val dragChange = dragEvent.changes.firstOrNull()

                                if (dragChange?.pressed == true) {
                                    val newX = dragChange.position.x
                                    val newY = dragChange.position.y

                                    if (!draggingStarted) {
                                        curX = newX
                                        curY = newY
                                        draggingStarted = true
                                    }

                                    val movementX = (newX - curX) * mouseScalingFactor / screenWidth
                                    val movementY = (newY - curY) * mouseScalingFactor / screenHeight

                                    val eventDown = MotionEvent.obtain(
                                        SystemClock.uptimeMillis(),
                                        SystemClock.uptimeMillis(),
                                        MotionEvent.ACTION_DOWN,
                                        initialX,
                                        initialY,
                                        0
                                    )
                                    sdlView.dispatchTouchEvent(eventDown)

                                    // Call the native function with updated coordinates
                                    SDLActivity.sendRelativeMouseMotion(
                                        movementX.roundToInt(),
                                        movementY.roundToInt()
                                    )

                                    // Update current positions
                                    curX = newX
                                    curY = newY

                                    // Update the icon's offset relative to the initial touch point
                                    iconOffset = IntOffset(
                                        (newX - initialX).roundToInt(),
                                        (newY - initialY).roundToInt()
                                    )

                                    // Log position
                                    Log.d("SDLActivity", "movementX: $movementX, movementY: $movementY")
                                } else {
                                    draggingStarted = false
                                    break
                                }
                            }
                        }
                    }
                }
            }
    ) {
        // Pointer icon with dynamic offset
        Image(
            painter = painterResource(id = R.drawable.pointer_arrow),
            contentDescription = "Pointer Icon",
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .offset { iconOffset }
        )
    }
}