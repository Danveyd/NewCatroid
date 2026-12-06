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
import android.graphics.drawable.GradientDrawable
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
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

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
    val cancelLabel: String = "Отменить",
    val actionLabel: String? = null,
    val cancellable: Boolean = false,
    val onCancel: (() -> Unit)? = null,
    val onAction: (() -> Unit)? = null,
    val onTap: (() -> Unit)? = null
)

class DynamicIslandView(context: Context) : FrameLayout(context) {

    private val density = resources.displayMetrics.density
    private fun dp(value: Float): Float = value * density
    private fun dpInt(value: Float): Int = (value * density).toInt()

    // Colors
    private val colorBgDefault = ContextCompat.getColor(context, R.color.nc_island_bg)
    private val colorBgCancel = ContextCompat.getColor(context, R.color.nc_danger_container)
    private val colorAccent = ContextCompat.getColor(context, R.color.nc_accent)
    private val colorAccentContainer = ContextCompat.getColor(context, R.color.nc_accent_container)
    private val colorSuccess = ContextCompat.getColor(context, R.color.nc_success)
    private val colorDanger = ContextCompat.getColor(context, R.color.nc_danger)
    private val colorDangerContainer = ContextCompat.getColor(context, R.color.nc_danger_container)
    private val colorTextPrimary = ContextCompat.getColor(context, R.color.nc_text_primary)
    private val colorTextSecondary = ContextCompat.getColor(context, R.color.nc_text_secondary)
    private val argbEvaluator = ArgbEvaluator()

    // Paints
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = colorBgDefault
    }
    private val topSheenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1f)
        color = Color.argb(26, 180, 218, 255)
    }
    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(2.2f)
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = colorAccent
    }
    private val waveTrackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(3.5f)
        strokeCap = Paint.Cap.ROUND
        color = Color.argb(40, 255, 255, 255)
    }
    private val waveFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(3.5f)
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = colorAccent
    }
    private val compactBarTrackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(36, 255, 255, 255)
    }
    private val compactBarFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = colorAccent
    }

    // Reusable paths & rects (zero allocations in dispatchDraw!)
    private val pillRect = RectF()
    private val clipPath = Path()
    private val wavyRingPath = Path()
    private val wavyBarPath = Path()
    private val barRect = RectF()

    private var currentWidth = dp(180f)
    private var currentHeight = dp(50f)
    private var currentRadius = dp(25f)
    private var displayedProgress = 0f
    private var wavePhase = 0f

    // Springs for smooth background morphing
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

    // Entry / gesture springs
    private val txSpring = SpringAnimation(this, DynamicAnimation.TRANSLATION_X, 0f).apply {
        spring.dampingRatio = SpringForce.DAMPING_RATIO_MEDIUM_BOUNCY
        spring.stiffness = 450f
    }
    private val tySpring = SpringAnimation(this, DynamicAnimation.TRANSLATION_Y, 0f).apply {
        spring.dampingRatio = 0.72f
        spring.stiffness = 400f
    }

    // Inner views
    private val contentBox: LinearLayout
    private val titleView: TextView
    private val badgeView: TextView
    private val badgeBg: GradientDrawable

    private val expandedSection: LinearLayout
    private val detailView: TextView
    private val waveBarSpacer: View
    private val footerRow: LinearLayout
    private val footerHintView: TextView
    private val actionButton: TextView
    private val actionBtnBg: GradientDrawable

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
        elevation = dp(14f)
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

        contentBox = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dpInt(16f), dpInt(11f), dpInt(16f), dpInt(11f))
        }

        // Top compact row
        val topRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val iconSpacer = View(context).apply {
            layoutParams = LinearLayout.LayoutParams(dpInt(24f), dpInt(24f)).apply {
                marginEnd = dpInt(12f)
            }
        }

        titleView = TextView(context).apply {
            layoutParams = LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
            setTextColor(colorTextPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }

        badgeBg = GradientDrawable().apply {
            cornerRadius = dp(100f)
            setColor(colorAccentContainer)
        }

        badgeView = TextView(context).apply {
            background = badgeBg
            setTextColor(colorAccent)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(dpInt(9f), dpInt(3f), dpInt(9f), dpInt(3f))
            layoutParams = LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
                marginStart = dpInt(10f)
            }
            visibility = View.GONE
        }

        topRow.addView(iconSpacer)
        topRow.addView(titleView)
        topRow.addView(badgeView)

        // Expanded rich section
        expandedSection = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }

        detailView = TextView(context).apply {
            setTextColor(colorTextSecondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setPadding(0, dpInt(8f), 0, dpInt(4f))
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        }

        // Reserved slot where the horizontal wavy sinusoid progress bar is drawn on Canvas
        waveBarSpacer = View(context).apply {
            layoutParams = LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dpInt(24f))
        }

        footerRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dpInt(6f), 0, 0)
        }

        footerHintView = TextView(context).apply {
            layoutParams = LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
            setTextColor(colorTextSecondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }

        actionBtnBg = GradientDrawable().apply {
            cornerRadius = dp(100f)
            setColor(colorDangerContainer)
        }

        actionButton = TextView(context).apply {
            background = actionBtnBg
            setTextColor(colorDanger)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(dpInt(14f), dpInt(7f), dpInt(14f), dpInt(7f))
            isClickable = true
            isFocusable = true
            applySpringTouch(0.94f)
            setOnClickListener {
                val st = currentState ?: return@setOnClickListener
                if (st.onAction != null && st.actionLabel != null) {
                    val action = st.onAction
                    hide(animated = true) {
                        onDismissedBySwipe?.invoke()
                        action.invoke()
                    }
                } else if (st.onCancel != null) {
                    triggerCancelAndCollapse()
                }
            }
        }

        footerRow.addView(footerHintView)
        footerRow.addView(actionButton)

        expandedSection.addView(detailView)
        expandedSection.addView(waveBarSpacer)
        expandedSection.addView(footerRow)

        contentBox.addView(topRow)
        contentBox.addView(expandedSection)

        val contentLp = LayoutParams(
            LayoutParams.WRAP_CONTENT,
            LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        )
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

        if (state.type != IslandType.PROGRESS && isExpanded && state.subtitle.isNullOrBlank() && state.actionLabel == null) {
            isExpanded = false
        }

        if (wasShowing && prevType != state.type) {
            contentBox.alpha = 0.5f
            contentBox.animate().alpha(1f).setDuration(160L).start()
        }

        applyTextContent(state)
        updateAccentColors(state.type)

        if (state.type == IslandType.PROGRESS && state.progress in 0..100) {
            progressSpring.animateToFinalPosition(state.progress.toFloat())
        } else if (state.type != IslandType.PROGRESS) {
            displayedProgress = 0f
        }

        visibility = View.VISIBLE
        measureAndMorphToTarget(!wasShowing)

        if (!wasShowing && animateEntrance) {
            translationX = 0f
            translationY = dp(76f)
            alpha = 0f
            scaleX = 0.85f
            scaleY = 0.85f

            tySpring.cancel()
            tySpring.animateToFinalPosition(0f)
            MotionKit.animateScale(this, 1f, 400f, 0.68f)
            animate().alpha(1f).setDuration(180L).start()

            when (state.type) {
                IslandType.ERROR -> MotionKit.hapticError(this)
                IslandType.SUCCESS -> MotionKit.hapticThreshold(this)
                else -> MotionKit.hapticTick(this)
            }
        } else if (!wasShowing) {
            translationX = 0f
            translationY = 0f
            alpha = 1f
            scaleX = 1f
            scaleY = 1f
        }

        invalidate()
    }

    private fun applyTextContent(state: IslandState) {
        titleView.text = if (thresholdCrossed && canSwipeCancel()) {
            if (state.type == IslandType.PROGRESS) "Отпустить для отмены" else "Отпустить для скрытия"
        } else {
            state.title
        }

        // Badge (percent or status pill)
        if (state.type == IslandType.PROGRESS && state.progress in 0..100) {
            badgeView.visibility = View.VISIBLE
            badgeView.text = "${state.progress}%"
        } else if (isExpanded && state.type == IslandType.PROGRESS) {
            badgeView.visibility = View.VISIBLE
            badgeView.text = "Загрузка"
        } else {
            badgeView.visibility = View.GONE
        }

        if (isExpanded) {
            expandedSection.visibility = View.VISIBLE

            val detailText = state.subtitle?.takeIf { it.isNotBlank() }
                ?: if (state.type == IslandType.PROGRESS) "Задача выполняется в фоне — можно продолжать работу" else null
            detailView.visibility = if (detailText != null) View.VISIBLE else View.GONE
            detailView.text = detailText ?: ""

            waveBarSpacer.visibility = if (state.type == IslandType.PROGRESS) View.VISIBLE else View.GONE

            val hasCustomAction = state.onAction != null && state.actionLabel != null
            val hasCancel = state.onCancel != null

            if (hasCustomAction) {
                actionButton.visibility = View.VISIBLE
                actionButton.text = state.actionLabel
                actionBtnBg.setColor(colorAccentContainer)
                actionButton.setTextColor(colorAccent)
                footerHintView.text = "Готово"
                footerRow.visibility = View.VISIBLE
            } else if (hasCancel) {
                actionButton.visibility = View.VISIBLE
                actionButton.text = state.cancelLabel
                actionBtnBg.setColor(colorDangerContainer)
                actionButton.setTextColor(colorDanger)
                footerHintView.text = "Смахните вниз для отмены"
                footerRow.visibility = View.VISIBLE
            } else if (state.type == IslandType.PROGRESS) {
                actionButton.visibility = View.GONE
                footerHintView.text = "Нельзя отменить этот этап"
                footerRow.visibility = View.VISIBLE
            } else {
                footerRow.visibility = View.GONE
            }

            contentBox.setPadding(dpInt(18f), dpInt(14f), dpInt(18f), dpInt(14f))
        } else {
            expandedSection.visibility = View.GONE
            val bottomPad = if (state.type == IslandType.PROGRESS) dpInt(14f) else dpInt(11f)
            contentBox.setPadding(dpInt(16f), dpInt(11f), dpInt(16f), bottomPad)
        }
    }

    private fun updateAccentColors(type: IslandType) {
        val accent = when (type) {
            IslandType.SUCCESS -> colorSuccess
            IslandType.ERROR -> colorDanger
            IslandType.INFO, IslandType.PROGRESS -> colorAccent
        }
        iconPaint.color = accent
        waveFillPaint.color = accent
        compactBarFillPaint.color = accent
        badgeView.setTextColor(accent)
        badgeBg.setColor(
            when (type) {
                IslandType.ERROR -> colorDangerContainer
                IslandType.SUCCESS -> Color.argb(42, Color.red(colorSuccess), Color.green(colorSuccess), Color.blue(colorSuccess))
                else -> colorAccentContainer
            }
        )
    }

    private fun measureAndMorphToTarget(immediate: Boolean) {
        val screenWidth = resources.displayMetrics.widthPixels
        val maxPillWidth = (screenWidth - dpInt(32f)).coerceAtMost(dpInt(380f))
        val minPillWidth = if (isExpanded) maxPillWidth else dpInt(184f)

        val widthSpec = if (isExpanded) {
            MeasureSpec.makeMeasureSpec(maxPillWidth, MeasureSpec.EXACTLY)
        } else {
            MeasureSpec.makeMeasureSpec(maxPillWidth, MeasureSpec.AT_MOST)
        }
        val heightSpec = MeasureSpec.makeMeasureSpec(dpInt(260f), MeasureSpec.AT_MOST)

        contentBox.measure(widthSpec, heightSpec)
        val targetW = max(minPillWidth, contentBox.measuredWidth).toFloat()
        val targetH = max(dpInt(50f), contentBox.measuredHeight).toFloat()
        val targetR = if (isExpanded) dp(26f) else min(targetH / 2f, dp(26f))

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
            .translationY(dp(64f))
            .alpha(0f)
            .scaleX(0.84f)
            .scaleY(0.84f)
            .setDuration(200L)
            .withEndAction {
                if (!isShowing) {
                    visibility = View.GONE
                    translationX = 0f
                    translationY = 0f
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
        if (state.type != IslandType.PROGRESS && state.subtitle.isNullOrBlank() && state.actionLabel == null) {
            state.onTap?.invoke()
            return
        }
        isExpanded = !isExpanded
        MotionKit.hapticTick(this)
        applyTextContent(state)

        // Плавное проявление внутреннего контента при раскрытии
        if (isExpanded) {
            expandedSection.alpha = 0f
            expandedSection.translationY = dp(10f)
            expandedSection.animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay(55L)
                .setDuration(200L)
                .start()
        }

        measureAndMorphToTarget(false)
        state.onTap?.invoke()
    }

    private fun triggerCancelAndCollapse() {
        val callback = currentState?.onCancel
        isShowing = false
        isExpanded = false
        MotionKit.hapticThreshold(this)
        animate()
            .translationY(dp(56f))
            .scaleX(0.76f)
            .scaleY(0.76f)
            .alpha(0f)
            .setDuration(190L)
            .withEndAction {
                visibility = View.GONE
                translationX = 0f
                translationY = 0f
                scaleX = 1f
                scaleY = 1f
                alpha = 1f
                cancelDragFraction = 0f
                thresholdCrossed = false
                onDismissedBySwipe?.invoke()
                callback?.invoke()
            }
            .start()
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

        bgPaint.color = argbEvaluator.evaluate(cancelDragFraction, colorBgDefault, colorBgCancel) as Int
        canvas.drawRoundRect(pillRect, currentRadius, currentRadius, bgPaint)
        canvas.drawRoundRect(pillRect, currentRadius, currentRadius, topSheenPaint)

        clipPath.reset()
        clipPath.addRoundRect(pillRect, currentRadius, currentRadius, Path.Direction.CW)

        val saveCount = canvas.save()
        canvas.clipPath(clipPath)

        super.dispatchDraw(canvas)
        drawStatusIcon(canvas)
        drawProgressVisual(canvas)

        canvas.restoreToCount(saveCount)

        if (isShowing && currentState?.type == IslandType.PROGRESS) {
            wavePhase = (wavePhase + 0.12f) % (2f * PI.toFloat() * 100f)
            postInvalidateOnAnimation()
        }
    }

    /**
     * Левая иконка: при PROGRESS рисует Material 3 Expressive волнистое синусоидальное кольцо.
     */
    private fun drawStatusIcon(canvas: Canvas) {
        val state = currentState ?: return
        val leftPad = if (isExpanded) dp(18f) else dp(16f)
        val topPad = if (isExpanded) dp(14f) else dp(11f)
        val cx = pillRect.left + leftPad + dp(12f)
        val cy = pillRect.top + topPad + dp(12f)

        if (thresholdCrossed && canSwipeCancel()) {
            iconPaint.color = colorDanger
            val r = dp(6f)
            canvas.drawLine(cx - r, cy - r, cx + r, cy + r, iconPaint)
            canvas.drawLine(cx + r, cy - r, cx - r, cy + r, iconPaint)
            return
        }

        updateAccentColors(state.type)
        when (state.type) {
            IslandType.PROGRESS -> {
                // Синусоидальное вращающееся кольцо (6 лепестков-волн)
                wavyRingPath.reset()
                val baseR = dp(8.5f)
                val amp = dp(1.35f)
                val lobes = 6f
                val steps = 60
                val rot = wavePhase * 0.45f
                for (i in 0..steps) {
                    val theta = (i.toFloat() / steps) * (2f * PI.toFloat())
                    val r = baseR + amp * sin(lobes * theta + wavePhase)
                    val x = cx + r * cos(theta + rot)
                    val y = cy + r * sin(theta + rot)
                    if (i == 0) wavyRingPath.moveTo(x, y) else wavyRingPath.lineTo(x, y)
                }
                wavyRingPath.close()
                canvas.drawPath(wavyRingPath, iconPaint)
            }
            IslandType.SUCCESS -> {
                val r = dp(7.5f)
                canvas.drawLine(cx - r * 0.8f, cy, cx - r * 0.15f, cy + r * 0.65f, iconPaint)
                canvas.drawLine(cx - r * 0.15f, cy + r * 0.65f, cx + r * 0.85f, cy - r * 0.55f, iconPaint)
            }
            IslandType.ERROR -> {
                val r = dp(6f)
                canvas.drawLine(cx - r, cy - r, cx + r, cy + r, iconPaint)
                canvas.drawLine(cx + r, cy - r, cx - r, cy + r, iconPaint)
            }
            IslandType.INFO -> {
                val r = dp(7.5f)
                canvas.drawCircle(cx, cy, r, iconPaint)
                canvas.drawLine(cx, cy - r * 0.1f, cx, cy + r * 0.45f, iconPaint)
                canvas.drawPoint(cx, cy - r * 0.42f, iconPaint)
            }
        }
    }

    /**
     * В раскрытом виде — живой горизонтальный синусоидальный прогресс-бар (Android 15/16 Expressive).
     * В свёрнутом — аккуратная тонкая полоска вдоль нижнего края капсулы.
     */
    private fun drawProgressVisual(canvas: Canvas) {
        val state = currentState ?: return
        if (state.type != IslandType.PROGRESS) return

        if (isExpanded && waveBarSpacer.visibility == View.VISIBLE && waveBarSpacer.width > 0) {
            val left = pillRect.left + dp(18f)
            val right = pillRect.right - dp(18f)
            val cy = contentBox.top + expandedSection.top + waveBarSpacer.top + waveBarSpacer.height / 2f
            val trackW = right - left
            if (trackW <= dp(16f)) return

            val amp = dp(3.4f)
            val waveLen = dp(22f)
            val k = (2f * PI.toFloat()) / waveLen

            if (state.progress in 0..100) {
                val fraction = displayedProgress.coerceIn(0f, 100f) / 100f
                val fillEndX = left + trackW * fraction

                // Незаполненная прямая дорожка
                val trackStart = min(right, fillEndX + dp(6f))
                if (right > trackStart) {
                    canvas.drawLine(trackStart, cy, right, cy, waveTrackPaint)
                }

                // Заполненная часть в виде бегущей синусоиды
                if (fillEndX > left + dp(2f)) {
                    wavyBarPath.reset()
                    val step = dp(2.5f)
                    var x = left
                    var first = true
                    while (x <= fillEndX) {
                        val y = cy + amp * sin((x - left) * k - wavePhase * 1.4f)
                        if (first) {
                            wavyBarPath.moveTo(x, y)
                            first = false
                        } else {
                            wavyBarPath.lineTo(x, y)
                        }
                        x += step
                    }
                    val endY = cy + amp * sin((fillEndX - left) * k - wavePhase * 1.4f)
                    wavyBarPath.lineTo(fillEndX, endY)
                    canvas.drawPath(wavyBarPath, waveFillPaint)
                }
            } else {
                // Неопределённая загрузка — бегущий сегмент синусоиды по всей ширине
                canvas.drawLine(left, cy, right, cy, waveTrackPaint)
                val segW = trackW * 0.42f
                val cycle = ((wavePhase * 22f) % (trackW + segW)) - segW
                val segL = max(left, left + cycle)
                val segR = min(right, left + cycle + segW)
                if (segR > segL + dp(2f)) {
                    wavyBarPath.reset()
                    val step = dp(2.5f)
                    var x = segL
                    var first = true
                    while (x <= segR) {
                        val y = cy + amp * sin((x - left) * k - wavePhase * 1.6f)
                        if (first) {
                            wavyBarPath.moveTo(x, y)
                            first = false
                        } else {
                            wavyBarPath.lineTo(x, y)
                        }
                        x += step
                    }
                    canvas.drawPath(wavyBarPath, waveFillPaint)
                }
            }
        } else {
            // Свёрнутая пилюля — аккуратная полоска снизу
            val barH = dp(2.5f)
            val marginH = dp(20f)
            val bottom = pillRect.bottom - dp(4.5f)
            val left = pillRect.left + marginH
            val right = pillRect.right - marginH
            if (right <= left) return

            barRect.set(left, bottom - barH, right, bottom)
            canvas.drawRoundRect(barRect, barH / 2f, barH / 2f, compactBarTrackPaint)

            val trackW = right - left
            if (state.progress in 0..100) {
                val fillW = trackW * (displayedProgress.coerceIn(0f, 100f) / 100f)
                barRect.set(left, bottom - barH, left + fillW, bottom)
                canvas.drawRoundRect(barRect, barH / 2f, barH / 2f, compactBarFillPaint)
            } else {
                val segW = trackW * 0.34f
                val cycle = ((wavePhase * 18f) % (trackW + segW)) - segW
                val segL = max(left, left + cycle)
                val segR = min(right, left + cycle + segW)
                if (segR > segL) {
                    barRect.set(segL, bottom - barH, segR, bottom)
                    canvas.drawRoundRect(barRect, barH / 2f, barH / 2f, compactBarFillPaint)
                }
            }
        }
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (!isShowing) return false
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downRawX = ev.rawX
                downRawY = ev.rawY
                isDragging = false
            }
            MotionEvent.ACTION_MOVE -> {
                val dist = hypot(ev.rawX - downRawX, ev.rawY - downRawY)
                if (dist > touchSlop) {
                    isDragging = true
                    return true
                }
            }
        }
        return false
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
                tySpring.cancel()
                MotionKit.animateScale(this, 0.965f, SpringForce.STIFFNESS_MEDIUM, SpringForce.DAMPING_RATIO_NO_BOUNCY)
                MotionKit.hapticTick(this)
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                velocityTracker?.addMovement(event)
                val dx = event.rawX - downRawX
                val dy = event.rawY - downRawY

                if (!isDragging && hypot(dx, dy) > touchSlop) {
                    isDragging = true
                }

                if (isDragging) {
                    if (canSwipeCancel()) {
                        // Упругое перемещение вниз или вбок (без неуклюжего наклона)
                        val resistX = dx * 0.55f
                        val resistY = if (dy > 0f) dy * 0.65f else dy * 0.15f
                        translationX = resistX
                        translationY = resistY

                        val pullDist = max(abs(resistX), max(0f, resistY))
                        val threshold = dp(52f)
                        val ratio = (pullDist / threshold).coerceIn(0f, 1f)
                        cancelDragFraction = ratio

                        // Лёгкий squash-эффект по мере натяжения
                        val squash = 1f - ratio * 0.08f
                        scaleX = squash
                        scaleY = squash

                        val nowCrossed = pullDist >= threshold
                        if (nowCrossed != thresholdCrossed) {
                            thresholdCrossed = nowCrossed
                            if (nowCrossed) MotionKit.hapticThreshold(this) else MotionKit.hapticTick(this)
                            currentState?.let { applyTextContent(it) }
                        }
                        invalidate()
                    } else {
                        // Эффект тугой резинки, если задачу нельзя отменить
                        translationX = dx * 0.18f
                        translationY = dy * 0.14f
                    }
                }
                return true
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                velocityTracker?.addMovement(event)
                velocityTracker?.computeCurrentVelocity(1000)
                val vx = velocityTracker?.xVelocity ?: 0f
                val vy = velocityTracker?.yVelocity ?: 0f
                velocityTracker?.recycle()
                velocityTracker = null

                if (!isDragging && event.actionMasked == MotionEvent.ACTION_UP) {
                    MotionKit.animateScale(this, 1f, SpringForce.STIFFNESS_LOW, SpringForce.DAMPING_RATIO_MEDIUM_BOUNCY)
                    toggleExpand()
                    return true
                }

                val isFastFlick = vy > dp(650f) || abs(vx) > dp(850f)
                val shouldDismiss = event.actionMasked == MotionEvent.ACTION_UP &&
                    canSwipeCancel() &&
                    (thresholdCrossed || isFastFlick)

                if (shouldDismiss) {
                    triggerCancelAndCollapse()
                } else {
                    cancelDragFraction = 0f
                    thresholdCrossed = false
                    currentState?.let { applyTextContent(it) }
                    MotionKit.animateScale(this, 1f, SpringForce.STIFFNESS_LOW, SpringForce.DAMPING_RATIO_MEDIUM_BOUNCY)
                    txSpring.animateToFinalPosition(0f)
                    tySpring.animateToFinalPosition(0f)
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
    }
}
