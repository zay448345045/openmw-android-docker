package org.openmw.ui.overlay

import android.util.Log
import android.view.KeyEvent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.libsdl.app.SDLActivity
import org.openmw.Constants
import org.openmw.ui.controls.UIStateManager.editMode
import org.openmw.ui.controls.UIStateManager.isRadialMenuExpanded
import org.openmw.ui.controls.keyCodeToChar
import org.openmw.utils.GameFilesPreferences
import org.openmw.utils.GameFilesPreferences.getSelectedAnimation
import org.openmw.utils.GameFilesPreferences.saveRadial
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

@Serializable
data class ButtonConfig(val keyCode: Int, val label: String, val position: Int)

@Composable
fun ExpandableCircleButton() {
    val expandedSize = 300.dp
    var showKeyDialog by remember { mutableStateOf(false) }
    var usedKeys by remember { mutableStateOf(listOf<Int>()) }
    val animationDuration = 500
    val size by animateDpAsState(
        targetValue = if (isRadialMenuExpanded) expandedSize else 60.dp,
        animationSpec = tween(durationMillis = animationDuration), label = ""
    )

    // Empty mutable state for sections
    val sections = remember { mutableStateListOf<Pair<String, () -> Unit>>() }

    fun saveButtons() {
        try {
            val buttonConfigs = sections.mapIndexed { index, (label, _) ->
                ButtonConfig(
                    keyCode = labelToKeyCode(label),
                    label = label,
                    position = index // Save the current position
                )
            }

            val json = Json.encodeToString(buttonConfigs)
            val file = File("${Constants.USER_UI}/button_configs.json")
            FileOutputStream(file).use { output ->
                output.write(json.toByteArray())
            }
        } catch (e: Exception) {
            Log.e("ExpandableCircleButton", "Error saving buttons to file", e)
        }
    }

    // Function to load saved buttons from SharedPreferences
    fun loadSavedButtons(): List<ButtonConfig>? {
        return try {
            val file = File("${Constants.USER_UI}/button_configs.json")
            if (file.exists()) {
                val json = FileInputStream(file).use { input ->
                    input.bufferedReader().use { it.readText() }
                }
                Json.decodeFromString<List<ButtonConfig>>(json)
            } else {
                null
            }
        } catch (e: Exception) {
            Log.e("ExpandableCircleButton", "Error loading buttons from file", e)
            null
        }
    }

    fun clearSavedButtons() {
        try {
            val file = File("${Constants.USER_UI}/button_configs.json")
            if (file.exists()) {
                file.delete()
            }
            sections.clear()
            usedKeys = emptyList()
        } catch (e: Exception) {
            Log.e("ExpandableCircleButton", "Error clearing saved buttons", e)
        }
    }

    fun moveButton(fromIndex: Int, toIndex: Int) {
        if (fromIndex in sections.indices && toIndex in sections.indices) {
            val item = sections.removeAt(fromIndex)
            sections.add(toIndex, item)
            saveButtons()
        }
    }

    fun addSection(keyCode: Int, label: String? = null, save: Boolean = true) {
        val buttonLabel = label ?: keyCodeToChar(keyCode)
        val action = {
            SDLActivity.onNativeKeyDown(keyCode)
            SDLActivity.onNativeKeyUp(keyCode)
        }
        sections.add(buttonLabel to action)

        if (save) {
            usedKeys = usedKeys + keyCode
            saveButtons()
        }
    }

    LaunchedEffect(Unit) {
        loadSavedButtons()?.forEach { config ->
            addSection(config.keyCode, config.label, false)
        }
        // Update used keys after loading
        usedKeys = sections.map { (label, _) -> labelToKeyCode(label) }.filter { it != -1 }
    }

    val radius = expandedSize / 2

    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(Color.Transparent)
            .clickable { isRadialMenuExpanded = false },
        contentAlignment = Alignment.Center
    ) {
        if (isRadialMenuExpanded) {
            if (sections.isNotEmpty()) {
                PieChart(
                    sections = sections,
                    radius = radius,
                    onSectionClick = { index ->
                        if (index == sections.size) {
                            showKeyDialog = true
                        } else {
                            sections[index].second.invoke()
                            isRadialMenuExpanded = false
                        }
                    },
                    onAddButtonClick = { showKeyDialog = true }
                )
            } else {
                // Show add button when no sections exist
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.DarkGray.copy(alpha = 0.3f), CircleShape)
                        .clickable { showKeyDialog = !showKeyDialog },
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = "No buttons added",
                            color = Color.White,
                            fontSize = 16.sp,
                            modifier = Modifier.padding(bottom = 8.dp)
                        )
                        Button(
                            onClick = { showKeyDialog = true },
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent),
                            modifier = Modifier.size(60.dp)
                        ) {
                            Icon(
                                Icons.Default.Add,
                                contentDescription = "Add button",
                                tint = Color.White,
                                modifier = Modifier.size(40.dp)
                            )
                        }
                        Text(
                            text = "Tap + to add a button",
                            color = Color.White,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                    }
                }
            }
        }
    }

    if (showKeyDialog) {
        SimpleKeySelectionDialog(
            onKeySelected = { keyCode ->
                addSection(keyCode)
                usedKeys = usedKeys + keyCode
                showKeyDialog = false
            },
            onDismiss = { showKeyDialog = false },
            usedKeys = usedKeys
        )
    }
}

@Composable
fun PieChart(
    sections: List<Pair<String, () -> Unit>>,
    radius: Dp,
    onSectionClick: (Int) -> Unit,
    onAddButtonClick: () -> Unit
) {
    val radiusPx = with(LocalDensity.current) { radius.toPx() }

    // Dynamically increase ring size if more than 7 sections
    val ringMultiplier = if (sections.size <= 7) 1.0f else 1.4f
    val adjustedRadiusPx = radiusPx * ringMultiplier
    val angleStep = 360f / sections.size

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        // Center "+" button
        Button(
            onClick = onAddButtonClick,
            shape = CircleShape,
            colors = ButtonDefaults.buttonColors(containerColor = Color.Blue),
            modifier = Modifier.size(radius / 2.0f)
        ) {
            Icon(
                Icons.Default.Add,
                contentDescription = "Add button",
                tint = Color.White,
                modifier = Modifier.size(24.dp)
            )
        }

        // Section buttons in a single ring
        sections.forEachIndexed { index, (label, _) ->
            val angle = (angleStep * index - 90) * PI / 180
            val x = cos(angle) * adjustedRadiusPx / 1.8f
            val y = sin(angle) * adjustedRadiusPx / 1.8f
            SectionButton(x, y, radius, label) { onSectionClick(index) }
        }
    }
}

@Composable
private fun SectionButton(
    x: Double,
    y: Double,
    radius: Dp,
    label: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .offset { IntOffset(x.roundToInt(), y.roundToInt()) }
            .size(radius / 2.5f)
            .background(Color.DarkGray.copy(alpha = 0.9f), CircleShape)
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = Color.White,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(4.dp)
        )
    }
}

@Composable
fun SimpleKeySelectionDialog(
    onKeySelected: (Int) -> Unit,
    onDismiss: () -> Unit,
    usedKeys: List<Int>
) {
    val tabTitles = listOf("F1 - 12", "A - Z", "0-9", "Extra")
    var selectedTabIndex by remember { mutableStateOf(0) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = Color(0xFF2C2C2C),
            modifier = Modifier
                .wrapContentHeight()
        ) {
            Column(modifier = Modifier.padding(8.dp)) {
                Text(
                    text = "Select a Key",
                    style = MaterialTheme.typography.titleLarge,
                    color = Color.White,
                    modifier = Modifier.padding(bottom = 8.dp)
                )

                TabRow(
                    selectedTabIndex = selectedTabIndex,
                    containerColor = Color.DarkGray,
                    contentColor = Color.White
                ) {
                    tabTitles.forEachIndexed { index, title ->
                        Tab(
                            selected = selectedTabIndex == index,
                            onClick = { selectedTabIndex = index },
                            text = { Text(title) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                when (selectedTabIndex) {
                    0 -> {
                        val availableFunctionKeys = (1..12).filter {
                            val keyCode = KeyEvent.KEYCODE_F1 + it - 1
                            keyCode !in usedKeys
                        }

                        LazyVerticalGrid(
                            columns = GridCells.Fixed(4),
                            modifier = Modifier.wrapContentHeight()
                        ) {
                            availableFunctionKeys.forEach { fNumber ->
                                val keyCode = KeyEvent.KEYCODE_F1 + fNumber - 1
                                item {
                                    KeyButton(
                                        label = "F$fNumber",
                                        onClick = { onKeySelected(keyCode) }
                                    )
                                }
                            }
                        }
                    }

                    1 -> {
                        val availableChars = ('A'..'Z').filter {
                            val keyCode = KeyEvent.KEYCODE_A + (it - 'A')
                            keyCode !in usedKeys
                        }

                        LazyVerticalGrid(
                            columns = GridCells.Fixed(5),
                            modifier = Modifier.fillMaxHeight(0.8f)
                        ) {
                            availableChars.forEach { char ->
                                val keyCode = KeyEvent.KEYCODE_A + (char - 'A')
                                item {
                                    KeyButton(
                                        label = char.toString(),
                                        onClick = { onKeySelected(keyCode) }
                                    )
                                }
                            }
                        }
                    }

                    2 -> {
                        val availableNumbers = (0..9).filter {
                            val keyCode = KeyEvent.KEYCODE_0 + it
                            keyCode !in usedKeys
                        }

                        LazyVerticalGrid(
                            columns = GridCells.Fixed(4),
                            modifier = Modifier.wrapContentHeight()
                        ) {
                            availableNumbers.forEach { number ->
                                val keyCode = KeyEvent.KEYCODE_0 + number
                                item {
                                    KeyButton(
                                        label = number.toString(),
                                        onClick = { onKeySelected(keyCode) }
                                    )
                                }
                            }
                        }
                    }

                    3 -> {
                        val specialKeys = listOf(
                            KeyEvent.KEYCODE_SPACE to "Space",
                            KeyEvent.KEYCODE_ENTER to "Enter",
                            KeyEvent.KEYCODE_ESCAPE to "Esc",
                            KeyEvent.KEYCODE_TAB to "Tab",
                            KeyEvent.KEYCODE_GRAVE to "`"
                        ).filter { (keyCode, _) -> keyCode !in usedKeys }

                        LazyVerticalGrid(
                            columns = GridCells.Fixed(3),
                            modifier = Modifier.wrapContentHeight()
                        ) {
                            specialKeys.forEach { (keyCode, label) ->
                                item {
                                    KeyButton(
                                        label = label,
                                        onClick = { onKeySelected(keyCode) }
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                Button(
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = Color.Red)
                ) {
                    Text("Cancel")
                }
            }
        }
    }
}

@Composable
fun HiddenMenu(
    containerWidth: Float,
    containerHeight: Float,
    offsetXRadial: Float,
    offsetYRadial: Float
) {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        val context = LocalContext.current
        val coroutineScope = rememberCoroutineScope()
        val isDragging = remember { mutableStateOf(false) }
        val selectedAnimation by getSelectedAnimation(context).collectAsState(initial = "None")
        val animations = getAnimations().toMutableMap().apply { put("None", EnterTransition.None to ExitTransition.None) }
        val (currentEnterAnimation, currentExitAnimation) = animations[selectedAnimation] ?: (animations["None"] ?: error("Default animation not found"))

        val isUIHidden by GameFilesPreferences.loadUIState(context).collectAsState(initial = false)
        val relativeOffsetX = remember { mutableStateOf(offsetXRadial / containerWidth) }
        val relativeOffsetY = remember { mutableStateOf(offsetYRadial / containerHeight) }
        val infiniteTransition = rememberInfiniteTransition(label = "")
        val rotation by infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 3000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ), label = ""
        )

        // Update relative offsets when scroll offsets change
        LaunchedEffect(offsetXRadial, offsetYRadial) {
            relativeOffsetX.value = offsetXRadial / containerWidth
            relativeOffsetY.value = offsetYRadial / containerHeight
        }

        fun saveOffsets() {
            coroutineScope.launch {
                saveRadial(context,
                    relativeOffsetX.value * containerWidth,
                    relativeOffsetY.value * containerHeight
                )
            }
        }

        AnimatedVisibility(
            visible = !isUIHidden,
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
                        if (isDragging.value) Color.Red else Color.Transparent, shape = CircleShape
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
                Button(
                    onClick = { isRadialMenuExpanded = !isRadialMenuExpanded },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.Transparent,
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .size(60.dp)
                        .border(
                            width = 2.dp,
                            color = Color.Black.copy(alpha = 0.5f),
                            shape = CircleShape
                        )
                ) {
                    Icon(
                        Icons.Default.Menu,
                        contentDescription = "Expand menu",
                        tint = Color.White
                    )
                }
            }
        }
    }
}

@Composable
fun KeyButton(label: String, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        shape = CircleShape,
        colors = ButtonDefaults.buttonColors(containerColor = Color.LightGray),
        modifier = Modifier
            .size(60.dp)
            .padding(1.dp)
    ) {
        Text(
            text = label,
            color = Color.Black,
            fontWeight = FontWeight.Bold,
            style = TextStyle(
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Serif
            )
        )
    }
}

private fun labelToKeyCode(label: String): Int {
    return when {
        label.startsWith("F") && label.length > 1 -> {
            val fNumber = label.substring(1).toIntOrNull()
            if (fNumber != null && fNumber in 1..12) {
                KeyEvent.KEYCODE_F1 + (fNumber - 1)
            } else {
                -1
            }
        }
        label == "Shift-L" -> KeyEvent.KEYCODE_SHIFT_LEFT
        label == "Shift-R" -> KeyEvent.KEYCODE_SHIFT_RIGHT
        label == "Ctrl-L" -> KeyEvent.KEYCODE_CTRL_LEFT
        label == "Ctrl-R" -> KeyEvent.KEYCODE_CTRL_RIGHT
        label == "Alt-L" -> KeyEvent.KEYCODE_ALT_LEFT
        label == "Alt-R" -> KeyEvent.KEYCODE_ALT_RIGHT
        label == "Space" -> KeyEvent.KEYCODE_SPACE
        label == "Escape" -> KeyEvent.KEYCODE_ESCAPE
        label == "Enter" -> KeyEvent.KEYCODE_ENTER
        label == "Grave" -> KeyEvent.KEYCODE_GRAVE
        label == "Tab" -> KeyEvent.KEYCODE_TAB
        label.length == 1 && label[0].isLetter() -> {
            KeyEvent.KEYCODE_A + (label[0].uppercaseChar() - 'A')
        }
        label.length == 1 && label[0].isDigit() -> {
            KeyEvent.KEYCODE_0 + (label[0] - '0')
        }
        else -> -1
    }
}
