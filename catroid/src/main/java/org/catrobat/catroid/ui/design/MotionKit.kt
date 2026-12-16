package org.catrobat.catroid.ui.design

import android.graphics.drawable.Drawable
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.util.TypedValue
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.view.animation.PathInterpolator
import android.widget.EdgeEffect
import android.widget.ScrollView
import androidx.core.content.ContextCompat
import androidx.core.widget.NestedScrollView
import androidx.dynamicanimation.animation.DynamicAnimation
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import androidx.recyclerview.widget.RecyclerView
import org.catrobat.catroid.R
import java.util.WeakHashMap
import kotlin.math.abs
import androidx.appcompat.widget.Toolbar
import androidx.dynamicanimation.animation.FloatValueHolder

enum class GroupPosition { TOP, MIDDLE, BOTTOM, SINGLE }

object MotionKit {

    private val dragOriginalBackgrounds = WeakHashMap<View, Drawable?>()
    private val dragOriginalElevations = WeakHashMap<View, Float>()

    private val emphasizedDecelerate = PathInterpolator(0.05f, 0.7f, 0.1f, 1.0f)
    private val emphasizedAccelerate = PathInterpolator(0.3f, 0.0f, 0.8f, 0.15f)
    private val basePaddings = WeakHashMap<View, Pair<Int, Int>>()
    private val styledCards = WeakHashMap<View, Boolean>()

    @JvmStatic
    fun onDragStateChanged(view: View, isDragging: Boolean) {
        val cardTarget = view.findViewWithTag<View>("nc_card_target") ?: view
        val density = view.resources.displayMetrics.density

        if (isDragging) {
            if (!dragOriginalBackgrounds.containsKey(cardTarget)) {
                dragOriginalBackgrounds[cardTarget] = cardTarget.background
            }
            if (!dragOriginalElevations.containsKey(view)) {
                dragOriginalElevations[view] = view.elevation
            }
            hapticThreshold(view)
            animateScale(view, 1.03f, 440f, 0.75f)
            view.elevation = 10f * density
            cardTarget.background = GradientDrawable().apply {
                setColor(ContextCompat.getColor(cardTarget.context, R.color.nc_surface_elevated))
                cornerRadius = 18f * density
                setStroke(
                    (1.5f * density).toInt().coerceAtLeast(1),
                    ContextCompat.getColor(cardTarget.context, R.color.nc_accent)
                )
            }
        } else {
            animateScale(view, 1f, 380f, 0.80f)
            view.elevation = dragOriginalElevations.remove(view) ?: 0f
            val savedBg = dragOriginalBackgrounds.remove(cardTarget)
            if (savedBg != null) {
                cardTarget.background = savedBg
            }
            hapticTick(view)
        }
    }

    @JvmStatic
    @JvmOverloads
    fun bindResponsiveContentWidth(recyclerView: RecyclerView, minSideMarginDp: Float = 16f) {
        val updatePadding = {
            val width = recyclerView.width
            if (width > 0) {
                val density = recyclerView.resources.displayMetrics.density
                val maxWidth = recyclerView.resources.getDimensionPixelSize(R.dimen.nc_content_max_width)
                val minMargin = (minSideMarginDp * density).toInt()
                val sidePad = if (width > maxWidth + minMargin * 2) {
                    (width - maxWidth) / 2
                } else {
                    minMargin
                }
                if (recyclerView.paddingLeft != sidePad || recyclerView.paddingRight != sidePad) {
                    recyclerView.clipToPadding = false
                    recyclerView.setPadding(
                        sidePad,
                        recyclerView.paddingTop,
                        sidePad,
                        recyclerView.paddingBottom
                    )
                }
            }
        }
        recyclerView.post(updatePadding)
        recyclerView.addOnLayoutChangeListener { _, left, _, right, _, oldLeft, _, oldRight, _ ->
            if ((right - left) != (oldRight - oldLeft)) {
                recyclerView.post(updatePadding)
            }
        }
    }

    @JvmStatic
    @JvmOverloads
    fun styleListCard(
        view: View,
        selected: Boolean = false,
        groupPosition: GroupPosition = GroupPosition.SINGLE
    ) {
        val cardTarget = view.findViewWithTag<View>("nc_card_target") ?: view
        val density = cardTarget.resources.displayMetrics.density
        val bigR = 20f * density
        val smallR = 6f * density
        val topR = if (groupPosition == GroupPosition.TOP || groupPosition == GroupPosition.SINGLE) bigR else smallR
        val bottomR = if (groupPosition == GroupPosition.BOTTOM || groupPosition == GroupPosition.SINGLE) bigR else smallR

        if (styledCards.put(cardTarget, true) == null) {
            val lp = cardTarget.layoutParams
            if (lp is ViewGroup.MarginLayoutParams) {
                val mV = (1.5f * density).toInt().coerceAtLeast(1)
                lp.setMargins(0, mV, 0, mV)
                cardTarget.layoutParams = lp
            }
            applySpringTouch(cardTarget, scaleDown = 0.985f, haptic = false)
        }

        val bgColor = ContextCompat.getColor(
            cardTarget.context,
            if (selected) R.color.nc_accent_container else R.color.nc_surface
        )
        val accentColor = ContextCompat.getColor(cardTarget.context, R.color.nc_accent)
        val rippleColor = Color.argb(38, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))

        val radii = floatArrayOf(topR, topR, topR, topR, bottomR, bottomR, bottomR, bottomR)
        val shape = GradientDrawable().apply {
            setColor(bgColor)
            cornerRadii = radii
            if (selected) {
                setStroke((1.5f * density).toInt().coerceAtLeast(1), accentColor)
            }
        }
        val mask = GradientDrawable().apply {
            setColor(Color.WHITE)
            cornerRadii = radii
        }
        cardTarget.background = RippleDrawable(ColorStateList.valueOf(rippleColor), shape, mask)
    }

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
    fun applyExpressiveGroup(
        container: ViewGroup,
        animateInteractive: Boolean = true,
        bgColorRes: Int = R.color.nc_surface
    ) {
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
            applyExpressiveTile(
                view,
                pos,
                interactive = animateInteractive && (view.isClickable || view is android.widget.CompoundButton),
                bgColorRes = bgColorRes
            )
        }
    }

    @JvmStatic
    @JvmOverloads
    @SuppressLint("ClickableViewAccessibility")
    fun applyExpressiveTile(
        view: View,
        position: GroupPosition,
        interactive: Boolean = true,
        bgColorRes: Int = R.color.nc_surface
    ) {
        val density = view.resources.displayMetrics.density
        val bigR = 20f * density
        val smallR = 5f * density
        val pressedR = 14f * density

        val baseTop = if (position == GroupPosition.TOP || position == GroupPosition.SINGLE) bigR else smallR
        val baseBottom = if (position == GroupPosition.BOTTOM || position == GroupPosition.SINGLE) bigR else smallR

        val bgColor = ContextCompat.getColor(view.context, bgColorRes)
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
                    animateScale(v, 0.985f, SpringForce.STIFFNESS_MEDIUM, SpringForce.DAMPING_RATIO_NO_BOUNCY)
                    hapticTick(v)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    morphTileCorners(v, shape, mask, pressedR, pressedR, baseTop, baseBottom, 220L)
                    animateScale(v, 1f, SpringForce.STIFFNESS_LOW, SpringForce.DAMPING_RATIO_MEDIUM_BOUNCY)
                }
            }
            false
        }
    }

    @JvmStatic
    @JvmOverloads
    fun applySpringOverscroll(recyclerView: RecyclerView, maxOffsetDp: Float = 42f) {
        val density = recyclerView.resources.displayMetrics.density
        val maxOffsetPx = maxOffsetDp * density

        var offsetY = 0f
        var offsetX = 0f

        fun applyChildOffsetY(value: Float) {
            offsetY = value
            for (i in 0 until recyclerView.childCount) {
                recyclerView.getChildAt(i).translationY = value
            }
        }

        fun applyChildOffsetX(value: Float) {
            offsetX = value
            for (i in 0 until recyclerView.childCount) {
                recyclerView.getChildAt(i).translationX = value
            }
        }

        recyclerView.addOnChildAttachStateChangeListener(object : RecyclerView.OnChildAttachStateChangeListener {
            override fun onChildViewAttachedToWindow(view: View) {
                view.translationY = offsetY
                view.translationX = offsetX
            }

            override fun onChildViewDetachedFromWindow(view: View) {
                view.translationY = 0f
                view.translationX = 0f
            }
        })

        val holderY = FloatValueHolder(0f)
        val springY = SpringAnimation(holderY).apply {
            spring = SpringForce(0f).apply {
                stiffness = 420f
                dampingRatio = 0.90f
            }
            addUpdateListener { _, value, _ -> applyChildOffsetY(value) }
        }

        val holderX = FloatValueHolder(0f)
        val springX = SpringAnimation(holderX).apply {
            spring = SpringForce(0f).apply {
                stiffness = 420f
                dampingRatio = 0.90f
            }
            addUpdateListener { _, value, _ -> applyChildOffsetX(value) }
        }

        recyclerView.edgeEffectFactory = object : RecyclerView.EdgeEffectFactory() {
            override fun createEdgeEffect(view: RecyclerView, direction: Int): EdgeEffect {
                val isHorizontal = direction == DIRECTION_LEFT || direction == DIRECTION_RIGHT
                val sign = if (direction == DIRECTION_TOP || direction == DIRECTION_LEFT) 1f else -1f

                return object : EdgeEffect(view.context) {
                    private var pullDistanceNorm = 0f

                    private fun syncFromCurrentOffset() {
                        val currentSigned = (if (isHorizontal) offsetX else offsetY) * sign
                        if (pullDistanceNorm <= 0f && currentSigned > 0.5f && currentSigned < maxOffsetPx) {
                            val span = (if (isHorizontal) view.width else view.height).coerceAtLeast(1)
                            val rawPx = (currentSigned * maxOffsetPx * 1.4f) / (maxOffsetPx - currentSigned).coerceAtLeast(1f)
                            pullDistanceNorm = (rawPx / span).coerceAtLeast(0f)
                        }
                    }

                    private fun applyPullNorm(norm: Float) {
                        pullDistanceNorm = norm.coerceAtLeast(0f)
                        val span = (if (isHorizontal) view.width else view.height).coerceAtLeast(1)
                        val rawPx = pullDistanceNorm * span
                        val damped = if (rawPx <= 0f) 0f else sign * ((rawPx * maxOffsetPx) / (rawPx + maxOffsetPx * 1.4f))
                        if (isHorizontal) {
                            holderX.value = damped
                            applyChildOffsetX(damped)
                        } else {
                            holderY.value = damped
                            applyChildOffsetY(damped)
                        }
                    }

                    override fun getDistance(): Float = pullDistanceNorm

                    override fun onPull(deltaDistance: Float) {
                        onPull(deltaDistance, 0.5f)
                    }

                    override fun onPull(deltaDistance: Float, displacement: Float) {
                        onPullDistance(deltaDistance, displacement)
                    }

                    override fun onPullDistance(deltaDistance: Float, displacement: Float): Float {
                        val activeSpring = if (isHorizontal) springX else springY
                        activeSpring.cancel()
                        syncFromCurrentOffset()

                        val oldPull = pullDistanceNorm
                        val targetPull = (oldPull + deltaDistance).coerceAtLeast(0f)
                        val consumed = targetPull - oldPull
                        applyPullNorm(targetPull)
                        return consumed
                    }

                    override fun onRelease() {
                        if (pullDistanceNorm <= 0f) return
                        pullDistanceNorm = 0f
                        if (isHorizontal) {
                            holderX.value = offsetX
                            springX.animateToFinalPosition(0f)
                        } else {
                            holderY.value = offsetY
                            springY.animateToFinalPosition(0f)
                        }
                    }

                    override fun onAbsorb(velocity: Int) {
                        pullDistanceNorm = 0f
                        if (isHorizontal) {
                            holderX.value = offsetX
                            springX.setStartVelocity(sign * abs(velocity) * 0.14f)
                            springX.animateToFinalPosition(0f)
                        } else {
                            holderY.value = offsetY
                            springY.setStartVelocity(sign * abs(velocity) * 0.14f)
                            springY.animateToFinalPosition(0f)
                        }
                    }

                    override fun isFinished(): Boolean = pullDistanceNorm <= 0f

                    override fun draw(canvas: Canvas?): Boolean = false
                }
            }
        }
    }

    @JvmStatic
    fun attachToolbarSpring(toolbar: Toolbar?) {
        toolbar ?: return
        val bindChildren: () -> Unit = {
            for (i in 0 until toolbar.childCount) {
                val child = toolbar.getChildAt(i)
                if (child is ViewGroup) {
                    for (j in 0 until child.childCount) {
                        val menuBtn = child.getChildAt(j)
                        if (menuBtn.isClickable) {
                            applySpringTouch(menuBtn, scaleDown = 0.86f, haptic = true)
                        }
                    }
                    child.setOnHierarchyChangeListener(object : ViewGroup.OnHierarchyChangeListener {
                        override fun onChildViewAdded(parent: View?, added: View?) {
                            if (added != null && added.isClickable) {
                                applySpringTouch(added, scaleDown = 0.86f, haptic = true)
                            }
                        }

                        override fun onChildViewRemoved(parent: View?, removed: View?) {}
                    })
                } else if (child.isClickable) {
                    applySpringTouch(child, scaleDown = 0.86f, haptic = true)
                }
            }
        }
        toolbar.post(bindChildren)
        toolbar.setOnHierarchyChangeListener(object : ViewGroup.OnHierarchyChangeListener {
            override fun onChildViewAdded(parent: View?, child: View?) {
                toolbar.post(bindChildren)
            }

            override fun onChildViewRemoved(parent: View?, child: View?) {}
        })
    }

    @JvmStatic
    @JvmOverloads
    fun bindActivityFloatingHeader(
        activity: Activity,
        scrollable: View,
        addTopBarPadding: Boolean = true,
        addBottomPadding: Boolean = false,
        bottomPaddingDp: Float = 112f
    ) {
        val scrim = activity.findViewById<View?>(R.id.nc_toolbar_scrim)
        val toolbar = activity.findViewById<View?>(R.id.toolbar)
        val hasFloatingToolbar = scrim != null && toolbar != null && toolbar.visibility == View.VISIBLE

        val density = activity.resources.displayMetrics.density
        val topInset = if (addTopBarPadding && hasFloatingToolbar) {
            resolveActionBarHeight(activity) + (6f * density).toInt()
        } else {
            0
        }
        val bottomInset = if (addBottomPadding) (bottomPaddingDp * density).toInt() else 0

        bindFloatingHeader(scrollable, if (hasFloatingToolbar) scrim else null, topInset, bottomInset)
    }

    @JvmStatic
    @JvmOverloads
    fun bindFloatingHeader(
        scrollable: View,
        headerScrim: View?,
        topInsetPx: Int = 0,
        bottomInsetPx: Int = 0,
        fadeDistanceDp: Float = 28f
    ) {
        val (origTop, origBottom) = basePaddings.getOrPut(scrollable) {
            scrollable.paddingTop to scrollable.paddingBottom
        }

        if (scrollable is ViewGroup && (topInsetPx > 0 || bottomInsetPx > 0)) {
            scrollable.clipToPadding = false
            scrollable.setPadding(
                scrollable.paddingLeft,
                origTop + topInsetPx,
                scrollable.paddingRight,
                maxOf(origBottom, bottomInsetPx)
            )
        }

        if (headerScrim == null) return

        val fadePx = (fadeDistanceDp * scrollable.resources.displayMetrics.density).coerceAtLeast(1f)
        val updateScrim = {
            headerScrim.alpha = computeScrollProgress(scrollable, fadePx)
        }
        scrollable.post { updateScrim() }

        when (scrollable) {
            is RecyclerView -> {
                scrollable.addOnScrollListener(object : RecyclerView.OnScrollListener() {
                    override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
                        updateScrim()
                    }
                })
            }
            is NestedScrollView -> {
                scrollable.setOnScrollChangeListener(NestedScrollView.OnScrollChangeListener { _, _, _, _, _ ->
                    updateScrim()
                })
            }
            is ScrollView -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    scrollable.setOnScrollChangeListener { _, _, _, _, _ ->
                        updateScrim()
                    }
                } else {
                    scrollable.viewTreeObserver.addOnScrollChangedListener {
                        if (scrollable.isAttachedToWindow) {
                            updateScrim()
                        }
                    }
                }
            }
        }
    }

    @JvmStatic
    fun applyToolbarTopPadding(activity: Activity, view: View) {
        val scrim = activity.findViewById<View?>(R.id.nc_toolbar_scrim) ?: return
        val toolbar = activity.findViewById<View?>(R.id.toolbar) ?: return
        if (toolbar.visibility != View.VISIBLE) return

        val (origTop, _) = basePaddings.getOrPut(view) {
            view.paddingTop to view.paddingBottom
        }
        val topInset = resolveActionBarHeight(activity)
        if (view is ViewGroup) {
            view.clipToPadding = false
        }
        view.setPadding(view.paddingLeft, origTop + topInset, view.paddingRight, view.paddingBottom)
        scrim.alpha = 0f
    }

    @JvmStatic
    fun syncFloatingHeader(activity: Activity, fragmentRoot: View?) {
        val scrim = activity.findViewById<View?>(R.id.nc_toolbar_scrim) ?: return
        val toolbar = activity.findViewById<View?>(R.id.toolbar)
        if (toolbar == null || toolbar.visibility != View.VISIBLE) {
            scrim.animate().cancel()
            scrim.alpha = 0f
            return
        }
        val scrollable = findFirstScrollable(fragmentRoot)
        val fadePx = (28f * activity.resources.displayMetrics.density).coerceAtLeast(1f)
        val targetAlpha = if (scrollable == null) 0f else computeScrollProgress(scrollable, fadePx)
        scrim.animate().cancel()
        scrim.animate().alpha(targetAlpha).setDuration(150L).start()
    }

    private fun computeScrollProgress(scrollable: View, fadePx: Float): Float {
        val offset = when (scrollable) {
            is RecyclerView -> {
                if (!scrollable.canScrollVertically(-1)) 0f
                else scrollable.computeVerticalScrollOffset().toFloat().coerceAtLeast(1f)
            }
            else -> scrollable.scrollY.toFloat().coerceAtLeast(0f)
        }
        return (offset / fadePx).coerceIn(0f, 1f)
    }

    private fun findFirstScrollable(view: View?): View? {
        if (view == null) return null
        if (view is RecyclerView || view is ScrollView || view is NestedScrollView) {
            return view
        }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                val found = findFirstScrollable(view.getChildAt(i))
                if (found != null) return found
            }
        }
        return null
    }

    @JvmStatic
    fun resolveActionBarHeight(context: Context): Int {
        val tv = TypedValue()
        if (context.theme.resolveAttribute(android.R.attr.actionBarSize, tv, true)) {
            return TypedValue.complexToDimensionPixelSize(tv.data, context.resources.displayMetrics)
        }
        return (56f * context.resources.displayMetrics.density).toInt()
    }

    @JvmStatic
    @JvmOverloads
    fun animateVisibility(
        view: View,
        visible: Boolean,
        scaleFrom: Float = 0.94f,
        durationMs: Long = 220L
    ) {
        view.animate().cancel()
        if (visible) {
            if (view.visibility == View.VISIBLE && view.alpha == 1f) return
            view.visibility = View.VISIBLE
            view.alpha = 0f
            view.scaleX = scaleFrom
            view.scaleY = scaleFrom
            view.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(durationMs)
                .setInterpolator(emphasizedDecelerate)
                .withLayer()
                .start()
        } else {
            if (view.visibility != View.VISIBLE) return
            view.animate()
                .alpha(0f)
                .scaleX(scaleFrom)
                .scaleY(scaleFrom)
                .setDuration((durationMs * 0.75f).toLong().coerceAtLeast(120L))
                .setInterpolator(emphasizedAccelerate)
                .withLayer()
                .withEndAction {
                    view.visibility = View.GONE
                    view.alpha = 1f
                    view.scaleX = 1f
                    view.scaleY = 1f
                }
                .start()
        }
    }

    @JvmStatic
    @JvmOverloads
    fun staggerChildren(
        container: ViewGroup,
        stepDelayMs: Long = 24L,
        maxAnimated: Int = 8,
        offsetDp: Float = 14f
    ) {
        val offsetPx = offsetDp * container.resources.displayMetrics.density
        var index = 0
        for (i in 0 until container.childCount) {
            val child = container.getChildAt(i)
            if (child.visibility != View.VISIBLE) continue
            if (index >= maxAnimated) break
            child.alpha = 0f
            child.translationY = offsetPx
            child.animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay(index * stepDelayMs)
                .setDuration(240L)
                .setInterpolator(emphasizedDecelerate)
                .withLayer()
                .start()
            index++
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
