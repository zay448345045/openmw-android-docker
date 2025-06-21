package org.openmw.ui.controls

import android.util.Log
import android.view.KeyCharacterMap
import android.view.KeyEvent
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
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
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.view.KeyEventDispatcher.dispatchKeyEvent
import kotlinx.coroutines.delay
import org.libsdl.app.SDLActivity.nativeCommitText
import org.libsdl.app.SDLActivity.onNativeKeyDown
import org.libsdl.app.SDLActivity.onNativeKeyUp
import org.openmw.EngineActivity
import org.openmw.ui.controls.UIStateManager.editMode
import org.openmw.utils.GameFilesPreferences
import org.openmw.utils.TranslateText
import org.openmw.utils.sendKeyEvent
import kotlin.math.roundToInt
import kotlin.random.Random

object UIKeyboard {
    var showVKB by mutableStateOf(false)
    var VirtualKB by mutableStateOf(true)
    var isShiftPressed by mutableStateOf(false)
    var isCapsLock by mutableStateOf(false)
    var themeMode by mutableStateOf("lightMode")
    var backLight by mutableFloatStateOf(1f)
}

fun cycleBackLight() {
    UIKeyboard.backLight = when (UIKeyboard.backLight) {
        1f -> 0.75f
        0.75f -> 0.50f
        0.50f -> 0.25f
        0.25f -> 1f
        else -> 1f // fallback for unexpected values
    }
}

@Composable
fun VirtualKeyboard() {
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }
    var showSettingsDialog by remember { mutableStateOf(false) }
    var boxHeight by remember { mutableFloatStateOf(200f) }
    var boxWidth by remember { mutableFloatStateOf(700f) }
    var expanded by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    var isDragging by remember { mutableStateOf(false) }
    var isResizing by remember { mutableStateOf(false) }



    Column(
        modifier = Modifier

            .offset { IntOffset(offsetX.roundToInt(), offsetY.roundToInt()) }
            .then(
                Modifier.pointerInput(Unit) {
                    detectDragGestures(
                        onDragStart = { },
                        onDrag = { _, dragAmount ->
                            offsetX += dragAmount.x
                            offsetY += dragAmount.y
                        },
                        onDragEnd = { }
                    )
                }
            )
    ) {
        // Define the colors for the RGB effect
        val colors = listOf(
            Color.Red, Color.Green, Color.Blue
        )
        // Animation state
        var colorIndex by remember { mutableIntStateOf(0) }
        var nextColorIndex by remember { mutableIntStateOf(1) }
        var fraction by remember { mutableFloatStateOf(0f) }

        // Launch a coroutine to gradually change the color fraction
        LaunchedEffect(Unit) {
            while (true) {
                delay(20)  // Adjust delay for smoother transition
                fraction += 0.01f
                if (fraction >= 1f) {
                    fraction = 0f
                    colorIndex = nextColorIndex
                    nextColorIndex = (nextColorIndex + 1) % colors.size
                }
            }
        }

        // Custom lerp function for Color
        fun customLerp(start: Color, end: Color, fraction: Float): Color {
            return androidx.compose.ui.graphics.lerp(start, end, fraction.coerceIn(0f, 1f))
        }

        // Function to get the current color based on fraction
        fun getCurrentColor(offset: Float): Color {
            return customLerp(colors[colorIndex], colors[nextColorIndex], fraction + offset)
        }

        // Function to create rows of boxes with sizes
        @Composable
        fun createRow(
            charsNormal: List<String>,
            sizes: List<Modifier>
        ) {
            val context = LocalContext.current
            val translationChecked by GameFilesPreferences.loadTranslationState(context).collectAsState(initial = false)
            //KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_1)

            val mKeyCharacterMap = KeyCharacterMap.load(KeyCharacterMap.VIRTUAL_KEYBOARD)
            Box(
                modifier = Modifier
                    .width((boxHeight.dp / 5) * 17.5f)
            ) {
                Row {
                    charsNormal.zip(sizes).forEach { (char, sizeModifier) ->
                        val keyEvent = mKeyCharacterMap.getEvents(char.toCharArray())
                        val offset = Random.nextFloat() * 0.5f  // Random offset for wave effect
                        val animatedColor by animateColorAsState(
                            targetValue = getCurrentColor(offset)
                        )
                        Box(
                            modifier = sizeModifier
                                .background(Color.Black.copy(0.25f))
                                .border(
                                    2.dp,
                                    when (UIKeyboard.themeMode) {
                                        "darkMode" -> if (UIKeyboard.backLight == 1f) Color.Black else Color.Black.copy(alpha = UIKeyboard.backLight)
                                        "lightMode" -> if (UIKeyboard.backLight == 1f) Color.White else Color.White.copy(alpha = UIKeyboard.backLight)
                                        "RGB" -> if (UIKeyboard.backLight == 1f) animatedColor else animatedColor.copy(alpha = UIKeyboard.backLight)
                                        "gold" -> if (UIKeyboard.backLight == 1f) Color(202, 165, 96) else Color(202, 165, 96).copy(alpha = UIKeyboard.backLight)
                                        else -> if (UIKeyboard.backLight == 1f) Color.LightGray else Color.LightGray.copy(alpha = UIKeyboard.backLight)
                                    }
                                )
                                /*
                                .pointerInput(Unit) {
                                    if (char == "SHIFT") {
                                        awaitPointerEventScope {
                                            var downFrom = 0L
                                            while (true) {
                                                val event = awaitPointerEvent()
                                                val down =
                                                    event.changes.firstOrNull()?.pressed == true
                                                if (down) {
                                                    downFrom = System.currentTimeMillis()
                                                    UIKeyboard.isShiftPressed = true
                                                }
                                                UIKeyboard.isShiftPressed = false
                                            }
                                        }
                                    }
                                }

                                 */
                                .clickable {
                                    when (char) {
                                        "⚙" -> showSettingsDialog = true
                                        "ALPHA" -> { cycleBackLight() }
                                        "␣" -> sendKeyEvent(KeyEvent.KEYCODE_SPACE)
                                        "`" -> sendKeyEvent(KeyEvent.KEYCODE_GRAVE)
                                        "TAB" -> sendKeyEvent(KeyEvent.KEYCODE_TAB)
                                        "⌫" -> sendKeyEvent(KeyEvent.KEYCODE_DEL)
                                        "⏎" -> sendKeyEvent(KeyEvent.KEYCODE_ENTER)
                                        "↑" -> sendKeyEvent(KeyEvent.KEYCODE_DPAD_UP)
                                        "↓" -> sendKeyEvent(KeyEvent.KEYCODE_DPAD_DOWN)
                                        "→" -> sendKeyEvent(KeyEvent.KEYCODE_DPAD_RIGHT)
                                        "←" -> sendKeyEvent(KeyEvent.KEYCODE_DPAD_LEFT)
                                        "CAPS" -> {
                                            UIKeyboard.isCapsLock = !UIKeyboard.isShiftPressed
                                            UIKeyboard.isShiftPressed = UIKeyboard.isCapsLock
                                        }
                                        else -> {
                                            onNativeKeyDown(keyEvent[0].keyCode)
                                            onNativeKeyUp(keyEvent[0].keyCode)
                                            nativeCommitText(char, 0)
                                        }
                                    }
                                }
                                .pointerInput(Unit) {
                                    if (char == "⚙") {
                                        detectDragGestures(
                                            onDragStart = { isResizing = true },
                                            onDrag = { _, dragAmount ->
                                                boxWidth += dragAmount.x
                                                boxHeight += dragAmount.y
                                            },
                                            onDragEnd = { isResizing = false }
                                        )
                                    }
                                }
                        ) {
                            var translatedText by remember { mutableStateOf("") }

                            if (translationChecked) {
                                TranslateText(
                                    context = context,
                                    inputText = char, // Pass modValue.value here
                                    onTranslationResult = { result ->
                                        translatedText =
                                            result // Update the state with the translated text
                                    }
                                )

                            }
                            Text(
                                text = if (translationChecked) translatedText else char,
                                color = when (UIKeyboard.themeMode) {
                                    "darkMode" -> if (UIKeyboard.backLight == 1f) Color.Black else Color.Black.copy(alpha = UIKeyboard.backLight)
                                    "lightMode" -> if (UIKeyboard.backLight == 1f) Color.White else Color.White.copy(alpha = UIKeyboard.backLight)
                                    "RGB" -> if (UIKeyboard.backLight == 1f) animatedColor else animatedColor.copy(alpha = UIKeyboard.backLight)
                                    "gold" -> if (UIKeyboard.backLight == 1f) Color(202, 165, 96) else Color(202, 165, 96).copy(alpha = UIKeyboard.backLight)
                                    else -> if (UIKeyboard.backLight == 1f) Color.LightGray else Color.LightGray.copy(alpha = UIKeyboard.backLight)
                                },
                                fontSize = 16.sp,  // Set the text size
                                fontWeight = FontWeight.Bold,  // Set the text style to bold
                                modifier = Modifier.align(Alignment.Center)  // Center the text in the box
                            )
                        }
                    }
                }
            }
        }


        val topRowNormal = when {
            UIKeyboard.isShiftPressed -> listOf("~", "!", "@", "#", "$", "%", "^", "&", "*", "(", ")", "_", "+", "⌫")
            else -> listOf("`", "1", "2", "3", "4", "5", "6", "7", "8", "9", "0", "-", "=", "⌫")
        }
        val topRowSizes = List(13) {
            Modifier
                .padding(all = 2.dp)
                .size(boxHeight.dp / 5)
        } + listOf(
            Modifier
                .padding(all = 2.dp)
                .height(boxHeight.dp / 5)
                .weight(1f)
        )
        createRow(
            charsNormal = topRowNormal,
            sizes = topRowSizes
        )

        val secondRowNormal = when {
            UIKeyboard.isShiftPressed -> listOf("TAB", "Q", "W", "E", "R", "T", "Y", "U", "I", "O", "P", "{", "}", "|")
            else -> listOf("TAB", "q", "w", "e", "r", "t", "y", "u", "i", "o", "p", "[", "]", "\\")
        }
        val secondRowSizes = listOf(
            // Tab Key
            Modifier
                .padding(all = 2.dp)
                .height(boxHeight.dp / 5)
                .width((boxHeight.dp / 5) * 1.125f),
        ) + List(12) {
            Modifier
                .padding(all = 2.dp)
                .size(boxHeight.dp / 5)
        } + listOf(
            Modifier
                .padding(all = 2.dp)
                .height(boxHeight.dp / 5)
                .weight(1f)
        )
        createRow(
            charsNormal = secondRowNormal,
            sizes = secondRowSizes
        )

        val thirdRowNormal = when {
            UIKeyboard.isShiftPressed -> listOf("CAPS", "A", "S", "D", "F", "G", "H", "J", "K", "L", ":", "\"", "⏎")
            else -> listOf("CAPS", "a", "s", "d", "f", "g", "h", "j", "k", "l", ";", "'", "⏎")
        }
        val thirdRowSizes = listOf(
            Modifier
                .padding(all = 2.dp)
                .height(boxHeight.dp / 5)
                .width((boxHeight.dp / 5) * 1.5f)
        ) + List(11) {
            Modifier
                .padding(all = 2.dp)
                .size(boxHeight.dp / 5)
        } + listOf(
            Modifier
                .padding(all = 2.dp)
                .height(boxHeight.dp / 5)
                .weight(1f)
        )
        createRow(
            charsNormal = thirdRowNormal,
            sizes = thirdRowSizes
        )

        val fourthRowNormal = when {
            UIKeyboard.isShiftPressed -> listOf("ALPHA", "Z", "X", "C", "V", "B", "N", "M", "<", ">", "?", "", "↑", "")
            else -> listOf("ALPHA", "z", "x", "c", "v", "b", "n", "m", ",", ".", "/", "", "↑", "")
        }

        val fourthRowSizes = listOf(
            Modifier
                .padding(all = 2.dp)
                .height(boxHeight.dp / 5)
                .width((boxHeight.dp / 5) * 2f)
        ) + List(10) {
            Modifier
                .padding(all = 2.dp)
                .size(boxHeight.dp / 5)
        } + listOf(
            Modifier
                .padding(all = 2.dp)
                .alpha(0.0f)
                .weight(1f)
        ) + listOf(
            Modifier
                .padding(all = 2.dp)
                .size(boxHeight.dp / 5)
        ) + listOf(
            Modifier
                .padding(all = 2.dp)
                .alpha(0.0f)
                .size(boxHeight.dp / 5)
        )
        createRow(
            charsNormal = fourthRowNormal,
            sizes = fourthRowSizes
        )

        val fifthRowChars = listOf("⚙", "", "␣", "", "←", "↓", "→")
        val fifthRowSizes = listOf(
            Modifier
                .padding(all = 2.dp)
                .height(boxHeight.dp / 5)
                .width((boxHeight.dp / 5) * 2f),
            // Spacer
            Modifier
                .padding(all = 2.dp)
                .height(boxHeight.dp / 5)
                .alpha(0.0f)
                .width((boxHeight.dp / 5) * 2f),
            // Space bar
            Modifier
                .padding(all = 2.dp)
                .height(boxHeight.dp / 5)
                .width((boxHeight.dp / 5) * 7.5f),
            // Spacer
            Modifier
                .padding(all = 2.dp)
                .height(boxHeight.dp / 5)
                .alpha(0.0f)
                .weight(1f)
        ) + List(3) {
            Modifier
                .padding(all = 2.dp)
                .size(boxHeight.dp / 5)
        }

        createRow(
            charsNormal = fifthRowChars,
            sizes = fifthRowSizes
        )

        // Settings Dialog
        if (showSettingsDialog) {
            Dialog(onDismissRequest = { showSettingsDialog = false }) {
                Surface(
                    modifier = Modifier
                        .width(300.dp)
                        .height(400.dp),
                    shape = RoundedCornerShape(8.dp),
                    color = Color(0xFF2C2C2E)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text("Keyboard Settings",
                            style = MaterialTheme.typography.headlineSmall,
                            color = Color.White)

                        Spacer(Modifier.height(24.dp))
                        Button(
                            onClick = { expanded = true },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFF3A3A3C),
                                contentColor = Color.White
                            )
                        ) {
                            Text("Select Theme")
                        }
                        Spacer(Modifier.weight(1f))

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {

                            DropdownMenu(
                                expanded = expanded,
                                onDismissRequest = { expanded = false },
                                modifier = Modifier
                                    .border(1.dp, Color.Black)
                                    .background(Color.Black)
                            ) {
                                DropdownMenuItem(
                                    text = { Text("LightMode", color = Color.White) },
                                    onClick = {
                                        UIKeyboard.themeMode = "lightMode"
                                        expanded = false
                                    })
                                DropdownMenuItem(
                                    text = { Text("DarkMode", color = Color.White) },
                                    onClick = {
                                        UIKeyboard.themeMode = "darkMode"
                                        expanded = false
                                    })
                                DropdownMenuItem(
                                    text = { Text("RGB", color = Color.White) },
                                    onClick = {
                                        UIKeyboard.themeMode = "RGB"
                                        expanded = false
                                    })
                                DropdownMenuItem(
                                    text = { Text("Gold", color = Color.White) },
                                    onClick = {
                                        UIKeyboard.themeMode = "gold"
                                        expanded = false
                                    })
                            }
                        }

                        Spacer(Modifier.weight(1f))

                        Button(
                            onClick = { showSettingsDialog = false },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color.Blue,
                                contentColor = Color.White
                            )
                        ) {
                            Text("Close")
                        }
                    }
                }
            }
        }
    }
}

