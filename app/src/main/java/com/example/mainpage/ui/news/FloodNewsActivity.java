package com.example.mainpage.ui.news;

import android.os.Bundle;
import android.content.Context;
import android.content.Intent;
import android.content.ActivityNotFoundException;
import android.content.res.Configuration;
import android.net.Uri;
import android.view.View;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;

import com.example.mainpage.R;
import com.example.mainpage.helpers.SafeAreaHelper;
import com.google.android.material.bottomnavigation.BottomNavigationView;

/**
 * Official DOST-PAGASA Weather & Flood News Activity with embedded secure WebView.
 */
public class FloodNewsActivity extends AppCompatActivity {

    private static final String PAGASA_ORIGIN = "https://www.pagasa.dost.gov.ph";

    private WebView webView;
    private View loadError;
    private TextView loadErrorMessage;
    private String requestedPage;
    private String mainFrameUrl;
    private ProgressBar progressBar;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_flood_news);

        Toolbar toolbar = findViewById(R.id.toolbar);
        SafeAreaHelper.apply(this, findViewById(R.id.includeToolbar), null);

        if (toolbar != null) {
            toolbar.setNavigationOnClickListener(v -> finish());
        }

        webView = findViewById(R.id.webView);
        progressBar = findViewById(R.id.progressBar);
        loadError = findViewById(R.id.pagasaLoadError);
        loadErrorMessage = findViewById(R.id.pagasaLoadErrorMessage);
        findViewById(R.id.pagasaRetry).setOnClickListener(v -> loadPage(requestedPage));
        findViewById(R.id.pagasaOpenBrowser).setOnClickListener(v -> {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(requestedPage))
                        .addCategory(Intent.CATEGORY_BROWSABLE));
            } catch (ActivityNotFoundException e) {
                Toast.makeText(this, R.string.pagasa_no_browser, Toast.LENGTH_SHORT).show();
            }
        });

        WebSettings webSettings = webView.getSettings();
        webSettings.setJavaScriptEnabled(true);
        webSettings.setDomStorageEnabled(true);
        webSettings.setLoadWithOverviewMode(true);
        webSettings.setUseWideViewPort(true);
        webSettings.setBuiltInZoomControls(true);
        webSettings.setDisplayZoomControls(false);
        webSettings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        webSettings.setCacheMode(WebSettings.LOAD_DEFAULT);
        webSettings.setAllowFileAccess(false);
        webSettings.setAllowContentAccess(false);

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, android.webkit.WebResourceRequest request) {
                Uri url = request.getUrl();
                String host = url.getHost();
                String scheme = url.getScheme();
                boolean https = "https".equalsIgnoreCase(scheme);
                if (https && ("bagong.pagasa.dost.gov.ph".equalsIgnoreCase(host)
                        || "pagasa.dost.gov.ph".equalsIgnoreCase(host)
                        || "www.pagasa.dost.gov.ph".equalsIgnoreCase(host))
                        && (url.getPort() == -1 || url.getPort() == 443)) {
                    return false;
                }
                if (request.isForMainFrame() && !request.isRedirect() && request.hasGesture()
                        && (https || "http".equalsIgnoreCase(scheme)) && host != null) {
                    try {
                        startActivity(new Intent(Intent.ACTION_VIEW, url).addCategory(Intent.CATEGORY_BROWSABLE));
                    } catch (ActivityNotFoundException ignored) {}
                }
                return true;
            }

            @Override
            public void onPageStarted(WebView view, String url, android.graphics.Bitmap favicon) {
                mainFrameUrl = url;
                progressBar.setVisibility(View.VISIBLE);
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                progressBar.setVisibility(View.GONE);
            }

            @Override
            public void onReceivedError(WebView view, android.webkit.WebResourceRequest request, android.webkit.WebResourceError error) {
                if (request != null && request.isForMainFrame()) {
                    showLoadError(error.getErrorCode() == ERROR_FAILED_SSL_HANDSHAKE
                            ? R.string.pagasa_certificate_error : R.string.pagasa_load_error);
                }
            }

            @Override
            public void onReceivedSslError(WebView view, android.webkit.SslErrorHandler handler, android.net.http.SslError error) {
                handler.cancel();
                // A certificate failure on an embedded image or script must not hide the page.
                String failedUrl = error.getUrl();
                if (failedUrl != null && failedUrl.equals(mainFrameUrl)) {
                    showLoadError(R.string.pagasa_certificate_error);
                }
            }
        });

        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView view, int newProgress) {
                progressBar.setProgress(newProgress);
            }
        });

        BottomNavigationView bottomNav = findViewById(R.id.bottomNavigation);
        bottomNav.setOnItemSelectedListener(item -> {
            int id = item.getItemId();
            if (id == R.id.nav_flood_news) {
                toolbar.setTitle("PAGASA Flood News");
                loadPage(PAGASA_ORIGIN + "/flood");
                return true;
            } else if (id == R.id.nav_weather_forecast) {
                toolbar.setTitle("PAGASA Weather Forecast");
                loadPage(PAGASA_ORIGIN + "/weather");
                return true;
            }
            return false;
        });

        handleIntent(getIntent());
    }

    private void handleIntent(Intent intent) {
        BottomNavigationView nav = findViewById(R.id.bottomNavigation);
        String tab = intent == null ? null : intent.getStringExtra("target_tab");
        nav.setSelectedItemId("weather".equalsIgnoreCase(tab)
                ? R.id.nav_weather_forecast : R.id.nav_flood_news);
    }

    private void loadPage(String url) {
        requestedPage = url;
        mainFrameUrl = url;
        loadError.setVisibility(View.GONE);
        webView.setVisibility(View.VISIBLE);
        webView.loadUrl(url);
    }

    private void showLoadError(int message) {
        progressBar.setVisibility(View.GONE);
        webView.setVisibility(View.INVISIBLE);
        loadErrorMessage.setText(message);
        loadError.setVisibility(View.VISIBLE);
    }

    @Override
    protected void onNewIntent(@androidx.annotation.NonNull android.content.Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIntent(intent);
    }

    @Override
    public void onBackPressed() {
        if (loadError.getVisibility() != View.VISIBLE && webView.canGoBack()) {
            webView.goBack();
        } else {
            super.onBackPressed();
        }
    }

    @Override
    protected void attachBaseContext(Context newBase) {
        Configuration override = new Configuration(newBase.getResources().getConfiguration());
        override.fontScale = 1.0f;
        applyOverrideConfiguration(override);
        super.attachBaseContext(newBase);
    }
}
