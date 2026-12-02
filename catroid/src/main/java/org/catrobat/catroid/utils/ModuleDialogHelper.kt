package org.catrobat.catroid.utils

import android.app.Activity
import android.app.ProgressDialog
import android.preference.PreferenceManager
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.catrobat.catroid.BuildConfig
import org.catrobat.catroid.R
import java.io.File

object ModuleDialogHelper {
    private const val PREF_FIRST_LAUNCH_MODULES_SHOWN = "pref_first_launch_modules_shown_2_3_0"


    @JvmStatic
    fun showFirstLaunchDialogIfNeeded(activity: Activity) {
        if (BuildConfig.FEATURE_APK_GENERATOR_ENABLED) return
        val prefs = PreferenceManager.getDefaultSharedPreferences(activity)
        if (prefs.getBoolean(PREF_FIRST_LAUNCH_MODULES_SHOWN, false)) return

        prefs.edit().putBoolean(PREF_FIRST_LAUNCH_MODULES_SHOWN, true).apply()
        showModulesSelectionDialog(activity, isFirstLaunch = true)
    }


    @JvmStatic
    fun showModulesSelectionDialog(activity: Activity, isFirstLaunch: Boolean = false) {
        val allModules = ModuleManager.Module.values()
        val titles = allModules.map { mod ->
            val status = if (ModuleManager.isModuleInstalled(activity, mod)) {
                activity.getString(R.string.module_status_installed)
            } else {
                "~${mod.approxSizeMb} MB"
            }
            "${activity.getString(mod.titleRes)} ($status)\n${activity.getString(mod.descRes)}"
        }.toTypedArray()

        val checked = BooleanArray(allModules.size) { i ->
            ModuleManager.isModuleInstalled(activity, allModules[i])
        }

        val builder = AlertDialog.Builder(activity)
            .setTitle(if (isFirstLaunch) R.string.modules_first_launch_title else R.string.modules_settings_title)
            .setMultiChoiceItems(titles, checked) { _, which, isChecked ->
                checked[which] = isChecked
            }
            .setPositiveButton(R.string.button_apply) { _, _ ->
                val toDownload = mutableListOf<ModuleManager.Module>()
                for (i in allModules.indices) {
                    val mod = allModules[i]
                    val currentlyInstalled = ModuleManager.isModuleInstalled(activity, mod)
                    if (checked[i] && !currentlyInstalled) {
                        toDownload.add(mod)
                    } else if (!checked[i] && currentlyInstalled) {
                        ModuleManager.deleteModule(activity, mod)
                    }
                }
                if (toDownload.isNotEmpty()) {
                    startDownloadWithProgress(activity, toDownload, null)
                } else if (!isFirstLaunch) {
                    Toast.makeText(activity, R.string.modules_updated_toast, Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton(if (isFirstLaunch) R.string.modules_skip_btn else android.R.string.cancel, null)

        builder.show()
    }


    @JvmStatic
    fun checkProjectAndPromptDownload(
        activity: Activity,
        projectDir: File?,
        onReadyToLaunch: Runnable
    ) {
        if (projectDir == null || BuildConfig.FEATURE_APK_GENERATOR_ENABLED) {
            onReadyToLaunch.run()
            return
        }

        val missing = ModuleManager.getMissingModulesForProject(activity, projectDir)
        if (missing.isEmpty()) {
            onReadyToLaunch.run()
            return
        }

        val names = missing.joinToString("\n• ", prefix = "• ") {
            "${activity.getString(it.titleRes)} (~${it.approxSizeMb} MB)"
        }
        val msg = activity.getString(R.string.modules_missing_for_project_msg, names)

        AlertDialog.Builder(activity)
            .setTitle(R.string.modules_missing_for_project_title)
            .setMessage(msg)
            .setPositiveButton(R.string.button_download) { _, _ ->
                startDownloadWithProgress(activity, missing) { success ->
                    if (success) onReadyToLaunch.run()
                }
            }
            .setNeutralButton(R.string.modules_run_anyway_btn) { _, _ ->
                onReadyToLaunch.run()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    @JvmStatic
    fun startDownloadWithProgress(
        activity: Activity,
        modules: List<ModuleManager.Module>,
        onComplete: ((Boolean) -> Unit)?
    ) {
        val progressDialog = ProgressDialog(activity).apply {
            setTitle(activity.getString(R.string.modules_downloading_title))
            setMessage(activity.getString(R.string.modules_downloading_progress, 0))
            setProgressStyle(ProgressDialog.STYLE_HORIZONTAL)
            max = 100
            setCancelable(false)
            show()
        }

        CoroutineScope(Dispatchers.Main).launch {
            val success = ModuleManager.downloadAndInstallModules(activity, modules) { progress ->
                activity.runOnUiThread {
                    progressDialog.progress = progress
                    progressDialog.setMessage(activity.getString(R.string.modules_downloading_progress, progress))
                }
            }
            progressDialog.dismiss()
            if (success) {
                Toast.makeText(activity, R.string.modules_download_success, Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(activity, R.string.ai_download_failed, Toast.LENGTH_LONG).show()
            }
            onComplete?.invoke(success)
        }
    }
}