package org.catrobat.catroid.ui.design

import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.animation.PathInterpolator
import android.widget.CompoundButton
import androidx.core.content.ContextCompat
import org.catrobat.catroid.R
import kotlin.math.max

class NcSwitch @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : CompoundButton(context, attrs, defStyleAttr) {

    private val density = resources.displayMetrics.density
    private fun dp(v: Float): Float = v * density
    private fun dpInt(v: Float): Int = (v * density).toInt()

    var showIcon: Boolean = true
        set(value) {
            field = value
            invalidate()
        }

    // M3 Motion cubic-bezier(0.2, 0, 0, 1)
    private val m3Interpolator = PathInterpolator(0.2f, 0f, 0f, 1f)
    private val argbEvaluator = ArgbEvaluator()

    // Exact colors aligned to NewCatroid Tinted Blue-Dark
    private val trackColorOn = ContextCompat.getColor(context, R.color.nc_accent)
    private val trackColorOff = ContextCompat.getColor(context, R.color.nc_surface_elevated)
    private val borderColorOff = ContextCompat.getColor(context, R.color.nc_outline_field)

    private val thumbColorOn = ContextCompat.getColor(context, R.color.nc_on_accent)
    private val thumbColorOff = ContextCompat.getColor(context, R.color.nc_text_secondary)
    private val iconColorOn = ContextCompat.getColor(context, R.color.nc_accent)
    private val iconColorOff = ContextCompat.getColor(context, R.color.nc_surface_elevated)
    private val stateLayerOn = Color.argb(32, Color.red(trackColorOn), Color.green(trackColorOn), Color.blue(trackColorOn))
    private val stateLayerOff = Color.argb(30, 240, 245, 250)

    private val trackFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val trackStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(2f)
    }
    private val stateLayerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val thumbPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(2.1f)
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    private val trackRect = RectF()

    private var isReady = false
    private var checkFraction = 0f
    private var pressFraction = 0f
    private var checkAnimator: ValueAnimator? = null
    private var pressAnimator: ValueAnimator? = null

    init {
        buttonDrawable = null
        gravity = Gravity.CENTER_VERTICAL or Gravity.START
        isClickable = true
        isFocusable = true
        setTextColor(ContextCompat.getColor(context, R.color.nc_text_primary))
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        minHeight = max(minimumHeight, dpInt(52f))

        checkFraction = if (isChecked) 1f else 0f
        isReady = true
    }

    override fun getCompoundPaddingRight(): Int {
        // 52dp track + 14dp gap between text and switch
        return super.getCompoundPaddingRight() + dpInt(66f)
    }

    override fun performClick(): Boolean {
        MotionKit.hapticTick(this)
        return super.performClick()
    }

    override fun setChecked(checked: Boolean) {
        val changed = isChecked != checked
        super.setChecked(checked)
        if (!isReady) return
        if (changed && isAttachedToWindow) {
            animateCheck(if (checked) 1f else 0f)
        } else {
            checkAnimator?.cancel()
            checkFraction = if (checked) 1f else 0f
            invalidate()
        }
    }

    override fun setPressed(pressed: Boolean) {
        val changed = isPressed != pressed
        super.setPressed(pressed)
        if (!isReady) return
        if (changed) {
            animatePress(if (pressed) 1f else 0f)
        }
    }

    private fun animateCheck(target: Float) {
        checkAnimator?.cancel()
        checkAnimator = ValueAnimator.ofFloat(checkFraction, target).apply {
            duration = 280L
            interpolator = m3Interpolator
            addUpdateListener {
                checkFraction = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    private fun animatePress(target: Float) {
        pressAnimator?.cancel()
        pressAnimator = ValueAnimator.ofFloat(pressFraction, target).apply {
            duration = 160L
            interpolator = m3Interpolator
            addUpdateListener {
                pressFraction = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val alphaMult = if (isEnabled) 1f else 0.38f
        val trackW = dp(52f)
        val trackH = dp(32f)
        val halfStroke = dp(1f)

        val rightEdge = width - paddingRight.toFloat()
        val trackLeft = rightEdge - trackW
        val cy = height / 2f
        val trackTop = cy - trackH / 2f
        val trackRadius = trackH / 2f

        // 1. Track fill + 2dp border
        trackRect.set(
            trackLeft + halfStroke,
            trackTop + halfStroke,
            rightEdge - halfStroke,
            trackTop + trackH - halfStroke
        )
        val fillCol = argbEvaluator.evaluate(checkFraction, trackColorOff, trackColorOn) as Int
        val borderCol = argbEvaluator.evaluate(checkFraction, borderColorOff, trackColorOn) as Int
        trackFillPaint.color = applyAlpha(fillCol, alphaMult)
        trackStrokePaint.color = applyAlpha(borderCol, alphaMult)

        canvas.drawRoundRect(trackRect, trackRadius, trackRadius, trackFillPaint)
        canvas.drawRoundRect(trackRect, trackRadius, trackRadius, trackStrokePaint)

        // 2. Thumb center (travels 20dp: 16dp -> 36dp inside 52dp track)
        val thumbCx = trackLeft + dp(16f) + dp(20f) * checkFraction

        // 3. 40dp circular state layer on press
        if (pressFraction > 0.01f) {
            val layerCol = argbEvaluator.evaluate(checkFraction, stateLayerOff, stateLayerOn) as Int
            stateLayerPaint.color = applyAlpha(layerCol, pressFraction * alphaMult)
            canvas.drawCircle(thumbCx, cy, dp(20f), stateLayerPaint)
        }

        // 4. Thumb diameter: 24dp (or 16dp off without icon), expands to 28dp (or 24dp) on press
        val restOffDiam = if (showIcon) dp(24f) else dp(16f)
        val restDiam = restOffDiam + (dp(24f) - restOffDiam) * checkFraction
        val pressedOffDiam = if (showIcon) dp(28f) else dp(24f)
        val pressedDiam = pressedOffDiam + (dp(28f) - pressedOffDiam) * checkFraction
        val currentDiam = restDiam + (pressedDiam - restDiam) * pressFraction

        val thumbCol = argbEvaluator.evaluate(checkFraction, thumbColorOff, thumbColorOn) as Int
        thumbPaint.color = applyAlpha(thumbCol, alphaMult)
        canvas.drawCircle(thumbCx, cy, currentDiam / 2f, thumbPaint)

        // 5. Animated icons inside thumb (checkmark vs cross)
        if (showIcon) {
            // Checkmark (visible when checked)
            if (checkFraction > 0.05f) {
                val s = 0.5f + 0.5f * checkFraction
                iconPaint.color = applyAlpha(iconColorOn, checkFraction * alphaMult)
                val r = dp(5.5f) * s
                canvas.drawLine(thumbCx - r * 0.85f, cy + r * 0.05f, thumbCx - r * 0.15f, cy + r * 0.7f, iconPaint)
                canvas.drawLine(thumbCx - r * 0.15f, cy + r * 0.7f, thumbCx + r * 0.9f, cy - r * 0.55f, iconPaint)
            }
            // Cross (visible when unchecked)
            val inv = 1f - checkFraction
            if (inv > 0.05f) {
                val s = 0.5f + 0.5f * inv
                iconPaint.color = applyAlpha(iconColorOff, inv * alphaMult)
                val r = dp(4.2f) * s
                canvas.drawLine(thumbCx - r, cy - r, thumbCx + r, cy + r, iconPaint)
                canvas.drawLine(thumbCx + r, cy - r, thumbCx - r, cy + r, iconPaint)
            }
        }
    }

    private fun applyAlpha(color: Int, factor: Float): Int {
        val a = (Color.alpha(color) * factor).toInt().coerceIn(0, 255)
        return Color.argb(a, Color.red(color), Color.green(color), Color.blue(color))
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        checkAnimator?.cancel()
        pressAnimator?.cancel()
    }
}
