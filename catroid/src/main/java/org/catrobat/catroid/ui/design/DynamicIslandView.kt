package org.catrobat.catroid.ui.design

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Camera
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewOutlineProvider
import android.view.animation.DecelerateInterpolator
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.dynamicanimation.animation.FloatValueHolder
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import org.catrobat.catroid.R
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.tanh

class DynamicIslandView(context: Context) : FrameLayout(context) {

    private enum class DragIntent {
        NONE,
        PILL_CANCEL_DOWN,
        PILL_TO_ORB,
        TOAST_DISMISS,
        ORB_CANCEL_CORNER,
        ORB_MOVE
    }

    private enum class ToastAnchor {
        BOTTOM_CENTER,
        BOTTOM_LEFT,
        NEAR_ORB
    }

    private data class MultiRowHolder(
        val root: LinearLayout,
        val bg: GradientDrawable,
        val titleTv: TextView,
        val subtitleTv: TextView,
        val pctTv: TextView,
        val barView: MiniProgressBarView,
        var isCancelling: Boolean = false
    )

    private val density = resources.displayMetrics.density
    private fun dp(v: Float): Float = v * density
    private fun dpInt(v: Float): Int = (v * density).toInt()
    private fun isTablet(): Boolean = resources.configuration.smallestScreenWidthDp >= 600

    // M3 Expressive Motion curves
    private val easingEnter = PathInterpolator(0.05f, 0.7f, 0.1f, 1.0f)
    private val easingExit = PathInterpolator(0.3f, 0.0f, 0.8f, 0.15f)

    // Colors
    private val colorBgDefault = ContextCompat.getColor(context, R.color.nc_island_bg)
    private val colorBgRow = ContextCompat.getColor(context, R.color.nc_surface_elevated)
    private val colorBgCancel = ContextCompat.getColor(context, R.color.nc_danger_container)
    private val colorAccent = ContextCompat.getColor(context, R.color.nc_accent)
    private val colorAccentContainer = ContextCompat.getColor(context, R.color.nc_accent_container)
    private val colorOnAccent = ContextCompat.getColor(context, R.color.nc_on_accent)
    private val colorSuccess = ContextCompat.getColor(context, R.color.nc_success)
    private val colorDanger = ContextCompat.getColor(context, R.color.nc_danger)
    private val colorDangerContainer = ContextCompat.getColor(context, R.color.nc_danger_container)
    private val colorTextPrimary = ContextCompat.getColor(context, R.color.nc_text_primary)
    private val colorTextSecondary = ContextCompat.getColor(context, R.color.nc_text_secondary)
    private val colorTrack = Color.argb(42, 200, 224, 255)
    private val argbEvaluator = ArgbEvaluator()

    // Paints
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = colorBgDefault
    }
    private val loaderFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = colorAccent
    }
    private val iconStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(2.1f)
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = colorAccent
    }
    private val progressActivePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val progressTrackPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val progressDotPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stepFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val orbTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = colorTextPrimary
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 12f, resources.displayMetrics)
        typeface = android.graphics.Typeface.DEFAULT_BOLD
        textAlign = Paint.Align.CENTER
    }
    private val badgeBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = colorAccent
    }
    private val badgeRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(2f)
        color = ContextCompat.getColor(context, R.color.nc_bg)
    }
    private val badgeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = colorOnAccent
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 10f, resources.displayMetrics)
        typeface = android.graphics.Typeface.DEFAULT_BOLD
        textAlign = Paint.Align.CENTER
    }

    // Icon cache & reusable rects
    private val drawableCache = HashMap<Long, Drawable?>()
    private val tempRectF = RectF()
    private val layerRectF = RectF()

    // 3D Tilt
    private val camera3d = Camera()
    private val tiltMatrix = Matrix()
    private var tiltRotX = 0f
    private var tiltRotY = 0f

    // Geometry & springs
    private val pillRect = RectF()
    private val clipPath = Path()
    private var curCx = 0f
    private var curCy = 0f
    private var curW = dp(200f)
    private var curH = dp(48f)
    private var curR = dp(24f)
    private var displayedProgress = 0f
    private var startClockMs = SystemClock.uptimeMillis()
    private var wavePhase = 0f

    // Smooth single-card progress/step interpolation
    private var singleProgressTaskId: String? = null
    private var singleDisplayedProgress = 0f
    private var singleDisplayedStep = 0f

    // Orb & floating badge animations
    private var orbVisualAlpha = 0f
    private var orbVisualScale = 0.72f
    private var orbVisualAnimator: ValueAnimator? = null
    private var orbBadgeScale = 0f
    private var lastOrbBadgeVisible = false
    private val orbBadgeSpring = createSpring(0f, 0.56f, 460f) { v ->
        orbBadgeScale = v.coerceIn(0f, 1.25f)
        invalidate()
    }

    private var insetLeftPx = 0
    private var insetTopPx = 0
    private var insetRightPx = 0
    private var insetBottomPx = 0

    private val cxSpring = createSpring(0f, 0.78f, 360f) { v -> curCx = v; syncGeometry() }
    private val cySpring = createSpring(0f, 0.78f, 360f) { v -> curCy = v; syncGeometry() }
    private val wSpring = createSpring(curW, 0.74f, 380f) { v -> curW = v; syncGeometry() }
    private val hSpring = createSpring(curH, 0.74f, 380f) { v -> curH = v; syncGeometry() }
    private val rSpring = createSpring(curR, 0.74f, 380f) { v -> curR = v; syncGeometry() }
    private val progSpring = createSpring(0f, SpringForce.DAMPING_RATIO_NO_BOUNCY, SpringForce.STIFFNESS_LOW) { v ->
        displayedProgress = v
        invalidate()
    }

    // State
    private var snapshot = IslandSnapshot(emptyList(), null, -1)
    private var mode = IslandMode.HIDDEN
    private var dockCorner = DockCorner.BOTTOM_RIGHT
    private var preExpandMode = IslandMode.COMPACT_PILL
    private var toastAnchor = ToastAnchor.BOTTOM_CENTER
    private var focusedTaskId: String? = null
    private var confirmTaskId: String? = null
    private var lastCompactKey: String = ""
    private var hasLaidOutOnce = false

    // Timers
    private val handler = Handler(Looper.getMainLooper())
    private val autoCollapseRunnable = Runnable {
        if (mode == IslandMode.COMPACT_PILL && snapshot.activeToast == null && snapshot.tasks.isNotEmpty() && !isDragging) {
            switchMode(IslandMode.DOCKED_ORB, animate = true)
        }
    }
    private val holdConfirmRunnable = Runnable {
        if (isDragging && thresholdCrossed && snapshot.activeToast == null && snapshot.tasks.size == 1 && canCancelAny()) {
            instantCancelArmed = true
            MotionKit.hapticThreshold(this)
            if (mode == IslandMode.COMPACT_PILL) bindCompactPill(animateText = true)
            invalidate()
        }
    }

    // Gesture state
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var velocityTracker: VelocityTracker? = null
    private var gestureInitialized = false
    private var collapsingOutsideTouch = false
    private var downRawX = 0f
    private var downRawY = 0f
    private var dragStartCx = 0f
    private var dragStartCy = 0f
    private var isDragging = false
    private var dragIntent = DragIntent.NONE
    private var cancelDragFraction = 0f
    private var thresholdCrossed = false
    private var instantCancelArmed = false
    private var pillRestoreZoneActive = false

    var onCancelAllRequested: (() -> Unit)? = null
    var onCancelTaskRequested: ((String) -> Unit)? = null
    var onDismissToastRequested: (() -> Unit)? = null
    var onUiStateChanged: ((IslandMode, DockCorner) -> Unit)? = null

    // Inner views
    private val contentHost: FrameLayout

    // 1. Compact pill
    private val compactRow: LinearLayout
    private val compactTitle: TextView
    private val compactBadge: TextView
    private val compactBadgeBg: GradientDrawable
    private val compactActionBtn: TextView
    private val compactActionBg: GradientDrawable

    // 2. Single expanded card
    private val singleExpandedBox: LinearLayout
    private val singleBackBtn: BackChevronView
    private val singleTitle: TextView
    private val singleBadge: TextView
    private val singleBadgeBg: GradientDrawable
    private val singleSubtitle: TextView
    private val singleBadgesRow: LinearLayout
    private val singleProgressSlot: View
    private val singleCustomBodySlot: FrameLayout
    private var boundCustomBodyTaskId: String? = null
    private val singleFooterRow: LinearLayout
    private val singleFooterMeta: TextView
    private val singleActionsRow: LinearLayout

    // 3. Multi expanded list
    private val multiExpandedBox: LinearLayout
    private val multiHeaderTitle: TextView
    private val multiListContainer: LinearLayout
    private val multiRows = LinkedHashMap<String, MultiRowHolder>()

    // 4. Confirm cancel card
    private val confirmCancelBox: LinearLayout
    private val confirmTitle: TextView
    private val confirmSubtitle: TextView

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
                        curR
                    )
                }
            }
        }

        contentHost = FrameLayout(context).apply {
            clipChildren = false
            clipToPadding = false
        }

        // --- 1. COMPACT PILL ---
        compactRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dpInt(14f), dpInt(10f), dpInt(14f), dpInt(10f))
        }
        val compactIconSpacer = View(context).apply {
            layoutParams = LinearLayout.LayoutParams(dpInt(24f), dpInt(24f)).apply {
                marginEnd = dpInt(10f)
            }
        }
        compactTitle = TextView(context).apply {
            layoutParams = LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
            setTextColor(colorTextPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            includeFontPadding = false
        }
        compactBadgeBg = GradientDrawable().apply {
            cornerRadius = dp(100f)
            setColor(colorAccentContainer)
        }
        compactBadge = TextView(context).apply {
            background = compactBadgeBg
            setTextColor(colorAccent)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(dpInt(8f), dpInt(3f), dpInt(8f), dpInt(3f))
            layoutParams = LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
                marginStart = dpInt(8f)
            }
            visibility = View.GONE
        }
        compactActionBg = GradientDrawable().apply {
            cornerRadius = dp(100f)
            setColor(colorAccentContainer)
        }
        compactActionBtn = TextView(context).apply {
            background = compactActionBg
            setTextColor(colorAccent)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(dpInt(12f), dpInt(5f), dpInt(12f), dpInt(5f))
            layoutParams = LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
                marginStart = dpInt(8f)
            }
            isClickable = true
            isFocusable = true
            visibility = View.GONE
            applySpringTouch(0.94f)
            setOnClickListener {
                val act = snapshot.activeToast?.onAction ?: return@setOnClickListener
                onDismissToastRequested?.invoke()
                act.invoke()
            }
        }
        compactRow.addView(compactIconSpacer)
        compactRow.addView(compactTitle)
        compactRow.addView(compactBadge)
        compactRow.addView(compactActionBtn)

        // --- 2. EXPANDED SINGLE CARD ---
        singleExpandedBox = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dpInt(18f), dpInt(16f), dpInt(18f), dpInt(16f))
            visibility = View.GONE
        }
        val singleTop = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isClickable = true
            isFocusable = true
            setOnClickListener { collapseFromExpanded() }
        }
        attachHeaderSwipeToCollapse(singleTop)

        singleBackBtn = BackChevronView(context).apply {
            layoutParams = LinearLayout.LayoutParams(dpInt(28f), dpInt(28f)).apply {
                marginEnd = dpInt(6f)
            }
            visibility = View.GONE
            applySpringTouch(0.88f)
            setOnClickListener {
                MotionKit.hapticTick(this)
                focusedTaskId = null
                switchMode(IslandMode.EXPANDED_MULTI, animate = true)
            }
        }
        val singleIconSpacer = View(context).apply {
            layoutParams = LinearLayout.LayoutParams(dpInt(28f), dpInt(28f)).apply {
                marginEnd = dpInt(12f)
            }
        }
        singleTitle = TextView(context).apply {
            layoutParams = LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
            setTextColor(colorTextPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        singleBadgeBg = GradientDrawable().apply {
            cornerRadius = dp(100f)
            setColor(colorAccentContainer)
        }
        singleBadge = TextView(context).apply {
            background = singleBadgeBg
            setTextColor(colorAccent)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(dpInt(10f), dpInt(4f), dpInt(10f), dpInt(4f))
            layoutParams = LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
                marginStart = dpInt(8f)
            }
        }
        val singleCollapseBtn = CollapseChevronView(context).apply {
            layoutParams = LinearLayout.LayoutParams(dpInt(28f), dpInt(28f)).apply {
                marginStart = dpInt(6f)
            }
            applySpringTouch(0.88f)
            setOnClickListener { collapseFromExpanded() }
        }
        singleTop.addView(singleBackBtn)
        singleTop.addView(singleIconSpacer)
        singleTop.addView(singleTitle)
        singleTop.addView(singleBadge)
        singleTop.addView(singleCollapseBtn)

        singleSubtitle = TextView(context).apply {
            setTextColor(colorTextSecondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setPadding(0, dpInt(6f), 0, dpInt(4f))
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        }
        singleBadgesRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dpInt(4f), 0, dpInt(4f))
            visibility = View.GONE
        }
        singleProgressSlot = View(context).apply {
            layoutParams = LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dpInt(26f))
        }
        singleCustomBodySlot = FrameLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                topMargin = dpInt(6f)
            }
            visibility = View.GONE
        }
        singleFooterRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dpInt(10f), 0, 0)
        }
        singleFooterMeta = TextView(context).apply {
            layoutParams = LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
            setTextColor(colorTextSecondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, 0, dpInt(8f), 0)
        }
        singleActionsRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL or Gravity.END
        }
        singleFooterRow.addView(singleFooterMeta)
        singleFooterRow.addView(singleActionsRow)

        singleExpandedBox.addView(singleTop)
        singleExpandedBox.addView(singleSubtitle)
        singleExpandedBox.addView(singleBadgesRow)
        singleExpandedBox.addView(singleProgressSlot)
        singleExpandedBox.addView(singleCustomBodySlot)
        singleExpandedBox.addView(singleFooterRow)

        // --- 3. EXPANDED MULTI-TASK LIST ---
        multiExpandedBox = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dpInt(14f), dpInt(12f), dpInt(14f), dpInt(12f))
            visibility = View.GONE
        }
        val multiHeader = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dpInt(4f), 0, 0, dpInt(10f))
            isClickable = true
            isFocusable = true
            setOnClickListener { collapseFromExpanded() }
        }
        attachHeaderSwipeToCollapse(multiHeader)

        multiHeaderTitle = TextView(context).apply {
            layoutParams = LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
            setTextColor(colorTextPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        }
        val multiCollapseBtn = CollapseChevronView(context).apply {
            layoutParams = LinearLayout.LayoutParams(dpInt(28f), dpInt(28f))
            applySpringTouch(0.88f)
            setOnClickListener { collapseFromExpanded() }
        }
        multiHeader.addView(multiHeaderTitle)
        multiHeader.addView(multiCollapseBtn)

        val multiScroll = ScrollView(context).apply {
            isVerticalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
        }
        multiListContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        multiScroll.addView(multiListContainer)

        multiExpandedBox.addView(multiHeader)
        multiExpandedBox.addView(multiScroll)

        // --- 4. CONFIRM CANCEL CARD ---
        confirmCancelBox = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dpInt(18f), dpInt(16f), dpInt(18f), dpInt(16f))
            visibility = View.GONE
        }
        confirmTitle = TextView(context).apply {
            setTextColor(colorTextPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        }
        confirmSubtitle = TextView(context).apply {
            setTextColor(colorTextSecondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setPadding(0, dpInt(4f), 0, dpInt(14f))
            text = "Для быстрой отмены без вопроса удерживайте до второго щелчка"
        }
        val confirmButtons = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
        }
        val btnKeep = createActionPill("Оставить", IslandActionStyle.TONAL, colorAccent).apply {
            setOnClickListener {
                MotionKit.hapticTick(this)
                confirmTaskId = null
                switchMode(preExpandMode, animate = true)
            }
        }
        val btnConfirmCancel = createActionPill("Отменить", IslandActionStyle.DANGER, colorDanger).apply {
            layoutParams = LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
                marginStart = dpInt(8f)
            }
            setOnClickListener {
                MotionKit.hapticThreshold(this)
                val targetId = confirmTaskId ?: snapshot.tasks.firstOrNull()?.id
                confirmTaskId = null
                if (targetId != null) onCancelTaskRequested?.invoke(targetId)
            }
        }
        confirmButtons.addView(btnKeep)
        confirmButtons.addView(btnConfirmCancel)

        confirmCancelBox.addView(confirmTitle)
        confirmCancelBox.addView(confirmSubtitle)
        confirmCancelBox.addView(confirmButtons)

        contentHost.addView(compactRow, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER_VERTICAL))
        contentHost.addView(singleExpandedBox, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        contentHost.addView(multiExpandedBox, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        contentHost.addView(confirmCancelBox, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        addView(contentHost, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.START))
    }

    private fun viewForMode(m: IslandMode): View? = when (m) {
        IslandMode.COMPACT_PILL -> compactRow
        IslandMode.EXPANDED_SINGLE -> singleExpandedBox
        IslandMode.EXPANDED_MULTI -> multiExpandedBox
        IslandMode.CONFIRM_CANCEL -> confirmCancelBox
        IslandMode.DOCKED_ORB, IslandMode.HIDDEN -> null
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachHeaderSwipeToCollapse(header: View) {
        var startY = 0f
        var swiped = false
        header.setOnTouchListener { _, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startY = ev.rawY
                    swiped = false
                    false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dy = ev.rawY - startY
                    val expandFromTop = preExpandMode == IslandMode.DOCKED_ORB && dockCorner.isTop
                    val collapsePull = if (expandFromTop) -dy else dy
                    if (!swiped && collapsePull > dp(34f)) {
                        swiped = true
                        collapseFromExpanded()
                        true
                    } else false
                }
                else -> swiped
            }
        }
    }

    private fun createSpring(
        initial: Float,
        damping: Float,
        stiffness: Float,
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

    private fun animateOrbVisual(visible: Boolean, immediate: Boolean = false) {
        orbVisualAnimator?.cancel()
        val targetA = if (visible) 1f else 0f
        val targetS = if (visible) 1f else 0.72f
        if (immediate) {
            orbVisualAlpha = targetA
            orbVisualScale = targetS
            invalidate()
            return
        }
        val startA = orbVisualAlpha
        val startS = orbVisualScale
        orbVisualAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = if (visible) 220L else 120L
            startDelay = if (visible) 40L else 0L
            interpolator = if (visible) easingEnter else easingExit
            addUpdateListener { a ->
                val f = a.animatedValue as Float
                orbVisualAlpha = startA + (targetA - startA) * f
                orbVisualScale = startS + (targetS - startS) * f
                invalidate()
            }
            start()
        }
    }

    private fun updateOrbBadgeAnimation(immediate: Boolean = false) {
        val shouldShow = mode == IslandMode.DOCKED_ORB && snapshot.tasks.size > 1 && !thresholdCrossed
        if (shouldShow == lastOrbBadgeVisible && !immediate) return
        lastOrbBadgeVisible = shouldShow
        val target = if (shouldShow) 1f else 0f
        if (immediate) {
            orbBadgeSpring.cancel()
            orbBadgeScale = target
            orbBadgeSpring.setStartValue(target)
        } else {
            orbBadgeSpring.spring.dampingRatio = if (shouldShow) 0.56f else 0.92f
            orbBadgeSpring.setStartValue(orbBadgeScale)
            orbBadgeSpring.animateToFinalPosition(target)
        }
    }

    /**
     * Живая анимация перехода содержимого между режимами:
     * - EXPANDED_MULTI <-> EXPANDED_SINGLE: M3 Shared-Axis X (слайд влево/вправо + fade)
     * - COMPACT/ORB <-> EXPANDED/CONFIRM: мягкий кросс-фейд + лёгкий сдвиг и масштаб
     */
    private fun animateContentTransition(fromMode: IslandMode, toMode: IslandMode) {
        val outView = viewForMode(fromMode)
        val inView = viewForMode(toMode)

        // Синхронная анимация кружочка на Canvas
        if (toMode == IslandMode.DOCKED_ORB && fromMode != IslandMode.DOCKED_ORB) {
            animateOrbVisual(visible = true, immediate = false)
        } else if (fromMode == IslandMode.DOCKED_ORB && toMode != IslandMode.DOCKED_ORB) {
            animateOrbVisual(visible = false, immediate = false)
        }
        updateOrbBadgeAnimation(immediate = false)

        val isMasterToDetail = fromMode == IslandMode.EXPANDED_MULTI && toMode == IslandMode.EXPANDED_SINGLE
        val isDetailToMaster = fromMode == IslandMode.EXPANDED_SINGLE && toMode == IslandMode.EXPANDED_MULTI
        val slideDist = dp(38f)

        // Прячем неактивные вьюхи, не участвующие в текущем переходе
        listOf(compactRow, singleExpandedBox, multiExpandedBox, confirmCancelBox).forEach { v ->
            if (v !== outView && v !== inView) {
                v.animate().cancel()
                v.visibility = View.GONE
                v.alpha = 1f
                v.translationX = 0f
                v.translationY = 0f
                v.scaleX = 1f
                v.scaleY = 1f
            }
        }

        if (outView != null && outView !== inView) {
            outView.animate().cancel()
            val outAnim = outView.animate()
                .alpha(0f)
                .setDuration(if (isMasterToDetail || isDetailToMaster) 150L else 120L)
                .setInterpolator(easingExit)
                .setUpdateListener { invalidate() }
                .withEndAction {
                    if (viewForMode(mode) !== outView) {
                        outView.visibility = View.GONE
                        outView.alpha = 1f
                        outView.translationX = 0f
                        outView.translationY = 0f
                        outView.scaleX = 1f
                        outView.scaleY = 1f
                        invalidate()
                    }
                }
            when {
                isMasterToDetail -> outAnim.translationX(-slideDist)
                isDetailToMaster -> outAnim.translationX(slideDist)
                else -> outAnim.scaleX(0.94f).scaleY(0.94f)
            }
            outAnim.start()
        }

        if (inView != null && inView !== outView) {
            inView.animate().cancel()
            inView.visibility = View.VISIBLE
            inView.alpha = 0f
            inView.translationX = 0f
            inView.translationY = 0f
            inView.scaleX = 1f
            inView.scaleY = 1f

            when {
                isMasterToDetail -> {
                    inView.translationX = slideDist
                }
                isDetailToMaster -> {
                    inView.translationX = -slideDist
                }
                toMode == IslandMode.CONFIRM_CANCEL -> {
                    inView.scaleX = 0.92f
                    inView.scaleY = 0.92f
                    inView.translationY = dp(8f)
                }
                toMode == IslandMode.EXPANDED_SINGLE || toMode == IslandMode.EXPANDED_MULTI -> {
                    val fromTop = preExpandMode == IslandMode.DOCKED_ORB && dockCorner.isTop
                    inView.translationY = if (fromTop) -dp(12f) else dp(12f)
                    inView.scaleX = 0.96f
                    inView.scaleY = 0.96f
                }
                toMode == IslandMode.COMPACT_PILL -> {
                    inView.scaleX = 0.94f
                    inView.scaleY = 0.94f
                }
            }

            inView.animate()
                .alpha(1f)
                .translationX(0f)
                .translationY(0f)
                .scaleX(1f)
                .scaleY(1f)
                .setStartDelay(if (outView != null || fromMode == IslandMode.DOCKED_ORB) 35L else 0L)
                .setDuration(if (isMasterToDetail || isDetailToMaster) 260L else 230L)
                .setInterpolator(easingEnter)
                .setUpdateListener { invalidate() }
                .start()

            // Каскадное выплывание строк при открытии списка из пилюли/кружочка
            if (toMode == IslandMode.EXPANDED_MULTI && !isDetailToMaster) {
                animateMultiRowsStagger()
            }
        }
    }

    private fun animateMultiRowsStagger() {
        for (i in 0 until multiListContainer.childCount) {
            val child = multiListContainer.getChildAt(i)
            child.animate().cancel()
            child.alpha = 0f
            child.translationY = dp(10f)
            child.animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay(45L + i * 32L)
                .setDuration(220L)
                .setInterpolator(easingEnter)
                .start()
        }
    }

    fun updateInsets(left: Int, top: Int, right: Int, bottom: Int) {
        if (insetLeftPx == left && insetTopPx == top && insetRightPx == right && insetBottomPx == bottom) return
        insetLeftPx = left
        insetTopPx = top
        insetRightPx = right
        insetBottomPx = bottom
        if (mode != IslandMode.HIDDEN && !isDragging && width > 0 && height > 0) {
            layoutAndMorphToMode(animate = false, enterFromBottom = false)
        }
    }

    fun restorePersistedState(
        newSnapshot: IslandSnapshot,
        persistedMode: IslandMode,
        persistedCorner: DockCorner
    ) {
        dockCorner = persistedCorner
        if (newSnapshot.activeToast != null && newSnapshot.tasks.isEmpty()) {
            toastAnchor = if (isTablet()) ToastAnchor.BOTTOM_LEFT else ToastAnchor.BOTTOM_CENTER
        }
        snapshot = newSnapshot
        if (newSnapshot.tasks.isEmpty() && newSnapshot.activeToast == null) {
            mode = IslandMode.HIDDEN
            visibility = View.GONE
            return
        }
        if (newSnapshot.aggregateProgress in 0..100) {
            displayedProgress = newSnapshot.aggregateProgress.toFloat()
            progSpring.setStartValue(displayedProgress)
        }
        mode = when (persistedMode) {
            IslandMode.HIDDEN, IslandMode.CONFIRM_CANCEL -> IslandMode.COMPACT_PILL
            else -> persistedMode
        }
        if (mode == IslandMode.EXPANDED_SINGLE && newSnapshot.tasks.size > 1 && focusedTaskId == null) {
            mode = IslandMode.EXPANDED_MULTI
        }
        if (mode == IslandMode.EXPANDED_MULTI && newSnapshot.tasks.size <= 1) {
            mode = if (newSnapshot.tasks.size == 1) IslandMode.EXPANDED_SINGLE else IslandMode.COMPACT_PILL
        }
        animate().cancel()
        visibility = View.VISIBLE
        alpha = 1f
        scaleX = 1f
        scaleY = 1f
        showOnlyModeImmediately(mode)
        bindDataForMode(mode, animateText = false)
        animateOrbVisual(visible = mode == IslandMode.DOCKED_ORB, immediate = true)
        updateOrbBadgeAnimation(immediate = true)

        if (width > 0 && height > 0) {
            layoutAndMorphToMode(animate = false, enterFromBottom = false)
        } else {
            post {
                if (mode != IslandMode.HIDDEN && !isDragging) {
                    layoutAndMorphToMode(animate = false, enterFromBottom = false)
                }
            }
        }
        invalidate()
    }

    fun applySnapshot(newSnapshot: IslandSnapshot) {
        val prevEmpty = snapshot.tasks.isEmpty() && snapshot.activeToast == null
        val hadToast = snapshot.activeToast != null
        val prevMode = mode
        snapshot = newSnapshot

        val isNowEmpty = newSnapshot.tasks.isEmpty() && newSnapshot.activeToast == null
        if (isNowEmpty) {
            cancelAutoCollapse()
            focusedTaskId = null
            confirmTaskId = null
            hideAnimated()
            onUiStateChanged?.invoke(IslandMode.HIDDEN, dockCorner)
            return
        }

        if (focusedTaskId != null && newSnapshot.tasks.none { it.id == focusedTaskId }) {
            focusedTaskId = null
        }

        if (newSnapshot.aggregateProgress in 0..100) {
            progSpring.animateToFinalPosition(newSnapshot.aggregateProgress.toFloat())
        } else {
            displayedProgress = 0f
        }

        if (isDragging) {
            bindDataForMode(mode, animateText = false)
            invalidate()
            return
        }

        if (newSnapshot.activeToast != null && !hadToast) {
            val centerX = (safeLeftX() + safeRightX()) / 2f
            toastAnchor = when {
                prevMode == IslandMode.HIDDEN ->
                    if (isTablet()) ToastAnchor.BOTTOM_LEFT else ToastAnchor.BOTTOM_CENTER
                prevMode == IslandMode.DOCKED_ORB ->
                    ToastAnchor.NEAR_ORB
                prevMode == IslandMode.COMPACT_PILL ->
                    if (abs(curCx - centerX) < dp(48f)) ToastAnchor.BOTTOM_CENTER else toastAnchor
                else ->
                    if (abs(curCx - centerX) < dp(48f)) ToastAnchor.BOTTOM_CENTER else ToastAnchor.NEAR_ORB
            }
        }

        val keepMultiOpen = prevMode == IslandMode.EXPANDED_MULTI && newSnapshot.tasks.isNotEmpty()
        val keepSingleOpen = prevMode == IslandMode.EXPANDED_SINGLE && newSnapshot.tasks.isNotEmpty() && newSnapshot.activeToast == null

        val nextMode = when {
            keepMultiOpen && newSnapshot.tasks.size > 1 -> IslandMode.EXPANDED_MULTI
            keepMultiOpen && newSnapshot.tasks.size == 1 -> IslandMode.EXPANDED_SINGLE
            keepSingleOpen -> IslandMode.EXPANDED_SINGLE
            prevMode == IslandMode.CONFIRM_CANCEL && newSnapshot.tasks.none { it.id == confirmTaskId } -> {
                confirmTaskId = null
                IslandMode.COMPACT_PILL
            }
            newSnapshot.activeToast != null && prevMode == IslandMode.DOCKED_ORB -> {
                preExpandMode = IslandMode.DOCKED_ORB
                IslandMode.COMPACT_PILL
            }
            newSnapshot.activeToast != null && prevMode != IslandMode.EXPANDED_MULTI -> IslandMode.COMPACT_PILL
            newSnapshot.activeToast == null && hadToast && preExpandMode == IslandMode.DOCKED_ORB && prevMode == IslandMode.COMPACT_PILL ->
                IslandMode.DOCKED_ORB
            prevMode == IslandMode.EXPANDED_SINGLE && newSnapshot.tasks.size > 1 && focusedTaskId == null ->
                IslandMode.EXPANDED_MULTI
            prevEmpty || prevMode == IslandMode.HIDDEN -> IslandMode.COMPACT_PILL
            else -> prevMode
        }

        val enteringFromHidden = prevMode == IslandMode.HIDDEN || visibility != View.VISIBLE
        val modeChanged = prevMode != nextMode
        mode = nextMode
        animate().cancel()
        visibility = View.VISIBLE

        bindDataForMode(mode, animateText = !enteringFromHidden && !modeChanged)

        if (enteringFromHidden) {
            showOnlyModeImmediately(mode)
            animateOrbVisual(visible = mode == IslandMode.DOCKED_ORB, immediate = true)
            updateOrbBadgeAnimation(immediate = true)
        } else if (modeChanged) {
            animateContentTransition(prevMode, nextMode)
        } else {
            updateOrbBadgeAnimation(immediate = false)
        }

        onUiStateChanged?.invoke(mode, dockCorner)

        if (mode == IslandMode.DOCKED_ORB && !modeChanged && !enteringFromHidden) {
            invalidate()
            return
        }

        if (width > 0 && height > 0) {
            layoutAndMorphToMode(animate = !enteringFromHidden, enterFromBottom = enteringFromHidden)
        } else {
            post {
                if (mode != IslandMode.HIDDEN && !isDragging) {
                    layoutAndMorphToMode(animate = false, enterFromBottom = enteringFromHidden)
                }
            }
        }

        if (mode == IslandMode.COMPACT_PILL && newSnapshot.activeToast == null && newSnapshot.tasks.isNotEmpty()) {
            if (modeChanged || enteringFromHidden) scheduleAutoCollapse()
        } else {
            cancelAutoCollapse()
        }

        invalidate()
    }

    fun getCurrentDockCorner(): DockCorner = dockCorner

    private fun showOnlyModeImmediately(target: IslandMode) {
        val active = viewForMode(target)
        listOf(compactRow, singleExpandedBox, multiExpandedBox, confirmCancelBox).forEach { v ->
            v.animate().cancel()
            v.alpha = 1f
            v.translationX = 0f
            v.translationY = 0f
            v.scaleX = 1f
            v.scaleY = 1f
            v.visibility = if (v === active) View.VISIBLE else View.GONE
        }
    }

    private fun collapseFromExpanded() {
        if (mode != IslandMode.EXPANDED_SINGLE && mode != IslandMode.EXPANDED_MULTI && mode != IslandMode.CONFIRM_CANCEL) return
        MotionKit.hapticTick(this)
        focusedTaskId = null
        confirmTaskId = null
        val target = if (preExpandMode == IslandMode.DOCKED_ORB) IslandMode.DOCKED_ORB else IslandMode.COMPACT_PILL
        switchMode(target, animate = true)
    }

    private fun switchMode(newMode: IslandMode, animate: Boolean) {
        if (mode == newMode) return
        val prevMode = mode
        if (newMode == IslandMode.EXPANDED_SINGLE || newMode == IslandMode.EXPANDED_MULTI || newMode == IslandMode.CONFIRM_CANCEL) {
            if (prevMode == IslandMode.DOCKED_ORB || prevMode == IslandMode.COMPACT_PILL) {
                preExpandMode = prevMode
            }
        }
        mode = newMode
        bindDataForMode(mode, animateText = false)
        if (animate) {
            animateContentTransition(prevMode, newMode)
        } else {
            showOnlyModeImmediately(newMode)
            animateOrbVisual(visible = newMode == IslandMode.DOCKED_ORB, immediate = true)
            updateOrbBadgeAnimation(immediate = true)
        }
        layoutAndMorphToMode(animate = animate, enterFromBottom = false)
        onUiStateChanged?.invoke(mode, dockCorner)

        if (mode == IslandMode.COMPACT_PILL && snapshot.activeToast == null && snapshot.tasks.isNotEmpty()) {
            scheduleAutoCollapse()
        } else {
            cancelAutoCollapse()
        }
    }

    private fun scheduleAutoCollapse() {
        handler.removeCallbacks(autoCollapseRunnable)
        handler.postDelayed(autoCollapseRunnable, 3500L)
    }

    private fun cancelAutoCollapse() {
        handler.removeCallbacks(autoCollapseRunnable)
    }

    private fun currentSingleTask(): IslandTask? {
        return focusedTaskId?.let { id -> snapshot.tasks.firstOrNull { it.id == id } }
            ?: snapshot.tasks.firstOrNull()
    }

    private fun bindDataForMode(targetMode: IslandMode, animateText: Boolean) {
        when (targetMode) {
            IslandMode.COMPACT_PILL -> bindCompactPill(animateText)
            IslandMode.EXPANDED_SINGLE -> bindSingleExpanded()
            IslandMode.EXPANDED_MULTI -> bindMultiExpanded()
            IslandMode.CONFIRM_CANCEL -> bindConfirmCancel()
            else -> Unit
        }
    }

    private fun bindCompactPill(animateText: Boolean) {
        val toast = snapshot.activeToast
        val newText: String
        val newKey: String

        if (toast != null) {
            newText = if (thresholdCrossed) "Отпустить для скрытия" else toast.title
            newKey = "toast:${toast.type}:$newText"
            compactBadge.visibility = View.GONE
            if (toast.actionLabel != null && toast.onAction != null && !thresholdCrossed) {
                compactActionBtn.visibility = View.VISIBLE
                compactActionBtn.text = toast.actionLabel
            } else {
                compactActionBtn.visibility = View.GONE
            }
        } else {
            compactActionBtn.visibility = View.GONE
            val tasks = snapshot.tasks
            val primary = tasks.lastOrNull() ?: return
            val taskAccent = primary.accentColor ?: colorAccent

            newText = when {
                thresholdCrossed && tasks.size > 1 -> "Открыть список задач"
                thresholdCrossed && instantCancelArmed && canCancelAny() -> "Отпустить для отмены"
                thresholdCrossed && canCancelAny() -> "Удерживайте для отмены…"
                tasks.size > 1 -> "${tasks.size} задачи · ${primary.title}"
                else -> primary.title
            }
            newKey = "task:${tasks.size}:${primary.id}:$thresholdCrossed:$instantCancelArmed"

            val agg = snapshot.aggregateProgress
            if (agg in 0..100) {
                compactBadge.visibility = View.VISIBLE
                compactBadge.text = "$agg%"
                applyAccentToBadge(primary.type, taskAccent, compactBadge, compactBadgeBg)
            } else if (tasks.size > 1) {
                compactBadge.visibility = View.VISIBLE
                compactBadge.text = "${tasks.size}"
                applyAccentToBadge(IslandType.PROGRESS, colorAccent, compactBadge, compactBadgeBg)
            } else {
                compactBadge.visibility = View.GONE
            }
        }

        if (animateText && newKey != lastCompactKey && compactTitle.text.isNotEmpty()) {
            compactTitle.animate().cancel()
            compactTitle.alpha = 0.25f
            compactTitle.translationY = dp(5f)
            compactTitle.text = newText
            compactTitle.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(180L)
                .setInterpolator(easingEnter)
                .start()
        } else {
            compactTitle.text = newText
        }
        lastCompactKey = newKey
    }

    private fun bindSingleExpanded() {
        val task = currentSingleTask() ?: return
        val accent = task.accentColor ?: colorAccent

        // Сброс сглаженного прогресса при переключении на другую задачу
        if (singleProgressTaskId != task.id) {
            singleProgressTaskId = task.id
            when (val pm = task.resolvedProgressMode()) {
                is IslandProgressMode.WavyBar -> singleDisplayedProgress = pm.percent.coerceIn(0, 100).toFloat()
                is IslandProgressMode.Steps -> singleDisplayedStep = pm.current.toFloat()
                else -> {
                    singleDisplayedProgress = 0f
                    singleDisplayedStep = 0f
                }
            }
        }

        singleBackBtn.visibility = if (snapshot.tasks.size > 1) View.VISIBLE else View.GONE
        singleTitle.text = task.title

        val sub = task.subtitle?.takeIf { it.isNotBlank() }
        singleSubtitle.text = sub ?: ""
        singleSubtitle.visibility = if (sub != null) View.VISIBLE else View.GONE

        val pm = task.resolvedProgressMode()
        when (pm) {
            is IslandProgressMode.WavyBar -> {
                singleProgressSlot.visibility = View.VISIBLE
                singleBadge.visibility = View.VISIBLE
                singleBadge.text = "${pm.percent.coerceIn(0, 100)}%"
                applyAccentToBadge(task.type, accent, singleBadge, singleBadgeBg)
            }
            is IslandProgressMode.Steps -> {
                singleProgressSlot.visibility = View.VISIBLE
                singleBadge.visibility = View.VISIBLE
                singleBadge.text = "${pm.current}/${pm.total}"
                applyAccentToBadge(task.type, accent, singleBadge, singleBadgeBg)
            }
            is IslandProgressMode.IndeterminateWave -> {
                singleProgressSlot.visibility = View.VISIBLE
                singleBadge.visibility = View.GONE
            }
            is IslandProgressMode.None -> {
                singleProgressSlot.visibility = View.GONE
                singleBadge.visibility = View.GONE
            }
        }

        singleBadgesRow.removeAllViews()
        if (task.badges.isNotEmpty()) {
            singleBadgesRow.visibility = View.VISIBLE
            task.badges.forEachIndexed { idx, chipText ->
                val chip = TextView(context).apply {
                    text = chipText
                    setTextColor(colorTextSecondary)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                    setPadding(dpInt(9f), dpInt(4f), dpInt(9f), dpInt(4f))
                    background = GradientDrawable().apply {
                        cornerRadius = dp(100f)
                        setColor(colorBgRow)
                    }
                    layoutParams = LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
                        if (idx > 0) marginStart = dpInt(6f)
                    }
                }
                singleBadgesRow.addView(chip)
            }
        } else {
            singleBadgesRow.visibility = View.GONE
        }

        if (task.customBody != null) {
            singleCustomBodySlot.visibility = View.VISIBLE
            if (boundCustomBodyTaskId != task.id) {
                boundCustomBodyTaskId = task.id
                singleCustomBodySlot.removeAllViews()
                singleCustomBodySlot.addView(task.customBody.invoke(context))
            }
        } else {
            boundCustomBodyTaskId = null
            singleCustomBodySlot.removeAllViews()
            singleCustomBodySlot.visibility = View.GONE
        }

        singleFooterMeta.text = task.footerMeta ?: ""
        singleActionsRow.removeAllViews()

        val resolvedActions = if (task.actions.isNotEmpty()) {
            task.actions
        } else {
            buildList {
                if (task.actionLabel != null && task.onAction != null) {
                    add(IslandAction(task.actionLabel, IslandActionStyle.PRIMARY, dismissAfterClick = true, onClick = task.onAction))
                }
                if (task.cancellable || task.onCancel != null) {
                    add(IslandAction(task.cancelLabel, IslandActionStyle.DANGER, dismissAfterClick = false) {
                        MotionKit.hapticThreshold(this@DynamicIslandView)
                        onCancelTaskRequested?.invoke(task.id)
                    })
                }
            }
        }

        resolvedActions.forEachIndexed { idx, act ->
            val btn = createActionPill(act.label, act.style, accent).apply {
                layoutParams = LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
                    if (idx > 0) marginStart = dpInt(8f)
                }
                setOnClickListener {
                    MotionKit.hapticTick(this)
                    if (act.dismissAfterClick) collapseFromExpanded()
                    act.onClick()
                }
            }
            singleActionsRow.addView(btn)
        }

        val showFooter = !task.footerMeta.isNullOrBlank() || resolvedActions.isNotEmpty()
        singleFooterRow.visibility = if (showFooter) View.VISIBLE else View.GONE
    }

    private fun createActionPill(label: String, style: IslandActionStyle, taskAccent: Int): TextView {
        val (bgCol, fgCol) = when (style) {
            IslandActionStyle.PRIMARY -> taskAccent to colorOnAccent
            IslandActionStyle.TONAL -> Color.argb(44, Color.red(taskAccent), Color.green(taskAccent), Color.blue(taskAccent)) to taskAccent
            IslandActionStyle.DANGER -> colorDangerContainer to colorDanger
        }
        return TextView(context).apply {
            text = label
            setTextColor(fgCol)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(dpInt(14f), dpInt(7f), dpInt(14f), dpInt(7f))
            background = GradientDrawable().apply {
                cornerRadius = dp(100f)
                setColor(bgCol)
            }
            isClickable = true
            isFocusable = true
            applySpringTouch(0.94f)
        }
    }

    private fun bindConfirmCancel() {
        val task = confirmTaskId?.let { id -> snapshot.tasks.firstOrNull { it.id == id } }
            ?: snapshot.tasks.firstOrNull()
        confirmTitle.text = if (task != null) "Отменить «${task.title}»?" else "Отменить задачу?"
    }

    private fun bindMultiExpanded() {
        val tasks = snapshot.tasks
        multiHeaderTitle.text = "Задачи · ${tasks.size}"

        val newIds = tasks.map { it.id }
        val sameOrder = multiRows.size == newIds.size && multiRows.keys.toList() == newIds
        if (sameOrder) {
            tasks.forEach { task ->
                val h = multiRows[task.id] ?: return@forEach
                if (h.isCancelling) return@forEach
                h.titleTv.text = task.title
                val pct = task.effectivePercent()
                h.pctTv.text = when (val pm = task.resolvedProgressMode()) {
                    is IslandProgressMode.Steps -> "${pm.current}/${pm.total}"
                    else -> if (pct in 0..100) "$pct%" else "···"
                }
                h.pctTv.setTextColor(task.accentColor ?: colorAccent)
                h.subtitleTv.text = task.subtitle ?: ""
                h.subtitleTv.visibility = if (task.subtitle.isNullOrBlank()) View.GONE else View.VISIBLE
                h.barView.barColor = task.accentColor ?: colorAccent
                h.barView.progress = pct
                h.barView.isActive = task.type == IslandType.PROGRESS
            }
            return
        }

        multiRows.clear()
        multiListContainer.removeAllViews()
        tasks.forEachIndexed { idx, task ->
            val holder = buildSwipeableTaskRow(task)
            multiRows[task.id] = holder
            val lp = LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                if (idx < tasks.lastIndex) bottomMargin = dpInt(6f)
            }
            multiListContainer.addView(holder.root, lp)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun buildSwipeableTaskRow(task: IslandTask): MultiRowHolder {
        val accent = task.accentColor ?: colorAccent
        val rowBg = GradientDrawable().apply {
            cornerRadius = dp(16f)
            setColor(colorBgRow)
        }

        val row = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = rowBg
            setPadding(dpInt(14f), dpInt(10f), dpInt(14f), dpInt(10f))
            isClickable = true
            isFocusable = true
        }

        val topLine = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val titleTv = TextView(context).apply {
            layoutParams = LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
            text = task.title
            setTextColor(colorTextPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }

        val pct = task.effectivePercent()
        val pctTv = TextView(context).apply {
            text = when (val pm = task.resolvedProgressMode()) {
                is IslandProgressMode.Steps -> "${pm.current}/${pm.total}"
                else -> if (pct in 0..100) "$pct%" else "···"
            }
            setTextColor(accent)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(dpInt(8f), 0, 0, 0)
        }

        topLine.addView(titleTv)
        topLine.addView(pctTv)
        row.addView(topLine)

        val subTv = TextView(context).apply {
            text = task.subtitle ?: ""
            setTextColor(colorTextSecondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, dpInt(2f), 0, dpInt(4f))
            visibility = if (task.subtitle.isNullOrBlank()) View.GONE else View.VISIBLE
        }
        row.addView(subTv)

        val miniBar = MiniProgressBarView(context).apply {
            layoutParams = LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dpInt(10f)).apply {
                topMargin = dpInt(3f)
            }
            progress = pct
            barColor = accent
            isActive = task.type == IslandType.PROGRESS
        }
        row.addView(miniBar)

        val holder = MultiRowHolder(row, rowBg, titleTv, subTv, pctTv, miniBar)

        var startX = 0f
        var startY = 0f
        var rowSwiping = false
        var crossed = false
        val canSwipe = task.cancellable || task.onCancel != null

        row.setOnTouchListener { v, ev ->
            if (holder.isCancelling) return@setOnTouchListener true
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startX = ev.rawX
                    startY = ev.rawY
                    rowSwiping = false
                    crossed = false
                    MotionKit.animateScale(v, 0.975f, SpringForce.STIFFNESS_MEDIUM, SpringForce.DAMPING_RATIO_NO_BOUNCY)
                    MotionKit.hapticTick(v)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = ev.rawX - startX
                    val dy = ev.rawY - startY
                    if (canSwipe && !rowSwiping && abs(dx) > touchSlop * 0.7f && abs(dx) > abs(dy)) {
                        rowSwiping = true
                        MotionKit.animateScale(v, 1f, SpringForce.STIFFNESS_MEDIUM, SpringForce.DAMPING_RATIO_NO_BOUNCY)
                        v.parent?.requestDisallowInterceptTouchEvent(true)
                    }
                    if (rowSwiping) {
                        v.translationX = dx
                        val ratio = (abs(dx) / max(dp(84f), v.width * 0.36f)).coerceIn(0f, 1f)
                        v.alpha = 1f - ratio * 0.35f
                        rowBg.setColor(argbEvaluator.evaluate(ratio, colorBgRow, colorBgCancel) as Int)
                        val nowCrossed = ratio >= 1f
                        if (nowCrossed != crossed) {
                            crossed = nowCrossed
                            if (nowCrossed) MotionKit.hapticThreshold(v) else MotionKit.hapticTick(v)
                        }
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.parent?.requestDisallowInterceptTouchEvent(false)
                    MotionKit.animateScale(v, 1f, SpringForce.STIFFNESS_LOW, SpringForce.DAMPING_RATIO_MEDIUM_BOUNCY)
                    if (!rowSwiping && ev.actionMasked == MotionEvent.ACTION_UP) {
                        focusedTaskId = task.id
                        switchMode(IslandMode.EXPANDED_SINGLE, animate = true)
                        return@setOnTouchListener true
                    }
                    if (ev.actionMasked == MotionEvent.ACTION_UP && crossed) {
                        holder.isCancelling = true
                        rowBg.setColor(colorBgCancel)
                        pctTv.text = "Отменено"
                        pctTv.setTextColor(colorDanger)
                        miniBar.visibility = View.GONE
                        v.animate().translationX(0f).alpha(1f).setDuration(140L).start()

                        val initialH = v.height.coerceAtLeast(1)
                        handler.postDelayed({
                            ValueAnimator.ofInt(initialH, 0).apply {
                                duration = 190L
                                interpolator = DecelerateInterpolator()
                                addUpdateListener { a ->
                                    val lp = v.layoutParams
                                    lp.height = a.animatedValue as Int
                                    v.layoutParams = lp
                                    v.alpha = (a.animatedValue as Int).toFloat() / initialH
                                }
                                addListener(object : AnimatorListenerAdapter() {
                                    override fun onAnimationEnd(animation: Animator) {
                                        onCancelTaskRequested?.invoke(task.id)
                                    }
                                })
                                start()
                            }
                        }, 360L)
                    } else {
                        rowBg.setColor(colorBgRow)
                        v.animate().translationX(0f).alpha(1f).setDuration(220L).start()
                    }
                    true
                }
                else -> false
            }
        }
        return holder
    }

    private fun applyAccentToBadge(type: IslandType, accent: Int, tv: TextView, bg: GradientDrawable) {
        val fg = when (type) {
            IslandType.SUCCESS -> colorSuccess
            IslandType.ERROR -> colorDanger
            else -> accent
        }
        tv.setTextColor(fg)
        bg.setColor(
            when (type) {
                IslandType.ERROR -> colorDangerContainer
                IslandType.SUCCESS -> Color.argb(44, Color.red(colorSuccess), Color.green(colorSuccess), Color.blue(colorSuccess))
                else -> Color.argb(44, Color.red(accent), Color.green(accent), Color.blue(accent))
            }
        )
    }

    private fun safeLeftX(): Float = insetLeftPx + dp(20f)
    private fun safeRightX(): Float = (if (width > 0) width else resources.displayMetrics.widthPixels) - insetRightPx - dp(20f)
    private fun safeTopY(): Float = insetTopPx + dp(68f)
    private fun safeBottomY(): Float = (if (height > 0) height else resources.displayMetrics.heightPixels) - insetBottomPx - dp(28f)

    private fun computeTargetMetrics(targetMode: IslandMode): FloatArray {
        val leftX = safeLeftX()
        val rightX = safeRightX()
        val availW = (rightX - leftX).coerceAtLeast(dp(180f))
        val topY = safeTopY()
        val bottomY = safeBottomY()
        val centerX = (leftX + rightX) / 2f

        return when (targetMode) {
            IslandMode.DOCKED_ORB -> {
                val orbSize = dp(52f)
                val cx = if (dockCorner.isLeft) leftX + orbSize / 2f else rightX - orbSize / 2f
                val cy = if (dockCorner.isTop) topY + orbSize / 2f else bottomY - orbSize / 2f
                floatArrayOf(cx, cy, orbSize, orbSize, orbSize / 2f)
            }
            IslandMode.COMPACT_PILL -> {
                val maxW = availW.toInt().coerceAtMost(dpInt(360f))
                compactRow.measure(
                    MeasureSpec.makeMeasureSpec(maxW, MeasureSpec.AT_MOST),
                    MeasureSpec.makeMeasureSpec(dpInt(100f), MeasureSpec.AT_MOST)
                )
                val w = min(maxW.toFloat(), max(dp(156f), compactRow.measuredWidth.toFloat()))
                val h = max(dp(46f), compactRow.measuredHeight.toFloat())

                val rawCx = if (snapshot.activeToast != null) {
                    when (toastAnchor) {
                        ToastAnchor.BOTTOM_LEFT -> leftX + w / 2f
                        ToastAnchor.NEAR_ORB -> if (dockCorner.isLeft) leftX + w / 2f else rightX - w / 2f
                        ToastAnchor.BOTTOM_CENTER -> centerX
                    }
                } else {
                    centerX
                }
                val clampedCx = rawCx.coerceIn(leftX + w / 2f, rightX - w / 2f)
                val cy = if (snapshot.activeToast != null && toastAnchor == ToastAnchor.NEAR_ORB && dockCorner.isTop) {
                    topY + h / 2f
                } else {
                    bottomY - h / 2f
                }
                floatArrayOf(clampedCx, cy, w, h, h / 2f)
            }
            IslandMode.EXPANDED_SINGLE, IslandMode.EXPANDED_MULTI, IslandMode.CONFIRM_CANCEL -> {
                val cardW = availW.toInt().coerceAtMost(dpInt(380f))
                val activeView = when (targetMode) {
                    IslandMode.EXPANDED_SINGLE -> singleExpandedBox
                    IslandMode.EXPANDED_MULTI -> multiExpandedBox
                    else -> confirmCancelBox
                }
                val maxCardH = ((bottomY - topY) * 0.58f).toInt().coerceIn(dpInt(140f), dpInt(400f))
                activeView.measure(
                    MeasureSpec.makeMeasureSpec(cardW, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(maxCardH, MeasureSpec.AT_MOST)
                )
                val h = activeView.measuredHeight.toFloat().coerceIn(dp(96f), maxCardH.toFloat())
                val expandFromTop = preExpandMode == IslandMode.DOCKED_ORB && dockCorner.isTop
                val rawCx = if (availW > dp(540f) && preExpandMode == IslandMode.DOCKED_ORB) {
                    if (dockCorner.isLeft) leftX + cardW / 2f else rightX - cardW / 2f
                } else {
                    centerX
                }
                val clampedCx = rawCx.coerceIn(leftX + cardW / 2f, rightX - cardW / 2f)
                val cy = if (expandFromTop) topY + h / 2f else bottomY - h / 2f
                floatArrayOf(clampedCx, cy, cardW.toFloat(), h, dp(26f))
            }
            IslandMode.HIDDEN -> floatArrayOf(curCx, curCy, curW, curH, curR)
        }
    }

    private fun layoutAndMorphToMode(animate: Boolean, enterFromBottom: Boolean) {
        val m = computeTargetMetrics(mode)
        val tCx = m[0]; val tCy = m[1]; val tW = m[2]; val tH = m[3]; val tR = m[4]

        val lp = contentHost.layoutParams
        if (lp.width != tW.toInt() || lp.height != tH.toInt()) {
            lp.width = tW.toInt()
            lp.height = tH.toInt()
            contentHost.layoutParams = lp
        }

        if (!animate || !hasLaidOutOnce) {
            hasLaidOutOnce = true
            cxSpring.cancel(); cySpring.cancel(); wSpring.cancel(); hSpring.cancel(); rSpring.cancel()
            curCx = tCx; curW = tW; curH = tH; curR = tR
            if (enterFromBottom) {
                curCy = tCy + dp(56f)
                alpha = 0f
                scaleX = 0.88f
                scaleY = 0.88f
                cySpring.setStartValue(curCy)
                cySpring.animateToFinalPosition(tCy)
                MotionKit.animateScale(this, 1f, 400f, 0.7f)
                animate().alpha(1f).setDuration(180L).start()
            } else {
                curCy = tCy
                cySpring.setStartValue(tCy)
                alpha = 1f
                scaleX = 1f
                scaleY = 1f
            }
            cxSpring.setStartValue(curCx)
            wSpring.setStartValue(curW)
            hSpring.setStartValue(curH)
            rSpring.setStartValue(curR)
            syncGeometry()
        } else {
            cxSpring.setStartValue(curCx); cxSpring.animateToFinalPosition(tCx)
            cySpring.setStartValue(curCy); cySpring.animateToFinalPosition(tCy)
            wSpring.setStartValue(curW); wSpring.animateToFinalPosition(tW)
            hSpring.setStartValue(curH); hSpring.animateToFinalPosition(tH)
            rSpring.setStartValue(curR); rSpring.animateToFinalPosition(tR)
        }
    }

    private fun syncGeometry() {
        val halfW = curW / 2f
        val halfH = curH / 2f
        pillRect.set(curCx - halfW, curCy - halfH, curCx + halfW, curCy + halfH)
        contentHost.translationX = pillRect.left
        contentHost.translationY = if (mode == IslandMode.COMPACT_PILL && contentHost.layoutParams.height > 0) {
            pillRect.centerY() - contentHost.layoutParams.height / 2f
        } else {
            pillRect.top
        }
        invalidateOutline()
        invalidate()
    }

    private fun hideAnimated() {
        if (mode == IslandMode.HIDDEN) return
        handler.removeCallbacks(holdConfirmRunnable)
        mode = IslandMode.HIDDEN
        preExpandMode = IslandMode.COMPACT_PILL
        isDragging = false
        gestureInitialized = false
        collapsingOutsideTouch = false
        dragIntent = DragIntent.NONE
        cancelDragFraction = 0f
        thresholdCrossed = false
        instantCancelArmed = false
        tiltRotX = 0f
        tiltRotY = 0f
        updateOrbBadgeAnimation(immediate = false)

        val exitOffset = if (dockCorner.isTop && curCy < height / 2f) -dp(42f) else dp(42f)
        cySpring.setStartValue(curCy)
        cySpring.animateToFinalPosition(curCy + exitOffset)

        animate().cancel()
        animate()
            .alpha(0f)
            .scaleX(0.86f)
            .scaleY(0.86f)
            .setDuration(190L)
            .setInterpolator(easingExit)
            .withEndAction {
                if (mode == IslandMode.HIDDEN) {
                    visibility = View.GONE
                    alpha = 1f
                    scaleX = 1f
                    scaleY = 1f
                }
            }
            .start()
    }

    private fun canCancelAny(): Boolean {
        if (snapshot.activeToast != null) return true
        return snapshot.tasks.any { it.cancellable || it.onCancel != null }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (mode != IslandMode.HIDDEN && !isDragging && w > 0 && h > 0) {
            layoutAndMorphToMode(animate = false, enterFromBottom = false)
        }
    }

    override fun dispatchDraw(canvas: Canvas) {
        if (visibility != View.VISIBLE || pillRect.width() <= 2f) return

        val save3d = canvas.save()
        if (abs(tiltRotX) > 0.05f || abs(tiltRotY) > 0.05f) {
            camera3d.save()
            camera3d.setLocation(0f, 0f, -14f)
            camera3d.rotateX(tiltRotX)
            camera3d.rotateY(tiltRotY)
            camera3d.getMatrix(tiltMatrix)
            camera3d.restore()
            tiltMatrix.preTranslate(-pillRect.centerX(), -pillRect.centerY())
            tiltMatrix.postTranslate(pillRect.centerX(), pillRect.centerY())
            canvas.concat(tiltMatrix)
        }

        val dragTargetBg = if (snapshot.activeToast == null && snapshot.tasks.size > 1) colorAccentContainer else colorBgCancel
        bgPaint.color = argbEvaluator.evaluate(cancelDragFraction, colorBgDefault, dragTargetBg) as Int
        canvas.drawRoundRect(pillRect, curR, curR, bgPaint)

        clipPath.reset()
        clipPath.addRoundRect(pillRect, curR, curR, Path.Direction.CW)

        val saveClip = canvas.save()
        canvas.clipPath(clipPath)

        super.dispatchDraw(canvas)

        val elapsedMs = SystemClock.uptimeMillis() - startClockMs
        var needsNextFrame = false

        // 1. Кружочек (плавно проявляется/гаснет во время морфинга)
        if (orbVisualAlpha > 0.01f) {
            val useLayer = orbVisualAlpha < 0.99f
            val orbSave = if (useLayer) {
                canvas.saveLayerAlpha(pillRect, (orbVisualAlpha * 255).toInt().coerceIn(0, 255))
            } else {
                canvas.save()
            }
            if (abs(orbVisualScale - 1f) > 0.005f) {
                canvas.scale(orbVisualScale, orbVisualScale, pillRect.centerX(), pillRect.centerY())
            }
            drawOrbVisuals(canvas, elapsedMs)
            canvas.restoreToCount(orbSave)
        }

        // 2. Иконка компактной пилюли (синхронно едет и гаснет с compactRow)
        if (compactRow.visibility == View.VISIBLE && compactRow.alpha > 0.01f) {
            val a = compactRow.alpha
            val cSave = if (a < 0.99f) {
                canvas.saveLayerAlpha(pillRect, (a * 255).toInt().coerceIn(0, 255))
            } else {
                canvas.save()
            }
            drawCompactPillIcon(canvas, elapsedMs)
            canvas.restoreToCount(cSave)
        }

        // 3. Иконка + прогресс-бар детальной карточки (синхронно едут и гаснут со singleExpandedBox)
        if (singleExpandedBox.visibility == View.VISIBLE && singleExpandedBox.alpha > 0.01f) {
            val a = singleExpandedBox.alpha
            val sSave = if (a < 0.99f) {
                canvas.saveLayerAlpha(pillRect, (a * 255).toInt().coerceIn(0, 255))
            } else {
                canvas.save()
            }
            if (drawSingleExpandedVisuals(canvas, elapsedMs)) {
                needsNextFrame = true
            }
            canvas.restoreToCount(sSave)
        }

        canvas.restoreToCount(saveClip)

        // Парящий кружок-счётчик с пружинным масштабом
        if (orbBadgeScale > 0.02f && snapshot.tasks.size > 1) {
            val r = dp(9.5f) * orbBadgeScale
            val bx = pillRect.right - dp(3f)
            val by = pillRect.top + dp(3f)
            canvas.drawCircle(bx, by, r, badgeBgPaint)
            canvas.drawCircle(bx, by, r, badgeRingPaint)
            if (orbBadgeScale > 0.5f) {
                val bBase = by - (badgeTextPaint.descent() + badgeTextPaint.ascent()) / 2f
                canvas.drawText("${snapshot.tasks.size}", bx, bBase, badgeTextPaint)
            }
        }

        canvas.restoreToCount(save3d)

        val hasProgress = snapshot.tasks.any { it.type == IslandType.PROGRESS }
        if ((hasProgress || needsNextFrame) && mode != IslandMode.HIDDEN) {
            wavePhase = (wavePhase + 0.14f) % (2f * PI.toFloat() * 100f)
            postInvalidateOnAnimation()
        }
    }

    private fun drawOrbVisuals(canvas: Canvas, elapsedMs: Long) {
        val cx = pillRect.centerX()
        val cy = pillRect.centerY()

        if (thresholdCrossed && canCancelAny()) {
            if (snapshot.tasks.size > 1) {
                iconStrokePaint.color = colorAccent
                val w = dp(7f)
                canvas.drawLine(cx - w, cy - dp(4.5f), cx + w, cy - dp(4.5f), iconStrokePaint)
                canvas.drawLine(cx - w, cy, cx + w, cy, iconStrokePaint)
                canvas.drawLine(cx - w, cy + dp(4.5f), cx + w, cy + dp(4.5f), iconStrokePaint)
            } else {
                drawCrossIcon(canvas, cx, cy, dp(7.5f), if (instantCancelArmed) colorDanger else colorTextPrimary)
            }
            return
        }

        val primary = snapshot.tasks.lastOrNull()
        val accent = if (snapshot.tasks.size == 1) (primary?.accentColor ?: colorAccent) else colorAccent
        val agg = snapshot.aggregateProgress

        if (agg in 0..100) {
            NcM3ProgressRenderer.drawCircularWavyProgress(
                canvas = canvas,
                cx = cx,
                cy = cy,
                radius = min(pillRect.width(), pillRect.height()) / 2f - dp(5f),
                progress = displayedProgress,
                thickness = dp(3.2f),
                amplitude = dp(1.2f),
                wavesCount = 8,
                gap = dp(3f),
                phase = wavePhase,
                activeColor = accent,
                trackColor = colorTrack,
                activePaint = progressActivePaint,
                trackPaint = progressTrackPaint
            )
            val label = "${displayedProgress.toInt()}%"
            val baseline = cy - (orbTextPaint.descent() + orbTextPaint.ascent()) / 2f
            canvas.drawText(label, cx, baseline, orbTextPaint)
        } else {
            drawTaskVisual(canvas, cx, cy, dp(28f), primary, elapsedMs)
        }
    }

    private fun drawCompactPillIcon(canvas: Canvas, elapsedMs: Long) {
        val baseLeft = contentHost.translationX + compactRow.left + compactRow.translationX
        val baseCy = if (compactRow.height > 0) {
            contentHost.translationY + compactRow.top + compactRow.translationY + compactRow.height / 2f
        } else {
            pillRect.centerY()
        }
        val cx = baseLeft + dp(14f) + dp(12f)

        if (thresholdCrossed && canCancelAny()) {
            if (snapshot.activeToast == null && snapshot.tasks.size > 1) {
                iconStrokePaint.color = colorAccent
                val w = dp(6f)
                canvas.drawLine(cx - w, baseCy - dp(4f), cx + w, baseCy - dp(4f), iconStrokePaint)
                canvas.drawLine(cx - w, baseCy, cx + w, baseCy, iconStrokePaint)
                canvas.drawLine(cx - w, baseCy + dp(4f), cx + w, baseCy + dp(4f), iconStrokePaint)
            } else {
                drawCrossIcon(canvas, cx, baseCy, dp(6f), if (instantCancelArmed || snapshot.activeToast != null) colorDanger else colorTextPrimary)
            }
            return
        }

        val toast = snapshot.activeToast
        if (toast != null) {
            drawTypeIcon(canvas, cx, baseCy, dp(22f), toast.type, colorAccent, elapsedMs)
        } else {
            drawTaskVisual(canvas, cx, baseCy, dp(22f), snapshot.tasks.lastOrNull(), elapsedMs)
        }
    }

    /** Возвращает true, если прогресс ещё доигрывает сглаживание и нужен следующий кадр. */
    private fun drawSingleExpandedVisuals(canvas: Canvas, elapsedMs: Long): Boolean {
        val task = currentSingleTask() ?: return false
        val accent = task.accentColor ?: colorAccent
        val baseLeft = contentHost.translationX + singleExpandedBox.left + singleExpandedBox.translationX
        val baseTop = contentHost.translationY + singleExpandedBox.top + singleExpandedBox.translationY
        val boxW = if (singleExpandedBox.width > 0) singleExpandedBox.width.toFloat() else curW

        val backOffset = if (singleBackBtn.visibility == View.VISIBLE) dp(34f) else 0f
        val cx = baseLeft + dp(18f) + backOffset + dp(14f)
        val cy = baseTop + dp(16f) + dp(14f)
        drawTaskVisual(canvas, cx, cy, dp(26f), task, elapsedMs)

        if (singleProgressSlot.visibility != View.VISIBLE) return false
        val barLeft = baseLeft + dp(18f)
        val barRight = baseLeft + boxW - dp(18f)
        val barCy = baseTop + singleProgressSlot.top + singleProgressSlot.height / 2f

        var animating = false
        when (val pm = task.resolvedProgressMode()) {
            is IslandProgressMode.WavyBar -> {
                val target = pm.percent.coerceIn(0, 100).toFloat()
                val diff = target - singleDisplayedProgress
                if (abs(diff) > 0.05f) {
                    singleDisplayedProgress += diff * 0.16f
                    animating = true
                } else {
                    singleDisplayedProgress = target
                }
                NcM3ProgressRenderer.drawLinearWavyProgress(
                    canvas = canvas,
                    left = barLeft,
                    right = barRight,
                    cy = barCy,
                    progress = singleDisplayedProgress,
                    thickness = dp(4.5f),
                    amplitude = dp(2.8f),
                    wavelength = dp(24f),
                    gap = dp(4f),
                    phase = wavePhase,
                    activeColor = accent,
                    trackColor = colorTrack,
                    activePaint = progressActivePaint,
                    trackPaint = progressTrackPaint,
                    dotPaint = progressDotPaint
                )
            }
            is IslandProgressMode.IndeterminateWave -> {
                NcM3ProgressRenderer.drawLinearWavyProgress(
                    canvas = canvas,
                    left = barLeft,
                    right = barRight,
                    cy = barCy,
                    progress = -1f,
                    thickness = dp(4.5f),
                    amplitude = dp(2.8f),
                    wavelength = dp(24f),
                    gap = dp(4f),
                    phase = wavePhase,
                    activeColor = accent,
                    trackColor = colorTrack,
                    activePaint = progressActivePaint,
                    trackPaint = progressTrackPaint,
                    dotPaint = progressDotPaint
                )
            }
            is IslandProgressMode.Steps -> {
                val total = pm.total.coerceAtLeast(1)
                val targetStep = pm.current.coerceIn(0, total).toFloat()
                val diff = targetStep - singleDisplayedStep
                if (abs(diff) > 0.01f) {
                    singleDisplayedStep += diff * 0.14f
                    animating = true
                } else {
                    singleDisplayedStep = targetStep
                }

                val gap = dp(6f)
                val segW = (barRight - barLeft - gap * (total - 1)) / total
                val barH = dp(6f)
                val r = barH / 2f
                val fullCount = floor(singleDisplayedStep).toInt()
                val partialFrac = (singleDisplayedStep - fullCount).coerceIn(0f, 1f)

                for (i in 0 until total) {
                    val x0 = barLeft + i * (segW + gap)
                    tempRectF.set(x0, barCy - r, x0 + segW, barCy + r)
                    // Фон сегмента
                    stepFillPaint.color = if (i == pm.current && i < total) {
                        val pulse = (0.35f + 0.3f * sin(wavePhase * 1.4f)).coerceIn(0.18f, 0.75f)
                        Color.argb((255 * pulse).toInt(), Color.red(accent), Color.green(accent), Color.blue(accent))
                    } else {
                        colorTrack
                    }
                    canvas.drawRoundRect(tempRectF, r, r, stepFillPaint)

                    // Плавная заливка пройденного/заполняющегося сегмента
                    if (i < fullCount) {
                        stepFillPaint.color = accent
                        canvas.drawRoundRect(tempRectF, r, r, stepFillPaint)
                    } else if (i == fullCount && partialFrac > 0.01f) {
                        stepFillPaint.color = accent
                        layerRectF.set(x0, barCy - r, x0 + max(barH, segW * partialFrac), barCy + r)
                        canvas.drawRoundRect(layerRectF, r, r, stepFillPaint)
                    }
                }
            }
            is IslandProgressMode.None -> Unit
        }
        return animating
    }

    private fun drawTaskVisual(canvas: Canvas, cx: Float, cy: Float, size: Float, task: IslandTask?, elapsedMs: Long) {
        if (task == null) return
        val accent = task.accentColor ?: colorAccent
        if (task.type != IslandType.PROGRESS) {
            drawTypeIcon(canvas, cx, cy, size, task.type, accent, elapsedMs)
            return
        }
        when (val v = task.visual) {
            is IslandVisual.MorphingLoader -> {
                loaderFillPaint.color = accent
                NcM3ProgressRenderer.drawMorphingLoader(canvas, cx, cy, size, elapsedMs, loaderFillPaint)
            }
            is IslandVisual.Icon -> {
                val tint = v.tintColor ?: accent
                val cacheKey = (v.resId.toLong() shl 32) or (tint.toLong() and 0xFFFFFFFFL)
                val d = drawableCache.getOrPut(cacheKey) {
                    ContextCompat.getDrawable(context, v.resId)?.mutate()?.apply { setTint(tint) }
                } ?: return
                val pulseScale = if (v.pulse) 1f + 0.08f * sin(wavePhase * 1.3f) else 1f
                val half = (size * 0.48f * pulseScale).toInt()
                d.setBounds((cx - half).toInt(), (cy - half).toInt(), (cx + half).toInt(), (cy + half).toInt())
                d.draw(canvas)
            }
            is IslandVisual.CustomCanvas -> {
                val half = size / 2f
                tempRectF.set(cx - half, cy - half, cx + half, cy + half)
                v.drawer(canvas, tempRectF, elapsedMs)
            }
        }
    }

    private fun drawTypeIcon(canvas: Canvas, cx: Float, cy: Float, size: Float, type: IslandType, accent: Int, elapsedMs: Long) {
        when (type) {
            IslandType.PROGRESS -> {
                loaderFillPaint.color = accent
                NcM3ProgressRenderer.drawMorphingLoader(canvas, cx, cy, size, elapsedMs, loaderFillPaint)
            }
            IslandType.SUCCESS -> {
                iconStrokePaint.color = colorSuccess
                val r = size * 0.34f
                canvas.drawLine(cx - r * 0.85f, cy, cx - r * 0.15f, cy + r * 0.7f, iconStrokePaint)
                canvas.drawLine(cx - r * 0.15f, cy + r * 0.7f, cx + r * 0.9f, cy - r * 0.55f, iconStrokePaint)
            }
            IslandType.ERROR -> drawCrossIcon(canvas, cx, cy, size * 0.28f, colorDanger)
            IslandType.INFO -> {
                iconStrokePaint.color = accent
                val r = size * 0.36f
                canvas.drawCircle(cx, cy, r, iconStrokePaint)
                canvas.drawLine(cx, cy - r * 0.08f, cx, cy + r * 0.45f, iconStrokePaint)
                canvas.drawPoint(cx, cy - r * 0.42f, iconStrokePaint)
            }
        }
    }

    private fun drawCrossIcon(canvas: Canvas, cx: Float, cy: Float, r: Float, color: Int) {
        iconStrokePaint.color = color
        canvas.drawLine(cx - r, cy - r, cx + r, cy + r, iconStrokePaint)
        canvas.drawLine(cx + r, cy - r, cx - r, cy + r, iconStrokePaint)
    }

    private fun beginGestureIfNeeded(ev: MotionEvent) {
        if (gestureInitialized) return
        gestureInitialized = true
        cancelAutoCollapse()
        handler.removeCallbacks(holdConfirmRunnable)
        downRawX = ev.rawX
        downRawY = ev.rawY
        dragStartCx = curCx
        dragStartCy = curCy
        isDragging = false
        dragIntent = DragIntent.NONE
        thresholdCrossed = false
        instantCancelArmed = false
        pillRestoreZoneActive = false
        cancelDragFraction = 0f

        cxSpring.cancel()
        cySpring.cancel()
        velocityTracker?.recycle()
        velocityTracker = VelocityTracker.obtain().apply { addMovement(ev) }
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (mode == IslandMode.HIDDEN || visibility != View.VISIBLE) return false

        if (collapsingOutsideTouch) {
            if (ev.actionMasked == MotionEvent.ACTION_UP || ev.actionMasked == MotionEvent.ACTION_CANCEL) {
                collapsingOutsideTouch = false
            }
            return true
        }

        val inside = pillRect.contains(ev.x, ev.y)
        if (!inside && ev.actionMasked == MotionEvent.ACTION_DOWN) {
            if (mode == IslandMode.EXPANDED_SINGLE || mode == IslandMode.EXPANDED_MULTI || mode == IslandMode.CONFIRM_CANCEL) {
                collapsingOutsideTouch = true
                collapseFromExpanded()
                return true
            }
            return false
        }
        return super.dispatchTouchEvent(ev)
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (mode == IslandMode.EXPANDED_SINGLE || mode == IslandMode.EXPANDED_MULTI || mode == IslandMode.CONFIRM_CANCEL) {
            return false
        }
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (pillRect.contains(ev.x, ev.y)) beginGestureIfNeeded(ev)
            }
            MotionEvent.ACTION_MOVE -> {
                if (gestureInitialized && hypot(ev.rawX - downRawX, ev.rawY - downRawY) > touchSlop) {
                    isDragging = true
                    dragIntent = decideDragIntent(ev.rawX - downRawX, ev.rawY - downRawY)
                    return true
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (!isDragging) gestureInitialized = false
            }
        }
        return false
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (mode == IslandMode.HIDDEN) return false
        if (mode == IslandMode.EXPANDED_SINGLE || mode == IslandMode.EXPANDED_MULTI || mode == IslandMode.CONFIRM_CANCEL) {
            return pillRect.contains(event.x, event.y)
        }

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (!pillRect.contains(event.x, event.y)) return false
                beginGestureIfNeeded(event)
                MotionKit.hapticTick(this)
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (!gestureInitialized) beginGestureIfNeeded(event)
                velocityTracker?.addMovement(event)
                val dx = event.rawX - downRawX
                val dy = event.rawY - downRawY

                if (!isDragging && hypot(dx, dy) > touchSlop) {
                    isDragging = true
                    dragIntent = decideDragIntent(dx, dy)
                }
                if (!isDragging) return true

                when (dragIntent) {
                    DragIntent.PILL_CANCEL_DOWN -> handlePillCancelDown(dx, dy)
                    DragIntent.PILL_TO_ORB -> handlePillToOrb(dx, dy)
                    DragIntent.TOAST_DISMISS -> handleToastDrag(dx, dy)
                    DragIntent.ORB_CANCEL_CORNER -> handleOrbCancelCorner(dx, dy)
                    DragIntent.ORB_MOVE -> handleOrbMove(dx, dy)
                    DragIntent.NONE -> Unit
                }
                return true
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (!gestureInitialized) return false
                handler.removeCallbacks(holdConfirmRunnable)

                velocityTracker?.addMovement(event)
                velocityTracker?.computeCurrentVelocity(1000)
                val vx = velocityTracker?.xVelocity ?: 0f
                val vy = velocityTracker?.yVelocity ?: 0f
                velocityTracker?.recycle()
                velocityTracker = null

                val wasDrag = isDragging
                val finishedIntent = dragIntent
                val wasArmed = instantCancelArmed
                val wasCrossed = thresholdCrossed
                isDragging = false
                gestureInitialized = false
                dragIntent = DragIntent.NONE
                instantCancelArmed = false
                thresholdCrossed = false
                cancelDragFraction = 0f
                tiltRotX = 0f
                tiltRotY = 0f
                updateOrbBadgeAnimation(immediate = false)

                if (!wasDrag && event.actionMasked == MotionEvent.ACTION_UP) {
                    handleTapOnPillOrOrb()
                    return true
                }

                val isUp = event.actionMasked == MotionEvent.ACTION_UP
                val fastDownCancel = finishedIntent == DragIntent.PILL_CANCEL_DOWN && vy > dp(650f)
                val fastCornerCancel = finishedIntent == DragIntent.ORB_CANCEL_CORNER && hypot(vx, vy) > dp(650f)

                if (isUp && (wasCrossed || fastDownCancel || fastCornerCancel) &&
                    (finishedIntent == DragIntent.PILL_CANCEL_DOWN || finishedIntent == DragIntent.ORB_CANCEL_CORNER) &&
                    canCancelAny()
                ) {
                    handleCancelGestureRelease(instantArmed = wasArmed)
                    return true
                }

                when (finishedIntent) {
                    DragIntent.TOAST_DISMISS -> {
                        val dx = event.rawX - downRawX
                        val dy = event.rawY - downRawY
                        if (isUp && (abs(dx) > dp(60f) || dy > dp(44f) || hypot(vx, vy) > dp(700f))) {
                            onDismissToastRequested?.invoke()
                        } else {
                            bindDataForMode(mode, animateText = false)
                            layoutAndMorphToMode(animate = true, enterFromBottom = false)
                        }
                    }
                    DragIntent.PILL_TO_ORB -> {
                        val dx = event.rawX - downRawX
                        val dy = event.rawY - downRawY
                        if (isUp && (hypot(dx, dy) > dp(46f) || hypot(vx, vy) > dp(650f))) {
                            dockCorner = pickNearestCorner(curCx + vx * 0.14f, curCy + vy * 0.14f)
                            MotionKit.hapticTick(this)
                            switchMode(IslandMode.DOCKED_ORB, animate = true)
                        } else {
                            bindDataForMode(mode, animateText = false)
                            layoutAndMorphToMode(animate = true, enterFromBottom = false)
                            scheduleAutoCollapse()
                        }
                    }
                    DragIntent.ORB_MOVE -> {
                        if (isUp && pillRestoreZoneActive) {
                            pillRestoreZoneActive = false
                            MotionKit.hapticThreshold(this)
                            switchMode(IslandMode.COMPACT_PILL, animate = true)
                        } else {
                            pillRestoreZoneActive = false
                            dockCorner = pickNearestCorner(curCx + vx * 0.14f, curCy + vy * 0.14f)
                            onUiStateChanged?.invoke(mode, dockCorner)
                            layoutAndMorphToMode(animate = true, enterFromBottom = false)
                        }
                    }
                    else -> {
                        bindDataForMode(mode, animateText = false)
                        layoutAndMorphToMode(animate = true, enterFromBottom = false)
                    }
                }
                return true
            }
        }
        return false
    }

    private fun handleCancelGestureRelease(instantArmed: Boolean) {
        if (snapshot.activeToast != null) {
            onDismissToastRequested?.invoke()
            return
        }
        if (snapshot.tasks.size > 1) {
            MotionKit.hapticTick(this)
            switchMode(IslandMode.EXPANDED_MULTI, animate = true)
            return
        }
        val onlyTask = snapshot.tasks.firstOrNull() ?: return
        if (instantArmed) {
            onCancelTaskRequested?.invoke(onlyTask.id)
        } else {
            MotionKit.hapticTick(this)
            confirmTaskId = onlyTask.id
            switchMode(IslandMode.CONFIRM_CANCEL, animate = true)
        }
    }

    private fun decideDragIntent(dx: Float, dy: Float): DragIntent {
        if (mode == IslandMode.COMPACT_PILL) {
            if (snapshot.activeToast != null) return DragIntent.TOAST_DISMISS
            val goingDown = dy > 0f && dy > abs(dx) * 1.1f
            return if (goingDown && canCancelAny()) DragIntent.PILL_CANCEL_DOWN else DragIntent.PILL_TO_ORB
        }
        if (mode == IslandMode.DOCKED_ORB) {
            val outX = if (dockCorner.isLeft) -dx else dx
            val outY = if (dockCorner.isTop) -dy else dy
            val pushingOutX = outX > dp(6f) && outY > -dp(10f)
            val pushingOutY = outY > dp(6f) && outX > -dp(10f)
            return if ((pushingOutX || pushingOutY) && canCancelAny()) {
                DragIntent.ORB_CANCEL_CORNER
            } else {
                DragIntent.ORB_MOVE
            }
        }
        return DragIntent.NONE
    }

    private fun handlePillCancelDown(dx: Float, dy: Float) {
        val clampedDown = max(0f, dy)
        val resistY = (tanh((clampedDown / dp(72f)).toDouble()) * dp(44f)).toFloat()
        curCx = dragStartCx + dx * 0.22f
        curCy = dragStartCy + resistY
        tiltRotX = -(tanh((clampedDown / dp(85f)).toDouble()) * 14.0).toFloat()
        tiltRotY = (tanh((dx / dp(110f)).toDouble()) * 8.0).toFloat()

        val ratio = (clampedDown / dp(52f)).coerceIn(0f, 1f)
        cancelDragFraction = ratio
        updateThresholdState(ratio >= 1f)
        syncGeometry()
    }

    private fun handlePillToOrb(dx: Float, dy: Float) {
        curCx = (dragStartCx + dx).coerceIn(safeLeftX() + dp(20f), safeRightX() - dp(20f))
        curCy = (dragStartCy + dy).coerceIn(safeTopY() + dp(20f), safeBottomY() - dp(16f))
        tiltRotY = (tanh((dx / dp(120f)).toDouble()) * 12.0).toFloat()
        tiltRotX = -(tanh((dy / dp(120f)).toDouble()) * 10.0).toFloat()
        syncGeometry()
    }

    private fun handleToastDrag(dx: Float, dy: Float) {
        curCx = dragStartCx + dx
        curCy = dragStartCy + max(-dp(18f), dy)
        tiltRotY = (tanh((dx / dp(110f)).toDouble()) * 14.0).toFloat()
        tiltRotX = -(tanh((dy / dp(95f)).toDouble()) * 12.0).toFloat()
        syncGeometry()
    }

    private fun handleOrbCancelCorner(dx: Float, dy: Float) {
        val outX = max(0f, if (dockCorner.isLeft) -dx else dx)
        val outY = max(0f, if (dockCorner.isTop) -dy else dy)
        val pushDist = hypot(outX, outY)

        val dirX = if (dockCorner.isLeft) -1f else 1f
        val dirY = if (dockCorner.isTop) -1f else 1f
        val resistX = (tanh((outX / dp(48f)).toDouble()) * dp(20f)).toFloat() * dirX
        val resistY = (tanh((outY / dp(48f)).toDouble()) * dp(20f)).toFloat() * dirY
        curCx = dragStartCx + resistX
        curCy = dragStartCy + resistY

        val ratio = (pushDist / dp(40f)).coerceIn(0f, 1f)
        cancelDragFraction = ratio
        updateThresholdState(ratio >= 1f)
        syncGeometry()
    }

    private fun handleOrbMove(dx: Float, dy: Float) {
        curCx = (dragStartCx + dx).coerceIn(safeLeftX() + dp(20f), safeRightX() - dp(20f))
        curCy = (dragStartCy + dy).coerceIn(safeTopY() + dp(26f), safeBottomY() - dp(26f))

        val inBottomBand = curCy > safeBottomY() - dp(96f)
        val inCenterBand = abs(curCx - width / 2f) < width * 0.28f
        val inZone = inBottomBand && inCenterBand
        if (inZone != pillRestoreZoneActive) {
            pillRestoreZoneActive = inZone
            MotionKit.hapticTick(this)
            wSpring.setStartValue(curW)
            wSpring.animateToFinalPosition(if (inZone) dp(124f) else dp(52f))
        }
        syncGeometry()
    }

    private fun updateThresholdState(crossed: Boolean) {
        if (crossed == thresholdCrossed) return
        thresholdCrossed = crossed
        handler.removeCallbacks(holdConfirmRunnable)
        updateOrbBadgeAnimation(immediate = false)

        if (crossed) {
            if (snapshot.activeToast != null) {
                instantCancelArmed = true
                MotionKit.hapticThreshold(this)
            } else if (snapshot.tasks.size == 1 && canCancelAny()) {
                instantCancelArmed = false
                MotionKit.hapticTick(this)
                handler.postDelayed(holdConfirmRunnable, 380L)
            } else {
                instantCancelArmed = false
                MotionKit.hapticTick(this)
            }
        } else {
            instantCancelArmed = false
            MotionKit.hapticTick(this)
        }
        if (mode == IslandMode.COMPACT_PILL) bindCompactPill(animateText = true)
    }

    private fun handleTapOnPillOrOrb() {
        if (snapshot.activeToast != null) {
            onDismissToastRequested?.invoke()
            return
        }
        val count = snapshot.tasks.size
        if (count == 1) {
            MotionKit.hapticTick(this)
            focusedTaskId = snapshot.tasks.first().id
            switchMode(IslandMode.EXPANDED_SINGLE, animate = true)
        } else if (count > 1) {
            MotionKit.hapticTick(this)
            focusedTaskId = null
            switchMode(IslandMode.EXPANDED_MULTI, animate = true)
        }
    }

    private fun pickNearestCorner(projectedX: Float, projectedY: Float): DockCorner {
        val isLeft = projectedX < width / 2f
        val isTop = projectedY < height / 2f
        return when {
            isLeft && isTop -> DockCorner.TOP_LEFT
            !isLeft && isTop -> DockCorner.TOP_RIGHT
            isLeft && !isTop -> DockCorner.BOTTOM_LEFT
            else -> DockCorner.BOTTOM_RIGHT
        }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        cancelAutoCollapse()
        handler.removeCallbacks(holdConfirmRunnable)
        orbVisualAnimator?.cancel()
        orbBadgeSpring.cancel()
        velocityTracker?.recycle()
        velocityTracker = null
        cxSpring.cancel(); cySpring.cancel(); wSpring.cancel(); hSpring.cancel(); rSpring.cancel(); progSpring.cancel()
    }

    private inner class CollapseChevronView(context: Context) : View(context) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = dp(2f)
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            color = colorTextSecondary
        }
        init { isClickable = true; isFocusable = true }
        override fun onDraw(canvas: Canvas) {
            val cx = width / 2f
            val cy = height / 2f
            val r = dp(4.5f)
            canvas.drawLine(cx - r, cy - r * 0.45f, cx, cy + r * 0.55f, p)
            canvas.drawLine(cx, cy + r * 0.55f, cx + r, cy - r * 0.45f, p)
        }
    }

    private inner class BackChevronView(context: Context) : View(context) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = dp(2f)
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            color = colorTextSecondary
        }
        init { isClickable = true; isFocusable = true }
        override fun onDraw(canvas: Canvas) {
            val cx = width / 2f
            val cy = height / 2f
            val r = dp(4.8f)
            canvas.drawLine(cx + r * 0.4f, cy - r, cx - r * 0.6f, cy, p)
            canvas.drawLine(cx - r * 0.6f, cy, cx + r * 0.4f, cy + r, p)
        }
    }

    private inner class MiniProgressBarView(context: Context) : View(context) {
        private var displayed: Float = 0f
        private var hasInitial = false

        var isActive: Boolean = true
            set(value) {
                if (field != value) {
                    field = value
                    invalidate()
                }
            }

        var progress: Int = -1
            set(value) {
                field = value
                if (value in 0..100 && !hasInitial) {
                    displayed = value.toFloat()
                    hasInitial = true
                }
                invalidate()
            }

        var barColor: Int = colorAccent
        private val aPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val tPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val dPaint = Paint(Paint.ANTI_ALIAS_FLAG)

        override fun onDraw(canvas: Canvas) {
            if (progress in 0..100) {
                val diff = progress.toFloat() - displayed
                displayed = if (abs(diff) > 0.05f) displayed + diff * 0.18f else progress.toFloat()
            }
            val drawValue = if (progress in 0..100) displayed else -1f
            NcM3ProgressRenderer.drawLinearWavyProgress(
                canvas = canvas,
                left = 0f,
                right = width.toFloat(),
                cy = height / 2f,
                progress = drawValue,
                thickness = dp(3.5f),
                amplitude = dp(1.8f),
                wavelength = dp(20f),
                gap = dp(3f),
                phase = wavePhase,
                activeColor = barColor,
                trackColor = colorTrack,
                activePaint = aPaint,
                trackPaint = tPaint,
                dotPaint = dPaint
            )
            if (isAttachedToWindow && isActive && mode == IslandMode.EXPANDED_MULTI) {
                postInvalidateOnAnimation()
            }
        }
    }
}
