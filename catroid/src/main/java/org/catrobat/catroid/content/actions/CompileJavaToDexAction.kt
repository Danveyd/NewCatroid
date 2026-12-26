package org.catrobat.catroid.content.actions

import com.badlogic.gdx.scenes.scene2d.Action
import com.android.tools.r8.D8
import com.android.tools.r8.D8Command
import com.android.tools.r8.OutputMode
import org.catrobat.catroid.CatroidApplication
import org.catrobat.catroid.R
import org.catrobat.catroid.content.Scope
import org.catrobat.catroid.formulaeditor.Formula
import org.catrobat.catroid.formulaeditor.UserVariable
import org.catrobat.catroid.ide.AndroidECJ
import org.catrobat.catroid.ide.DownloadStatus
import org.catrobat.catroid.ide.IdeSettings
import org.catrobat.catroid.ide.SdkManager
import java.io.File
import java.util.UUID
import kotlin.concurrent.thread

class CompileJavaToDexAction : Action() {
    var scope: Scope? = null
    var srcFolder: Formula? = null
    var destDexFile: Formula? = null

    private var started = false
    @Volatile private var finished = false
    private val runLock = Any()
    private var compileGeneration = 0

    override fun act(delta: Float): Boolean {
        if (!started) {
            started = true
            runAsyncCompile()
        }
        return finished
    }

    private fun runAsyncCompile() {
        val generation = synchronized(runLock) {
            ++compileGeneration
        }
        thread(start = true) {
            val context = CatroidApplication.getAppContext()
            var tempSrcDirRef: File? = null
            var tempClassesDirRef: File? = null
            var tempDexDirRef: File? = null
            try {
                if (!isGenerationActive(generation)) return@thread
                val projectDir = scope?.project?.filesDir ?: return@thread

                val srcPathStr = srcFolder?.interpretString(scope) ?: ""
                val destPathStr = destDexFile?.interpretString(scope) ?: "classes.dex"

                val projectCanonical = projectDir.canonicalFile
                val destFile = File(projectCanonical, destPathStr).canonicalFile
                if (destFile != projectCanonical &&
                    !destFile.path.startsWith(projectCanonical.path + File.separator)
                ) {
                    throw SecurityException("Destination outside the project directory")
                }

                val cacheDir = context.codeCacheDir
                // Unique per run: millisecond names could collide between
                // concurrent compilations, letting one run read or delete
                // another run's working files.
                val tempRunId = "${System.currentTimeMillis()}_${UUID.randomUUID()}"
                val tempSrcDir = File(cacheDir, "compile_temp_src_$tempRunId")
                    .apply { mkdirs() }.also { tempSrcDirRef = it }
                val tempClassesDir = File(cacheDir, "compile_temp_classes_$tempRunId")
                    .apply { mkdirs() }.also { tempClassesDirRef = it }
                val tempDexDir = File(cacheDir, "compile_temp_dex_$tempRunId")
                    .apply { mkdirs() }.also { tempDexDirRef = it }

                val javaFilesToCopy = if (srcPathStr.trim().isNotEmpty()) {
                    srcPathStr.split(",").map { it.trim() }.filter { it.isNotEmpty() }
                        .map { File(projectCanonical, it) }
                } else {
                    projectCanonical.listFiles()?.filter { it.isFile && it.extension == "java" } ?: emptyList()
                }

                for (file in javaFilesToCopy) {
                    val canonicalFile = file.canonicalFile
                    if (canonicalFile == projectCanonical ||
                        !canonicalFile.path.startsWith(projectCanonical.path + File.separator)
                    ) {
                        throw SecurityException("Source file outside the project directory: ${file.path}")
                    }
                }

                if (javaFilesToCopy.isEmpty()) {
                    synchronized(runLock) {
                        if (compileGeneration == generation) {
                            errorVariable?.value = "Request failed: No .java files found to compile"
                        }
                    }
                    return@thread
                }

                for (file in javaFilesToCopy) {
                    if (file.exists() && file.extension == "java") {
                        file.copyTo(File(tempSrcDir, file.name), overwrite = true)
                    }
                }

                val compilerAssetsDir = org.catrobat.catroid.utils.ModuleManager.getModuleAssetsDir(
                    context, org.catrobat.catroid.utils.ModuleManager.Module.COMPILER
                )

                val targetApi = 34
                val androidJar = IdeSettings.getAndroidJar(context, targetApi)
                if (!SdkManager.isPlatformInstalled(context, targetApi)) {
                    if (!isGenerationActive(generation)) return@thread
                    var sdkError: String? = null
                    val installed = SdkManager.downloadPlatform(context, targetApi) { _, status ->
                        if (status is DownloadStatus.Error) sdkError = status.message
                    }
                    if (!installed || !SdkManager.isPlatformInstalled(context, targetApi)) {
                        throw IllegalStateException(sdkError ?: context.getString(R.string.se_sdk_not_found, targetApi))
                    }
                }
                if (!isGenerationActive(generation)) return@thread
                var lambdaStubs = File(compilerAssetsDir, "core-lambda-stubs.jar")
                if (!lambdaStubs.exists()) {
                    lambdaStubs = File(context.filesDir, "core-lambda-stubs.jar")
                    if (!lambdaStubs.exists()) {
                        context.assets.open("core-lambda-stubs.jar").use { input ->
                            lambdaStubs.outputStream().use { output -> input.copyTo(output) }
                        }
                    }
                }

                val libraries = mutableListOf(androidJar)
                val jarNames = listOf(
                    "app-classes.jar", "gdx.jar", "xstream.jar",
                    "koin-core.jar", "fragment.jar", "activity.jar", "core.jar"
                )
                for (jarName in jarNames) {
                    val modJar = File(compilerAssetsDir, jarName)
                    val localJar = File(context.filesDir, jarName)
                    if (modJar.exists()) {
                        libraries.add(modJar)
                    } else if (localJar.exists()) {
                        libraries.add(localJar)
                    }
                }


                val projectLibsDir = File(projectDir, "libs")
                if (projectLibsDir.exists()) {
                    projectLibsDir.listFiles()?.filter { it.isFile && it.extension == "jar" }?.forEach {
                        libraries.add(it)
                    }
                }

                val compiledClasses = AndroidECJ.compileDirectory(
                    srcDir = tempSrcDir,
                    libraries = libraries,
                    bootJar = androidJar,
                    stubsJar = lambdaStubs
                )
                if (!isGenerationActive(generation)) return@thread

                if (compiledClasses.isNotEmpty()) {
                    for ((relativePath, classBytes) in compiledClasses) {
                        val classFile = File(tempClassesDir, relativePath)
                        classFile.parentFile?.mkdirs()
                        classFile.writeBytes(classBytes)
                    }

                    val classFiles = tempClassesDir.walkTopDown().filter { it.isFile && it.extension == "class" }.toList()
                    val builder = D8Command.builder()
                        .setMode(com.android.tools.r8.CompilationMode.DEBUG)
                        .setMinApiLevel(21)
                        .setIntermediate(false)
                        .setOutput(tempDexDir.toPath(), OutputMode.DexIndexed)
                        .addLibraryFiles(androidJar.toPath())

                    classFiles.forEach { file -> builder.addProgramFiles(file.toPath()) }
                    D8.run(builder.build())
                    if (!isGenerationActive(generation)) return@thread

                    val generatedDex = File(tempDexDir, "classes.dex")
                    if (generatedDex.exists()) {
                        synchronized(runLock) {
                            if (compileGeneration == generation && actor != null) {
                                destFile.parentFile?.mkdirs()
                                generatedDex.copyTo(destFile, overwrite = true)
                            }
                        }
                    }
                }

                synchronized(runLock) {
                    if (compileGeneration == generation) {
                        errorVariable?.value = ""
                    }
                }
            } catch (e: Throwable) {
                e.printStackTrace()
                synchronized(runLock) {
                    if (compileGeneration == generation) {
                        errorVariable?.value = e.localizedMessage ?: "Unknown compilation error"
                    }
                }
            } finally {
                tempSrcDirRef?.deleteRecursively()
                tempClassesDirRef?.deleteRecursively()
                tempDexDirRef?.deleteRecursively()
                synchronized(runLock) {
                    if (compileGeneration == generation) {
                        finished = true
                    }
                }
            }
        }
    }

    private var errorVariable: UserVariable? = null

    private fun isGenerationActive(generation: Int): Boolean =
        synchronized(runLock) {
            compileGeneration == generation && actor != null
        }

    fun setErrorVariable(variable: UserVariable?) {
        this.errorVariable = variable
    }

    override fun restart() {
        super.restart()
        synchronized(runLock) {
            compileGeneration++
            started = false
            finished = false
        }
    }

    override fun reset() {
        super.reset()
        synchronized(runLock) {
            compileGeneration++
            started = false
            finished = false
            scope = null
            srcFolder = null
            destDexFile = null
            errorVariable = null
        }
    }
}
