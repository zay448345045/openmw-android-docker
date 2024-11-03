package org.openmw.ui.controls

import android.content.Context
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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.input.pointer.pointerInteropFilter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import org.libsdl.app.SDLActivity.onNativeKeyUp
import org.openmw.ui.controls.UIStateManager.isThumbDragging
import kotlin.math.abs
import kotlin.math.hypot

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
        mutableStateOf(ButtonState(id, 100f, 0f, 0f, false, keyCode))
    }.value

    val buttonSize = remember { mutableStateOf(buttonState.size.dp) }
    val offsetX = remember { mutableFloatStateOf(buttonState.offsetX) }
    val offsetY = remember { mutableFloatStateOf(buttonState.offsetY) }
    val visible = UIStateManager.visible
    val density = LocalDensity.current
    val radiusPx = with(density) { (buttonSize.value / 2).toPx() }
    val deadZone = 0.2f * radiusPx
    var touchState by remember { mutableStateOf(Offset(0f, 0f)) }

    val saveState = {
        val updatedState = buttonState.copy(
            size = buttonSize.value.value,
            offsetX = offsetX.floatValue,
            offsetY = offsetY.floatValue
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
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Transparent)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(buttonSize.value)
                    .background(Color.Transparent)
                    .border(2.dp, if (isThumbDragging) Color.Red else Color.Black, shape = CircleShape)
                    .align(Alignment.Center)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .border(2.dp, Color.Black, CircleShape)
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
                                Color(alpha = 0.6f, red = 0f, green = 0f, blue = 0f),
                                shape = CircleShape
                            )
                    )
                }
                if (editMode) {
                    // + button
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .size(30.dp)
                            .background(Color.Black, shape = CircleShape)
                            .clickable {
                                buttonSize.value += 20.dp
                                saveState()
                            }
                            .border(2.dp, Color.White, shape = CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(text = "+", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .size(30.dp)
                            .background(Color.Black, shape = CircleShape)
                            .clickable {
                                buttonSize.value -= 20.dp
                                if (buttonSize.value < 50.dp) buttonSize.value = 50.dp
                                saveState()
                            }
                            .border(2.dp, Color.White, shape = CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(text = "-", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
