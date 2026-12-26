package org.catrobat.catroid.extensions

import android.content.Context
import android.util.Log
import org.catrobat.catroid.R
import org.catrobat.catroid.ide.AndroidECJ
import org.catrobat.catroid.ide.DependencyManager
import org.catrobat.catroid.ide.DownloadStatus
import org.catrobat.catroid.ide.IdeSettings
import org.catrobat.catroid.ide.ProjectManager as IdeProjectManager
import org.catrobat.catroid.ide.SdkManager
import org.catrobat.catroid.ide.ScriptExecutor
import java.io.File

object ExtensionCompiler {

    private const val TAG = "ExtensionCompiler"

    private val publicationLocks = mutableMapOf<String, Any>()

    /**
     * Lock guarding publication of `classes.dex` for one extension directory.
     * Callers that replace the extension files (AI dialog rollback, import)
     * must hold the same lock so a stale compilation cannot publish a DEX
     * for files it no longer owns.
     */
    fun publicationLockFor(extDir: File): Any {
        val key = extDir.canonicalFile.path
        return synchronized(publicationLocks) {
            publicationLocks.getOrPut(key) { Any() }
        }
    }

    fun getBridgeSourceFile(extDir: File, extensionId: String): File {
        val pkgDir = File(extDir, "src/org/catrobat/catroid/generated/$extensionId")
        pkgDir.mkdirs()
        return File(pkgDir, "Bridge.java")
    }

    fun compile(
        context: Context,
        projectPath: String,
        extensionId: String,
        onSdkProgress: (String) -> Unit = {},
        shouldCancel: () -> Boolean = { false },
        onPublished: () -> Unit = {}
    ): CompilationResult {
        val extDir = File(projectPath, "extensions/$extensionId")
        val srcDir = File(extDir, "src")
        val bridgeFile = getBridgeSourceFile(extDir, extensionId)
        val dexOutFile = File(extDir, "classes.dex")
        val manifestFile = File(extDir, "manifest.json")
        var bridgeSnapshot: String? = null
        var manifestSnapshot: String? = null

        Log.i(TAG, "================ [КОМПИЛЯЦИЯ РАСШИРЕНИЯ $extensionId] ================")

        if (!bridgeFile.exists()) {
            val err = "Bridge.java не найден в ${bridgeFile.absolutePath}"
            Log.e(TAG, err)
            return CompilationResult.Error(err)
        }

        val targetSdk = try {
            val config = IdeProjectManager.loadConfig(projectPath)
            config.targetSdk
        } catch (e: Exception) {
            33
        }

        var bootJar = IdeSettings.getAndroidJar(context, targetSdk)

        if (!SdkManager.isPlatformInstalled(context, targetSdk)) {
            var downloadError: String? = null
            val downloaded = SdkManager.downloadPlatform(context, targetSdk) { message, status ->
                onSdkProgress(message)
                if (status is DownloadStatus.Error) {
                    downloadError = status.message
                }
            }
            bootJar = IdeSettings.getAndroidJar(context, targetSdk)
            if (!downloaded || !SdkManager.isPlatformInstalled(context, targetSdk)) {
                val detail = downloadError ?: context.getString(R.string.sdk_api_not_found, targetSdk)
                val error = context.getString(R.string.se_sdk_download_failed, targetSdk, detail)
                Log.e(TAG, error)
                return CompilationResult.Error(error, FailureType.SDK_INSTALLATION)
            }
        }

        val sdkClasspathJars = PluginSdkManager.getSdkClasspathJars(context)
        Log.i(TAG, "Подключено SDK библиотек: ${sdkClasspathJars.size}")
        sdkClasspathJars.forEach { Log.i(TAG, " -> SDK: ${it.name} (${it.length()} байт)") }

        val userMavenLibs = DependencyManager.getLibraries(projectPath)
        Log.i(TAG, "Подключено Maven библиотек: ${userMavenLibs.size}")

        val allEcjClasspath = mutableListOf<File>().apply {
            addAll(sdkClasspathJars)
            addAll(userMavenLibs)
        }

        val stubsJar = sdkClasspathJars.firstOrNull { it.name == "core-lambda-stubs.jar" } ?: bootJar
        val classesDir = File(context.codeCacheDir, "ecj_ext_${extensionId}_${System.currentTimeMillis()}").apply { mkdirs() }

        try {
            bridgeSnapshot = bridgeFile.readText()
            manifestSnapshot = if (manifestFile.isFile) manifestFile.readText() else null
            Log.i(TAG, "Запуск ECJ с полным Catroid & LibGDX classpath...")
            val classBytesMap = AndroidECJ.compileDirectory(srcDir, allEcjClasspath, bootJar, stubsJar)

            Log.i(TAG, "ECJ скомпилировал классов: ${classBytesMap.size}")
            for ((relPath, bytes) in classBytesMap) {
                val classFile = File(classesDir, relPath)
                classFile.parentFile?.mkdirs()
                classFile.writeBytes(bytes)
            }

            val tempDexDir = File(context.codeCacheDir, "d8_ext_${extensionId}_${System.currentTimeMillis()}").apply { mkdirs() }
            val classFiles = classesDir.walkTopDown().filter { it.extension == "class" }.toList()

            val d8ProgramFiles = mutableListOf<File>().apply {
                addAll(classFiles)
                addAll(userMavenLibs.filter { it.exists() && it.extension == "jar" })
            }

            Log.i(TAG, "Запуск D8...")
            ScriptExecutor.runD8(
                context = context,
                inputFiles = d8ProgramFiles,
                libraries = sdkClasspathJars,
                outputFolder = tempDexDir,
                minApi = 26,
                isRelease = false,
                targetApi = targetSdk
            )

            val generatedDex = File(tempDexDir, "classes.dex")
            if (!generatedDex.exists()) {
                return CompilationResult.Error("D8 не сгенерировал classes.dex")
            }

            val publishTemp = File(extDir, "classes.dex.tmp")
            var cancelled = false
            var publishFailed = false
            // The cancellation/snapshot checks, the publication itself and the
            // onPublished callback must be atomic with respect to rollbacks or
            // imports replacing this extension's files (same lock, see
            // publicationLockFor). Otherwise a cancelled compilation could
            // publish a new classes.dex for files that were already restored
            // or replaced under the same extension id.
            synchronized(publicationLockFor(extDir)) {
                if (shouldCancel() ||
                    (bridgeSnapshot != null && (!bridgeFile.isFile || bridgeFile.readText() != bridgeSnapshot)) ||
                    manifestSnapshot != manifestFile.takeIf { it.isFile }?.readText()
                ) {
                    // Delete under the lock: this temp file name is shared by
                    // all publications for this extension, so deleting it
                    // outside the lock could remove the next publication's
                    // temp file.
                    publishTemp.delete()
                    cancelled = true
                } else {
                    publishTemp.delete()
                    generatedDex.copyTo(publishTemp, overwrite = true)
                    if (!publishTemp.renameTo(dexOutFile)) {
                        publishTemp.delete()
                        publishFailed = true
                    } else {
                        onPublished()
                    }
                }
            }
            if (cancelled) {
                tempDexDir.deleteRecursively()
                return CompilationResult.Error(
                    "Компиляция отменена",
                    FailureType.CANCELLED
                )
            }
            if (publishFailed) {
                tempDexDir.deleteRecursively()
                return CompilationResult.Error("Не удалось атомарно опубликовать classes.dex")
            }
            tempDexDir.deleteRecursively()

            Log.i(TAG, "Сборка успешна! classes.dex готов (${dexOutFile.length()} байт)")
            return CompilationResult.Success(dexOutFile)

        } catch (e: Throwable) {
            val errorDetails = e.message ?: e.toString()
            Log.e(TAG, "Ошибка компиляции: $errorDetails", e)
            return CompilationResult.Error(errorDetails)
        } finally {
            classesDir.deleteRecursively()
        }
    }

    sealed class CompilationResult {
        data class Success(val dexFile: File) : CompilationResult()
        data class Error(
            val message: String,
            val failureType: FailureType = FailureType.SOURCE_COMPILATION
        ) : CompilationResult()
    }

    enum class FailureType {
        SOURCE_COMPILATION,
        SDK_INSTALLATION,
        CANCELLED
    }
}
