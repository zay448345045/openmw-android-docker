package org.openmw.ui.controls

import android.content.Context
import android.view.KeyEvent
import android.view.MotionEvent
import android.widget.FrameLayout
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
import androidx.compose.runtime.MutableState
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
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import org.libsdl.app.SDLActivity.onNativeKeyUp
import org.openmw.ui.controls.UIStateManager.dpToPx
import org.openmw.ui.controls.UIStateManager.configureControls
import org.openmw.ui.controls.UIStateManager.isThumbDragging
import org.openmw.ui.controls.UIStateManager.logAllButtonStates
import org.openmw.ui.controls.UIStateManager.updateButtonState
import kotlin.math.abs
import kotlin.math.roundToInt

fun setupThumbstick(
    context: Context,
    thumbstick: ButtonState?,
    sdlContainer: FrameLayout,
    isThumbDragging: MutableState<Boolean>,
    gridSize: Int,
    onNativeKeyDown: (Int) -> Unit,
    onNativeKeyUp: (Int) -> Unit
) {
    thumbstick?.let {
        var buttonState = UIStateManager.buttonStates.getOrPut(it.id) {
            mutableStateOf(
                ButtonState(
                    it.id,
                    it.size,
                    it.offsetX,
                    it.offsetY,
                    it.isLocked,
                    it.keyCode,
                    it.color,
                    it.alpha
                )
            )
        }.value

        val thumbstickView = ComposeView(context).apply {
            id = buttonState.id
            var layoutParams = FrameLayout.LayoutParams(
                dpToPx(buttonState.size.dp + 30.dp, context),
                dpToPx(buttonState.size.dp + 30.dp, context)
            ).apply {
                leftMargin = buttonState.offsetX.roundToInt()
                topMargin = buttonState.offsetY.roundToInt()
            }
            this.layoutParams = layoutParams

            setContent {
                var offsetX = remember { mutableFloatStateOf(buttonState.offsetX) }
                var offsetY = remember { mutableFloatStateOf(buttonState.offsetY) }
                var buttonSize by remember { mutableStateOf(buttonState.size.dp) }
                var saveState: (() -> Unit)? = null
                Box(
                    contentAlignment = Alignment.TopStart,
                    modifier = Modifier
                        .size(buttonSize + 30.dp)
                        .background(Color.Transparent)
                        //.border(2.dp, Color.Black)
                        .then(
                            if (UIStateManager.editMode) {
                                Modifier.pointerInput(Unit) {
                                    detectDragGestures(
                                        onDragStart = { isThumbDragging.value = true },
                                        onDrag = { change, dragAmount ->
                                            offsetX.value += dragAmount.x
                                            offsetY.value += dragAmount.y
                                            // Update layout parameters dynamically
                                            layoutParams.leftMargin = offsetX.floatValue.roundToInt()
                                            layoutParams.topMargin = offsetY.floatValue.roundToInt()
                                            this@apply.layoutParams = layoutParams
                                        },
                                        onDragEnd = {
                                            isThumbDragging.value = false
                                            saveState?.invoke()
                                        },
                                        onDragCancel = {
                                            isThumbDragging.value = false
                                        }
                                    )
                                }
                            } else Modifier
                        )
                ) {
                    ResizableDraggableThumbstick(
                        context = context,
                        id = buttonState.id,
                        keyCode = buttonState.keyCode,
                        editMode = UIStateManager.editMode,
                        onWClick = { onNativeKeyDown(KeyEvent.KEYCODE_W) },
                        onAClick = { onNativeKeyDown(KeyEvent.KEYCODE_A) },
                        onSClick = { onNativeKeyDown(KeyEvent.KEYCODE_S) },
                        onDClick = { onNativeKeyDown(KeyEvent.KEYCODE_D) },
                        onRelease = {
                            onNativeKeyUp(KeyEvent.KEYCODE_W)
                            onNativeKeyUp(KeyEvent.KEYCODE_A)
                            onNativeKeyUp(KeyEvent.KEYCODE_S)
                            onNativeKeyUp(KeyEvent.KEYCODE_D)
                        },
                        offsetX = offsetX,
                        offsetY = offsetY,
                        setSaveStateCallback = { callback -> saveState = callback }
                    )
                }
            }
        }
        sdlContainer.addView(thumbstickView)
    }
}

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
    onRelease: () -> Unit,
    offsetX: MutableState<Float>,
    offsetY: MutableState<Float>,
    setSaveStateCallback: (saveState: () -> Unit) -> Unit
) {
    var buttonState = UIStateManager.buttonStates.getOrPut(id) {
        mutableStateOf(ButtonState(id, 200f, 0f, 0f, false, keyCode, "Black", 0.25f))
    }.value

    var buttonSize by remember { mutableStateOf(buttonState.size.dp) }
    var buttonColor = remember { mutableStateOf(buttonState.color.toColor()) }
    var buttonAlpha by remember { mutableFloatStateOf(buttonState.alpha) }
    var offset by remember { mutableStateOf(IntOffset.Zero) }
    val visible = UIStateManager.visible
    val density = LocalDensity.current
    val radiusPx = with(density) { (buttonSize / 2).toPx() }
    val deadZone = 0.2f * radiusPx
    var touchState by remember { mutableStateOf(Offset(0f, 0f)) }
    var showControlsPopup by remember { mutableStateOf(false) }
    val thumbColor = if (isThumbDragging) Color.Red.copy(alpha = buttonAlpha) else buttonColor.value.copy(alpha = buttonAlpha)

    var saveState = {
        var updatedState = buttonState.copy(
            size = buttonSize.value,
            offsetX = offsetX.value,
            offsetY = offsetY.value,
            color = buttonColor.value.toColorString(),
            alpha = buttonAlpha
        )
        UIStateManager.buttonStates[id]?.value = updatedState
        // Update the global state
        updateButtonState(buttonState.id, updatedState)
        saveButtonState(context, UIStateManager.buttonStates.values.map { it.value })
        logAllButtonStates()
    }

    setSaveStateCallback(saveState)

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

                                    val xRatio = touchState.x / radiusPx
                                    val yRatio = touchState.y / radiusPx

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
