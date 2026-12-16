package org.catrobat.catroid.ui.design

import android.content.Context
import android.util.AttributeSet
import androidx.appcompat.widget.AppCompatButton

class NcFormulaKeyButton @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = androidx.appcompat.R.attr.buttonStyle
) : AppCompatButton(context, attrs, defStyleAttr) {
    init {
        MotionKit.applySpringTouch(this, scaleDown = 0.92f, haptic = true)
    }
}