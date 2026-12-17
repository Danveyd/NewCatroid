package org.catrobat.catroid.ide

import android.content.Context
import org.catrobat.catroid.R
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream

object SdkManager {
    private const val REPO_XML_URL = "https://dl.google.com/android/repository/repository2-1.xml"
    private const val BASE_URL = "https://dl.google.com/android/repository"
    private const val CONNECTION_TIMEOUT_MS = 15_000
    private const val READ_TIMEOUT_MS = 15_000
    private val downloadLocks = ConcurrentHashMap<Int, Any>()

    fun isPlatformInstalled(context: Context, apiLevel: Int): Boolean =
        isValidAndroidJar(IdeSettings.getAndroidJar(context, apiLevel))

    fun downloadPlatform(context: Context, apiLevel: Int, onProgress: (String, DownloadStatus) -> Unit): Boolean {
        val lock = downloadLocks.getOrPut(apiLevel) { Any() }
        return synchronized(lock) {
            downloadPlatformLocked(context, apiLevel, onProgress)
        }
    }

    private fun downloadPlatformLocked(
        context: Context,
        apiLevel: Int,
        onProgress: (String, DownloadStatus) -> Unit
    ): Boolean {
        var tempFile: File? = null
        var stagingDir: File? = null
        try {
            val sdkDir = IdeSettings.getSdkDir(context)
            val platformsDir = File(sdkDir, "platforms")
            val targetDir = File(platformsDir, "android-$apiLevel")
            if (isPlatformInstalled(context, apiLevel)) {
                onProgress(context.getString(R.string.sdk_install_done), DownloadStatus.Success)
                return true
            }
            if (targetDir.exists() && !targetDir.deleteRecursively()) {
                throw IOException("Could not remove incomplete Android SDK API $apiLevel")
            }
            cleanupIncompleteDownloads(context, platformsDir, apiLevel)

            onProgress(context.getString(R.string.sdk_searching_api, apiLevel), DownloadStatus.Connecting)
            val platformUrl = getPlatformUrlFromRepositoryXml(apiLevel)
            if (platformUrl == null) {
                onProgress(context.getString(R.string.sdk_api_not_found, apiLevel), DownloadStatus.Error("404 Not Found"))
                return false
            }

            tempFile = File(context.cacheDir, "temp_sdk_${apiLevel}_${UUID.randomUUID()}.zip")
            if (!downloadFile(context, platformUrl, tempFile, onProgress)) {
                return false
            }

            onProgress(context.getString(R.string.sdk_unpacking), DownloadStatus.Downloading(1f))
            if (!platformsDir.exists()) {
                platformsDir.mkdirs()
            }
            if (!platformsDir.isDirectory) {
                throw IOException("Could not create SDK platforms directory")
            }
            stagingDir = File(platformsDir, ".android-$apiLevel-${UUID.randomUUID()}")
            unzipPlatform(tempFile, stagingDir)

            if (!isValidAndroidJar(File(stagingDir, "android.jar"))) {
                onProgress(context.getString(R.string.sdk_no_android_jar), DownloadStatus.Error("Invalid SDK structure"))
                return false
            }

            if (!stagingDir.renameTo(targetDir)) {
                throw IOException("Could not install Android SDK API $apiLevel")
            }
            stagingDir = null

            onProgress(context.getString(R.string.sdk_install_done), DownloadStatus.Success)
            return true
        } catch (e: Exception) {
            e.printStackTrace()
            onProgress(
                context.getString(R.string.common_error_with_message, e.message),
                DownloadStatus.Error(e.message ?: "Unknown Error")
            )
            return false
        } finally {
            tempFile?.delete()
            stagingDir?.deleteRecursively()
        }
    }

    private fun cleanupIncompleteDownloads(context: Context, platformsDir: File, apiLevel: Int) {
        platformsDir.listFiles()
            ?.filter { it.name.startsWith(".android-$apiLevel-") }
            ?.forEach {
                if (!it.deleteRecursively()) {
                    throw IOException("Could not clean incomplete Android SDK API $apiLevel")
                }
            }

        context.cacheDir.listFiles()
            ?.filter { it.name.startsWith("temp_sdk_${apiLevel}_") && it.extension == "zip" }
            ?.forEach {
                if (!it.delete()) {
                    throw IOException("Could not clean temporary Android SDK download")
                }
            }
        val legacyTempFile = File(context.cacheDir, "temp_sdk.zip")
        if (legacyTempFile.exists() && !legacyTempFile.delete()) {
            throw IOException("Could not clean temporary Android SDK download")
        }
    }

    private fun getPlatformUrlFromRepositoryXml(apiLevel: Int): URL? {
        val connection = URL(REPO_XML_URL).openConnection() as HttpURLConnection
        connection.connectTimeout = CONNECTION_TIMEOUT_MS
        connection.readTimeout = READ_TIMEOUT_MS
        try {
            connection.connect()
            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                throw IOException("Android SDK repository returned HTTP ${connection.responseCode}")
            }

            val parser = XmlPullParserFactory.newInstance().newPullParser()
            connection.inputStream.use { input ->
                parser.setInput(input, null)
                var eventType = parser.eventType
                var inTargetPlatform = false
                while (eventType != XmlPullParser.END_DOCUMENT) {
                    when (eventType) {
                        XmlPullParser.START_TAG -> {
                            if (parser.name == "remotePackage" &&
                                parser.getAttributeValue(null, "path") == "platforms;android-$apiLevel"
                            ) {
                                inTargetPlatform = true
                            }
                            if (inTargetPlatform && parser.name == "url") {
                                return URL("$BASE_URL/${parser.nextText()}")
                            }
                        }
                        XmlPullParser.END_TAG -> {
                            if (parser.name == "remotePackage") {
                                inTargetPlatform = false
                            }
                        }
                    }
                    eventType = parser.next()
                }
            }
            return null
        } finally {
            connection.disconnect()
        }
    }

    private fun downloadFile(context: Context, url: URL, dest: File, onProgress: (String, DownloadStatus) -> Unit): Boolean {
        val connection = url.openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = CONNECTION_TIMEOUT_MS
            connection.readTimeout = READ_TIMEOUT_MS
            connection.connect()

            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                onProgress(
                    context.getString(R.string.sdk_server_error, connection.responseCode),
                    DownloadStatus.Error("HTTP ${connection.responseCode}")
                )
                return false
            }

            val totalBytes = connection.contentLengthLong
            val totalMb = totalBytes / 1024f / 1024f
            var downloadedBytes = 0L

            connection.inputStream.use { input ->
                FileOutputStream(dest).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    var lastUpdate = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                        downloadedBytes += read

                        val currentTime = System.currentTimeMillis()
                        if (currentTime - lastUpdate > 100 || downloadedBytes == totalBytes) {
                            lastUpdate = currentTime
                            if (totalBytes > 0) {
                                val currentMb = downloadedBytes / 1024f / 1024f
                                val progress = downloadedBytes.toFloat() / totalBytes.toFloat()
                                onProgress(
                                    context.getString(R.string.sdk_downloading_mb, currentMb, totalMb),
                                    DownloadStatus.Downloading(progress)
                                )
                            } else {
                                val currentMb = downloadedBytes / 1024f / 1024f
                                onProgress(
                                    context.getString(R.string.sdk_downloaded_mb, currentMb),
                                    DownloadStatus.Connecting
                                )
                            }
                        }
                    }
                }
            }
            return true
        } catch (e: Exception) {
            e.printStackTrace()
            onProgress(
                context.getString(R.string.sdk_download_failed, e.message),
                DownloadStatus.Error(e.message ?: "Network Error")
            )
            return false
        } finally {
            connection.disconnect()
        }
    }

    private fun unzipPlatform(zipFile: File, destDir: File) {
        if (!destDir.mkdirs()) {
            throw IOException("Could not create temporary SDK directory")
        }
        val canonicalDestPath = destDir.canonicalPath

        ZipInputStream(zipFile.inputStream()).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                val slashIndex = entry.name.indexOf('/')
                if (slashIndex != -1) {
                    val cleanName = entry.name.substring(slashIndex + 1)
                    if (cleanName.isNotEmpty() && !entry.isDirectory) {
                        val targetFile = File(destDir, cleanName)
                        if (!targetFile.canonicalPath.startsWith("$canonicalDestPath${File.separator}")) {
                            throw IOException("Invalid path in Android SDK archive")
                        }
                        targetFile.parentFile?.mkdirs()
                        FileOutputStream(targetFile).use { output ->
                            val buffer = ByteArray(4096)
                            while (true) {
                                val length = zis.read(buffer)
                                if (length <= 0) break
                                output.write(buffer, 0, length)
                            }
                        }
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
    }

    private fun isValidAndroidJar(androidJar: File): Boolean {
        if (!androidJar.isFile || androidJar.length() == 0L) return false
        return try {
            ZipFile(androidJar).use { it.entries().hasMoreElements() }
        } catch (_: IOException) {
            false
        }
    }
}
