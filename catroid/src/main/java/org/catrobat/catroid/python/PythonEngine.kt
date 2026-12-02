package org.catrobat.catroid.python

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.util.Log
import org.catrobat.catroid.utils.ModuleManager
import org.catrobat.catroid.utils.NativeLibraryManager
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentLinkedQueue

class PythonEngine(private val context: Context) {

    private data class PythonTask(
        val script: String,
        val onComplete: ((output: String) -> Unit)? = null
    )

    private val taskQueue = ConcurrentLinkedQueue<PythonTask>()
    private var workerThread: Thread? = null
    private val loadedNativeLibs = mutableSetOf<String>()

    private var isSupportedArchitecture = Build.SUPPORTED_ABIS.contains("arm64-v8a")

    @Volatile
    var isInitialized = false

    private external fun nativeInitPython(modulePaths: Array<String>)
    private external fun nativeRunScript(script: String): String
    private external fun nativeFinalizePython()
    private external fun nativeForceStopPythonScript()

    private val cleanSlateScript = """
        import sys
        if '_initial_modules' not in globals():
            _initial_modules = set(sys.modules.keys())
            _initial_path = list(sys.path)
            _initial_globals = set(globals().keys())
        else:
            modules_to_delete = [name for name in sys.modules if name not in _initial_modules]
            for mod_name in modules_to_delete:
                try: del sys.modules[mod_name]
                except KeyError: pass
            
            globals_to_delete = [name for name in globals() if name not in _initial_globals]
            for var_name in globals_to_delete:
                try: del globals()[var_name]
                except KeyError: pass
            
            sys.path[:] = _initial_path
        print("--- Python Environment has been reset ---")
    """.trimIndent()

    @Synchronized
    fun initialize() {
        if (!isSupportedArchitecture || isInitialized) return

        if (!NativeLibraryManager.isLoaded(NativeLibraryManager.Feature.PYTHON)) {
            if (!ModuleManager.isModuleInstalled(context, ModuleManager.Module.PYTHON) ||
                !NativeLibraryManager.loadModuleLibraries(context, ModuleManager.Module.PYTHON)) {
                Log.w("PythonEngine", "Python module is not installed yet. Skipping initialization.")
                return
            }
        }

        workerThread = Thread {
            Log.i("PythonWorker", "Worker thread started.")
            val moduleAssets = ModuleManager.getModuleAssetsDir(context, ModuleManager.Module.PYTHON)
            val dlPythonHome = File(moduleAssets, "python3.12")
            val dlDefaultLibs = File(moduleAssets, "default_pylibs")

            val pythonHome: File
            val defaultLibsDir: File

            if (dlPythonHome.exists()) {
                pythonHome = dlPythonHome
                defaultLibsDir = dlDefaultLibs
            } else {
                pythonHome = File(context.filesDir, "python3.12")
                if (!pythonHome.exists()) copyAssets("python3.12", pythonHome)
                defaultLibsDir = File(context.filesDir, "default_pylibs")
                if (!defaultLibsDir.exists()) copyAssets("default_pylibs", defaultLibsDir)
            }

            val dynloadDir = File(pythonHome, "lib-dynload")
            val modulePaths = arrayOf(
                pythonHome.absolutePath,
                defaultLibsDir.absolutePath,
                dynloadDir.absolutePath
            )
            nativeInitPython(modulePaths)
            Log.i("PythonWorker", "Python interpreter initialized in worker thread.")

            nativeRunScript(cleanSlateScript)

            try {
                while (!Thread.currentThread().isInterrupted) {
                    val task = taskQueue.poll()
                    if (task != null) {
                        val output = nativeRunScript(task.script)
                        task.onComplete?.invoke(output)
                    } else {
                        Thread.sleep(50)
                    }
                }
            } catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
            } finally {
                nativeFinalizePython()
                Log.i("PythonWorker", "Python interpreter finalized. Worker thread shutting down.")
            }
        }.apply {
            name = "PythonWorkerThread"
            start()
        }

        isInitialized = true
    }

    fun runScriptAsync(script: String, onComplete: ((output: String) -> Unit)? = null) {
        if (!isSupportedArchitecture) return
        if (!isInitialized) {
            initialize()
        }
        if (!isInitialized) {
            onComplete?.invoke("Error: Python module is not installed.")
            return
        }
        taskQueue.add(PythonTask(script, onComplete))
    }

    fun clearEnvironment() {
        if (!isInitialized) return
        nativeForceStopPythonScript()
        runScriptAsync(cleanSlateScript)
    }

    fun shutdown() {
        if (!isInitialized || workerThread == null) return
        workerThread?.interrupt()
        try {
            workerThread?.join(1000)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
        }
        workerThread = null
        isInitialized = false
    }

    private fun copyAssets(assetPath: String, destDir: File) {
        try {
            val assetManager = context.assets
            val assets = assetManager.list(assetPath)
            if (assets.isNullOrEmpty()) {
                if (!destDir.exists()) destDir.mkdirs()
                return
            }
            if (!destDir.exists()) destDir.mkdirs()

            for (assetName in assets) {
                val sourcePath = if (assetPath.isEmpty()) assetName else "$assetPath/$assetName"
                val destFile = File(destDir, assetName)
                val isDir = assetManager.list(sourcePath)?.isNotEmpty() == true

                if (isDir) {
                    destFile.mkdirs()
                    copyAssets(sourcePath, destFile)
                } else {
                    assetManager.open(sourcePath).use { inputStream ->
                        FileOutputStream(destFile).use { outputStream ->
                            inputStream.copyTo(outputStream)
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.e("PythonEngine", "Error in copyAssets for path: $assetPath", e)
        }
    }

    @SuppressLint("UnsafeDynamicallyLoadedCode")
    fun loadNativeModule(filePath: String): Boolean {
        if (!isSupportedArchitecture) return false
        if (loadedNativeLibs.add(filePath)) {
            return try {
                System.load(filePath)
                true
            } catch (e: UnsatisfiedLinkError) {
                loadedNativeLibs.remove(filePath)
                false
            }
        }
        return true
    }
}
