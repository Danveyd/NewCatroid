package org.catrobat.catroid.ui

import android.app.Activity
import android.view.View
import android.view.animation.PathInterpolator
import org.catrobat.catroid.R
import org.catrobat.catroid.ui.design.MotionKit

object BottomBar {

    private val enterEase = PathInterpolator(0.05f, 0.7f, 0.1f, 1.0f)
    private val exitEase = PathInterpolator(0.3f, 0.0f, 0.8f, 0.15f)
    private const val TAG_HIDDEN = "nc_bottom_bar_hidden"
    private const val TAG_SHOWN = "nc_bottom_bar_shown"

    @JvmStatic
    fun showBottomBar(activity: Activity?) {
        val bar = activity?.findViewById<View?>(R.id.bottom_bar) ?: return
        val play = bar.findViewById<View?>(R.id.button_play)
        val add = bar.findViewById<View?>(R.id.button_add)

        if (bar.visibility == View.VISIBLE && bar.tag == TAG_SHOWN) {
            attachSpring(play, add)
            return
        }

        bar.tag = TAG_SHOWN
        bar.visibility = View.VISIBLE
        val offset = 20f * bar.resources.displayMetrics.density

        listOfNotNull(add, play).forEachIndexed { idx, btn ->
            btn.animate().cancel()
            btn.alpha = 0f
            btn.scaleX = 0.84f
            btn.scaleY = 0.84f
            btn.translationY = offset
            btn.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .translationY(0f)
                .setStartDelay(idx * 35L)
                .setDuration(240L)
                .setInterpolator(enterEase)
                .withLayer()
                .start()
        }
        attachSpring(play, add)
    }

    @JvmStatic
    fun hideBottomBar(activity: Activity?) {
        val bar = activity?.findViewById<View?>(R.id.bottom_bar) ?: return
        if (bar.visibility != View.VISIBLE || bar.tag == TAG_HIDDEN) {
            bar.tag = TAG_HIDDEN
            bar.visibility = View.GONE
            return
        }

        bar.tag = TAG_HIDDEN
        val play = bar.findViewById<View?>(R.id.button_play)
        val add = bar.findViewById<View?>(R.id.button_add)
        val offset = 16f * bar.resources.displayMetrics.density
        val buttons = listOfNotNull(play, add)

        if (buttons.isEmpty()) {
            bar.visibility = View.GONE
            return
        }

        var remaining = buttons.size
        buttons.forEach { btn ->
            btn.animate().cancel()
            btn.animate()
                .alpha(0f)
                .scaleX(0.84f)
                .scaleY(0.84f)
                .translationY(offset)
                .setDuration(150L)
                .setInterpolator(exitEase)
                .withLayer()
                .withEndAction {
                    remaining--
                    if (remaining <= 0 && bar.tag == TAG_HIDDEN) {
                        bar.visibility = View.GONE
                    }
                    btn.alpha = 1f
                    btn.scaleX = 1f
                    btn.scaleY = 1f
                    btn.translationY = 0f
                }
                .start()
        }
    }

    @JvmStatic
    fun showAddButton(activity: Activity?) {
        val btn = activity?.findViewById<View?>(R.id.button_add) ?: return
        MotionKit.animateVisibility(btn, true, scaleFrom = 0.84f, durationMs = 220L)
        MotionKit.applySpringTouch(btn, 0.92f)
    }

    @JvmStatic
    fun hideAddButton(activity: Activity?) {
        val btn = activity?.findViewById<View?>(R.id.button_add) ?: return
        MotionKit.animateVisibility(btn, false, scaleFrom = 0.84f, durationMs = 170L)
    }

    @JvmStatic
    fun showPlayButton(activity: Activity?) {
        val btn = activity?.findViewById<View?>(R.id.button_play) ?: return
        MotionKit.animateVisibility(btn, true, scaleFrom = 0.84f, durationMs = 220L)
        MotionKit.applySpringTouch(btn, 0.92f)
    }

    @JvmStatic
    fun hidePlayButton(activity: Activity?) {
        val btn = activity?.findViewById<View?>(R.id.button_play) ?: return
        MotionKit.animateVisibility(btn, false, scaleFrom = 0.84f, durationMs = 170L)
    }

    @JvmStatic
    fun showAiAssistButton(activity: Activity?) {
    }

    @JvmStatic
    fun hideAiAssistButton(activity: Activity?) {
    }

    private fun attachSpring(vararg views: View?) {
        views.forEach { v ->
            if (v != null) {
                MotionKit.applySpringTouch(v, scaleDown = 0.92f)
            }
        }
    }
}
