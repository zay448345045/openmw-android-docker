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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.pointerInteropFilter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import org.libsdl.app.SDLActivity.onNativeKeyUp
import org.openmw.ui.controls.UIStateManager.isThumbDragging
import org.openmw.ui.controls.UIStateManager.logAllButtonStates
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun ResizableDraggableThumbstick(
    context: Context,
    id: Int,
    keyCode: Int,
    editMode: Boolean,
    onWClick: () -> Unit,
    onAClick: () -> Unit,
    onSClick: () -> Unit,
    onDClick: () -> Unit,
    onRelease: () -> Unit
) {
    val buttonState = UIStateManager.buttonStates.getOrPut(id) {
        mutableStateOf(ButtonState(id, 100f, 0f, 0f, false, keyCode, "Black", 0.25f))
    }.value

    var buttonSize by remember { mutableStateOf(buttonState.size.dp) }
    val buttonColor = remember { mutableStateOf(buttonState.color.toColor()) }
    var buttonAlpha by remember { mutableFloatStateOf(buttonState.alpha) }
    val offsetX = remember { mutableFloatStateOf(buttonState.offsetX) }
    val offsetY = remember { mutableFloatStateOf(buttonState.offsetY) }
    var offset by remember { mutableStateOf(IntOffset.Zero) }
    val visible = UIStateManager.visible
    val density = LocalDensity.current
    val radiusPx = with(density) { (buttonSize / 2).toPx() }  // Updated
    val deadZone = 0.2f * radiusPx
    var touchState by remember { mutableStateOf(Offset(0f, 0f)) }
    var showControlsPopup by remember { mutableStateOf(false) }
    val thumbColor = if (isThumbDragging) Color.Red.copy(alpha = buttonAlpha) else buttonColor.value.copy(alpha = buttonAlpha)

    val saveState = {
        val updatedState = buttonState.copy(
            size = buttonSize.value,  // No need for .value.value
            offsetX = offsetX.floatValue,
            offsetY = offsetY.floatValue,
            color = buttonColor.value.toColorString(),
            alpha = buttonAlpha
        )
        //UIStateManager.buttonStates[id]?.value = updatedState
        UIStateManager.updateButtonState(buttonState.id, updatedState)
        saveButtonState(context, UIStateManager.buttonStates.values.map { it.value })
        logAllButtonStates()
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
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Transparent)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(buttonSize)
                    .background(Color.Transparent)
                    .border(2.dp, thumbColor, shape = CircleShape)
                    .align(Alignment.Center)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .border(2.dp, thumbColor, CircleShape)
                        .pointerInteropFilter { event ->
                            val location = Offset(event.x, event.y)
                            when (event.action) {
                                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                                    val newX = (location.x - radiusPx).coerceIn(-radiusPx, radiusPx)
                                    val newY = (location.y - radiusPx).coerceIn(-radiusPx, radiusPx)
                                    touchState = Offset(newX, newY)

                                    onNativeKeyUp(KeyEvent.KEYCODE_W)
                                    onNativeKeyUp(KeyEvent.KEYCODE_A)
                                    onNativeKeyUp(KeyEvent.KEYCODE_S)
                                    onNativeKeyUp(KeyEvent.KEYCODE_D)

                                    val distance = hypot(newX, newY)
                                    val xRatio = touchState.x / radiusPx
                                    val yRatio = touchState.y / radiusPx

                                    /*
                                    if (isRunEnabled || distance > 0.9f * radiusPx) {
                                        onNativeKeyDown(KeyEvent.KEYCODE_SHIFT_LEFT)
                                    } else {
                                        onNativeKeyUp(KeyEvent.KEYCODE_SHIFT_LEFT)
                                    }

                                     */

                                    when {
                                        abs(yRatio) > abs(xRatio) -> {
                                            if (touchState.y < -deadZone) onWClick()
                                            if (touchState.y > deadZone) onSClick()
                                            if (touchState.x < -deadZone) onAClick()
                                            if (touchState.x > deadZone) onDClick()
                                        }
                                        abs(xRatio) > 0.9f -> {
                                            if (touchState.y < -deadZone) onWClick()
                                            if (touchState.y > deadZone) onSClick()
                                            if (touchState.x < -deadZone) onAClick()
                                            if (touchState.x > deadZone) onDClick()
                                        }
                                        else -> {
                                            if (touchState.y < -deadZone) onWClick()
                                            if (touchState.y > deadZone) onSClick()
                                            if (touchState.x < -deadZone) onAClick()
                                            if (touchState.x > deadZone) onDClick()
                                        }
                                    }
                                    true
                                }
                                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                                    touchState = Offset.Zero
                                    onNativeKeyUp(KeyEvent.KEYCODE_W)
                                    onNativeKeyUp(KeyEvent.KEYCODE_A)
                                    onNativeKeyUp(KeyEvent.KEYCODE_S)
                                    onNativeKeyUp(KeyEvent.KEYCODE_D)
                                    onRelease()
                                    true
                                }
                                else -> false
                            }
                        }
                ) {
                    Box(
                        modifier = Modifier
                            .size(25.dp)
                            .offset {
                                val offsetX = (touchState.x / density.density).coerceIn(-radiusPx / density.density, radiusPx / density.density).dp
                                val offsetY = (touchState.y / density.density).coerceIn(-radiusPx / density.density, radiusPx / density.density).dp
                                IntOffset(offsetX.roundToPx(), offsetY.roundToPx())
                            }
                            .background(
                                thumbColor,
                                shape = CircleShape
                            )
                    )
                }
                if (UIStateManager.editMode) {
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
                                        Text(text = "Size: ${buttonSize.value}", color = Color.White)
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
                                                        buttonSize += 20.dp
                                                        saveState()
                                                    }
                                                    .border(2.dp, Color.White, shape = CircleShape),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(text = "+", color = Color.White, fontWeight = FontWeight.Bold)
                                            }

                                            Spacer(modifier = Modifier.width(8.dp))
                                            Box(
                                                modifier = Modifier
                                                    .size(30.dp)
                                                    .background(Color.Black, shape = CircleShape)
                                                    .clickable {
                                                        buttonSize -= 20.dp
                                                        if (buttonSize < 50.dp) buttonSize = 50.dp
                                                        saveState()
                                                    }
                                                    .border(2.dp, Color.White, shape = CircleShape),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(text = "-", color = Color.White, fontWeight = FontWeight.Bold)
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
