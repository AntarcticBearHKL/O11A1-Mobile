package com.o11a1.videotest;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.PictureInPictureParams;
import android.content.pm.ActivityInfo;
import android.content.res.Configuration;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.util.Rational;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.Toast;

public final class MainActivity extends Activity
        implements FeedView.Host, MyView.Host, SettingsHomeView.Host {
    private CookieStore cookies;
    private BiliApi api;
    private BiliExtras extras;
    private FrameLayout root;
    private FrameLayout content;
    private GlassTabBarView tabBar;
    private ImageButton settingsButton;
    private ImageButton myButton;
    private FeedView feed;
    private VideoListView following;
    private DynamicView dynamic;
    private FishView fish;
    private MyView myView;
    private ModuleView moduleView;
    private SidebarView sidebarView;
    private View currentView;
    private PlayerOverlay overlay;
    private android.app.Dialog profileDialog;
    private HomeLoadingView homeLoadingView;
    private boolean feedReady = false;
    private boolean loginGateShown = false;
    private boolean toolbarHidden;
    private boolean searchVisible;
    private String fourthId = "settings";
    private String fourthTitle = "设置";
    private int fourthIcon = android.R.drawable.ic_menu_manage;
    private View fourthView;
    private String currentEntryId = "recommend";
    private MultiFingerGesture sideLyingGesture;

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        NativeTheme.applySystemBars(this);
        getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(
            NativeTheme.background(this)));

        cookies = new CookieStore(this);
        api = new BiliApi(cookies);
        extras = new BiliExtras(cookies, api);
        WatchStore.init(this);

        buildShell();
        currentEntryId = "recommend";
        showTab(0);
        showHomeLoading();
    }

    private void buildShell() {
        root = new FrameLayout(this);
        root.setBackgroundColor(NativeTheme.background(this));
        setContentView(root);
        sideLyingGesture = new MultiFingerGesture(this,
            () -> SideLyingToggle.toggle(this, root));

        content = new FrameLayout(this);
        content.setBackgroundColor(NativeTheme.background(this));
        root.addView(content, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        tabBar = new GlassTabBarView(this);
        tabBar.setOnSelect(this::selectEntry);
        tabBar.setOnReselect(this::reselectEntry);
        FrameLayout.LayoutParams tabParams = new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, NativeTheme.dp(this, 76));
        tabParams.gravity = Gravity.BOTTOM;
        tabParams.leftMargin = NativeTheme.dp(this, 12);
        tabParams.rightMargin = NativeTheme.dp(this, 12);
        tabParams.bottomMargin = NativeTheme.dp(this, 10) + bottomInset();
        root.addView(tabBar, tabParams);

        settingsButton = new ImageButton(this);
        settingsButton.setImageResource(android.R.drawable.ic_menu_manage);
        settingsButton.setColorFilter(NativeTheme.foreground(this));
        settingsButton.setBackground(NativeTheme.rounded(NativeTheme.glass(this), NativeTheme.dp(this, 20)));
        settingsButton.setPadding(NativeTheme.dp(this, 9), NativeTheme.dp(this, 9),
            NativeTheme.dp(this, 9), NativeTheme.dp(this, 9));
        settingsButton.setOnClickListener(v -> showSettings());
        FrameLayout.LayoutParams settingsParams = new FrameLayout.LayoutParams(
            NativeTheme.dp(this, 40), NativeTheme.dp(this, 40));
        settingsParams.gravity = Gravity.TOP | Gravity.END;
        settingsParams.rightMargin = NativeTheme.dp(this, 16);
        settingsParams.topMargin = statusBar() + NativeTheme.dp(this, 6);
        root.addView(settingsButton, settingsParams);

        myButton = new ImageButton(this);
        myButton.setImageResource(android.R.drawable.ic_menu_myplaces);
        myButton.setColorFilter(NativeTheme.foreground(this));
        myButton.setBackground(NativeTheme.rounded(NativeTheme.glass(this), NativeTheme.dp(this, 20)));
        myButton.setPadding(NativeTheme.dp(this, 9), NativeTheme.dp(this, 9),
            NativeTheme.dp(this, 9), NativeTheme.dp(this, 9));
        myButton.setOnClickListener(v -> openMyView());
        FrameLayout.LayoutParams myParams = new FrameLayout.LayoutParams(
            NativeTheme.dp(this, 40), NativeTheme.dp(this, 40));
        myParams.gravity = Gravity.TOP | Gravity.START;
        myParams.leftMargin = NativeTheme.dp(this, 16);
        myParams.topMargin = statusBar() + NativeTheme.dp(this, 6);
        root.addView(myButton, myParams);

        // The original home has no top buttons. My and settings live in the
        // left navigation drawer; keep these views invisible for compatibility.
        settingsButton.setVisibility(View.GONE);
        myButton.setVisibility(View.GONE);
    }

    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        boolean swallow = sideLyingGesture != null && sideLyingGesture.onTouch(event);
        if (swallow) {
            if (sideLyingGesture.takeCancelRequest()) {
                MotionEvent cancel = MotionEvent.obtain(event);
                cancel.setAction(MotionEvent.ACTION_CANCEL);
                super.dispatchTouchEvent(cancel);
                cancel.recycle();
            }
            return true;
        }
        return super.dispatchTouchEvent(event);
    }

    private void showHomeLoading() {
        if (homeLoadingView != null || feedReady) return;
        HomeLoadingView view = new HomeLoadingView(this);
        homeLoadingView = view;
        root.addView(view, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.bringChildToFront(view);
        tabBar.setHidden(true, false);
        view.start();
    }

    @Override public void onFeedReady() {
        feedReady = true;
        if (homeLoadingView == null) return;
        HomeLoadingView view = homeLoadingView;
        homeLoadingView = null;
        view.finish(() -> {
            root.removeView(view);
            view.destroy();
            if (!isFinishing()) {
                tabBar.setHidden(toolbarHidden, false);
                if (!cookies.loggedIn()) showLogin(true);
            }
        });
    }

    private int statusBar() {
        int id = getResources().getIdentifier("status_bar_height", "dimen", "android");
        return id > 0 ? getResources().getDimensionPixelSize(id) : NativeTheme.dp(this, 24);
    }

    private int bottomInset() {
        int id = getResources().getIdentifier("navigation_bar_height", "dimen", "android");
        return id > 0 ? getResources().getDimensionPixelSize(id) : 0;
    }

    private void updateTabBarStyle() {
        if (tabBar == null) return;
        tabBar.setForcedDark("recommend".equals(currentEntryId)
            && feed != null && feed.isImmersiveMode());
    }

    private void showTab(int index) {
        if (currentView != null) content.removeView(currentView);
        toolbarHidden = false;
        if (overlay == null && myView == null && moduleView == null) {
            tabBar.setHidden(false, false);
        }
        String entryId;
        boolean createdDynamic = false;
        switch (index) {
            case 0:
                if (feed == null) feed = new FeedView(this, api, extras, cookies, this);
                currentView = feed;
                entryId = "recommend";
                break;
            case 1:
                if (dynamic == null) {
                    dynamic = new DynamicView(this, extras,
                        (item, source) -> openPlayer(item, source),
                        this::openDynamicComments, this::openProfile,
                        this::openArticle, this::openLink, this::showLogin);
                    createdDynamic = true;
                }
                currentView = dynamic;
                entryId = "dynamic";
                break;
            case 2:
                if (fish == null) fish = new FishView(this, extras);
                currentView = fish;
                entryId = "fish";
                break;
            default:
                currentView = fourthView();
                entryId = fourthId;
                break;
        }
        content.addView(currentView, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        if ("dynamic".equals(entryId) && !createdDynamic && dynamic != null) {
            dynamic.refreshFromTop();
        }
        currentEntryId = entryId;
        updateTabBarStyle();
        tabBar.selectId(entryId, false);
        root.bringChildToFront(tabBar);
        if (myView != null) root.bringChildToFront(myView);
        if (moduleView != null) root.bringChildToFront(moduleView);
        if (overlay != null) root.bringChildToFront(overlay);
    }

    private void reselectEntry(String id) {
        if ("dynamic".equals(id) && dynamic != null) {
            dynamic.refreshFromTop();
        }
    }

    private void selectEntry(String id) {
        switch (id) {
            case "recommend":
                showTab(0);
                break;
            case "dynamic":
                showTab(1);
                break;
            case "fish":
                showTab(2);
                break;
            case "favorites":
                openHomeModuleView(ModuleView.Type.FAVORITES, "收藏",
                    R.drawable.ic_nav_favorite);
                break;
            case "live":
                openHomeModuleView(ModuleView.Type.LIVE, "直播", R.drawable.ic_nav_live);
                break;
            case "bangumi":
                openHomeModuleView(ModuleView.Type.BANGUMI, "番剧",
                    R.drawable.ic_nav_bangumi);
                break;
            case "messages":
                openHomeModuleView(ModuleView.Type.MESSAGES, "消息",
                    R.drawable.ic_nav_messages);
                break;
            case "history":
                openHomeModuleView(ModuleView.Type.HISTORY, "历史",
                    R.drawable.ic_nav_history);
                break;
            case "settings":
                showSettings();
                break;
            default:
                break;
        }
    }

    private View fourthView() {
        if (fourthView == null) {
            fourthView = new SettingsHomeView(this, this);
        }
        return fourthView;
    }

    private void openHomeModule(String id, String title, int iconRes, View view) {
        if (fourthView != null && fourthView != view) {
            content.removeView(fourthView);
            if (fourthView instanceof ModuleView) {
                ((ModuleView) fourthView).destroy();
            }
        }
        fourthId = id;
        fourthTitle = title;
        fourthIcon = iconRes;
        fourthView = view;
        tabBar.setFourth(title, iconRes, id);
        showTab(3);
    }

    private void openHomeModuleView(ModuleView.Type type, String title, int iconRes) {
        ModuleView view = new ModuleView(this, api, extras, type, 0, title,
            new ModuleView.Listener() {
                @Override public void onItem(ModuleItem item) {
                    if (item == null || item.kind == ModuleItem.Kind.MESSAGE) return;
                    if (item.kind == ModuleItem.Kind.SEASON) {
                        openModuleView(ModuleView.Type.SEASON, item.seasonId, item.title);
                    } else {
                        openPlayer(item.toVideo(), null);
                    }
                }

                @Override public void onLogin() {
                    showLogin();
                }

                @Override public void onClose() {
                }
            }, true);
        openHomeModule(type.name().toLowerCase(java.util.Locale.ROOT), title, iconRes, view);
    }

    @Override public void onOpenPlayer(VideoItem item, View source,
                                       ImmersiveFeedView.Handoff handoff) {
        openPlayer(item, source, handoff);
    }

    @Override public void onOpenProfile(long mid) {
        openProfile(mid);
    }

    @Override public void onToolbarHidden(boolean hidden) {
        setBottomBarHidden(hidden);
    }

    @Override public void onImmersiveChanged(boolean immersive) {
        // The recommended feed can switch layout without leaving the tab, so
        // refresh the Douyin-only dark bar here as well as on tab changes.
        updateTabBarStyle();
    }

    /** Used by Dynamic/Settings/Module pages for the same scroll behaviour. */
    void setBottomBarHidden(boolean hidden) {
        updateTabBarStyle();
        toolbarHidden = hidden;
        if (searchVisible) return;
        tabBar.setHidden(hidden, true);
    }

    private void openDynamicComments(DynamicItem item) {
        if (item == null) return;
        String raw = item.commentId == null || item.commentId.isEmpty()
            ? item.id : item.commentId;
        if (raw == null) return;
        long oid;
        try {
            oid = Long.parseLong(raw.trim());
        } catch (Throwable error) {
            return;
        }
        if (oid <= 0) return;
        root.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
        CommentsPanelView panel = new CommentsPanelView(
            this, api, extras, oid, Math.max(1, item.commentType));
        FrameLayout holder = new FrameLayout(this);
        holder.setBackgroundColor(NativeTheme.surface(this));
        holder.addView(panel, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        ImageButton close = new ImageButton(this);
        close.setImageResource(android.R.drawable.ic_menu_close_clear_cancel);
        close.setColorFilter(NativeTheme.foreground(this));
        close.setBackground(NativeTheme.rounded(NativeTheme.glass(this),
            NativeTheme.dp(this, 22)));
        close.setPadding(NativeTheme.dp(this, 10), NativeTheme.dp(this, 10),
            NativeTheme.dp(this, 10), NativeTheme.dp(this, 10));
        FrameLayout.LayoutParams closeParams = new FrameLayout.LayoutParams(
            NativeTheme.dp(this, 44), NativeTheme.dp(this, 44));
        closeParams.gravity = Gravity.BOTTOM | Gravity.END;
        closeParams.rightMargin = NativeTheme.dp(this, 18);
        closeParams.bottomMargin = NativeTheme.dp(this, 28) + bottomInset();
        holder.addView(close, closeParams);
        android.app.Dialog dialog = new SideLyingDialog(this,
            android.R.style.Theme_Material_NoActionBar_Fullscreen);
        dialog.setContentView(holder);
        dialog.setOnDismissListener(d -> panel.destroy());
        panel.setOnDismissListener(dialog::dismiss);
        close.setOnClickListener(v -> panel.dismissWithAnimation());
        dialog.show();
    }

    @Override public void onSearchVisibility(boolean visible) {
        searchVisible = visible;
        if (!visible) toolbarHidden = false;
        tabBar.setHidden(visible || toolbarHidden, true);
    }

    @Override public void onOpenSidebar() {
        openSidebar();
    }

    private void openSidebar() {
        if (sidebarView == null) {
            sidebarView = new SidebarView(this, new SidebarView.Host() {
                @Override public void onSidebarHome() {
                    showTab(0);
                }

                @Override public void onSidebarModule(ModuleView.Type type, String title) {
                    if (type == ModuleView.Type.FAVORITES) {
                        openHomeModuleView(type, title, R.drawable.ic_nav_follow);
                    } else if (type == ModuleView.Type.LIVE) {
                        openHomeModuleView(type, title, R.drawable.ic_nav_live);
                    } else if (type == ModuleView.Type.BANGUMI) {
                        openHomeModuleView(type, title, R.drawable.ic_nav_bangumi);
                    } else if (type == ModuleView.Type.MESSAGES) {
                        openHomeModuleView(type, title, R.drawable.ic_nav_messages);
                    } else if (type == ModuleView.Type.HISTORY) {
                        openHomeModuleView(type, title, R.drawable.ic_nav_history);
                    } else {
                        openModuleView(type, 0, title);
                    }
                }

                @Override public void onSidebarMy() {
                    openMyView();
                }

                @Override public void onSidebarSettings() {
                    openHomeModule("settings", "设置",
                        android.R.drawable.ic_menu_manage,
                        new SettingsHomeView(MainActivity.this,
                            MainActivity.this));
                }

                @Override public void onSidebarSearch() {
                    showTab(0);
                    if (feed != null) feed.openSearchFromHost();
                }

                @Override public void onSidebarClosed() {
                }
            });
            sidebarView.setVisibility(View.GONE);
            root.addView(sidebarView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        root.bringChildToFront(sidebarView);
        sidebarView.open();
    }

    private void openPlayer(VideoItem item, View source) {
        openPlayer(item, source, null);
    }

    private void openPlayer(VideoItem item, View source,
                            ImmersiveFeedView.Handoff handoff) {
        if (item == null) return;
        if (sideLyingGesture != null && sideLyingGesture.isSuppressingTap()) return;
        root.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
        if (profileDialog != null && profileDialog.isShowing()) {
            profileDialog.dismiss();
        }
        if (overlay != null) {
            closeOverlay(false);
        }
        if (feed != null) feed.onPauseFeed();
        tabBar.setHidden(true, true);
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
        PlayerOverlay view = new PlayerOverlay(this, api, cookies, item, source,
            handoff, () -> closeOverlay(), this::openProfile);
        view.setOnOpenVideo(value -> {
            closeOverlay(false);
            openPlayer(value, null);
        });
        overlay = view;
        if (sideLyingGesture != null) {
            sideLyingGesture.setOnTwoFingerSwipeUp(() -> {
                if (overlay != null) overlay.showQualityToolbarGesture();
            });
        }
        root.addView(view, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        view.start();
    }

    private void closeOverlay() {
        closeOverlay(true);
    }

    private void closeOverlay(boolean allowHandback) {
        if (overlay == null) return;
        PlayerOverlay view = overlay;
        overlay = null;
        if (sideLyingGesture != null) {
            sideLyingGesture.setOnTwoFingerSwipeUp(null);
        }
        ImmersiveFeedView.Handoff handback = null;
        if (allowHandback && feed != null
            && feed.canAdoptImmersiveHandback(view.immersiveBvid())) {
            handback = view.takeImmersiveHandback();
        }
        if (handback != null && feed != null) {
            feed.adoptImmersiveHandback(handback);
        }
        root.removeView(view);
        view.destroy();
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
        if (Build.VERSION.SDK_INT >= 30) {
            android.view.WindowInsetsController controller = getWindow().getInsetsController();
            if (controller != null) controller.show(android.view.WindowInsets.Type.systemBars());
        }
        NativeTheme.applySystemBars(this);
        if (moduleView != null) {
            tabBar.setHidden(true, false);
        } else {
            tabBar.setHidden(toolbarHidden, false);
        }
        if (feed != null) feed.onResumeFeed();
    }

    private void openArticle(long cvid, String title) {
        if (cvid <= 0) return;
        android.app.Dialog dialog = new SideLyingDialog(this,
            android.R.style.Theme_Material_NoActionBar_Fullscreen);
        ArticleView view = new ArticleView(this, cvid, title, dialog::dismiss);
        dialog.setContentView(view);
        dialog.setOnDismissListener(d -> view.destroy());
        dialog.show();
    }

    private void openLink(String url, String title) {
        if (url == null || url.isEmpty()) return;
        android.app.Dialog dialog = new SideLyingDialog(this,
            android.R.style.Theme_Material_NoActionBar_Fullscreen);
        ArticleView view = new ArticleView(this, url, title, dialog::dismiss);
        dialog.setContentView(view);
        dialog.setOnDismissListener(d -> view.destroy());
        dialog.show();
    }

    private void openProfile(long mid) {
        if (mid <= 0) return;
        if (sideLyingGesture != null && sideLyingGesture.isSuppressingTap()) return;
        if (overlay != null) overlay.pauseForProfile();
        VideoListView view = new VideoListView(this, extras, VideoListView.Mode.SPACE, mid,
            (item, source) -> openPlayer(item, source), this::showLogin);
        FrameLayout holder = new FrameLayout(this);
        holder.setBackgroundColor(NativeTheme.background(this));
        holder.addView(view, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        android.app.Dialog dialog = new SideLyingDialog(this,
            android.R.style.Theme_Material_NoActionBar_Fullscreen);
        dialog.setContentView(holder);
        profileDialog = dialog;
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(
                new android.graphics.drawable.ColorDrawable(NativeTheme.background(this)));
        }
        dialog.setOnDismissListener(d -> {
            if (view != null) view.destroy();
            if (profileDialog == dialog) profileDialog = null;
            if (overlay != null) overlay.resumeAfterProfile();
        });
        dialog.show();
    }

    @Override public void openModule(ModuleView.Type type, long targetId, String title) {
        if (type == ModuleView.Type.DYNAMIC) {
            closeMyView();
            showTab(1);
            return;
        }
        openModuleView(type, targetId, title);
    }

    @Override public void openFish() {
        closeMyView();
        showTab(2);
    }

    @Override public void openSettings() {
        closeMyView();
        showSettings();
    }

    @Override public void closeMy() {
        closeMyView();
    }

    private void openMyView() {
        if (myView != null) return;
        MyView view = new MyView(this, api, extras, cookies, this);
        myView = view;
        view.setTranslationX(-getResources().getDisplayMetrics().widthPixels);
        root.addView(view, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        view.animate().translationX(0).setDuration(240).start();
        tabBar.setHidden(true, true);
        if (feed != null) feed.onPauseFeed();
    }

    private void closeMyView() {
        if (myView == null) return;
        MyView view = myView;
        myView = null;
        view.animate().translationX(-getResources().getDisplayMetrics().widthPixels)
            .setDuration(200).withEndAction(() -> {
                root.removeView(view);
                view.destroy();
                if (moduleView == null) {
                    tabBar.setHidden(toolbarHidden, false);
                }
                if (feed != null) feed.onResumeFeed();
            }).start();
    }

    private void openModuleView(ModuleView.Type type, long targetId, String title) {
        if (moduleView != null) {
            root.removeView(moduleView);
            moduleView.destroy();
            moduleView = null;
        }
        ModuleView view = new ModuleView(this, api, extras, type, targetId, title,
            new ModuleView.Listener() {
                @Override public void onItem(ModuleItem item) {
                    if (item == null || item.kind == ModuleItem.Kind.MESSAGE) return;
                    if (item.kind == ModuleItem.Kind.SEASON) {
                        openModuleView(ModuleView.Type.SEASON, item.seasonId, item.title);
                    } else {
                        openPlayer(item.toVideo(), null);
                    }
                }

                @Override public void onLogin() {
                    showLogin();
                }

                @Override public void onClose() {
                    closeModuleView();
                }
            });
        moduleView = view;
        root.addView(view, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        tabBar.setHidden(true, true);
        if (feed != null) feed.onPauseFeed();
    }

    private void closeModuleView() {
        if (moduleView == null) return;
        ModuleView view = moduleView;
        moduleView = null;
        root.removeView(view);
        view.destroy();
        if (myView == null) {
            tabBar.setHidden(toolbarHidden, false);
        }
        if (feed != null) feed.onResumeFeed();
    }

    private void showSettings() {
        closeMyView();
        if (!"settings".equals(fourthId) || !(fourthView instanceof SettingsHomeView)) {
            openHomeModule("settings", "设置",
                android.R.drawable.ic_menu_manage,
                new SettingsHomeView(this, this));
        } else {
            showTab(3);
        }
    }

    @Override public boolean settingsLoggedIn() {
        return cookies.loggedIn();
    }

    @Override public void settingsLogin() {
        showLogin();
    }

    @Override public void settingsLogout() {
        cookies.clear();
        FollowStore.clear();
        Toast.makeText(this, "已退出登录", Toast.LENGTH_SHORT).show();
        if (myView != null) myView.reload();
        showLogin(true);
    }

    @Override public void settingsLayoutChanged(int mode) {
        if (feed != null) feed.applyFeedLayoutMode(mode);
        updateTabBarStyle();
    }

    @Override public void settingsPreviewChanged(boolean enabled) {
        if (feed != null) feed.setPreviewEnabled(enabled);
    }

    @Override public void settingsFeedFilterChanged() {
        if (feed != null) feed.reloadWithFilters();
    }

    @Override public void settingsThemeChanged() {
        applyThemeInPlace();
    }

    /**
     * Rebuilds the root chrome without restarting the activity. iOS resolves
     * colours through UITraitCollection, so a theme switch is instant there.
     * Android's views cache colours at construction time, so the cheapest
     * faithful equivalent is to rebuild the visible shell in place and skip
     * the splash/login gate entirely.
     */
    private void applyThemeInPlace() {
        String entry = currentEntryId;
        NativeTheme.applySystemBars(this);
        getWindow().setBackgroundDrawable(
            new android.graphics.drawable.ColorDrawable(NativeTheme.background(this)));

        if (profileDialog != null) {
            profileDialog.dismiss();
            profileDialog = null;
        }
        if (homeLoadingView != null) {
            if (root != null) root.removeView(homeLoadingView);
            homeLoadingView.destroy();
            homeLoadingView = null;
        }
        if (overlay != null) {
            overlay.destroy();
            overlay = null;
        }
        if (myView != null) {
            myView.destroy();
            myView = null;
        }
        if (moduleView != null) {
            moduleView.destroy();
            moduleView = null;
        }
        if (fourthView instanceof ModuleView) {
            ((ModuleView) fourthView).destroy();
        }
        if (feed != null) {
            feed.destroy();
            feed = null;
        }
        if (dynamic != null) {
            dynamic.destroy();
            dynamic = null;
        }
        if (fish != null) {
            fish.destroy();
            fish = null;
        }
        fourthView = null;
        currentView = null;
        sidebarView = null;
        fourthId = "settings";
        fourthTitle = "设置";
        fourthIcon = android.R.drawable.ic_menu_manage;

        if (root != null) root.removeAllViews();
        buildShell();
        currentEntryId = entry;
        tabBar.setHidden(false, false);
        selectEntry(entry);
    }

    private static String speedLabel(float value) {
        String text = String.format(java.util.Locale.CHINA, "%.2f", value);
        text = text.replaceAll("0+$", "").replaceAll("\\.$", "");
        return text + "x";
    }

    private void chooseFrictionlessSpeed() {
        float[] values = {0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f, 2.5f, 3f};
        String[] labels = new String[values.length];
        int checked = 0;
        float current = FrictionlessSettings.multiplier(this);
        for (int i = 0; i < values.length; i++) {
            labels[i] = speedLabel(values[i]);
            if (Math.abs(values[i] - current) < 0.001f) checked = i;
        }
        new AlertDialog.Builder(this)
            .setTitle("流畅滚动速度")
            .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                FrictionlessSettings.setMultiplier(this, values[which]);
                dialog.dismiss();
                Toast.makeText(this, "已设为 " + labels[which], Toast.LENGTH_SHORT).show();
            })
            .show();
    }

    private void showLogin() {
        showLogin(false);
    }

    private void showLogin(boolean mandatory) {
        if (mandatory && cookies.loggedIn()) return;
        if (mandatory) {
            if (loginGateShown) return;
            loginGateShown = true;
        }
        LoginDialog.show(this, api, () -> {
            loginGateShown = false;
            Toast.makeText(this, "登录成功", Toast.LENGTH_SHORT).show();
            if (following != null) following.reload();
            if (dynamic != null) dynamic.reload();
            if (moduleView != null) moduleView.reload();
            if (myView != null) myView.reload();
            if (feed != null) feed.onResumeFeed();
        }, mandatory);
    }

    private void chooseTheme() {
        String[] labels = {"跟随系统", "浅色", "深色"};
        String[] values = {"system", "light", "dark"};
        int checked = 0;
        String current = NativeTheme.themeMode(this);
        for (int i = 0; i < values.length; i++) if (values[i].equals(current)) checked = i;
        new AlertDialog.Builder(this)
            .setTitle("外观")
            .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                NativeTheme.setThemeMode(this, values[which]);
                dialog.dismiss();
                applyThemeInPlace();
            })
            .show();
    }

    private void chooseQuality() {
        String[] labels = {"4K", "1080P60", "1080P+", "1080P",
            "720P60", "720P", "480P", "360P"};
        int[] values = {120, 116, 112, 80, 74, 64, 32, 16};
        int checked = 3;
        int current = NativeTheme.quality(this);
        for (int i = 0; i < values.length; i++) if (values[i] == current) checked = i;
        new AlertDialog.Builder(this)
            .setTitle("默认清晰度")
            .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                NativeTheme.setQuality(this, values[which]);
                dialog.dismiss();
                Toast.makeText(this, "已设为 " + labels[which], Toast.LENGTH_SHORT).show();
            })
            .show();
    }

    private void showDanmakuSettings() {
        boolean enabled = NativeTheme.prefs(this).getBoolean("danmaku_enabled", true);
        new AlertDialog.Builder(this)
            .setTitle("弹幕设置")
            .setMultiChoiceItems(new String[]{"默认显示弹幕"}, new boolean[]{enabled},
                (dialog, which, checked) -> NativeTheme.prefs(this).edit()
                    .putBoolean("danmaku_enabled", checked).apply())
            .setPositiveButton("好", null)
            .show();
    }
    private static String qualityLabel(int qn) {
        if (qn >= 120) return "4K";
        if (qn >= 116) return "1080P60";
        if (qn >= 112) return "1080P+";
        if (qn >= 80) return "1080P";
        if (qn >= 74) return "720P60";
        if (qn >= 64) return "720P";
        if (qn >= 32) return "480P";
        return "360P";
    }

    @Override public void onUserLeaveHint() {
        if (overlay != null && overlay.isPlaying() && Build.VERSION.SDK_INT >= 26) {
            PictureInPictureParams.Builder builder = new PictureInPictureParams.Builder()
                .setAspectRatio(new Rational(16, 9));
            enterPictureInPictureMode(builder.build());
        }
        super.onUserLeaveHint();
    }

    @Override public void onPictureInPictureModeChanged(boolean inPip, Configuration config) {
        super.onPictureInPictureModeChanged(inPip, config);
        if (overlay != null) overlay.setPipMode(inPip);
        content.setVisibility(inPip ? View.GONE : View.VISIBLE);
        tabBar.setVisibility(inPip ? View.GONE : View.VISIBLE);
        root.setBackgroundColor(inPip ? Color.BLACK : NativeTheme.background(this));
        if (!inPip && isFinishing() && overlay != null) overlay.close();
    }

    @Override protected void onPause() {
        super.onPause();
        if (feed != null && !isInPictureInPictureMode()) feed.onPauseFeed();
    }

    @Override protected void onStop() {
        super.onStop();
        if (overlay != null && !isInPictureInPictureMode() && isFinishing()) {
            overlay.close();
        }
    }

    @Override protected void onResume() {
        super.onResume();
        updateTabBarStyle();
        if (feed != null && !isInPictureInPictureMode()) feed.onResumeFeed();
    }

    @Override public void onBackPressed() {
        if (profileDialog != null && profileDialog.isShowing()) {
            profileDialog.dismiss();
            return;
        }
        if (myView != null) {
            closeMyView();
            return;
        }
        if (moduleView != null) {
            closeModuleView();
            return;
        }
        if (feed != null && feed.isSearchOpen()) {
            feed.closeSearchFromHost();
            return;
        }
        if (overlay != null) {
            overlay.close();
            return;
        }
        if (tabBar != null && tabBar.isExpanded()) {
            tabBar.collapse();
            return;
        }
        super.onBackPressed();
    }

    @Override protected void onDestroy() {
        if (homeLoadingView != null) {
            root.removeView(homeLoadingView);
            homeLoadingView.destroy();
            homeLoadingView = null;
        }
        if (profileDialog != null) {
            profileDialog.dismiss();
            profileDialog = null;
        }
        if (feed != null) feed.destroy();
        if (dynamic != null) dynamic.destroy();
        if (fish != null) fish.destroy();
        if (myView != null) {
            myView.destroy();
            myView = null;
        }
        if (moduleView != null) {
            moduleView.destroy();
            moduleView = null;
        }
        if (overlay != null) {
            overlay.destroy();
            overlay = null;
        }
        super.onDestroy();
    }
}
