package com.qiqipet.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.util.TypedValue
import android.view.View
import kotlin.math.sin
import kotlin.random.Random

class EffectBubbleView(context: Context) : View(context) {

    private data class HeartParticle(
        var x: Float,
        var y: Float,
        var vx: Float,
        var vy: Float,
        var life: Float,
        val maxLife: Float,
        val sizePx: Float,
        val phase: Float
    )

    private data class ZzzParticle(
        var x: Float,
        var y: Float,
        var life: Float,
        val maxLife: Float,
        val sizePx: Float
    )

    private val density = resources.displayMetrics.density
    private val hearts = mutableListOf<HeartParticle>()
    private val zzzList = mutableListOf<ZzzParticle>()

    private var bubbleText: String? = null
    private var bubbleLife = 0f
    private var bubbleMaxLife = 2.6f
    private var bubbleAnchorXNorm = 0.5f // 0..1 relative to this view's width
    private var textSizeSp = PetPrefs.DEFAULT_BUBBLE_TEXT_SP

    private var zzzCooldown = 0f

    private val bubbleFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FFFDF9")
        style = Paint.Style.FILL
    }

    private val bubbleStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#3A261B")
        style = Paint.Style.STROKE
        strokeWidth = 2.2f * density
    }

    private val bubbleShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(38, 58, 38, 27)
        style = Paint.Style.FILL
    }

    private val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#3A261B")
        textSize = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_SP,
            PetPrefs.DEFAULT_BUBBLE_TEXT_SP.toFloat(),
            resources.displayMetrics
        )
        isFakeBoldText = true
    }

    private val heartPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FF6B8B")
        textAlign = Paint.Align.CENTER
    }

    private val zzzPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#6D597A")
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }

    private val tailPath = Path()
    private val bubbleRect = RectF()

    val hasActiveEffects: Boolean
        get() = bubbleText != null || hearts.isNotEmpty() || zzzList.isNotEmpty()

    val isBubbleVisible: Boolean
        get() = bubbleText != null

    fun setBubbleTextSizeSp(sizeSp: Int) {
        val clamped = sizeSp.coerceIn(PetPrefs.MIN_BUBBLE_TEXT_SP, PetPrefs.MAX_BUBBLE_TEXT_SP)
        if (textSizeSp == clamped) return
        textSizeSp = clamped
        textPaint.textSize = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_SP,
            clamped.toFloat(),
            resources.displayMetrics
        )
        invalidate()
    }

    fun showBubble(text: String, anchorXNorm: Float) {
        bubbleText = text
        bubbleLife = 0f
        bubbleMaxLife = 2.7f
        bubbleAnchorXNorm = anchorXNorm.coerceIn(0.18f, 0.82f)
        invalidate()
    }

    fun updateBubbleAnchor(anchorXNorm: Float) {
        bubbleAnchorXNorm = anchorXNorm.coerceIn(0.18f, 0.82f)
    }

    fun spawnHearts(count: Int = 5) {
        val baseX = width * bubbleAnchorXNorm
        val baseY = height * 0.78f
        repeat(count) {
            hearts.add(
                HeartParticle(
                    x = baseX + (Random.nextFloat() - 0.5f) * 34f * density,
                    y = baseY + (Random.nextFloat() - 0.5f) * 14f * density,
                    vx = (Random.nextFloat() - 0.5f) * 28f * density,
                    vy = -(55f + Random.nextFloat() * 45f) * density,
                    life = 0f,
                    maxLife = 1.0f + Random.nextFloat() * 0.45f,
                    sizePx = (15f + Random.nextFloat() * 7f) * density,
                    phase = Random.nextFloat() * 6.28f
                )
            )
        }
        invalidate()
    }

    fun step(dt: Float, isSleeping: Boolean) {
        var dirty = false

        if (bubbleText != null) {
            bubbleLife += dt
            if (bubbleLife >= bubbleMaxLife) {
                bubbleText = null
            }
            dirty = true
        }

        if (hearts.isNotEmpty()) {
            val it = hearts.iterator()
            while (it.hasNext()) {
                val p = it.next()
                p.life += dt
                if (p.life >= p.maxLife) {
                    it.remove()
                } else {
                    p.x += (p.vx + sin(p.life * 6f + p.phase) * 18f * density) * dt
                    p.y += p.vy * dt
                }
            }
            dirty = true
        }

        if (isSleeping) {
            zzzCooldown -= dt
            if (zzzCooldown <= 0f) {
                zzzCooldown = 0.95f
                zzzList.add(
                    ZzzParticle(
                        x = width * bubbleAnchorXNorm + 14f * density,
                        y = height * 0.82f,
                        life = 0f,
                        maxLife = 1.8f,
                        sizePx = 13f * density
                    )
                )
            }
        } else {
            zzzCooldown = 0.1f
        }

        if (zzzList.isNotEmpty()) {
            val it = zzzList.iterator()
            while (it.hasNext()) {
                val z = it.next()
                z.life += dt
                if (z.life >= z.maxLife) {
                    it.remove()
                } else {
                    z.x += 12f * density * dt
                    z.y -= 32f * density * dt
                }
            }
            dirty = true
        }

        if (dirty) {
            invalidate()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width <= 0 || height <= 0) return

        // Draw Zzz
        for (z in zzzList) {
            val t = (z.life / z.maxLife).coerceIn(0f, 1f)
            val alpha = ((1f - t) * 230).toInt().coerceIn(0, 255)
            zzzPaint.alpha = alpha
            zzzPaint.textSize = z.sizePx * (0.9f + t * 0.45f)
            canvas.drawText("Z", z.x, z.y, zzzPaint)
        }

        // Draw Hearts
        for (p in hearts) {
            val t = (p.life / p.maxLife).coerceIn(0f, 1f)
            val alpha = if (t < 0.2f) {
                (t / 0.2f * 255).toInt()
            } else {
                ((1f - (t - 0.2f) / 0.8f) * 255).toInt()
            }.coerceIn(0, 255)
            heartPaint.alpha = alpha
            heartPaint.textSize = p.sizePx * (0.85f + sin(t * 3.14f) * 0.35f)
            canvas.drawText("♥", p.x, p.y, heartPaint)
        }

        // Draw Speech Bubble
        val text = bubbleText ?: return
        val fadeIn = (bubbleLife / 0.16f).coerceIn(0f, 1f)
        val fadeOut = ((bubbleMaxLife - bubbleLife) / 0.32f).coerceIn(0f, 1f)
        val alphaFactor = minOf(fadeIn, fadeOut)
        val alphaInt = (alphaFactor * 255).toInt().coerceIn(0, 255)

        val extraScale = (textSizeSp - 14).coerceAtLeast(0)
        val padH = (12f + extraScale * 0.35f) * density
        val padV = (8f + extraScale * 0.25f) * density
        val maxTextWidth = (width - padH * 2f - 16f * density).toInt()
            .coerceAtLeast((80f * density).toInt())

        val layout = StaticLayout.Builder.obtain(text, 0, text.length, textPaint, maxTextWidth)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setIncludePad(false)
            .build()

        var contentW = 0f
        for (i in 0 until layout.lineCount) {
            contentW = maxOf(contentW, layout.getLineWidth(i))
        }
        val boxW = (contentW + padH * 2f).coerceAtMost(width - 12f * density)
        val tailH = 8f * density
        val maxBoxH = (height - tailH - 12f * density).coerceAtLeast(32f * density)
        val boxH = (layout.height + padV * 2f).coerceAtMost(maxBoxH)

        val anchorX = (width * bubbleAnchorXNorm).coerceIn(22f * density, width - 22f * density)
        val boxLeft = (anchorX - boxW * 0.5f).coerceIn(6f * density, (width - boxW - 6f * density).coerceAtLeast(6f * density))
        val boxBottom = height - tailH - 6f * density
        val boxTop = (boxBottom - boxH).coerceAtLeast(6f * density)

        bubbleRect.set(boxLeft, boxTop, boxLeft + boxW, boxBottom)
        val radius = (14f + extraScale * 0.25f) * density

        bubbleShadowPaint.alpha = (38 * alphaFactor).toInt()
        bubbleFillPaint.alpha = alphaInt
        bubbleStrokePaint.alpha = alphaInt
        textPaint.alpha = alphaInt

        // Soft drop shadow
        canvas.drawRoundRect(
            bubbleRect.left,
            bubbleRect.top + 2f * density,
            bubbleRect.right,
            bubbleRect.bottom + 2f * density,
            radius,
            radius,
            bubbleShadowPaint
        )

        canvas.drawRoundRect(bubbleRect, radius, radius, bubbleFillPaint)
        canvas.drawRoundRect(bubbleRect, radius, radius, bubbleStrokePaint)

        // Bubble pointer tail
        val tipX = anchorX.coerceIn(bubbleRect.left + 16f * density, bubbleRect.right - 16f * density)
        tailPath.reset()
        tailPath.moveTo(tipX - 6f * density, bubbleRect.bottom - 1f)
        tailPath.lineTo(tipX, bubbleRect.bottom + tailH)
        tailPath.lineTo(tipX + 6f * density, bubbleRect.bottom - 1f)
        tailPath.close()
        canvas.drawPath(tailPath, bubbleFillPaint)

        // Draw only the two side edges of the tail outline
        canvas.drawLine(tipX - 6f * density, bubbleRect.bottom, tipX, bubbleRect.bottom + tailH, bubbleStrokePaint)
        canvas.drawLine(tipX, bubbleRect.bottom + tailH, tipX + 6f * density, bubbleRect.bottom, bubbleStrokePaint)

        canvas.save()
        canvas.translate(bubbleRect.left + (boxW - layout.width) * 0.5f, bubbleRect.top + padV)
        layout.draw(canvas)
        canvas.restore()
    }
}
