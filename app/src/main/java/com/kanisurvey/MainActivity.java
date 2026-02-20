package com.kanisurvey;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;

import java.io.File;

public class MainActivity extends AppCompatActivity {

    private WebView webView;
    private static final int PERM_CODE = 101;
    // Folder on phone: Phone Storage/Kani app/
    private static final String KANI_FOLDER = "Kani app";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        webView = findViewById(R.id.webView);
        setupWebView();

        if (needsPermission()) {
            requestPermission();
        } else {
            loadHTML();
        }
    }

    // ─── WebView Setup ────────────────────────────────────────
    private void setupWebView() {
        WebSettings s = webView.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(true);
        s.setAllowContentAccess(true);
        s.setAllowFileAccessFromFileURLs(true);
        s.setAllowUniversalAccessFromFileURLs(true);
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);
        s.setBuiltInZoomControls(true);
        s.setDisplayZoomControls(false);
        s.setSupportZoom(true);

        // Inject Android bridge so JS can call window.Android.openPDF(path)
        webView.addJavascriptInterface(new AndroidBridge(), "Android");

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, android.webkit.WebResourceRequest request) {
                // This handles any leftover anchor-click PDF attempts
                String url = request.getUrl().toString();
                if (url.toLowerCase().endsWith(".pdf")) {
                    String path = Uri.decode(url).replace("file://", "");
                    openPdfFile(new File(path));
                    return true;
                }
                return false;
            }
        });
    }

    // ─── Load HTML ────────────────────────────────────────────
    private void loadHTML() {
        // Check if user placed HTML in Phone Storage/Kani app/
        File externalHTML = new File(
            Environment.getExternalStorageDirectory(),
            KANI_FOLDER + "/kani_survey_webapp_FINAL.html"
        );

        if (externalHTML.exists()) {
            // Load from phone storage (user can update HTML without reinstalling app)
            webView.loadUrl("file://" + externalHTML.getAbsolutePath());
        } else {
            // Load bundled HTML from APK assets — always works
            webView.loadUrl("file:///android_asset/index.html");
        }
    }

    // ─── Android JS Bridge ────────────────────────────────────
    public class AndroidBridge {

        // Called by JS: window.Android.openPDF("pdf/claims/.../CL001.pdf")
        @JavascriptInterface
        public void openPDF(String relativePath) {
            // Build full path: Phone Storage/Kani app/pdf/claims/.../CL001.pdf
            File pdf = new File(
                Environment.getExternalStorageDirectory(),
                KANI_FOLDER + "/" + relativePath
            );

            runOnUiThread(() -> {
                if (pdf.exists()) {
                    openPdfFile(pdf);
                } else {
                    // Show clear message with expected path
                    String msg = "PDF not found!\n\n"
                        + "Expected at:\n"
                        + "Phone Storage/" + KANI_FOLDER + "/" + relativePath
                        + "\n\nCopy your PDFs to phone first.";
                    Toast.makeText(MainActivity.this, msg, Toast.LENGTH_LONG).show();
                }
            });
        }

        // Called by JS: window.Android.getBasePath()
        @JavascriptInterface
        public String getBasePath() {
            return Environment.getExternalStorageDirectory().getAbsolutePath()
                + "/" + KANI_FOLDER + "/";
        }

        // Called by JS to check if running on Android
        @JavascriptInterface
        public boolean isAndroid() {
            return true;
        }
    }

    // ─── Open PDF using native viewer ─────────────────────────
    private void openPdfFile(File pdf) {
        try {
            Uri uri = FileProvider.getUriForFile(
                this,
                "com.kanisurvey.provider",
                pdf
            );

            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(uri, "application/pdf");
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            intent.addFlags(Intent.FLAG_ACTIVITY_NO_HISTORY);

            // Try to open directly, fall back to chooser
            try {
                startActivity(intent);
            } catch (Exception e) {
                startActivity(Intent.createChooser(intent, "Open PDF"));
            }

        } catch (Exception e) {
            Toast.makeText(this,
                "Error opening PDF: " + e.getMessage()
                + "\n\nInstall a PDF viewer app (Adobe, Drive, etc.)",
                Toast.LENGTH_LONG).show();
        }
    }

    // ─── Permissions ──────────────────────────────────────────
    private boolean needsPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            return !Environment.isExternalStorageManager();
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            return ContextCompat.checkSelfPermission(this,
                Manifest.permission.READ_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED;
        }
        return false;
    }

    private void requestPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            // Android 11+ needs special all-files permission
            try {
                Intent intent = new Intent(
                    android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    Uri.parse("package:" + getPackageName())
                );
                startActivityForResult(intent, PERM_CODE);
            } catch (Exception e) {
                // Fallback: just load anyway, PDF opening will show error if no access
                loadHTML();
            }
        } else {
            ActivityCompat.requestPermissions(this,
                new String[]{Manifest.permission.READ_EXTERNAL_STORAGE},
                PERM_CODE);
        }
    }

    @Override
    public void onRequestPermissionsResult(int code,
            @NonNull String[] perms, @NonNull int[] results) {
        super.onRequestPermissionsResult(code, perms, results);
        loadHTML(); // load regardless
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        loadHTML(); // after permission dialog, load HTML
    }

    // ─── Back button ──────────────────────────────────────────
    @Override
    public void onBackPressed() {
        if (webView.canGoBack()) {
            webView.goBack();
        } else {
            super.onBackPressed();
        }
    }
}
