package org.catrobat.catroid.extensions.ai

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.preference.PreferenceManager
import android.view.LayoutInflater
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import com.google.android.material.button.MaterialButton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.catrobat.catroid.R
import org.catrobat.catroid.extensions.ExtensionCompiler
import org.catrobat.catroid.extensions.ExtensionManager
import org.catrobat.catroid.extensions.ExtensionManifest
import org.catrobat.catroid.ide.DependencyManager
import org.catrobat.catroid.ui.SettingsActivity
import org.catrobat.catroid.utils.ToastUtil
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

object ExtensionAiDialog {

    fun show(
        context: Context,
        scope: CoroutineScope,
        projectDir: File,
        manifest: ExtensionManifest,
        onSuccess: () -> Unit
    ) {
        val extDir = File(projectDir, "extensions/${manifest.id}")
        val manifestFile = File(extDir, "manifest.json")
        val bridgeFile = ExtensionCompiler.getBridgeSourceFile(extDir, manifest.id)

        val dialogView = LayoutInflater.from(context).inflate(R.layout.dialog_ai_prompt, null)
        val tvTitle = dialogView.findViewById<TextView>(R.id.tvAiTitle)
        val tvActiveProvider = dialogView.findViewById<TextView>(R.id.tvActiveProvider)
        val btnOpenSettings = dialogView.findViewById<TextView>(R.id.btnOpenAiSettings)
        val etPrompt = dialogView.findViewById<EditText>(R.id.etAiPrompt)
        val progressBar = dialogView.findViewById<ProgressBar>(R.id.pbAiProgress)
        val tvStatus = dialogView.findViewById<TextView>(R.id.tvAiStatus)
        val btnCancel = dialogView.findViewById<MaterialButton>(R.id.btnAiCancel)
        val btnSubmit = dialogView.findViewById<MaterialButton>(R.id.btnAiSubmit)

        tvTitle.text = context.getString(R.string.ai_extension_dialog_title, manifest.name)
        val originalManifest: String?
        val originalBridge: String?
        try {
            originalManifest = if (manifestFile.isFile) manifestFile.readText() else null
            originalBridge = if (bridgeFile.isFile) bridgeFile.readText() else null
        } catch (e: Exception) {
            ToastUtil.showError(
                context,
                "Не удалось прочитать файлы расширения: ${e.message ?: e.javaClass.simpleName}"
            )
            return
        }

        // Same lock ExtensionCompiler uses when publishing classes.dex.
        // Rollback on close and publication must be atomic: either the old
        // files stay untouched, or the fully published new version stays.
        val publicationLock = ExtensionCompiler.publicationLockFor(extDir)
        val publishedSuccessfully = AtomicBoolean(false)
        // Set by the closing rollback; once sealed, late rollbacks from the
        // cancelled task must not overwrite files the user may already own
        // (e.g. an extension re-imported under the same id after closing).
        val rollbackSealed = AtomicBoolean(false)

        fun restoreOriginalFiles(sealOnRestore: Boolean = false) {
            synchronized(publicationLock) {
                if (publishedSuccessfully.get() || rollbackSealed.get()) return
                if (sealOnRestore) rollbackSealed.set(true)
                if (originalManifest == null) manifestFile.delete() else manifestFile.writeText(originalManifest)
                if (originalBridge == null) bridgeFile.delete() else bridgeFile.writeText(originalBridge)
            }
        }

        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        val providerTypeStr = prefs.getString(AiManager.PREF_AI_PROVIDER, AiProviderType.POLLINATIONS.name) ?: AiProviderType.POLLINATIONS.name
        val activeType = AiProviderType.fromString(providerTypeStr)
        val activeModel = prefs.getString(AiManager.PREF_AI_MODEL, activeType.defaultModel) ?: activeType.defaultModel
        tvActiveProvider.text = "ИИ: ${activeType.displayName} ($activeModel)"

        var aiJob: Job? = null

        val dialog = AlertDialog.Builder(context, R.style.Theme_NewCatroid_Dialog)
            .setView(dialogView)
            .setOnCancelListener {
                AiManager.cancelActiveCall()
                aiJob?.cancel()
                restoreOriginalFiles(sealOnRestore = true)
            }
            .create()

        dialog.setOnDismissListener {
            if (!publishedSuccessfully.get()) {
                AiManager.cancelActiveCall()
                aiJob?.cancel()
                restoreOriginalFiles(sealOnRestore = true)
            }
        }

        btnOpenSettings.setOnClickListener {
            AiManager.cancelActiveCall()
            // If publication already committed, do not cancel the task:
            // its result handling loads the new version into this process.
            if (!publishedSuccessfully.get()) {
                aiJob?.cancel()
                restoreOriginalFiles(sealOnRestore = true)
            }
            dialog.dismiss()
            val intent = Intent(context, SettingsActivity::class.java)
            context.startActivity(intent)
        }

        btnCancel.setOnClickListener {
            AiManager.cancelActiveCall()
            aiJob?.cancel()
            dialog.dismiss()
        }

        btnSubmit.setOnClickListener {
            val userPrompt = etPrompt.text.toString().trim()
            if (userPrompt.isEmpty()) {
                ToastUtil.showError(context, context.getString(R.string.ai_extension_prompt_empty))
                return@setOnClickListener
            }

            val apiKey = prefs.getString(AiManager.PREF_AI_API_KEY, "")?.trim() ?: ""
            if (apiKey.isEmpty() && activeType != AiProviderType.POLLINATIONS && activeType != AiProviderType.CUSTOM_SCRIPT) {
                ToastUtil.showError(context, "Укажите API-ключ в настройках для ${activeType.displayName}")
                val intent = Intent(context, SettingsActivity::class.java)
                context.startActivity(intent)
                dialog.dismiss()
                return@setOnClickListener
            }

            btnSubmit.isEnabled = false
            etPrompt.isEnabled = false
            progressBar.visibility = android.view.View.VISIBLE
            tvStatus.visibility = android.view.View.VISIBLE
            tvStatus.setTextColor(context.resources.getColor(R.color.accent))
            tvStatus.text = context.getString(R.string.ai_extension_status_thinking)

            aiJob = scope.launch(Dispatchers.Main) {
                var currentBridgeCode = if (bridgeFile.exists()) bridgeFile.readText() else ""
                var systemPrompt = ExtensionAiMerger.buildSystemPrompt(manifest, currentBridgeCode)
                var promptToSend = userPrompt
                var attempt = 0
                var isCompiled = false

                while (attempt < 2 && !isCompiled) {
                    attempt++
                    val result = AiManager.generate(context, systemPrompt, promptToSend)

                    if (result.isFailure) {
                        progressBar.visibility = android.view.View.GONE
                        tvStatus.setTextColor(Color.parseColor("#FF5252"))
                        tvStatus.text = result.exceptionOrNull()?.message ?: "Сбой генерации"
                        btnSubmit.isEnabled = true
                        etPrompt.isEnabled = true
                        return@launch
                    }

                    val aiResponseText = result.getOrNull() ?: ""
                    try {
                        tvStatus.text = context.getString(R.string.ai_extension_status_merging)

                        val (updatedManifest, updatedBridge) = ExtensionAiMerger.applyDelta(
                            manifest, currentBridgeCode, aiResponseText
                        )

                        if (aiJob?.isActive != true) {
                            restoreOriginalFiles()
                            return@launch
                        }

                        for (dep in updatedManifest.mavenDependencies) {
                            tvStatus.text = "Скачивание $dep..."
                            withContext(Dispatchers.IO) {
                                DependencyManager.downloadLibraryRecursive(
                                    context = context,
                                    projectPath = projectDir.absolutePath,
                                    libString = dep,
                                    recursive = updatedManifest.recursiveDependencies
                                ) { _, _ -> }
                            }
                        }

                        if (aiJob?.isActive != true) {
                            restoreOriginalFiles()
                            return@launch
                        }

                        manifestFile.writeText(updatedManifest.toJsonString())
                        bridgeFile.writeText(updatedBridge)

                        tvStatus.text = context.getString(R.string.ai_extension_status_compiling)
                        val compResult = withContext(Dispatchers.IO) {
                            ExtensionCompiler.compile(
                                context,
                                projectDir.absolutePath,
                                manifest.id,
                                shouldCancel = { aiJob?.isActive != true },
                                onPublished = { publishedSuccessfully.set(true) }
                            )
                        }

                        when (compResult) {
                            is ExtensionCompiler.CompilationResult.Success -> {
                                isCompiled = true
                                publishedSuccessfully.set(true)
                                ToastUtil.showSuccess(context, context.getString(R.string.ai_extension_status_success))
                                ExtensionManager.loadAllExtensions(context, projectDir.absolutePath)
                                dialog.dismiss()
                                onSuccess()
                            }
                            is ExtensionCompiler.CompilationResult.Error -> {
                                if (compResult.failureType == ExtensionCompiler.FailureType.CANCELLED) {
                                    restoreOriginalFiles()
                                    progressBar.visibility = android.view.View.GONE
                                    tvStatus.setTextColor(Color.parseColor("#FF5252"))
                                    tvStatus.text = compResult.message
                                    btnSubmit.isEnabled = true
                                    etPrompt.isEnabled = true
                                    return@launch
                                } else if (compResult.failureType == ExtensionCompiler.FailureType.SDK_INSTALLATION) {
                                    restoreOriginalFiles()
                                    progressBar.visibility = android.view.View.GONE
                                    tvStatus.setTextColor(Color.parseColor("#FF5252"))
                                    tvStatus.text = context.getString(
                                        R.string.ai_extension_status_compilation_error,
                                        compResult.message
                                    )
                                    btnSubmit.isEnabled = true
                                    etPrompt.isEnabled = true
                                    return@launch
                                } else if (attempt < 2) {
                                    tvStatus.text = "Автоисправление ошибки компиляции..."
                                    promptToSend = """
                                    При компиляции возникла ошибка ECJ:
                                    ${compResult.message}
                                    
                                    Исправь ошибку в Bridge.java и верни блок SEARCH/REPLACE или исправленный код.
                                    """.trimIndent()
                                    currentBridgeCode = updatedBridge
                                    systemPrompt = ExtensionAiMerger.buildSystemPrompt(updatedManifest, currentBridgeCode)
                                } else {
                                    restoreOriginalFiles()
                                    progressBar.visibility = android.view.View.GONE
                                    tvStatus.setTextColor(Color.parseColor("#FF5252"))
                                    tvStatus.text = context.getString(R.string.ai_extension_status_compilation_error, compResult.message)
                                    btnSubmit.isEnabled = true
                                    etPrompt.isEnabled = true
                                }
                            }
                        }
                    } catch (e: Exception) {
                        if (publishedSuccessfully.get()) {
                            // Publication committed atomically, but the task was
                            // cancelled before this coroutine could process the
                            // result (e.g. closing the dialog raced the rename).
                            // Accept the new version in this process instead of
                            // leaving it on disk only.
                            try {
                                ExtensionManager.loadAllExtensions(context, projectDir.absolutePath)
                                onSuccess()
                            } catch (ignored: Exception) {
                            }
                            return@launch
                        }
                        restoreOriginalFiles()
                        progressBar.visibility = android.view.View.GONE
                        tvStatus.setTextColor(Color.parseColor("#FF5252"))
                        tvStatus.text = context.getString(R.string.ai_extension_status_failure, e.message)
                        btnSubmit.isEnabled = true
                        etPrompt.isEnabled = true
                        return@launch
                    }
                }
            }
        }

        dialog.show()
    }

    private fun ExtensionManifest.toJsonString(): String {
        val tempFile = File.createTempFile("temp_manifest", ".json")
        saveToFile(tempFile)
        val text = tempFile.readText()
        tempFile.delete()
        return text
    }
}
