package org.catrobat.catroid.ui;

import android.annotation.SuppressLint;
import android.app.DownloadManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.preference.PreferenceManager;
import android.util.Log;
import android.view.KeyEvent;
import android.webkit.CookieManager;
import android.webkit.URLUtil;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import com.danvexteam.lunoscript_annotations.LunoClass;
import com.google.common.annotations.VisibleForTesting;

import org.catrobat.catroid.BuildConfig;
import org.catrobat.catroid.R;
import org.catrobat.catroid.common.Constants;
import org.catrobat.catroid.common.FlavoredConstants;
import org.catrobat.catroid.ui.design.DynamicIslandManager;
import org.catrobat.catroid.utils.MediaDownloader;
import org.catrobat.catroid.utils.ProjectDownloadUtil;
import org.catrobat.catroid.utils.Utils;
import org.catrobat.catroid.web.Cookie;
import org.catrobat.catroid.web.GlobalProjectDownloadQueue;
import org.catrobat.catroid.web.ProjectDownloader;

import java.io.File;
import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.res.ResourcesCompat;

import static org.catrobat.catroid.common.Constants.MAIN_URL_HTTPS;
import static org.catrobat.catroid.common.Constants.MEDIA_LIBRARY_CACHE_DIRECTORY;
import static org.catrobat.catroid.common.FlavoredConstants.CATROBAT_HELP_URL;
import static org.catrobat.catroid.common.FlavoredConstants.LIBRARY_BASE_URL;
import static org.catrobat.catroid.ui.MainMenuActivity.surveyCampaign;

@SuppressLint("SetJavaScriptEnabled")
@LunoClass
public class WebViewActivity extends AppCompatActivity {

    private static final String TAG = WebViewActivity.class.getSimpleName();
    private static final String TASK_WEB_PAGE = "webview_page_load";
    private static final String TASK_MEDIA_DOWNLOAD = "webview_media_download";

    public static final String INTENT_PARAMETER_URL = "url";
    public static final String INTENT_FORCE_OPEN_IN_APP = "openInApp";
    public static final String ANDROID_APPLICATION_EXTENSION = ".apk";
    public static final String MEDIA_FILE_PATH = "media_file_path";
    private static final String PACKAGE_NAME_WHATSAPP = "com.whatsapp";

    private WebView webView;
    private boolean allowGoBack = false;
    private boolean forceOpenInApp = false;
    private boolean isPageLoadingInIsland = false;
    private String currentMediaName = "";
    private Intent resultIntent = new Intent();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_webview);

        String url = getIntent().getStringExtra(INTENT_PARAMETER_URL);
        if (url == null) {
            url = FlavoredConstants.BASE_URL_HTTPS;
        }

        forceOpenInApp = getIntent().getBooleanExtra(INTENT_FORCE_OPEN_IN_APP, false);

        webView = findViewById(R.id.webView);
        webView.setBackgroundColor(ResourcesCompat.getColor(getResources(), R.color.nc_bg, null));
        webView.setWebViewClient(new MyWebViewClient());
        webView.getSettings().setJavaScriptEnabled(true);
        String language = String.valueOf(Constants.CURRENT_CATROBAT_LANGUAGE_VERSION);
        String flavor = Constants.FLAVOR_DEFAULT;
        String version = Utils.getVersionName(getApplicationContext());
        String platform = Constants.PLATFORM_DEFAULT;
        String buildType = BuildConfig.FLAVOR.equals("pocketCodeBeta") ? "debug" : BuildConfig.BUILD_TYPE;
        webView.getSettings().setUserAgentString("Catrobat/" + language + " " + flavor + "/"
                + version + " Platform/" + platform + " BuildType/" + buildType);

        setLoginCookies(url, PreferenceManager.getDefaultSharedPreferences(getApplicationContext()), CookieManager.getInstance());
        webView.loadUrl(url);

        webView.setDownloadListener((downloadUrl, userAgent, contentDisposition, mimetype, contentLength) -> {
            if (getExtensionFromContentDisposition(contentDisposition).contains(Constants.CATROBAT_EXTENSION) && !downloadUrl.contains(LIBRARY_BASE_URL)) {
                new ProjectDownloader(GlobalProjectDownloadQueue.INSTANCE.getQueue(), downloadUrl,
                        ProjectDownloadUtil.INSTANCE).download(this);
            } else if (downloadUrl.contains(LIBRARY_BASE_URL)) {
                String fileName = URLUtil.guessFileName(downloadUrl, contentDisposition, mimetype);

                MEDIA_LIBRARY_CACHE_DIRECTORY.mkdirs();
                if (!MEDIA_LIBRARY_CACHE_DIRECTORY.isDirectory()) {
                    Log.e(TAG, "Cannot create " + MEDIA_LIBRARY_CACHE_DIRECTORY);
                    return;
                }

                File file = new File(MEDIA_LIBRARY_CACHE_DIRECTORY, fileName);
                resultIntent.putExtra(MEDIA_FILE_PATH, file.getAbsolutePath());
                new MediaDownloader(this)
                        .startDownload(this, downloadUrl, fileName, file.getAbsolutePath());
            } else {
                DownloadManager.Request request = new DownloadManager.Request(Uri.parse(downloadUrl));
                String projectName = ProjectDownloader.Companion.getProjectNameFromUrl(downloadUrl);
                request.setTitle(getString(R.string.notification_download_title_pending) + " " + projectName);
                request.setDescription(getString(R.string.notification_download_pending));
                request.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
                request.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS,
                        projectName + ANDROID_APPLICATION_EXTENSION);
                request.setMimeType(mimetype);

                DownloadManager downloadManager = (DownloadManager) getSystemService(Context.DOWNLOAD_SERVICE);
                downloadManager.enqueue(request);
            }
        });
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if ((keyCode == KeyEvent.KEYCODE_BACK) && webView.canGoBack()) {
            allowGoBack = false;
            webView.goBack();
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    private String resolveLoadingTitle() {
        int resId = getResources().getIdentifier("loading", "string", getPackageName());
        return resId != 0 ? getString(resId) : getString(R.string.app_name);
    }

    private class MyWebViewClient extends WebViewClient {
        @Override
        public void onPageStarted(WebView view, String urlClient, Bitmap favicon) {
            if (!isPageLoadingInIsland && !allowGoBack) {
                isPageLoadingInIsland = true;
                String host = urlClient != null ? Uri.parse(urlClient).getHost() : null;
                DynamicIslandManager.startTask(TASK_WEB_PAGE, resolveLoadingTitle(), host, -1);
            } else if (allowGoBack && (urlClient.equals(FlavoredConstants.BASE_URL_HTTPS)
                    || urlClient.equals(Constants.BASE_APP_URL_HTTPS))) {
                allowGoBack = false;
                onBackPressed();
            }
        }

        @Override
        public void onPageFinished(WebView view, String url) {
            allowGoBack = true;
            if (isPageLoadingInIsland) {
                isPageLoadingInIsland = false;
                DynamicIslandManager.removeTaskSilently(TASK_WEB_PAGE);
            }
        }

        @Override
        public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
            if (request != null && request.getUrl() != null) {
                return shouldOverrideUrlLoading(view, request.getUrl().toString());
            }
            return false;
        }

        @Override
        public boolean shouldOverrideUrlLoading(WebView view, String url) {
            if (url == null) {
                return false;
            }

            if (url.startsWith(Constants.WHATSAPP_URI)) {
                try {
                    Uri uri = Uri.parse(url);
                    Intent intent = new Intent(Intent.ACTION_VIEW, uri);
                    intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                    startActivity(intent);
                } catch (android.content.ActivityNotFoundException e) {
                    DynamicIslandManager.showError(getString(R.string.error_no_whatsapp));
                }
                return true;
            } else if (!forceOpenInApp && checkIfWebViewVisitExternalWebsite(url)) {
                Uri uri = Uri.parse(url);
                Intent intent = new Intent(Intent.ACTION_VIEW, uri);
                try {
                    startActivity(intent);
                } catch (android.content.ActivityNotFoundException e) {
                    if (url.startsWith("tg://")) {
                        String fallbackUrl = getTelegramFallbackUrl(url);
                        if (fallbackUrl != null) {
                            try {
                                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(fallbackUrl)));
                            } catch (android.content.ActivityNotFoundException ex) {
                                DynamicIslandManager.showError(getString(R.string.error_unknown_error));
                            }
                        } else {
                            DynamicIslandManager.showError(getString(R.string.error_unknown_error));
                        }
                    } else {
                        DynamicIslandManager.showError(getString(R.string.error_unknown_error));
                    }
                }
                return true;
            }
            return false;
        }

        private String getTelegramFallbackUrl(String tgUrl) {
            if (tgUrl == null) {
                return null;
            }
            if (tgUrl.startsWith("tg://resolve?domain=")) {
                return tgUrl.replace("tg://resolve?domain=", "https://t.me/");
            } else if (tgUrl.startsWith("tg://resolve/?domain=")) {
                return tgUrl.replace("tg://resolve/?domain=", "https://t.me/");
            } else if (tgUrl.startsWith("tg://join?invite=")) {
                return tgUrl.replace("tg://join?invite=", "https://t.me/joinchat/");
            } else if (tgUrl.startsWith("tg://join/?invite=")) {
                return tgUrl.replace("tg://join/?invite=", "https://t.me/joinchat/");
            }
            return null;
        }

        @Override
        public void onReceivedError(WebView view, int errorCode, String description, String failingUrl) {
            if (isPageLoadingInIsland) {
                isPageLoadingInIsland = false;
                DynamicIslandManager.removeTaskSilently(TASK_WEB_PAGE);
            }
            if (Utils.checkIsNetworkAvailableAndShowErrorMessage(WebViewActivity.this)) {
                DynamicIslandManager.showError(getString(R.string.error_unknown_error));
            }

            if (errorCode == ERROR_CONNECT
                    || errorCode == ERROR_FILE_NOT_FOUND
                    || errorCode == ERROR_HOST_LOOKUP
                    || errorCode == ERROR_TIMEOUT
                    || errorCode == ERROR_PROXY_AUTHENTICATION
                    || errorCode == ERROR_UNKNOWN) {
                setContentView(R.layout.activity_network_error);
                setSupportActionBar(findViewById(R.id.toolbar));
                getSupportActionBar().setIcon(R.drawable.pc_toolbar_icon);
                getSupportActionBar().setTitle(R.string.app_name);
            } else {
                Log.e(TAG, "couldn't connect to the server! info: " + description + " : " + errorCode);
            }
        }

        private boolean checkIfWebViewVisitExternalWebsite(String url) {
            return (!url.contains(MAIN_URL_HTTPS) || url.contains(CATROBAT_HELP_URL))
                    && !url.contains(LIBRARY_BASE_URL);
        }
    }

    public void createProgressDialog(String mediaName) {
        currentMediaName = mediaName != null ? mediaName : "";
        DynamicIslandManager.startTask(
                TASK_MEDIA_DOWNLOAD,
                getString(R.string.notification_download_title_pending) + currentMediaName,
                getString(R.string.notification_download_pending),
                0
        );
    }

    public void updateProgressDialog(long progress) {
        int clamped = (int) Math.max(0, Math.min(100, progress));
        if (progress >= 100) {
            DynamicIslandManager.completeTask(
                    TASK_MEDIA_DOWNLOAD,
                    getString(R.string.notification_download_title_pending) + currentMediaName
            );
            if (!isFinishing()) {
                setResult(RESULT_OK, resultIntent);
                finish();
            }
        } else {
            DynamicIslandManager.updateTask(
                    TASK_MEDIA_DOWNLOAD,
                    clamped,
                    getString(R.string.notification_download_title_pending) + currentMediaName,
                    clamped + "%"
            );
        }
    }

    public void dismissProgressDialog() {
        DynamicIslandManager.removeTaskSilently(TASK_MEDIA_DOWNLOAD);
    }

    public Intent getResultIntent() {
        return resultIntent;
    }

    public void setResultIntent(Intent intent) {
        resultIntent = intent;
    }

    private String getExtensionFromContentDisposition(String contentDisposition) {
        int extensionIndex = contentDisposition.lastIndexOf('.');
        String extension = contentDisposition.substring(extensionIndex);
        extension = extension.substring(0, extension.length() - 1);
        return extension;
    }

    @VisibleForTesting
    public static void setLoginCookies(String url, SharedPreferences sharedPreferences, CookieManager cookieManager) {
        String username = sharedPreferences.getString(Constants.USERNAME, Constants.NO_USERNAME);
        String token = sharedPreferences.getString(Constants.TOKEN, Constants.NO_TOKEN);

        if (username.equals(Constants.NO_USERNAME) || token.equals(Constants.NO_TOKEN)) {
            return;
        }

        String encodedUsername;
        try {
            encodedUsername = URLEncoder.encode(username, "UTF-8");
        } catch (UnsupportedEncodingException e) {
            Log.e(TAG, Log.getStackTraceString(e));
            return;
        }

        Cookie usernameCookie = new Cookie(Constants.USERNAME_COOKIE_NAME, encodedUsername);
        Cookie tokenCookie = new Cookie(Constants.TOKEN_COOKIE_NAME, token);
        cookieManager.setCookie(url, usernameCookie.generateCookieString());
        cookieManager.setCookie(url, tokenCookie.generateCookieString());
    }

    public static void clearCookies() {
        CookieManager.getInstance().removeAllCookies(null);
        CookieManager.getInstance().flush();
    }

    private boolean isWhatsappInstalled() {
        PackageManager packageManager = getPackageManager();
        try {
            packageManager.getPackageInfo(PACKAGE_NAME_WHATSAPP, PackageManager.GET_ACTIVITIES);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    @Override
    protected void onDestroy() {
        DynamicIslandManager.removeTaskSilently(TASK_WEB_PAGE);
        DynamicIslandManager.removeTaskSilently(TASK_MEDIA_DOWNLOAD);
        webView.setDownloadListener(null);
        webView.destroy();

        if (surveyCampaign != null) {
            surveyCampaign.showSurvey(this);
        }

        super.onDestroy();
    }
}
