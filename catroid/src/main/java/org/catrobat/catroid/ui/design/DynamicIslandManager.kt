package org.catrobat.catroid.ui.design

import android.app.Activity
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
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
    private var savedDockCorner: DockCorner = DockCorner.BOTTOM_RIGHT

    @JvmStatic
    fun attach(activity: Activity) {
        if (activity.isFinishing || activity.isDestroyed) return
        currentActivityRef = WeakReference(activity)

        val contentRoot = activity.findViewById<ViewGroup>(android.R.id.content) ?: return
        var host = contentRoot.findViewById<FrameLayout>(R.id.nc_dynamic_island_host)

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
            }
            host.addView(
                island,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
            )

            @Suppress("DEPRECATION")
            ViewCompat.setOnApplyWindowInsetsListener(host) { _, insets ->
                island.updateInsets(insets.systemWindowInsetTop, insets.systemWindowInsetBottom)
                insets
            }

            contentRoot.addView(
                host,
                ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            )
            ViewCompat.requestApplyInsets(host)
            activeIslandView = island
        } else {
            activeIslandView = host.getChildAt(0) as? DynamicIslandView
        }

        pushSnapshot()
    }

    @JvmStatic
    fun detach(activity: Activity) {
        if (currentActivityRef?.get() === activity) {
            activeIslandView?.let { savedDockCorner = it.getCurrentDockCorner() }
            currentActivityRef = null
            activeIslandView = null
        }
    }

    // ==================== MULTI-TASK API ====================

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

    // ==================== LEGACY / SIMPLE API (100% совместимость) ====================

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

    /**
     * Общий прогресс по всем активным + завершённым в текущей пачке задачам
     * (доходит до 100%, когда завершаются ВСЕ задачи).
     */
    private fun computeAggregateProgress(): Int {
        val activeList = tasks.values.filter { it.type == IslandType.PROGRESS }
        if (activeList.isEmpty()) return -1

        val hasAnyDeterminate = activeList.any { it.progress in 0..100 } || completedInBatch > 0
        if (!hasAnyDeterminate) return -1

        val totalSlots = activeList.size + completedInBatch
        var sum = completedInBatch * 100
        for (t in activeList) {
            sum += if (t.progress in 0..100) t.progress else 0
        }
        return (sum / totalSlots).coerceIn(0, 100)
    }

    private fun pushSnapshot() {
        val snap = IslandSnapshot(
            tasks = tasks.values.toList(),
            activeToast = activeToast,
            aggregateProgress = computeAggregateProgress()
        )
        activeIslandView?.applySnapshot(snap, savedDockCorner)
    }

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }
}
