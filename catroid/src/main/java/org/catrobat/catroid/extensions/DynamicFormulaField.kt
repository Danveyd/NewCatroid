package org.catrobat.catroid.content.bricks

import com.thoughtworks.xstream.annotations.XStreamAlias

@XStreamAlias("dynamicFormulaField")
data class DynamicFormulaField(
    val paramIndex: Int,
    val paramName: String
) : Brick.FormulaField {
    override fun toString(): String = "PARAM_${paramIndex}_$paramName"
}
