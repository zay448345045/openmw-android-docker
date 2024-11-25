package org.openmw.ui.overlay

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.test.internal.runner.junit4.statement.UiThreadStatement.runOnUiThread
import kotlinx.coroutines.*
import org.libsdl.app.SDLActivity
import org.openmw.ui.controls.ButtonState
import org.openmw.ui.controls.DynamicButtonManager
import org.openmw.ui.controls.ScaleView
import org.openmw.ui.controls.UIStateManager
import org.openmw.ui.controls.UIStateManager.configureControls
import org.openmw.ui.controls.UIStateManager.enableRightThumb
import org.openmw.ui.controls.UIStateManager.gridAlpha
import org.openmw.ui.controls.UIStateManager.gridSize
import org.openmw.ui.controls.UIStateManager.gridVisible
import org.openmw.ui.controls.UIStateManager.isScaleView
import org.openmw.utils.*
import kotlin.math.roundToInt

data class MemoryInfo(
    val totalMemory: String,
    val availableMemory: String,
    val usedMemory: String
)

@SuppressLint("RestrictedApi")
fun toggleScaleView(scaleView: ScaleView) {
    runOnUiThread {
        isScaleView = !isScaleView
        scaleView.visibility = if (isScaleView) View.VISIBLE else View.GONE
    }
}

@Composable
fun OverlayUI(
    context: Context,
    createdButtons: SnapshotStateList<ButtonState>,
    scaleView: ScaleView,
    sdlView: View
) {
    var expanded by remember { mutableStateOf(false) }
    val visible = UIStateManager.visible
    val density = LocalDensity.current
    var isScaleView by remember { mutableStateOf(false) }
    val logMessages = remember { mutableStateOf("") }

    // Memory Info LaunchedEffect
    LaunchedEffect(UIStateManager.isMemoryInfoEnabled) {
        while (UIStateManager.isMemoryInfoEnabled) {
            val memoryInfo = getMemoryInfo(context)
            UIStateManager.memoryInfoText = "Total memory: ${memoryInfo.totalMemory}\n" +
                    "Available memory: ${memoryInfo.availableMemory}\n" +
                    "Used memory: ${memoryInfo.usedMemory}"
            delay(1000)
        }
        UIStateManager.memoryInfoText = ""
    }

    // Battery Status LaunchedEffect
    LaunchedEffect(UIStateManager.isBatteryStatusEnabled) {
        while (UIStateManager.isBatteryStatusEnabled) {
            UIStateManager.batteryStatus = getBatteryStatus(context)
            delay(2000)
        }
        UIStateManager.batteryStatus = ""
    }

    // Logging LaunchedEffect
    LaunchedEffect(UIStateManager.isLoggingEnabled) {
        while (UIStateManager.isLoggingEnabled) {
            logMessages.value = getMessages().joinToString("\n")
            delay(2000)
        }
        logMessages.value = ""
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            /*
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    if (!configureControls && !enableRightThumb) {
                        val displayMetrics = context.resources.displayMetrics
                        val screenWidth = displayMetrics.widthPixels.toFloat()
                        val screenHeight = displayMetrics.heightPixels.toFloat()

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

                                val initialX = event.changes.firstOrNull()?.position?.x ?: 0f
                                val initialY = event.changes.firstOrNull()?.position?.y ?: 0f
                                //Log.d("SDLActivity", "Mouse button pressed at X: $initialX, Y: $initialY")
                                val eventDown = MotionEvent.obtain(
                                    SystemClock.uptimeMillis(),
                                    SystemClock.uptimeMillis(),
                                    MotionEvent.ACTION_DOWN,
                                    initialX,
                                    initialY,
                                    0
                                )
                                sdlView.dispatchTouchEvent(eventDown)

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

                                        val movementX =
                                            (newX - curX) * mouseScalingFactor / screenWidth
                                        val movementY =
                                            (newY - curY) * mouseScalingFactor / screenHeight

                                        // Call the native function with updated coordinates
                                        SDLActivity.sendRelativeMouseMotion(
                                            movementX.roundToInt().toInt(),
                                            movementY.roundToInt()
                                                .toInt()
                                        )

                                        // Update current positions
                                        curX = newX
                                        curY = newY

                                        //Log.d("DragMovement", "movementX: $movementX, movementY: $movementY")
                                    } else {

                                        val eventUp = MotionEvent.obtain(
                                            SystemClock.uptimeMillis(),
                                            SystemClock.uptimeMillis(),
                                            MotionEvent.ACTION_UP,
                                            initialX,
                                            initialY,
                                            0
                                        )
                                        sdlView.dispatchTouchEvent(eventUp)

                                        draggingStarted = false
                                        break
                                    }
                                }
                            }
                        }
                    }
                }
            },
            
             */
    ) {
        Surface(
            color = Color.Transparent,
            onClick = { expanded = !expanded }
        ) {
            AnimatedContent(
                targetState = expanded,
                transitionSpec = {
                    fadeIn(animationSpec = tween(150, 150)) togetherWith
                            fadeOut(animationSpec = tween(150)) using
                            SizeTransform { initialSize, targetSize ->
                                if (targetState) {
                                    keyframes {
                                        // Expand horizontally first.
                                        IntSize(targetSize.width, initialSize.height) at 150
                                        durationMillis = 600
                                    }
                                } else {
                                    keyframes {
                                        // Shrink vertically first.
                                        IntSize(initialSize.width, targetSize.height) at 150
                                        durationMillis = 600
                                    }
                                }
                            }
                },
                label = "size transform"
            ) { targetExpanded ->
                if (targetExpanded) {
                    Column(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .background(Color(alpha = 0.6f, red = 0f, green = 0f, blue = 0f))
                            .padding(5.dp)
                    ) {
                        PopUpWindow(
                            expanded = expanded,
                            context = context,
                            onClose = { expanded = false },
                            onToggleUI = {
                                UIStateManager.isUIHidden = !UIStateManager.isUIHidden
                                UIStateManager.visible = !UIStateManager.isUIHidden
                            },
                            onToggleVibration = { UIStateManager.isVibrationEnabled = !UIStateManager.isVibrationEnabled },
                            onToggleMemoryInfo = { UIStateManager.isMemoryInfoEnabled = !UIStateManager.isMemoryInfoEnabled },
                            onToggleBatteryStatus = { UIStateManager.isBatteryStatusEnabled = !UIStateManager.isBatteryStatusEnabled },
                            onToggleLogcat = { UIStateManager.isLoggingEnabled = !UIStateManager.isLoggingEnabled }
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier.align(Alignment.TopEnd)
                    ) {
                        Icon(
                            Icons.Rounded.Settings,
                            contentDescription = "Settings",
                            modifier = Modifier
                                .padding(top = 10.dp, start = 20.dp)
                                .size(30.dp),
                            tint = Color.Black
                        )
                        if (UIStateManager.editMode) {
                            // Toggle Grid Visibility Icon
                            IconButton(onClick = { gridVisible.value = !gridVisible.value }) {
                                Icon(
                                    imageVector = if (gridVisible.value) Icons.Default.Edit else Icons.Default.Edit,
                                    contentDescription = null
                                )
                            }
                            // Change Grid Size Icon
                            IconButton(onClick = { gridSize.intValue = (gridSize.intValue % 100) + 10 }) {
                                Icon(imageVector = Icons.Default.Menu, contentDescription = null)
                            }
                            // Change Grid Alpha Icon
                            IconButton(onClick = { gridAlpha.floatValue = if (gridAlpha.floatValue == 0.25f) 0.5f else 0.25f }) {
                                Icon(imageVector = Icons.Default.Face, contentDescription = null)
                            }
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
                            DynamicButtonManager(
                                context = context,
                                onNewButtonAdded = { newButtonState ->
                                    createdButtons.add(newButtonState)
                                },
                                createdButtons = createdButtons
                            )
                            // IconButton to toggle zoom and move buttons
                            IconButton(
                                onClick = {
                                    isScaleView = !isScaleView
                                    scaleView.scaleSdlView(isScaleView)
                                    UIStateManager.isUIHidden = isScaleView
                                    UIStateManager.visible = !UIStateManager.isUIHidden
                                    toggleScaleView(scaleView)
                                    if (isScaleView) {
                                        // Add exit button to the view
                                        scaleView.addExitButton()
                                    } else {
                                        // Remove exit button from the view
                                        scaleView.removeExitButton()
                                    }
                                },
                                colors = IconButtonDefaults.iconButtonColors(
                                    containerColor = Color.Transparent
                                )
                            ) {
                                Icon(
                                    Icons.Default.Star,
                                    contentDescription = "Toggle Zoom",
                                    modifier = Modifier.size(30.dp),
                                    tint = Color.Black
                                )
                            }
                        }
                    }
                }
            }
        }
        // Information display
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            if (UIStateManager.isMemoryInfoEnabled) {
                DraggableBox(editMode = UIStateManager.editMode) { fontSize, textColor ->
                    Text(
                        text = UIStateManager.memoryInfoText,
                        color = textColor,
                        fontSize = fontSize.sp
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                }
            }
            if (UIStateManager.isBatteryStatusEnabled) {
                DraggableBox(editMode = UIStateManager.editMode) { fontSize, textColor ->
                    Text(
                        text = UIStateManager.batteryStatus,
                        color = textColor,
                        fontSize = fontSize.sp
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                }
            }
            if (UIStateManager.isLoggingEnabled) {
                DraggableBox(editMode = UIStateManager.editMode) { fontSize, textColor ->
                    Text(
                        text = logMessages.value,
                        color = textColor,
                        fontSize = fontSize.sp
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                }
            }
        }
    }
}

@Composable
fun DraggableBox(
    editMode: Boolean,
    content: @Composable (Float, Color) -> Unit // Accept color as a parameter
) {
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }
    var boxWidth by remember { mutableFloatStateOf(200f) }
    var boxHeight by remember { mutableFloatStateOf(100f) }
    var isDragging by remember { mutableStateOf(false) }
    var isResizing by remember { mutableStateOf(false) }
    var fontSize by remember { mutableFloatStateOf(10f) }
    var useBlackText by remember { mutableStateOf(false) }
    val scrollState = rememberScrollState()
    val coroutineScope = rememberCoroutineScope()

    // Auto scroll to bottom when content changes
    LaunchedEffect(scrollState.maxValue) {
        coroutineScope.launch {
            scrollState.animateScrollTo(scrollState.maxValue)
        }
    }

    Box(
        modifier = Modifier
            .offset { IntOffset(offsetX.roundToInt(), offsetY.roundToInt()) }
            .size(width = boxWidth.dp, height = boxHeight.dp)
            .background(Color.Transparent)
            .then(
                if (editMode) {
                    Modifier.pointerInput(Unit) {
                        detectDragGestures(
                            onDragStart = { isDragging = true },
                            onDrag = { change, dragAmount ->
                                offsetX += dragAmount.x
                                offsetY += dragAmount.y
                            },
                            onDragEnd = { isDragging = false }
                        )
                    }
                } else Modifier
            )
            .border(2.dp, if (isDragging || isResizing) Color.Red else Color.Transparent)
            .padding(8.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier.weight(1f).verticalScroll(scrollState),
                contentAlignment = Alignment.Center
            ) {
                val textColor = if (useBlackText) Color.Black else Color.White
                content(fontSize, textColor)
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
                    .height(if (editMode) Dp.Unspecified else 0.dp), // Reserve space when not in edit mode
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Slider(
                    value = fontSize,
                    onValueChange = { fontSize = it },
                    valueRange = 5f..30f,
                    colors = SliderDefaults.colors(
                        thumbColor = Color.Red,
                        activeTrackColor = Color(alpha = .9f, red = 0f, green = 0f, blue = 0f),
                        inactiveTrackColor = Color(alpha = 0.6f, red = 0f, green = 0f, blue = 0f)
                    ),
                    modifier = Modifier
                        .weight(1f) // Take up remaining space in the row
                        .padding(horizontal = 16.dp)
                        .alpha(if (editMode) 1f else 0f) // Adjust visibility when not in edit mode
                )
                Switch(
                    checked = useBlackText,
                    onCheckedChange = { useBlackText = it },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.Black,
                        uncheckedThumbColor = Color.White
                    ),
                    modifier = Modifier
                        .padding(start = 8.dp)
                        .alpha(if (editMode) 1f else 0f) // Adjust visibility when not in edit mode
                )
            }
        }
        if (editMode) {
            Box(
                modifier = Modifier
                    .size(16.dp)
                    .offset {
                        IntOffset(
                            boxWidth.roundToInt() - 16.dp.toPx().roundToInt(),
                            boxHeight.roundToInt() - 16.dp.toPx().roundToInt()
                        )
                    }
                    .background(Color.Red)
                    .pointerInput(Unit) {
                        detectDragGestures(
                            onDragStart = { isResizing = true },
                            onDrag = { change, dragAmount ->
                                boxWidth += dragAmount.x
                                boxHeight += dragAmount.y
                            },
                            onDragEnd = { isResizing = false }
                        )
                    }
                    .align(Alignment.BottomEnd)
            )
        }

    }
}

// This is the settings window while in-game when you hit the gear icon. (top left)
@Composable
fun PopUpWindow(
    expanded: Boolean,
    context: Context,
    onClose: () -> Unit,
    onToggleUI: () -> Unit,
    onToggleVibration: () -> Unit,
    onToggleMemoryInfo: () -> Unit,
    onToggleBatteryStatus: () -> Unit,
    onToggleLogcat: () -> Unit
) {
    val gradientColors = listOf(Color(0xFF42A5F5), Color(0xFF478DE0), Color(0xFF3F76D2), Color(0xFF3B5FBA))
    if (expanded) {
        Dialog(onDismissRequest = onClose) {
            Column(
                modifier = Modifier
                    .background(Color(alpha = 0.6f, red = 0f, green = 0f, blue = 0f), shape = RoundedCornerShape(8.dp))
                    .padding(16.dp)
            ) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3), // Three columns per row
                    modifier = Modifier
                        .padding(16.dp)
                        .fillMaxSize()
                ) {
                    items(6) { index -> // Adjust the number of items as needed
                        val (text, enabled) = when (index) {
                            0 -> "Close" to false
                            1 -> "Hide UI" to UIStateManager.isUIHidden
                            2 -> "Enable Vibration" to UIStateManager.isVibrationEnabled
                            3 -> "Memory\n Info" to UIStateManager.isMemoryInfoEnabled
                            4 -> "Battery Status" to UIStateManager.isBatteryStatusEnabled
                            5 -> "Logcat" to UIStateManager.isLoggingEnabled
                            else -> "" to false
                        }

                        Card(
                            onClick = {
                                when (index) {
                                    0 -> onClose()
                                    1 -> onToggleUI()
                                    2 -> onToggleVibration()
                                    3 -> onToggleMemoryInfo()
                                    4 -> onToggleBatteryStatus()
                                    5 -> onToggleLogcat()
                                }
                            },
                            modifier = Modifier
                                .padding(8.dp)
                                .fillMaxWidth()
                                .aspectRatio(1f) // Ensure circular shape
                                .border(1.dp, Color.Black, CircleShape)
                                .background(Brush.linearGradient(gradientColors), CircleShape),
                            shape = CircleShape,
                            colors = CardDefaults.cardColors(
                                containerColor = Color.Transparent // Override container color to transparent
                            ),
                            elevation = CardDefaults.cardElevation(4.dp)
                        ) {
                            Box(
                                modifier = Modifier.fillMaxSize()
                                .background(Brush.linearGradient(gradientColors), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = text,
                                    color = if (enabled) Color.Green else Color.Black,
                                    fontSize = 17.sp,
                                    textAlign = TextAlign.Center,
                                    style = TextStyle(
                                        shadow = Shadow(
                                            color = Color.Black,
                                            offset = Offset(2f, 2f),
                                            blurRadius = 4f
                                        )
                                    )
                                )
                            }
                        }
                    }
                }
            }
            // Conditionally display the "Exit to Launcher" button at the bottom center
            if (configureControls) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 250.dp),
                    contentAlignment = Alignment.BottomCenter
                ) {
                    Button(
                        onClick = { (context as? Activity)?.finish() }
                    ) {
                        Text("Exit to Launcher")
                    }
                }
            }
        }
    }
}

// This is the snap to grid for the UI buttons.
@Composable
fun GridOverlay(gridSize: Int, snapX: Float?, snapY: Float?, alpha: Float) {
    Canvas(modifier = Modifier.fillMaxSize()) {
        val width = size.width
        val height = size.height
        val lineColor = Color.LightGray.copy(alpha = alpha)
        val dotColor = Color.Red.copy(alpha = alpha)
        val highlightColor = Color.Red.copy(alpha = 1.0f)

        // Draw vertical lines
        for (x in 0 until width.toInt() step gridSize) {
            drawLine(
                color = lineColor,
                start = Offset(x.toFloat(), 0f),
                end = Offset(x.toFloat(), height),
                strokeWidth = 1.dp.toPx()
            )
        }

        // Draw horizontal lines
        for (y in 0 until height.toInt() step gridSize) {
            drawLine(
                color = lineColor,
                start = Offset(0f, y.toFloat()),
                end = Offset(width, y.toFloat()),
                strokeWidth = 1.dp.toPx()
            )
        }

        // Draw dots at intersections
        for (x in 0 until width.toInt() step gridSize) {
            for (y in 0 until height.toInt() step gridSize) {
                val color = if (snapX == x.toFloat() && snapY == y.toFloat()) highlightColor else dotColor
                drawCircle(
                    color = color,
                    radius = 2.dp.toPx(),
                    center = Offset(x.toFloat(), y.toFloat())
                )
            }
        }
    }
}
