package org.catrobat.catroid.ui.design

import android.app.Activity
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.core.view.ViewCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.catrobat.catroid.R
import java.lang.ref.WeakReference

object DynamicIslandManager {

    /**
     * Глобальный scope приложения для фоновых задач (сборка APK, публикация, импорт).
     * Переживает выход из Fragment, чтобы загрузка не обрывалась и остров не зависал!
     */
    val backgroundScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private val mainHandler = Handler(Looper.getMainLooper())
    private var currentActivityRef: WeakReference<Activity>? = null
    private var activeIslandView: DynamicIslandView? = null
    private var activeState: IslandState? = null
    private var autoDismissRunnable: Runnable? = null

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
            val density = activity.resources.displayMetrics.density
            val baseBottomMargin = (18f * density).toInt()

            val island = DynamicIslandView(activity).apply {
                onDismissedBySwipe = {
                    cancelAutoDismiss()
                    activeState = null
                }
            }

            val lp = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            ).apply {
                bottomMargin = baseBottomMargin
            }
            host.addView(island, lp)

            @Suppress("DEPRECATION")
            ViewCompat.setOnApplyWindowInsetsListener(host) { _, insets ->
                val navBottom = insets.systemWindowInsetBottom
                val params = island.layoutParams as FrameLayout.LayoutParams
                params.bottomMargin = baseBottomMargin + navBottom
                island.layoutParams = params
                insets
            }

            contentRoot.addView(
                host,
                ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            )
            activeIslandView = island
        } else {
            activeIslandView = host.getChildAt(0) as? DynamicIslandView
        }

        activeState?.let { state ->
            activeIslandView?.render(state, animateEntrance = false)
        }
    }

    @JvmStatic
    fun detach(activity: Activity) {
        if (currentActivityRef?.get() === activity) {
            currentActivityRef = null
            activeIslandView = null
        }
    }

    @JvmStatic
    @JvmOverloads
    fun showInfo(title: String, subtitle: String? = null, durationMs: Long = 2200L) {
        showTimed(IslandState(IslandType.INFO, title, subtitle, cancellable = true), durationMs)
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
        showTimed(
            IslandState(
                type = IslandType.SUCCESS,
                title = title,
                subtitle = subtitle,
                actionLabel = actionLabel,
                onAction = onAction,
                cancellable = true
            ),
            durationMs
        )
    }

    @JvmStatic
    @JvmOverloads
    fun showError(title: String, subtitle: String? = null, durationMs: Long = 3600L) {
        showTimed(IslandState(IslandType.ERROR, title, subtitle, cancellable = true), durationMs)
    }

    @JvmStatic
    @JvmOverloads
    fun showProgress(
        title: String,
        subtitle: String? = null,
        progress: Int = -1,
        cancelLabel: String = "Отменить",
        onCancel: (() -> Unit)? = null
    ) {
        runOnMain {
            cancelAutoDismiss()
            val state = IslandState(
                type = IslandType.PROGRESS,
                title = title,
                subtitle = subtitle,
                progress = progress,
                cancelLabel = cancelLabel,
                cancellable = onCancel != null,
                onCancel = onCancel
            )
            activeState = state
            activeIslandView?.render(state, animateEntrance = true)
        }
    }

    @JvmStatic
    @JvmOverloads
    fun updateProgress(progress: Int, title: String? = null, subtitle: String? = null) {
        runOnMain {
            val current = activeState ?: return@runOnMain
            if (current.type != IslandType.PROGRESS) return@runOnMain
            val updated = current.copy(
                progress = progress,
                title = title ?: current.title,
                subtitle = subtitle ?: current.subtitle
            )
            activeState = updated
            activeIslandView?.render(updated, animateEntrance = false)
        }
    }

    @JvmStatic
    fun dismiss() {
        runOnMain {
            cancelAutoDismiss()
            activeState = null
            activeIslandView?.hide(animated = true)
        }
    }

    private fun showTimed(state: IslandState, durationMs: Long) {
        runOnMain {
            cancelAutoDismiss()
            activeState = state
            activeIslandView?.render(state, animateEntrance = true)

            if (durationMs > 0L) {
                val r = Runnable {
                    activeState = null
                    activeIslandView?.hide(animated = true)
                }
                autoDismissRunnable = r
                mainHandler.postDelayed(r, durationMs)
            }
        }
    }

    private fun cancelAutoDismiss() {
        autoDismissRunnable?.let { mainHandler.removeCallbacks(it) }
        autoDismissRunnable = null
    }

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }
}
