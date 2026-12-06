package org.catrobat.catroid.ui.design

import android.animation.ArgbEvaluator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.dynamicanimation.animation.DynamicAnimation
import androidx.dynamicanimation.animation.FloatValueHolder
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import org.catrobat.catroid.R
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign

enum class IslandType {
    INFO,
    SUCCESS,
    ERROR,
    PROGRESS
}

data class IslandState(
    val type: IslandType,
    val title: String,
    val subtitle: String? = null,
    val progress: Int = -1, // -1 = indeterminate, 0..100 = determinate
    val cancelHint: String = "Отпустить для отмены",
    val cancellable: Boolean = false,
    val onCancel: (() -> Unit)? = null,
    val onTap: (() -> Unit)? = null
)

class DynamicIslandView(context: Context) : FrameLayout(context) {

    private val density = resources.displayMetrics.density
    private fun dp(value: Float): Float = value * density
    private fun dpInt(value: Float): Int = (value * density).toInt()

    // Colors
    private val colorBgDefault = ContextCompat.getColor(context, R.color.nc_island_bg)
    private val colorBgCancel = ContextCompat.getColor(context, R.color.nc_danger_container)
    private val colorStrokeDefault = ContextCompat.getColor(context, R.color.nc_outline)
    private val colorAccent = ContextCompat.getColor(context, R.color.nc_accent)
    private val colorSuccess = ContextCompat.getColor(context, R.color.nc_success)
    private val colorDanger = ContextCompat.getColor(context, R.color.nc_danger)
    private val colorTextPrimary = ContextCompat.getColor(context, R.color.nc_text_primary)
    private val colorTextSecondary = ContextCompat.getColor(context, R.color.nc_text_secondary)
    private val argbEvaluator = ArgbEvaluator()

    // Paints
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = colorBgDefault
    }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1f)
        color = colorStrokeDefault
    }
    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(2.2f)
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = colorAccent
    }
    private val progressTrackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(45, 255, 255, 255)
    }
    private val progressFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = colorAccent
    }

    // Geometry
    private val pillRect = RectF()
    private val clipPath = Path()
    private val iconRect = RectF()
    private val barRect = RectF()

    private var currentWidth = dp(180f)
    private var currentHeight = dp(48f)
    private var currentRadius = dp(24f)
    private var displayedProgress = 0f
    private var spinnerAngle = 0f

    // Springs for capsule morphing (zero requestLayout!)
    private val widthSpring = createValueSpring(currentWidth) { v ->
        currentWidth = v
        updatePillGeometry()
    }
    private val heightSpring = createValueSpring(currentHeight) { v ->
        currentHeight = v
        updatePillGeometry()
    }
    private val radiusSpring = createValueSpring(currentRadius) { v ->
        currentRadius = v
        updatePillGeometry()
    }
    private val progressSpring = createValueSpring(0f, SpringForce.DAMPING_RATIO_NO_BOUNCY, SpringForce.STIFFNESS_LOW) { v ->
        displayedProgress = v
        invalidate()
    }

    // Entry / exit & gesture springs
    private val txSpring = SpringAnimation(this, DynamicAnimation.TRANSLATION_X, 0f).apply {
        spring.dampingRatio = SpringForce.DAMPING_RATIO_MEDIUM_BOUNCY
        spring.stiffness = SpringForce.STIFFNESS_MEDIUM
    }
    private val tySpring = SpringAnimation(this, DynamicAnimation.TRANSLATION_Y, 0f).apply {
        spring.dampingRatio = 0.72f
        spring.stiffness = SpringForce.STIFFNESS_MEDIUM_LOW
    }
    private val rotSpring = SpringAnimation(this, DynamicAnimation.ROTATION, 0f).apply {
        spring.dampingRatio = SpringForce.DAMPING_RATIO_MEDIUM_BOUNCY
        spring.stiffness = SpringForce.STIFFNESS_MEDIUM
    }

    // Inner views
    private val contentBox: LinearLayout
    private val textColumn: LinearLayout
    private val titleView: TextView
    private val subtitleView: TextView
    private val percentView: TextView
    private val hintRow: TextView

    // State
    private var currentState: IslandState? = null
    private var isExpanded = false
    private var isShowing = false
    private var cancelDragFraction = 0f
    private var thresholdCrossed = false

    // Gesture tracking
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var velocityTracker: VelocityTracker? = null
    private var downRawX = 0f
    private var downRawY = 0f
    private var isDragging = false

    var onDismissedBySwipe: (() -> Unit)? = null

    init {
        setWillNotDraw(false)
        clipChildren = false
        clipToPadding = false
        elevation = dp(12f)
        visibility = View.GONE

        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                if (pillRect.width() > 2f && pillRect.height() > 2f) {
                    outline.setRoundRect(
                        pillRect.left.toInt(),
                        pillRect.top.toInt(),
                        pillRect.right.toInt(),
                        pillRect.bottom.toInt(),
                        currentRadius
                    )
                }
            }
        }

        // Content container anchored at bottom center
        contentBox = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dpInt(16f), dpInt(10f), dpInt(16f), dpInt(10f))
        }

        val topRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        // Spacer for canvas-drawn icon on the left
        val iconSpacer = View(context).apply {
            layoutParams = LinearLayout.LayoutParams(dpInt(24f), dpInt(24f)).apply {
                marginEnd = dpInt(10f)
            }
        }

        textColumn = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
        }

        titleView = TextView(context).apply {
            setTextColor(colorTextPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }

        subtitleView = TextView(context).apply {
            setTextColor(colorTextSecondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            visibility = View.GONE
        }

        percentView = TextView(context).apply {
            setTextColor(colorAccent)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(dpInt(10f), 0, 0, 0)
            visibility = View.GONE
        }

        hintRow = TextView(context).apply {
            setTextColor(colorTextSecondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setPadding(0, dpInt(8f), 0, 0)
            visibility = View.GONE
        }

        textColumn.addView(titleView)
        textColumn.addView(subtitleView)
        topRow.addView(iconSpacer)
        topRow.addView(textColumn)
        topRow.addView(percentView)

        contentBox.addView(topRow)
        contentBox.addView(hintRow)

        val contentLp = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
        addView(contentBox, contentLp)
    }

    private fun createValueSpring(
        initial: Float,
        damping: Float = 0.72f,
        stiffness: Float = 380f,
        onUpdate: (Float) -> Unit
    ): SpringAnimation {
        return SpringAnimation(FloatValueHolder(initial)).apply {
            spring = SpringForce(initial).apply {
                dampingRatio = damping
                this.stiffness = stiffness
            }
            addUpdateListener { _, value, _ -> onUpdate(value) }
        }
    }

    fun render(state: IslandState, animateEntrance: Boolean = true) {
        val wasShowing = isShowing
        val prevType = currentState?.type
        currentState = state
        isShowing = true

        if (state.type != IslandType.PROGRESS && isExpanded && state.subtitle.isNullOrBlank()) {
            isExpanded = false
        }

        // Cross-fade inner text gently on type change
        if (wasShowing && prevType != state.type) {
            contentBox.alpha = 0.4f
            contentBox.animate().alpha(1f).setDuration(150L).start()
        }

        applyTextContent(state)
        updateAccentColors(state.type)

        if (state.type == IslandType.PROGRESS && state.progress in 0..100) {
            progressSpring.animateToFinalPosition(state.progress.toFloat())
        } else {
            displayedProgress = 0f
        }

        visibility = View.VISIBLE
        measureAndMorphToTarget(!wasShowing)

        if (!wasShowing && animateEntrance) {
            translationX = 0f
            rotation = 0f
            translationY = dp(80f)
            alpha = 0f
            scaleX = 0.86f
            scaleY = 0.86f

            tySpring.cancel()
            tySpring.animateToFinalPosition(0f)
            MotionKit.animateScale(this, 1f, SpringForce.STIFFNESS_MEDIUM_LOW, 0.68f)
            animate().alpha(1f).setDuration(180L).start()

            when (state.type) {
                IslandType.ERROR -> MotionKit.hapticError(this)
                IslandType.SUCCESS -> MotionKit.hapticThreshold(this)
                else -> MotionKit.hapticTick(this)
            }
        } else if (!wasShowing) {
            translationX = 0f
            translationY = 0f
            rotation = 0f
            alpha = 1f
            scaleX = 1f
            scaleY = 1f
        }

        invalidate()
    }

    private fun applyTextContent(state: IslandState) {
        titleView.text = if (thresholdCrossed && canSwipeCancel()) state.cancelHint else state.title
        titleView.maxLines = if (isExpanded) 2 else 1

        val hasSub = !state.subtitle.isNullOrBlank()
        subtitleView.visibility = if (hasSub) View.VISIBLE else View.GONE
        subtitleView.text = state.subtitle ?: ""
        subtitleView.maxLines = if (isExpanded) 4 else 1

        val showPercent = state.type == IslandType.PROGRESS && state.progress in 0..100
        percentView.visibility = if (showPercent) View.VISIBLE else View.GONE
        if (showPercent) {
            percentView.text = "${state.progress}%"
        }

        if (isExpanded && canSwipeCancel()) {
            hintRow.visibility = View.VISIBLE
            hintRow.text = "← Смахните в сторону для отмены"
        } else {
            hintRow.visibility = View.GONE
        }

        val extraBottomPad = if (state.type == IslandType.PROGRESS) dpInt(14f) else dpInt(10f)
        contentBox.setPadding(dpInt(16f), dpInt(10f), dpInt(16f), extraBottomPad)
    }

    private fun updateAccentColors(type: IslandType) {
        val accent = when (type) {
            IslandType.SUCCESS -> colorSuccess
            IslandType.ERROR -> colorDanger
            IslandType.INFO, IslandType.PROGRESS -> colorAccent
        }
        iconPaint.color = accent
        progressFillPaint.color = accent
        percentView.setTextColor(accent)
    }

    private fun measureAndMorphToTarget(immediate: Boolean) {
        val screenWidth = resources.displayMetrics.widthPixels
        val maxPillWidth = (screenWidth - dpInt(32f)).coerceAtMost(dpInt(420f))
        val minPillWidth = if (isExpanded) (maxPillWidth * 0.88f).toInt() else dpInt(168f)

        val widthSpec = if (isExpanded) {
            MeasureSpec.makeMeasureSpec(maxPillWidth, MeasureSpec.EXACTLY)
        } else {
            MeasureSpec.makeMeasureSpec(maxPillWidth, MeasureSpec.AT_MOST)
        }
        val heightSpec = MeasureSpec.makeMeasureSpec(dpInt(220f), MeasureSpec.AT_MOST)

        contentBox.measure(widthSpec, heightSpec)
        val targetW = max(minPillWidth, contentBox.measuredWidth).toFloat()
        val targetH = max(dpInt(48f), contentBox.measuredHeight).toFloat()
        val targetR = if (isExpanded) dp(22f) else min(targetH / 2f, dp(26f))

        // Resize contentBox layout params only when width constraints change
        val lp = contentBox.layoutParams
        val desiredLpWidth = targetW.toInt()
        if (lp.width != desiredLpWidth) {
            lp.width = desiredLpWidth
            contentBox.layoutParams = lp
        }

        if (immediate) {
            widthSpring.cancel()
            heightSpring.cancel()
            radiusSpring.cancel()
            currentWidth = targetW
            currentHeight = targetH
            currentRadius = targetR
            widthSpring.setStartValue(targetW)
            heightSpring.setStartValue(targetH)
            radiusSpring.setStartValue(targetR)
            updatePillGeometry()
        } else {
            widthSpring.animateToFinalPosition(targetW)
            heightSpring.animateToFinalPosition(targetH)
            radiusSpring.animateToFinalPosition(targetR)
        }
    }

    fun hide(animated: Boolean = true, onEnd: (() -> Unit)? = null) {
        if (!isShowing && visibility == View.GONE) {
            onEnd?.invoke()
            return
        }
        isShowing = false
        isExpanded = false
        thresholdCrossed = false
        cancelDragFraction = 0f

        if (!animated) {
            visibility = View.GONE
            onEnd?.invoke()
            return
        }

        animate()
            .translationY(dp(80f))
            .alpha(0f)
            .scaleX(0.9f)
            .scaleY(0.9f)
            .setDuration(200L)
            .withEndAction {
                if (!isShowing) {
                    visibility = View.GONE
                    translationX = 0f
                    translationY = 0f
                    rotation = 0f
                    alpha = 1f
                    scaleX = 1f
                    scaleY = 1f
                }
                onEnd?.invoke()
            }
            .start()
    }

    fun collapseIfExpanded(): Boolean {
        if (!isExpanded) return false
        isExpanded = false
        currentState?.let {
            applyTextContent(it)
            measureAndMorphToTarget(false)
        }
        return true
    }

    private fun toggleExpand() {
        val state = currentState ?: return
        if (state.type != IslandType.PROGRESS && state.subtitle.isNullOrBlank()) {
            state.onTap?.invoke()
            return
        }
        isExpanded = !isExpanded
        MotionKit.hapticTick(this)
        applyTextContent(state)
        measureAndMorphToTarget(false)
        state.onTap?.invoke()
    }

    private fun canSwipeCancel(): Boolean {
        val st = currentState ?: return false
        return st.cancellable || st.onCancel != null || st.type != IslandType.PROGRESS
    }

    private fun updatePillGeometry() {
        val w = width.toFloat().takeIf { it > 0f } ?: currentWidth
        val h = height.toFloat().takeIf { it > 0f } ?: currentHeight
        val left = (w - currentWidth) / 2f
        val top = h - currentHeight
        pillRect.set(left, top, left + currentWidth, h)
        invalidateOutline()
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        updatePillGeometry()
    }

    override fun dispatchDraw(canvas: Canvas) {
        if (visibility != View.VISIBLE || pillRect.width() <= 2f) return

        // Interpolate colors during cancel drag
        bgPaint.color = argbEvaluator.evaluate(cancelDragFraction, colorBgDefault, colorBgCancel) as Int
        strokePaint.color = argbEvaluator.evaluate(cancelDragFraction, colorStrokeDefault, colorDanger) as Int

        // Draw capsule background & crisp 1dp border
        canvas.drawRoundRect(pillRect, currentRadius, currentRadius, bgPaint)
        canvas.drawRoundRect(pillRect, currentRadius, currentRadius, strokePaint)

        // Clip children & progress bar inside capsule
        clipPath.reset()
        clipPath.addRoundRect(pillRect, currentRadius, currentRadius, Path.Direction.CW)

        val saveCount = canvas.save()
        canvas.clipPath(clipPath)

        super.dispatchDraw(canvas)
        drawStatusIcon(canvas)
        drawProgressBar(canvas)

        canvas.restoreToCount(saveCount)

        if (isShowing && currentState?.type == IslandType.PROGRESS) {
            spinnerAngle = (spinnerAngle + 6f) % 360f
            postInvalidateOnAnimation()
        }
    }

    private fun drawStatusIcon(canvas: Canvas) {
        val state = currentState ?: return
        val iconSize = dp(18f)
        val cx = pillRect.left + dp(16f) + dp(12f)
        val cy = pillRect.top + dp(10f) + dp(14f)

        if (thresholdCrossed && canSwipeCancel()) {
            iconPaint.color = colorDanger
            val r = iconSize * 0.34f
            canvas.drawLine(cx - r, cy - r, cx + r, cy + r, iconPaint)
            canvas.drawLine(cx + r, cy - r, cx - r, cy + r, iconPaint)
            return
        }

        updateAccentColors(state.type)
        when (state.type) {
            IslandType.PROGRESS -> {
                val r = iconSize * 0.42f
                iconRect.set(cx - r, cy - r, cx + r, cy + r)
                val sweep = if (state.progress in 0..100) max(35f, state.progress * 3.6f) else 250f
                val start = if (state.progress in 0..100) -90f else spinnerAngle
                canvas.drawArc(iconRect, start, sweep, false, iconPaint)
            }
            IslandType.SUCCESS -> {
                val r = iconSize * 0.42f
                canvas.drawLine(cx - r * 0.8f, cy, cx - r * 0.15f, cy + r * 0.65f, iconPaint)
                canvas.drawLine(cx - r * 0.15f, cy + r * 0.65f, cx + r * 0.85f, cy - r * 0.55f, iconPaint)
            }
            IslandType.ERROR -> {
                val r = iconSize * 0.34f
                canvas.drawLine(cx - r, cy - r, cx + r, cy + r, iconPaint)
                canvas.drawLine(cx + r, cy - r, cx - r, cy + r, iconPaint)
            }
            IslandType.INFO -> {
                val r = iconSize * 0.42f
                canvas.drawCircle(cx, cy, r, iconPaint)
                canvas.drawLine(cx, cy - r * 0.1f, cx, cy + r * 0.45f, iconPaint)
                canvas.drawPoint(cx, cy - r * 0.42f, iconPaint)
            }
        }
    }

    private fun drawProgressBar(canvas: Canvas) {
        val state = currentState ?: return
        if (state.type != IslandType.PROGRESS) return

        val barH = dp(3f)
        val marginH = dp(18f)
        val bottom = pillRect.bottom - dp(5f)
        val left = pillRect.left + marginH
        val right = pillRect.right - marginH
        if (right <= left) return

        barRect.set(left, bottom - barH, right, bottom)
        canvas.drawRoundRect(barRect, barH / 2f, barH / 2f, progressTrackPaint)

        val trackW = right - left
        if (state.progress in 0..100) {
            val fillW = trackW * (displayedProgress.coerceIn(0f, 100f) / 100f)
            barRect.set(left, bottom - barH, left + fillW, bottom)
            canvas.drawRoundRect(barRect, barH / 2f, barH / 2f, progressFillPaint)
        } else {
            val segW = trackW * 0.32f
            val cycle = ((spinnerAngle / 360f) * (trackW + segW)) - segW
            val segL = max(left, left + cycle)
            val segR = min(right, left + cycle + segW)
            if (segR > segL) {
                barRect.set(segL, bottom - barH, segR, bottom)
                canvas.drawRoundRect(barRect, barH / 2f, barH / 2f, progressFillPaint)
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!isShowing) return false

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (!pillRect.contains(event.x, event.y)) {
                    if (isExpanded) {
                        collapseIfExpanded()
                        return true
                    }
                    return false
                }
                downRawX = event.rawX
                downRawY = event.rawY
                isDragging = false
                thresholdCrossed = false
                velocityTracker?.recycle()
                velocityTracker = VelocityTracker.obtain().apply { addMovement(event) }

                txSpring.cancel()
                rotSpring.cancel()
                MotionKit.animateScale(this, 0.96f, SpringForce.STIFFNESS_MEDIUM, SpringForce.DAMPING_RATIO_NO_BOUNCY)
                MotionKit.hapticTick(this)
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                velocityTracker?.addMovement(event)
                val dx = event.rawX - downRawX
                val dy = event.rawY - downRawY

                if (!isDragging && (abs(dx) > touchSlop || abs(dy) > touchSlop)) {
                    isDragging = true
                }

                if (isDragging) {
                    if (canSwipeCancel()) {
                        translationX = dx
                        rotation = (dx * 0.015f).coerceIn(-6f, 6f)
                        val threshold = max(dp(72f), currentWidth * 0.32f)
                        val ratio = (abs(dx) / threshold).coerceIn(0f, 1f)
                        cancelDragFraction = ratio

                        val nowCrossed = abs(dx) >= threshold
                        if (nowCrossed != thresholdCrossed) {
                            thresholdCrossed = nowCrossed
                            if (nowCrossed) {
                                MotionKit.hapticThreshold(this)
                            } else {
                                MotionKit.hapticTick(this)
                            }
                            currentState?.let { applyTextContent(it) }
                        }
                        invalidate()
                    } else {
                        // Rubber-band effect for non-cancellable tasks
                        translationX = dx * 0.22f
                        rotation = (dx * 0.004f).coerceIn(-2f, 2f)
                    }
                }
                return true
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                velocityTracker?.addMovement(event)
                velocityTracker?.computeCurrentVelocity(1000)
                val vx = velocityTracker?.xVelocity ?: 0f
                velocityTracker?.recycle()
                velocityTracker = null

                MotionKit.animateScale(this, 1f, SpringForce.STIFFNESS_LOW, SpringForce.DAMPING_RATIO_MEDIUM_BOUNCY)

                if (!isDragging && event.actionMasked == MotionEvent.ACTION_UP) {
                    toggleExpand()
                    return true
                }

                val dx = event.rawX - downRawX
                val threshold = max(dp(72f), currentWidth * 0.32f)
                val shouldCancel = event.actionMasked == MotionEvent.ACTION_UP &&
                    canSwipeCancel() &&
                    (abs(dx) >= threshold || abs(vx) > dp(900f))

                if (shouldCancel) {
                    val dir = if (abs(dx) > 10f) sign(dx) else sign(vx).takeIf { it != 0f } ?: 1f
                    val flyDistance = resources.displayMetrics.widthPixels * 0.85f * dir
                    val callback = currentState?.onCancel
                    isShowing = false
                    isExpanded = false
                    animate()
                        .translationX(flyDistance)
                        .rotation(dir * 10f)
                        .alpha(0f)
                        .setDuration(220L)
                        .withEndAction {
                            visibility = View.GONE
                            translationX = 0f
                            rotation = 0f
                            alpha = 1f
                            cancelDragFraction = 0f
                            thresholdCrossed = false
                            onDismissedBySwipe?.invoke()
                            callback?.invoke()
                        }
                        .start()
                } else {
                    cancelDragFraction = 0f
                    thresholdCrossed = false
                    currentState?.let { applyTextContent(it) }
                    txSpring.animateToFinalPosition(0f)
                    rotSpring.animateToFinalPosition(0f)
                    invalidate()
                }
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        velocityTracker?.recycle()
        velocityTracker = null
        widthSpring.cancel()
        heightSpring.cancel()
        radiusSpring.cancel()
        progressSpring.cancel()
        txSpring.cancel()
        tySpring.cancel()
        rotSpring.cancel()
    }
}
