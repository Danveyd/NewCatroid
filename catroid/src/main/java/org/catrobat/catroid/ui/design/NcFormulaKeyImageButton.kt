package org.catrobat.catroid.ui.design

import android.content.Context
import android.util.AttributeSet
import androidx.appcompat.widget.AppCompatImageButton

class NcFormulaKeyImageButton @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = androidx.appcompat.R.attr.imageButtonStyle
) : AppCompatImageButton(context, attrs, defStyleAttr) {
    init {
        MotionKit.applySpringTouch(this, scaleDown = 0.92f, haptic = true)
    }
}