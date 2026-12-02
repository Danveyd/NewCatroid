package org.catrobat.catroid.utils

import android.content.Context
import android.os.Build
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.catrobat.catroid.R
import org.catrobat.catroid.apkbuild.ProjectScanner
import org.catrobat.catroid.apkbuild.TemplateManager
import org.catrobat.catroid.ui.MainMenuActivity
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

object ModuleManager {
    private const val TAG = "ModuleManager"

    enum class Module(
        val id: String,
        val titleRes: Int,
        val descRes: Int,
        val approxSizeMb: Int,
        val markerFile: String
    ) {
        PYTHON(
            id = "python",
            titleRes = R.string.module_python_title,
            descRes = R.string.module_python_desc,
            approxSizeMb = 45,
            markerFile = "lib/libpython3.12.so"
        ),
        QEMU(
            id = "qemu",
            titleRes = R.string.module_qemu_title,
            descRes = R.string.module_qemu_desc,
            approxSizeMb = 35,
            markerFile = "assets/qemu_x86_64/qemu-system-x86_64"
        ),
        ONNX(
            id = "onnx",
            titleRes = R.string.module_onnx_title,
            descRes = R.string.module_onnx_desc,
            approxSizeMb = 15,
            markerFile = "lib/libonnxruntime.so"
        ),
        MNN(
            id = "mnn",
            titleRes = R.string.module_mnn_title,
            descRes = R.string.module_mnn_desc,
            approxSizeMb = 20,
            markerFile = "lib/libMNN.so"
        ),
        COMPILER(
            id = "compiler",
            titleRes = R.string.module_compiler_title,
            descRes = R.string.module_compiler_desc,
            approxSizeMb = 18,
            markerFile = "assets/gdx.jar"
        );
    }

    fun getModulesRootDir(context: Context): File =
        File(context.filesDir, "installed_modules").apply { mkdirs() }

    fun getModuleDir(context: Context, module: Module): File =
        File(getModulesRootDir(context), module.id)

    fun getModuleLibDir(context: Context, module: Module): File =
        File(getModuleDir(context, module), "lib")

    fun getModuleAssetsDir(context: Context, module: Module): File =
        File(getModuleDir(context, module), "assets")

    @JvmStatic
    fun isModuleInstalled(context: Context, module: Module): Boolean {
        val nativeLibDir = File(context.applicationInfo.nativeLibraryDir)
        when (module) {
            Module.PYTHON -> if (File(nativeLibDir, "libpython3.12.so").exists()) return true
            Module.ONNX -> if (File(nativeLibDir, "libonnxruntime.so").exists()) return true
            Module.MNN -> if (File(nativeLibDir, "libMNN.so").exists()) return true
            Module.QEMU -> {
                val hasAsset = try {
                    context.assets.list("qemu_x86_64")?.isNotEmpty() == true
                } catch (e: Exception) { false }
                if (hasAsset) return true
            }
            Module.COMPILER -> {
                val hasJar = try {
                    context.assets.open("gdx.jar").close()
                    true
                } catch (e: Exception) { false }
                if (hasJar) return true
            }
        }
        return File(getModuleDir(context, module), module.markerFile).exists()
    }

    @JvmStatic
    fun getMissingModulesForProject(context: Context, projectDir: File): List<Module> {
        val scan = ProjectScanner.scanProject(projectDir)
        val missing = mutableListOf<Module>()
        if (scan.hasPython && !isModuleInstalled(context, Module.PYTHON)) missing.add(Module.PYTHON)
        if (scan.hasQemu && !isModuleInstalled(context, Module.QEMU)) missing.add(Module.QEMU)
        if (scan.hasOnnx && !isModuleInstalled(context, Module.ONNX)) missing.add(Module.ONNX)
        if (scan.hasCompiler && !isModuleInstalled(context, Module.COMPILER)) missing.add(Module.COMPILER)
        return missing
    }

    @JvmStatic
    fun deleteModule(context: Context, module: Module): Boolean {
        val dir = getModuleDir(context, module)
        return if (dir.exists()) dir.deleteRecursively() else true
    }

    private fun belongsToModule(entryName: String, module: Module, abi: String): Boolean {
        val libPrefix = "lib/$abi/"
        return when (module) {
            Module.PYTHON -> {
                entryName.startsWith("assets/python3.12/") ||
                        entryName.startsWith("assets/default_pylibs/") ||
                        (entryName.startsWith(libPrefix) && (
                                entryName.endsWith("libpython3.12.so") ||
                                        entryName.endsWith("libopenblas.so") ||
                                        entryName.endsWith("libcrypto.so") ||
                                        entryName.endsWith("libssl.so") ||
                                        entryName.endsWith("libz.so") ||
                                        entryName.endsWith("libexpat.so") ||
                                        entryName.endsWith("libjpeg.so") ||
                                        entryName.endsWith("libpng.so")
                                ))
            }
            Module.QEMU -> {
                entryName.startsWith("assets/qemu_x86_64/") ||
                        (entryName.startsWith(libPrefix) && (
                                entryName.contains("vnc") ||
                                        entryName.endsWith("libcrypto.so") ||
                                        entryName.endsWith("libssl.so") ||
                                        entryName.endsWith("libz.so") ||
                                        entryName.endsWith("libjpeg.so") ||
                                        entryName.endsWith("libpng.so")
                                ))
            }
            Module.ONNX -> {
                entryName.startsWith(libPrefix) && (
                        entryName.endsWith("libonnxruntime.so") ||
                                entryName.endsWith("libonnxruntime4j_jni.so")
                        )
            }
            Module.MNN -> {
                entryName.startsWith(libPrefix) && (
                        entryName.contains("libMNN") ||
                                entryName.endsWith("libmnncore.so") ||
                                entryName.endsWith("libllm.so")
                        )
            }
            Module.COMPILER -> {
                (entryName.startsWith("assets/") && (entryName.endsWith(".jar") || entryName.endsWith(".aar"))) ||
                        (entryName.startsWith(libPrefix) && entryName.endsWith("libquickjs.so"))
            }
        }
    }

    private fun isTemplateApkIntact(apkFile: File): Boolean {
        if (!apkFile.exists() || apkFile.length() < 50_000_000L) return false
        return try {
            ZipFile(apkFile).use { zip ->
                zip.getEntry("lib/arm64-v8a/libpython3.12.so") != null &&
                        zip.getEntry("assets/qemu_x86_64/qemu-system-x86_64") != null
            }
        } catch (e: Exception) {
            false
        }
    }

    suspend fun downloadAndInstallModules(
        context: Context,
        modules: List<Module>,
        onProgress: (Int) -> Unit
    ): Boolean = withContext(Dispatchers.IO) {
        if (modules.isEmpty()) return@withContext true

        try {
            withContext(Dispatchers.Main) { onProgress(2) }
            val templates = TemplateManager.fetchAvailableTemplates()
            val latest = templates.firstOrNull() ?: return@withContext false

            val cachedFile = File(context.cacheDir, "templates/${latest.fileName}")
            if (cachedFile.exists() && !isTemplateApkIntact(cachedFile)) {
                Log.w(TAG, "Cached template APK was modified or incomplete. Deleting to re-download...")
                cachedFile.delete()
            }

            val templateApk = TemplateManager.downloadTemplate(
                context = context,
                downloadUrl = latest.downloadUrl,
                fileName = latest.fileName,
                onProgress = { dlProgress ->
                    val scaled = (dlProgress * 0.75).toInt()
                    onProgress(scaled)
                }
            ) ?: return@withContext false

            val abi = if (Build.SUPPORTED_ABIS.contains("arm64-v8a")) "arm64-v8a" else Build.SUPPORTED_ABIS[0]

            ZipFile(templateApk).use { zip ->
                val allEntries = zip.entries().toList()

                modules.forEachIndexed { index, module ->
                    val targetDir = getModuleDir(context, module)
                    if (targetDir.exists()) targetDir.deleteRecursively()
                    targetDir.mkdirs()

                    val matchingEntries = allEntries.filter { !it.isDirectory && belongsToModule(it.name, module, abi) }
                    Log.i(TAG, "Extracting ${matchingEntries.size} files for module ${module.id}...")

                    if (matchingEntries.isEmpty()) {
                        Log.e(TAG, "No files found in template APK for module ${module.id}!")
                        return@withContext false
                    }

                    matchingEntries.forEachIndexed { fileIdx, entry ->
                        val name = entry.name
                        val relativePath = if (name.startsWith("lib/$abi/")) {
                            "lib/" + name.substringAfter("lib/$abi/")
                        } else {
                            name
                        }
                        val outFile = File(targetDir, relativePath)
                        outFile.parentFile?.mkdirs()

                        zip.getInputStream(entry).use { input ->
                            FileOutputStream(outFile).use { output ->
                                input.copyTo(output)
                            }
                        }
                        if (outFile.name.endsWith(".so") || outFile.name.startsWith("qemu-")) {
                            outFile.setReadable(true, false)
                            outFile.setExecutable(true, false)
                        }

                        if (fileIdx % 25 == 0) {
                            val moduleBaseProgress = 75 + ((index * 25) / modules.size)
                            val fileProgress = ((fileIdx * (25 / modules.size)) / matchingEntries.size)
                            onProgress(moduleBaseProgress + fileProgress)
                        }
                    }

                    NativeLibraryManager.loadModuleLibraries(context, module)

                    if (module == Module.PYTHON) {
                        MainMenuActivity.pythonEngine?.initialize()
                    }
                }
            }

            withContext(Dispatchers.Main) { onProgress(100) }
            return@withContext modules.all { isModuleInstalled(context, it) }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to install modules", e)
            return@withContext false
        }
    }
}