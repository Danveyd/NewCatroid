package org.catrobat.catroid.ui.design

import android.animation.ArgbEvaluator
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
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign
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
        val root: View,
        val titleTv: TextView,
        val subtitleTv: TextView,
        val pctTv: TextView,
        val barView: MiniProgressBarView
    )

    private val density = resources.displayMetrics.density
    private fun dp(v: Float): Float = v * density
    private fun dpInt(v: Float): Int = (v * density).toInt()

    // Colors
    private val colorBgDefault = ContextCompat.getColor(context, R.color.nc_island_bg)
    private val colorBgRow = ContextCompat.getColor(context, R.color.nc_surface_elevated)
    private val colorBgCancel = ContextCompat.getColor(context, R.color.nc_danger_container)
    private val colorAccent = ContextCompat.getColor(context, R.color.nc_accent)
    private val colorAccentContainer = ContextCompat.getColor(context, R.color.nc_accent_container)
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
        color = ContextCompat.getColor(context, R.color.nc_on_accent)
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 10f, resources.displayMetrics)
        typeface = android.graphics.Typeface.DEFAULT_BOLD
        textAlign = Paint.Align.CENTER
    }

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

    private var insetTopPx = 0
    private var insetBottomPx = 0

    private val cxSpring = createSpring(0f, 0.78f, 360f) { v -> curCx = v; syncGeometry() }
    private val cySpring = createSpring(0f, 0.78f, 360f) { v -> curCy = v; syncGeometry() }
    private val wSpring = createSpring(curW, 0.76f, 400f) { v -> curW = v; syncGeometry() }
    private val hSpring = createSpring(curH, 0.76f, 400f) { v -> curH = v; syncGeometry() }
    private val rSpring = createSpring(curR, 0.76f, 400f) { v -> curR = v; syncGeometry() }
    private val progSpring = createSpring(0f, SpringForce.DAMPING_RATIO_NO_BOUNCY, SpringForce.STIFFNESS_LOW) { v ->
        displayedProgress = v
        invalidate()
    }

    // State
    private var snapshot = IslandSnapshot(emptyList(), null, -1)
    private var mode = IslandMode.HIDDEN
    private var dockCorner = DockCorner.BOTTOM_RIGHT
    private var preExpandMode = IslandMode.COMPACT_PILL
    private var hasLaidOutOnce = false
    private var toastAnchor = ToastAnchor.BOTTOM_CENTER
    private fun isTablet(): Boolean = resources.configuration.smallestScreenWidthDp >= 600

    // Auto-collapse timer (3.5s)
    private val handler = Handler(Looper.getMainLooper())
    private val autoCollapseRunnable = Runnable {
        if (mode == IslandMode.COMPACT_PILL && snapshot.activeToast == null && snapshot.tasks.isNotEmpty() && !isDragging) {
            switchMode(IslandMode.DOCKED_ORB, animate = true)
        }
    }

    // Gesture state
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var velocityTracker: VelocityTracker? = null
    private var gestureInitialized = false
    private var downRawX = 0f
    private var downRawY = 0f
    private var dragStartCx = 0f
    private var dragStartCy = 0f
    private var isDragging = false
    private var collapsingOutsideTouch = false
    private var dragIntent = DragIntent.NONE
    private var cancelDragFraction = 0f
    private var thresholdCrossed = false
    private var pillRestoreZoneActive = false

    var onCancelAllRequested: (() -> Unit)? = null
    var onCancelTaskRequested: ((String) -> Unit)? = null
    var onDismissToastRequested: (() -> Unit)? = null

    private var insetLeftPx = 0
    private var insetRightPx = 0
    var onUiStateChanged: ((IslandMode, DockCorner) -> Unit)? = null


    // Inner views
    private val contentHost: FrameLayout

    // Compact pill views
    private val compactRow: LinearLayout
    private val compactTitle: TextView
    private val compactBadge: TextView
    private val compactBadgeBg: GradientDrawable
    private val compactActionBtn: TextView
    private val compactActionBg: GradientDrawable

    // Single expanded card views
    private val singleExpandedBox: LinearLayout
    private val singleTitle: TextView
    private val singleBadge: TextView
    private val singleBadgeBg: GradientDrawable
    private val singleSubtitle: TextView
    private val singleWaveSlot: View
    private val singleFooterRow: LinearLayout
    private val singleHintText: TextView
    private val singleActionBtn: TextView
    private val singleActionBg: GradientDrawable

    // Multi expanded list views
    private val multiExpandedBox: LinearLayout
    private val multiHeaderTitle: TextView
    private val multiListContainer: LinearLayout
    private val multiRows = LinkedHashMap<String, MultiRowHolder>()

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
            setOnClickListener { collapseFromExpanded() }
        }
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
            isClickable = true
            setOnClickListener { collapseFromExpanded() }
        }
        singleWaveSlot = View(context).apply {
            layoutParams = LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dpInt(26f))
        }
        singleFooterRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dpInt(8f), 0, 0)
        }
        singleHintText = TextView(context).apply {
            layoutParams = LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
            setTextColor(colorTextSecondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        singleActionBg = GradientDrawable().apply {
            cornerRadius = dp(100f)
            setColor(colorDangerContainer)
        }
        singleActionBtn = TextView(context).apply {
            background = singleActionBg
            setTextColor(colorDanger)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(dpInt(16f), dpInt(8f), dpInt(16f), dpInt(8f))
            isClickable = true
            isFocusable = true
            applySpringTouch(0.94f)
            setOnClickListener {
                val task = snapshot.tasks.firstOrNull() ?: return@setOnClickListener
                if (task.onAction != null && task.actionLabel != null) {
                    val act = task.onAction
                    onCancelTaskRequested?.invoke(task.id)
                    act.invoke()
                } else if (task.onCancel != null) {
                    MotionKit.hapticThreshold(this)
                    onCancelTaskRequested?.invoke(task.id)
                }
            }
        }
        singleFooterRow.addView(singleHintText)
        singleFooterRow.addView(singleActionBtn)

        singleExpandedBox.addView(singleTop)
        singleExpandedBox.addView(singleSubtitle)
        singleExpandedBox.addView(singleWaveSlot)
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
        multiHeaderTitle = TextView(context).apply {
            layoutParams = LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
            setTextColor(colorTextPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        }
        val multiCollapseBtn = CollapseChevronView(context).apply {
            layoutParams = LinearLayout.LayoutParams(dpInt(28f), dpInt(28f))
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

        contentHost.addView(compactRow, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        contentHost.addView(singleExpandedBox, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        contentHost.addView(multiExpandedBox, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        addView(contentHost, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.START))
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

    private fun safeLeftX(): Float = insetLeftPx + dp(20f)
    private fun safeRightX(): Float = (if (width > 0) width else resources.displayMetrics.widthPixels) - insetRightPx - dp(20f)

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
        mode = if (persistedMode == IslandMode.HIDDEN) IslandMode.COMPACT_PILL else persistedMode
        if (mode == IslandMode.EXPANDED_SINGLE && newSnapshot.tasks.size > 1) mode = IslandMode.EXPANDED_MULTI
        if (mode == IslandMode.EXPANDED_MULTI && newSnapshot.tasks.size <= 1) {
            mode = if (newSnapshot.tasks.size == 1) IslandMode.EXPANDED_SINGLE else IslandMode.COMPACT_PILL
        }
        visibility = View.VISIBLE
        bindViewsForCurrentMode()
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
            hideAnimated()
            onUiStateChanged?.invoke(IslandMode.HIDDEN, dockCorner)
            return
        }

        if (newSnapshot.aggregateProgress in 0..100) {
            progSpring.animateToFinalPosition(newSnapshot.aggregateProgress.toFloat())
        } else {
            displayedProgress = 0f
        }

        if (isDragging) {
            bindViewsForCurrentMode()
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

        val nextMode = when {
            newSnapshot.activeToast != null && mode == IslandMode.DOCKED_ORB -> {
                preExpandMode = IslandMode.DOCKED_ORB
                IslandMode.COMPACT_PILL
            }
            newSnapshot.activeToast != null && (mode == IslandMode.EXPANDED_SINGLE || mode == IslandMode.EXPANDED_MULTI) -> {
                IslandMode.COMPACT_PILL
            }
            newSnapshot.activeToast == null && hadToast && preExpandMode == IslandMode.DOCKED_ORB && mode == IslandMode.COMPACT_PILL -> {
                IslandMode.DOCKED_ORB
            }
            mode == IslandMode.EXPANDED_MULTI && newSnapshot.tasks.size == 1 -> IslandMode.EXPANDED_SINGLE
            mode == IslandMode.EXPANDED_SINGLE && newSnapshot.tasks.size > 1 -> IslandMode.EXPANDED_MULTI
            prevEmpty || mode == IslandMode.HIDDEN -> IslandMode.COMPACT_PILL
            else -> mode
        }

        val enteringFromHidden = prevMode == IslandMode.HIDDEN || visibility != View.VISIBLE
        mode = nextMode
        visibility = View.VISIBLE
        bindViewsForCurrentMode()
        onUiStateChanged?.invoke(mode, dockCorner)

        val modeChanged = prevMode != nextMode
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

    private fun collapseFromExpanded() {
        if (mode != IslandMode.EXPANDED_SINGLE && mode != IslandMode.EXPANDED_MULTI) return
        MotionKit.hapticTick(this)
        val target = if (preExpandMode == IslandMode.DOCKED_ORB) IslandMode.DOCKED_ORB else IslandMode.COMPACT_PILL
        switchMode(target, animate = true)
    }

    private fun switchMode(newMode: IslandMode, animate: Boolean) {
        if (mode == newMode) return
        if (newMode == IslandMode.EXPANDED_SINGLE || newMode == IslandMode.EXPANDED_MULTI) {
            if (mode == IslandMode.DOCKED_ORB || mode == IslandMode.COMPACT_PILL) {
                preExpandMode = mode
            }
        }
        mode = newMode
        bindViewsForCurrentMode()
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

    private fun bindViewsForCurrentMode() {
        when (mode) {
            IslandMode.DOCKED_ORB -> {
                compactRow.visibility = View.GONE
                singleExpandedBox.visibility = View.GONE
                multiExpandedBox.visibility = View.GONE
            }
            IslandMode.COMPACT_PILL -> {
                compactRow.visibility = View.VISIBLE
                singleExpandedBox.visibility = View.GONE
                multiExpandedBox.visibility = View.GONE
                bindCompactPill()
            }
            IslandMode.EXPANDED_SINGLE -> {
                compactRow.visibility = View.GONE
                singleExpandedBox.visibility = View.VISIBLE
                multiExpandedBox.visibility = View.GONE
                bindSingleExpanded()
            }
            IslandMode.EXPANDED_MULTI -> {
                compactRow.visibility = View.GONE
                singleExpandedBox.visibility = View.GONE
                multiExpandedBox.visibility = View.VISIBLE
                bindMultiExpanded()
            }
            IslandMode.HIDDEN -> Unit
        }
    }

    private fun bindCompactPill() {
        val toast = snapshot.activeToast
        if (toast != null) {
            compactTitle.text = if (thresholdCrossed) "Отпустить для скрытия" else toast.title
            compactBadge.visibility = View.GONE
            if (toast.actionLabel != null && toast.onAction != null && !thresholdCrossed) {
                compactActionBtn.visibility = View.VISIBLE
                compactActionBtn.text = toast.actionLabel
            } else {
                compactActionBtn.visibility = View.GONE
            }
            return
        }

        compactActionBtn.visibility = View.GONE
        val tasks = snapshot.tasks
        val primary = tasks.lastOrNull() ?: return
        compactTitle.text = when {
            thresholdCrossed && canCancelAny() -> "Отпустить для отмены"
            tasks.size > 1 -> "${tasks.size} задачи · ${primary.title}"
            else -> primary.title
        }

        val agg = snapshot.aggregateProgress
        if (agg in 0..100) {
            compactBadge.visibility = View.VISIBLE
            compactBadge.text = "$agg%"
            applyAccentToBadge(primary.type, compactBadge, compactBadgeBg)
        } else if (tasks.size > 1) {
            compactBadge.visibility = View.VISIBLE
            compactBadge.text = "${tasks.size}"
            applyAccentToBadge(IslandType.PROGRESS, compactBadge, compactBadgeBg)
        } else {
            compactBadge.visibility = View.GONE
        }
    }

    private fun bindSingleExpanded() {
        val task = snapshot.tasks.firstOrNull() ?: return
        singleTitle.text = task.title
        singleSubtitle.text = task.subtitle?.takeIf { it.isNotBlank() } ?: "Выполняется в фоне"
        singleSubtitle.visibility = View.VISIBLE

        if (task.type == IslandType.PROGRESS) {
            singleWaveSlot.visibility = View.VISIBLE
            singleBadge.visibility = View.VISIBLE
            singleBadge.text = if (task.progress in 0..100) "${task.progress}%" else "Загрузка"
            applyAccentToBadge(task.type, singleBadge, singleBadgeBg)
        } else {
            singleWaveSlot.visibility = View.GONE
            singleBadge.visibility = View.GONE
        }

        if (task.actionLabel != null && task.onAction != null) {
            singleFooterRow.visibility = View.VISIBLE
            singleHintText.text = "Готово"
            singleActionBtn.visibility = View.VISIBLE
            singleActionBtn.text = task.actionLabel
            singleActionBg.setColor(colorAccentContainer)
            singleActionBtn.setTextColor(colorAccent)
        } else if (task.onCancel != null || task.cancellable) {
            singleFooterRow.visibility = View.VISIBLE
            singleHintText.text = "Нажмите на шапку, чтобы свернуть"
            singleActionBtn.visibility = View.VISIBLE
            singleActionBtn.text = task.cancelLabel
            singleActionBg.setColor(colorDangerContainer)
            singleActionBtn.setTextColor(colorDanger)
        } else {
            singleFooterRow.visibility = View.VISIBLE
            singleHintText.text = "Нажмите на шапку, чтобы свернуть"
            singleActionBtn.visibility = View.GONE
        }
    }

    private fun bindMultiExpanded() {
        val tasks = snapshot.tasks
        multiHeaderTitle.text = "Задачи · ${tasks.size} (свайп для отмены)"

        // Обновляем строки на месте, если список ID не изменился (чтобы не срывать свайп!)
        val newIds = tasks.map { it.id }
        val sameOrder = multiRows.size == newIds.size && multiRows.keys.toList() == newIds
        if (sameOrder) {
            tasks.forEach { task ->
                val h = multiRows[task.id] ?: return@forEach
                h.titleTv.text = task.title
                h.pctTv.text = if (task.progress in 0..100) "${task.progress}%" else "···"
                h.subtitleTv.text = task.subtitle ?: ""
                h.subtitleTv.visibility = if (task.subtitle.isNullOrBlank()) View.GONE else View.VISIBLE
                h.barView.progress = task.progress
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
        val rowBg = GradientDrawable().apply {
            cornerRadius = dp(16f)
            setColor(colorBgRow)
        }

        val row = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = rowBg
            setPadding(dpInt(14f), dpInt(10f), dpInt(14f), dpInt(10f))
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

        val pctTv = TextView(context).apply {
            text = if (task.progress in 0..100) "${task.progress}%" else "···"
            setTextColor(colorAccent)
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
            isActive = task.type == IslandType.PROGRESS
            layoutParams = LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dpInt(10f)).apply {
                topMargin = dpInt(3f)
            }
            progress = task.progress
            barColor = when (task.type) {
                IslandType.SUCCESS -> colorSuccess
                IslandType.ERROR -> colorDanger
                else -> colorAccent
            }
        }
        row.addView(miniBar)

        if (task.cancellable || task.onCancel != null) {
            var startX = 0f
            var rowSwiping = false
            var crossed = false
            row.setOnTouchListener { v, ev ->
                when (ev.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        startX = ev.rawX
                        rowSwiping = false
                        crossed = false
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = ev.rawX - startX
                        if (!rowSwiping && abs(dx) > touchSlop * 0.6f) {
                            rowSwiping = true
                            v.parent?.requestDisallowInterceptTouchEvent(true)
                        }
                        if (rowSwiping) {
                            v.translationX = dx
                            val ratio = (abs(dx) / max(dp(84f), v.width * 0.36f)).coerceIn(0f, 1f)
                            v.alpha = 1f - ratio * 0.45f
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
                        if (ev.actionMasked == MotionEvent.ACTION_UP && crossed) {
                            val dir = sign(v.translationX).takeIf { it != 0f } ?: 1f
                            v.animate()
                                .translationX(dir * (v.width + dp(40f)))
                                .alpha(0f)
                                .setDuration(180L)
                                .withEndAction { onCancelTaskRequested?.invoke(task.id) }
                                .start()
                        } else {
                            rowBg.setColor(colorBgRow)
                            v.animate().translationX(0f).alpha(1f).setDuration(220L).start()
                        }
                        true
                    }
                    else -> false
                }
            }
        }
        return MultiRowHolder(row, titleTv, subTv, pctTv, miniBar)
    }

    private fun applyAccentToBadge(type: IslandType, tv: TextView, bg: GradientDrawable) {
        val fg = when (type) {
            IslandType.SUCCESS -> colorSuccess
            IslandType.ERROR -> colorDanger
            else -> colorAccent
        }
        tv.setTextColor(fg)
        bg.setColor(
            when (type) {
                IslandType.ERROR -> colorDangerContainer
                IslandType.SUCCESS -> Color.argb(44, Color.red(colorSuccess), Color.green(colorSuccess), Color.blue(colorSuccess))
                else -> colorAccentContainer
            }
        )
    }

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
                val w = max(dp(160f), compactRow.measuredWidth.toFloat())
                val h = max(dp(46f), compactRow.measuredHeight.toFloat())

                if (snapshot.activeToast != null) {
                    val cx = when (toastAnchor) {
                        ToastAnchor.BOTTOM_LEFT -> leftX + w / 2f
                        ToastAnchor.NEAR_ORB -> {
                            val cornerCx = if (dockCorner.isLeft) leftX + w / 2f else rightX - w / 2f
                            cornerCx.coerceIn(leftX + w / 2f, rightX - w / 2f)
                        }
                        ToastAnchor.BOTTOM_CENTER -> centerX
                    }
                    val cy = if (toastAnchor == ToastAnchor.NEAR_ORB && dockCorner.isTop) {
                        topY + h / 2f
                    } else {
                        bottomY - h / 2f
                    }
                    floatArrayOf(cx, cy, w, h, h / 2f)
                } else {
                    floatArrayOf(centerX, bottomY - h / 2f, w, h, h / 2f)
                }
            }
            IslandMode.EXPANDED_SINGLE, IslandMode.EXPANDED_MULTI -> {
                val cardW = availW.toInt().coerceAtMost(dpInt(380f))
                val activeView = if (targetMode == IslandMode.EXPANDED_SINGLE) singleExpandedBox else multiExpandedBox
                val maxCardH = ((bottomY - topY) * 0.55f).toInt().coerceIn(dpInt(140f), dpInt(360f))
                activeView.measure(
                    MeasureSpec.makeMeasureSpec(cardW, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(maxCardH, MeasureSpec.AT_MOST)
                )
                val h = activeView.measuredHeight.toFloat().coerceIn(dp(96f), maxCardH.toFloat())
                val expandFromTop = preExpandMode == IslandMode.DOCKED_ORB && dockCorner.isTop
                val cx = if (availW > dp(540f) && preExpandMode == IslandMode.DOCKED_ORB) {
                    if (dockCorner.isLeft) leftX + cardW / 2f else rightX - cardW / 2f
                } else {
                    centerX
                }
                val cy = if (expandFromTop) topY + h / 2f else bottomY - h / 2f
                floatArrayOf(cx, cy, cardW.toFloat(), h, dp(26f))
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
                curCy = tCy + dp(60f)
                alpha = 0f
                cySpring.setStartValue(curCy)
                cySpring.animateToFinalPosition(tCy)
                animate().alpha(1f).setDuration(180L).start()
            } else {
                curCy = tCy
                cySpring.setStartValue(tCy)
                alpha = 1f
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
        contentHost.translationY = pillRect.top
        invalidateOutline()
        invalidate()
    }

    private fun hideAnimated() {
        if (mode == IslandMode.HIDDEN) return
        mode = IslandMode.HIDDEN
        preExpandMode = IslandMode.COMPACT_PILL
        isDragging = false
        gestureInitialized = false
        dragIntent = DragIntent.NONE
        cancelDragFraction = 0f
        thresholdCrossed = false
        tiltRotX = 0f
        tiltRotY = 0f

        animate()
            .alpha(0f)
            .setDuration(180L)
            .withEndAction {
                if (mode == IslandMode.HIDDEN) {
                    visibility = View.GONE
                    alpha = 1f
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

        bgPaint.color = argbEvaluator.evaluate(cancelDragFraction, colorBgDefault, colorBgCancel) as Int
        canvas.drawRoundRect(pillRect, curR, curR, bgPaint)

        clipPath.reset()
        clipPath.addRoundRect(pillRect, curR, curR, Path.Direction.CW)

        val saveClip = canvas.save()
        canvas.clipPath(clipPath)

        super.dispatchDraw(canvas)

        val elapsedMs = SystemClock.uptimeMillis() - startClockMs
        when (mode) {
            IslandMode.DOCKED_ORB -> drawOrbVisuals(canvas, elapsedMs)
            IslandMode.COMPACT_PILL -> drawCompactPillIcon(canvas, elapsedMs)
            IslandMode.EXPANDED_SINGLE -> drawSingleExpandedVisuals(canvas, elapsedMs)
            else -> Unit
        }

        canvas.restoreToCount(saveClip)

        if (mode == IslandMode.DOCKED_ORB && snapshot.tasks.size > 1 && !thresholdCrossed) {
            val r = dp(9.5f)
            val bx = pillRect.right - dp(3f)
            val by = pillRect.top + dp(3f)
            canvas.drawCircle(bx, by, r, badgeBgPaint)
            canvas.drawCircle(bx, by, r, badgeRingPaint)
            val bBase = by - (badgeTextPaint.descent() + badgeTextPaint.ascent()) / 2f
            canvas.drawText("${snapshot.tasks.size}", bx, bBase, badgeTextPaint)
        }

        canvas.restoreToCount(save3d)

        val hasProgress = snapshot.tasks.any { it.type == IslandType.PROGRESS }
        if (hasProgress && mode != IslandMode.HIDDEN) {
            wavePhase = (wavePhase + 0.14f) % (2f * PI.toFloat() * 100f)
            postInvalidateOnAnimation()
        }
    }

    private fun drawOrbVisuals(canvas: Canvas, elapsedMs: Long) {
        val cx = pillRect.centerX()
        val cy = pillRect.centerY()

        if (thresholdCrossed && canCancelAny()) {
            drawCrossIcon(canvas, cx, cy, dp(7.5f), colorDanger)
            return
        }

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
                activeColor = colorAccent,
                trackColor = colorTrack,
                activePaint = progressActivePaint,
                trackPaint = progressTrackPaint
            )
            val label = "${displayedProgress.toInt()}%"
            val baseline = cy - (orbTextPaint.descent() + orbTextPaint.ascent()) / 2f
            canvas.drawText(label, cx, baseline, orbTextPaint)
        } else {
            loaderFillPaint.color = colorAccent
            NcM3ProgressRenderer.drawMorphingLoader(canvas, cx, cy, dp(28f), elapsedMs, loaderFillPaint)
        }
    }

    private fun drawCompactPillIcon(canvas: Canvas, elapsedMs: Long) {
        val cx = pillRect.left + dp(14f) + dp(12f)
        val cy = pillRect.centerY()

        if (thresholdCrossed && canCancelAny()) {
            drawCrossIcon(canvas, cx, cy, dp(6f), colorDanger)
            return
        }

        val type = snapshot.activeToast?.type ?: snapshot.tasks.lastOrNull()?.type ?: IslandType.INFO
        drawTypeIcon(canvas, cx, cy, dp(22f), type, elapsedMs)
    }

    private fun drawSingleExpandedVisuals(canvas: Canvas, elapsedMs: Long) {
        val task = snapshot.tasks.firstOrNull() ?: return
        val cx = pillRect.left + dp(18f) + dp(14f)
        val cy = pillRect.top + dp(16f) + dp(14f)
        drawTypeIcon(canvas, cx, cy, dp(26f), task.type, elapsedMs)

        if (task.type == IslandType.PROGRESS && singleWaveSlot.visibility == View.VISIBLE) {
            val barLeft = pillRect.left + dp(18f)
            val barRight = pillRect.right - dp(18f)
            val barCy = pillRect.top + singleExpandedBox.top + singleWaveSlot.top + singleWaveSlot.height / 2f
            val progressVal = if (task.progress in 0..100) displayedProgress else -1f

            NcM3ProgressRenderer.drawLinearWavyProgress(
                canvas = canvas,
                left = barLeft,
                right = barRight,
                cy = barCy,
                progress = progressVal,
                thickness = dp(4.5f),
                amplitude = dp(2.8f),
                wavelength = dp(24f),
                gap = dp(4f),
                phase = wavePhase,
                activeColor = colorAccent,
                trackColor = colorTrack,
                activePaint = progressActivePaint,
                trackPaint = progressTrackPaint,
                dotPaint = progressDotPaint
            )
        }
    }

    private fun drawTypeIcon(canvas: Canvas, cx: Float, cy: Float, size: Float, type: IslandType, elapsedMs: Long) {
        when (type) {
            IslandType.PROGRESS -> {
                loaderFillPaint.color = colorAccent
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
                iconStrokePaint.color = colorAccent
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
        downRawX = ev.rawX
        downRawY = ev.rawY
        dragStartCx = curCx
        dragStartCy = curCy
        isDragging = false
        dragIntent = DragIntent.NONE
        thresholdCrossed = false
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
            if (mode == IslandMode.EXPANDED_SINGLE || mode == IslandMode.EXPANDED_MULTI) {
                collapsingOutsideTouch = true
                collapseFromExpanded()
                return true
            }
            return false
        }
        return super.dispatchTouchEvent(ev)
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (mode == IslandMode.EXPANDED_SINGLE || mode == IslandMode.EXPANDED_MULTI) {
            return false
        }
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (pillRect.contains(ev.x, ev.y)) {
                    beginGestureIfNeeded(ev)
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (gestureInitialized && hypot(ev.rawX - downRawX, ev.rawY - downRawY) > touchSlop) {
                    isDragging = true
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
        if (mode == IslandMode.EXPANDED_SINGLE || mode == IslandMode.EXPANDED_MULTI) {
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
                velocityTracker?.addMovement(event)
                velocityTracker?.computeCurrentVelocity(1000)
                val vx = velocityTracker?.xVelocity ?: 0f
                val vy = velocityTracker?.yVelocity ?: 0f
                velocityTracker?.recycle()
                velocityTracker = null

                val wasDrag = isDragging
                val finishedIntent = dragIntent
                isDragging = false
                gestureInitialized = false
                dragIntent = DragIntent.NONE
                tiltRotX = 0f
                tiltRotY = 0f

                if (!wasDrag && event.actionMasked == MotionEvent.ACTION_UP) {
                    handleTapOnPillOrOrb()
                    return true
                }

                val isUp = event.actionMasked == MotionEvent.ACTION_UP
                if (isUp && thresholdCrossed && canCancelAny()) {
                    triggerCancelAction()
                    return true
                }

                cancelDragFraction = 0f
                thresholdCrossed = false

                when (finishedIntent) {
                    DragIntent.TOAST_DISMISS -> {
                        val dx = event.rawX - downRawX
                        val dy = event.rawY - downRawY
                        if (isUp && (abs(dx) > dp(60f) || dy > dp(44f) || hypot(vx, vy) > dp(700f))) {
                            onDismissToastRequested?.invoke()
                        } else {
                            bindViewsForCurrentMode()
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
                            bindViewsForCurrentMode()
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
                        bindViewsForCurrentMode()
                        layoutAndMorphToMode(animate = true, enterFromBottom = false)
                    }
                }
                return true
            }
        }
        return false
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
            // Тянем наружу к своему углу/краю (а не внутрь экрана)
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

        val ratio = (pushDist / dp(44f)).coerceIn(0f, 1f)
        cancelDragFraction = ratio
        updateThresholdState(ratio >= 1f)
        syncGeometry()
    }

    private fun handlePillCancelDown(dx: Float, dy: Float) {
        val clampedDown = max(0f, dy)
        val resistY = (tanh((clampedDown / dp(72f)).toDouble()) * dp(44f)).toFloat()
        curCx = dragStartCx + dx * 0.22f
        curCy = dragStartCy + resistY
        tiltRotX = -(tanh((clampedDown / dp(85f)).toDouble()) * 14.0).toFloat()
        tiltRotY = (tanh((dx / dp(110f)).toDouble()) * 8.0).toFloat()

        val ratio = (clampedDown / dp(56f)).coerceIn(0f, 1f)
        cancelDragFraction = ratio
        updateThresholdState(ratio >= 1f)
        syncGeometry()
    }

    private fun handlePillToOrb(dx: Float, dy: Float) {
        curCx = (dragStartCx + dx).coerceIn(dp(36f), width - dp(36f))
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

    private fun handleOrbMove(dx: Float, dy: Float) {
        curCx = (dragStartCx + dx).coerceIn(dp(36f), width - dp(36f))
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
        if (crossed != thresholdCrossed) {
            thresholdCrossed = crossed
            if (crossed) MotionKit.hapticThreshold(this) else MotionKit.hapticTick(this)
            if (mode == IslandMode.COMPACT_PILL) bindCompactPill()
        }
    }

    private fun handleTapOnPillOrOrb() {
        // Тосты НЕ разворачиваем в пустую карточку — тап просто мягко скрывает тост
        if (snapshot.activeToast != null) {
            onDismissToastRequested?.invoke()
            return
        }
        val count = snapshot.tasks.size
        if (count == 1) {
            MotionKit.hapticTick(this)
            switchMode(IslandMode.EXPANDED_SINGLE, animate = true)
        } else if (count > 1) {
            MotionKit.hapticTick(this)
            switchMode(IslandMode.EXPANDED_MULTI, animate = true)
        }
    }

    private fun triggerCancelAction() {
        cancelDragFraction = 0f
        thresholdCrossed = false
        MotionKit.hapticThreshold(this)
        if (snapshot.activeToast != null) {
            onDismissToastRequested?.invoke()
        } else {
            onCancelAllRequested?.invoke()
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

        init {
            isClickable = true
            isFocusable = true
        }

        override fun onDraw(canvas: Canvas) {
            val cx = width / 2f
            val cy = height / 2f
            val r = dp(4.5f)
            canvas.drawLine(cx - r, cy - r * 0.45f, cx, cy + r * 0.55f, p)
            canvas.drawLine(cx, cy + r * 0.55f, cx + r, cy - r * 0.45f, p)
        }
    }

    private inner class MiniProgressBarView(context: Context) : View(context) {
        private var displayedProgress: Float = 0f
        private var hasInitialProgress = false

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
                if (value in 0..100 && !hasInitialProgress) {
                    displayedProgress = value.toFloat()
                    hasInitialProgress = true
                }
                invalidate()
            }

        var barColor: Int = colorAccent
        private val aPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val tPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val dPaint = Paint(Paint.ANTI_ALIAS_FLAG)

        override fun onDraw(canvas: Canvas) {
            if (progress in 0..100) {
                val diff = progress.toFloat() - displayedProgress
                displayedProgress = if (abs(diff) > 0.05f) {
                    displayedProgress + diff * 0.18f
                } else {
                    progress.toFloat()
                }
            }

            val drawValue = if (progress in 0..100) displayedProgress else -1f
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
