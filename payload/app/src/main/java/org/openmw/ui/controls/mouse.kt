package org.openmw.ui.controls

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.os.SystemClock
import android.util.AttributeSet
import android.util.Log
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import org.libsdl.app.SDLActivity
import org.openmw.R
import kotlin.math.roundToInt

class CustomCursorView(
    context: Context,
    attrs: AttributeSet?
) : View(context, attrs) {
    var cursorX = 0f
    var cursorY = 0f
    private var offsetX = 0f
    private var offsetY = 0f
    private var scaleFactor = 1f
    var sdlView: View? = null
    private var exitButtonView: ComposeView? = null
    private var cursorView: ImageView? = null
    private var isCursorVisible = false
    private val cursorIcon = ContextCompat.getDrawable(context, R.drawable.pointer_icon)!!

    fun setCursorPosition(x: Float, y: Float) {
        cursorX = x.coerceIn(0f, width.toFloat() - cursorIcon.intrinsicWidth)
        cursorY = y.coerceIn(0f, height.toFloat() - cursorIcon.intrinsicHeight)
        Log.d("CustomCursorView", "Cursor Position: X=$cursorX, Y=$cursorY")
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (isCursorVisible) {
            val iconSize = 72
            cursorIcon.setBounds(cursorX.toInt(), cursorY.toInt(), cursorX.toInt() + iconSize, cursorY.toInt() + iconSize)
            cursorIcon.draw(canvas)
        }
    }

    private val scaleGestureDetector = ScaleGestureDetector(context, ScaleListener())

    private var centerX: Float = 0f
    private var centerY: Float = 0f

    fun scaleSdlView(scale: Boolean) {
        sdlView?.apply {
            scaleFactor = if (scale) 2f else 1f
            scaleX = scaleFactor
            scaleY = scaleFactor
            if (!scale) resetPosition() // Reset position when unscaled
        }
        logScaleAndPosition()
    }

    private fun resetPosition() {
        sdlView?.apply {
            translationX = (this@CustomCursorView.width - width * scaleFactor) / 2f
            translationY = (this@CustomCursorView.height - height * scaleFactor) / 2f
        }
        logScaleAndPosition()
    }

    private inner class ScaleListener : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(detector: ScaleGestureDetector): Boolean {
            scaleFactor *= detector.scaleFactor
            scaleFactor = scaleFactor.coerceIn(1f, 3f) // Adjust the range as necessary
            sdlView?.scaleX = scaleFactor
            sdlView?.scaleY = scaleFactor
            logScaleAndPosition()
            invalidate()
            return true
        }
    }

    fun addExitButton() {
        exitButtonView = ComposeView(context).apply {
            setContent {
                Box(
                    contentAlignment = Alignment.TopEnd,
                    modifier = Modifier.fillMaxSize().padding(16.dp)
                ) {
                    Button(
                        onClick = {
                            scaleSdlView(false)
                            UIStateManager.isUIHidden = false
                            UIStateManager.visible = true
                            removeExitButton()
                            setCursorVisibility(false) // Hide cursor when exiting
                        },
                        modifier = Modifier
                            .size(60.dp)
                            .background(Color.Red, shape = CircleShape),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color.Red
                        )
                    ) {
                        Text("X", color = Color.White)
                    }
                }
            }
        }
        (parent as? FrameLayout)?.addView(exitButtonView)
    }

    fun removeExitButton() {
        (parent as? FrameLayout)?.removeView(exitButtonView)
        exitButtonView = null
    }

    fun addCursorToggleButton() {
        exitButtonView = ComposeView(context).apply {
            setContent {
                Box(
                    contentAlignment = Alignment.TopStart,
                    modifier = Modifier.fillMaxSize().padding(16.dp)
                ) {
                    Button(
                        onClick = {
                            isCursorVisible = !isCursorVisible
                            setCursorVisibility(isCursorVisible)
                        },
                        modifier = Modifier
                            .size(60.dp)
                            .background(Color.Blue, shape = CircleShape),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color.Blue
                        )
                    ) {
                        Text("C", color = Color.White)
                    }
                }
            }
        }
        (parent as? FrameLayout)?.addView(exitButtonView)
    }

    fun setCursorVisibility(visible: Boolean) {
        cursorView?.visibility = if (visible) View.VISIBLE else View.GONE
    }

    fun performMouseClick(event: MotionEvent) {
        sdlView?.apply {
            // Calculate the offset of sdlView in relation to its parent
            val viewLocation = IntArray(2)
            getLocationOnScreen(viewLocation)

            val adjustedX = cursorX
            val adjustedY = cursorY

            val eventDown = MotionEvent.obtain(
                SystemClock.uptimeMillis(),
                SystemClock.uptimeMillis(),
                MotionEvent.ACTION_DOWN,
                adjustedX,
                adjustedY,
                0
            )
            val eventUp = MotionEvent.obtain(
                SystemClock.uptimeMillis(),
                SystemClock.uptimeMillis(),
                MotionEvent.ACTION_UP,
                adjustedX,
                adjustedY,
                0
            )

            Log.d("CustomCursorView", "Performing click at X: $adjustedX, Y: $adjustedY")

            dispatchTouchEvent(eventDown)
            dispatchTouchEvent(eventUp)
            eventDown.recycle()
            eventUp.recycle()
        }
    }

    private fun logScaleAndPosition() {
        sdlView?.apply {
            centerX = width / 2f
            centerY = height / 2f
            Log.d("CustomCursorView", "Scale Factor: $scaleFactor, Center: X=$centerX, Y=$centerY, Position: X=$translationX, Y=$translationY")
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        scaleGestureDetector.onTouchEvent(event)
        if (isCursorVisible) {
            cursorView?.let { cursor ->
                setOnTouchListener { _, motionEvent ->
                    when (motionEvent.actionMasked) {
                        MotionEvent.ACTION_DOWN -> {
                            offsetX = motionEvent.x - cursor.x
                            offsetY = motionEvent.y - cursor.y
                            cursor.visibility = View.VISIBLE
                        }
                        MotionEvent.ACTION_MOVE -> {
                            setCursorPosition(motionEvent.x - offsetX, motionEvent.y - offsetY)
                            SDLActivity.sendRelativeMouseMotion(offsetX.roundToInt(), offsetY.roundToInt())
                        }
                        MotionEvent.ACTION_UP -> {
                            offsetX = motionEvent.x - cursor.x
                            offsetY = motionEvent.y - cursor.y
                            performMouseClick(motionEvent)
                        }
                    }
                    true
                }
            }
        } else {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    offsetX = event.x - (sdlView?.translationX ?: 0f)
                    offsetY = event.y - (sdlView?.translationY ?: 0f)
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    val newX = event.x - offsetX
                    val newY = event.y - offsetY
                    sdlView?.translationX = newX
                    sdlView?.translationY = newY
                    logScaleAndPosition()
                    invalidate()
                    return true
                }
                MotionEvent.ACTION_UP -> {
                    performMouseClick(event)
                    return true
                }
            }
        }
        return false
    }


    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        cursorView = ImageView(context).apply {
            //setImageResource(R.drawable.cursor_drawable)
            visibility = View.GONE
        }
        (parent as? FrameLayout)?.addView(cursorView, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            FrameLayout.LayoutParams.WRAP_CONTENT
        ))
        //addCursorToggleButton()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        (parent as? FrameLayout)?.removeView(cursorView)
    }
}
