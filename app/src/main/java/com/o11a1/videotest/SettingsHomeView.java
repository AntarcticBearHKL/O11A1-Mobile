package com.o11a1.videotest;

import android.content.Context;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Home-level settings landing page; the detailed options stay in the settings sheet. */
final class SettingsHomeView extends FrameLayout {
    SettingsHomeView(Context context, Runnable openSettings) {
        super(context);
        setBackgroundColor(NativeTheme.background(context));

        LinearLayout stack = new LinearLayout(context);
        stack.setOrientation(LinearLayout.VERTICAL);
        stack.setPadding(NativeTheme.dp(context, 20), statusBar(context) + NativeTheme.dp(context, 22),
            NativeTheme.dp(context, 20), 0);
        addView(stack, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        TextView title = new TextView(context);
        title.setText("设置");
        title.setTextColor(NativeTheme.foreground(context));
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 26);
        title.setTypeface(NativeTheme.titleTypeface());
        stack.addView(title);

        TextView hint = new TextView(context);
        hint.setText("外观、清晰度、播放列表、弹幕、预览和账号");
        hint.setTextColor(NativeTheme.tertiary(context));
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        hint.setPadding(0, NativeTheme.dp(context, 6), 0, NativeTheme.dp(context, 18));
        stack.addView(hint);

        TextView row = new TextView(context);
        row.setText("打开设置");
        row.setTextColor(NativeTheme.foreground(context));
        row.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(NativeTheme.dp(context, 16), 0, NativeTheme.dp(context, 16), 0);
        row.setBackground(NativeTheme.rounded(
            NativeTheme.isDark(context) ? 0x1AFFFFFF : 0x0A000000,
            NativeTheme.dp(context, 14)));
        row.setOnClickListener(v -> {
            if (openSettings != null) openSettings.run();
        });
        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
            LayoutParams.MATCH_PARENT, NativeTheme.dp(context, 56));
        rowParams.bottomMargin = NativeTheme.dp(context, 12);
        stack.addView(row, rowParams);
    }

    private static int statusBar(Context context) {
        int id = context.getResources().getIdentifier("status_bar_height", "dimen", "android");
        return id > 0 ? context.getResources().getDimensionPixelSize(id)
            : NativeTheme.dp(context, 24);
    }
}
