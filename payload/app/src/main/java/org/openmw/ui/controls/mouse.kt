package org.openmw.ui.controls

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.util.AttributeSet
import android.util.Log
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
    var cursorX = SDLActivity.getMouseX().toFloat()
    var cursorY = SDLActivity.getMouseY().toFloat()
    private var offsetX = 0f
    private var offsetY = 0f
    private var exitButtonView: ComposeView? = null
    private var cursorView: ImageView? = null
    private var isCursorVisible = false
    private val cursorIcon = ContextCompat.getDrawable(context, R.drawable.pointer_icon)!!

    fun setCursorPosition(x: Float, y: Float) {
        cursorX = x.coerceIn(0f, width.toFloat() - cursorIcon.intrinsicWidth)
        cursorY = y.coerceIn(0f, height.toFloat() - cursorIcon.intrinsicHeight)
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

    fun addCursorToggleButton() {
        exitButtonView = ComposeView(context).apply {
            setContent {
                Box(
                    contentAlignment = Alignment.TopStart,
                    modifier = Modifier.fillMaxSize().padding(16.dp)
                ) {
                    Column {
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
                            Text("Mouse", color = Color.White)
                        }
                    }
                }
            }
        }
        (parent as? FrameLayout)?.addView(exitButtonView)
    }

    fun setCursorVisibility(visible: Boolean) {
        cursorView?.visibility = if (visible) VISIBLE else GONE
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (isCursorVisible) {
            cursorView?.let { cursor ->
                setOnTouchListener { _, motionEvent ->
                    when (motionEvent.actionMasked) {
                        MotionEvent.ACTION_DOWN -> {
                            offsetX = event.x - cursorX
                            offsetY = event.y - cursorY
                            cursor.visibility = VISIBLE
                        }
                        MotionEvent.ACTION_MOVE -> {
                            setCursorPosition(event.x - offsetX, event.y - offsetY)
                            SDLActivity.sendRelativeMouseMotion(offsetX.roundToInt(), offsetY.roundToInt())
                        }
                        MotionEvent.ACTION_UP -> {
                            offsetX = event.x - cursorX
                            offsetY = event.y - cursorY
                        }
                    }
                    true
                }
            }
        }
        return false
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        cursorView = ImageView(context).apply {
            setImageResource(R.drawable.cursor_drawable)
            visibility = GONE
        }
        (parent as? FrameLayout)?.addView(cursorView, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            FrameLayout.LayoutParams.WRAP_CONTENT
        ))
        addCursorToggleButton()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        (parent as? FrameLayout)?.removeView(cursorView)
    }
}
