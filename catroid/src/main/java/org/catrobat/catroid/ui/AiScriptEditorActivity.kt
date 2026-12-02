package org.catrobat.catroid.ui

import android.graphics.Color
import android.os.Bundle
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.RelativeLayout
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.Toolbar
import androidx.core.content.ContextCompat
import com.google.android.material.floatingactionbutton.FloatingActionButton
import org.catrobat.catroid.ProjectManager
import org.catrobat.catroid.R
import org.catrobat.catroid.content.Project
import org.catrobat.catroid.content.Sprite
import org.catrobat.catroid.content.StartScript
import org.catrobat.catroid.extensions.ai.headless.HeadlessScriptRunner
import org.catrobat.catroid.ui.fragment.FormulaEditorFragment
import org.catrobat.catroid.ui.recyclerview.fragment.ScriptFragment
import java.io.File

class AiScriptEditorActivity : AppCompatActivity() {

    private var originalSprite: Sprite? = null
    private var originalProject: Project? = null
    private lateinit var aiSprite: Sprite
    private var scriptFragment: ScriptFragment? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val density = resources.displayMetrics.density

        originalProject = ProjectManager.getInstance().currentProject
        originalSprite = ProjectManager.getInstance().currentSprite

        aiSprite = HeadlessScriptRunner.loadOrCreateAiSprite(filesDir)
        if (aiSprite.scriptList.isEmpty()) {
            aiSprite.addScript(StartScript())
        }

        val aiProjectDir = File(filesDir, "global_ai_project").apply { mkdirs() }
        val dummyProject = ProjectManager.getInstance().currentProject ?: Project(this, "GLOBAL_AI_PROJECT").apply {
            try {
                val dirField = this.javaClass.getDeclaredField("directory")
                dirField.isAccessible = true
                dirField.set(this, aiProjectDir)
            } catch (ignored: Exception) {}
        }

        HeadlessScriptRunner.sanitizeUserData(aiSprite)

        for (v in dummyProject.userVariables) {
            if (v.value == null) v.value = ""
        }
        for (v in dummyProject.multiplayerVariables) {
            if (v.value == null) v.value = ""
        }

        ProjectManager.getInstance().currentProject = dummyProject
        ProjectManager.getInstance().currentSprite = aiSprite

        val rootLayout = FrameLayout(this).apply {
            setBackgroundColor(Color.parseColor("#121820"))
        }

        val toolbar = Toolbar(this).apply {
            id = R.id.toolbar
            setBackgroundColor(Color.parseColor("#1A232E"))
            setTitleTextColor(Color.WHITE)
            title = "Скрипт ИИ-провайдера"
            subtitle = "Вход: AI_PROMPT -> Выход: AI_RESPONSE"
            setSubtitleTextColor(Color.parseColor("#90CAF9"))
            setNavigationIcon(android.R.drawable.ic_menu_revert)
            setNavigationOnClickListener { onBackPressed() }
        }

        val fragmentContainer = FrameLayout(this).apply {
            id = R.id.fragment_container
        }

        val mainContent = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(toolbar)
            addView(fragmentContainer, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            ))
        }
        rootLayout.addView(mainContent)

        val fabContainer = RelativeLayout(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        val fabSizePx = (60 * density).toInt()
        val marginPx = (16 * density).toInt()

        val addFab = FloatingActionButton(this).apply {
            id = R.id.button_add
            customSize = fabSizePx
            compatElevation = 6 * density
            backgroundTintList = ContextCompat.getColorStateList(this@AiScriptEditorActivity, R.color.accent)
            setImageDrawable(ContextCompat.getDrawable(this@AiScriptEditorActivity, R.drawable.ic_plus))
            setSupportImageTintList(ContextCompat.getColorStateList(this@AiScriptEditorActivity, R.color.toolbar_background))
            setOnClickListener {
                val currentFrag = supportFragmentManager.findFragmentById(R.id.fragment_container)
                if (currentFrag is ScriptFragment) {
                    currentFrag.handleAddButton()
                }
            }
        }

        val addParams = RelativeLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            addRule(RelativeLayout.ALIGN_PARENT_BOTTOM)
            addRule(RelativeLayout.ALIGN_PARENT_END)
            setMargins(marginPx, marginPx, marginPx, marginPx)
        }
        fabContainer.addView(addFab, addParams)

        rootLayout.addView(fabContainer)
        setContentView(rootLayout)

        val fragment = ScriptFragment()
        scriptFragment = fragment
        supportFragmentManager.beginTransaction()
            .replace(R.id.fragment_container, fragment, ScriptFragment.TAG)
            .commit()
    }

    override fun onBackPressed() {
        val currentFrag = supportFragmentManager.findFragmentByTag(FormulaEditorFragment.FORMULA_EDITOR_FRAGMENT_TAG)
            ?: supportFragmentManager.findFragmentById(R.id.fragment_container)

        if (currentFrag is FormulaEditorFragment) {
            currentFrag.endFormulaEditor()
            scriptFragment?.notifyDataSetChanged()
            return
        }

        if (supportFragmentManager.backStackEntryCount > 0) {
            supportFragmentManager.popBackStack()
            return
        }

        HeadlessScriptRunner.saveAiSprite(filesDir, aiSprite)
        Toast.makeText(this, "Скрипт ИИ сохранен!", Toast.LENGTH_SHORT).show()
        super.onBackPressed()
    }

    override fun onResume() {
        super.onResume()
        HeadlessScriptRunner.sanitizeUserData(aiSprite)
        ProjectManager.getInstance().currentProject?.let { proj ->
            for (v in proj.userVariables) {
                if (v.value == null) v.value = ""
            }
            for (v in proj.multiplayerVariables) {
                if (v.value == null) v.value = ""
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        ProjectManager.getInstance().currentProject = originalProject
        ProjectManager.getInstance().currentSprite = originalSprite
    }
}
