package com.o11a1.videotest;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.webkit.CookieManager;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Bilibili's mobile passport page embedded full screen for SMS login. */
final class LoginDialog {
    interface OnLogin {
        void onLogin();
    }

    private static final String LOGIN_URL =
        "https://passport.bilibili.com/h5-app/passport/login?gourl=" +
        "https%3A%2F%2Fwww.bilibili.com%2F";

    private final Dialog dialog;
    private final BiliApi api;
    private final OnLogin onLogin;
    private final boolean mandatory;
    private final Handler main = new Handler(Looper.getMainLooper());
    private WebView webView;
    private boolean stopped = false;

    static void show(Context context, BiliApi api, OnLogin onLogin) {
        show(context, api, onLogin, false);
    }

    static void show(Context context, BiliApi api, OnLogin onLogin, boolean mandatory) {
        new LoginDialog(context, api, onLogin, mandatory).start();
    }

    private LoginDialog(Context context, BiliApi api, OnLogin onLogin, boolean mandatory) {
        this.api = api;
        this.onLogin = onLogin;
        this.mandatory = mandatory;
        Context themed = context;
        dialog = new SideLyingDialog(themed,
            android.R.style.Theme_Material_NoActionBar_Fullscreen);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setCancelable(!mandatory);
        dialog.setCanceledOnTouchOutside(false);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(
                new ColorDrawable(NativeTheme.background(context)));
            dialog.getWindow().setStatusBarColor(Color.TRANSPARENT);
            dialog.getWindow().setNavigationBarColor(NativeTheme.background(context));
        }

        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(NativeTheme.background(context));

        LinearLayout header = new LinearLayout(context);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(NativeTheme.dp(context, 16),
            statusBar(context) + NativeTheme.dp(context, 8),
            NativeTheme.dp(context, 16), NativeTheme.dp(context, 8));
        root.addView(header, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView title = new TextView(context);
        title.setText("登录 B 站");
        title.setTextColor(NativeTheme.foreground(context));
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        title.setTypeface(NativeTheme.titleTypeface());
        title.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(
            0, NativeTheme.dp(context, 40), 1f);
        header.addView(title, titleParams);

        if (mandatory) {
            View spacer = new View(context);
            header.addView(spacer, new LinearLayout.LayoutParams(
                NativeTheme.dp(context, 40), NativeTheme.dp(context, 40)));
        } else {
            TextView close = new TextView(context);
            close.setText("×");
            close.setTextColor(NativeTheme.secondary(context));
            close.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
            close.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL));
            close.setGravity(Gravity.CENTER);
            close.setOnClickListener(v -> dismiss());
            header.addView(close, new LinearLayout.LayoutParams(
                NativeTheme.dp(context, 40), NativeTheme.dp(context, 40)));
        }

        View line = new View(context);
        line.setBackgroundColor(NativeTheme.hairline(context));
        root.addView(line, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1,
            NativeTheme.dp(context, 0.5f))));

        webView = new WebView(context);
        webView.setBackgroundColor(NativeTheme.background(context));
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setLoadWithOverviewMode(true);
        settings.setUseWideViewPort(true);
        settings.setSupportZoom(false);
        settings.setBuiltInZoomControls(false);
        settings.setUserAgentString(
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36");
        CookieManager cookies = CookieManager.getInstance();
        cookies.setAcceptCookie(true);
        cookies.setAcceptThirdPartyCookies(webView, true);
        webView.setWebChromeClient(new WebChromeClient());
        webView.setWebViewClient(new WebViewClient() {
            @Override public void onPageFinished(WebView view, String url) {
                view.evaluateJavascript(
                    "(function(){var s=document.createElement('style');" +
                    "s.textContent='.v-nav-bar-wrapper{display:none!important}" +
                    ".v-nav-bar__placeholder{height:0!important}" +
                    ".login-content{padding-top:8px!important}';" +
                    "document.head.appendChild(s);})();", null);
                checkCookies();
            }
        });
        root.addView(webView, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        dialog.setContentView(root);

        if (mandatory) {
            dialog.setOnKeyListener((d, keyCode, event) ->
                keyCode == android.view.KeyEvent.KEYCODE_BACK);
        }
        dialog.setOnDismissListener(d -> stop());
    }

    private void start() {
        dialog.show();
        webView.loadUrl(LOGIN_URL);
        main.postDelayed(this::checkCookies, 1000);
    }

    private void checkCookies() {
        if (stopped) return;
        CookieManager cookies = CookieManager.getInstance();
        String header = cookies.getCookie("https://passport.bilibili.com");
        String www = cookies.getCookie("https://www.bilibili.com");
        if (header == null) header = "";
        if (www != null && !www.isEmpty()) {
            if (!header.isEmpty()) header += "; ";
            header += www;
        }
        if (!header.contains("SESSDATA=")) {
            main.postDelayed(this::checkCookies, 1000);
            return;
        }
        cookies.flush();
        api.importCookieHeader(header);
        if (onLogin != null) onLogin.onLogin();
        dismiss();
    }

    private void stop() {
        stopped = true;
        main.removeCallbacksAndMessages(null);
        if (webView != null) {
            webView.stopLoading();
            webView.loadUrl("about:blank");
            webView.removeAllViews();
            webView.destroy();
            webView = null;
        }
    }

    private void dismiss() {
        if (stopped) return;
        stop();
        if (dialog.isShowing()) dialog.dismiss();
    }

    private static int statusBar(Context context) {
        int id = context.getResources().getIdentifier(
            "status_bar_height", "dimen", "android");
        return id > 0 ? context.getResources().getDimensionPixelSize(id)
            : NativeTheme.dp(context, 24);
    }
}
