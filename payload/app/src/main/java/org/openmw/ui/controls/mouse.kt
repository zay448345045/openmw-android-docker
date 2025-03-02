package org.openmw.ui.controls

import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import coil.compose.rememberImagePainter
import kotlinx.coroutines.delay
import org.libsdl.app.SDLActivity
import org.openmw.Constants
import org.openmw.utils.GameFilesPreferences.getOffsetXMouse
import org.openmw.utils.GameFilesPreferences.getOffsetYMouse
import kotlin.math.roundToInt

@Suppress("DEPRECATION")
@Composable
fun MouseIcon() {
    // State to hold the icon's offset
    var iconOffset by remember { mutableStateOf(IntOffset.Zero) }
    val context = LocalContext.current
    val offsetXMouse by getOffsetXMouse(context).collectAsState(initial = 0f)
    val offsetYMouse by getOffsetYMouse(context).collectAsState(initial = 0f)

    LaunchedEffect(Unit) {
        while (true) {
            val x = SDLActivity.getMouseX().toFloat() + (offsetXMouse ?: 0f)
            val y = SDLActivity.getMouseY().toFloat() + (offsetYMouse ?: 0f)
            iconOffset = IntOffset(x.roundToInt(), y.roundToInt())
            delay(16L) // Update the position roughly every frame
        }
    }

    Box {
        // Pointer icon with dynamic offset
        Image(
            painter = rememberImagePainter(data = "file:${Constants.USER_UI}/pointer_arrow.png"),
            contentDescription = "Pointer Icon",
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .offset { iconOffset }
                .size(32.dp)
        )
    }
}

@Suppress("DEPRECATION")
fun sendMouseClick(sdlView: View) {
    val location = IntArray(2)
    sdlView.getLocationOnScreen(location)
    val x = location[0].toFloat() + SDLActivity.getMouseX().toFloat()
    val y = location[1].toFloat() + SDLActivity.getMouseY().toFloat()

    val eventDown = MotionEvent.obtain(
        SystemClock.uptimeMillis(),
        SystemClock.uptimeMillis(),
        MotionEvent.ACTION_DOWN,
        x,
        y,
        1
    )
    sdlView.dispatchTouchEvent(eventDown)

    eventDown.recycle()
}

@Suppress("DEPRECATION")
fun sendMouseReleaseClick(sdlView: View) {
    val location = IntArray(2)
    sdlView.getLocationOnScreen(location)
    val x = location[0].toFloat() + SDLActivity.getMouseX().toFloat()
    val y = location[1].toFloat() + SDLActivity.getMouseY().toFloat()

    val eventUp = MotionEvent.obtain(
        SystemClock.uptimeMillis(),
        SystemClock.uptimeMillis(),
        MotionEvent.ACTION_UP,
        x,
        y,
        0
    )
    sdlView.dispatchTouchEvent(eventUp)

    eventUp.recycle()
}