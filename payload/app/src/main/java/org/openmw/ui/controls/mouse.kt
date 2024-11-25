package org.openmw.ui.controls

import android.content.Context
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import org.libsdl.app.SDLActivity
import org.openmw.R
import org.openmw.ui.controls.UIStateManager.isCursorEnabled
import kotlin.math.roundToInt

@Suppress("DEPRECATION")
@Composable
fun Mouse(context: Context, sdlView: View) {
    // State to hold the icon's offset
    var iconOffset by remember { mutableStateOf(IntOffset.Zero) }
    var lastX by remember { mutableFloatStateOf(SDLActivity.getMouseX().toFloat()) }
    var lastY by remember { mutableFloatStateOf(SDLActivity.getMouseY().toFloat()) }

    val movementScalingFactor = 0.3f

    if (isCursorEnabled) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        val displayMetrics = context.resources.displayMetrics
                        val screenWidth = displayMetrics.widthPixels.toFloat()
                        val screenHeight = displayMetrics.heightPixels.toFloat()

                        var draggingStarted = false

                        while (true) {
                            val event = awaitPointerEvent()
                            val down = event.changes.firstOrNull()?.pressed == true

                            if (down) {
                                val initialX = event.changes.firstOrNull()?.position?.x ?: 0f
                                val initialY = event.changes.firstOrNull()?.position?.y ?: 0f

                                while (true) {
                                    val dragEvent = awaitPointerEvent()
                                    val dragChange = dragEvent.changes.firstOrNull()

                                    if (dragChange?.pressed == true) {
                                        val newX = dragChange.position.x
                                        val newY = dragChange.position.y

                                        if (!draggingStarted) {
                                            draggingStarted = true
                                        }

                                        val movementX = (newX - initialX) * movementScalingFactor
                                        val movementY = (newY - initialY) * movementScalingFactor

                                        SDLActivity.sendRelativeMouseMotion(
                                            movementX.roundToInt().toInt(),
                                            movementY.roundToInt().toInt()
                                        )

                                        lastX = (lastX + movementX).coerceIn(0f, screenWidth)
                                        lastY = (lastY + movementY).coerceIn(0f, screenHeight)

                                        iconOffset = IntOffset(
                                            lastX.roundToInt(),
                                            lastY.roundToInt()
                                        )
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
                    .size(32.dp)
            )

            Box(
                modifier = Modifier
                    .fillMaxSize(),
                contentAlignment = Alignment.BottomStart // Align the Buttons to the bottom-left corner
            ) {
                Row(
                    modifier = Modifier.padding(16.dp) // Add padding to position it properly
                ) {
                    Button(
                        onClick = {
                            isCursorEnabled = !isCursorEnabled

                            UIStateManager.isUIHidden = false
                            UIStateManager.visible = true
                        },
                        modifier = Modifier.padding(end = 8.dp) // Add space between buttons
                    ) {
                        Text(text = if (isCursorEnabled) "Disable Cursor" else "Enable Cursor")
                    }

                    // Trigger MotionEvent Button
                    Button(
                        onClick = {
                            val eventDown = MotionEvent.obtain(
                                SystemClock.uptimeMillis(),
                                SystemClock.uptimeMillis(),
                                MotionEvent.ACTION_DOWN,
                                lastX,
                                lastY,
                                0
                            )
                            sdlView.dispatchTouchEvent(eventDown)
                            SDLActivity.sendMouseButton(1, 1)

                            val eventUp = MotionEvent.obtain(
                                SystemClock.uptimeMillis(),
                                SystemClock.uptimeMillis(),
                                MotionEvent.ACTION_UP,
                                lastX,
                                lastY,
                                0
                            )
                            sdlView.dispatchTouchEvent(eventUp)
                            SDLActivity.sendMouseButton(0, 1)
                        }
                    ) {
                        Text(text = "Primary Click")
                    }
                    /*
                    // Vertical rectangle for scroll detection
                    Box(
                        modifier = Modifier
                            .height(120.dp)
                            .width(60.dp) // Width of the scroll detection area
                            .align(Alignment.CenterVertically)
                            .background(Color(alpha = 0.6f, red = 0f, green = 0f, blue = 0f))
                            .pointerInput(Unit) {
                                detectVerticalDragGestures(
                                    onVerticalDrag = { change, dragAmount ->
                                        change.consume()

                                        if (dragAmount > 0) {
                                            // Scroll up
                                            val eventScrollUp = MotionEvent.obtain(
                                                SystemClock.uptimeMillis(),
                                                SystemClock.uptimeMillis(),
                                                MotionEvent.ACTION_SCROLL,
                                                lastX,
                                                lastY,
                                                0
                                            )
                                            eventScrollUp.addBatch(
                                                SystemClock.uptimeMillis(),
                                                lastX,
                                                lastY,
                                                0f,
                                                1.0f, // Positive value for scrolling up
                                                0
                                            )
                                            sdlView.dispatchGenericMotionEvent(eventScrollUp)
                                        } else {
                                            // Scroll down
                                            val eventScrollDown = MotionEvent.obtain(
                                                SystemClock.uptimeMillis(),
                                                SystemClock.uptimeMillis(),
                                                MotionEvent.ACTION_SCROLL,
                                                lastX,
                                                lastY,
                                                0
                                            )
                                            eventScrollDown.addBatch(
                                                SystemClock.uptimeMillis(),
                                                lastX,
                                                lastY,
                                                0f,
                                                -1.0f, // Negative value for scrolling down
                                                0
                                            )
                                            sdlView.dispatchGenericMotionEvent(eventScrollDown)
                                        }
                                    }
                                )
                            }
                    )
                    Button(
                        onClick = {
                            val eventDown = MotionEvent.obtain(
                                SystemClock.uptimeMillis(),
                                SystemClock.uptimeMillis(),
                                MotionEvent.ACTION_DOWN,
                                lastX,
                                lastY,
                                MotionEvent.BUTTON_SECONDARY // Using BUTTON_SECONDARY for right-click
                            )
                            sdlView.dispatchTouchEvent(eventDown)

                            val eventUp = MotionEvent.obtain(
                                SystemClock.uptimeMillis(),
                                SystemClock.uptimeMillis(),
                                MotionEvent.ACTION_UP,
                                lastX,
                                lastY,
                                MotionEvent.BUTTON_SECONDARY // Using BUTTON_SECONDARY for right-click release
                            )
                            sdlView.dispatchTouchEvent(eventUp)
                        }
                    ) {
                        Text(text = "Secondary Click")
                    }
                    */
                }
            }
        }
    }
}
