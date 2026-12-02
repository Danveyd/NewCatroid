package org.catrobat.catroid.content.bricks

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.graphics.drawable.Drawable
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.Spinner
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.thoughtworks.xstream.annotations.XStreamAlias
import org.catrobat.catroid.ProjectManager
import org.catrobat.catroid.R
import org.catrobat.catroid.common.Nameable
import org.catrobat.catroid.content.Scope
import org.catrobat.catroid.content.Sprite
import org.catrobat.catroid.content.actions.ScriptSequenceAction
import org.catrobat.catroid.content.bricks.brickspinner.BrickSpinner
import org.catrobat.catroid.content.bricks.brickspinner.NewOption
import org.catrobat.catroid.content.bricks.brickspinner.UserVariableBrickTextInputDialogBuilder
import org.catrobat.catroid.extensions.BrickMeta
import org.catrobat.catroid.extensions.DynamicExtensionAction
import org.catrobat.catroid.extensions.ExtensionManager
import org.catrobat.catroid.extensions.ExtensionManifest
import org.catrobat.catroid.extensions.ParamMeta
import org.catrobat.catroid.extensions.ParamType
import org.catrobat.catroid.formulaeditor.Formula
import org.catrobat.catroid.formulaeditor.FormulaSpannableStringBuilder
import org.catrobat.catroid.formulaeditor.UserVariable
import org.catrobat.catroid.ui.BrickLayout
import org.catrobat.catroid.ui.UiUtils
import java.io.File

@XStreamAlias("dynamicExtensionBrick")
class DynamicExtensionBrick : FormulaBrick, UserVariableBrickInterface {

    var extensionId: String = ""
    var extensionBrickId: String = ""
    var brickText: String = ""
    var methodName: String = ""
    var categoryColorHex: String = "#4CAF50"
    var paramMetas: ArrayList<ParamMeta> = ArrayList()

    @XStreamAlias("userVariable")
    private var boundVariable: UserVariable? = null

    @Transient private var variableSpinner: BrickSpinner<UserVariable>? = null

    companion object {
        private const val serialVersionUID = 1L
        private const val BASE_DYNAMIC_VIEW_ID = 0x7F0B0000

        fun applyNewLine(view: View, topPaddingDp: Int = 8) {
            val density = view.context.resources.displayMetrics.density
            val topPx = (topPaddingDp * density).toInt()

            view.setPadding(view.paddingLeft, topPx, view.paddingRight, view.paddingBottom)

            val lp = BrickLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )

            try {
                val field = lp.javaClass.getField("newLine")
                field.setBoolean(lp, true)
            } catch (e: Exception) {
                try {
                    val field = lp.javaClass.getDeclaredField("isNewLine")
                    field.isAccessible = true
                    field.setBoolean(lp, true)
                } catch (e2: Exception) {
                    try {
                        val method = lp.javaClass.getMethod("setNewLine", Boolean::class.javaPrimitiveType)
                        method.invoke(lp, true)
                    } catch (ignored: Exception) {}
                }
            }
            view.layoutParams = lp
        }

        fun getBrickFieldForIndex(index: Int): Brick.BrickField {
            return when {
                index in 0..9 -> Brick.BrickField.valueOf("CUSTOM_PARAM_${index + 1}")
                index in 10..26 -> Brick.BrickField.valueOf("VALUE_${index - 9}")
                index in 27..33 -> Brick.BrickField.valueOf("FORMULA_${index - 26}")
                index in 34..43 -> Brick.BrickField.valueOf("TEXT_${index - 33}")
                else -> Brick.BrickField.CUSTOM_PARAM_1
            }
        }

        fun createUnderlineDrawable(density: Float): Drawable {
            val strokeWidth = (1.5f * density).toInt().coerceAtLeast(1)
            return object : Drawable() {
                private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.WHITE
                    style = Paint.Style.STROKE
                    this.strokeWidth = strokeWidth.toFloat()
                }

                override fun draw(canvas: Canvas) {
                    val y = bounds.bottom - (strokeWidth / 2f)
                    canvas.drawLine(bounds.left.toFloat(), y, bounds.right.toFloat(), y, paint)
                }

                override fun setAlpha(alpha: Int) {
                    paint.alpha = alpha
                }

                override fun setColorFilter(colorFilter: ColorFilter?) {
                    paint.colorFilter = colorFilter
                }

                override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
            }
        }
    }

    constructor() : super()

    constructor(
        manifest: ExtensionManifest,
        meta: BrickMeta
    ) : super() {
        this.extensionId = manifest.id
        this.extensionBrickId = meta.id
        this.brickText = meta.text
        this.methodName = meta.methodName
        this.categoryColorHex = manifest.color
        this.paramMetas = ArrayList(meta.params)

        initDefaultFormulas()
    }

    private fun initDefaultFormulas() {
        for (i in paramMetas.indices) {
            val meta = paramMetas[i]
            if (meta.type != ParamType.VARIABLE) {
                val field = getBrickFieldForIndex(i)
                val formula = Formula(meta.defaultValue)
                formulaMap[field] = formula
            }
        }
    }

    private fun getSafeFormula(field: Brick.BrickField, defaultValue: String): Formula {
        if (formulaMap.containsKey(field)) {
            return formulaMap[field] ?: Formula(defaultValue)
        }
        val newFormula = Formula(defaultValue)
        formulaMap[field] = newFormula
        return newFormula
    }

    override fun getViewResource(): Int = R.layout.brick_dynamic_extension

    fun applyCustomColor(container: View) {
        try {
            val hex = if (isCommentedOut) "#7E8B9B" else categoryColorHex
            val color = Color.parseColor(hex)
            container.background?.mutate()?.setColorFilter(color, PorterDuff.Mode.MULTIPLY)
        } catch (ignored: Exception) {}
    }

    override fun highlightTextView(formulaField: Brick.FormulaField?) {
        if (formulaField == null) return
        val formulaTextField = getTextView(formulaField) ?: return
        val bg = formulaTextField.background
        if (bg != null) {
            try {
                bg.mutate().setColorFilter(
                    view.context.resources.getColor(R.color.brick_field_highlight),
                    PorterDuff.Mode.SRC_ATOP
                )
            } catch (ignored: Exception) {}
        }
    }

    override fun getView(context: Context): View {
        brickFieldToTextViewIdMap.clear()

        super.getView(context)

        if (paramMetas.isEmpty() && extensionId.isNotEmpty()) {
            val manifest = ExtensionManager.getExtensions().firstOrNull { it.id == extensionId }
            val meta = manifest?.bricks?.firstOrNull { it.id == extensionBrickId }
            if (meta != null) {
                paramMetas = ArrayList(meta.params)
                if (brickText.isEmpty()) brickText = meta.text
                if (methodName.isEmpty()) methodName = meta.methodName
            }
        }

        val density = context.resources.displayMetrics.density
        val brickLayout = view.findViewById<BrickLayout>(R.id.brick_dynamic_layout)
        applyCustomColor(brickLayout)

        while (brickLayout.childCount > 2) {
            brickLayout.removeViewAt(2)
        }

        val baseTitleView = view.findViewById<TextView>(R.id.brick_dynamic_title)

        val titleLines = brickText.split("\n")
        baseTitleView.text = titleLines[0]

        for (lineIdx in 1 until titleLines.size) {
            val lineText = titleLines[lineIdx].trim()
            if (lineText.isNotEmpty()) {
                val lineView = TextView(context).apply {
                    setTextAppearance(context, R.style.BrickText_SingleLine)
                    text = lineText
                }
                applyNewLine(lineView, 6)
                brickLayout.addView(lineView)
            }
        }

        val shouldPutParamsOnNewLine = paramMetas.size > 1 || brickText.contains("\n")

        for (i in paramMetas.indices) {
            val meta = paramMetas[i]

            val labelView = TextView(context).apply {
                setTextAppearance(context, R.style.BrickText_SingleLine)
                text = "${meta.name}:"
                setPadding(12, 0, 6, 0)
            }
            if (shouldPutParamsOnNewLine) {
                applyNewLine(labelView, 8)
            }
            brickLayout.addView(labelView)

            if (meta.type == ParamType.VARIABLE) {
                val spinnerView = Spinner(context).apply {
                    id = BASE_DYNAMIC_VIEW_ID + 1000 + i
                }
                brickLayout.addView(spinnerView)
                setupVariableSpinner(context, spinnerView)
            } else {
                val field = getBrickFieldForIndex(i)
                val fieldViewId = BASE_DYNAMIC_VIEW_ID + i

                val formula = getSafeFormula(field, meta.defaultValue)
                addAllowedBrickField(field, fieldViewId)
                formulaMap[field] = formula

                val valView = TextView(context).apply {
                    id = fieldViewId
                    setTextAppearance(context, R.style.BrickEditText)
                    background = createUnderlineDrawable(density)
                    setPadding(6, 0, 6, (3 * density).toInt())

                    val formulaString = formula.clone().getTrimmedFormulaString(context)
                    text = FormulaSpannableStringBuilder.buildSpannableFormulaString(context, formulaString, textSize)
                }

                brickLayout.addView(valView)
                valView.setOnClickListener(this)
            }
        }

        val ivIcon = view.findViewById<ImageView>(R.id.ivBrickIcon)
        if (ivIcon != null) {
            val project = ProjectManager.getInstance().currentProject
            val iconFile = File(project?.directory, "extensions/$extensionId/icon.png")
            if (iconFile.exists()) {
                val bitmap = getScaledIcon(iconFile)
                ivIcon.setImageBitmap(bitmap)
            } else {
                ivIcon.setImageResource(R.drawable.sdk_24px)
            }
        }

        return view
    }

    private fun setupVariableSpinner(context: Context, spinnerView: Spinner) {
        val sprite = ProjectManager.getInstance().currentSprite
        val items = ArrayList<Nameable>().apply {
            add(NewOption(context.getString(R.string.new_option)))
            if (sprite != null) addAll(sprite.userVariables)
            addAll(ProjectManager.getInstance().currentProject.userVariables)
            addAll(ProjectManager.getInstance().currentProject.multiplayerVariables)
        }

        variableSpinner = BrickSpinner(spinnerView.id, view, items)
        variableSpinner?.setOnItemSelectedListener(this)
        variableSpinner?.setSelection(boundVariable)
    }

    override fun getUserVariable(): UserVariable? = boundVariable

    override fun setUserVariable(userVariable: UserVariable?) {
        this.boundVariable = userVariable
    }

    override fun onItemSelected(spinnerId: Int?, item: UserVariable?) {
        boundVariable = item
    }

    override fun onNewOptionSelected(spinnerId: Int?) {
        val activity = UiUtils.getActivityFromView(view) as? AppCompatActivity ?: return
        val currentProject = ProjectManager.getInstance().currentProject
        val currentSprite = ProjectManager.getInstance().currentSprite

        val builder = UserVariableBrickTextInputDialogBuilder(
            currentProject, currentSprite, boundVariable, activity, variableSpinner
        )
        builder.show()
    }

    override fun onEditOptionSelected(spinnerId: Int?) {}
    override fun onStringOptionSelected(spinnerId: Int?, string: String?) {}

    override fun addActionToSequence(sprite: Sprite, sequence: ScriptSequenceAction) {
        val formulas = mutableListOf<Formula>()
        for (i in paramMetas.indices) {
            val meta = paramMetas[i]
            if (meta.type != ParamType.VARIABLE) {
                val field = getBrickFieldForIndex(i)
                val formula = getSafeFormula(field, meta.defaultValue)
                formulas.add(formula)
            } else {
                formulas.add(Formula(""))
            }
        }

        val manifest = ExtensionManager.getExtensions().firstOrNull { it.id == extensionId }
        val isAsync = manifest?.bricks?.firstOrNull { it.id == extensionBrickId }?.isAsync ?: false

        val action = DynamicExtensionAction(
            extensionId = extensionId,
            methodName = methodName,
            isAsync = isAsync,
            paramMetas = paramMetas,
            formulaArguments = formulas,
            outputVariable = boundVariable
        )

        val currentProject = ProjectManager.getInstance().currentProject
        action.scope = Scope(currentProject, sprite, sequence)

        sequence.addAction(action)
    }

    fun getScaledIcon(file: File, maxDim: Int = 128): android.graphics.Bitmap? {
        if (!file.exists()) return null
        try {
            val options = android.graphics.BitmapFactory.Options()
            options.inJustDecodeBounds = true
            android.graphics.BitmapFactory.decodeFile(file.absolutePath, options)

            var scale = 1
            while (options.outWidth / scale / 2 >= maxDim && options.outHeight / scale / 2 >= maxDim) {
                scale *= 2
            }

            val decodeOptions = android.graphics.BitmapFactory.Options()
            decodeOptions.inSampleSize = scale
            return android.graphics.BitmapFactory.decodeFile(file.absolutePath, decodeOptions)
        } catch (e: Exception) {
            return null
        }
    }
}
