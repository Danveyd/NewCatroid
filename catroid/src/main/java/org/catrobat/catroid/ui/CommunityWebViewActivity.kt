package org.catrobat.catroid.ui

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.util.Base64
import android.util.Log
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.catrobat.catroid.R
import org.catrobat.catroid.common.FlavoredConstants.DEFAULT_ROOT_DIRECTORY
import org.catrobat.catroid.databinding.ActivityCommunityWebviewBinding
import org.catrobat.catroid.io.ZipArchiver
import org.catrobat.catroid.io.asynctask.ProjectLoader
import org.catrobat.catroid.ui.design.DynamicIslandManager
import org.catrobat.catroid.ui.design.IslandTask
import org.catrobat.catroid.utils.FileMetaDataExtractor
import org.catrobat.catroid.utils.community.CommunityTokenManager
import java.io.ByteArrayInputStream
import java.io.File
import java.util.Collections

class CommunityWebViewActivity : AppCompatActivity(), ProjectLoader.ProjectLoadListener {

    private lateinit var binding: ActivityCommunityWebviewBinding
    private lateinit var webView: WebView
    private val client = OkHttpClient()

    private val activeDownloads = Collections.synchronizedSet(HashSet<String>())
    private var activeDownloadJob: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        binding = ActivityCommunityWebviewBinding.inflate(layoutInflater)
        setContentView(binding.root)

        webView = binding.webView
        webView.setBackgroundColor(ContextCompat.getColor(this, R.color.nc_bg))

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT) {
            WebView.setWebContentsDebuggingEnabled(true)
        }

        setupWebView()
        webView.loadUrl("https://newcatroid.mindpy.dev")
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupWebView() {
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            useWideViewPort = true
            loadWithOverviewMode = true
            javaScriptCanOpenWindowsAutomatically = true
            setSupportMultipleWindows(false)
        }

        webView.webChromeClient = WebChromeClient()

        webView.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                syncSessionWithWeb(view)
            }

            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val url = request?.url?.toString() ?: return false
                if (isDownloadUrl(url)) {
                    startNativeDownloadAndImport(url)
                    return true
                }
                return false
            }

            override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                val url = request?.url?.toString() ?: return null
                val method = request.method ?: "GET"

                if (isDownloadUrl(url)) {
                    if (method.equals("GET", ignoreCase = true)) {
                        runOnUiThread {
                            startNativeDownloadAndImport(url)
                        }
                    }

                    val response = WebResourceResponse("text/plain", "UTF-8", ByteArrayInputStream(ByteArray(0)))
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                        val headers = HashMap<String, String>().apply {
                            put("Access-Control-Allow-Origin", "*")
                            put("Access-Control-Allow-Headers", "*")
                            put("Access-Control-Allow-Methods", "GET, POST, OPTIONS")
                        }
                        response.responseHeaders = headers
                    }
                    return response
                }
                return super.shouldInterceptRequest(view, request)
            }
        }

        webView.setDownloadListener { url, _, _, _, _ ->
            if (url.startsWith("blob:", ignoreCase = true)) return@setDownloadListener
            if (isDownloadUrl(url)) {
                startNativeDownloadAndImport(url)
            }
        }
    }

    private fun isDownloadUrl(url: String): Boolean {
        val lowerUrl = url.lowercase()
        return (lowerUrl.contains("/file") ||
                lowerUrl.contains(".newtrobat") ||
                lowerUrl.contains(".catrobat") ||
                lowerUrl.contains("/files/")) &&
                lowerUrl.contains("backend.mindpy.dev")
    }

    private fun syncSessionWithWeb(view: WebView?) {
        val token = CommunityTokenManager.getToken(this)
        val userJson = CommunityTokenManager.getUserJson(this)

        if (!token.isNullOrEmpty() && !userJson.isNullOrEmpty()) {
            val userJsonBase64 = Base64.encodeToString(userJson.toByteArray(), Base64.NO_WRAP)
            val script = """
                if (localStorage.getItem('meander_token') !== '$token') {
                    localStorage.setItem('meander_token', '$token');
                    localStorage.setItem('meander_user', atob('$userJsonBase64'));
                    window.location.reload();
                }
            """.trimIndent()
            view?.evaluateJavascript(script, null)
        } else {
            val script = """
                if (localStorage.getItem('meander_token')) {
                    localStorage.removeItem('meander_token');
                    localStorage.removeItem('meander_user');
                    window.location.reload();
                }
            """.trimIndent()
            view?.evaluateJavascript(script, null)
        }
    }

    fun startNativeDownloadAndImport(url: String) {
        if (!url.startsWith("http://", ignoreCase = true) && !url.startsWith("https://", ignoreCase = true)) {
            return
        }

        val gameId = when {
            url.contains("/file") -> url.substringBefore("/file").substringAfterLast("/")
            url.contains(".newtrobat") -> url.substringBefore(".newtrobat").substringAfterLast("_")
            url.contains(".catrobat") -> url.substringBefore(".catrobat").substringAfterLast("_")
            else -> url.substringAfterLast("/")
        }

        if (activeDownloads.isNotEmpty()) {
            DynamicIslandManager.showInfo(getString(R.string.community_download_already_active))
            return
        }

        activeDownloads.add(gameId)
        val appContext = applicationContext
        val downloadTitle = appContext.getString(R.string.community_download_title)
        val savingSubtitle = appContext.getString(R.string.community_saving_to_cache)
        val importingSubtitle = appContext.getString(R.string.community_importing_files)
        val completedTitle = appContext.getString(R.string.community_import_completed)
        val readySubtitle = appContext.getString(R.string.community_project_ready)
        val openLabel = appContext.getString(R.string.community_open_btn)
        val cancelLabel = appContext.getString(R.string.cancel)

        activeDownloadJob?.cancel()
        activeDownloadJob = DynamicIslandManager.backgroundScope.launch {
            var tempFile: File? = null
            DynamicIslandManager.startTask(
                IslandTask(
                    id = TASK_COMMUNITY_DOWNLOAD,
                    title = downloadTitle,
                    subtitle = savingSubtitle,
                    accentColor = 0xFF7CC4FF.toInt(),
                    progress = -1,
                    cancellable = true,
                    cancelLabel = cancelLabel,
                    onCancel = {
                        activeDownloadJob?.cancel()
                        DynamicIslandManager.showInfo(cancelLabel)
                    }
                )
            )
            try {
                tempFile = withContext(Dispatchers.IO) {
                    downloadProjectFile(appContext, url, gameId) { percent ->
                        DynamicIslandManager.updateTask(
                            TASK_COMMUNITY_DOWNLOAD,
                            progress = percent,
                            subtitle = savingSubtitle
                        )
                    }
                }

                ensureActive()

                if (tempFile != null && tempFile.exists()) {
                    DynamicIslandManager.updateTask(
                        TASK_COMMUNITY_DOWNLOAD,
                        progress = -1,
                        subtitle = importingSubtitle
                    )

                    val downloadedZip = tempFile
                    val projectName = withContext(Dispatchers.IO) {
                        unzipAndImport(appContext, downloadedZip, gameId)
                    }

                    if (projectName != null) {
                        val openAction = {
                            openImportedProject(appContext, projectName)
                        }
                        DynamicIslandManager.completeTask(
                            id = TASK_COMMUNITY_DOWNLOAD,
                            title = completedTitle,
                            subtitle = "$projectName • $readySubtitle",
                            durationMs = 6500L,
                            actionLabel = openLabel,
                            onAction = openAction
                        )
                    }
                }
            } catch (_: CancellationException) {
                tempFile?.delete()
                DynamicIslandManager.removeTaskSilently(TASK_COMMUNITY_DOWNLOAD)
            } finally {
                activeDownloads.remove(gameId)
            }
        }
    }

    private suspend fun downloadProjectFile(
        appContext: Context,
        url: String,
        gameId: String,
        onProgress: (Int) -> Unit
    ): File? {
        val token = CommunityTokenManager.getToken(appContext)
        val requestBuilder = Request.Builder().url(url)
        if (!token.isNullOrEmpty()) {
            requestBuilder.addHeader("Authorization", "Bearer $token")
        }

        return try {
            client.newCall(requestBuilder.build()).execute().use { response ->
                if (response.isSuccessful && response.body != null) {
                    val body = response.body!!
                    val totalBytes = body.contentLength()
                    val file = File(appContext.cacheDir, "temp_project_${gameId}_${System.currentTimeMillis()}.zip")
                    val buffer = ByteArray(8192)
                    var downloaded = 0L
                    var lastPercent = -1

                    body.byteStream().use { inputStream ->
                        file.outputStream().use { outputStream ->
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                val read = inputStream.read(buffer)
                                if (read == -1) break
                                outputStream.write(buffer, 0, read)
                                downloaded += read
                                if (totalBytes > 0) {
                                    val pct = ((downloaded * 100L) / totalBytes).toInt().coerceIn(0, 100)
                                    if (pct != lastPercent) {
                                        lastPercent = pct
                                        onProgress(pct)
                                    }
                                }
                            }
                        }
                    }
                    file
                } else {
                    val errorMsg = "HTTP ${response.code}: ${response.message}"
                    DynamicIslandManager.failTask(
                        TASK_COMMUNITY_DOWNLOAD,
                        appContext.getString(R.string.community_error_server_rejected, errorMsg)
                    )
                    null
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e.printStackTrace()
            DynamicIslandManager.failTask(
                TASK_COMMUNITY_DOWNLOAD,
                appContext.getString(R.string.community_error_network, e.message ?: "")
            )
            null
        }
    }

    private fun isValidZipFile(file: File): Boolean {
        if (!file.exists() || file.length() < 4) return false
        val bytes = ByteArray(4)
        return try {
            file.inputStream().use { stream ->
                stream.read(bytes)
            }
            bytes[0] == 0x50.toByte() &&
                    bytes[1] == 0x4B.toByte() &&
                    bytes[2] == 0x03.toByte() &&
                    bytes[3] == 0x04.toByte()
        } catch (e: Exception) {
            false
        }
    }

    private fun getProjectNameFromXml(unzipDir: File): String? {
        val codeXml = File(unzipDir, "code.xml")
        if (!codeXml.exists()) return null
        return try {
            val content = codeXml.readText()
            var name = Regex("<programName>(.*?)</programName>").find(content)?.groupValues?.get(1)
            if (name.isNullOrEmpty()) {
                name = Regex("<projectName>(.*?)</projectName>").find(content)?.groupValues?.get(1)
            }
            if (name.isNullOrEmpty()) {
                name = Regex("<name>(.*?)</name>").find(content)?.groupValues?.get(1)
            }
            name?.trim()?.let { decodeXmlEntities(it) }
        } catch (e: Exception) {
            null
        }
    }

    private fun decodeXmlEntities(input: String): String {
        return input.replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&apos;", "'")
    }

    private fun unzipAndImport(appContext: Context, zipFile: File, gameId: String): String? {
        if (!isValidZipFile(zipFile)) {
            DynamicIslandManager.failTask(
                TASK_COMMUNITY_DOWNLOAD,
                appContext.getString(R.string.community_error_zip_damaged)
            )
            zipFile.delete()
            return null
        }

        val tempUnzipDir = File(appContext.cacheDir, "temp_unzip_${gameId}_${System.currentTimeMillis()}")

        return try {
            if (tempUnzipDir.exists()) {
                tempUnzipDir.deleteRecursively()
            }
            tempUnzipDir.mkdirs()

            ZipArchiver().unzip(zipFile.inputStream(), tempUnzipDir)
            zipFile.delete()

            var projectName = getProjectNameFromXml(tempUnzipDir)
            if (projectName.isNullOrEmpty()) {
                projectName = "Imported_$gameId"
            }

            val safeFolderName = FileMetaDataExtractor.encodeSpecialCharsForFileSystem(projectName)
            val destDir = File(DEFAULT_ROOT_DIRECTORY, safeFolderName)

            if (destDir.exists()) {
                destDir.deleteRecursively()
            }

            if (tempUnzipDir.renameTo(destDir)) {
                Log.d("CommunityWebViewDebug", "Перемещено в: ${destDir.absolutePath}")
            } else {
                destDir.mkdirs()
                tempUnzipDir.copyRecursively(destDir, overwrite = true)
                tempUnzipDir.deleteRecursively()
            }

            projectName
        } catch (e: Exception) {
            e.printStackTrace()
            if (tempUnzipDir.exists()) {
                tempUnzipDir.deleteRecursively()
            }
            DynamicIslandManager.failTask(
                TASK_COMMUNITY_DOWNLOAD,
                appContext.getString(R.string.community_error_unzip, e.message ?: "")
            )
            null
        }
    }

    private fun openImportedProject(appContext: Context, name: String) {
        val projectDir = File(
            DEFAULT_ROOT_DIRECTORY,
            FileMetaDataExtractor.encodeSpecialCharsForFileSystem(name)
        )
        Log.d("CommunityWebViewDebug", "Загрузка импортированного проекта: ${projectDir.absolutePath}")

        val targetContext: Context = if (!isFinishing && !isDestroyed) this else appContext
        ProjectLoader(projectDir, targetContext)
            .setListener(object : ProjectLoader.ProjectLoadListener {
                override fun onLoadFinished(success: Boolean) {
                    if (success) {
                        val intent = Intent(targetContext, ProjectActivity::class.java).apply {
                            putExtra(ProjectActivity.EXTRA_FRAGMENT_POSITION, ProjectActivity.FRAGMENT_SCENES)
                            if (targetContext === appContext) {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                        }
                        targetContext.startActivity(intent)
                        if (targetContext === this@CommunityWebViewActivity && !isFinishing) {
                            finish()
                        }
                    } else {
                        DynamicIslandManager.showError(appContext.getString(R.string.community_load_project_failed))
                    }
                }
            })
            .loadProjectAsync()
    }

    override fun onLoadFinished(success: Boolean) {
        if (success) {
            val intent = Intent(this@CommunityWebViewActivity, ProjectActivity::class.java).apply {
                putExtra(ProjectActivity.EXTRA_FRAGMENT_POSITION, ProjectActivity.FRAGMENT_SCENES)
            }
            startActivity(intent)
            finish()
        } else {
            DynamicIslandManager.showError(getString(R.string.community_load_project_failed))
        }
    }

    override fun onBackPressed() {
        if (webView.canGoBack()) {
            webView.goBack()
        } else {
            super.onBackPressed()
        }
    }

    companion object {
        private const val TASK_COMMUNITY_DOWNLOAD = "community_project_download"
    }
}
