package org.openmw.ui.controls

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Environment
import android.util.Log
import android.view.KeyEvent
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.*
import androidx.compose.material3.Button
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.Popup
import coil.compose.rememberAsyncImagePainter
import coil.compose.rememberImagePainter
import org.libsdl.app.SDLActivity
import org.libsdl.app.SDLActivity.onNativeKeyDown
import org.libsdl.app.SDLActivity.onNativeKeyUp
import org.openmw.Constants
import org.openmw.FileBrowser
import org.openmw.ui.controls.UIStateManager.configureControls
import org.openmw.ui.controls.UIStateManager.createdButtons
import org.openmw.ui.controls.UIStateManager.editMode
import org.openmw.ui.controls.UIStateManager.updateButtonState
import org.openmw.utils.vibrate
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.util.Locale
import kotlin.math.roundToInt


fun copyAndRenameImage(context: Context, sourceUri: Uri, destinationDir: File, buttonId: Int): File? {
    val contentResolver = context.contentResolver
    val inputStream: InputStream? = contentResolver.openInputStream(sourceUri)

    val destinationFile = File(destinationDir, "$buttonId.png")

    return if (inputStream != null) {
        val bitmap = BitmapFactory.decodeStream(inputStream)
        inputStream.close()

        if (!destinationDir.exists()) {
            destinationDir.mkdirs()
        }

        val outputStream = FileOutputStream(destinationFile)
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, outputStream)
        outputStream.close()

        destinationFile
    } else {
        null
    }
}

@Composable
fun CustomIconPickerButton(
    context: Context,
    buttonId: Int,
    buttonUri: MutableState<Uri?> // Accepting buttonUri as a parameter
) {
    var showFileBrowser by remember { mutableStateOf(false) }
    val buttonStates by UIStateManager.buttonStates.collectAsState()
    val buttonState = buttonStates[buttonId]

    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        val buttonAction = if (buttonState?.uri == null) {
            {
                showFileBrowser = true
            }
        } else {
            {
                buttonState.uri?.let { uri ->
                    val file = File(uri.path ?: "")
                    if (file.exists()) {
                        file.delete()
                        Log.d("ImageDelete", "Image deleted from: ${file.absolutePath}")
                    }
                }
                buttonUri.value = null
                val updatedState = buttonState.copy(uri = null)
                updateButtonState(buttonId, updatedState)
                UIStateManager.saveButtonState()
            }
        }

        val buttonText = if (buttonState?.uri == null) "Choose Icon" else "Remove Icon"
        val buttonTextColor = if (buttonState?.uri == null) Color.White else Color.Red

        Button(onClick = { buttonAction() }) {
            Text(buttonText, color = buttonTextColor)
        }

        buttonState?.uri?.let { uri ->
            val painter = rememberAsyncImagePainter(model = uri)
            Image(
                painter = painter,
                contentDescription = "Selected Image",
                modifier = Modifier
                    .size(100.dp)
                    .padding(8.dp)
            )
        }
    }

    if (showFileBrowser) {
        FileBrowserPopup(
            onDismiss = { showFileBrowser = false },
            onFileSelected = { file ->
                val destinationDir = File(Constants.USER_UI)
                if (!destinationDir.exists()) {
                    destinationDir.mkdirs()
                }
                val copiedFile = copyAndRenameImage(context, Uri.fromFile(file), destinationDir, buttonId)
                if (copiedFile != null) {
                    Log.d("ImageCopy", "Image copied to: ${copiedFile.absolutePath}")
                    UIStateManager.saveImageUri(buttonId, Uri.parse(copiedFile.absolutePath))
                    buttonUri.value = Uri.parse(copiedFile.absolutePath)
                    val updatedState = UIStateManager.buttonStates.value[buttonId]?.copy(uri = buttonUri.value)
                    updatedState?.let {
                        updateButtonState(buttonId, it)
                    }
                } else {
                    Log.e("ImageCopy", "Failed to copy image")
                }
            }
        )
    }
}

@Suppress("DEPRECATION")
fun isImageFile(file: File): Boolean {
    val imageExtensions = listOf("jpg", "jpeg", "png", "gif", "bmp", "webp")
    return file.extension.toLowerCase(Locale.getDefault()) in imageExtensions
}

@Composable
fun FileBrowserPopup(
    onDismiss: () -> Unit,
    onFileSelected: (File) -> Unit
) {
    val initialDirectory = File(Environment.getExternalStorageDirectory().toString())
    var currentDirectory by remember { mutableStateOf(initialDirectory) }
    val navigationHistory = remember { mutableStateListOf<File>() }
    val context = LocalContext.current

    Dialog(onDismissRequest = { onDismiss() }) {
        Surface(
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.wrapContentHeight(), color = Color.Black
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(text = "File Browser", style = MaterialTheme.typography.bodySmall, color = Color.White)
                    IconButton(onClick = { onDismiss() }) {
                        Icon(imageVector = Icons.Default.Clear, contentDescription = "Close", tint = Color.White)
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))

                // Current Directory Path
                Text(text = "Current Directory: ${currentDirectory.path}", style = MaterialTheme.typography.bodySmall, color = Color.White)
                Spacer(modifier = Modifier.height(8.dp))

                // Back Button
                if (navigationHistory.isNotEmpty()) {
                    Button(onClick = {
                        val previousDirectory = navigationHistory.removeLastOrNull()
                        if (previousDirectory != null) {
                            currentDirectory = previousDirectory
                        }
                    }) {
                        Text("Back")
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
                FileBrowser(
                    directory = currentDirectory,
                    onFileClick = { file ->
                        if (isImageFile(file)) {
                            onFileSelected(file)
                            onDismiss()
                        } else {
                            Toast.makeText(context, "Please select an image file", Toast.LENGTH_SHORT).show()
                        }
                    },
                    onNavigate = { newDirectory ->
                        navigationHistory.add(currentDirectory)
                        currentDirectory = newDirectory
                    }
                )
                Spacer(modifier = Modifier.height(8.dp))
            }
        }
    }
}

@Suppress("DEPRECATION")
@Composable
fun ResizableDraggableButton(
    context: Context,
    id: Int,
    keyCode: Int,
    onDelete: (Int) -> Unit
) {
    val buttonStates by UIStateManager.buttonStates.collectAsState()
    val buttonState = buttonStates[id]
    val infiniteTransition = rememberInfiniteTransition(label = "")
    val rotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ), label = ""
    )

    buttonState?.let { state ->
        var buttonSize = remember { mutableStateOf(state.size.dp) }
        var offset by remember { mutableStateOf(IntOffset.Zero) }
        var isPressed by remember { mutableStateOf(false) }
        val buttonColor = remember { mutableStateOf(state.color.toColor()) }
        var buttonAlpha by remember { mutableFloatStateOf(state.alpha) }
        var showControlsPopup by remember { mutableStateOf(false) }
        val density = LocalDensity.current
        val visible = UIStateManager.visible
        var isDragging = remember { mutableStateOf(false) }
        var isToggle = remember { mutableStateOf(false) }
        var offsetX = remember { mutableFloatStateOf(state.offsetX) }
        var offsetY = remember { mutableFloatStateOf(state.offsetY) }
        var snapX = remember { mutableStateOf<Float?>(null) }
        var snapY = remember { mutableStateOf<Float?>(null) }
        val painter: Painter? = state.uri?.let { rememberImagePainter(it) }
        val buttonUri = remember { mutableStateOf(state.uri) } // Handling URI state

        val saveState = {
            val updatedState = state.copy(
                size = buttonSize.value.value,
                offsetX = offsetX.floatValue,
                offsetY = offsetY.floatValue,
                color = buttonColor.value.toColorString(),
                alpha = buttonAlpha,
                uri = buttonUri.value
            )
            updateButtonState(buttonState.id, updatedState)
            UIStateManager.saveButtonState()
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
                    .size(buttonSize.value)
                    .background(Color.Transparent)
                    //.border(2.dp, Color.Blue)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(buttonSize.value)
                        .background(Color.Transparent)
                        //.border(2.dp, Color.Yellow)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .offset {
                                IntOffset(
                                    offsetX.floatValue.roundToInt(),
                                    offsetY.floatValue.roundToInt()
                                )
                            }
                            .border(
                                2.dp,
                                if (isDragging.value && painter == null) Color.Red else if (painter == null) Color.Black else Color.Transparent,
                                shape = CircleShape
                            )
                            .size(buttonSize.value)
                            .then(
                                if (editMode) {
                                    Modifier.pointerInput(Unit) {
                                        detectDragGestures(
                                            onDragStart = { isDragging.value = true },
                                            onDrag = { change, dragAmount ->
                                                change.consume()
                                                offsetX.floatValue += dragAmount.x
                                                offsetY.floatValue += dragAmount.y

                                                // Calculate snap points with current grid size
                                                val currentGridSize = UIStateManager.gridSize.intValue
                                                snapX.value = ((offsetX.floatValue / currentGridSize).roundToInt() * currentGridSize).toFloat()
                                                snapY.value = ((offsetY.floatValue / currentGridSize).roundToInt() * currentGridSize).toFloat()

                                            },
                                            onDragEnd = {
                                                isDragging.value = false
                                                // Snap to nearest grid
                                                val currentGridSize = UIStateManager.gridSize.intValue
                                                offsetX.floatValue = ((offsetX.floatValue / currentGridSize).roundToInt() * currentGridSize).toFloat()
                                                offsetY.floatValue = ((offsetY.floatValue / currentGridSize).roundToInt() * currentGridSize).toFloat()


                                                saveState()
                                            },
                                            onDragCancel = {
                                                isDragging.value = false
                                            }
                                        )
                                    }
                                } else Modifier
                            )
                    ) {
                        // Main button
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    if (painter != null) {
                                        Color.Transparent
                                    } else {
                                        if (isPressed) buttonColor.value.copy(alpha = 1.0f) else buttonColor.value.copy(
                                            alpha = buttonAlpha
                                        )
                                    },
                                    shape = CircleShape
                                )
                                .pointerInput(Unit) {
                                    awaitPointerEventScope {
                                        if (!configureControls) {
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
                                                    // Handle the onPress event
                                                    if (keyCode == KeyEvent.KEYCODE_SHIFT_LEFT || keyCode == KeyEvent.KEYCODE_SHIFT_RIGHT ||
                                                        keyCode == KeyEvent.KEYCODE_ALT_LEFT || keyCode == KeyEvent.KEYCODE_ALT_RIGHT ||
                                                        keyCode == KeyEvent.KEYCODE_CTRL_LEFT || keyCode == KeyEvent.KEYCODE_CTRL_RIGHT
                                                    ) {
                                                        isPressed = !isPressed
                                                        if (isPressed) {
                                                            onNativeKeyDown(keyCode)
                                                            isToggle.value = true
                                                        } else {
                                                            isToggle.value = false
                                                            onNativeKeyUp(keyCode)
                                                        }
                                                    } else {
                                                        onNativeKeyDown(keyCode)
                                                        onNativeKeyUp(keyCode)
                                                    }
                                                    if (keyCode == KeyEvent.KEYCODE_Z) {
                                                        onNativeKeyDown(keyCode)
                                                        onNativeKeyDown(KeyEvent.KEYCODE_ENTER)
                                                        if (UIStateManager.isScaleView) {
                                                            TODO()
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
                                                            // Consider it a tap if dragging did not start
                                                            if (!draggingStarted) {
                                                                Log.d(
                                                                    "TapEvent",
                                                                    "Tap detected at x: $startX, y: $startY"
                                                                )
                                                            }

                                                            // End the drag event if the pointer is released
                                                            draggingStarted = false
                                                            break
                                                        }
                                                    }

                                                    // End the press event
                                                    if (keyCode == KeyEvent.KEYCODE_SHIFT_LEFT || keyCode == KeyEvent.KEYCODE_SHIFT_RIGHT ||
                                                        keyCode == KeyEvent.KEYCODE_ALT_LEFT || keyCode == KeyEvent.KEYCODE_ALT_RIGHT ||
                                                        keyCode == KeyEvent.KEYCODE_CTRL_LEFT || keyCode == KeyEvent.KEYCODE_CTRL_RIGHT
                                                    ) {
                                                        // Do nothing for SHIFT or ALT keys as they toggle
                                                    } else {
                                                        onNativeKeyUp(keyCode)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                },

                            contentAlignment = Alignment.Center
                        ) {
                            if (painter != null) {
                                Image(
                                    painter = painter,
                                    contentDescription = null,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .alpha(buttonAlpha),
                                    colorFilter = if (isToggle.value) {
                                        ColorFilter.tint(buttonColor.value.copy(alpha = 1.0f))
                                    } else {
                                        ColorFilter.tint(buttonColor.value.copy(alpha = buttonAlpha))
                                    }
                                )
                            }
                            else if (true) {
                                Text(
                                    text = keyCodeToChar(keyCode),
                                    color = Color.White,
                                    modifier = Modifier.align(Alignment.Center)
                                )
                            }
                            if (editMode) {
                                Text(
                                    text = "ID: $id, Key: ${keyCodeToChar(keyCode)}",
                                    color = Color.White
                                )
                            }
                        }
                        if (editMode) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .size(30.dp)
                                    .background(Color.Black, shape = CircleShape)
                                    .clickable { showControlsPopup = true }
                                    .border(2.dp, Color.DarkGray, shape = CircleShape),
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
                                                .border(
                                                    2.dp,
                                                    Color.White,
                                                    shape = RoundedCornerShape(8.dp)
                                                )
                                                .pointerInput(Unit) {
                                                    detectDragGestures { change, dragAmount ->
                                                        change.consume()
                                                        offset = IntOffset(
                                                            offset.x + dragAmount.x.roundToInt(),
                                                            offset.y + dragAmount.y.roundToInt()
                                                        )
                                                    }
                                                }
                                                .verticalScroll(rememberScrollState())
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(16.dp)
                                            ) {
                                                Text(text = "ID: $id, Key: ${keyCodeToChar(keyCode)}", color = Color.White)
                                                Text(
                                                    text = "Size: ${buttonSize.value}",
                                                    color = Color.White
                                                )
                                                Spacer(modifier = Modifier.width(2.dp))
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    // + button
                                                    Box(
                                                        modifier = Modifier
                                                            .size(30.dp)
                                                            .background(
                                                                Color.Black,
                                                                shape = CircleShape
                                                            )
                                                            .clickable {
                                                                buttonSize.value += 10.dp
                                                                saveState()
                                                            }
                                                            .border(
                                                                2.dp,
                                                                Color.White,
                                                                shape = CircleShape
                                                            ),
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
                                                            .background(
                                                                Color.Black,
                                                                shape = CircleShape
                                                            )
                                                            .clickable {
                                                                buttonSize.value -= 10.dp
                                                                if (buttonSize.value < 50.dp) buttonSize.value =
                                                                    30.dp // Minimum size
                                                                saveState()
                                                            }
                                                            .border(
                                                                2.dp,
                                                                Color.White,
                                                                shape = CircleShape
                                                            ),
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
                                                            .background(
                                                                Color.Red,
                                                                shape = CircleShape
                                                            )
                                                            .clickable {
                                                                //onDelete(id)
                                                                UIStateManager.removeButtonState(buttonState.id, context)
                                                                createdButtons.removeIf { it.id == buttonState.id }
                                                            }
                                                            .border(
                                                                2.dp,
                                                                Color.White,
                                                                shape = CircleShape
                                                            ),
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
                                                Text(
                                                    "Pick a color and set alpha",
                                                    color = Color.White
                                                )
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
                                                                .background(
                                                                    color,
                                                                    shape = CircleShape
                                                                )
                                                                .clickable {
                                                                    buttonColor.value = color
                                                                }
                                                        )
                                                    }
                                                }
                                                Spacer(modifier = Modifier.height(16.dp))
                                                Text("Select Custom Icon", color = Color.White)
                                                CustomIconPickerButton(context = context, buttonId = id, buttonUri = buttonUri)
                                                Spacer(modifier = Modifier.height(2.dp))
                                                if (buttonState.uri != null) {
                                                    Text(
                                                        "Icon Selected: ${buttonState.uri}",
                                                        color = Color.White
                                                    )
                                                }
                                                Spacer(modifier = Modifier.height(2.dp))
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
                                                    Button(onClick = {
                                                        showControlsPopup = false
                                                    }) {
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
