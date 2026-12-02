package org.catrobat.catroid.extensions

import android.content.Context
import android.util.Log
import org.catrobat.catroid.content.bricks.Brick
import org.catrobat.catroid.content.bricks.DynamicExtensionBrick
import org.catrobat.catroid.formulaeditor.CustomFormula
import org.catrobat.catroid.formulaeditor.CustomFormulaManager
import org.catrobat.catroid.formulaeditor.InternTokenType
import org.catrobat.catroid.ide.DependencyManager
import java.io.File

object ExtensionManager {
    private const val TAG = "ExtensionManager"

    private val installedExtensions = mutableMapOf<String, ExtensionManifest>()

    fun loadAllExtensions(context: Context, projectPath: String) {
        installedExtensions.clear()
        val extensionsDir = File(projectPath, "extensions")
        if (!extensionsDir.exists()) return

        val extFolders = extensionsDir.listFiles { f -> f.isDirectory } ?: return

        for (folder in extFolders) {
            val manifestFile = File(folder, "manifest.json")
            val manifest = ExtensionManifest.loadFromFile(manifestFile) ?: continue

            installedExtensions[manifest.id] = manifest

            val dexFile = File(folder, "classes.dex")
            val libs = DependencyManager.getLibraries(projectPath)

            if (dexFile.exists()) {
                val success = ExtensionRuntime.initExtension(context, manifest.id, dexFile, libs, null)
                if (success) {
                    registerFormulas(manifest)
                }
            } else {
                Log.w(TAG, "classes.dex not found for ${manifest.id}, needs compilation")
            }
        }
    }

    private fun registerFormulas(manifest: ExtensionManifest) {
        CustomFormulaManager.removeFormulasByOwner(manifest.id)

        for (formulaMeta in manifest.formulas) {
            val defaultValues = formulaMeta.params.map { it.defaultValue }
            val defaultTypes = formulaMeta.params.map {
                if (it.type == ParamType.NUMBER) InternTokenType.NUMBER else InternTokenType.STRING
            }

            val customFormula = CustomFormula(
                uniqueName = formulaMeta.name,
                displayName = formulaMeta.displayText,
                paramCount = formulaMeta.params.size,
                defaultParamValues = defaultValues,
                defaultParamTypes = defaultTypes,
                lunoFunctionName = "",
                ownerLibraryId = manifest.id,
                isJavaExtension = true,
                javaMethodName = formulaMeta.methodName,
                categoryName = manifest.name
            )

            CustomFormulaManager.addFormula(customFormula)
        }
    }

    fun getExtensions(): List<ExtensionManifest> = installedExtensions.values.toList()

    fun findExtensionByName(name: String): ExtensionManifest? {
        return installedExtensions.values.firstOrNull { it.name.equals(name, ignoreCase = true) }
    }

    fun getBricksForExtension(extensionName: String): List<Brick> {
        val ext = findExtensionByName(extensionName) ?: return emptyList()
        return ext.bricks.map { DynamicExtensionBrick(ext, it) }
    }
}
