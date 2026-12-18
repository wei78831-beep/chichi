package com.qiqipet.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import kotlin.math.abs
import kotlin.math.sin

class PetView(
    context: Context,
    private val listener: Listener
) : View(context) {

    interface Listener {
        fun onSingleTap()
        fun onDoubleTap()
        fun onDragStart(rawX: Float, rawY: Float)
        fun onDragMove(rawX: Float, rawY: Float)
        fun onDragEnd()
    }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    private val sprites: Map<String, Bitmap> = mapOf(
        "idle_1" to loadBitmap(R.drawable.qiqi_idle_1),
        "idle_2" to loadBitmap(R.drawable.qiqi_idle_2),
        "walk_1" to loadBitmap(R.drawable.qiqi_walk_1),
        "walk_2" to loadBitmap(R.drawable.qiqi_walk_2),
        "walk_3" to loadBitmap(R.drawable.qiqi_walk_3),
        "walk_4" to loadBitmap(R.drawable.qiqi_walk_4),
        "happy" to loadBitmap(R.drawable.qiqi_happy),
        "sleep" to loadBitmap(R.drawable.qiqi_sleep),
        "drag" to loadBitmap(R.drawable.qiqi_drag),
        "climb_1" to loadBitmap(R.drawable.qiqi_climb_1),
        "climb_2" to loadBitmap(R.drawable.qiqi_climb_2),
        "climb_3" to loadBitmap(R.drawable.qiqi_climb_3),
        "climb_4" to loadBitmap(R.drawable.qiqi_climb_4)
    )

    private var currentState: PetState = PetState.IDLE
    private var facingRight: Boolean = true
    private var animTime: Float = 0f
    private var scaleXFactor: Float = 1f
    private var scaleYFactor: Float = 1f
    private var rotationDeg: Float = 0f

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var downRawX = 0f
    private var downRawY = 0f
    private var isDragging = false
    private var lastTapUpTime = 0L
    private var pendingSingleTapRunnable: Runnable? = null

    private fun loadBitmap(resId: Int): Bitmap {
        return BitmapFactory.decodeResource(resources, resId)
    }

    fun updateRenderState(
        state: PetState,
        facingRight: Boolean,
        animTime: Float,
        scaleX: Float,
        scaleY: Float,
        rotationDeg: Float
    ) {
        this.currentState = state
        this.facingRight = facingRight
        this.animTime = animTime
        this.scaleXFactor = scaleX
        this.scaleYFactor = scaleY
        this.rotationDeg = rotationDeg
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width <= 0 || height <= 0) return

        val spriteKey = pickSpriteKey()
        val bmp = sprites[spriteKey] ?: return

        val flipX = when (currentState) {
            PetState.CLIMB_LEFT -> true
            PetState.CLIMB_RIGHT -> false
            PetState.WALK -> !facingRight
            else -> !facingRight && (currentState == PetState.HAPPY)
        }

        // Subtle procedural liveliness offsets
        var offsetY = 0f
        var extraScaleX = scaleXFactor
        var extraScaleY = scaleYFactor
        var extraRot = rotationDeg

        when (currentState) {
            PetState.WALK -> {
                offsetY = -abs(sin(animTime * 6.0f * Math.PI.toFloat() * 0.5f)) * height * 0.015f
            }
            PetState.HAPPY -> {
                val jumpPhase = abs(sin(animTime * 7.5f))
                offsetY = -jumpPhase * height * 0.10f
            }
            PetState.IDLE, PetState.SIT_BLINK -> {
                val breath = sin(animTime * 2.6f) * 0.018f
                extraScaleY += breath
                extraScaleX -= breath * 0.5f
            }
            PetState.SLEEP -> {
                val breath = sin(animTime * 1.8f) * 0.025f
                extraScaleX += breath
                extraScaleY -= breath * 0.5f
            }
            PetState.DRAG -> {
                extraRot += sin(animTime * 8.0f) * 3.5f
            }
            PetState.CLIMB_LEFT, PetState.CLIMB_RIGHT, PetState.FALL -> Unit
        }

        canvas.save()
        val cx = width * 0.5f
        val cy = height * 0.5f
        val pivotY = if (currentState == PetState.DRAG) height * 0.2f else height * 0.92f

        canvas.translate(0f, offsetY)
        canvas.rotate(extraRot, cx, pivotY)
        canvas.scale(
            if (flipX) -extraScaleX else extraScaleX,
            extraScaleY,
            cx,
            pivotY
        )

        val scale = minOf(width.toFloat() / bmp.width, height.toFloat() / bmp.height)
        val drawW = bmp.width * scale
        val drawH = bmp.height * scale
        val left = (width - drawW) * 0.5f
        val top = (height - drawH) * 0.5f

        val dst = android.graphics.RectF(left, top, left + drawW, top + drawH)
        canvas.drawBitmap(bmp, null, dst, paint)
        canvas.restore()
    }

    private fun pickSpriteKey(): String {
        return when (currentState) {
            PetState.IDLE -> {
                // Blink briefly every ~3.2 seconds
                val cycle = animTime % 3.2f
                if (cycle > 2.95f) "idle_2" else "idle_1"
            }
            PetState.SIT_BLINK -> {
                val cycle = animTime % 1.8f
                if (cycle < 0.7f) "idle_2" else "idle_1"
            }
            PetState.WALK -> {
                val step = ((animTime * 6.0f).toInt()) % 4
                "walk_${step + 1}"
            }
            PetState.HAPPY -> "happy"
            PetState.SLEEP -> "sleep"
            PetState.DRAG, PetState.FALL -> "drag"
            PetState.CLIMB_LEFT, PetState.CLIMB_RIGHT -> {
                val step = ((animTime * 5.4f).toInt()) % 4
                "climb_${step + 1}"
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downRawX = event.rawX
                downRawY = event.rawY
                isDragging = false
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                val dx = event.rawX - downRawX
                val dy = event.rawY - downRawY
                if (!isDragging && (dx * dx + dy * dy) > touchSlop * touchSlop) {
                    isDragging = true
                    pendingSingleTapRunnable?.let { removeCallbacks(it) }
                    pendingSingleTapRunnable = null
                    listener.onDragStart(event.rawX, event.rawY)
                }
                if (isDragging) {
                    listener.onDragMove(event.rawX, event.rawY)
                }
                return true
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (isDragging) {
                    isDragging = false
                    listener.onDragEnd()
                } else if (event.actionMasked == MotionEvent.ACTION_UP) {
                    val now = System.currentTimeMillis()
                    if (now - lastTapUpTime < 280L) {
                        pendingSingleTapRunnable?.let { removeCallbacks(it) }
                        pendingSingleTapRunnable = null
                        lastTapUpTime = 0L
                        listener.onDoubleTap()
                    } else {
                        lastTapUpTime = now
                        val runnable = Runnable {
                            pendingSingleTapRunnable = null
                            listener.onSingleTap()
                        }
                        pendingSingleTapRunnable = runnable
                        postDelayed(runnable, 260L)
                    }
                }
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun onDetachedFromWindow() {
        pendingSingleTapRunnable?.let { removeCallbacks(it) }
        pendingSingleTapRunnable = null
        super.onDetachedFromWindow()
    }
}
