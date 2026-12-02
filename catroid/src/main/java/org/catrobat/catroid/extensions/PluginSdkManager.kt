package org.catrobat.catroid.extensions

import android.content.Context
import android.util.Log
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

object PluginSdkManager {

    private const val TAG = "PluginSdkManager"

    private val SDK_ASSETS = listOf(
        "app-classes.jar",
        "gdx.jar",
        "core.jar",
        "fragment.jar",
        "activity.jar",
        "xstream.jar",
        "koin-core.jar",
        "core-lambda-stubs.jar"
    )

    fun getSdkClasspathJars(context: Context): List<File> {
        val sdkDir = File(context.filesDir, "catroid_sdk").apply { mkdirs() }
        val jars = mutableListOf<File>()

        for (assetName in SDK_ASSETS) {
            val destFile = File(sdkDir, assetName)

            if (!destFile.exists() || destFile.length() <= 0L) {
                try {
                    context.assets.open(assetName).use { input ->
                        FileOutputStream(destFile).use { output ->
                            input.copyTo(output)
                        }
                    }
                    Log.i(TAG, "Извлечен SDK ассет: $assetName (${destFile.length()} байт)")
                } catch (e: IOException) {
                    Log.w(TAG, "Ассет $assetName не найден в assets, пропускаем")
                }
            }

            if (destFile.exists() && destFile.length() > 0L) {
                jars.add(destFile)
            }
        }

        return jars
    }
}
