@file:OptIn(InternalCoroutinesApi::class)

package org.openmw.ui.controls

import android.content.Context
import android.view.MotionEvent.ACTION_SCROLL
import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import coil.compose.rememberAsyncImagePainter
import kotlinx.coroutines.InternalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.libsdl.app.SDLActivity
import org.libsdl.app.SDLActivity.onNativeMouse
import org.openmw.Constants
import org.openmw.EngineActivity
import org.openmw.isControllerConnected
import org.openmw.ui.controls.Mouse.scrollAlpha
import org.openmw.ui.controls.Mouse.scrollColor
import org.openmw.ui.controls.UIStateManager.configureControls
import org.openmw.ui.controls.UIStateManager.editMode
import org.openmw.ui.overlay.getAnimations
import org.openmw.utils.GameFilesPreferences
import org.openmw.utils.GameFilesPreferences.getOffsetXMouse
import org.openmw.utils.GameFilesPreferences.getOffsetXScroll
import org.openmw.utils.GameFilesPreferences.getOffsetYMouse
import org.openmw.utils.GameFilesPreferences.getOffsetYScroll
import org.openmw.utils.GameFilesPreferences.getSelectedAnimation
import org.openmw.utils.GameFilesPreferences.saveScrollOffsets
import org.openmw.ui.view.currentDeviceRealSize
import kotlin.math.roundToInt

object Mouse {
    var scrollAlpha by mutableFloatStateOf(1f)
    var scrollColor by mutableStateOf(Color.Gray)
}

@Composable
fun MouseIcon() {
    val context = LocalContext.current
    var iconOffset by remember { mutableStateOf(IntOffset.Zero) }
    val offsetXMouse by getOffsetXMouse(context).collectAsState(initial = 0f)
    val offsetYMouse by getOffsetYMouse(context).collectAsState(initial = 0f)
    val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    val (screenWidth, screenHeight) = windowManager.currentDeviceRealSize()
    val sdlWidth = EngineActivity.resolutionX.toFloat()
    val sdlHeight = EngineActivity.resolutionY.toFloat()

    LaunchedEffect(Unit) {
        while (true) {
            val x = (SDLActivity.getMouseX().toFloat() + (offsetXMouse ?: 0f)) * (screenWidth / sdlWidth)
            val y = (SDLActivity.getMouseY().toFloat() + (offsetYMouse ?: 0f)) * (screenHeight / sdlHeight)
            iconOffset = IntOffset(x.roundToInt(), y.roundToInt())
            delay(16L)
        }
    }

    Box {
        Image(
            painter = rememberAsyncImagePainter(model = "file:${Constants.USER_UI}/pointer_arrow.png"),
            contentDescription = "Pointer Icon",
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .offset { iconOffset }
                .size(32.dp)
        )
    }
}

@Composable
fun ScrollWheelIndicator(
    containerWidth: Float,
    containerHeight: Float,
    offsetXScroll: Float,
    offsetYScroll: Float
) {
    val context = LocalContext.current
    val scrollState = remember { Animatable(0f) }
    val coroutineScope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val isDragging = remember { mutableStateOf(false) }
    val selectedAnimation by getSelectedAnimation(context).collectAsState(initial = "None")
    val animations = getAnimations().toMutableMap().apply { put("None", EnterTransition.None to ExitTransition.None) }
    val (currentEnterAnimation, currentExitAnimation) = animations[selectedAnimation] ?: (animations["None"] ?: error("Default animation not found"))
    val isUIHidden by GameFilesPreferences.loadUIState(context).collectAsState(initial = false)
    val controllerConnected = isControllerConnected(context)

    // Initialize relativeOffsetX and relativeOffsetY with initial values
    val relativeOffsetX = remember { mutableStateOf(offsetXScroll / containerWidth) }
    val relativeOffsetY = remember { mutableStateOf(offsetYScroll / containerHeight) }

    // Update relative offsets when scroll offsets change
    LaunchedEffect(offsetXScroll, offsetYScroll) {
        relativeOffsetX.value = offsetXScroll / containerWidth
        relativeOffsetY.value = offsetYScroll / containerHeight
    }

    fun saveOffsets() {
        coroutineScope.launch {
            saveScrollOffsets(context,
                relativeOffsetX.value * containerWidth,
                relativeOffsetY.value * containerHeight
            )
        }
    }

    val infiniteTransition = rememberInfiniteTransition(label = "")
    val rotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ), label = ""
    )

    // Colors and dimensions
    val wheelColor = scrollColor
    val wheelWidth = 30.dp
    val wheelHeight = 100.dp
    val notchCount = 5
    val notchHeight = 3.dp
    val notchSpacing = wheelHeight / (notchCount + 1)

    val visibilityFinal = if (controllerConnected) {
        isUIHidden
    } else {
        !isUIHidden
    }

    AnimatedVisibility(
        visible = visibilityFinal,
        enter = currentEnterAnimation,
        exit = currentExitAnimation
    ) {
        Box(
            modifier = Modifier
                .background(Color.Transparent)
                .offset {
                    IntOffset(
                        (relativeOffsetX.value * containerWidth).roundToInt(),
                        (relativeOffsetY.value * containerHeight).roundToInt()
                    )
                }
                .border(
                    2.dp,
                    if (isDragging.value) Color.Red else Color.Transparent
                )
                .then(
                    if (editMode) {
                        Modifier.pointerInput(Unit) {
                            detectDragGestures(
                                onDragStart = {
                                    isDragging.value = true
                                },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    relativeOffsetX.value += dragAmount.x / containerWidth
                                    relativeOffsetY.value += dragAmount.y / containerHeight
                                },
                                onDragEnd = {
                                    isDragging.value = false
                                    saveOffsets()
                                },
                                onDragCancel = {
                                    isDragging.value = false
                                    saveOffsets()
                                }
                            )
                        }
                    } else Modifier
                )
        ) {
            Box(
                modifier = Modifier
                    .size(width = wheelWidth, height = wheelHeight)
                    .background(wheelColor.copy(scrollAlpha), RoundedCornerShape(4.dp))
                    .pointerInput(Unit, editMode) {
                        if (!configureControls && !isDragging.value && !editMode) {
                            detectVerticalDragGestures(
                                onVerticalDrag = { change, dragAmount ->
                                    val distanceY = -dragAmount / 5f
                                    onNativeMouse(0, ACTION_SCROLL, 0f, distanceY, false)

                                    val previousNotch =
                                        (scrollState.value / notchSpacing.toPx()).toInt()
                                    coroutineScope.launch {
                                        scrollState.snapTo(scrollState.value + dragAmount / 10)
                                        val newNotch =
                                            (scrollState.value / notchSpacing.toPx()).toInt()
                                        if (newNotch != previousNotch) {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        }
                                    }
                                    change.consume()
                                },
                                onDragEnd = {
                                    coroutineScope.launch {
                                        scrollState.animateTo(
                                            0f,
                                            animationSpec = spring(dampingRatio = 0.5f)
                                        )
                                    }
                                }
                            )
                        }
                    }
            ) {
                if (editMode) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .size(30.dp)
                            .background(Color.Black, shape = CircleShape)
                            .clickable {  }
                            .border(
                                2.dp,
                                Color.DarkGray,
                                shape = CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.MoreVert,
                            contentDescription = "More",
                            tint = Color.Red,
                            modifier = Modifier.graphicsLayer(
                                rotationZ = rotation
                            )
                        )
                    }
                }
                Canvas(modifier = Modifier.matchParentSize()) {
                    val scrollOffset = scrollState.value

                    repeat(notchCount) { i ->
                        val yPos = notchSpacing.toPx() * (i + 1) + scrollOffset

                        if (yPos >= 0 && yPos <= size.height) {
                            drawRoundRect(
                                color = wheelColor.copy(alpha = 1.0f),
                                topLeft = Offset(size.width * 0.25f, yPos - notchHeight.toPx() / 2),
                                size = Size(size.width * 0.5f, notchHeight.toPx()),
                                cornerRadius = CornerRadius(notchHeight.toPx() / 2)
                            )
                        }
                    }
                }
            }
        }
    }
}
