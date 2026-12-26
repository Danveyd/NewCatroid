package org.catrobat.catroid.extensions

import android.content.Context
import android.util.Log
import dalvik.system.DexClassLoader
import java.io.File
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.concurrent.ConcurrentHashMap

object ExtensionRuntime {
    private const val TAG = "ExtensionRuntime"

    private val classLoaders = ConcurrentHashMap<String, DexClassLoader>()
    private val bridgeClasses = ConcurrentHashMap<String, Class<*>>()
    private val methodCache = ConcurrentHashMap<String, Method>()

    fun initExtension(context: Context, extensionId: String, dexFile: File, libraryJars: List<File>, nativeDir: File?): Boolean {
        return try {
            if (!dexFile.exists()) {
                Log.e(TAG, "DEX файл не найден: ${dexFile.absolutePath}")
                return false
            }

            val classpath = mutableListOf<String>()
            classpath.add(dexFile.absolutePath)
            libraryJars.filter { it.exists() }.forEach { classpath.add(it.absolutePath) }

            val optimizedDir = File(context.codeCacheDir, "opt_ext_$extensionId").apply { mkdirs() }
            val nativePath = nativeDir?.absolutePath ?: context.applicationInfo.nativeLibraryDir

            val loader = DexClassLoader(
                classpath.joinToString(File.pathSeparator),
                optimizedDir.absolutePath,
                nativePath,
                context.classLoader
            )

            classLoaders[extensionId] = loader

            val className = "org.catrobat.catroid.generated.$extensionId.Bridge"
            val clazz = loader.loadClass(className)
            bridgeClasses[extensionId] = clazz

            // Drop cache entries of the previously loaded version: methods
            // removed (or re-signed) in the new DEX must not stay callable
            // through a stale Method bound to the old class loader.
            methodCache.keys
                .filter { it.startsWith("$extensionId#") }
                .forEach { methodCache.remove(it) }

            for (m in clazz.methods) {
                if (Modifier.isStatic(m.modifiers)) {
                    val key = "$extensionId#${m.name}#${m.parameterTypes.size}"
                    methodCache[key] = m
                }
            }

            Log.d(TAG, "Расширение $extensionId успешно инициализировано!")
            true
        } catch (e: Throwable) {
            Log.e(TAG, "Ошибка загрузки расширения $extensionId", e)
            false
        }
    }

    fun invokeMethod(extensionId: String, methodName: String, args: List<Any?>): Any? {
        val clazz = bridgeClasses[extensionId] ?: run {
            Log.e(TAG, "Расширение $extensionId не загружено")
            return null
        }

        val exactKey = "$extensionId#$methodName#${args.size}"
        var method = methodCache[exactKey]

        if (method == null) {
            val matchingMethods = clazz.methods.filter {
                it.name == methodName && Modifier.isStatic(it.modifiers)
            }

            if (matchingMethods.isEmpty()) {
                Log.e(TAG, "[$extensionId] Метод '$methodName' вообще не найден в Bridge.java!")
                return null
            }

            method = matchingMethods
                .filter { it.parameterTypes.size <= args.size }
                .maxByOrNull { it.parameterTypes.size }
                ?: matchingMethods.minByOrNull { it.parameterTypes.size }

            if (method != null) {
                methodCache[exactKey] = method
            }
        }

        if (method == null) {
            Log.e(TAG, "[$extensionId] Не удалось подобрать сигнатуру для $methodName с ${args.size} аргументами")
            return null
        }

        return try {
            val paramTypes = method.parameterTypes

            val finalArgs = Array(paramTypes.size) { i ->
                if (i < args.size) {
                    convertValueToType(args[i], paramTypes[i])
                } else {
                    getDefaultValueForType(paramTypes[i])
                }
            }

            Log.i(TAG, "[$extensionId] Вызов: ${method.name}(${finalArgs.joinToString { it?.toString() ?: "null" }}) [в блоке было ${args.size} параметров]")
            method.invoke(null, *finalArgs)
        } catch (e: Throwable) {
            val cause = e.cause ?: e
            Log.e(TAG, "[$extensionId] Исключение внутри $methodName: ${cause.message}", cause)
            null
        }
    }

    private fun convertValueToType(value: Any?, targetType: Class<*>): Any? {
        if (value == null) {
            return getDefaultValueForType(targetType)
        }

        val str = value.toString()

        return when (targetType) {
            String::class.java -> str
            java.lang.Double.TYPE, Double::class.java -> str.toDoubleOrNull() ?: 0.0
            java.lang.Float.TYPE, Float::class.java -> str.toFloatOrNull() ?: 0.0f
            java.lang.Integer.TYPE, Int::class.java -> str.toDoubleOrNull()?.toInt() ?: str.toIntOrNull() ?: 0
            java.lang.Long.TYPE, Long::class.java -> str.toDoubleOrNull()?.toLong() ?: str.toLongOrNull() ?: 0L
            java.lang.Boolean.TYPE, Boolean::class.java -> str.equals("true", ignoreCase = true) || str == "1"
            else -> value
        }
    }

    private fun getDefaultValueForType(targetType: Class<*>): Any? {
        return when (targetType) {
            String::class.java -> ""
            java.lang.Double.TYPE, Double::class.java -> 0.0
            java.lang.Float.TYPE, Float::class.java -> 0.0f
            java.lang.Integer.TYPE, Int::class.java -> 0
            java.lang.Long.TYPE, Long::class.java -> 0L
            java.lang.Boolean.TYPE, Boolean::class.java -> false
            else -> null
        }
    }

    fun clear() {
        classLoaders.clear()
        bridgeClasses.clear()
        methodCache.clear()
    }
}
