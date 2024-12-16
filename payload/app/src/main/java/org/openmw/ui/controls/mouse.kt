package org.openmw.ui.controls

import android.content.Context
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.libsdl.app.SDLActivity
import org.libsdl.app.SDLActivity.isMouseShown
import org.openmw.R
import org.openmw.ui.controls.UIStateManager.isCursorEnabled
import kotlin.math.roundToInt

@Suppress("DEPRECATION")
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun Mouse(context: Context, sdlView: View) {
    // State to hold the icon's offset
    var iconOffset by remember { mutableStateOf(IntOffset.Zero) }
    var startX = SDLActivity.getMouseX().toFloat()
    var startY = SDLActivity.getMouseY().toFloat()
    var mouseScalingFactor by remember { mutableFloatStateOf(5000f) }
    var expanded by remember { mutableStateOf(false) }
    /*
    if (isMouseShown() != 0) {
        isCursorEnabled = true
        UIStateManager.isUIHidden = true
        UIStateManager.visible = false

        // Log for debugging
        //Log.d("MouseStateChecker", "Mouse is shown. isCursorEnabled=$isCursorEnabled, isUIHidden=${UIStateManager.isUIHidden}, visible=${UIStateManager.visible}")
    } else {
        isCursorEnabled = false
        UIStateManager.isUIHidden = false
        UIStateManager.visible = true

        isMouseShown() == 0
        // Log if mouse is not shown
        //Log.d("MouseStateChecker", "Mouse is not shown.")
    }

 */

    //if (isCursorEnabled) {
    if (isMouseShown() != 0) {
        isCursorEnabled = true
        UIStateManager.isUIHidden = true
        UIStateManager.visible = false

        Box(
            modifier = Modifier
                .fillMaxSize()
                //.border(2.dp, Color.Red)
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        val displayMetrics = context.resources.displayMetrics
                        val screenWidth = displayMetrics.widthPixels.toFloat()
                        val screenHeight = displayMetrics.heightPixels.toFloat()

                        var initialX = 0f
                        var initialY = 0f

                        while (true) {
                            val event = awaitPointerEvent()
                            val down = event.changes.firstOrNull()?.pressed == true

                            if (down) {
                                initialX = event.changes.firstOrNull()?.position?.x ?: 0f
                                initialY = event.changes.firstOrNull()?.position?.y ?: 0f

                                while (true) {
                                    val dragEvent = awaitPointerEvent()
                                    val dragChange = dragEvent.changes.firstOrNull()

                                    if (dragChange?.pressed == true) {
                                        val newX = dragChange.position.x
                                        val newY = dragChange.position.y

                                        val movementX =
                                            (newX - initialX) * mouseScalingFactor / screenWidth
                                        val movementY =
                                            (newY - initialY) * mouseScalingFactor / screenHeight

                                        SDLActivity.sendRelativeMouseMotion(
                                            movementX.roundToInt().toInt(),
                                            movementY.roundToInt().toInt()
                                        )

                                        startX = (startX + movementX).coerceIn(0f, screenWidth)
                                        startY = (startY + movementY).coerceIn(0f, screenHeight)

                                        iconOffset = IntOffset(
                                            (startX - 16.dp.toPx()).roundToInt(),
                                            (startY - 16.dp.toPx()).roundToInt()
                                        )

                                        initialX = newX
                                        initialY = newY
                                    } else {
                                        break
                                    }
                                }
                            }
                        }
                    }
                }

            //.absoluteOffset { iconOffset }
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
                    IconButton(
                        onClick = {
                            isCursorEnabled = !isCursorEnabled

                            UIStateManager.isUIHidden = false
                            UIStateManager.visible = true
                        },
                        modifier = Modifier.padding(end = 8.dp), // Add space between buttons
                        colors = IconButtonDefaults.iconButtonColors(
                            containerColor = Color.Black.copy(alpha = 0.3f), // Almost transparent black
                            contentColor = Color.White // White icon for contrast
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = if (isCursorEnabled) "Disable Cursor" else "Enable Cursor",
                            tint = Color.White // White icon for contrast
                        )
                    }

                    // Trigger MotionEvent Button
                    Button(
                        onClick = {
                            val eventDown = MotionEvent.obtain(
                                SystemClock.uptimeMillis(),
                                SystemClock.uptimeMillis(),
                                MotionEvent.ACTION_DOWN,
                                startX,
                                startY,
                                1
                            )
                            sdlView.dispatchTouchEvent(eventDown)

                            val eventUp = MotionEvent.obtain(
                                SystemClock.uptimeMillis(),
                                SystemClock.uptimeMillis(),
                                MotionEvent.ACTION_UP,
                                startX,
                                startY,
                                0
                            )
                            sdlView.dispatchTouchEvent(eventUp)
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color.Black.copy(alpha = 0.3f), // Almost transparent black
                            contentColor = Color.White // White text for contrast
                        )
                    ) {
                        Text(text = "Button 1")
                    }

                    AnimatedVisibility(
                        visible = expanded,
                        enter = expandHorizontally(animationSpec = tween(300)),
                        exit = shrinkHorizontally(animationSpec = tween(300))
                    ) {
                        Row(
                            verticalAlignment = Alignment.Top
                        ) {
                            Slider(
                                value = mouseScalingFactor,
                                onValueChange = { mouseScalingFactor = it },
                                valueRange = 1000f..10000f,
                                steps = 49,
                                modifier = Modifier.width(150.dp),
                                colors = SliderDefaults.colors(
                                    thumbColor = Color.Black, // Color of the thumb
                                    activeTrackColor = Color.Black, // Color of the active track
                                    inactiveTrackColor = Color.Black, // Color of the inactive track
                                    activeTickColor = Color.Red, // Color of the active ticks
                                    inactiveTickColor = Color.Red // Color of the inactive ticks
                                )
                            )
                            Text(text = "${mouseScalingFactor.roundToInt()}", fontSize = 24.sp)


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
                                                startX,
                                                startY,
                                                0
                                            )
                                            eventScrollUp.addBatch(
                                                SystemClock.uptimeMillis(),
                                                startX,
                                                startY,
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
                                                startX,
                                                startY,
                                                0
                                            )
                                            eventScrollDown.addBatch(
                                                SystemClock.uptimeMillis(),
                                                startX,
                                                startY,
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
                    IconButton(
                        onClick = { expanded = !expanded }
                    ) {
                        @Suppress("DEPRECATION")
                        Icon(
                            imageVector = if (expanded) Icons.Default.KeyboardArrowLeft else Icons.Default.KeyboardArrowRight,
                            contentDescription = if (expanded) "Collapse" else "Expand",
                            modifier = Modifier.size(30.dp),
                        )
                    }
                }
            }
        }
    } else {
        isCursorEnabled = false
        UIStateManager.isUIHidden = false
        UIStateManager.visible = true

        isMouseShown() == 0
    }
}


/*
@Composable
fun MouseClickButton(keyCode: Int, buttonText: String) {
    Button(
        onClick = {
            handleMouseClick(1, keyCode)
        },
        modifier = Modifier.padding(16.dp)
    ) {
        Text(text = buttonText)
    }
}

@Composable
fun MouseClickButton3(keyCode: Int, buttonText: String) {
    Button(
        onClick = {
            handleMouseClick(3, keyCode) // Here 3 represents mouse button 3
        },
        modifier = Modifier.padding(16.dp)
    ) {
        Text(text = buttonText)
    }
}

fun handleMouseClick(buttonNumber: Int, keyCode: Int) {
    // Simulate mouse down
    SDLActivity.sendMouseButton(buttonNumber, keyCode)
    // Simulate a slight delay to mimic holding the button down
    CoroutineScope(Dispatchers.IO).launch {
        delay(100) // Adjust delay as necessary
        // Simulate mouse up
        SDLActivity.sendMouseButton(0, keyCode)
    }
}

 */
