package org.openmw.ui.controls

import android.util.Log
import org.libsdl.app.SDLControllerManager
import kotlin.math.abs

private var joystickRegistered = false

fun updateStickTest(stickId: Int, x: Float, y: Float) {
    val deviceId = 1384510555
    if (!joystickRegistered) {
        joystickRegistered = true
        val result = SDLControllerManager.nativeAddJoystick(
            deviceId, "Virtual", "Virtual",
            0x045E, 0x028E, false, 0xFFFF, 4, 0b1111, 0, 0
        )
        Log.d("SDL_INIT", "Joystick registration result: $result")
        if (result < 0) {
            Log.e("SDL_INIT", "Failed to register joystick, result: $result")
        }
    }

    val deadzone = 0.05f
    val scale = 1.0f

    val processedX = when {
        abs(x) < deadzone -> 0f
        x > 0 -> (x * scale).coerceAtMost(1f)
        else -> (x * scale).coerceAtLeast(-1f)
    }
    val processedY = when {
        abs(y) < deadzone -> 0f
        y > 0 -> (y * scale).coerceAtMost(1f)
        else -> (y * scale).coerceAtLeast(-1f)
    }

    val axisX = stickId * 2
    val axisY = stickId * 2 + 1

    listOf(
        axisX to processedX,
        axisY to processedY
    ).forEach { (axis, value) ->
        try {
            SDLControllerManager.onNativeJoy(deviceId, axis, value)
            //Log.d("SDL_INPUT", "Sent to axis $axis: $value")
        } catch (e: Exception) {
            Log.e("SDL_INPUT", "Failed to send to axis $axis", e)
        }
    }
}