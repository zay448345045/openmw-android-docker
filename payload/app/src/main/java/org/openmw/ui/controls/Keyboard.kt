package org.openmw.ui.controls

import android.view.KeyCharacterMap
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import org.libsdl.app.SDLActivity
import kotlin.random.Random
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

data class Key(val label: String, val keyCode: Int)

// Define the keys and their corresponding key codes
val rows = arrayListOf(
    "1!2@3#4$5%6^7&8*9(0)-_=+",
    "qQwWeErRtTyYuUiIoOpP[{]}\\|",
    "aAsSdDfFgGhHjJkKlL;:'\"",
    "zZxXcCvVbBnNmM,<.>/?"
)

val keys = rows.map { row ->
    row.map { char ->
        Key(char.toString(), KeyCharacterMap.VIRTUAL_KEYBOARD)
    }
} + listOf(listOf(Key("Space", KeyCharacterMap.VIRTUAL_KEYBOARD)))

fun pressed(keyCode: Int) {
    SDLActivity.onNativeKeyDown(keyCode)
}

fun released(keyCode: Int) {
    SDLActivity.onNativeKeyUp(keyCode)
}

@Composable
fun BoxGrid() {
    Column(
        modifier = Modifier
            .width(700.dp)
    ) {
        // Define the colors for the RGB effect
        val colors = listOf(
            Color.Red, Color.Green, Color.Blue
        )

        // Animation state
        var colorIndex by remember { mutableStateOf(0) }
        var nextColorIndex by remember { mutableStateOf(1) }
        var fraction by remember { mutableStateOf(0f) }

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
        fun createRow(numBoxes: Int, sizes: List<Modifier>) {
            Row {
                sizes.forEach { sizeModifier ->
                    val offset = Random.nextFloat() * 0.5f  // Random offset for wave effect
                    val animatedColor by animateColorAsState(
                        targetValue = getCurrentColor(offset)
                    )
                    Box(
                        modifier = sizeModifier
                            .background(Color.Black)  // Set the background to black
                            .border(2.dp, animatedColor),  // Set the border to the animated RGB color
                    ) {
                        //Text("Rotating Image Background", color = Color.White) }
                    }
                }
            }
        }


        // First row with 13 boxes and 1 flexible box
        createRow(14, List(13) {
            Modifier
                .padding(all = 2.dp)
                .size(40.dp)
        } + listOf(
            Modifier
                .padding(all = 2.dp)
                .height(40.dp)
                .weight(1f)
        )
        )

        // Second row with 13 boxes and spacer
        createRow(13, listOf(
            Modifier.width(25.dp) // Space before the first box
        ) + List(13) {
            Modifier
                .padding(all = 2.dp)
                .size(40.dp)
        })

        // Third row with 11 boxes and flexible boxes
        createRow(13, listOf(
            Modifier
                .padding(all = 2.dp)
                .height(40.dp)
                .width(55.dp)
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
        )

        // Fourth row with 12 boxes and different sizes
        createRow(12, listOf(
            Modifier
                .padding(all = 2.dp)
                .height(40.dp)
                .width(80.dp)
        ) + List(11) {
            Modifier
                .padding(all = 2.dp)
                .size(40.dp)
        } + listOf(
            Modifier.width(5.dp),
            Modifier
                .padding(all = 2.dp)
                .height(40.dp)
                .width(40.dp)
        )
        )

        // Fifth row with 5 boxes and spacers
        createRow(5, listOf(
            Modifier
                .padding(all = 2.dp)
                .height(40.dp)
                .width(80.dp),
            Modifier.width(75.dp)
        ) + listOf(
            Modifier
                .padding(all = 2.dp)
                .height(40.dp)
                .width(300.dp),
            Modifier.width(75.dp)
        ) + List(3) {
            Modifier
                .padding(all = 2.dp)
                .height(40.dp)
                .width(40.dp)
        })

    }
}


@Composable
fun BoxGrid2() {
    Column(
        modifier = Modifier
            .width(700.dp)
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
        fun createRow(chars: List<String>, sizes: List<Modifier>) {
            Row {
                chars.zip(sizes).forEach { (char, sizeModifier) ->
                    val offset = Random.nextFloat() * 0.5f  // Random offset for wave effect
                    val animatedColor by animateColorAsState(
                        targetValue = getCurrentColor(offset)
                    )
                    Box(
                        modifier = sizeModifier
                            .background(Color.Black)  // Set the background to black
                            .border(2.dp, animatedColor),  // Set the border to the animated RGB color
                    ) {
                        Text(
                            text = char,
                            color = animatedColor,  // Set the text color to the animated RGB color
                            fontSize = 16.sp,  // Set the text size
                            fontWeight = FontWeight.Bold,  // Set the text style to bold
                            modifier = Modifier.align(Alignment.Center)  // Center the text in the box
                        )
                    }
                }
            }
        }


        val topRowChars = listOf("~", "1", "2", "3", "4", "5", "6", "7", "8", "9", "0", "-", "=", "Backspace")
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
        createRow(topRowChars, topRowSizes)

        val secondRowChars = listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p", "[", "]", "\\")
        val secondRowSizes = listOf(
            Modifier.width(25.dp) // Space before the first box
        ) + List(13) {
            Modifier
                .padding(all = 2.dp)
                .size(40.dp)
        }
        createRow(secondRowChars, secondRowSizes)

        val thirdRowChars = listOf("a", "s", "d", "f", "g", "h", "j", "k", "l", ";", "'")
        val thirdRowSizes = listOf(
            Modifier
                .padding(all = 2.dp)
                .height(40.dp)
                .width(55.dp)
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
        createRow(thirdRowChars, thirdRowSizes)

        val fourthRowChars = listOf("z", "x", "c", "v", "b", "n", "m", ",", ".", "/")
        val fourthRowSizes = listOf(
            Modifier
                .padding(all = 2.dp)
                .height(40.dp)
                .width(80.dp)
        ) + List(11) {
            Modifier
                .padding(all = 2.dp)
                .size(40.dp)
        } + listOf(
            Modifier.width(5.dp),
            Modifier
                .padding(all = 2.dp)
                .height(40.dp)
                .width(40.dp)
        )
        createRow(fourthRowChars, fourthRowSizes)

        val fifthRowChars = listOf("L-CTRL", "SPACE", "LEFT", "DOWN", "RIGHT")
        val fifthRowSizes = listOf(
            Modifier
                .padding(all = 2.dp)
                .height(40.dp)
                .width(80.dp),
            Modifier.width(75.dp)
        ) + listOf(
            Modifier
                .padding(all = 2.dp)
                .height(40.dp)
                .width(300.dp),
            Modifier.width(75.dp)
        ) + List(3) {
            Modifier
                .padding(all = 2.dp)
                .height(40.dp)
                .width(40.dp)
        }
        createRow(fifthRowChars, fifthRowSizes)

    }
}

