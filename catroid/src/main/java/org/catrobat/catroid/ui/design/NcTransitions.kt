package org.catrobat.catroid.ui.design

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.view.View
import android.view.ViewGroup
import android.view.animation.PathInterpolator
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
import org.catrobat.catroid.ProjectManager
import org.catrobat.catroid.R
import java.util.Locale
import kotlin.math.hypot

object NcTransitions {

    const val TASK_STAGE_LAUNCH = "stage_launch"
    private const val TAG_STAGE_REVEAL_GATE = "nc_stage_reveal_gate"
    private val emphasizedDecelerate = PathInterpolator(0.05f, 0.7f, 0.1f, 1.0f)

    private class PendingStageReveal(
        val bitmap: Bitmap?,
        val cx: Float,
        val cy: Float,
        val startRadius: Float,
        val sourceWidth: Int,
        val sourceHeight: Int,
        val sourceOrientation: Int
    )

    @Volatile
    private var pendingReveal: PendingStageReveal? = null

    @JvmStatic
    @JvmOverloads
    fun pushFragment(
        fragmentManager: FragmentManager,
        containerId: Int,
        fragment: Fragment,
        tag: String?,
        addToBackStack: Boolean = true
    ) {
        val tx = fragmentManager.beginTransaction()
            .setReorderingAllowed(true)
            .setCustomAnimations(
                R.anim.nc_push_enter,
                R.anim.nc_push_exit,
                R.anim.nc_pop_enter,
                R.anim.nc_pop_exit
            )
            .replace(containerId, fragment, tag)
        if (addToBackStack) {
            tx.addToBackStack(tag)
        }
        tx.commit()
    }

    @JvmStatic
    fun popFragmentReplace(
        fragmentManager: FragmentManager,
        containerId: Int,
        fragment: Fragment,
        tag: String?
    ) {
        fragmentManager.beginTransaction()
            .setReorderingAllowed(true)
            .setCustomAnimations(
                R.anim.nc_pop_enter,
                R.anim.nc_pop_exit
            )
            .replace(containerId, fragment, tag)
            .commit()
    }

    @JvmStatic
    @JvmOverloads
    fun presentModalFragment(
        fragmentManager: FragmentManager,
        containerId: Int,
        fragment: Fragment,
        tag: String?,
        addToBackStack: Boolean = true
    ) {
        val tx = fragmentManager.beginTransaction()
            .setReorderingAllowed(true)
            .setCustomAnimations(
                R.anim.nc_modal_enter,
                R.anim.nc_modal_exit,
                R.anim.nc_modal_pop_enter,
                R.anim.nc_modal_pop_exit
            )
            .replace(containerId, fragment, tag)
        if (addToBackStack) {
            tx.addToBackStack(tag)
        }
        tx.commit()
    }

    @JvmStatic
    fun switchTabFragment(
        fragmentManager: FragmentManager,
        containerId: Int,
        fragment: Fragment,
        tag: String?,
        movingForward: Boolean
    ) {
        val enter = if (movingForward) R.anim.nc_tab_enter_right else R.anim.nc_tab_enter_left
        val exit = if (movingForward) R.anim.nc_tab_exit_left else R.anim.nc_tab_exit_right
        fragmentManager.beginTransaction()
            .setReorderingAllowed(true)
            .setCustomAnimations(enter, exit)
            .replace(containerId, fragment, tag)
            .commit()
    }

    @JvmStatic
    fun applyModalEnterTransition(activity: Activity) {
        @Suppress("DEPRECATION")
        activity.overridePendingTransition(R.anim.nc_modal_enter, R.anim.nc_modal_exit)
    }

    @JvmStatic
    fun applyModalExitTransition(activity: Activity) {
        @Suppress("DEPRECATION")
        activity.overridePendingTransition(R.anim.nc_modal_pop_enter, R.anim.nc_modal_pop_exit)
    }

    @JvmStatic
    fun applyStageExitTransition(activity: Activity) {
        @Suppress("DEPRECATION")
        activity.overridePendingTransition(R.anim.nc_stage_exit_enter_under, R.anim.nc_stage_exit)
    }

    @JvmStatic
    @JvmOverloads
    fun launchStageWithReveal(
        activity: Activity,
        intent: Intent,
        requestCode: Int = -1,
        anchorView: View? = null
    ) {
        if (activity.isFinishing || activity.isDestroyed) return

        val projectName = ProjectManager.getInstance().currentProject?.name
        val prepTitle = if (Locale.getDefault().language == "ru") {
            "Подготовка ресурсов"
        } else {
            activity.getString(R.string.preparing_project)
        }
        DynamicIslandManager.startTask(
            IslandTask(
                id = TASK_STAGE_LAUNCH,
                title = prepTitle,
                subtitle = projectName,
                accentColor = 0xFF7CC4FF.toInt(),
                progress = -1,
                cancellable = false
            )
        )

        val decorView = activity.window?.decorView as? ViewGroup
        if (decorView != null && decorView.width > 0 && decorView.height > 0) {
            val density = activity.resources.displayMetrics.density
            val cx: Float
            val cy: Float
            val startRadius: Float

            if (anchorView != null && anchorView.isAttachedToWindow && anchorView.width > 0 && anchorView.height > 0) {
                val anchorLoc = IntArray(2)
                val decorLoc = IntArray(2)
                anchorView.getLocationInWindow(anchorLoc)
                decorView.getLocationInWindow(decorLoc)
                cx = (anchorLoc[0] - decorLoc[0]) + anchorView.width * 0.5f
                cy = (anchorLoc[1] - decorLoc[1]) + anchorView.height * 0.5f
                startRadius = (minOf(anchorView.width, anchorView.height) * 0.35f).coerceAtLeast(12f * density)
                MotionKit.hapticThreshold(anchorView)
            } else {
                cx = decorView.width * 0.5f
                cy = decorView.height - (56f * density)
                startRadius = 20f * density
            }

            val snapshot = captureDecorSnapshot(decorView)
            clearPendingStageReveal()
            pendingReveal = PendingStageReveal(
                bitmap = snapshot,
                cx = cx,
                cy = cy,
                startRadius = startRadius,
                sourceWidth = decorView.width,
                sourceHeight = decorView.height,
                sourceOrientation = activity.resources.configuration.orientation
            )
        } else {
            clearPendingStageReveal()
        }

        if (requestCode >= 0) {
            activity.startActivityForResult(intent, requestCode)
        } else {
            activity.startActivity(intent)
        }
        @Suppress("DEPRECATION")
        activity.overridePendingTransition(0, 0)
    }

    @JvmStatic
    fun attachStageEnterOverlay(activity: Activity, rootLayout: ViewGroup): View? {
        val data = pendingReveal
        pendingReveal = null
        if (data == null) return null

        val gateView = StageRevealGateView(
            context = activity,
            revealData = data,
            bgColor = ContextCompat.getColor(activity, R.color.nc_bg),
            accentColor = ContextCompat.getColor(activity, R.color.nc_accent)
        ).apply {
            tag = TAG_STAGE_REVEAL_GATE
        }

        rootLayout.addView(
            gateView,
            ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )
        return gateView
    }

    @JvmStatic
    fun startStageReveal(overlayView: View?) {
        val gate = overlayView as? StageRevealGateView ?: return
        gate.startReveal()
    }

    @JvmStatic
    fun clearPendingStageReveal() {
        pendingReveal?.bitmap?.let {
            if (!it.isRecycled) it.recycle()
        }
        pendingReveal = null
    }

    @JvmStatic
    fun animateFloatingWindowEnter(windowView: View) {
        windowView.alpha = 0f
        windowView.scaleX = 0.86f
        windowView.scaleY = 0.86f
        windowView.post {
            windowView.animate()
                .alpha(1f)
                .setDuration(200L)
                .setInterpolator(emphasizedDecelerate)
                .start()
            MotionKit.animateScale(
                windowView,
                targetScale = 1f,
                stiffness = 380f,
                dampingRatio = 0.74f
            )
        }
    }

    private fun captureDecorSnapshot(decorView: ViewGroup): Bitmap? {
        return try {
            val islandHost = decorView.findViewById<View>(R.id.nc_dynamic_island_host)
            val prevVis = islandHost?.visibility
            if (islandHost != null && prevVis == View.VISIBLE) {
                islandHost.visibility = View.INVISIBLE
            }
            val bmp = Bitmap.createBitmap(decorView.width, decorView.height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            decorView.draw(canvas)
            if (islandHost != null && prevVis != null) {
                islandHost.visibility = prevVis
            }
            bmp
        } catch (_: Throwable) {
            null
        }
    }

    private class StageRevealGateView(
        context: Context,
        private val revealData: PendingStageReveal,
        private val bgColor: Int,
        accentColor: Int
    ) : View(context) {

        private var revealProgress = 0f
        private var revealStarted = false

        private val srcRect = Rect()
        private val dstRect = RectF()

        private val clearPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
        }

        private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accentColor
            style = Paint.Style.STROKE
            strokeWidth = 3f * resources.displayMetrics.density
        }

        init {
            isClickable = false
            isFocusable = false
            setLayerType(LAYER_TYPE_HARDWARE, null)
        }

        fun startReveal() {
            if (revealStarted) return
            revealStarted = true

            if (width <= 0 || height <= 0) {
                finishAndDetach()
                return
            }

            ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 460L
                interpolator = emphasizedDecelerate
                addUpdateListener { anim ->
                    revealProgress = anim.animatedValue as Float
                    invalidate()
                }
                addListener(object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: Animator) {
                        finishAndDetach()
                    }

                    override fun onAnimationCancel(animation: Animator) {
                        finishAndDetach()
                    }
                })
                start()
            }
        }

        private fun finishAndDetach() {
            revealData.bitmap?.let {
                if (!it.isRecycled) it.recycle()
            }
            (parent as? ViewGroup)?.removeView(this)
        }

        override fun onDetachedFromWindow() {
            super.onDetachedFromWindow()
            revealData.bitmap?.let {
                if (!it.isRecycled) it.recycle()
            }
        }

        override fun onDraw(canvas: Canvas) {
            val bmp = revealData.bitmap
            val sameOrientation = resources.configuration.orientation == revealData.sourceOrientation
            if (sameOrientation && bmp != null && !bmp.isRecycled) {
                srcRect.set(0, 0, bmp.width, bmp.height)
                dstRect.set(0f, 0f, width.toFloat(), height.toFloat())
                canvas.drawBitmap(bmp, srcRect, dstRect, null)
            } else {
                canvas.drawColor(bgColor)
            }

            if (revealProgress > 0f) {
                val cx: Float
                val cy: Float
                if (sameOrientation && revealData.sourceWidth > 0 && revealData.sourceHeight > 0) {
                    cx = revealData.cx * (width.toFloat() / revealData.sourceWidth)
                    cy = revealData.cy * (height.toFloat() / revealData.sourceHeight)
                } else {
                    cx = width * 0.5f
                    cy = height * 0.5f
                }

                val maxDx = maxOf(cx, width - cx)
                val maxDy = maxOf(cy, height - cy)
                val maxRadius = hypot(maxDx, maxDy) + 16f * resources.displayMetrics.density
                val radius = revealData.startRadius + (maxRadius - revealData.startRadius) * revealProgress

                canvas.drawCircle(cx, cy, radius, clearPaint)

                val rimAlpha = ((1f - revealProgress) * 200f).toInt().coerceIn(0, 200)
                if (rimAlpha > 0) {
                    rimPaint.alpha = rimAlpha
                    canvas.drawCircle(cx, cy, radius, rimPaint)
                }
            }
        }
    }
}
