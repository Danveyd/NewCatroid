package org.catrobat.catroid.ui.design

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import androidx.core.content.ContextCompat
import androidx.dynamicanimation.animation.DynamicAnimation
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import org.catrobat.catroid.R

enum class GroupPosition { TOP, MIDDLE, BOTTOM, SINGLE }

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
    @JvmOverloads
    fun applyExpressiveGroup(container: ViewGroup, animateInteractive: Boolean = true) {
        val visible = mutableListOf<View>()
        for (i in 0 until container.childCount) {
            val child = container.getChildAt(i)
            if (child.visibility == View.VISIBLE) {
                visible.add(child)
            }
        }
        val count = visible.size
        visible.forEachIndexed { index, view ->
            val pos = when {
                count == 1 -> GroupPosition.SINGLE
                index == 0 -> GroupPosition.TOP
                index == count - 1 -> GroupPosition.BOTTOM
                else -> GroupPosition.MIDDLE
            }
            applyExpressiveTile(view, pos, interactive = animateInteractive && (view.isClickable || view is android.widget.CompoundButton))
        }
    }

    @JvmStatic
    @JvmOverloads
    @SuppressLint("ClickableViewAccessibility")
    fun applyExpressiveTile(
        view: View,
        position: GroupPosition,
        interactive: Boolean = true
    ) {
        val density = view.resources.displayMetrics.density
        val bigR = 20f * density
        val smallR = 5f * density
        val pressedR = 14f * density

        val baseTop = if (position == GroupPosition.TOP || position == GroupPosition.SINGLE) bigR else smallR
        val baseBottom = if (position == GroupPosition.BOTTOM || position == GroupPosition.SINGLE) bigR else smallR

        val bgColor = ContextCompat.getColor(view.context, R.color.nc_surface)
        val accentColor = ContextCompat.getColor(view.context, R.color.nc_accent)
        val rippleColor = Color.argb(42, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))

        val shape = GradientDrawable().apply {
            setColor(bgColor)
            cornerRadii = floatArrayOf(baseTop, baseTop, baseTop, baseTop, baseBottom, baseBottom, baseBottom, baseBottom)
        }
        val mask = GradientDrawable().apply {
            setColor(Color.WHITE)
            cornerRadii = floatArrayOf(baseTop, baseTop, baseTop, baseTop, baseBottom, baseBottom, baseBottom, baseBottom)
        }

        view.background = if (interactive) {
            RippleDrawable(ColorStateList.valueOf(rippleColor), shape, mask)
        } else {
            shape
        }

        if (!interactive) return

        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    morphTileCorners(v, shape, mask, baseTop, baseBottom, pressedR, pressedR, 110L)
                    hapticTick(v)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    morphTileCorners(v, shape, mask, pressedR, pressedR, baseTop, baseBottom, 220L)
                }
            }
            false
        }
    }

    private fun morphTileCorners(
        view: View,
        shape: GradientDrawable,
        mask: GradientDrawable,
        fromTop: Float,
        fromBottom: Float,
        toTop: Float,
        toBottom: Float,
        durationMs: Long
    ) {
        (view.getTag(R.id.nc_tag_corner_anim) as? ValueAnimator)?.cancel()
        val anim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = durationMs
            interpolator = DecelerateInterpolator()
            addUpdateListener { a ->
                val f = a.animatedValue as Float
                val t = fromTop + (toTop - fromTop) * f
                val b = fromBottom + (toBottom - fromBottom) * f
                val radii = floatArrayOf(t, t, t, t, b, b, b, b)
                shape.cornerRadii = radii
                mask.cornerRadii = radii
            }
        }
        view.setTag(R.id.nc_tag_corner_anim, anim)
        anim.start()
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
