package org.openmw.ui.controls

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.AttributeSet
import android.util.Log
import android.util.TypedValue
import android.view.Choreographer
import android.view.MotionEvent
import android.view.View
import android.widget.RelativeLayout
import androidx.appcompat.widget.AppCompatImageView
import org.libsdl.app.SDLActivity
import org.openmw.Constants
import org.openmw.EngineActivity
import java.io.File
import kotlin.math.roundToInt
import org.openmw.R

class FixedSizeImageView : AppCompatImageView {

    private var fixedWidth = 10
    private var fixedHeight = 10

    constructor(context: Context): super(context)
    constructor(context: Context, attrs: AttributeSet): super(context, attrs)
    constructor(context: Context, attrs: AttributeSet, defStyle: Int): super(context, attrs, defStyle)
    constructor(context: Context, w: Int, h: Int): super(context) {
        fixedWidth = w
        fixedHeight = h
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(fixedWidth, fixedHeight)
    }
}

class MouseCursor(
    context: Context,
    attrs: AttributeSet?
) : View(context, attrs), Choreographer.FrameCallback {

    private val choreographer: Choreographer = Choreographer.getInstance()
    private val cursor: FixedSizeImageView
    private var prevMouseShown = -1

    private val paint = Paint().apply {
        color = Color.BLACK
        style = Paint.Style.FILL
    }
    private var cursorX = SDLActivity.getMouseX().toFloat()
    private var cursorY = SDLActivity.getMouseY().toFloat()
    private var offset = -150f

    init {
        val height = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 30f, context.resources.displayMetrics).toInt()
        val width = Math.round(height / 1.5).toInt()
        cursor = FixedSizeImageView(context, width, height)

        if (File(Constants.USER_FILE_STORAGE + "/UI/pointer_arrow.png").exists())
            cursor.setImageBitmap(BitmapFactory.decodeFile(Constants.USER_FILE_STORAGE + "/UI/pointer_arrow.png"))
        else
            cursor.setImageResource(R.drawable.pointer_arrow)

        cursor.layoutParams = RelativeLayout.LayoutParams(width, height)
        (context as? RelativeLayout)?.addView(cursor)

        choreographer.postFrameCallback(this)
    }

    fun setCursorPosition(x: Float, y: Float) {
        cursorX = x + offset
        cursorY = y + offset
        invalidate()
    }

    private fun sendMouseClick() {
        val adjustedX = cursorX
        val adjustedY = cursorY
        Log.d("CustomCursorView", "Click at X: $adjustedX, Y: $adjustedY")
        SDLActivity.sendMouseButton(MotionEvent.ACTION_DOWN, 1)
        SDLActivity.sendMouseButton(MotionEvent.ACTION_UP, 1)
    }

    override fun doFrame(frameTimeNanos: Long) {
        val mouseShown = SDLActivity.isMouseShown()

        val surface = SDLActivity.getSurface()
        var translateX = 1.0f
        var translateY = 1.0f

        if (EngineActivity.resolutionX > 0) {
            translateX = 1.0f * surface.width / EngineActivity.resolutionX
            translateY = 1.0f * surface.height / EngineActivity.resolutionY
        }

        val mouseX = SDLActivity.getMouseX()
        val mouseY = SDLActivity.getMouseY()

        val params = cursor.layoutParams as RelativeLayout.LayoutParams
        params.leftMargin = (mouseX * translateX + surface.left).toInt()
        params.topMargin = (mouseY * translateY + surface.top).toInt()
        cursor.layoutParams = params

        prevMouseShown = mouseShown
        choreographer.postFrameCallback(this)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (UIStateManager.isCursorEnabled) {
            canvas.drawCircle(cursorX, cursorY, 20f, paint)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.action) {
            MotionEvent.ACTION_MOVE, MotionEvent.ACTION_DOWN -> {
                val previousX = cursorX
                val previousY = cursorY

                setCursorPosition(event.x, event.y)

                val offsetX = cursorX - previousX
                val offsetY = cursorY - previousY

                SDLActivity.sendRelativeMouseMotion(offsetX.roundToInt(), offsetY.roundToInt())
                return true
            }
            MotionEvent.ACTION_UP -> {
                sendMouseClick()
                return true
            }
        }
        return false
    }

    override fun performClick(): Boolean {
        sendMouseClick()
        return super.performClick()
    }
}
