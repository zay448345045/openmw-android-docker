package org.openmw.utils

import android.util.Log
import android.view.KeyEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// Declare a lambda for updating console output and handling key events
lateinit var updateConsoleOutput: (String) -> Unit
lateinit var sendKeyEvent: (Int) -> Unit

fun runCommand(command: String, delayBetweenKeys: Long = 10L) {
    Log.d("CommandUtils", "Executing command: $command")
    command.forEach { char ->
        sendKeyEvent(char.toKeyCode())
        // Add a delay between each key press
        Thread.sleep(delayBetweenKeys)
    }
    updateConsoleOutput("$command\n")
}

fun automateCommands(command: String) {
    CoroutineScope(Dispatchers.Main).launch {
        // Send the grave key first
        sendKeyEvent(KeyEvent.KEYCODE_GRAVE)
        delay(100) // Delay for 100 ms

        // Send each character in the provided command
        runCommand(command, 10L)
        delay(100) // Delay for 100 ms

        // Send the enter key
        sendKeyEvent(KeyEvent.KEYCODE_ENTER)
        delay(1000)
        sendKeyEvent(KeyEvent.KEYCODE_ESCAPE)
    }
}

private fun Char.toKeyCode(): Int {
    return when (this) {
        'a' -> KeyEvent.KEYCODE_A
        'b' -> KeyEvent.KEYCODE_B
        'c' -> KeyEvent.KEYCODE_C
        'd' -> KeyEvent.KEYCODE_D
        'e' -> KeyEvent.KEYCODE_E
        'f' -> KeyEvent.KEYCODE_F
        'g' -> KeyEvent.KEYCODE_G
        'h' -> KeyEvent.KEYCODE_H
        'i' -> KeyEvent.KEYCODE_I
        'j' -> KeyEvent.KEYCODE_J
        'k' -> KeyEvent.KEYCODE_K
        'l' -> KeyEvent.KEYCODE_L
        'm' -> KeyEvent.KEYCODE_M
        'n' -> KeyEvent.KEYCODE_N
        'o' -> KeyEvent.KEYCODE_O
        'p' -> KeyEvent.KEYCODE_P
        'q' -> KeyEvent.KEYCODE_Q
        'r' -> KeyEvent.KEYCODE_R
        's' -> KeyEvent.KEYCODE_S
        't' -> KeyEvent.KEYCODE_T
        'u' -> KeyEvent.KEYCODE_U
        'v' -> KeyEvent.KEYCODE_V
        'w' -> KeyEvent.KEYCODE_W
        'x' -> KeyEvent.KEYCODE_X
        'y' -> KeyEvent.KEYCODE_Y
        'z' -> KeyEvent.KEYCODE_Z
        ' ' -> KeyEvent.KEYCODE_SPACE
        else -> KeyEvent.KEYCODE_UNKNOWN
    }
}
