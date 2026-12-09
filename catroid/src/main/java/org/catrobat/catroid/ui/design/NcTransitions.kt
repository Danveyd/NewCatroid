package org.catrobat.catroid.ui.design

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import android.view.ViewGroup
import android.view.animation.PathInterpolator
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
import org.catrobat.catroid.R
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.hypot

object NcTransitions {

    const val EXTRA_REVEAL_FROM_BUTTON = "nc_extra_reveal_from_button"
    private const val TAG_STAGE_REVEAL = "nc_stage_reveal_overlay"

    private val emphasizedDecelerate = PathInterpolator(0.05f, 0.7f, 0.1f, 1.0f)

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
        val decorView = activity.window?.decorView as? ViewGroup ?: run {
            startDirectly(activity, intent, requestCode, withRevealExtra = false)
            return
        }

        if (decorView.findViewWithTag<View>(TAG_STAGE_REVEAL) != null) return

        val width = decorView.width
        val height = decorView.height
        if (width <= 0 || height <= 0) {
            startDirectly(activity, intent, requestCode, withRevealExtra = false)
            return
        }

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
            startRadius = (minOf(anchorView.width, anchorView.height) * 0.45f).coerceAtLeast(16f * density)
            MotionKit.hapticThreshold(anchorView)
        } else {
            cx = width * 0.5f
            cy = height - (56f * density)
            startRadius = 24f * density
        }

        val maxDx = maxOf(cx, width - cx)
        val maxDy = maxOf(cy, height - cy)
        val maxRadius = hypot(maxDx, maxDy) + 16f * density

        val overlay = StageRevealOverlay(
            context = activity,
            cx = cx,
            cy = cy,
            startRadius = startRadius,
            maxRadius = maxRadius,
            bgColor = ContextCompat.getColor(activity, R.color.nc_bg),
            accentColor = ContextCompat.getColor(activity, R.color.nc_accent)
        ).apply {
            tag = TAG_STAGE_REVEAL
            isClickable = true
            elevation = 16f * density
        }

        val islandHost = decorView.findViewById<View>(R.id.nc_dynamic_island_host)
        val insertIndex = if (islandHost != null) decorView.indexOfChild(islandHost).coerceAtLeast(0) else -1
        if (insertIndex >= 0) {
            decorView.addView(
                overlay,
                insertIndex,
                ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            )
        } else {
            decorView.addView(
                overlay,
                ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            )
        }

        var launched = false
        val launchOnce = {
            if (!launched && !activity.isFinishing && !activity.isDestroyed) {
                launched = true
                startDirectly(activity, intent, requestCode, withRevealExtra = true)
            }
        }

        val launchRunnable = Runnable { launchOnce() }
        overlay.postDelayed(launchRunnable, 210L)

        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 250L
            interpolator = emphasizedDecelerate
            addUpdateListener { anim ->
                overlay.updateProgress(anim.animatedValue as Float)
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    launchOnce()
                    overlay.postDelayed({
                        (overlay.parent as? ViewGroup)?.removeView(overlay)
                    }, 450L)
                }

                override fun onAnimationCancel(animation: Animator) {
                    overlay.removeCallbacks(launchRunnable)
                    (overlay.parent as? ViewGroup)?.removeView(overlay)
                }
            })
            start()
        }
    }

    @JvmStatic
    fun attachStageEnterVeil(activity: Activity, rootLayout: ViewGroup, gameView: View) {
        val veil = View(activity).apply {
            setBackgroundColor(ContextCompat.getColor(activity, R.color.nc_bg))
            isClickable = false
        }
        rootLayout.addView(
            veil,
            ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )

        val dismissed = AtomicBoolean(false)
        val dismissVeil = Runnable {
            if (!dismissed.compareAndSet(false, true) || !veil.isAttachedToWindow) return@Runnable
            veil.animate()
                .alpha(0f)
                .scaleX(1.04f)
                .scaleY(1.04f)
                .setDuration(240L)
                .setInterpolator(emphasizedDecelerate)
                .withEndAction {
                    (veil.parent as? ViewGroup)?.removeView(veil)
                }
                .start()
        }

        gameView.post {
            veil.postDelayed(dismissVeil, 90L)
        }
        veil.postDelayed(dismissVeil, 600L)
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

    private fun startDirectly(
        activity: Activity,
        intent: Intent,
        requestCode: Int,
        withRevealExtra: Boolean
    ) {
        if (withRevealExtra) {
            intent.putExtra(EXTRA_REVEAL_FROM_BUTTON, true)
        }
        if (requestCode >= 0) {
            activity.startActivityForResult(intent, requestCode)
        } else {
            activity.startActivity(intent)
        }
        @Suppress("DEPRECATION")
        activity.overridePendingTransition(0, 0)
    }

    private class StageRevealOverlay(
        context: Context,
        private val cx: Float,
        private val cy: Float,
        private val startRadius: Float,
        private val maxRadius: Float,
        bgColor: Int,
        accentColor: Int
    ) : View(context) {

        private var progress = 0f

        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = bgColor
            style = Paint.Style.FILL
        }

        private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accentColor
            style = Paint.Style.STROKE
            strokeWidth = 2.5f * resources.displayMetrics.density
        }

        fun updateProgress(value: Float) {
            progress = value.coerceIn(0f, 1f)
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            val radius = startRadius + (maxRadius - startRadius) * progress
            canvas.drawCircle(cx, cy, radius, fillPaint)

            val rimAlpha = ((1f - progress) * 190f).toInt().coerceIn(0, 190)
            if (rimAlpha > 0) {
                rimPaint.alpha = rimAlpha
                canvas.drawCircle(cx, cy, radius, rimPaint)
            }
        }
    }
}