package org.catrobat.catroid.ui.design

import android.animation.ValueAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.TextUtils
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.view.animation.PathInterpolator
import android.widget.LinearLayout
import androidx.appcompat.widget.AppCompatTextView
import androidx.core.content.ContextCompat
import androidx.core.widget.TextViewCompat
import org.catrobat.catroid.R

class NcSegmentedToggle @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : LinearLayout(context, attrs, defStyleAttr) {

    private val density = resources.displayMetrics.density
    private fun dp(v: Float): Float = v * density
    private fun dpInt(v: Float): Int = (v * density).toInt()

    private val m3Interpolator = PathInterpolator(0.2f, 0f, 0f, 1f)
    private val colorBorder = ContextCompat.getColor(context, R.color.nc_outline_field)
    private val colorSelectedBg = ContextCompat.getColor(context, R.color.nc_accent)
    private val colorSelectedFg = ContextCompat.getColor(context, R.color.nc_on_accent)
    private val colorNormalFg = ContextCompat.getColor(context, R.color.nc_text_primary)

    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1f)
        color = colorBorder
    }

    private val items = mutableListOf<SegmentButton>()
    var selectedIndex: Int = 0
        private set

    var showIndicator: Boolean = true
    var onSelectionChanged: ((Int) -> Unit)? = null

    init {
        orientation = HORIZONTAL
        setWillNotDraw(false)

        val divider = GradientDrawable().apply {
            setColor(colorBorder)
            setSize(dpInt(1f), LayoutParams.MATCH_PARENT)
        }
        dividerDrawable = divider
        showDividers = SHOW_DIVIDER_MIDDLE

        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, view.height / 2f)
            }
        }
        clipToOutline = true
    }

    fun setOptions(labels: List<String>, initialIndex: Int = 0) {
        removeAllViews()
        items.clear()
        selectedIndex = initialIndex.coerceIn(0, (labels.size - 1).coerceAtLeast(0))

        labels.forEachIndexed { index, label ->
            val seg = SegmentButton(context, label).apply {
                layoutParams = LayoutParams(0, dpInt(42f), 1f)
                setSelectedState(index == selectedIndex, animate = false)
                setOnClickListener {
                    select(index, notify = true)
                }
            }
            items.add(seg)
            addView(seg)
        }
        invalidateOutline()
    }

    fun select(index: Int, notify: Boolean = false) {
        if (index !in items.indices || index == selectedIndex) return
        val prev = selectedIndex
        selectedIndex = index
        items[prev].setSelectedState(false, animate = true)
        items[index].setSelectedState(true, animate = true)
        MotionKit.hapticTick(this)
        if (notify) onSelectionChanged?.invoke(index)
    }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        val half = dp(0.5f)
        val r = height / 2f
        canvas.drawRoundRect(half, half, width - half, height - half, r, r, borderPaint)
    }

    private inner class SegmentButton(context: Context, label: String) : LinearLayout(context) {
        private val checkIcon: CheckMarkView
        private val textView: AppCompatTextView
        private val bgDrawable = GradientDrawable().apply { setColor(Color.TRANSPARENT) }
        private var anim: ValueAnimator? = null
        private var currentFraction = 0f

        init {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER
            isClickable = true
            isFocusable = true
            setPadding(dpInt(8f), 0, dpInt(8f), 0)

            val rippleColor = Color.argb(38, Color.red(colorSelectedBg), Color.green(colorSelectedBg), Color.blue(colorSelectedBg))
            val mask = GradientDrawable().apply { setColor(Color.WHITE) }
            background = RippleDrawable(ColorStateList.valueOf(rippleColor), bgDrawable, mask)

            checkIcon = CheckMarkView(context).apply {
                layoutParams = LayoutParams(0, dpInt(16f))
            }

            textView = AppCompatTextView(context).apply {
                text = label
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                gravity = Gravity.CENTER
                setTextColor(colorNormalFg)
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(
                    this, 10, 13, 1, TypedValue.COMPLEX_UNIT_SP
                )
            }

            addView(checkIcon)
            addView(textView)
        }

        fun setSelectedState(selected: Boolean, animate: Boolean) {
            val target = if (selected) 1f else 0f
            bgDrawable.setColor(if (selected) colorSelectedBg else Color.TRANSPARENT)
            textView.setTextColor(if (selected) colorSelectedFg else colorNormalFg)

            if (!showIndicator) {
                checkIcon.visibility = View.GONE
                return
            }
            checkIcon.visibility = View.VISIBLE

            if (!animate) {
                anim?.cancel()
                applyCheckFraction(target)
                return
            }

            anim?.cancel()
            anim = ValueAnimator.ofFloat(currentFraction, target).apply {
                duration = 200L
                interpolator = m3Interpolator
                addUpdateListener {
                    applyCheckFraction(it.animatedValue as Float)
                }
                start()
            }
        }

        private fun applyCheckFraction(f: Float) {
            currentFraction = f
            val lp = checkIcon.layoutParams as LayoutParams
            lp.width = (dp(16f) * f).toInt()
            lp.marginEnd = (dp(5f) * f).toInt()
            checkIcon.layoutParams = lp
            checkIcon.alpha = f
        }
    }

    private inner class CheckMarkView(context: Context) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = dp(2.1f)
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            color = colorSelectedFg
        }

        override fun onDraw(canvas: Canvas) {
            if (width <= 2) return
            val cx = width / 2f
            val cy = height / 2f
            val r = dp(5f)
            canvas.drawLine(cx - r * 0.85f, cy, cx - r * 0.15f, cy + r * 0.7f, paint)
            canvas.drawLine(cx - r * 0.15f, cy + r * 0.7f, cx + r * 0.9f, cy - r * 0.55f, paint)
        }
    }
}
