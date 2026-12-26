package org.catrobat.catroid.extensions

import android.content.Context
import android.net.Uri
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

object ExtensionPacker {

    fun exportExtension(projectDir: File, extensionId: String, outputZipFile: File): Boolean {
        val extFolder = File(projectDir, "extensions/$extensionId")
        if (!extFolder.exists()) return false

        return try {
            ZipOutputStream(FileOutputStream(outputZipFile)).use { zos ->
                val manifestFile = File(extFolder, "manifest.json")
                if (manifestFile.exists()) {
                    zos.putNextEntry(ZipEntry("manifest.json"))
                    manifestFile.inputStream().use { it.copyTo(zos) }
                    zos.closeEntry()
                }

                val iconFile = File(extFolder, "icon.png")
                if (iconFile.exists()) {
                    zos.putNextEntry(ZipEntry("icon.png"))
                    iconFile.inputStream().use { it.copyTo(zos) }
                    zos.closeEntry()
                }

                val dexFile = File(extFolder, "classes.dex")
                if (dexFile.exists()) {
                    zos.putNextEntry(ZipEntry("classes.dex"))
                    dexFile.inputStream().use { it.copyTo(zos) }
                    zos.closeEntry()
                }

                val srcDir = File(extFolder, "src")
                if (srcDir.exists()) {
                    srcDir.walkTopDown().forEach { file ->
                        if (file.isFile) {
                            val relPath = "src/" + file.toRelativeString(srcDir).replace(File.separatorChar, '/')
                            zos.putNextEntry(ZipEntry(relPath))
                            file.inputStream().use { it.copyTo(zos) }
                            zos.closeEntry()
                        }
                    }
                }
            }
            true
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    fun importExtension(context: Context, projectDir: File, zipUri: Uri): Pair<ExtensionManifest?, Boolean> {
        val tempDir = File(context.cacheDir, "temp_import_ext_${System.currentTimeMillis()}").apply { mkdirs() }
        var hasPrecompiledDex = false

        try {
            context.contentResolver.openInputStream(zipUri)?.use { input ->
                ZipInputStream(input).use { zis ->
                    var entry: ZipEntry?
                    while (zis.nextEntry.also { entry = it } != null) {
                        val file = File(tempDir, entry!!.name)
                        if (entry!!.isDirectory) {
                            file.mkdirs()
                        } else {
                            if (entry!!.name == "classes.dex") {
                                hasPrecompiledDex = true
                            }
                            file.parentFile?.mkdirs()
                            FileOutputStream(file).use { zis.copyTo(it) }
                        }
                        zis.closeEntry()
                    }
                }
            }

            val manifestFile = File(tempDir, "manifest.json")
            if (!manifestFile.exists()) return Pair(null, false)

            val manifest = ExtensionManifest.loadFromFile(manifestFile) ?: return Pair(null, false)
            val destFolder = File(projectDir, "extensions/${manifest.id}")
            destFolder.mkdirs()

            // Hold the per-extension publication lock while replacing the
            // files, so a still-running compilation for the same extension id
            // cannot publish its classes.dex over the imported extension.
            synchronized(ExtensionCompiler.publicationLockFor(destFolder)) {
                tempDir.copyRecursively(destFolder, overwrite = true)
                if (!hasPrecompiledDex) {
                    // copyRecursively only overwrites files present in the
                    // archive; remove a leftover DEX from the previous
                    // version so it is not loaded together with the new
                    // manifest before the extension is recompiled.
                    File(destFolder, "classes.dex").delete()
                }
            }
            return Pair(manifest, hasPrecompiledDex)
        } catch (e: Exception) {
            e.printStackTrace()
            return Pair(null, false)
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
