package com.o11a1.videotest;

import android.app.AlertDialog;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Multi-select collection drawer, matching the iOS favorite folder sheet:
 * small top radius, no title/close, tall full-width rows, and a centered
 * name dialog for new folders.
 */
final class FavoriteFolderDrawer {
    interface Host {
        void loadFolders(LoadCallback done);
        void toggleFolder(FavoriteFolder folder, boolean on, ToggleCallback done);
        void createFolder(String name, CreateCallback done);
    }

    interface LoadCallback {
        void done(List<FavoriteFolder> folders, String error);
    }

    interface ToggleCallback {
        void done(boolean ok);
    }

    interface CreateCallback {
        void done(FavoriteFolder folder, String error);
    }

    private final Context context;
    private final Host host;
    private final List<FavoriteFolder> folders = new ArrayList<>();
    private final Set<Long> busy = new HashSet<>();
    private final LinearLayout body;
    private final ScrollView scroll;
    private final int maxHeight;
    private Dialog dialog;
    private AlertDialog createDialog;
    private boolean loading = false;
    private String loadError;

    FavoriteFolderDrawer(Context context, Host host, List<FavoriteFolder> initial) {
        this.context = context;
        this.host = host;
        if (initial != null) folders.addAll(initial);
        maxHeight = Math.round(context.getResources().getDisplayMetrics().heightPixels * 0.62f);

        body = new LinearLayout(context);
        body.setOrientation(LinearLayout.VERTICAL);

        scroll = new ScrollView(context) {
            @Override protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                int capped = MeasureSpec.makeMeasureSpec(maxHeight, MeasureSpec.AT_MOST);
                super.onMeasure(widthMeasureSpec, capped);
            }
        };
        scroll.setClipToPadding(false);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(body, new ScrollView.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    boolean isShowing() {
        return dialog != null && dialog.isShowing();
    }

    void dismiss() {
        if (createDialog != null) {
            createDialog.dismiss();
            createDialog = null;
        }
        if (dialog != null) {
            dialog.dismiss();
            dialog = null;
        }
    }

    void show() {
        if (isShowing()) return;
        final Dialog value = new SideLyingDialog(context,
            android.R.style.Theme_Translucent_NoTitleBar);
        dialog = value;

        LinearLayout sheet = new LinearLayout(context);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setClickable(true);
        sheet.setPadding(dp(12), dp(12), dp(12), dp(12) + navigationBar());
        GradientDrawable background = new GradientDrawable();
        background.setColor(NativeTheme.isDark(context) ? 0xFF141416 : 0xFFF7F7FA);
        float radius = dp(8);
        background.setCornerRadii(new float[]{
            radius, radius, radius, radius, 0, 0, 0, 0});
        sheet.setBackground(background);
        sheet.addView(scroll, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        final DrawerRoot root = new DrawerRoot(context, sheet, scroll, value::dismiss);
        root.setBackgroundColor(0x6B000000);
        root.setOnClickListener(v -> value.dismiss());
        FrameLayout.LayoutParams sheetParams = new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sheetParams.gravity = Gravity.BOTTOM;
        root.addView(sheet, sheetParams);
        sheet.setTranslationY(context.getResources().getDisplayMetrics().heightPixels);
        value.setContentView(root);

        Window window = value.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.setDimAmount(0f);
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        }
        value.show();
        if (window != null) {
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        }
        sheet.post(() -> sheet.animate().translationY(0).setDuration(220).start());

        rebuild();
        loadFolders();
    }

    private void loadFolders() {
        if (loading) return;
        loading = true;
        host.loadFolders((list, error) -> {
            loading = false;
            loadError = error;
            if (list != null) {
                folders.clear();
                folders.addAll(list);
            }
            rebuild();
        });
    }

    private void rebuild() {
        if (!isShowing()) return;
        int offset = scroll.getScrollY();
        body.removeAllViews();
        if (folders.isEmpty()) {
            TextView status = new TextView(context);
            status.setText(loadError == null ? "还没有收藏夹" : loadError);
            status.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            status.setTextColor(NativeTheme.tertiary(context));
            status.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(56));
            params.bottomMargin = dp(6);
            body.addView(status, params);
        } else {
            for (FavoriteFolder folder : folders) {
                body.addView(folderRow(folder), rowParams(64));
            }
        }
        body.addView(newFolderRow(), rowParams(56));
        scroll.setScrollY(offset);
    }

    private View folderRow(FavoriteFolder folder) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), dp(10), dp(14), dp(10));
        row.setBackground(NativeTheme.rounded(folder.faved
            ? NativeTheme.navSoft(context)
            : rowColor(), dp(6)));

        LinearLayout copy = new LinearLayout(context);
        copy.setOrientation(LinearLayout.VERTICAL);
        TextView title = new TextView(context);
        title.setText(folder.title);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        title.setTextColor(folder.faved ? NativeTheme.navBlue(context)
            : NativeTheme.foreground(context));
        title.setMaxLines(1);
        copy.addView(title);
        TextView count = new TextView(context);
        count.setText(folder.count + " 个内容");
        count.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        count.setTextColor(NativeTheme.tertiary(context));
        LinearLayout.LayoutParams countParams = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        countParams.topMargin = dp(2);
        copy.addView(count, countParams);
        row.addView(copy, new LinearLayout.LayoutParams(0,
            ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView check = new TextView(context);
        check.setText(folder.faved ? "\u2713" : "\u25CB");
        check.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        check.setTextColor(folder.faved ? NativeTheme.navBlue(context)
            : NativeTheme.tertiary(context));
        check.setGravity(Gravity.CENTER);
        row.addView(check, new LinearLayout.LayoutParams(dp(26), dp(26)));

        row.setOnClickListener(v -> toggle(folder));
        row.setAlpha(busy.contains(folder.id) ? 0.55f : 1f);
        row.setEnabled(!busy.contains(folder.id));
        return row;
    }

    private View newFolderRow() {
        TextView row = new TextView(context);
        row.setText("新建收藏夹");
        row.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        row.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        row.setTextColor(NativeTheme.navBlue(context));
        row.setGravity(Gravity.CENTER);
        row.setBackground(NativeTheme.rounded(rowColor(), dp(6)));
        row.setOnClickListener(v -> showCreateDialog());
        return row;
    }

    private void toggle(FavoriteFolder folder) {
        if (busy.contains(folder.id)) return;
        final boolean next = !folder.faved;
        busy.add(folder.id);
        rebuild();
        host.toggleFolder(folder, next, ok -> {
            busy.remove(folder.id);
            if (ok) {
                folder.faved = next;
                folder.count = Math.max(0, folder.count + (next ? 1 : -1));
            }
            rebuild();
            if (!ok) Toast.makeText(context, "收藏操作失败", Toast.LENGTH_SHORT).show();
        });
    }

    private void showCreateDialog() {
        final EditText input = new EditText(context);
        input.setHint("收藏夹名称");
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        input.setPadding(dp(12), dp(10), dp(12), dp(10));

        FrameLayout field = new FrameLayout(context);
        field.setPadding(dp(20), dp(8), dp(20), 0);
        field.addView(input, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));

        final AlertDialog create = new AlertDialog.Builder(context)
            .setTitle("新建收藏夹")
            .setView(field)
            .setPositiveButton("创建", null)
            .setNegativeButton("取消", null)
            .create();
        create.setOnShowListener(d -> {
            create.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                String name = input.getText().toString().trim();
                if (name.isEmpty()) {
                    input.setError("请输入收藏夹名称");
                    return;
                }
                host.createFolder(name, (folder, error) -> {
                    if (folder == null) {
                        input.setError(error == null ? "新建收藏夹失败" : error);
                        return;
                    }
                    create.dismiss();
                    folders.add(folder);
                    rebuild();
                    host.toggleFolder(folder, true, ok -> {
                        if (ok) {
                            folder.faved = true;
                            folder.count = Math.max(1, folder.count + 1);
                            rebuild();
                        }
                    });
                });
            });
        });
        create.setOnDismissListener(d -> {
            if (createDialog == create) createDialog = null;
        });
        createDialog = create;
        create.show();
        Window window = create.getWindow();
        if (window != null) {
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        }
        input.requestFocus();
    }

    private int rowColor() {
        return NativeTheme.isDark(context) ? 0x14FFFFFF : 0x0A000000;
    }

    private LinearLayout.LayoutParams rowParams(int heightDp) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(heightDp));
        params.bottomMargin = dp(6);
        return params;
    }

    private int dp(float value) {
        return NativeTheme.dp(context, value);
    }

    private int navigationBar() {
        int id = context.getResources().getIdentifier("navigation_bar_height", "dimen", "android");
        return id > 0 ? context.getResources().getDimensionPixelSize(id) : 0;
    }

    private static final class DrawerRoot extends FrameLayout {
        private final View sheet;
        private final ScrollView scroll;
        private final Runnable dismiss;
        private float downY;
        private float downX;
        private boolean dragging;

        DrawerRoot(Context context, View sheet, ScrollView scroll, Runnable dismiss) {
            super(context);
            this.sheet = sheet;
            this.scroll = scroll;
            this.dismiss = dismiss;
            setClickable(true);
        }

        @Override public boolean onInterceptTouchEvent(MotionEvent event) {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downY = event.getY();
                    downX = event.getX();
                    dragging = false;
                    break;
                case MotionEvent.ACTION_MOVE: {
                    float dy = event.getY() - downY;
                    float dx = event.getX() - downX;
                    if (dy > NativeTheme.dp(getContext(), 12)
                            && dy > Math.abs(dx)
                            && scroll.getScrollY() <= 0) {
                        dragging = true;
                        return true;
                    }
                    break;
                }
                default:
                    break;
            }
            return super.onInterceptTouchEvent(event);
        }

        @Override public boolean onTouchEvent(MotionEvent event) {
            if (!dragging) return super.onTouchEvent(event);
            float dy = Math.max(0, event.getY() - downY);
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_MOVE) {
                sheet.setTranslationY(dy);
                return true;
            }
            if (action == MotionEvent.ACTION_UP
                    || action == MotionEvent.ACTION_CANCEL) {
                dragging = false;
                if (dy > NativeTheme.dp(getContext(), 80)) {
                    dismiss.run();
                } else {
                    sheet.animate().translationY(0).setDuration(160).start();
                }
                return true;
            }
            return true;
        }
    }
}
