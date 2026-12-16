package org.catrobat.catroid.ui.design

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.LayoutRes
import androidx.annotation.StringRes
import androidx.core.content.ContextCompat
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import org.catrobat.catroid.R

object NcBottomSheet {

    fun interface OnBindListener {
        fun onBind(contentView: View, dialog: BottomSheetDialog)
    }

    @JvmStatic
    fun show(
        activity: Activity,
        @StringRes titleRes: Int,
        @LayoutRes contentLayoutRes: Int,
        onBind: OnBindListener
    ): BottomSheetDialog {
        val dialog = BottomSheetDialog(activity)
        val density = activity.resources.displayMetrics.density
        val r28 = 28f * density

        val container = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, (10f * density).toInt(), 0, (16f * density).toInt())
            background = GradientDrawable().apply {
                setColor(ContextCompat.getColor(activity, R.color.nc_surface))
                cornerRadii = floatArrayOf(r28, r28, r28, r28, 0f, 0f, 0f, 0f)
            }
        }

        val handle = View(activity).apply {
            background = GradientDrawable().apply {
                setColor(ContextCompat.getColor(activity, R.color.nc_outline_field))
                cornerRadius = 100f * density
            }
            layoutParams = LinearLayout.LayoutParams(
                (38f * density).toInt(),
                (4f * density).toInt()
            ).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                bottomMargin = (14f * density).toInt()
            }
        }
        container.addView(handle)

        val titleView = TextView(activity).apply {
            setText(titleRes)
            setTextColor(ContextCompat.getColor(activity, R.color.nc_text_primary))
            textSize = 18f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setPadding(
                (20f * density).toInt(),
                0,
                (20f * density).toInt(),
                (12f * density).toInt()
            )
        }
        container.addView(titleView)

        val contentView = LayoutInflater.from(activity).inflate(contentLayoutRes, container, false)
        container.addView(contentView)

        val group = contentView.findViewWithTag<ViewGroup?>("nc_sheet_group")
        if (group != null) {
            MotionKit.applyExpressiveGroup(group, bgColorRes = R.color.nc_surface_elevated)
        }

        dialog.setContentView(container)
        dialog.setOnShowListener {
            val sheet = dialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
            sheet?.let {
                it.setBackgroundColor(Color.TRANSPARENT)
                val behavior = BottomSheetBehavior.from(it)
                behavior.skipCollapsed = true
                behavior.state = BottomSheetBehavior.STATE_EXPANDED
            }
        }

        onBind.onBind(contentView, dialog)
        dialog.show()
        return dialog
    }
}