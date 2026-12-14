package me.aap.fermata.addon.catalog;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.view.KeyEvent;
import android.net.Uri;
import android.webkit.SslErrorHandler;
import android.net.http.SslError;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;

/**
 * Curated religious learning library. Pages are hosted by official Diyanet
 * services and remain inside the application WebView.
 */
public final class ReligiousLibraryDialog {
    private static final String GOLD = "#D6B15C";
    private static final String[] TITLES = {
            "Kur’an-ı Kerim, Meal ve Elifba",
            "Kur’an Tefsiri",
            "Siyer ve Peygamberler Tarihi",
            "Hadis ve Buhârî Dersleri",
            "Dini Eğitim ve Temel Bilgiler",
            "Diyanet TV – Dini Program Arşivi"
    };
    private static final String[] URLS = {
            "https://kuran.diyanet.gov.tr/",
            "https://kuran.diyanet.gov.tr/tefsir",
            "https://diyanet.tv/nebiler-tarihi",
            "https://diyanet.tv/arsiv%2C200",
            "https://diyanet.tv/arsiv%2C201",
            "https://diyanet.tv/arsiv%2C255"
    };

    private ReligiousLibraryDialog() { }

    public static void show(Context context) {
        new AlertDialog.Builder(context)
                .setTitle("Gezgin · Dini İçerik Kütüphanesi")
                .setItems(TITLES, (dialog, which) -> openPage(context, TITLES[which], URLS[which]))
                .setNegativeButton("Kapat", null)
                .show();
    }

    private static void openPage(Context context, String title, String address) {
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.rgb(18, 18, 18));

        LinearLayout bar = new LinearLayout(context);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setPadding(dp(context, 12), dp(context, 8), dp(context, 12), dp(context, 8));
        bar.setGravity(android.view.Gravity.CENTER_VERTICAL);

        TextView heading = new TextView(context);
        heading.setText(title);
        heading.setTextColor(Color.parseColor(GOLD));
        heading.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        heading.setTextSize(16);
        heading.setMaxLines(2);
        bar.addView(heading, new LinearLayout.LayoutParams(0, -2, 1));

        WebView web = new WebView(context);
        web.setBackgroundColor(Color.WHITE);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setAllowFileAccess(false);
        web.getSettings().setAllowContentAccess(false);
        web.getSettings().setMixedContentMode(android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        web.getSettings().setDomStorageEnabled(true);
        web.getSettings().setLoadWithOverviewMode(true);
        web.getSettings().setUseWideViewPort(true);
        web.getSettings().setBuiltInZoomControls(true);
        web.getSettings().setDisplayZoomControls(false);
        web.setWebChromeClient(new WebChromeClient());
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return !isTrustedUrl(request.getUrl());
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, String url) {
                return url == null || !isTrustedUrl(Uri.parse(url));
            }

            @Override
            public void onReceivedSslError(WebView view, SslErrorHandler handler, SslError error) {
                handler.cancel();
            }
        });

        Button back = new Button(context);
        back.setText("‹ Geri");
        back.setTextColor(Color.parseColor(GOLD));
        back.setAllCaps(false);
        back.setOnClickListener(v -> {
            if (web.canGoBack()) web.goBack();
            else show(context);
        });
        bar.addView(back, new LinearLayout.LayoutParams(-2, -2));

        root.addView(bar, new LinearLayout.LayoutParams(-1, -2));
        root.addView(web, new LinearLayout.LayoutParams(-1, 0, 1));

        AlertDialog page = new AlertDialog.Builder(context)
                .setView(root)
                .setNegativeButton("Kapat", null)
                .create();
        page.setOnKeyListener((d, keyCode, event) -> {
            if (keyCode == KeyEvent.KEYCODE_BACK && event.getAction() == KeyEvent.ACTION_UP && web.canGoBack()) {
                web.goBack();
                return true;
            }
            return false;
        });
        page.setOnDismissListener(d -> {
            web.stopLoading();
            web.loadUrl("about:blank");
            web.clearHistory();
            web.removeAllViews();
            web.destroy();
        });
        page.show();
        page.getWindow().setLayout(-1, -1);
        web.loadUrl(address);
    }

    private static boolean isTrustedUrl(Uri uri) {
        if (uri == null || !"https".equalsIgnoreCase(uri.getScheme())) return false;
        String host = uri.getHost();
        if (host == null) return false;
        host = host.toLowerCase(java.util.Locale.ROOT);
        return "kuran.diyanet.gov.tr".equals(host)
                || "diyanet.tv".equals(host)
                || host.endsWith(".diyanet.tv");
    }

    private static int dp(Context context, int value) {
        return (int) (value * context.getResources().getDisplayMetrics().density + 0.5f);
    }
}
