package org.catrobat.catroid.ui.design

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.LinearInterpolator
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat
import org.catrobat.catroid.R
import kotlin.math.min

object NcDropdownMenu {

    // M3 Motion Spec (из menu.tsx)
    private const val DURATION_ENTER_SCALE = 250L
    private const val DURATION_ENTER_ALPHA = 180L
    private const val DURATION_EXIT = 150L

    private val easingEnter = PathInterpolator(0.05f, 0.7f, 0.1f, 1.0f)
    private val easingExit = PathInterpolator(0.3f, 0.0f, 0.8f, 0.15f)
    private val linear = LinearInterpolator()

    @JvmStatic
    fun show(
        anchor: View,
        items: List<String>,
        selectedIndex: Int = -1,
        onSelected: (Int) -> Unit
    ): PopupWindow? {
        if (items.isEmpty() || !anchor.isAttachedToWindow) return null
        val context = anchor.context
        val density = context.resources.displayMetrics.density
        fun dp(v: Float): Float = v * density
        fun dpInt(v: Float): Int = (v * density).toInt()

        val colorSurface = ContextCompat.getColor(context, R.color.nc_island_bg)
        val colorText = ContextCompat.getColor(context, R.color.nc_text_primary)
        val colorAccent = ContextCompat.getColor(context, R.color.nc_accent)
        val colorSelectedBg = Color.argb(18, 240, 245, 250)
        val colorRipple = Color.argb(34, 240, 245, 250)

        val gapPx = dpInt(4f)
        val safePx = dpInt(12f)
        val shadowPad = dpInt(12f)
        val maxMenuH = dpInt(360f)

        val dm = context.resources.displayMetrics
        val winW = dm.widthPixels
        val winH = dm.heightPixels

        val loc = IntArray(2)
        anchor.getLocationOnScreen(loc)
        val anchorLeft = loc[0]
        val anchorTop = loc[1]
        val anchorBottom = anchorTop + anchor.height
        val targetW = anchor.width.coerceIn(dpInt(200f), (winW - safePx * 2).coerceAtLeast(dpInt(200f)))

        // Внешний контейнер с запасом под тень, чтобы тень не обрезалась границами PopupWindow
        val wrapper = FrameLayout(context).apply {
            clipChildren = false
            clipToPadding = false
            setPadding(shadowPad, shadowPad, shadowPad, shadowPad)
        }

        val panelBg = GradientDrawable().apply {
            setColor(colorSurface)
            cornerRadius = dp(8f)
        }

        val panel = FrameLayout(context).apply {
            background = panelBg
            elevation = dp(10f)
            clipToOutline = true
        }

        val scrollView = ScrollView(context).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
        }

        val listLayout = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dpInt(6f), 0, dpInt(6f))
        }

        var popup: PopupWindow? = null
        var isDismissing = false

        fun dismissAnimated(afterDismiss: (() -> Unit)? = null) {
            if (isDismissing) return
            isDismissing = true
            panel.animate().cancel()
            panel.animate()
                .scaleX(0.82f)
                .scaleY(0.82f)
                .alpha(0f)
                .setDuration(DURATION_EXIT)
                .setInterpolator(easingExit)
                .withEndAction {
                    try {
                        popup?.dismiss()
                    } catch (_: Exception) {
                    }
                    afterDismiss?.invoke()
                }
                .start()
        }

        items.forEachIndexed { index, label ->
            val isSelected = index == selectedIndex
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = dpInt(44f)
                setPadding(dpInt(14f), dpInt(8f), dpInt(14f), dpInt(8f))
                isClickable = true
                isFocusable = true

                val baseBg = ColorDrawable(if (isSelected) colorSelectedBg else Color.TRANSPARENT)
                val mask = ColorDrawable(Color.WHITE)
                background = RippleDrawable(ColorStateList.valueOf(colorRipple), baseBg, mask)

                setOnClickListener {
                    MotionKit.hapticTick(this)
                    dismissAnimated { onSelected(index) }
                }
            }

            val tv = TextView(context).apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                text = label
                setTextColor(colorText)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
            row.addView(tv)

            if (isSelected) {
                val checkView = CheckView(context, colorAccent, dp(16f)).apply {
                    layoutParams = LinearLayout.LayoutParams(dpInt(16f), dpInt(16f)).apply {
                        marginStart = dpInt(10f)
                    }
                }
                row.addView(checkView)
            }

            listLayout.addView(
                row,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            )
        }

        scrollView.addView(
            listLayout,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )
        panel.addView(
            scrollView,
            FrameLayout.LayoutParams(targetW, ViewGroup.LayoutParams.WRAP_CONTENT)
        )
        wrapper.addView(
            panel,
            FrameLayout.LayoutParams(targetW, ViewGroup.LayoutParams.WRAP_CONTENT)
        )

        // Измеряем естественную высоту, чтобы решить — открывать вниз или вверх
        listLayout.measure(
            View.MeasureSpec.makeMeasureSpec(targetW, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        val naturalH = listLayout.measuredHeight
        val spaceBelow = (winH - anchorBottom - gapPx - safePx).coerceAtLeast(0)
        val spaceAbove = (anchorTop - gapPx - safePx).coerceAtLeast(0)
        val preferredH = min(naturalH, maxMenuH)
        val openAbove = spaceBelow < preferredH && spaceAbove > spaceBelow
        val availH = if (openAbove) spaceAbove else spaceBelow
        val finalH = min(naturalH, min(maxMenuH, availH.coerceAtLeast(dpInt(48f))))

        panel.layoutParams = FrameLayout.LayoutParams(targetW, finalH)

        var x = anchorLeft
        if (x + targetW > winW - safePx) x = winW - safePx - targetW
        if (x < safePx) x = safePx

        var y = if (openAbove) anchorTop - gapPx - finalH else anchorBottom + gapPx
        y = y.coerceIn(safePx, (winH - safePx - finalH).coerceAtLeast(safePx))

        val pw = PopupWindow(
            wrapper,
            targetW + shadowPad * 2,
            finalH + shadowPad * 2,
            true
        ).apply {
            isOutsideTouchable = true
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            animationStyle = 0
            setTouchInterceptor { _, ev ->
                if (ev.actionMasked == android.view.MotionEvent.ACTION_OUTSIDE) {
                    dismissAnimated()
                    true
                } else {
                    false
                }
            }
        }
        popup = pw

        // Точка масштабирования: сверху при открытии вниз, снизу при открытии вверх
        panel.pivotX = targetW / 2f
        panel.pivotY = if (openAbove) finalH.toFloat() else 0f
        panel.scaleX = 0.82f
        panel.scaleY = 0.82f
        panel.alpha = 0f

        pw.showAtLocation(anchor, Gravity.NO_GRAVITY, x - shadowPad, y - shadowPad)

        panel.animate()
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(DURATION_ENTER_SCALE)
            .setInterpolator(easingEnter)
            .start()

        panel.animate()
            .alpha(1f)
            .setDuration(DURATION_ENTER_ALPHA)
            .setInterpolator(linear)
            .start()

        return pw
    }

    private class CheckView(
        context: Context,
        accentColor: Int,
        private val iconSize: Float
    ) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = iconSize * 0.14f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            color = accentColor
        }

        override fun onDraw(canvas: Canvas) {
            val cx = width / 2f
            val cy = height / 2f
            val r = iconSize * 0.34f
            canvas.drawLine(cx - r * 0.85f, cy, cx - r * 0.15f, cy + r * 0.68f, paint)
            canvas.drawLine(cx - r * 0.15f, cy + r * 0.68f, cx + r * 0.9f, cy - r * 0.55f, paint)
        }
    }
}
