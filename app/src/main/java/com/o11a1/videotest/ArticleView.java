package com.o11a1.videotest;

import android.content.Context;
import android.graphics.Color;
import android.view.Gravity;
import android.view.View;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Dedicated page for a Bilibili article shared from the dynamic timeline. */
final class ArticleView extends FrameLayout {
    private final WebView webView;

    ArticleView(Context context, long cvid, String articleTitle, Runnable onClose) {
        this(context, cvid > 0
            ? "https://www.bilibili.com/read/cv" + cvid : null,
            articleTitle, onClose);
    }

    ArticleView(Context context, String url, String articleTitle, Runnable onClose) {
        super(context);
        setBackgroundColor(NativeTheme.background(context));

        int status = statusBar(context);
        LinearLayout header = new LinearLayout(context);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(NativeTheme.dp(context, 8), 0, NativeTheme.dp(context, 16), 0);
        header.setBackgroundColor(NativeTheme.background(context));
        FrameLayout.LayoutParams headerParams = new FrameLayout.LayoutParams(
            LayoutParams.MATCH_PARENT, status + NativeTheme.dp(context, 48));
        headerParams.gravity = Gravity.TOP;
        addView(header, headerParams);
        header.setPadding(NativeTheme.dp(context, 8), status,
            NativeTheme.dp(context, 16), 0);

        ImageView back = new ImageView(context);
        back.setImageResource(R.drawable.ic_chevron_down);
        back.setRotation(90f);
        back.setColorFilter(NativeTheme.foreground(context));
        back.setPadding(NativeTheme.dp(context, 10), NativeTheme.dp(context, 10),
            NativeTheme.dp(context, 10), NativeTheme.dp(context, 10));
        back.setOnClickListener(v -> {
            if (onClose != null) onClose.run();
        });
        header.addView(back, new LinearLayout.LayoutParams(
            NativeTheme.dp(context, 40), NativeTheme.dp(context, 40)));

        TextView title = new TextView(context);
        title.setText(articleTitle == null || articleTitle.isEmpty() ? "专栏" : articleTitle);
        title.setTextColor(NativeTheme.foreground(context));
        title.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 16);
        title.setTypeface(NativeTheme.titleTypeface());
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(
            0, LayoutParams.WRAP_CONTENT, 1f);
        titleParams.leftMargin = NativeTheme.dp(context, 4);
        header.addView(title, titleParams);

        View line = new View(context);
        line.setBackgroundColor(NativeTheme.hairline(context));
        FrameLayout.LayoutParams lineParams = new FrameLayout.LayoutParams(
            LayoutParams.MATCH_PARENT, Math.max(1, NativeTheme.dp(context, 0.5f)));
        lineParams.gravity = Gravity.TOP;
        lineParams.topMargin = status + NativeTheme.dp(context, 47);
        addView(line, lineParams);

        webView = new WebView(context);
        webView.setBackgroundColor(NativeTheme.background(context));
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setUserAgentString(
            "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/120.0 Mobile Safari/537.36");
        webView.setWebViewClient(new WebViewClient());
        FrameLayout.LayoutParams webParams = new FrameLayout.LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT);
        webParams.topMargin = status + NativeTheme.dp(context, 48);
        addView(webView, webParams);
        if (url != null && !url.isEmpty()) {
            webView.loadUrl(url);
        }
    }

    void destroy() {
        webView.stopLoading();
        webView.loadUrl("about:blank");
        webView.destroy();
    }

    private static int statusBar(Context context) {
        int id = context.getResources().getIdentifier("status_bar_height", "dimen", "android");
        return id > 0 ? context.getResources().getDimensionPixelSize(id)
            : NativeTheme.dp(context, 24);
    }
}
