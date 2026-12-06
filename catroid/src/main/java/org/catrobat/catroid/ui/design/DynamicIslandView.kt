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

    private val density = resources.displayMetrics.density
    private fun dp(v: Float): Float = v * density
    private fun dpInt(v: Float): Int = (v * density).toInt()

    // Colors (без светлых контуров!)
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
    private val badgeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.nc_on_accent)
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 10f, resources.displayMetrics)
        typeface = android.graphics.Typeface.DEFAULT_BOLD
        textAlign = Paint.Align.CENTER
    }

    // 3D Tilt helper (из DownloadManager.tsx)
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

    var insetTopPx = dpInt(12f)
    var insetBottomPx = dpInt(16f)

    private val cxSpring = createSpring(0f, 0.78f, 360f) { v -> curCx = v; syncGeometry() }
    private val cySpring = createSpring(0f, 0.78f, 360f) { v -> curCy = v; syncGeometry() }
    private val wSpring = createSpring(curW, 0.74f, 400f) { v -> curW = v; syncGeometry() }
    private val hSpring = createSpring(curH, 0.74f, 400f) { v -> curH = v; syncGeometry() }
    private val rSpring = createSpring(curR, 0.74f, 400f) { v -> curR = v; syncGeometry() }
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
    private var downRawX = 0f
    private var downRawY = 0f
    private var dragStartCx = 0f
    private var dragStartCy = 0f
    private var isDragging = false
    private var cancelDragFraction = 0f
    private var thresholdCrossed = false
    private var pillRestoreZoneActive = false

    var onCancelAllRequested: (() -> Unit)? = null
    var onCancelTaskRequested: ((String) -> Unit)? = null
    var onDismissToastRequested: (() -> Unit)? = null

    // Inner views hosted inside pillRect
    private val contentHost: FrameLayout
    private val compactRow: LinearLayout
    private val compactTitle: TextView
    private val compactBadge: TextView
    private val compactBadgeBg: GradientDrawable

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

    private val multiExpandedBox: LinearLayout
    private val multiHeaderTitle: TextView
    private val multiListContainer: LinearLayout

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

        // --- 1. COMPACT PILL ROW (идеальное вертикальное выравнивание иконки и текста) ---
        compactRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dpInt(14f), dpInt(10f), dpInt(16f), dpInt(10f))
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
        compactRow.addView(compactIconSpacer)
        compactRow.addView(compactTitle)
        compactRow.addView(compactBadge)

        // --- 2. EXPANDED SINGLE CARD (как Google Play / DownloadManager) ---
        singleExpandedBox = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dpInt(18f), dpInt(16f), dpInt(18f), dpInt(16f))
            visibility = View.GONE
        }
        val singleTop = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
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
                marginStart = dpInt(10f)
            }
        }
        singleTop.addView(singleIconSpacer)
        singleTop.addView(singleTitle)
        singleTop.addView(singleBadge)

        singleSubtitle = TextView(context).apply {
            setTextColor(colorTextSecondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setPadding(0, dpInt(6f), 0, dpInt(4f))
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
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
                val task = snapshot.tasks.firstOrNull()
                val toast = snapshot.activeToast
                when {
                    toast?.onAction != null -> {
                        val act = toast.onAction
                        onDismissToastRequested?.invoke()
                        act.invoke()
                    }
                    task?.onAction != null && task.actionLabel != null -> {
                        val act = task.onAction
                        onCancelTaskRequested?.invoke(task.id)
                        act.invoke()
                    }
                    task?.onCancel != null -> {
                        MotionKit.hapticThreshold(this)
                        onCancelTaskRequested?.invoke(task.id)
                    }
                }
            }
        }
        singleFooterRow.addView(singleHintText)
        singleFooterRow.addView(singleActionBtn)

        singleExpandedBox.addView(singleTop)
        singleExpandedBox.addView(singleSubtitle)
        singleExpandedBox.addView(singleWaveSlot)
        singleExpandedBox.addView(singleFooterRow)

        // --- 3. EXPANDED MULTI-TASK LIST (компактный, как шторка уведомлений со свайпом строк) ---
        multiExpandedBox = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dpInt(14f), dpInt(14f), dpInt(14f), dpInt(12f))
            visibility = View.GONE
        }
        val multiHeader = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dpInt(4f), 0, dpInt(4f), dpInt(10f))
        }
        multiHeaderTitle = TextView(context).apply {
            layoutParams = LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
            setTextColor(colorTextPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        }
        val multiHint = TextView(context).apply {
            text = "Смахните задачу вбок"
            setTextColor(colorTextSecondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
        }
        multiHeader.addView(multiHeaderTitle)
        multiHeader.addView(multiHint)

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

    fun applySnapshot(newSnapshot: IslandSnapshot, preserveDockCorner: DockCorner? = null) {
        if (preserveDockCorner != null) dockCorner = preserveDockCorner

        val prevEmpty = snapshot.tasks.isEmpty() && snapshot.activeToast == null
        val prevTaskCount = snapshot.tasks.size
        val hadToast = snapshot.activeToast != null
        snapshot = newSnapshot

        val isNowEmpty = newSnapshot.tasks.isEmpty() && newSnapshot.activeToast == null
        if (isNowEmpty) {
            cancelAutoCollapse()
            hideAnimated()
            return
        }

        if (newSnapshot.aggregateProgress in 0..100) {
            progSpring.animateToFinalPosition(newSnapshot.aggregateProgress.toFloat())
        } else {
            displayedProgress = 0f
        }

        // Выбираем целевой режим
        val nextMode = when {
            // Тост пришёл поверх кружочка -> морфим на месте в пилюлю (если не раскрыто)
            newSnapshot.activeToast != null && mode == IslandMode.DOCKED_ORB -> IslandMode.COMPACT_PILL
            // Тост исчез, а фоновые задачи ещё идут -> возвращаемся в кружочек, если он был там
            newSnapshot.activeToast == null && hadToast && preExpandMode == IslandMode.DOCKED_ORB && mode == IslandMode.COMPACT_PILL ->
                IslandMode.DOCKED_ORB
            // Если список задач уменьшился с 2+ до 1 в раскрытом виде -> плавно переходим на карточку одной задачи
            mode == IslandMode.EXPANDED_MULTI && newSnapshot.tasks.size == 1 -> IslandMode.EXPANDED_SINGLE
            // Если добавилась вторая задача в раскрытом виде -> переходим в компактный мульти-список
            mode == IslandMode.EXPANDED_SINGLE && newSnapshot.tasks.size > 1 -> IslandMode.EXPANDED_MULTI
            // Свежий старт из скрытого состояния
            prevEmpty || mode == IslandMode.HIDDEN -> IslandMode.COMPACT_PILL
            // Новая задача добавилась поверх кружочка -> кратко показываем пилюлю или остаёмся в кружочке
            mode == IslandMode.DOCKED_ORB && newSnapshot.tasks.size > prevTaskCount -> IslandMode.DOCKED_ORB
            else -> mode
        }

        val enteringFromHidden = mode == IslandMode.HIDDEN || visibility != View.VISIBLE
        if (newSnapshot.activeToast != null && mode == IslandMode.DOCKED_ORB) {
            preExpandMode = IslandMode.DOCKED_ORB
        }

        mode = nextMode
        visibility = View.VISIBLE
        bindViewsForCurrentMode()

        if (width > 0 && height > 0) {
            layoutAndMorphToMode(animate = !enteringFromHidden, enterFromBottom = enteringFromHidden)
        } else {
            post {
                if (mode != IslandMode.HIDDEN) {
                    layoutAndMorphToMode(animate = false, enterFromBottom = enteringFromHidden)
                }
            }
        }

        // Авто-сворачивание пилюли в кружочек через 3.5 сек, если идёт фоновая задача
        if (mode == IslandMode.COMPACT_PILL && newSnapshot.activeToast == null && newSnapshot.tasks.isNotEmpty()) {
            scheduleAutoCollapse()
        } else {
            cancelAutoCollapse()
        }

        invalidate()
    }

    fun getCurrentDockCorner(): DockCorner = dockCorner

    private fun switchMode(newMode: IslandMode, animate: Boolean) {
        if (mode == newMode) return
        if (newMode == IslandMode.EXPANDED_SINGLE || newMode == IslandMode.EXPANDED_MULTI) {
            preExpandMode = if (mode == IslandMode.DOCKED_ORB) IslandMode.DOCKED_ORB else IslandMode.COMPACT_PILL
        }
        mode = newMode
        bindViewsForCurrentMode()
        layoutAndMorphToMode(animate = animate, enterFromBottom = false)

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
            applyAccentToBadge(toast.type, compactBadge, compactBadgeBg)
            return
        }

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
        val toast = snapshot.activeToast
        val task = snapshot.tasks.firstOrNull()

        if (toast != null) {
            singleTitle.text = toast.title
            singleSubtitle.text = toast.subtitle ?: ""
            singleSubtitle.visibility = if (toast.subtitle.isNullOrBlank()) View.GONE else View.VISIBLE
            singleBadge.visibility = View.GONE
            singleWaveSlot.visibility = View.GONE
            if (toast.actionLabel != null && toast.onAction != null) {
                singleFooterRow.visibility = View.VISIBLE
                singleHintText.text = ""
                singleActionBtn.visibility = View.VISIBLE
                singleActionBtn.text = toast.actionLabel
                singleActionBg.setColor(colorAccentContainer)
                singleActionBtn.setTextColor(colorAccent)
            } else {
                singleFooterRow.visibility = View.GONE
            }
            return
        }

        if (task == null) return
        singleTitle.text = task.title
        val sub = task.subtitle?.takeIf { it.isNotBlank() } ?: "Выполняется в фоне"
        singleSubtitle.text = sub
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
            singleHintText.text = "Смахните в угол, чтобы свернуть"
            singleActionBtn.visibility = View.VISIBLE
            singleActionBtn.text = task.cancelLabel
            singleActionBg.setColor(colorDangerContainer)
            singleActionBtn.setTextColor(colorDanger)
        } else {
            singleFooterRow.visibility = View.VISIBLE
            singleHintText.text = "Этап нельзя отменить"
            singleActionBtn.visibility = View.GONE
        }
    }

    private fun bindMultiExpanded() {
        val tasks = snapshot.tasks
        multiHeaderTitle.text = "Активные задачи · ${tasks.size}"
        multiListContainer.removeAllViews()

        tasks.forEachIndexed { idx, task ->
            val row = buildSwipeableTaskRow(task)
            val lp = LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                if (idx < tasks.lastIndex) bottomMargin = dpInt(6f)
            }
            multiListContainer.addView(row, lp)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun buildSwipeableTaskRow(task: IslandTask): View {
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

        if (!task.subtitle.isNullOrBlank()) {
            val subTv = TextView(context).apply {
                text = task.subtitle
                setTextColor(colorTextSecondary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setPadding(0, dpInt(2f), 0, dpInt(6f))
            }
            row.addView(subTv)
        }

        // Компактная полоска прогресса внутри строки
        val miniBar = MiniProgressBarView(context).apply {
            layoutParams = LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dpInt(10f)).apply {
                topMargin = dpInt(4f)
            }
            progress = task.progress
            barColor = when (task.type) {
                IslandType.SUCCESS -> colorSuccess
                IslandType.ERROR -> colorDanger
                else -> colorAccent
            }
        }
        row.addView(miniBar)

        // Свайп вбок для удаления конкретной задачи (как уведомления Android)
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
                        if (!rowSwiping && abs(dx) > touchSlop * 0.7f) {
                            rowSwiping = true
                            v.parent?.requestDisallowInterceptTouchEvent(true)
                        }
                        if (rowSwiping) {
                            v.translationX = dx
                            val ratio = (abs(dx) / max(dp(90f), v.width * 0.38f)).coerceIn(0f, 1f)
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
        return row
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

    private fun computeTargetMetrics(targetMode: IslandMode): FloatArray {
        val screenW = width.coerceAtLeast(resources.displayMetrics.widthPixels)
        val screenH = height.coerceAtLeast(resources.displayMetrics.heightPixels)
        val marginH = dp(16f)
        val safeTop = insetTopPx + dp(12f)
        val safeBottom = screenH - insetBottomPx - dp(16f)

        return when (targetMode) {
            IslandMode.DOCKED_ORB -> {
                val orbSize = dp(52f)
                val cx = if (dockCorner.isLeft) marginH + orbSize / 2f else screenW - marginH - orbSize / 2f
                val cy = if (dockCorner.isTop) safeTop + orbSize / 2f else safeBottom - orbSize / 2f
                floatArrayOf(cx, cy, orbSize, orbSize, orbSize / 2f)
            }
            IslandMode.COMPACT_PILL -> {
                val maxW = (screenW - dpInt(32f)).coerceAtMost(dpInt(360f))
                compactRow.measure(
                    MeasureSpec.makeMeasureSpec(maxW, MeasureSpec.AT_MOST),
                    MeasureSpec.makeMeasureSpec(dpInt(100f), MeasureSpec.AT_MOST)
                )
                val w = max(dp(168f), compactRow.measuredWidth.toFloat())
                val h = max(dp(46f), compactRow.measuredHeight.toFloat())
                // Если это тост поверх верхнего кружочка — показываем на месте сверху, не гоняя через весь экран!
                val showAtTop = snapshot.activeToast != null && preExpandMode == IslandMode.DOCKED_ORB && dockCorner.isTop
                val cx = if (showAtTop) {
                    val cornerCx = if (dockCorner.isLeft) marginH + w / 2f else screenW - marginH - w / 2f
                    cornerCx.coerceIn(marginH + w / 2f, screenW - marginH - w / 2f)
                } else {
                    screenW / 2f
                }
                val cy = if (showAtTop) safeTop + h / 2f else safeBottom - h / 2f
                floatArrayOf(cx, cy, w, h, h / 2f)
            }
            IslandMode.EXPANDED_SINGLE, IslandMode.EXPANDED_MULTI -> {
                val cardW = (screenW - dpInt(32f)).coerceAtMost(dpInt(380f))
                val activeView = if (targetMode == IslandMode.EXPANDED_SINGLE) singleExpandedBox else multiExpandedBox
                val maxCardH = (screenH * 0.48f).toInt().coerceAtMost(dpInt(360f))
                activeView.measure(
                    MeasureSpec.makeMeasureSpec(cardW, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(maxCardH, MeasureSpec.AT_MOST)
                )
                val h = activeView.measuredHeight.toFloat().coerceIn(dp(96f), maxCardH.toFloat())
                val expandFromTop = preExpandMode == IslandMode.DOCKED_ORB && dockCorner.isTop
                val cx = if (screenW > dp(520f) && preExpandMode == IslandMode.DOCKED_ORB) {
                    // На планшете раскрываем ближе к стороне, где был кружочек
                    if (dockCorner.isLeft) marginH + cardW / 2f else screenW - marginH - cardW / 2f
                } else {
                    screenW / 2f
                }
                val cy = if (expandFromTop) safeTop + h / 2f else safeBottom - h / 2f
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
                curCy = tCy + dp(68f)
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
            cxSpring.animateToFinalPosition(tCx)
            cySpring.animateToFinalPosition(tCy)
            wSpring.animateToFinalPosition(tW)
            hSpring.animateToFinalPosition(tH)
            rSpring.animateToFinalPosition(tR)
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
        if (mode != IslandMode.HIDDEN && w > 0 && h > 0) {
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

        // Чистая заливка без серых/светлых контуров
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
        canvas.restoreToCount(save3d)

        // Кружочек / лоадер / волна требуют плавной анимации пока идут задачи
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
            iconStrokePaint.color = colorDanger
            val r = dp(7.5f)
            canvas.drawLine(cx - r, cy - r, cx + r, cy + r, iconStrokePaint)
            canvas.drawLine(cx + r, cy - r, cx - r, cy + r, iconStrokePaint)
            return
        }

        val agg = snapshot.aggregateProgress
        if (agg in 0..100) {
            // Кружочек с процентами + M3 круговой волнистый прогресс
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
            // Неопределённая загрузка — 7-фигурный M3 Loading Indicator
            loaderFillPaint.color = colorAccent
            NcM3ProgressRenderer.drawMorphingLoader(canvas, cx, cy, dp(28f), elapsedMs, loaderFillPaint)
        }

        // Мини-бейдж количества задач, если задач >= 2
        if (snapshot.tasks.size > 1) {
            val bx = pillRect.right - dp(9f)
            val by = pillRect.top + dp(9f)
            canvas.drawCircle(bx, by, dp(8f), badgeBgPaint)
            val bBase = by - (badgeTextPaint.descent() + badgeTextPaint.ascent()) / 2f
            canvas.drawText("${snapshot.tasks.size}", bx, bBase, badgeTextPaint)
        }
    }

    private fun drawCompactPillIcon(canvas: Canvas, elapsedMs: Long) {
        val cx = pillRect.left + dp(14f) + dp(12f)
        val cy = pillRect.centerY() // Строго по вертикальному центру пилюли!

        if (thresholdCrossed && canCancelAny()) {
            drawCrossIcon(canvas, cx, cy, dp(6f), colorDanger)
            return
        }

        val type = snapshot.activeToast?.type ?: snapshot.tasks.lastOrNull()?.type ?: IslandType.INFO
        drawTypeIcon(canvas, cx, cy, dp(22f), type, elapsedMs)
    }

    private fun drawSingleExpandedVisuals(canvas: Canvas, elapsedMs: Long) {
        val type = snapshot.activeToast?.type ?: snapshot.tasks.firstOrNull()?.type ?: IslandType.INFO
        val cx = pillRect.left + dp(18f) + dp(14f)
        val cy = pillRect.top + dp(16f) + dp(14f)
        drawTypeIcon(canvas, cx, cy, dp(26f), type, elapsedMs)

        val task = snapshot.tasks.firstOrNull()
        if (snapshot.activeToast == null && task?.type == IslandType.PROGRESS && singleWaveSlot.visibility == View.VISIBLE) {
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

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (mode == IslandMode.HIDDEN || visibility != View.VISIBLE) return false
        val inside = pillRect.contains(ev.x, ev.y)

        if (!inside && ev.actionMasked == MotionEvent.ACTION_DOWN) {
            if (mode == IslandMode.EXPANDED_SINGLE || mode == IslandMode.EXPANDED_MULTI) {
                switchMode(preExpandMode, animate = true)
                return true
            }
            return false // Пропускаем касания сквозь прозрачный фон к редактору!
        }
        return super.dispatchTouchEvent(ev)
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (mode == IslandMode.EXPANDED_SINGLE || mode == IslandMode.EXPANDED_MULTI) {
            return false // В раскрытом виде не мешаем кнопкам и свайпу отдельных задач
        }
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downRawX = ev.rawX
                downRawY = ev.rawY
                isDragging = false
            }
            MotionEvent.ACTION_MOVE -> {
                if (hypot(ev.rawX - downRawX, ev.rawY - downRawY) > touchSlop) {
                    isDragging = true
                    return true
                }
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
                cancelAutoCollapse()
                downRawX = event.rawX
                downRawY = event.rawY
                dragStartCx = curCx
                dragStartCy = curCy
                isDragging = false
                thresholdCrossed = false
                pillRestoreZoneActive = false
                cancelDragFraction = 0f

                cxSpring.cancel()
                cySpring.cancel()
                velocityTracker?.recycle()
                velocityTracker = VelocityTracker.obtain().apply { addMovement(event) }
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
                if (!isDragging) return true

                if (mode == IslandMode.COMPACT_PILL) {
                    handlePillDrag(dx, dy)
                } else if (mode == IslandMode.DOCKED_ORB) {
                    handleOrbDrag(dx, dy)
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

                val wasDrag = isDragging
                isDragging = false
                tiltRotX = 0f
                tiltRotY = 0f

                if (!wasDrag && event.actionMasked == MotionEvent.ACTION_UP) {
                    handleTapOnPillOrOrb()
                    return true
                }

                if (event.actionMasked == MotionEvent.ACTION_UP && thresholdCrossed && canCancelAny()) {
                    triggerCancelAction()
                    return true
                }

                cancelDragFraction = 0f
                thresholdCrossed = false

                if (mode == IslandMode.COMPACT_PILL) {
                    val dx = event.rawX - downRawX
                    val dy = event.rawY - downRawY
                    // Если пилюлю смахнули в сторону или вверх — сворачиваем в кружочек в этот угол
                    if (snapshot.tasks.isNotEmpty() && (abs(dx) > dp(44f) || dy < -dp(36f) || abs(vx) > dp(650f))) {
                        dockCorner = pickNearestCorner(curCx + vx * 0.14f, curCy + vy * 0.14f)
                        MotionKit.hapticTick(this)
                        switchMode(IslandMode.DOCKED_ORB, animate = true)
                    } else {
                        bindViewsForCurrentMode()
                        layoutAndMorphToMode(animate = true, enterFromBottom = false)
                    }
                } else if (mode == IslandMode.DOCKED_ORB) {
                    if (pillRestoreZoneActive) {
                        pillRestoreZoneActive = false
                        MotionKit.hapticThreshold(this)
                        switchMode(IslandMode.COMPACT_PILL, animate = true)
                    } else {
                        dockCorner = pickNearestCorner(curCx + vx * 0.14f, curCy + vy * 0.14f)
                        layoutAndMorphToMode(animate = true, enterFromBottom = false)
                    }
                }
                return true
            }
        }
        return false
    }

    private fun handlePillDrag(dx: Float, dy: Float) {
        // Пилюлю удаляем ТОЛЬКО если тянуть вниз!
        val isDownwardCancel = dy > dp(14f) && dy > abs(dx) * 1.15f
        if (isDownwardCancel && canCancelAny()) {
            val resistY = (tanh((dy / dp(72f)).toDouble()) * dp(44f)).toFloat()
            curCx = dragStartCx + dx * 0.25f
            curCy = dragStartCy + resistY
            tiltRotX = -(tanh((dy / dp(85f)).toDouble()) * 16.0).toFloat()
            tiltRotY = (tanh((dx / dp(110f)).toDouble()) * 10.0).toFloat()

            val ratio = ((dy - dp(14f)) / dp(46f)).coerceIn(0f, 1f)
            cancelDragFraction = ratio
            updateThresholdState(ratio >= 1f)
            syncGeometry()
        } else {
            cancelDragFraction = 0f
            updateThresholdState(false)
            curCx = dragStartCx + dx
            curCy = dragStartCy + dy * 0.7f
            tiltRotY = (tanh((dx / dp(110f)).toDouble()) * 15.0).toFloat()
            tiltRotX = -(tanh((dy / dp(110f)).toDouble()) * 12.0).toFloat()
            syncGeometry()
        }
    }

    private fun handleOrbDrag(dx: Float, dy: Float) {
        // Проверка «дотяжки в свой угол» (например, в левом нижнем — влево И вниз)
        val outX = if (dockCorner.isLeft) -dx else dx
        val outY = if (dockCorner.isTop) -dy else dy
        val pushingIntoCorner = outX > dp(8f) && outY > dp(8f)

        if (pushingIntoCorner && canCancelAny()) {
            pillRestoreZoneActive = false
            val pushDist = hypot(outX, outY)
            val resistX = (tanh((outX / dp(56f)).toDouble()) * dp(18f)).toFloat() * (if (dockCorner.isLeft) -1f else 1f)
            val resistY = (tanh((outY / dp(56f)).toDouble()) * dp(18f)).toFloat() * (if (dockCorner.isTop) -1f else 1f)
            curCx = dragStartCx + resistX
            curCy = dragStartCy + resistY

            val ratio = (pushDist / dp(36f)).coerceIn(0f, 1f)
            cancelDragFraction = ratio
            updateThresholdState(ratio >= 1f)
            syncGeometry()
        } else {
            cancelDragFraction = 0f
            updateThresholdState(false)
            curCx = (dragStartCx + dx).coerceIn(dp(26f), width - dp(26f))
            curCy = (dragStartCy + dy).coerceIn(insetTopPx + dp(26f), height - insetBottomPx - dp(26f))

            // Проверка попадания в нижнюю центральную зону (превращение кружочка обратно в пилюлю)
            val inBottomBand = curCy > height - insetBottomPx - dp(120f)
            val inCenterBand = abs(curCx - width / 2f) < width * 0.26f
            val inZone = inBottomBand && inCenterBand
            if (inZone != pillRestoreZoneActive) {
                pillRestoreZoneActive = inZone
                MotionKit.hapticTick(this)
                wSpring.animateToFinalPosition(if (inZone) dp(116f) else dp(52f))
            }
            syncGeometry()
        }
    }

    private fun updateThresholdState(crossed: Boolean) {
        if (crossed != thresholdCrossed) {
            thresholdCrossed = crossed
            if (crossed) MotionKit.hapticThreshold(this) else MotionKit.hapticTick(this)
            if (mode == IslandMode.COMPACT_PILL) bindCompactPill()
        }
    }

    private fun handleTapOnPillOrOrb() {
        val toast = snapshot.activeToast
        if (toast != null) {
            if (!toast.subtitle.isNullOrBlank() || toast.onAction != null) {
                switchMode(IslandMode.EXPANDED_SINGLE, animate = true)
            }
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

    private inner class MiniProgressBarView(context: Context) : View(context) {
        var progress: Int = -1
            set(value) {
                field = value
                invalidate()
            }
        var barColor: Int = colorAccent
        private val aPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val tPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val dPaint = Paint(Paint.ANTI_ALIAS_FLAG)

        override fun onDraw(canvas: Canvas) {
            NcM3ProgressRenderer.drawLinearWavyProgress(
                canvas = canvas,
                left = 0f,
                right = width.toFloat(),
                cy = height / 2f,
                progress = progress.toFloat(),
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
            if (progress < 0) postInvalidateOnAnimation()
        }
    }
}
