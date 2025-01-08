package org.openmw.ui.overlay

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.view.inputmethod.InputMethodManager
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.Popup
import coil.compose.rememberAsyncImagePainter
import coil.request.ImageRequest
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.openmw.R
import org.openmw.ui.controls.DynamicButtonManager
import org.openmw.ui.controls.UIStateManager
import org.openmw.ui.controls.UIStateManager.configureControls
import org.openmw.ui.controls.UIStateManager.editMode
import org.openmw.ui.controls.UIStateManager.gridAlpha
import org.openmw.ui.controls.UIStateManager.gridSize
import org.openmw.ui.controls.UIStateManager.gridVisible
import org.openmw.ui.controls.UIStateManager.isCursorEnabled
import org.openmw.ui.controls.UIStateManager.menuAlpha
import org.openmw.ui.controls.UIStateManager.menuColor
import org.openmw.ui.controls.UIStateManager.tempIsUIHidden
import org.openmw.utils.GameFilesPreferences
import org.openmw.utils.LogEntry
import org.openmw.utils.TravelMenuPopup
import org.openmw.utils.getBatteryStatus
import org.openmw.utils.getMemoryInfo
import org.openmw.utils.getMessages
import org.openmw.utils.hasInternetPermission
import org.openmw.utils.sendKeyEvent
import org.openmw.utils.updateConsoleOutput
import kotlin.math.roundToInt

data class MemoryInfo(
    val totalMemory: String,
    val availableMemory: String,
    val usedMemory: String
)

@Composable
fun LogsBox(logs: StateFlow<List<LogEntry>>) {
    val logList by logs.collectAsState()
    val lazyListState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()

    // Auto scroll to bottom when content changes
    LaunchedEffect(logList.size) {
        if (logList.isNotEmpty()) {
            coroutineScope.launch {
                lazyListState.animateScrollToItem(logList.size - 1)
            }
        }
    }

    Box(
        modifier = Modifier
            .width(200.dp)
            .height(200.dp)  // Adjust height as needed
            .background(Color.Transparent)
            .padding(8.dp)
    ) {
        LazyColumn(state = lazyListState) {
            items(logList) { log ->
                Text(
                    text = log.message,
                    color = log.textColor,
                    fontSize = log.textSize.sp,
                    style = TextStyle(fontWeight = FontWeight.Normal)
                )
            }
        }
    }
}

@Composable
fun OverlayUI(
    context: Context,
    onKeyEvent: (Int) -> Unit,
    blurRadius: Dp = 6.dp,
    shadowColor: Color = Color.White.copy(alpha = 0.6f),
    scaleFactor:Float = 1.2f,
) {
    var expanded by remember { mutableStateOf(false) }
    var expanded2 by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val isUIHidden by GameFilesPreferences.loadUIState(context).collectAsState(initial = false)
    val iconGlowChecked by GameFilesPreferences.loadIconGlow(context).collectAsState(initial = true)
    val matchIconColorChecked by GameFilesPreferences.loadMatchIconColorState(context).collectAsState(initial = false)
    val newFeatureEnabledChecked by GameFilesPreferences.loadNewFeatureEnabledState(context).collectAsState(initial = false)
    var showWebView by remember { mutableStateOf(false) }
    val logMessages = remember { mutableStateOf("") }
    var consoleOutput by remember { mutableStateOf("") }
    val rotationAngle by animateFloatAsState(
        targetValue = if (expanded2) 360f else -360f, animationSpec = tween(1000),
        label = ""
    )

    // Define the update functions and assign them to the lambdas
    updateConsoleOutput = { newOutput ->
        consoleOutput += newOutput
    }
    sendKeyEvent = onKeyEvent

    // Memory Info LaunchedEffect
    LaunchedEffect(UIStateManager.isMemoryInfoEnabled) {
        while (UIStateManager.isMemoryInfoEnabled) {
            val memoryInfo = getMemoryInfo(context)

            UIStateManager.memoryInfoText = """            
            Total Device Memory: ${memoryInfo.totalMemory}
            Available Memory: ${memoryInfo.availableMemory}
            Total Used Memory: ${memoryInfo.usedMemory}
        """.trimIndent()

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
            //.border(1.dp, Color.Red)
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
                                scope.launch {
                                    GameFilesPreferences.saveUIState(context, !isUIHidden)
                                }
                            },
                            onToggleVibration = {
                                UIStateManager.isVibrationEnabled =
                                    !UIStateManager.isVibrationEnabled
                            },
                            onToggleMemoryInfo = {
                                UIStateManager.isMemoryInfoEnabled =
                                    !UIStateManager.isMemoryInfoEnabled
                            },
                            onToggleBatteryStatus = {
                                UIStateManager.isBatteryStatusEnabled =
                                    !UIStateManager.isBatteryStatusEnabled
                            },
                            onToggleLogcat = {
                                UIStateManager.isLoggingEnabled = !UIStateManager.isLoggingEnabled
                            }
                        )
                    }
                }
                Row(
                    modifier = Modifier.align(Alignment.TopEnd)
                ) {
                    Box(
                        modifier = Modifier.padding(top = 10.dp, start = 20.dp)
                    ) {
                        if (iconGlowChecked) {
                            Icon(
                                imageVector = Icons.Rounded.Settings,
                                contentDescription = null,
                                modifier = Modifier
                                    .size(30.dp)
                                    .scale(scaleFactor)
                                    .blur(blurRadius),
                                tint = shadowColor,
                            )
                        }
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = "Settings",
                            modifier = Modifier
                                .size(30.dp)
                                .rotate(rotationAngle),
                            tint = if (matchIconColorChecked) {
                                menuColor.copy(alpha = menuAlpha)
                            } else {
                                Color.Black
                            }
                        )
                    }
                    AnimatedVisibility(
                        visible = expanded2,
                        enter = expandHorizontally(animationSpec = tween(300)),
                        exit = shrinkHorizontally(animationSpec = tween(300))
                    ) {
                        Row(
                            verticalAlignment = Alignment.Top
                        ) {
                            DynamicButtonManager(
                                context = context,
                                onNewButtonAdded = { newButtonState ->
                                    UIStateManager.addButtonState(newButtonState)
                                }

                            )
                            if (!editMode && !configureControls) {
                                if (newFeatureEnabledChecked) {
                                    if (hasInternetPermission(context)) {
                                        IconButton(
                                            onClick = { showWebView = true }
                                        ) {
                                            val painter = rememberAsyncImagePainter(
                                                model = ImageRequest.Builder(LocalContext.current)
                                                    .data(R.drawable.map_24dp_e8eaed_fill0_wght400_grad0_opsz24)
                                                    .build()
                                            )
                                            if (iconGlowChecked) {
                                                Image(
                                                    painter = painter,
                                                    contentDescription = "World Map",
                                                    modifier = Modifier
                                                        .size(30.dp)
                                                        .scale(scaleFactor)
                                                        .blur(blurRadius),
                                                    colorFilter = ColorFilter.tint(shadowColor)
                                                )
                                            }
                                            Image(
                                                painter = painter,
                                                contentDescription = "World Map",
                                                modifier = Modifier.size(24.dp),
                                                colorFilter = if (matchIconColorChecked) {
                                                    ColorFilter.tint(menuColor.copy(alpha = menuAlpha))
                                                } else {
                                                    ColorFilter.tint(Color.Black)
                                                }
                                            )
                                        }
                                        if (showWebView) {
                                            WebViewComponent(
                                                url = "https://en.m.uesp.net/maps/mwmap/mwmap.shtml",
                                                onClose = { showWebView = false }
                                            )
                                        }
                                    }
                                }
                                IconButton(
                                    onClick = { showKeyboard(context) }
                                ) {
                                    val painter = rememberAsyncImagePainter(
                                        model = ImageRequest.Builder(LocalContext.current)
                                            .data(R.drawable.keyboard_24dp_e8eaed_fill0_wght400_grad0_opsz24)
                                            .build()
                                    )
                                    if (iconGlowChecked) {
                                        Image(
                                            painter = painter,
                                            contentDescription = "Show Keyboard",
                                            modifier = Modifier
                                                .size(30.dp)
                                                .scale(scaleFactor)
                                                .blur(blurRadius),
                                            colorFilter = ColorFilter.tint(shadowColor)
                                        )
                                    }
                                    Image(
                                        painter = painter,
                                        contentDescription = "Show Keyboard",
                                        modifier = Modifier.size(24.dp),
                                        colorFilter = if (matchIconColorChecked) {
                                            ColorFilter.tint(menuColor.copy(alpha = menuAlpha))
                                        } else {
                                            ColorFilter.tint(Color.Black)
                                        }
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        isCursorEnabled = !isCursorEnabled
                                        tempIsUIHidden = !tempIsUIHidden
                                    }
                                ) {
                                    val painter = rememberAsyncImagePainter(
                                        model = ImageRequest.Builder(LocalContext.current)
                                            .data(R.drawable.mouse_24dp_e8eaed_fill0_wght400_grad0_opsz24)
                                            .build()
                                    )
                                    if (iconGlowChecked) {
                                        Image(
                                            painter = painter,
                                            contentDescription = "Enable Cursor",
                                            modifier = Modifier
                                                .size(30.dp)
                                                .scale(scaleFactor)
                                                .blur(blurRadius),
                                            colorFilter = ColorFilter.tint(shadowColor)
                                        )
                                    }
                                    Image(
                                        painter = painter,
                                        contentDescription = "Enable Cursor",
                                        modifier = Modifier.size(24.dp),
                                        colorFilter = if (matchIconColorChecked) {
                                            ColorFilter.tint(menuColor.copy(alpha = menuAlpha))
                                        } else {
                                            ColorFilter.tint(Color.Black)
                                        }
                                    )
                                }
                                TravelMenuPopup(onKeyEvent = onKeyEvent)
                            }

                            if (editMode) {
                                IconButton(onClick = {
                                    gridVisible.value = !gridVisible.value
                                }) {
                                    val painter = rememberAsyncImagePainter(
                                        model = ImageRequest.Builder(LocalContext.current)
                                            .data(R.drawable.grid_3x3_24dp_e8eaed_fill0_wght400_grad0_opsz24)
                                            .build()
                                    )
                                    if (iconGlowChecked) {
                                        Image(
                                            painter = painter,
                                            contentDescription = "Toggle Grid Visibility",
                                            modifier = Modifier
                                                .size(30.dp)
                                                .scale(scaleFactor)
                                                .blur(blurRadius),
                                            colorFilter = ColorFilter.tint(shadowColor)
                                        )
                                    }
                                    Image(
                                        painter = painter,
                                        contentDescription = "Toggle Grid Visibility",
                                        modifier = Modifier.size(24.dp),
                                        colorFilter = if (matchIconColorChecked) {
                                            ColorFilter.tint(menuColor.copy(alpha = menuAlpha))
                                        } else {
                                            ColorFilter.tint(Color.Black)
                                        }
                                    )
                                }
                                IconButton(onClick = {
                                    gridSize.intValue = (gridSize.intValue % 100) + 10
                                }) {
                                    val painter = rememberAsyncImagePainter(
                                        model = ImageRequest.Builder(LocalContext.current)
                                            .data(R.drawable.grid_4x4_24dp_e8eaed_fill0_wght400_grad0_opsz24)
                                            .build()
                                    )
                                    if (iconGlowChecked) {
                                        Image(
                                            painter = painter,
                                            contentDescription = "Change Grid Size",
                                            modifier = Modifier
                                                .size(30.dp)
                                                .scale(scaleFactor)
                                                .blur(blurRadius),
                                            colorFilter = ColorFilter.tint(shadowColor)
                                        )
                                    }
                                    Image(
                                        painter = painter,
                                        contentDescription = "Change Grid Size",
                                        modifier = Modifier.size(24.dp),
                                        colorFilter = if (matchIconColorChecked) {
                                            ColorFilter.tint(menuColor.copy(alpha = menuAlpha))
                                        } else {
                                            ColorFilter.tint(Color.Black)
                                        }
                                    )
                                }
                                IconButton(onClick = {
                                    gridAlpha.floatValue =
                                        if (gridAlpha.floatValue == 0.25f) 0.5f else 0.25f
                                }) {
                                    val painter = rememberAsyncImagePainter(
                                        model = ImageRequest.Builder(LocalContext.current)
                                            .data(R.drawable.light_mode_24dp_e8eaed_fill0_wght400_grad0_opsz24)
                                            .build()
                                    )
                                    if (iconGlowChecked) {
                                        Image(
                                            painter = painter,
                                            contentDescription = "Change Grid Alpha",
                                            modifier = Modifier
                                                .size(30.dp)
                                                .scale(scaleFactor)
                                                .blur(blurRadius),
                                            colorFilter = ColorFilter.tint(shadowColor)
                                        )
                                    }
                                    Image(
                                        painter = painter,
                                        contentDescription = "Change Grid Alpha",
                                        modifier = Modifier.size(24.dp),
                                        colorFilter = if (matchIconColorChecked) {
                                            ColorFilter.tint(menuColor.copy(alpha = menuAlpha))
                                        } else {
                                            ColorFilter.tint(Color.Black)
                                        }
                                    )
                                }
                            }
                        }
                    }

                    IconButton(
                        onClick = { expanded2 = !expanded2 }
                    ) {
                        if (iconGlowChecked) {
                            @Suppress("DEPRECATION")
                            Icon(
                                imageVector = if (expanded2) Icons.Default.KeyboardArrowLeft else Icons.Default.KeyboardArrowRight,
                                contentDescription = null,
                                modifier = Modifier
                                    .size(30.dp)
                                    .scale(scaleFactor)
                                    .blur(blurRadius),
                                tint = shadowColor,
                            )
                        }
                        @Suppress("DEPRECATION")
                        Icon(
                            imageVector = if (expanded2) Icons.Default.KeyboardArrowLeft else Icons.Default.KeyboardArrowRight,
                            contentDescription = if (expanded2) "Collapse" else "Expand",
                            modifier = Modifier.size(30.dp),
                            tint = if (matchIconColorChecked) {
                                menuColor.copy(alpha = menuAlpha)
                            } else {
                                Color.Black
                            }
                        )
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
                DraggableBox() { fontSize, textColor ->
                    Text(
                        text = UIStateManager.memoryInfoText,
                        color = textColor,
                        fontSize = fontSize.sp
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                }
            }
            if (UIStateManager.isBatteryStatusEnabled) {
                DraggableBox() { fontSize, textColor ->
                    Text(
                        text = UIStateManager.batteryStatus,
                        color = textColor,
                        fontSize = fontSize.sp
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                }
            }
            if (UIStateManager.isLoggingEnabled) {
                DraggableBox() { fontSize, textColor ->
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

@Suppress("DEPRECATION")
fun showKeyboard(context: Context) {
    val inputMethodManager = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
    inputMethodManager.toggleSoftInput(InputMethodManager.SHOW_FORCED, 0)
}

@Composable
fun DraggableBox(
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
                            onDrag = { _, dragAmount ->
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
                            onDrag = { _, dragAmount ->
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
    val isUIHidden by GameFilesPreferences.loadUIState(context).collectAsState(initial = false)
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
                            1 -> "Hide UI" to isUIHidden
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

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebViewComponent(url: String, onClose: () -> Unit) {
    val context = LocalContext.current
    Popup(
        alignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .padding(1.dp)
                .fillMaxSize()
        ) {
            Column {
                Box(
                    modifier = Modifier.fillMaxWidth().background(color = Color.White),
                    contentAlignment = Alignment.TopEnd
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().background(color = Color.White),

                    ) {
                        IconButton(onClick = { showKeyboard(context) }) {
                            Icon(
                                imageVector = Icons.Default.KeyboardArrowUp,
                                contentDescription = "Show Keybaord"
                            )
                        }
                        IconButton(onClick = { onClose() }) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Close WebView"
                            )
                        }
                    }
                }

                AndroidView(factory = { context ->
                    WebView(context).apply {
                        settings.javaScriptEnabled = true
                        webViewClient = WebViewClient()
                        settings.setSupportZoom(true)
                        settings.loadWithOverviewMode = true
                        settings.useWideViewPort = true
                        settings.domStorageEnabled = true
                        settings.loadsImagesAutomatically = true
                        settings.allowContentAccess = true
                        settings.cacheMode= WebSettings.LOAD_NO_CACHE
                        loadUrl(url)
                    }
                })
            }
        }
    }
}
