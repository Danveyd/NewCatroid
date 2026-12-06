package org.catrobat.catroid.ui.design

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import android.view.animation.PathInterpolator
import androidx.core.content.ContextCompat
import org.catrobat.catroid.R
import kotlin.math.max
import kotlin.math.min

class NcSegmentedToggle @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val density = resources.displayMetrics.density
    private fun dp(v: Float): Float = v * density
    private fun sp(v: Float): Float = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, resources.displayMetrics)

    private val m3Interpolator = PathInterpolator(0.2f, 0f, 0f, 1f)

    private val colorBorder = ContextCompat.getColor(context, R.color.nc_outline_field)
    private val colorSelectedBg = ContextCompat.getColor(context, R.color.nc_accent)
    private val colorSelectedFg = ContextCompat.getColor(context, R.color.nc_on_accent)
    private val colorNormalFg = ContextCompat.getColor(context, R.color.nc_text_primary)
    private val colorRipple = Color.argb(45, Color.red(colorSelectedBg), Color.green(colorSelectedBg), Color.blue(colorSelectedBg))

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1f)
        color = colorBorder
    }
    private val checkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(2.1f)
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = colorSelectedFg
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = sp(13f)
        typeface = android.graphics.Typeface.DEFAULT_BOLD
        textAlign = Paint.Align.LEFT
    }
    private val ripplePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = colorRipple
    }

    private val outerRect = RectF()
    private val segRect = RectF()
    private val clipPath = Path()

    private var labels: List<String> = emptyList()
    private var selectFractions = FloatArray(0)
    private var animators = arrayOfNulls<ValueAnimator>(0)

    private var pressedIndex = -1
    private var rippleX = 0f
    private var rippleY = 0f
    private var rippleRadius = 0f
    private var rippleAlpha = 0f
    private var rippleAnim: ValueAnimator? = null

    var selectedIndex: Int = 0
        private set

    var showIndicator: Boolean = true
        set(value) {
            field = value
            recomputeTextSize()
            invalidate()
        }

    var onSelectionChanged: ((Int) -> Unit)? = null

    init {
        isClickable = true
        isFocusable = true
    }

    fun setOptions(options: List<String>, initialIndex: Int = 0) {
        animators.forEach { it?.cancel() }
        labels = options
        selectedIndex = initialIndex.coerceIn(0, (options.size - 1).coerceAtLeast(0))
        selectFractions = FloatArray(options.size) { if (it == selectedIndex) 1f else 0f }
        animators = arrayOfNulls(options.size)
        recomputeTextSize()
        invalidate()
    }

    fun select(index: Int, notify: Boolean = false) {
        if (index !in labels.indices || index == selectedIndex) return
        val prev = selectedIndex
        selectedIndex = index
        animateSegment(prev, 0f)
        animateSegment(index, 1f)
        MotionKit.hapticTick(this)
        if (notify) onSelectionChanged?.invoke(index)
    }

    private fun animateSegment(idx: Int, target: Float) {
        animators[idx]?.cancel()
        val start = selectFractions[idx]
        animators[idx] = ValueAnimator.ofFloat(start, target).apply {
            duration = 220L
            interpolator = m3Interpolator
            addUpdateListener {
                selectFractions[idx] = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    private fun launchRipple(idx: Int, x: Float, y: Float) {
        rippleAnim?.cancel()
        pressedIndex = idx
        rippleX = x
        rippleY = y
        val segW = if (labels.isNotEmpty()) width.toFloat() / labels.size else width.toFloat()
        val maxR = max(segW, height.toFloat()) * 0.9f
        rippleAnim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 320L
            interpolator = m3Interpolator
            addUpdateListener {
                val f = it.animatedValue as Float
                rippleRadius = maxR * f
                rippleAlpha = 1f - f
                invalidate()
            }
            start()
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val desiredH = dp(42f).toInt()
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = resolveSize(desiredH, heightMeasureSpec)
        setMeasuredDimension(w, h)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        recomputeTextSize()
    }

    private fun recomputeTextSize() {
        if (width <= 0 || labels.isEmpty()) return
        val segW = width.toFloat() / labels.size
        val checkReserve = if (showIndicator) dp(20f) else 0f
        val availTextW = (segW - dp(16f) - checkReserve).coerceAtLeast(dp(24f))

        var sizeSp = 13f
        while (sizeSp > 9.5f) {
            textPaint.textSize = sp(sizeSp)
            val maxW = labels.maxOf { textPaint.measureText(it) }
            if (maxW <= availTextW) break
            sizeSp -= 0.5f
        }
    }

    override fun onDraw(canvas: Canvas) {
        val count = labels.size
        if (count == 0 || width <= 0 || height <= 0) return

        val w = width.toFloat()
        val h = height.toFloat()
        val r = h / 2f
        val halfStroke = dp(0.5f)
        outerRect.set(halfStroke, halfStroke, w - halfStroke, h - halfStroke)

        clipPath.reset()
        clipPath.addRoundRect(outerRect, r, r, Path.Direction.CW)

        val saveClip = canvas.save()
        canvas.clipPath(clipPath)

        val segW = w / count
        val cy = h / 2f
        val textBaseline = cy - (textPaint.descent() + textPaint.ascent()) / 2f
        val checkTotalSlot = if (showIndicator) dp(19f) else 0f

        for (i in 0 until count) {
            val left = i * segW
            val right = left + segW
            val frac = selectFractions[i]

            // 1. Заливка выбранного сегмента
            if (frac > 0.005f) {
                fillPaint.color = colorSelectedBg
                fillPaint.alpha = (255 * frac).toInt().coerceIn(0, 255)
                segRect.set(left, 0f, right, h)
                canvas.drawRect(segRect, fillPaint)
            }

            // 2. Ripple внутри сегмента
            if (i == pressedIndex && rippleAlpha > 0.01f) {
                val saveSeg = canvas.save()
                canvas.clipRect(left, 0f, right, h)
                ripplePaint.alpha = (55 * rippleAlpha).toInt().coerceIn(0, 255)
                canvas.drawCircle(rippleX, rippleY, rippleRadius, ripplePaint)
                canvas.restoreToCount(saveSeg)
            }

            // 3. Галочка + текст (единый ровный baseline, ноль вертикальных прыжков)
            val label = labels[i]
            val textW = textPaint.measureText(label)
            val animSlot = checkTotalSlot * frac
            val contentW = animSlot + textW
            val startX = left + (segW - contentW) / 2f

            if (showIndicator && frac > 0.05f) {
                val iconCx = startX + dp(7f) * frac
                val iconR = dp(4.8f) * (0.5f + 0.5f * frac)
                checkPaint.alpha = (255 * frac).toInt().coerceIn(0, 255)
                canvas.drawLine(iconCx - iconR * 0.85f, cy, iconCx - iconR * 0.15f, cy + iconR * 0.68f, checkPaint)
                canvas.drawLine(iconCx - iconR * 0.15f, cy + iconR * 0.68f, iconCx + iconR * 0.9f, cy - iconR * 0.55f, checkPaint)
            }

            textPaint.color = blendColors(colorNormalFg, colorSelectedFg, frac)
            canvas.drawText(label, startX + animSlot, textBaseline, textPaint)

            // 4. Вертикальный разделитель между сегментами
            if (i > 0) {
                canvas.drawLine(left, 0f, left, h, borderPaint)
            }
        }

        canvas.restoreToCount(saveClip)

        // Внешняя тонкая рамка пилюли
        canvas.drawRoundRect(outerRect, r, r, borderPaint)
    }

    private fun blendColors(c1: Int, c2: Int, ratio: Float): Int {
        val inv = 1f - ratio
        val a = (Color.alpha(c1) * inv + Color.alpha(c2) * ratio).toInt()
        val r = (Color.red(c1) * inv + Color.red(c2) * ratio).toInt()
        val g = (Color.green(c1) * inv + Color.green(c2) * ratio).toInt()
        val b = (Color.blue(c1) * inv + Color.blue(c2) * ratio).toInt()
        return Color.argb(a, r, g, b)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!isEnabled || labels.isEmpty()) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val idx = ((event.x / width) * labels.size).toInt().coerceIn(0, labels.lastIndex)
                launchRipple(idx, event.x, event.y)
                return true
            }
            MotionEvent.ACTION_UP -> {
                val idx = ((event.x / width) * labels.size).toInt().coerceIn(0, labels.lastIndex)
                if (event.y >= -dp(16f) && event.y <= height + dp(16f)) {
                    select(idx, notify = true)
                }
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        animators.forEach { it?.cancel() }
        rippleAnim?.cancel()
    }
}
