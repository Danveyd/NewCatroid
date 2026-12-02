package org.catrobat.catroid.utils

import android.content.Context
import android.util.Log
import java.io.File

object NativeLibraryManager {

    private const val TAG = "NativeLibManager"

    enum class Feature {
        CORE,
        PYTHON,
        VNC,
        ONNX,
        MNN
    }

    private val featureStatus = mutableMapOf<Feature, Boolean>()

    fun initialize(context: Context) {
        Log.i(TAG, "Initializing core native libraries...")

        featureStatus[Feature.CORE] = try {
            System.loadLibrary("catroid")
            Log.d(TAG, "'catroid' core loaded successfully.")
            true
        } catch (e: UnsatisfiedLinkError) {
            Log.e(TAG, "Failed to load 'catroid' core library!", e)
            false
        }

        if (ModuleManager.isModuleInstalled(context, ModuleManager.Module.PYTHON)) {
            loadModuleLibraries(context, ModuleManager.Module.PYTHON)
        }
        if (ModuleManager.isModuleInstalled(context, ModuleManager.Module.QEMU)) {
            loadModuleLibraries(context, ModuleManager.Module.QEMU)
        }
        if (ModuleManager.isModuleInstalled(context, ModuleManager.Module.ONNX)) {
            loadModuleLibraries(context, ModuleManager.Module.ONNX)
        }
        if (ModuleManager.isModuleInstalled(context, ModuleManager.Module.MNN)) {
            loadModuleLibraries(context, ModuleManager.Module.MNN)
        }
    }

    fun loadModuleLibraries(context: Context, module: ModuleManager.Module): Boolean {
        val libDir = ModuleManager.getModuleLibDir(context, module)
        libDir.mkdirs()
        val appNativeDir = File(context.applicationInfo.nativeLibraryDir)

        fun loadSo(libName: String) {
            val fileInModule = File(libDir, "lib$libName.so")
            val fileInApk = File(appNativeDir, "lib$libName.so")

            if (!fileInModule.exists() && fileInApk.exists()) {
                try {
                    fileInApk.copyTo(fileInModule, overwrite = true)
                    fileInModule.setReadable(true, false)
                    fileInModule.setExecutable(true, false)
                } catch (e: Exception) {
                    Log.w(TAG, "Could not copy bridge lib$libName.so to module dir", e)
                }
            }

            if (fileInModule.exists()) {
                System.load(fileInModule.absolutePath)
            } else {
                System.loadLibrary(libName)
            }
        }

        return try {
            when (module) {
                ModuleManager.Module.PYTHON -> {
                    loadSo("crypto")
                    loadSo("ssl")
                    loadSo("z")
                    loadSo("expat")
                    loadSo("openblas")
                    loadSo("jpeg")
                    loadSo("png")
                    loadSo("python3.12")
                    loadSo("catroid_python")
                    featureStatus[Feature.PYTHON] = true
                    Log.i(TAG, "Python native libraries loaded successfully!")
                    true
                }
                ModuleManager.Module.QEMU -> {
                    loadSo("native-vnc")
                    featureStatus[Feature.VNC] = true
                    true
                }
                ModuleManager.Module.ONNX -> {
                    loadSo("onnxruntime")
                    loadSo("catroid_onnx")
                    featureStatus[Feature.ONNX] = true
                    true
                }
                ModuleManager.Module.MNN -> {
                    val pendingLibs = libDir.listFiles { f ->
                        f.name.endsWith(".so") && f.name != "libcatroid_mnn.so"
                    }?.toMutableList() ?: mutableListOf()

                    Log.i(TAG, "MNN module files in dir: ${pendingLibs.map { it.name }}")

                    var pass = 0
                    while (pendingLibs.isNotEmpty() && pass < 6) {
                        pass++
                        var loadedAny = false
                        val iterator = pendingLibs.iterator()
                        while (iterator.hasNext()) {
                            val soFile = iterator.next()
                            try {
                                System.load(soFile.absolutePath)
                                Log.d(TAG, "Loaded ${soFile.name} on pass $pass")
                                iterator.remove()
                                loadedAny = true
                            } catch (e: UnsatisfiedLinkError) {
                                if (pass == 5) {
                                    Log.e(TAG, "Failed to load ${soFile.name}: ${e.message}")
                                }
                            }
                        }
                        if (!loadedAny) break
                    }

                    if (pendingLibs.isNotEmpty()) {
                        Log.e(TAG, "Could not load MNN libs: ${pendingLibs.map { it.name }}")
                        featureStatus[Feature.MNN] = false
                        return false
                    }

                    val bridgeInApk = File(appNativeDir, "libcatroid_mnn.so")
                    val bridgeInModule = File(libDir, "libcatroid_mnn.so")
                    if (bridgeInApk.exists()) {
                        bridgeInApk.copyTo(bridgeInModule, overwrite = true)
                        bridgeInModule.setReadable(true, false)
                        bridgeInModule.setExecutable(true, false)
                        System.load(bridgeInModule.absolutePath)
                    } else {
                        System.loadLibrary("catroid_mnn")
                    }

                    featureStatus[Feature.MNN] = true
                    Log.i(TAG, "MNN + catroid_mnn loaded successfully!")
                    true
                }
                ModuleManager.Module.COMPILER -> true
            }
        } catch (e: UnsatisfiedLinkError) {
            Log.e(TAG, "Failed to load native libraries for module ${module.id}", e)
            false
        }
    }

    fun isLoaded(feature: Feature): Boolean {
        return featureStatus[feature] ?: false
    }
}