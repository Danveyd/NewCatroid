package org.catrobat.catroid.ui

import android.app.Activity
import android.view.View
import org.catrobat.catroid.R

object BottomBar {
    @JvmStatic
    fun showBottomBar(activity: Activity?) {
        val bar = activity?.findViewById<View?>(R.id.bottom_bar) ?: return
        bar.visibility = View.VISIBLE
        resetTransform(bar.findViewById(R.id.button_play))
        resetTransform(bar.findViewById(R.id.button_add))
    }

    @JvmStatic
    fun hideBottomBar(activity: Activity?) {
        val bar = activity?.findViewById<View?>(R.id.bottom_bar) ?: return
        bar.visibility = View.GONE
    }

    @JvmStatic
    fun showAddButton(activity: Activity?) {
        val btn = activity?.findViewById<View?>(R.id.button_add) ?: return
        btn.visibility = View.VISIBLE
        resetTransform(btn)
    }

    @JvmStatic
    fun hideAddButton(activity: Activity?) {
        activity?.findViewById<View?>(R.id.button_add)?.visibility = View.GONE
    }

    @JvmStatic
    fun showPlayButton(activity: Activity?) {
        val btn = activity?.findViewById<View?>(R.id.button_play) ?: return
        btn.visibility = View.VISIBLE
        resetTransform(btn)
    }

    @JvmStatic
    fun hidePlayButton(activity: Activity?) {
        activity?.findViewById<View?>(R.id.button_play)?.visibility = View.GONE
    }

    @JvmStatic
    fun showAiAssistButton(activity: Activity?) {
    }

    @JvmStatic
    fun hideAiAssistButton(activity: Activity?) {
    }

    private fun resetTransform(view: View?) {
        view ?: return
        view.animate().cancel()
        view.alpha = 1f
        view.scaleX = 1f
        view.scaleY = 1f
        view.translationX = 0f
        view.translationY = 0f
    }
}
