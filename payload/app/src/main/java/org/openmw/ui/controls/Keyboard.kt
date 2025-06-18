package org.openmw.ui.controls

import android.util.Log
import android.view.KeyCharacterMap
import android.view.KeyEvent
import androidx.compose.animation.animateColorAsState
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
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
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
import org.libsdl.app.SDLActivity.onNativeKeyDown
import org.libsdl.app.SDLActivity.onNativeKeyUp
import org.openmw.EngineActivity
import org.openmw.utils.GameFilesPreferences
import org.openmw.utils.TranslateText
import org.openmw.utils.sendKeyEvent
import kotlin.math.roundToInt
import kotlin.random.Random

object UIKeyboard {
    var showVKB by mutableStateOf(false)
    var VirtualKB by mutableStateOf(true)
    var isShiftPressed by mutableStateOf(true)
    var isCapsLock by mutableStateOf(false)
    var darkMode by mutableStateOf(false)
}

@Composable
fun VirtualKeyboard() {
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }
    var showSettingsDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .wrapContentSize()
            .offset { IntOffset(offsetX.roundToInt(), offsetY.roundToInt()) }
            .then(
                Modifier.pointerInput(Unit) {
                    detectDragGestures(
                        onDragStart = {  },
                        onDrag = { _, dragAmount ->
                            offsetX += dragAmount.x
                            offsetY += dragAmount.y
                        },
                        onDragEnd = {  }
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

                        // Add your settings options here
                        Text("Theme Color", color = Color.LightGray)


                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Dark Mode", color = Color.White)
                            Spacer(Modifier.weight(1f))
                            Switch(
                                checked = UIKeyboard.darkMode,
                                onCheckedChange = { UIKeyboard.darkMode = it }
                            )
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

        // Function to create rows of boxes with sizes
        @Composable
        fun createRow(
            charsNormal: List<String>,
            sizes: List<Modifier>
        ) {
            val context = LocalContext.current
            val translationChecked by GameFilesPreferences.loadTranslationState(context).collectAsState(initial = false)
            //KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_1)

            Box(
                modifier = Modifier
                    .width(700.dp)
            ) {
                Row {
                    charsNormal.zip(sizes).forEach { (char, sizeModifier) ->
                        val keyCode = charToKeyCode(char)
                        val offset = Random.nextFloat() * 0.5f  // Random offset for wave effect
                        val animatedColor by animateColorAsState(
                            targetValue = getCurrentColor(offset)
                        )
                        Box(
                            modifier = sizeModifier
                                .background(Color.Black.copy(0.25f))
                                .border(
                                    2.dp, if (UIKeyboard.darkMode) Color.Black else Color.LightGray
                                    //animatedColor
                                )
                                .clickable {
                                    when (char) {
                                        "⚙" -> showSettingsDialog = true
                                        "`" -> onNativeKeyDown(keyCode)
                                        "CAPS" -> {
                                            onNativeKeyDown(keyCode)
                                            sendKeyEvent(keyCode)
                                            UIKeyboard.isCapsLock = !UIKeyboard.isShiftPressed
                                            UIKeyboard.isShiftPressed = UIKeyboard.isCapsLock
                                        }
                                        else -> {
                                            onNativeKeyDown(keyCode)
                                            onNativeKeyUp(keyCode)
                                            sendKeyEvent(keyCode)
                                        }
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
                                color = if (UIKeyboard.darkMode) Color.Black else Color.LightGray,  // Set the text color to the animated RGB color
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
                .size(40.dp)
        } + listOf(
            Modifier
                .padding(all = 2.dp)
                .height(40.dp)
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
                .height(40.dp)
                .width(45.dp),
        ) + List(12) {
            Modifier
                .padding(all = 2.dp)
                .size(40.dp)
        } + listOf(
            Modifier
                .padding(all = 2.dp)
                .height(40.dp)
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
                .height(40.dp)
                .width(60.dp)
        ) + List(11) {
            Modifier
                .padding(all = 2.dp)
                .size(40.dp)
        } + listOf(
            Modifier
                .padding(all = 2.dp)
                .height(40.dp)
                .weight(1f)
        )
        createRow(
            charsNormal = thirdRowNormal,
            sizes = thirdRowSizes
        )

        val fourthRowNormal = when {
            UIKeyboard.isShiftPressed -> listOf("SHIFT", "Z", "X", "C", "V", "B", "N", "M", "<", ">", "?", "", "↑", "")
            else -> listOf("SHIFT", "z", "x", "c", "v", "b", "n", "m", ",", ".", "/", "", "↑", "")
        }

        val fourthRowSizes = listOf(
            Modifier
                .padding(all = 2.dp)
                .height(40.dp)
                .width(80.dp)
        ) + List(10) {
            Modifier
                .padding(all = 2.dp)
                .size(40.dp)
        } + listOf(
            Modifier
                .padding(all = 2.dp)
                .alpha(0.0f)
                .weight(1f)
        ) + listOf(
            Modifier
                .padding(all = 2.dp)
                .size(40.dp)
        ) + listOf(
            Modifier
                .padding(all = 2.dp)
                .alpha(0.0f)
                .size(40.dp)
        )
        createRow(
            charsNormal = fourthRowNormal,
            sizes = fourthRowSizes
        )

        val fifthRowChars = listOf("⚙", "", "␣", "", "←", "↓", "→")
        val fifthRowSizes = listOf(
            Modifier
                .padding(all = 2.dp)
                .height(40.dp)
                .width(80.dp),
            // Spacer
            Modifier
                .padding(all = 2.dp)
                .height(40.dp)
                .alpha(0.0f)
                .width(80.dp),
            // Space bar
            Modifier
                .padding(all = 2.dp)
                .height(40.dp)
                .width(300.dp),
            // Spacer
            Modifier
                .padding(all = 2.dp)
                .height(40.dp)
                .alpha(0.0f)
                .weight(1f)
        ) + List(3) {
            Modifier
                .padding(all = 2.dp)
                .height(40.dp)
                .width(40.dp)
        }

        createRow(
            charsNormal = fifthRowChars,
            sizes = fifthRowSizes
        )


    }
}

fun charToKeyCode(key: String): Int {
    return when (key) {
        in "F1".."F12" -> KeyEvent.KEYCODE_F1 + (key.substring(1).toInt() - 1)
        "SHIFT" -> KeyEvent.KEYCODE_SHIFT_LEFT
        "CAPS" -> KeyEvent.KEYCODE_CAPS_LOCK
        "SHIFT-R" -> KeyEvent.KEYCODE_SHIFT_RIGHT
        "Ctrl-L" -> KeyEvent.KEYCODE_CTRL_LEFT
        "Ctrl-R" -> KeyEvent.KEYCODE_CTRL_RIGHT
        "Alt-L" -> KeyEvent.KEYCODE_ALT_LEFT
        "Alt-R" -> KeyEvent.KEYCODE_ALT_RIGHT
        "␣" -> KeyEvent.KEYCODE_SPACE
        "Escape" -> KeyEvent.KEYCODE_ESCAPE
        "`" -> KeyEvent.KEYCODE_GRAVE
        "~" -> KeyEvent.KEYCODE_GRAVE
        "TAB" -> KeyEvent.KEYCODE_TAB
        "↑" -> KeyEvent.KEYCODE_DPAD_UP
        "←" -> KeyEvent.KEYCODE_DPAD_LEFT
        "↓" -> KeyEvent.KEYCODE_DPAD_DOWN
        "→" -> KeyEvent.KEYCODE_DPAD_RIGHT
        "⏎" -> KeyEvent.KEYCODE_ENTER
        "," -> KeyEvent.KEYCODE_COMMA
        "." -> KeyEvent.KEYCODE_PERIOD
        "⌫" -> KeyEvent.KEYCODE_DEL
        "-" -> KeyEvent.KEYCODE_MINUS
        "=" -> KeyEvent.KEYCODE_EQUALS
        "[" -> KeyEvent.KEYCODE_LEFT_BRACKET
        "]" -> KeyEvent.KEYCODE_RIGHT_BRACKET
        "\\" -> KeyEvent.KEYCODE_BACKSLASH
        ";" -> KeyEvent.KEYCODE_SEMICOLON
        "/" -> KeyEvent.KEYCODE_SLASH
        "#" -> KeyEvent.KEYCODE_POUND
        in "0".."9" -> KeyEvent.KEYCODE_0 + key.toInt()
        else -> if (key.length == 1 && key[0] in 'A'..'Z') {
            KeyEvent.KEYCODE_A + (key[0].code - 'A'.code)
        } else {
            -1 // Invalid key
        }
    }
}
