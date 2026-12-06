package org.catrobat.catroid.ui.design

import android.annotation.SuppressLint
import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import androidx.dynamicanimation.animation.DynamicAnimation
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import org.catrobat.catroid.R

object MotionKit {

    @JvmStatic
    @JvmOverloads
    @SuppressLint("ClickableViewAccessibility")
    fun applySpringTouch(
        view: View,
        scaleDown: Float = 0.96f,
        haptic: Boolean = true
    ) {
        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    animateScale(v, scaleDown, SpringForce.STIFFNESS_MEDIUM, SpringForce.DAMPING_RATIO_NO_BOUNCY)
                    if (haptic) hapticTick(v)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    animateScale(v, 1f, SpringForce.STIFFNESS_LOW, SpringForce.DAMPING_RATIO_MEDIUM_BOUNCY)
                }
            }
            false
        }
    }

    @JvmStatic
    fun animateScale(
        view: View,
        targetScale: Float,
        stiffness: Float = SpringForce.STIFFNESS_MEDIUM,
        dampingRatio: Float = SpringForce.DAMPING_RATIO_MEDIUM_BOUNCY
    ) {
        val animX = (view.getTag(R.id.nc_tag_spring_scale_x) as? SpringAnimation)
            ?: SpringAnimation(view, DynamicAnimation.SCALE_X, targetScale).also {
                view.setTag(R.id.nc_tag_spring_scale_x, it)
            }
        val animY = (view.getTag(R.id.nc_tag_spring_scale_y) as? SpringAnimation)
            ?: SpringAnimation(view, DynamicAnimation.SCALE_Y, targetScale).also {
                view.setTag(R.id.nc_tag_spring_scale_y, it)
            }

        animX.spring.stiffness = stiffness
        animX.spring.dampingRatio = dampingRatio
        animY.spring.stiffness = stiffness
        animY.spring.dampingRatio = dampingRatio

        animX.animateToFinalPosition(targetScale)
        animY.animateToFinalPosition(targetScale)
    }

    @JvmStatic
    fun hapticTick(view: View) {
        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
    }

    @JvmStatic
    fun hapticThreshold(view: View) {
        val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.CONFIRM
        } else {
            HapticFeedbackConstants.LONG_PRESS
        }
        view.performHapticFeedback(code)
    }

    @JvmStatic
    fun hapticError(view: View) {
        val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.REJECT
        } else {
            HapticFeedbackConstants.LONG_PRESS
        }
        view.performHapticFeedback(code)
    }
}

fun View.applySpringTouch(scaleDown: Float = 0.96f, haptic: Boolean = true) {
    MotionKit.applySpringTouch(this, scaleDown, haptic)
}
