package com.shunno.app.ui

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.text.Layout
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.animation.LinearInterpolator
import androidx.appcompat.widget.AppCompatTextView
import androidx.core.content.ContextCompat
import com.shunno.app.R
import kotlin.math.cos
import kotlin.math.sin

/**
 * A TextView that can reveal its text like a pen writing on paper.
 *
 * The full text is laid out once. Each frame only clips the draw to the part
 * that is already "written" and adds a small ink nib at the writing point, so
 * the cost is one normal text draw per frame and there is no bitmap per
 * character. When writing ends (or the user taps) the view is a normal
 * TextView again, so the text stays selectable and copyable.
 */
class InkRevealTextView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = android.R.attr.textViewStyle
) : AppCompatTextView(context, attrs, defStyleAttr) {

    private val inkColor = ContextCompat.getColor(context, R.color.shunno_ink)
    private val normalColor = currentTextColor
    private val density = resources.displayMetrics.density

    private val glowWidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = withAlpha(inkColor, 38)
        style = Paint.Style.FILL
    }
    private val glowNearPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = withAlpha(inkColor, 82)
        style = Paint.Style.FILL
    }
    private val nibPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = inkColor
        style = Paint.Style.FILL
    }
    private val nibShinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(150, 255, 255, 255)
        style = Paint.Style.FILL
    }

    private val clipPath = Path()
    private var writing = false
    private var progress = 0f
    private var writingAnimator: ValueAnimator? = null
    private var settleAnimator: ValueAnimator? = null

    /** Start the pen reveal. Call after the text is set. */
    fun startWriting() {
        stopAnimators()
        val length = text?.length ?: 0
        if (length == 0) {
            writing = false
            if (currentTextColor != normalColor) setTextColor(normalColor)
            return
        }
        writing = true
        progress = 0f
        if (currentTextColor != inkColor) setTextColor(inkColor)
        invalidate()

        val animator = ValueAnimator.ofFloat(0f, 1f)
        animator.duration = durationFor(length)
        animator.interpolator = LinearInterpolator()
        animator.addUpdateListener {
            progress = it.animatedValue as Float
            invalidate()
        }
        animator.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                if (writing) {
                    writing = false
                    fadeInkToNormal()
                }
            }
        })
        writingAnimator = animator
        animator.start()
    }

    /** Show the full text at once and stop any running animation. */
    fun finishWriting() {
        writing = false
        stopAnimators()
        if (currentTextColor != normalColor) setTextColor(normalColor)
        invalidate()
    }

    override fun onDetachedFromWindow() {
        finishWriting()
        super.onDetachedFromWindow()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        // While the reply is being written, a tap skips the animation.
        if (writing) {
            when (event.actionMasked) {
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> finishWriting()
            }
            return true
        }
        return super.onTouchEvent(event)
    }

    override fun onDraw(canvas: Canvas) {
        if (!writing) {
            super.onDraw(canvas)
            return
        }
        val textLayout = layout
        val fullLength = textLayout?.text?.length ?: 0
        if (textLayout == null || fullLength == 0) {
            super.onDraw(canvas)
            return
        }

        val reveal = revealIndex(textLayout.text, (progress * fullLength).toInt())
        if (reveal >= fullLength) {
            super.onDraw(canvas)
            return
        }

        val padLeft = totalPaddingLeft.toFloat()
        val padTop = totalPaddingTop.toFloat()
        val lineCount = textLayout.lineCount
        var line = 0
        while (line < lineCount - 1 && reveal >= textLayout.getLineEnd(line)) line++

        // Reveal all lines above the pen, then the current line up to the pen.
        clipPath.rewind()
        val lineTop = padTop + textLayout.getLineTop(line)
        if (line > 0) {
            clipPath.addRect(0f, 0f, width.toFloat(), lineTop, Path.Direction.CW)
        }
        val lineStart = textLayout.getLineStart(line)
        val lineEnd = textLayout.getLineEnd(line)
        val onLine = reveal.coerceIn(lineStart, lineEnd)
        val penX = padLeft + textLayout.getPrimaryHorizontal(onLine)
        val lineLeft = padLeft + textLayout.getLineLeft(line) - 0.5f * density
        val lineBottom = padTop + textLayout.getLineBottom(line)
        clipPath.addRect(lineLeft, lineTop, penX + 0.5f * density, lineBottom, Path.Direction.CW)

        canvas.save()
        canvas.clipPath(clipPath)
        super.onDraw(canvas)
        canvas.restore()

        drawNib(canvas, penX, line, textLayout, padTop)
    }

    private fun drawNib(canvas: Canvas, penX: Float, line: Int, textLayout: Layout, padTop: Float) {
        // A small wobble gives the nib a slight hand-written feel.
        val wobbleX = sin(progress * 47f) * 0.6f * density
        val wobbleY = cos(progress * 61f) * 0.5f * density
        val x = (penX + wobbleX).coerceIn(0f, width.toFloat())
        val baseline = padTop + textLayout.getLineBaseline(line)
        val y = (baseline - textSize * 0.18f + wobbleY).coerceIn(0f, height.toFloat())

        canvas.drawCircle(x, y, 8f * density, glowWidePaint)
        canvas.drawCircle(x, y, 4.6f * density, glowNearPaint)
        canvas.drawCircle(x, y, 2.2f * density, nibPaint)
        canvas.drawCircle(x - 0.7f * density, y - 0.7f * density, 0.75f * density, nibShinePaint)
    }

    private fun fadeInkToNormal() {
        settleAnimator?.let { removeAnimator(it) }
        val animator = ValueAnimator.ofObject(ArgbEvaluator(), inkColor, normalColor)
        animator.duration = 180L
        animator.addUpdateListener {
            val color = it.animatedValue as Int
            if (currentTextColor != color) setTextColor(color)
            invalidate()
        }
        animator.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                if (currentTextColor != normalColor) setTextColor(normalColor)
                invalidate()
            }
        })
        settleAnimator = animator
        animator.start()
    }

    private fun stopAnimators() {
        writingAnimator?.let { removeAnimator(it) }
        writingAnimator = null
        settleAnimator?.let { removeAnimator(it) }
        settleAnimator = null
    }

    private fun removeAnimator(animator: ValueAnimator) {
        animator.removeAllUpdateListeners()
        animator.removeAllListeners()
        animator.cancel()
    }

    // Reading speed: about 26-35 characters per second; long replies go faster.
    private fun durationFor(length: Int): Long {
        val ms = when {
            length <= 200 -> length * 1000L / 26L
            length <= 500 -> length * 1000L / 35L
            else -> length * 1000L / 70L
        }
        return ms.coerceIn(420L, 9000L)
    }

    // Do not cut a surrogate pair (emoji) in half.
    private fun revealIndex(text: CharSequence, raw: Int): Int {
        var index = raw.coerceIn(0, text.length)
        if (index in 1 until text.length &&
            Character.isLowSurrogate(text[index]) &&
            Character.isHighSurrogate(text[index - 1])
        ) {
            index--
        }
        return index
    }

    private fun withAlpha(color: Int, alpha: Int): Int =
        Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color))
}
