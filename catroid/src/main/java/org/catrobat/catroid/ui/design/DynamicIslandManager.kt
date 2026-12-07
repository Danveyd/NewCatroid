package org.catrobat.catroid.ui.design

import android.app.Activity
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.FrameLayout
import androidx.core.view.ViewCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.catrobat.catroid.R
import java.lang.ref.WeakReference

object DynamicIslandManager {

    private const val DEFAULT_TASK_ID = "__default_task__"

    val backgroundScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private val mainHandler = Handler(Looper.getMainLooper())
    private var currentActivityRef: WeakReference<Activity>? = null
    private var activeIslandView: DynamicIslandView? = null

    private val tasks = LinkedHashMap<String, IslandTask>()
    private var completedInBatch = 0
    private var activeToast: IslandToast? = null
    private var toastDismissRunnable: Runnable? = null
    private var savedMode: IslandMode = IslandMode.COMPACT_PILL
    private var savedDockCorner: DockCorner = DockCorner.BOTTOM_RIGHT

    @JvmStatic
    fun attach(activity: Activity) {
        if (activity.isFinishing || activity.isDestroyed) return
        currentActivityRef = WeakReference(activity)

        val decorRoot = activity.window?.decorView as? ViewGroup ?: return
        var host = decorRoot.findViewById<FrameLayout>(R.id.nc_dynamic_island_host)

        if (host == null) {
            host = FrameLayout(activity).apply {
                id = R.id.nc_dynamic_island_host
                clipChildren = false
                clipToPadding = false
                elevation = 24f * resources.displayMetrics.density
            }
            val island = DynamicIslandView(activity).apply {
                onCancelAllRequested = { cancelAllCancellableTasks() }
                onCancelTaskRequested = { id -> cancelTask(id) }
                onDismissToastRequested = { clearToast() }
                onUiStateChanged = { m, corner ->
                    if (m != IslandMode.HIDDEN) savedMode = m
                    savedDockCorner = corner
                }
            }
            host.addView(
                island,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
            )

            ViewCompat.setOnApplyWindowInsetsListener(host) { v, insets ->
                applySystemInsetsToIsland(v, island)
                insets
            }

            decorRoot.addView(
                host,
                ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            )
            ViewCompat.requestApplyInsets(host)
            host.post { applySystemInsetsToIsland(host, island) }
            activeIslandView = island
        } else {
            val island = host.getChildAt(0) as? DynamicIslandView
            activeIslandView = island
            if (island != null) {
                host.bringToFront()
                applySystemInsetsToIsland(host, island)
            }
        }

        activeIslandView?.restorePersistedState(buildSnapshot(), savedMode, savedDockCorner)
    }

    @JvmStatic
    fun detach(activity: Activity) {
        if (currentActivityRef?.get() === activity) {
            activeIslandView?.let {
                savedDockCorner = it.getCurrentDockCorner()
                it.visibility = View.GONE
            }
            currentActivityRef = null
            activeIslandView = null
        }
    }

    private fun applySystemInsetsToIsland(host: View, island: DynamicIslandView) {
        val rootInsets = host.rootWindowInsets ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bars = rootInsets.getInsets(
                WindowInsets.Type.systemBars()
                    or WindowInsets.Type.displayCutout()
                    or WindowInsets.Type.ime()
            )
            island.updateInsets(bars.left, bars.top, bars.right, bars.bottom)
        } else {
            @Suppress("DEPRECATION")
            island.updateInsets(
                rootInsets.systemWindowInsetLeft,
                rootInsets.systemWindowInsetTop,
                rootInsets.systemWindowInsetRight,
                rootInsets.systemWindowInsetBottom
            )
        }
    }

    // ==================== MULTI-TASK API ====================

    @JvmStatic
    fun startTask(task: IslandTask) {
        runOnMain {
            if (tasks.isEmpty()) completedInBatch = 0
            tasks[task.id] = task
            pushSnapshot()
        }
    }

    fun updateTask(id: String, updater: (IslandTask) -> IslandTask) {
        runOnMain {
            val current = tasks[id] ?: return@runOnMain
            tasks[id] = updater(current)
            pushSnapshot()
        }
    }

    @JvmStatic
    @JvmOverloads
    fun startTask(
        id: String,
        title: String,
        subtitle: String? = null,
        progress: Int = -1,
        cancelLabel: String = "Отменить",
        onCancel: (() -> Unit)? = null
    ) {
        runOnMain {
            if (tasks.isEmpty()) completedInBatch = 0
            tasks[id] = IslandTask(
                id = id,
                type = IslandType.PROGRESS,
                title = title,
                subtitle = subtitle,
                progress = progress,
                cancellable = onCancel != null,
                cancelLabel = cancelLabel,
                onCancel = onCancel
            )
            pushSnapshot()
        }
    }

    @JvmStatic
    @JvmOverloads
    fun updateTask(
        id: String,
        progress: Int,
        title: String? = null,
        subtitle: String? = null
    ) {
        runOnMain {
            val current = tasks[id] ?: return@runOnMain
            tasks[id] = current.copy(
                progress = progress,
                title = title ?: current.title,
                subtitle = subtitle ?: current.subtitle
            )
            pushSnapshot()
        }
    }

    @JvmStatic
    @JvmOverloads
    fun completeTask(
        id: String,
        title: String,
        subtitle: String? = null,
        durationMs: Long = 3200L,
        actionLabel: String? = null,
        onAction: (() -> Unit)? = null
    ) {
        runOnMain {
            val removed = tasks.remove(id)
            if (removed != null && tasks.isNotEmpty()) {
                completedInBatch++
            } else if (tasks.isEmpty()) {
                completedInBatch = 0
            }
            showToastInternal(
                IslandToast(IslandType.SUCCESS, title, subtitle, actionLabel, onAction),
                durationMs
            )
        }
    }

    @JvmStatic
    @JvmOverloads
    fun failTask(
        id: String,
        title: String,
        subtitle: String? = null,
        durationMs: Long = 3600L
    ) {
        runOnMain {
            tasks.remove(id)
            if (tasks.isEmpty()) completedInBatch = 0
            showToastInternal(IslandToast(IslandType.ERROR, title, subtitle), durationMs)
        }
    }

    @JvmStatic
    fun cancelTask(id: String) {
        runOnMain {
            val removed = tasks.remove(id)
            if (tasks.isEmpty()) completedInBatch = 0
            pushSnapshot()
            removed?.onCancel?.invoke()
        }
    }

    @JvmStatic
    fun removeTaskSilently(id: String) {
        runOnMain {
            tasks.remove(id)
            if (tasks.isEmpty()) completedInBatch = 0
            pushSnapshot()
        }
    }

    private fun cancelAllCancellableTasks() {
        runOnMain {
            val toCancel = tasks.values.filter { it.cancellable || it.onCancel != null }.toList()
            toCancel.forEach { tasks.remove(it.id) }
            if (tasks.isEmpty()) completedInBatch = 0
            pushSnapshot()
            toCancel.forEach { it.onCancel?.invoke() }
        }
    }

    // ==================== LEGACY / SIMPLE API ====================

    @JvmStatic
    @JvmOverloads
    fun showProgress(
        title: String,
        subtitle: String? = null,
        progress: Int = -1,
        cancelLabel: String = "Отменить",
        onCancel: (() -> Unit)? = null
    ) {
        startTask(DEFAULT_TASK_ID, title, subtitle, progress, cancelLabel, onCancel)
    }

    @JvmStatic
    @JvmOverloads
    fun updateProgress(progress: Int, title: String? = null, subtitle: String? = null) {
        updateTask(DEFAULT_TASK_ID, progress, title, subtitle)
    }

    @JvmStatic
    @JvmOverloads
    fun showInfo(title: String, subtitle: String? = null, durationMs: Long = 2200L) {
        runOnMain { showToastInternal(IslandToast(IslandType.INFO, title, subtitle), durationMs) }
    }

    @JvmStatic
    @JvmOverloads
    fun showSuccess(
        title: String,
        subtitle: String? = null,
        durationMs: Long = 2800L,
        actionLabel: String? = null,
        onAction: (() -> Unit)? = null
    ) {
        runOnMain {
            tasks.remove(DEFAULT_TASK_ID)
            if (tasks.isEmpty()) completedInBatch = 0
            showToastInternal(IslandToast(IslandType.SUCCESS, title, subtitle, actionLabel, onAction), durationMs)
        }
    }

    @JvmStatic
    @JvmOverloads
    fun showError(title: String, subtitle: String? = null, durationMs: Long = 3600L) {
        runOnMain {
            tasks.remove(DEFAULT_TASK_ID)
            if (tasks.isEmpty()) completedInBatch = 0
            showToastInternal(IslandToast(IslandType.ERROR, title, subtitle), durationMs)
        }
    }

    @JvmStatic
    fun dismiss() {
        runOnMain {
            tasks.remove(DEFAULT_TASK_ID)
            if (tasks.isEmpty()) completedInBatch = 0
            clearToast()
        }
    }

    // ==================== INTERNAL ====================

    private fun showToastInternal(toast: IslandToast, durationMs: Long) {
        cancelToastTimer()
        activeToast = toast
        pushSnapshot()

        if (durationMs > 0L) {
            val r = Runnable {
                activeToast = null
                pushSnapshot()
            }
            toastDismissRunnable = r
            mainHandler.postDelayed(r, durationMs)
        }
    }

    private fun clearToast() {
        cancelToastTimer()
        activeToast = null
        pushSnapshot()
    }

    private fun cancelToastTimer() {
        toastDismissRunnable?.let { mainHandler.removeCallbacks(it) }
        toastDismissRunnable = null
    }

    private fun computeAggregateProgress(): Int {
        val activeList = tasks.values.filter { it.type == IslandType.PROGRESS }
        if (activeList.isEmpty()) return -1

        val hasAnyDeterminate = activeList.any { it.effectivePercent() in 0..100 } || completedInBatch > 0
        if (!hasAnyDeterminate) return -1

        val totalSlots = activeList.size + completedInBatch
        var sum = completedInBatch * 100
        for (t in activeList) {
            val pct = t.effectivePercent()
            sum += if (pct in 0..100) pct else 0
        }
        return (sum / totalSlots).coerceIn(0, 100)
    }

    private fun buildSnapshot(): IslandSnapshot = IslandSnapshot(
        tasks = tasks.values.toList(),
        activeToast = activeToast,
        aggregateProgress = computeAggregateProgress()
    )

    private fun pushSnapshot() {
        activeIslandView?.applySnapshot(buildSnapshot())
    }

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }

    // ==================== DEBUG DEMO ====================

    @JvmStatic
    fun runDebugMultiTaskDemo() {
        runOnMain {
            var p1 = 0
            var paused1 = false
            var step2 = 1
            var cancelled1 = false
            var cancelled2 = false
            var cancelled3 = false

            fun buildDemo1Actions(): List<IslandAction> = listOf(
                IslandAction(
                    label = if (paused1) "Продолжить" else "Пауза",
                    style = IslandActionStyle.TONAL
                ) {
                    paused1 = !paused1
                    updateTask("demo_1") {
                        it.copy(
                            footerMeta = if (paused1) "На паузе" else "GitHub Releases",
                            actions = buildDemo1Actions()
                        )
                    }
                },
                IslandAction(
                    label = "Отменить",
                    style = IslandActionStyle.DANGER
                ) {
                    cancelTask("demo_1")
                }
            )

            startTask(
                IslandTask(
                    id = "demo_1",
                    title = "Скачивание шаблона",
                    subtitle = "APKTemplate_2.2.0.apk",
                    progress = 0,
                    badges = listOf("0.0 / 48 МБ", "1.1 МБ/с"),
                    footerMeta = "GitHub Releases",
                    actions = buildDemo1Actions(),
                    cancellable = true,
                    onCancel = {
                        cancelled1 = true
                        if (tasks.isEmpty()) showInfo("Шаблон отменён")
                    }
                )
            )

            fun tick1() {
                if (cancelled1) return
                if (!paused1) {
                    p1 += 1
                    if (p1 < 100) {
                        val mb = String.format(java.util.Locale.US, "%.1f", p1 * 0.48f)
                        updateTask("demo_1") {
                            it.copy(progress = p1, badges = listOf("$mb / 48 МБ", "1.1 МБ/с"))
                        }
                    } else {
                        completeTask("demo_1", "Шаблон загружен", "Готов к сборке")
                        return
                    }
                }
                mainHandler.postDelayed({ tick1() }, 500L) // ~50 секунд
            }
            mainHandler.postDelayed({ tick1() }, 500L)

            mainHandler.postDelayed({
                if (cancelled2) return@postDelayed
                startTask(
                    IslandTask(
                        id = "demo_2",
                        title = "Импорт 3D-модели",
                        subtitle = "hero_rigged.glb",
                        accentColor = 0xFFB69DF8.toInt(),
                        progressMode = IslandProgressMode.Steps(1, 5),
                        badges = listOf("glTF 2.0", "18.4K полигонов"),
                        footerMeta = "Шаг 1: разбор мешей",
                        cancellable = true,
                        onCancel = {
                            cancelled2 = true
                            if (tasks.isEmpty()) showInfo("Импорт отменён")
                        }
                    )
                )
                val stepLabels = listOf(
                    "",
                    "Шаг 1: разбор мешей",
                    "Шаг 2: текстуры",
                    "Шаг 3: скелет и веса",
                    "Шаг 4: анимации",
                    "Шаг 5: оптимизация"
                )
                fun tick2() {
                    if (cancelled2) return
                    step2++
                    if (step2 <= 5) {
                        updateTask("demo_2") {
                            it.copy(
                                progressMode = IslandProgressMode.Steps(step2, 5),
                                footerMeta = stepLabels[step2]
                            )
                        }
                        mainHandler.postDelayed({ tick2() }, 9000L) // 45 секунд
                    } else {
                        completeTask("demo_2", "3D-модель импортирована")
                    }
                }
                mainHandler.postDelayed({ tick2() }, 9000L)
            }, 2500L)

            mainHandler.postDelayed({
                if (cancelled3) return@postDelayed
                startTask(
                    IslandTask(
                        id = "demo_3",
                        title = "Компиляция шейдеров",
                        subtitle = "PBR + Post-processing",
                        accentColor = 0xFF7AD9A2.toInt(),
                        progressMode = IslandProgressMode.IndeterminateWave,
                        badges = listOf("OpenGL ES 3.0", "14 программ"),
                        footerMeta = "Фоновая сборка кэша",
                        cancellable = true,
                        onCancel = { cancelled3 = true }
                    )
                )
                mainHandler.postDelayed({
                    if (!cancelled3) completeTask("demo_3", "Шейдеры готовы")
                }, 48000L)
            }, 5000L)
        }
    }
}
