package org.openmw.ui.controls

import android.content.Context
import android.util.Log
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.*
import androidx.compose.material3.Button
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import org.libsdl.app.SDLActivity.onNativeKeyDown
import org.libsdl.app.SDLActivity.onNativeKeyUp
import org.libsdl.app.SDLActivity.onNativeMouse
import org.openmw.utils.vibrate
import kotlin.math.roundToInt
import kotlin.math.sqrt

@Composable
fun ResizableDraggableButton(
    context: Context,
    id: Int,
    keyCode: Int,
    editMode: Boolean,
    isDragging: Boolean,
    onDelete: () -> Unit
) {
    val buttonState = UIStateManager.buttonStates.getOrPut(id) {
        mutableStateOf(ButtonState(id, 100f, 0f, 0f, false, keyCode, "Black", 0.25f))
    }.value

    var buttonSize by remember { mutableStateOf(buttonState.size.dp) }
    val offsetX = remember { mutableFloatStateOf(buttonState.offsetX) }
    val offsetY = remember { mutableFloatStateOf(buttonState.offsetY) }
    var offset by remember { mutableStateOf(IntOffset.Zero) }
    var isPressed by remember { mutableStateOf(false) }
    val buttonColor = remember { mutableStateOf(buttonState.color.toColor()) }
    var buttonAlpha by remember { mutableFloatStateOf(buttonState.alpha) }
    var showControlsPopup by remember { mutableStateOf(false) }
    val density = LocalDensity.current
    val visible = UIStateManager.visible

    val saveState = {
        val updatedState = buttonState.copy(
            size = buttonSize.value,  // Adjust for .dp value
            offsetX = offsetX.floatValue,
            offsetY = offsetY.floatValue,
            color = buttonColor.value.toColorString(),
            alpha = buttonAlpha  // Directly use buttonAlpha
        )
        UIStateManager.buttonStates[id]?.value = updatedState
        saveButtonState(context, UIStateManager.buttonStates.values.map { it.value })
    }

    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(
            initialOffsetY = { with(density) { -20.dp.roundToPx() } },
            animationSpec = tween(durationMillis = 1000)
        ) + expandVertically(
            expandFrom = Alignment.Bottom,
            animationSpec = tween(durationMillis = 1000)
        ) + fadeIn(
            initialAlpha = 0.3f,
            animationSpec = tween(durationMillis = 1000)
        ),
        exit = slideOutVertically(
            targetOffsetY = { with(density) { -20.dp.roundToPx() } },
            animationSpec = tween(durationMillis = 1000)
        ) + shrinkVertically(
            animationSpec = tween(durationMillis = 1000)
        ) + fadeOut(
            animationSpec = tween(durationMillis = 1000)
        )
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Transparent)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(buttonSize)
                    .background(Color.Transparent)
                    .border(2.dp, if (isDragging) Color.Red else Color.Black, shape = CircleShape)
            ) {
                // Main button
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            if (isPressed) {
                                buttonColor.value.copy(alpha = 1.0f)
                            } else {
                                buttonColor.value.copy(alpha = buttonAlpha)
                            },
                            shape = CircleShape
                        )
                        .pointerInput(Unit) {
                            awaitPointerEventScope {
                                val displayMetrics = context.resources.displayMetrics
                                val screenWidth = displayMetrics.widthPixels.toFloat()
                                val screenHeight = displayMetrics.heightPixels.toFloat()

                                var baseOffsetX = 0f
                                var baseOffsetY = 0f
                                var initialDragX = 0f
                                var initialDragY = 0f
                                var startX = 0f
                                var startY = 0f
                                var draggingStarted = false
                                val dragThreshold = 10f

                                while (true) {
                                    val event = awaitPointerEvent()
                                    val down = event.changes.firstOrNull()?.pressed == true

                                    if (down) {
                                        // Capture the starting position for tap detection
                                        val change = event.changes.first()
                                        startX = change.position.x
                                        startY = change.position.y

                                        // Handle the onPress event
                                        if (keyCode == KeyEvent.KEYCODE_SHIFT_LEFT || keyCode == KeyEvent.KEYCODE_SHIFT_RIGHT ||
                                            keyCode == KeyEvent.KEYCODE_ALT_LEFT || keyCode == KeyEvent.KEYCODE_ALT_RIGHT
                                        ) {
                                            isPressed = !isPressed
                                            if (isPressed) {
                                                onNativeKeyDown(keyCode)
                                            } else {
                                                onNativeKeyUp(keyCode)
                                            }
                                        } else {
                                            onNativeKeyDown(keyCode)
                                            onNativeKeyUp(keyCode)
                                        }
                                        if (keyCode == KeyEvent.KEYCODE_Z) {
                                            onNativeKeyDown(keyCode)
                                            onNativeKeyDown(KeyEvent.KEYCODE_ENTER)
                                            if (UIStateManager.isCustomCursorEnabled) {
                                                // customCursorView.performMouseClick()
                                            } else {
                                                onNativeKeyDown(KeyEvent.KEYCODE_ENTER)
                                            }
                                            if (UIStateManager.isVibrationEnabled) {
                                                vibrate(context)
                                            }
                                        } else if (keyCode == KeyEvent.KEYCODE_E) {
                                            onNativeKeyDown(keyCode)
                                            if (UIStateManager.isVibrationEnabled) {
                                                vibrate(context)
                                            }
                                        }

                                        // Calculate initial offsets based on view dimensions
                                        baseOffsetX = screenWidth / 2f
                                        baseOffsetY = screenHeight / 2f

                                        // Reset dragging state for each new drag event
                                        draggingStarted = false

                                        // Handle dragging while pressing
                                        while (true) {
                                            val dragEvent = awaitPointerEvent()
                                            val dragChange = dragEvent.changes.firstOrNull()
                                            if (dragChange?.pressed == true) {
                                                val distanceX = dragChange.position.x - startX
                                                val distanceY = dragChange.position.y - startY
                                                val distance = sqrt((distanceX * distanceX + distanceY * distanceY).toDouble()).toFloat()

                                                // Determine if it is a drag
                                                if (distance > dragThreshold) {
                                                    if (!draggingStarted) {
                                                        // Capture initial drag positions when the drag starts
                                                        initialDragX = dragChange.position.x
                                                        initialDragY = dragChange.position.y
                                                        draggingStarted = true
                                                    }

                                                    // Calculate the new position relative to the initial drag positions and screen offsets
                                                    var x = dragChange.position.x - initialDragX + baseOffsetX
                                                    var y = dragChange.position.y - initialDragY + baseOffsetY

                                                    // Ensure coordinates stay within screen boundaries
                                                    x = x.coerceIn(0f, screenWidth)
                                                    y = y.coerceIn(0f, screenHeight)

                                                    Log.d("DragMovement", "x: $x, y: $y, baseOffsetX: $baseOffsetX, baseOffsetY: $baseOffsetY")

                                                    // Call the native function with updated coordinates
                                                    onNativeMouse(0, MotionEvent.ACTION_MOVE, x, y, false)
                                                }
                                            } else {
                                                // Consider it a tap if dragging did not start
                                                if (!draggingStarted) {
                                                    Log.d("TapEvent", "Tap detected at x: $startX, y: $startY")
                                                    // Handle tap event here
                                                    // e.g., onNativeMouse(0, MotionEvent.ACTION_DOWN, startX, startY, false)
                                                }

                                                // End the drag event if the pointer is released
                                                draggingStarted = false
                                                break
                                            }
                                        }

                                        // End the press event
                                        if (keyCode == KeyEvent.KEYCODE_SHIFT_LEFT || keyCode == KeyEvent.KEYCODE_SHIFT_RIGHT ||
                                            keyCode == KeyEvent.KEYCODE_ALT_LEFT || keyCode == KeyEvent.KEYCODE_ALT_RIGHT
                                        ) {
                                            // Do nothing for SHIFT or ALT keys as they toggle
                                        } else {
                                            onNativeKeyUp(keyCode)
                                        }
                                    }
                                }
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    if (editMode) {
                        Text(text = "ID: $id, Key: ${keyCodeToChar(keyCode)}", color = Color.White)
                    } else {
                        Text(text = keyCodeToChar(keyCode), color = Color.White)
                    }
                }
                if (editMode) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .size(30.dp)
                            .background(Color.Gray, shape = CircleShape)
                            .clickable { showControlsPopup = true }
                            .border(2.dp, Color.White, shape = CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(imageVector = Icons.Default.MoreVert, contentDescription = "More", tint = Color.White)
                    }
                    if (showControlsPopup) {
                        Popup(
                            alignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier.fillMaxSize()
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(300.dp)
                                        .offset { offset }
                                        .background(Color.Black.copy(alpha = 0.8f))
                                        .border(2.dp, Color.White, shape = RoundedCornerShape(8.dp))
                                        .pointerInput(Unit) {
                                            detectDragGestures { change, dragAmount ->
                                                change.consume()
                                                offset = IntOffset(
                                                    offset.x + dragAmount.x.roundToInt(),
                                                    offset.y + dragAmount.y.roundToInt()
                                                )
                                            }
                                        }
                                ) {
                                    Column(
                                        modifier = Modifier.padding(16.dp)
                                    ) {
                                        Text(text = "ID: $id", color = Color.White)
                                        Spacer(modifier = Modifier.width(2.dp))
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            // + button
                                            Box(
                                                modifier = Modifier
                                                    .size(30.dp)
                                                    .background(Color.Black, shape = CircleShape)
                                                    .clickable {
                                                        buttonSize += 10.dp
                                                        saveState()
                                                    }
                                                    .border(2.dp, Color.White, shape = CircleShape),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = "+",
                                                    color = Color.White,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Box(
                                                modifier = Modifier
                                                    .size(30.dp)
                                                    .background(Color.Black, shape = CircleShape)
                                                    .clickable {
                                                        buttonSize -= 10.dp
                                                        if (buttonSize < 50.dp) buttonSize =
                                                            50.dp // Minimum size
                                                        saveState()
                                                    }
                                                    .border(2.dp, Color.White, shape = CircleShape),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = "-",
                                                    color = Color.White,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                            Spacer(modifier = Modifier.width(60.dp))
                                            Box(
                                                modifier = Modifier
                                                    .size(30.dp)
                                                    .background(Color.Red, shape = CircleShape)
                                                    .clickable {
                                                        onDelete()
                                                    }
                                                    .border(2.dp, Color.White, shape = CircleShape),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = "X",
                                                    color = Color.White,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                        Spacer(modifier = Modifier.height(16.dp))
                                        Text("Pick a color and set alpha", color = Color.White)
                                        LazyRow(
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            items(
                                                listOf(
                                                    Color.Black,
                                                    Color.Gray,
                                                    Color.White,
                                                    Color.Red,
                                                    Color.Green,
                                                    Color.Blue,
                                                    Color.Yellow,
                                                    Color.Magenta,
                                                    Color.Cyan
                                                )
                                            ) { color ->
                                                Box(
                                                    modifier = Modifier
                                                        .size(50.dp)
                                                        .background(color, shape = CircleShape)
                                                        .clickable {
                                                            buttonColor.value = color
                                                        }
                                                )
                                            }
                                        }
                                        Spacer(modifier = Modifier.height(16.dp))
                                        Slider(
                                            value = buttonAlpha,
                                            onValueChange = { alpha ->
                                                buttonAlpha = alpha
                                            },
                                            valueRange = 0f..1f,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                        Text(
                                            text = "Alpha: ${"%.2f".format(buttonAlpha)}",
                                            color = Color.White
                                        )
                                        Row {
                                            Button(onClick = {
                                                showControlsPopup = false
                                                saveState()
                                            }) {
                                                Text("OK", color = Color.White)
                                            }

                                            Spacer(modifier = Modifier.width(16.dp))

                                            Button(onClick = { showControlsPopup = false }) {
                                                Text("Cancel", color = Color.White)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

fun keyCodeToChar(keyCode: Int): String {
    return when (keyCode) {
        in KeyEvent.KEYCODE_F1..KeyEvent.KEYCODE_F12 -> "F${keyCode - KeyEvent.KEYCODE_F1 + 1}"
        KeyEvent.KEYCODE_SHIFT_LEFT -> "Shift-L"
        KeyEvent.KEYCODE_SHIFT_RIGHT -> "Shift-R"
        KeyEvent.KEYCODE_CTRL_LEFT -> "Ctrl-L"
        KeyEvent.KEYCODE_CTRL_RIGHT -> "Ctrl-R"
        KeyEvent.KEYCODE_ALT_LEFT -> "Alt-L"
        KeyEvent.KEYCODE_ALT_RIGHT -> "Alt-R"
        KeyEvent.KEYCODE_SPACE -> "Space"
        KeyEvent.KEYCODE_ESCAPE -> "Escape"
        KeyEvent.KEYCODE_ENTER -> "Enter"
        KeyEvent.KEYCODE_GRAVE -> "Grave"
        else -> (keyCode - KeyEvent.KEYCODE_A + 'A'.code).toChar().toString()
    }
}
