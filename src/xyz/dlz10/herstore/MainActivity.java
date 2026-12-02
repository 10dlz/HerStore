/* Copyright (c) 2026 @dlz10.xyz. Native HerStore 2.1: full storefront, badges, modern messaging & Material You. */
package xyz.dlz10.herstore;

import android.Manifest;
import android.app.Activity;
import android.app.Dialog;
import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.text.format.DateFormat;
import android.util.Base64;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

public class MainActivity extends Activity {
    static final String VERSION_NAME = "2.1.0";
    static final String[] CAT_AVATARS = {
            "assets/cats/kitty_h_lavender.webp",
            "assets/cats/kitty_h_dark.webp",
            "assets/cats/kitty_music_purple.webp",
            "assets/cats/kitty_send_purple.webp"
    };
    static final String[] CAT_LABELS = {"Лаванда", "Тёмный", "Музыка", "Почта"};

    private ApiClient api;
    private ChatController chat;
    private ThemePalette theme;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newFixedThreadPool(4);

    private LinearLayout shell, content, nav, listHost;
    private ScrollView scroll;
    private TextView navUnreadBadge;

    private JSONArray apps = new JSONArray();
    private JSONObject nativeInfo = new JSONObject();
    private JSONObject preferences = new JSONObject();
    private JSONObject selectedApp;
    private JSONObject activeReviews;
    private JSONObject myProfile;
    private JSONObject inspectedCode;

    private String page = "catalog";
    private String categoryFilter = "all";
    private String detailTab = "overview";
    private String query = "";
    private String redeemCodeInput = "";
    private int unreadCount;
    private int epoch;
    private boolean visible;
    private int reviewRating = 5;

    private String downloadingAppId = "";
    private int downloadPct;
    private String downloadStatusText = "";
    private File verifiedApkReady;
    private AtomicBoolean downloadCancelled;

    interface Work { JSONObject run() throws Exception; }
    interface Done { void accept(JSONObject result) throws Exception; }

    private final Runnable polling = new Runnable() {
        @Override
        public void run() {
            if (visible && api.loggedIn()) {
                if (chat.isInChat() || chat.isInInbox()) chat.pollTick();
                else chat.backgroundUnreadCheck();
            }
            main.postDelayed(this, 4500);
        }
    };

    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);
        api = new ApiClient(this);
        chat = new ChatController(this, api, main);
        refreshTheme();
        startCatalogHome();
        receive(getIntent());
    }

    ThemePalette palette() { return theme; }
    String currentPage() { return page; }
    LinearLayout shellHost() { return shell; }
    LinearLayout contentHost() { return content; }

    void refreshTheme() {
        theme = ThemePalette.load(this);
        getWindow().setStatusBarColor(theme.background);
        getWindow().setNavigationBarColor(theme.surface);
        int vis = theme.dark ? 0 : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
        if (!theme.dark && Build.VERSION.SDK_INT >= 26) vis |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        getWindow().getDecorView().setSystemUiVisibility(vis);
    }

    void setUnreadCount(int count) {
        unreadCount = Math.max(0, count);
        if (navUnreadBadge != null) {
            navUnreadBadge.setVisibility(unreadCount > 0 ? View.VISIBLE : View.GONE);
            navUnreadBadge.setText(unreadCount > 99 ? "99+" : String.valueOf(unreadCount));
        }
    }

    void notice(String message) {
        if (message == null || message.trim().isEmpty()) return;
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }

    void openExternal(String url) {
        try {
            Uri u = Uri.parse(url);
            String s = u.getScheme();
            if ("https".equals(s) || "hermax".equals(s) || "hertok".equals(s) || "tg".equals(s)) {
                startActivity(new Intent(Intent.ACTION_VIEW, u));
            }
        } catch (Exception ignored) {
            notice("Не найдено приложение для открытия ссылки");
        }
    }

    void runSilent(Work work) {
        worker.execute(() -> {
            try { work.run(); } catch (Exception ignored) {}
        });
    }

    void runAsync(Work work, Done done, boolean showErrors) {
        runAsync(work, done, showErrors, null);
    }

    void runAsync(Work work, Done done, boolean showErrors, Runnable onFinally) {
        final int ver = epoch;
        worker.execute(() -> {
            try {
                JSONObject res = work.run();
                main.post(() -> {
                    if (isFinishing() || epoch != ver) return;
                    try {
                        if (done != null) done.accept(res);
                    } catch (Exception e) {
                        if (showErrors) notice("Не удалось отобразить данные");
                    }
                    if (onFinally != null) onFinally.run();
                });
            } catch (Exception error) {
                main.post(() -> {
                    if (isFinishing() || epoch != ver) return;
                    if (error instanceof ApiClient.ApiException && ((ApiClient.ApiException) error).status == 401) {
                        api.clear();
                        chat.reset();
                    }
                    if (showErrors) notice(error.getMessage() == null ? "Нет связи с сервером" : error.getMessage());
                    if (onFinally != null) onFinally.run();
                });
            }
        });
    }

    void buildRawShell(String pageName) {
        epoch++;
        page = pageName;
        ThemePalette t = theme;
        shell = UiKit.col(this);
        shell.setBackgroundColor(t.background);
        setContentView(shell);
        shell.setOnApplyWindowInsetsListener((view, insets) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets bars = insets.getInsets(android.view.WindowInsets.Type.systemBars());
                android.graphics.Insets ime = insets.getInsets(android.view.WindowInsets.Type.ime());
                view.setPadding(bars.left, bars.top, bars.right, Math.max(bars.bottom, ime.bottom));
            } else {
                view.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                        insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            }
            return insets;
        });
        shell.requestApplyInsets();
        nav = null;
        navUnreadBadge = null;
        scroll = null;
        content = null;
    }

    void buildFrame(String pageName, String heading, boolean showTabs, boolean showBackToCatalog) {
        buildRawShell(pageName);
        ThemePalette t = theme;

        // Top App Bar
        LinearLayout top = UiKit.row(this);
        top.setPadding(ThemePalette.dp(this, 18), ThemePalette.dp(this, 12), ThemePalette.dp(this, 16), ThemePalette.dp(this, 10));

        if (showBackToCatalog && !pageName.equals("catalog") && !pageName.equals("inbox") && !pageName.equals("badges") && !pageName.equals("account")) {
            FrameLayout backWrap = new FrameLayout(this);
            int bSz = ThemePalette.dp(this, 40);
            backWrap.setBackground(t.ripple(this, t.surfaceVariant, 0, 0, 20));
            backWrap.addView(new Glyph(this, "back", t.ink), new FrameLayout.LayoutParams(ThemePalette.dp(this, 20), ThemePalette.dp(this, 20), Gravity.CENTER));
            backWrap.setOnClickListener(v -> showCatalog());
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(bSz, bSz);
            blp.setMargins(0, 0, ThemePalette.dp(this, 10), 0);
            top.addView(backWrap, blp);
        } else {
            Glyph logo = new Glyph(this, "herstore", t.onContainer, t.accent);
            int lSz = ThemePalette.dp(this, 32);
            LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(lSz, lSz);
            llp.setMargins(0, 0, ThemePalette.dp(this, 10), 0);
            top.addView(logo, llp);
        }

        TextView titleTv = UiKit.label(this, heading, 22, t.ink, true);
        titleTv.setMaxLines(1);
        titleTv.setEllipsize(android.text.TextUtils.TruncateAt.END);
        top.addView(titleTv, new LinearLayout.LayoutParams(0, -2, 1));

        // Top right Avatar / Quick Account Pill
        if (api.loggedIn()) {
            JSONObject u = api.user();
            UiKit.AvatarView av = new UiKit.AvatarView(this);
            String h = u.optString("handle");
            av.bind(this, u.optString("avatar"), u.optString("name", h), t, "dlz10".equals(h));
            int aSz = ThemePalette.dp(this, 36);
            av.setOnClickListener(v -> showAccount());
            top.addView(av, new LinearLayout.LayoutParams(aSz, aSz));
        } else {
            TextView loginPill = UiKit.btn(this, t, "Войти", t.container, t.onContainer, 0, this::beginLogin);
            loginPill.setTextSize(12.5f);
            loginPill.setPadding(ThemePalette.dp(this, 12), ThemePalette.dp(this, 6), ThemePalette.dp(this, 12), ThemePalette.dp(this, 6));
            loginPill.setMinimumHeight(ThemePalette.dp(this, 34));
            top.addView(loginPill);
        }
        shell.addView(top);

        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        content = UiKit.col(this);
        content.setPadding(ThemePalette.dp(this, 16), ThemePalette.dp(this, 4), ThemePalette.dp(this, 16), ThemePalette.dp(this, 20));
        scroll.addView(content);
        shell.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));

        if (showTabs) {
            View div = new View(this);
            div.setBackgroundColor(t.outline);
            shell.addView(div, new LinearLayout.LayoutParams(-1, 1));

            nav = UiKit.row(this);
            nav.setBackgroundColor(t.surface);
            nav.setPadding(ThemePalette.dp(this, 6), ThemePalette.dp(this, 6), ThemePalette.dp(this, 6), ThemePalette.dp(this, 8));
            addTab("catalog", "store", "Каталог", this::showCatalog, false);
            addTab("badges", "sparkles", "Коды", this::showBadgesTab, false);
            addTab("inbox", "chat", "Чаты", () -> chat.showInbox(), true);
            addTab("account", "person", "Профиль", this::showAccount, false);
            shell.addView(nav);
        }
    }

    private void addTab(String tabId, String icon, String title, Runnable action, boolean withBadge) {
        ThemePalette t = theme;
        boolean active = tabId.equals(page) || ("detail".equals(page) && "catalog".equals(tabId));
        LinearLayout item = UiKit.col(this);
        item.setGravity(Gravity.CENTER);
        item.setBackground(t.ripple(this, 0, 0, 0, 18));
        item.setPadding(0, ThemePalette.dp(this, 4), 0, ThemePalette.dp(this, 4));

        FrameLayout pillWrap = new FrameLayout(this);
        if (active) pillWrap.setBackground(t.rounded(this, t.container, 16));
        int icSz = ThemePalette.dp(this, 20);
        FrameLayout.LayoutParams icLp = new FrameLayout.LayoutParams(icSz, icSz, Gravity.CENTER);
        pillWrap.addView(new Glyph(this, icon, active ? t.onContainer : t.muted), icLp);

        if (withBadge) {
            TextView badge = UiKit.label(this, unreadCount > 99 ? "99+" : String.valueOf(unreadCount), 10, 0xFFFFFFFF, true);
            badge.setBackground(t.rounded(this, t.danger, 10));
            badge.setPadding(ThemePalette.dp(this, 5), ThemePalette.dp(this, 1), ThemePalette.dp(this, 5), ThemePalette.dp(this, 1));
            badge.setVisibility(unreadCount > 0 ? View.VISIBLE : View.GONE);
            FrameLayout.LayoutParams bLp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.END);
            bLp.setMargins(0, 0, ThemePalette.dp(this, 4), 0);
            pillWrap.addView(badge, bLp);
            navUnreadBadge = badge;
        }

        item.addView(pillWrap, new LinearLayout.LayoutParams(ThemePalette.dp(this, 56), ThemePalette.dp(this, 30)));
        TextView lbl = UiKit.label(this, title, 11.5f, active ? t.ink : t.muted, active);
        lbl.setPadding(0, ThemePalette.dp(this, 3), 0, 0);
        item.addView(lbl);
        item.setOnClickListener(v -> action.run());
        nav.addView(item, new LinearLayout.LayoutParams(0, -2, 1));
    }

    private void startCatalogHome() {
        try {
            String cached = getPreferences(0).getString("catalog", "[]");
            apps = new JSONArray(cached);
        } catch (Exception ignored) {}
        showCatalog();
        if (api.loggedIn()) {
            runAsync(() -> api.call("/api/store", null, true), res -> {
                preferences = res.optJSONObject("preferences") != null ? res.optJSONObject("preferences") : new JSONObject();
                persistSubscriptions();
                loadMyProfile();
            }, false);
            chat.backgroundUnreadCheck();
        }
    }

    // ---------- CATALOG ----------
    void showCatalog() {
        ThemePalette t = theme;
        buildFrame("catalog", "HerStore", true, false);

        // Search input box
        LinearLayout searchCard = UiKit.row(this);
        searchCard.setBackground(t.bordered(this, t.surface, t.outline, 0.8f, 22));
        searchCard.setPadding(ThemePalette.dp(this, 14), ThemePalette.dp(this, 4), ThemePalette.dp(this, 10), ThemePalette.dp(this, 4));
        Glyph sIcon = new Glyph(this, "search", t.muted);
        int icSz = ThemePalette.dp(this, 19);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(icSz, icSz);
        slp.setMargins(0, 0, ThemePalette.dp(this, 10), 0);
        searchCard.addView(sIcon, slp);

        EditText search = new EditText(this);
        search.setHint("Поиск: HerMax, HerGram, HerTok…");
        search.setTextColor(t.ink);
        search.setHintTextColor(t.muted);
        search.setTextSize(15);
        search.setSingleLine(true);
        search.setBackground(null);
        search.setText(query);
        searchCard.addView(search, new LinearLayout.LayoutParams(0, -2, 1));

        FrameLayout refWrap = new FrameLayout(this);
        refWrap.setBackground(t.ripple(this, 0, 0, 0, 18));
        refWrap.addView(new Glyph(this, "refresh", t.accent), new FrameLayout.LayoutParams(icSz, icSz, Gravity.CENTER));
        refWrap.setOnClickListener(v -> fetchCatalog(true));
        searchCard.addView(refWrap, new LinearLayout.LayoutParams(ThemePalette.dp(this, 38), ThemePalette.dp(this, 38)));

        LinearLayout.LayoutParams sclp = new LinearLayout.LayoutParams(-1, -2);
        sclp.setMargins(0, 0, 0, ThemePalette.dp(this, 12));
        content.addView(searchCard, sclp);

        // Self-Update Alert Banner if server native.version differs
        String remoteVer = nativeInfo.optString("version");
        if (!remoteVer.isEmpty() && !VERSION_NAME.equals(remoteVer)) {
            LinearLayout upd = UiKit.col(this);
            upd.setPadding(ThemePalette.dp(this, 16), ThemePalette.dp(this, 14), ThemePalette.dp(this, 16), ThemePalette.dp(this, 14));
            upd.setBackground(t.bordered(this, t.container, t.accent, 1f, 20));
            LinearLayout r = UiKit.row(this);
            LinearLayout c = UiKit.col(this);
            c.addView(UiKit.label(this, "Обновление HerStore " + remoteVer, 15.5f, t.onContainer, true));
            c.addView(UiKit.label(this, "Установлена " + VERSION_NAME + ". Скачайте новую версию с проверкой SHA-256.", 12.5f, t.onContainer, false));
            r.addView(c, new LinearLayout.LayoutParams(0, -2, 1));
            TextView go = UiKit.btn(this, t, "Обновить", t.accent, t.onAccent, 0, this::downloadSelfUpdate);
            go.setMinimumHeight(ThemePalette.dp(this, 36));
            go.setPadding(ThemePalette.dp(this, 12), ThemePalette.dp(this, 6), ThemePalette.dp(this, 12), ThemePalette.dp(this, 6));
            r.addView(go);
            upd.addView(r);
            LinearLayout.LayoutParams ulp = new LinearLayout.LayoutParams(-1, -2);
            ulp.setMargins(0, 0, 0, ThemePalette.dp(this, 12));
            content.addView(upd, ulp);
        }

        // Featured Hero Spotlight Card
        JSONObject featured = findApp("hermax");
        if (featured == null && apps.length() > 0) featured = apps.optJSONObject(0);
        if (featured != null && query.trim().isEmpty() && "all".equals(categoryFilter)) {
            final JSONObject fApp = featured;
            LinearLayout hero = UiKit.col(this);
            int p = ThemePalette.dp(this, 18);
            hero.setPadding(p, p, p, p);
            hero.setBackground(t.heroGradient(this, 26));
            LinearLayout hTop = UiKit.row(this);
            Glyph fGlyph = new Glyph(this, fApp.optString("id"), 0xFFFFFFFF, 0x26FFFFFF);
            int gSz = ThemePalette.dp(this, 54);
            LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(gSz, gSz);
            glp.setMargins(0, 0, ThemePalette.dp(this, 14), 0);
            hTop.addView(fGlyph, glp);

            LinearLayout hInfo = UiKit.col(this);
            hInfo.addView(UiKit.label(this, "РЕКОМЕНДУЕМ · " + fApp.optString("base"), 11, 0xCCFFFFFF, true));
            hInfo.addView(UiKit.label(this, fApp.optString("name") + " " + fApp.optString("version"), 20, 0xFFFFFFFF, true));
            double avg = fApp.optDouble("rating", -1);
            int revCnt = fApp.optInt("reviewCount", 0);
            String ratingTxt = (avg > 0 && revCnt > 0) ? String.format(Locale.US, "★ %.1f (%d) · %s", avg, revCnt, fApp.optString("sizeMb")) : fApp.optString("sizeMb");
            hInfo.addView(UiKit.label(this, ratingTxt, 12.5f, 0xE6FFFFFF, false));
            hTop.addView(hInfo, new LinearLayout.LayoutParams(0, -2, 1));
            hero.addView(hTop);

            TextView fDesc = UiKit.label(this, fApp.optString("shortDesc"), 13.5f, 0xF2FFFFFF, false);
            fDesc.setPadding(0, ThemePalette.dp(this, 12), 0, ThemePalette.dp(this, 14));
            fDesc.setMaxLines(2);
            fDesc.setEllipsize(android.text.TextUtils.TruncateAt.END);
            hero.addView(fDesc);

            LinearLayout hActions = UiKit.row(this);
            String installedVer = installedVersion(fApp.optString("packageName"));
            String primaryLabel = installedVer == null ? "Установить"
                    : !installedVer.equals(fApp.optString("version")) ? "Обновить"
                    : "Открыть";
            TextView pBtn = UiKit.btn(this, t, primaryLabel, 0xFFFFFFFF, 0xFF1C1826, 0, () -> {
                if ("Открыть".equals(primaryLabel)) launchApp(fApp.optString("packageName"));
                else openDetail(fApp, "overview", true);
            });
            pBtn.setMinimumHeight(ThemePalette.dp(this, 40));
            LinearLayout.LayoutParams p1Lp = new LinearLayout.LayoutParams(0, -2, 1);
            p1Lp.setMargins(0, 0, ThemePalette.dp(this, 8), 0);
            hActions.addView(pBtn, p1Lp);

            TextView dBtn = UiKit.btn(this, t, "Подробнее", 0x26FFFFFF, 0xFFFFFFFF, 0, () -> openDetail(fApp, "overview", false));
            dBtn.setMinimumHeight(ThemePalette.dp(this, 40));
            hActions.addView(dBtn, new LinearLayout.LayoutParams(0, -2, 1));
            hero.addView(hActions);

            hero.setOnClickListener(v -> openDetail(fApp, "overview", false));
            LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(-1, -2);
            hlp.setMargins(0, 0, 0, ThemePalette.dp(this, 14));
            content.addView(hero, hlp);
        }

        // Category filter chips
        String[] catIds = {"all", "messenger", "media", "system"};
        String[] catTitles = {"Все", "Мессенджеры", "Медиа", "Лаунчер"};
        View[] chips = new View[catIds.length];
        for (int i = 0; i < catIds.length; i++) {
            final String cid = catIds[i];
            boolean act = cid.equals(categoryFilter);
            TextView ch = UiKit.btn(this, t, catTitles[i], act ? t.container : t.surfaceVariant,
                    act ? t.onContainer : t.muted, act ? t.accent : t.outline, () -> {
                        categoryFilter = cid;
                        showCatalog();
                    });
            ch.setTextSize(12.5f);
            ch.setPadding(ThemePalette.dp(this, 14), ThemePalette.dp(this, 7), ThemePalette.dp(this, 14), ThemePalette.dp(this, 7));
            ch.setMinimumHeight(ThemePalette.dp(this, 34));
            chips[i] = ch;
        }
        View chipRow = UiKit.wrapChipsRow(this, chips);
        LinearLayout.LayoutParams crlp = new LinearLayout.LayoutParams(-1, -2);
        crlp.setMargins(0, 0, 0, ThemePalette.dp(this, 12));
        content.addView(chipRow, crlp);

        listHost = UiKit.col(this);
        content.addView(listHost);
        renderCatalogCards();

        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void afterTextChanged(Editable s) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {
                query = s.toString();
                renderCatalogCards();
            }
        });

        fetchCatalog(false);
    }

    private void fetchCatalog(boolean notifyFresh) {
        runAsync(() -> api.call("/api/store?catalog=1", null, false), res -> {
            JSONArray fresh = res.optJSONArray("apps");
            if (fresh != null) {
                apps = fresh;
                getPreferences(0).edit().putString("catalog", apps.toString()).apply();
                UpdateJob.record(this, apps, false);
            }
            if (res.optJSONObject("native") != null) nativeInfo = res.optJSONObject("native");
            if ("catalog".equals(page) && listHost != null) renderCatalogCards();
            if (notifyFresh) notice("Каталог обновлён");
        }, notifyFresh);
    }

    private void renderCatalogCards() {
        if (listHost == null) return;
        listHost.removeAllViews();
        ThemePalette t = theme;
        String q = query.trim().toLowerCase();

        for (int i = 0; i < apps.length(); i++) {
            JSONObject app = apps.optJSONObject(i);
            if (app == null) continue;
            if (!"all".equals(categoryFilter) && !categoryFilter.equals(app.optString("category"))) continue;
            String hay = (app.optString("name") + " " + app.optString("base") + " " + app.optString("shortDesc")).toLowerCase();
            if (!q.isEmpty() && !hay.contains(q)) continue;

            LinearLayout c = UiKit.card(this, t);
            LinearLayout top = UiKit.row(this);
            Glyph icon = new Glyph(this, app.optString("id"), t.onContainer, t.container);
            int iSz = ThemePalette.dp(this, 52);
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(iSz, iSz);
            ilp.setMargins(0, 0, ThemePalette.dp(this, 14), 0);
            top.addView(icon, ilp);

            LinearLayout meta = UiKit.col(this);
            LinearLayout titleLine = UiKit.row(this);
            TextView name = UiKit.label(this, app.optString("name"), 18, t.ink, true);
            titleLine.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
            titleLine.addView(UiKit.pill(this, "v" + app.optString("version"), t.container, t.onContainer));
            meta.addView(titleLine);

            double rating = app.optDouble("rating", -1);
            int rCount = app.optInt("reviewCount", 0);
            String subLine = app.optString("sizeMb") + " · " + app.optString("minAndroid");
            if (rating > 0 && rCount > 0) subLine = String.format(Locale.US, "★ %.1f (%d) · %s", rating, rCount, app.optString("sizeMb"));
            TextView sub = UiKit.label(this, subLine, 12.5f, t.muted, false);
            sub.setPadding(0, ThemePalette.dp(this, 2), 0, 0);
            meta.addView(sub);

            String pkg = app.optString("packageName");
            String inst = installedVersion(pkg);
            if (inst != null) {
                boolean same = inst.equalsIgnoreCase(app.optString("version"));
                TextView statusPill = UiKit.pill(this, same ? "Установлено" : "Установлено v" + inst + " → есть обновление",
                        same ? t.successContainer : t.container, same ? t.success : t.accent);
                LinearLayout.LayoutParams splp = new LinearLayout.LayoutParams(-2, -2);
                splp.setMargins(0, ThemePalette.dp(this, 5), 0, 0);
                meta.addView(statusPill, splp);
            }
            top.addView(meta, new LinearLayout.LayoutParams(0, -2, 1));
            c.addView(top);

            TextView desc = UiKit.label(this, app.optString("shortDesc"), 13.5f, t.muted, false);
            desc.setPadding(0, ThemePalette.dp(this, 10), 0, ThemePalette.dp(this, 12));
            c.addView(desc);

            LinearLayout actions = UiKit.row(this);
            String cta = inst == null ? "Установить" : (!inst.equalsIgnoreCase(app.optString("version")) ? "Обновить" : "Открыть");
            TextView b1 = UiKit.btn(this, t, cta, t.accent, t.onAccent, 0, () -> {
                if ("Открыть".equals(cta)) launchApp(pkg);
                else openDetail(app, "overview", true);
            });
            b1.setMinimumHeight(ThemePalette.dp(this, 42));
            LinearLayout.LayoutParams b1Lp = new LinearLayout.LayoutParams(0, -2, 1);
            b1Lp.setMargins(0, 0, ThemePalette.dp(this, 8), 0);
            actions.addView(b1, b1Lp);

            TextView b2 = UiKit.btn(this, t, "Подробнее", t.surfaceVariant, t.ink, t.outline, () -> openDetail(app, "overview", false));
            b2.setMinimumHeight(ThemePalette.dp(this, 42));
            actions.addView(b2, new LinearLayout.LayoutParams(0, -2, 1));
            c.addView(actions);

            c.setOnClickListener(v -> openDetail(app, "overview", false));
            listHost.addView(c);
        }

        if (listHost.getChildCount() == 0) {
            LinearLayout empty = UiKit.card(this, t);
            empty.addView(UiKit.label(this, "Ничего не нашлось", 16, t.ink, true));
            empty.addView(UiKit.label(this, "Попробуйте сбросить фильтр или изменить поисковый запрос.", 13.5f, t.muted, false));
            listHost.addView(empty);
        }
    }

    // ---------- APP DETAIL ----------
    private void openDetail(JSONObject app, String tab, boolean startDownloadNow) {
        selectedApp = app;
        detailTab = tab;
        activeReviews = null;
        if (!app.optString("id").equals(downloadingAppId)) {
            verifiedApkReady = ApkDownloads.findVerified(this, app.optString("id"), app.optString("sha256"));
        }
        renderDetail();
        if (startDownloadNow) {
            if (verifiedApkReady != null) installApk(verifiedApkReady);
            else startApkDownload(app, false);
        } else if ("reviews".equals(tab)) {
            loadReviews(app.optString("id"));
        }
    }

    private void renderDetail() {
        JSONObject app = selectedApp;
        if (app == null) { showCatalog(); return; }
        ThemePalette t = theme;
        buildFrame("detail", app.optString("name"), true, true);
        String id = app.optString("id");
        String pkg = app.optString("packageName");
        String inst = installedVersion(pkg);

        // App Hero Info Card
        LinearLayout head = UiKit.card(this, t);
        LinearLayout top = UiKit.row(this);
        Glyph icon = new Glyph(this, id, t.onContainer, t.accent);
        int iSz = ThemePalette.dp(this, 64);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(iSz, iSz);
        ilp.setMargins(0, 0, ThemePalette.dp(this, 14), 0);
        top.addView(icon, ilp);

        LinearLayout info = UiKit.col(this);
        info.addView(UiKit.label(this, app.optString("name"), 21, t.ink, true));
        info.addView(UiKit.label(this, app.optString("base") + " · " + pkg, 12.5f, t.muted, false));
        LinearLayout pills = UiKit.row(this);
        pills.setPadding(0, ThemePalette.dp(this, 6), 0, 0);
        pills.addView(UiKit.pill(this, "v" + app.optString("version"), t.container, t.onContainer));
        View spacer = new View(this);
        pills.addView(spacer, new LinearLayout.LayoutParams(ThemePalette.dp(this, 6), 1));
        pills.addView(UiKit.pill(this, app.optString("sizeMb"), t.surfaceVariant, t.muted));
        double avg = app.optDouble("rating", -1);
        int rCnt = app.optInt("reviewCount", 0);
        if (avg > 0 && rCnt > 0) {
            View sp2 = new View(this);
            pills.addView(sp2, new LinearLayout.LayoutParams(ThemePalette.dp(this, 6), 1));
            pills.addView(UiKit.pill(this, String.format(Locale.US, "★ %.1f (%d)", avg, rCnt), t.surfaceVariant, t.gold));
        }
        info.addView(pills);
        top.addView(info, new LinearLayout.LayoutParams(0, -2, 1));
        head.addView(top);

        if (inst != null) {
            TextView instLbl = UiKit.label(this, "На устройстве: v" + inst + (inst.equalsIgnoreCase(app.optString("version")) ? " (актуальная)" : " (доступна v" + app.optString("version") + ")"),
                    12.5f, inst.equalsIgnoreCase(app.optString("version")) ? t.success : t.accent, true);
            instLbl.setPadding(0, ThemePalette.dp(this, 10), 0, 0);
            head.addView(instLbl);
        }

        TextView shortD = UiKit.label(this, app.optString("shortDesc"), 14.5f, t.ink, false);
        shortD.setPadding(0, ThemePalette.dp(this, 10), 0, ThemePalette.dp(this, 14));
        head.addView(shortD);

        // Download / Install / Open CTA
        if (id.equals(downloadingAppId)) {
            head.addView(buildDownloadProgressBox(t));
        } else {
            String mainText = verifiedApkReady != null ? "Установить проверенный APK"
                    : inst != null && inst.equalsIgnoreCase(app.optString("version")) ? "Открыть приложение"
                    : inst != null ? "Скачать обновление v" + app.optString("version")
                    : "Скачать и установить APK";
            head.addView(UiKit.btn(this, t, mainText, t.accent, t.onAccent, 0, () -> {
                if (verifiedApkReady != null) installApk(verifiedApkReady);
                else if (inst != null && inst.equalsIgnoreCase(app.optString("version"))) launchApp(pkg);
                else startApkDownload(app, false);
            }));

            LinearLayout sec = UiKit.row(this);
            sec.setPadding(0, ThemePalette.dp(this, 8), 0, 0);
            if (!app.optString("mirrorUrl").trim().isEmpty()) {
                TextView mir = UiKit.btn(this, t, "Зеркало", t.surfaceVariant, t.ink, t.outline, () -> startApkDownload(app, true));
                LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(0, -2, 1);
                mlp.setMargins(0, 0, ThemePalette.dp(this, 8), 0);
                sec.addView(mir, mlp);
            }
            if (inst != null) {
                TextView op = UiKit.btn(this, t, "Открыть", t.surfaceVariant, t.ink, t.outline, () -> launchApp(pkg));
                LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(0, -2, 1);
                olp.setMargins(0, 0, ThemePalette.dp(this, 8), 0);
                sec.addView(op, olp);
            }
            String subTxt = hasSubscription(id) ? "Подписка ✓" : "Следить за версиями";
            sec.addView(UiKit.btn(this, t, subTxt, hasSubscription(id) ? t.container : t.surfaceVariant,
                    hasSubscription(id) ? t.onContainer : t.ink, t.outline, () -> toggleSubscription(id)),
                    new LinearLayout.LayoutParams(0, -2, 1));
            head.addView(sec);
        }

        // Quick Links (Telegram / GitHub)
        String tg = app.optString("telegramUrl"), repo = app.optString("repoUrl");
        if (!tg.isEmpty() || !repo.isEmpty()) {
            LinearLayout links = UiKit.row(this);
            links.setPadding(0, ThemePalette.dp(this, 10), 0, 0);
            if (!tg.isEmpty()) {
                TextView b = UiKit.btn(this, t, "Telegram " + app.optString("telegramLabel"), t.surfaceVariant, t.accent, t.outline, () -> openExternal(tg));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
                lp.setMargins(0, 0, repo.isEmpty() ? 0 : ThemePalette.dp(this, 8), 0);
                links.addView(b, lp);
            }
            if (!repo.isEmpty()) {
                links.addView(UiKit.btn(this, t, "Исходники GitHub", t.surfaceVariant, t.ink, t.outline, () -> openExternal(repo)),
                        new LinearLayout.LayoutParams(0, -2, 1));
            }
            head.addView(links);
        }
        content.addView(head);

        // Sub-tabs: Обзор / Отзывы / Изменения
        LinearLayout tabs = UiKit.row(this);
        tabs.setPadding(0, 0, 0, ThemePalette.dp(this, 12));
        String revTitle = "Отзывы" + (rCnt > 0 ? " (" + rCnt + ")" : "");
        String[] dKeys = {"overview", "reviews", "changelog"};
        String[] dNames = {"Обзор", revTitle, "Изменения"};
        for (int i = 0; i < dKeys.length; i++) {
            final String dk = dKeys[i];
            boolean act = dk.equals(detailTab);
            TextView tb = UiKit.btn(this, t, dNames[i], act ? t.container : t.surfaceVariant,
                    act ? t.onContainer : t.muted, act ? t.accent : t.outline, () -> {
                        detailTab = dk;
                        renderDetail();
                        if ("reviews".equals(dk) && activeReviews == null) loadReviews(id);
                    });
            tb.setTextSize(13);
            tb.setMinimumHeight(ThemePalette.dp(this, 38));
            tb.setPadding(ThemePalette.dp(this, 10), ThemePalette.dp(this, 8), ThemePalette.dp(this, 10), ThemePalette.dp(this, 8));
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, -2, 1);
            if (i < 2) tlp.setMargins(0, 0, ThemePalette.dp(this, 8), 0);
            tabs.addView(tb, tlp);
        }
        content.addView(tabs);

        if ("overview".equals(detailTab)) renderOverviewTab(app, t);
        else if ("reviews".equals(detailTab)) renderReviewsTab(app, t);
        else renderChangelogTab(app, t);
    }

    private LinearLayout buildDownloadProgressBox(ThemePalette t) {
        LinearLayout box = UiKit.col(this);
        box.setBackground(t.rounded(this, t.surfaceVariant, 16));
        box.setPadding(ThemePalette.dp(this, 14), ThemePalette.dp(this, 12), ThemePalette.dp(this, 14), ThemePalette.dp(this, 12));
        LinearLayout top = UiKit.row(this);
        top.addView(UiKit.label(this, downloadStatusText, 13.5f, t.ink, true), new LinearLayout.LayoutParams(0, -2, 1));
        TextView cancel = UiKit.label(this, "Отмена", 13, t.danger, true);
        cancel.setPadding(ThemePalette.dp(this, 10), ThemePalette.dp(this, 4), ThemePalette.dp(this, 4), ThemePalette.dp(this, 4));
        cancel.setOnClickListener(v -> {
            if (downloadCancelled != null) downloadCancelled.set(true);
            downloadingAppId = "";
            renderDetail();
        });
        top.addView(cancel);
        box.addView(top);

        ProgressBar pb = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        pb.setMax(100);
        pb.setProgress(downloadPct);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(-1, ThemePalette.dp(this, 10));
        plp.setMargins(0, ThemePalette.dp(this, 10), 0, 0);
        box.addView(pb, plp);
        return box;
    }

    private void renderOverviewTab(JSONObject app, ThemePalette t) {
        // Screenshots Gallery
        JSONArray screens = app.optJSONArray("screens");
        if (screens != null && screens.length() > 0) {
            TextView st = UiKit.label(this, "Скриншоты", 15.5f, t.ink, true);
            st.setPadding(ThemePalette.dp(this, 4), 0, 0, ThemePalette.dp(this, 8));
            content.addView(st);

            HorizontalScrollView hsv = new HorizontalScrollView(this);
            hsv.setHorizontalScrollBarEnabled(false);
            LinearLayout row = UiKit.row(this);
            for (int i = 0; i < screens.length(); i++) {
                JSONObject sc = screens.optJSONObject(i);
                if (sc == null) continue;
                String src = sc.optString("src");
                String title = sc.optString("title");

                LinearLayout frame = UiKit.col(this);
                frame.setBackground(t.bordered(this, t.surface, t.outline, 0.8f, 18));
                frame.setPadding(ThemePalette.dp(this, 6), ThemePalette.dp(this, 6), ThemePalette.dp(this, 6), ThemePalette.dp(this, 8));
                ImageView iv = new ImageView(this);
                iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                iv.setBackground(t.rounded(this, t.surfaceVariant, 14));
                iv.setClipToOutline(true);
                frame.addView(iv, new LinearLayout.LayoutParams(ThemePalette.dp(this, 150), ThemePalette.dp(this, 260)));

                TextView cap = UiKit.label(this, title, 12, t.muted, true);
                cap.setMaxLines(1);
                cap.setEllipsize(android.text.TextUtils.TruncateAt.END);
                cap.setPadding(ThemePalette.dp(this, 4), ThemePalette.dp(this, 6), ThemePalette.dp(this, 4), 0);
                frame.addView(cap);

                final Bitmap[] loaded = new Bitmap[1];
                ImageLoader.loadUrl(this, src, 960, iv, bmp -> loaded[0] = bmp);
                frame.setOnClickListener(v -> {
                    if (loaded[0] != null) UiKit.showFullscreenImage(this, t, loaded[0], title);
                    else notice("Скриншот ещё загружается…");
                });

                LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(ThemePalette.dp(this, 162), -2);
                flp.setMargins(0, 0, ThemePalette.dp(this, 10), 0);
                row.addView(frame, flp);
            }
            hsv.addView(row);
            LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(-1, -2);
            hlp.setMargins(0, 0, 0, ThemePalette.dp(this, 14));
            content.addView(hsv, hlp);
        }

        // Features
        JSONArray features = app.optJSONArray("features");
        if (features != null && features.length() > 0) {
            for (int i = 0; i < features.length(); i++) {
                JSONObject f = features.optJSONObject(i);
                if (f == null) continue;
                LinearLayout fc = UiKit.card(this, t);
                fc.addView(UiKit.label(this, f.optString("title"), 15.5f, t.ink, true));
                TextView ft = UiKit.label(this, f.optString("text"), 13.5f, t.muted, false);
                ft.setPadding(0, ThemePalette.dp(this, 4), 0, 0);
                fc.addView(ft);
                content.addView(fc);
            }
        }

        // Install Steps
        JSONArray steps = app.optJSONArray("installSteps");
        if (steps != null && steps.length() > 0) {
            LinearLayout sc = UiKit.card(this, t);
            sc.addView(UiKit.label(this, "Как установить", 15.5f, t.ink, true));
            for (int i = 0; i < steps.length(); i++) {
                TextView line = UiKit.label(this, (i + 1) + ". " + steps.optString(i), 13.5f, t.muted, false);
                line.setPadding(0, ThemePalette.dp(this, 6), 0, 0);
                sc.addView(line);
            }
            content.addView(sc);
        }

        // SHA-256 Card
        LinearLayout sha = UiKit.card(this, t);
        String sum = app.optString("sha256");
        sha.addView(UiKit.label(this, "Контрольная сумма SHA-256", 15, t.ink, true));
        TextView st = UiKit.label(this, sum.isEmpty() ? "Не опубликована. Проверенная установка недоступна." : sum, 12, t.muted, false);
        st.setPadding(0, ThemePalette.dp(this, 6), 0, ThemePalette.dp(this, 10));
        sha.addView(st);
        if (!sum.isEmpty()) {
            sha.addView(UiKit.btn(this, t, "Скопировать SHA-256", t.surfaceVariant, t.ink, t.outline,
                    () -> UiKit.copy(this, "SHA-256", sum, "SHA-256 скопирован")));
        }
        content.addView(sha);
    }

    private void loadReviews(String appId) {
        runAsync(() -> api.call("/api/store?reviews=" + Uri.encode(appId), null, false), res -> {
            if (selectedApp != null && appId.equals(selectedApp.optString("id"))) {
                activeReviews = res;
                if ("detail".equals(page) && "reviews".equals(detailTab)) renderDetail();
            }
        }, true);
    }

    private void renderReviewsTab(JSONObject app, ThemePalette t) {
        String appId = app.optString("id");
        LinearLayout composeCard = UiKit.card(this, t);
        composeCard.addView(UiKit.label(this, "Оставить отзыв", 16, t.ink, true));
        if (!api.loggedIn()) {
            TextView p = UiKit.label(this, "Войдите в профиль HerStore, чтобы поставить оценку и написать отзыв.", 13.5f, t.muted, false);
            p.setPadding(0, ThemePalette.dp(this, 6), 0, ThemePalette.dp(this, 10));
            composeCard.addView(p);
            composeCard.addView(UiKit.btn(this, t, "Войти через браузер", t.accent, t.onAccent, 0, this::beginLogin));
        } else {
            LinearLayout stars = UiKit.row(this);
            stars.setPadding(0, ThemePalette.dp(this, 10), 0, ThemePalette.dp(this, 10));
            for (int i = 1; i <= 5; i++) {
                final int r = i;
                Glyph sg = new Glyph(this, "star", r <= reviewRating ? t.gold : t.outline);
                int sSz = ThemePalette.dp(this, 28);
                LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(sSz, sSz);
                slp.setMargins(0, 0, ThemePalette.dp(this, 6), 0);
                sg.setOnClickListener(v -> { reviewRating = r; renderDetail(); });
                stars.addView(sg, slp);
            }
            stars.addView(UiKit.label(this, reviewRating + " из 5", 13.5f, t.muted, true));
            composeCard.addView(stars);

            EditText input = new EditText(this);
            input.setHint("Напишите честный отзыв о сборке…");
            input.setTextColor(t.ink);
            input.setHintTextColor(t.muted);
            input.setTextSize(14.5f);
            input.setMinLines(2);
            input.setMaxLines(4);
            input.setPadding(ThemePalette.dp(this, 12), ThemePalette.dp(this, 10), ThemePalette.dp(this, 12), ThemePalette.dp(this, 10));
            input.setBackground(t.bordered(this, t.surfaceVariant, t.outline, 0.8f, 16));
            composeCard.addView(input);

            TextView sendRev = UiKit.btn(this, t, "Опубликовать отзыв", t.accent, t.onAccent, 0, () -> {
                String txt = input.getText().toString().trim();
                if (txt.length() < 2) { notice("Напишите хотя бы пару слов"); return; }
                runAsync(() -> api.call("/api/store", new JSONObject().put("action", "review").put("appId", appId).put("rating", reviewRating).put("text", txt), true),
                        res -> {
                            activeReviews = res;
                            notice("Отзыв сохранён");
                            fetchCatalog(false);
                            renderDetail();
                        }, true);
            });
            LinearLayout.LayoutParams srlp = new LinearLayout.LayoutParams(-1, -2);
            srlp.setMargins(0, ThemePalette.dp(this, 10), 0, 0);
            composeCard.addView(sendRev, srlp);
        }
        content.addView(composeCard);

        if (activeReviews == null) {
            LinearLayout l = UiKit.card(this, t);
            l.addView(UiKit.label(this, "Загружаем отзывы…", 14, t.muted, false));
            content.addView(l);
            return;
        }

        JSONArray arr = activeReviews.optJSONArray("reviews");
        if (arr == null || arr.length() == 0) {
            LinearLayout empty = UiKit.card(this, t);
            empty.addView(UiKit.label(this, "Отзывов пока нет — будьте первым!", 14, t.muted, false));
            content.addView(empty);
            return;
        }

        String myHandle = api.user().optString("handle").toLowerCase();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject r = arr.optJSONObject(i);
            if (r == null) continue;
            LinearLayout rc = UiKit.card(this, t);
            LinearLayout top = UiKit.row(this);
            String rHandle = r.optString("handle");
            String rAuthor = r.optString("author", rHandle);
            UiKit.AvatarView av = new UiKit.AvatarView(this);
            av.bind(this, r.optString("avatar"), rAuthor, t, r.optBoolean("verified") || "dlz10".equals(rHandle));
            int aSz = ThemePalette.dp(this, 38);
            LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(aSz, aSz);
            alp.setMargins(0, 0, ThemePalette.dp(this, 10), 0);
            top.addView(av, alp);

            LinearLayout meta = UiKit.col(this);
            meta.addView(UiKit.label(this, rAuthor + (rHandle.isEmpty() ? "" : " · @" + rHandle), 14, t.ink, true));
            meta.addView(UiKit.label(this, DateFormat.format("dd.MM.yyyy", r.optLong("ts")).toString(), 11.5f, t.muted, false));
            top.addView(meta, new LinearLayout.LayoutParams(0, -2, 1));

            top.addView(UiKit.pill(this, "★ " + r.optInt("rating", 5), t.surfaceVariant, t.gold));
            rc.addView(top);

            TextView txt = UiKit.label(this, r.optString("text"), 14, t.ink, false);
            txt.setPadding(0, ThemePalette.dp(this, 8), 0, 0);
            rc.addView(txt);

            if (!rHandle.isEmpty()) rc.setOnClickListener(v -> showUserProfileSheet(null, rHandle, null));

            if (api.loggedIn() && (rHandle.equalsIgnoreCase(myHandle) || "dlz10".equals(myHandle))) {
                TextView del = UiKit.label(this, "Удалить отзыв", 12, t.danger, true);
                del.setPadding(0, ThemePalette.dp(this, 8), 0, 0);
                final String rKey = r.optString("key");
                del.setOnClickListener(v -> runAsync(() -> api.call("/api/store", new JSONObject().put("action", "deleteReview").put("appId", appId).put("key", rKey), true),
                        res -> { activeReviews = res; fetchCatalog(false); renderDetail(); }, true));
                rc.addView(del);
            }
            content.addView(rc);
        }
    }

    private void renderChangelogTab(JSONObject app, ThemePalette t) {
        JSONArray changes = app.optJSONArray("changelog");
        if (changes == null || changes.length() == 0) {
            LinearLayout c = UiKit.card(this, t);
            c.addView(UiKit.label(this, "История изменений пока не опубликована.", 14, t.muted, false));
            content.addView(c);
            return;
        }
        for (int i = 0; i < changes.length(); i++) {
            JSONObject rel = changes.optJSONObject(i);
            if (rel == null) continue;
            LinearLayout rc = UiKit.card(this, t);
            LinearLayout top = UiKit.row(this);
            top.addView(UiKit.pill(this, rel.optString("tag"), i == 0 ? t.container : t.surfaceVariant, i == 0 ? t.onContainer : t.ink));
            TextView date = UiKit.label(this, rel.optString("date"), 12.5f, t.muted, false);
            date.setPadding(ThemePalette.dp(this, 10), 0, 0, 0);
            top.addView(date);
            rc.addView(top);
            JSONArray items = rel.optJSONArray("items");
            if (items != null) {
                for (int j = 0; j < items.length(); j++) {
                    TextView it = UiKit.label(this, "• " + items.optString(j), 13.5f, t.muted, false);
                    it.setPadding(0, ThemePalette.dp(this, 6), 0, 0);
                    rc.addView(it);
                }
            }
            content.addView(rc);
        }
    }

    // ---------- BADGES & REDEEM TAB ----------
    void showBadgesTab() {
        ThemePalette t = theme;
        buildFrame("badges", "Коды и значки", true, false);

        LinearLayout hero = UiKit.card(this, t);
        hero.addView(UiKit.label(this, "Активация кода значка", 17.5f, t.ink, true));
        TextView sub = UiKit.label(this, "Введите код из канала @HerDlz10 (например для HerMax или HerTok), чтобы проверить награду и активировать в один тап.", 13.5f, t.muted, false);
        sub.setPadding(0, ThemePalette.dp(this, 4), 0, ThemePalette.dp(this, 12));
        hero.addView(sub);

        EditText codeInput = new EditText(this);
        codeInput.setHint("Например: HERMAX_VIP_2026");
        codeInput.setTextColor(t.ink);
        codeInput.setHintTextColor(t.muted);
        codeInput.setTextSize(15);
        codeInput.setSingleLine(true);
        codeInput.setBackground(t.bordered(this, t.surfaceVariant, t.outline, 0.8f, 16));
        codeInput.setPadding(ThemePalette.dp(this, 14), ThemePalette.dp(this, 11), ThemePalette.dp(this, 14), ThemePalette.dp(this, 11));
        codeInput.setText(redeemCodeInput);
        hero.addView(codeInput);

        LinearLayout btnRow = UiKit.row(this);
        btnRow.setPadding(0, ThemePalette.dp(this, 10), 0, 0);
        TextView pasteBtn = UiKit.btn(this, t, "Вставить", t.surfaceVariant, t.ink, t.outline, () -> {
            ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (cm != null && cm.hasPrimaryClip() && cm.getPrimaryClip().getItemCount() > 0) {
                CharSequence cs = cm.getPrimaryClip().getItemAt(0).coerceToText(this);
                if (cs != null) codeInput.setText(cs.toString().trim().toUpperCase(Locale.US));
            }
        });
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(0, -2, 1);
        plp.setMargins(0, 0, ThemePalette.dp(this, 8), 0);
        btnRow.addView(pasteBtn, plp);

        TextView checkBtn = UiKit.btn(this, t, "Проверить код", t.accent, t.onAccent, 0, () -> {
            String raw = codeInput.getText().toString().trim().toUpperCase(Locale.US).replaceAll("[^A-Z0-9_-]", "");
            if (raw.length() < 4) { notice("Введите корректный код"); return; }
            redeemCodeInput = raw;
            lookupBadgeCode(raw);
        });
        btnRow.addView(checkBtn, new LinearLayout.LayoutParams(0, -2, 1));
        hero.addView(btnRow);
        content.addView(hero);

        if (inspectedCode != null) {
            LinearLayout resCard = UiKit.card(this, t);
            String c = inspectedCode.optString("code");
            resCard.addView(UiKit.label(this, inspectedCode.optString("title_ru", "Значок"), 17, t.ink, true));
            if (!inspectedCode.optString("about_ru").isEmpty()) {
                TextView ab = UiKit.label(this, inspectedCode.optString("about_ru"), 13.5f, t.muted, false);
                ab.setPadding(0, ThemePalette.dp(this, 4), 0, ThemePalette.dp(this, 8));
                resCard.addView(ab);
            }
            LinearLayout infoRow = UiKit.row(this);
            infoRow.addView(UiKit.pill(this, "Значок: " + inspectedCode.optString("presets"), t.container, t.onContainer));
            View sp = new View(this);
            infoRow.addView(sp, new LinearLayout.LayoutParams(ThemePalette.dp(this, 8), 1));
            int rem = inspectedCode.optInt("remaining", 0), max = inspectedCode.optInt("max", 1);
            infoRow.addView(UiKit.pill(this, rem > 0 ? "Осталось " + rem + "/" + max : "Исчерпан", rem > 0 ? t.successContainer : t.dangerContainer, rem > 0 ? t.success : t.danger));
            resCard.addView(infoRow);

            LinearLayout appBtns = UiKit.row(this);
            appBtns.setPadding(0, ThemePalette.dp(this, 12), 0, 0);
            TextView openHm = UiKit.btn(this, t, "Открыть в HerMax", t.accent, t.onAccent, 0, () -> openExternal("hermax://redeem?code=" + Uri.encode(c)));
            LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(0, -2, 1);
            hlp.setMargins(0, 0, ThemePalette.dp(this, 8), 0);
            appBtns.addView(openHm, hlp);
            appBtns.addView(UiKit.btn(this, t, "В HerTok", t.surfaceVariant, t.ink, t.outline, () -> openExternal("hertok://redeem?code=" + Uri.encode(c))),
                    new LinearLayout.LayoutParams(0, -2, 1));
            resCard.addView(appBtns);
            content.addView(resCard);
        }

        // Lookup any profile
        LinearLayout profSearch = UiKit.card(this, t);
        profSearch.addView(UiKit.label(this, "Профиль и значки пользователя", 16, t.ink, true));
        EditText uInput = new EditText(this);
        uInput.setHint("@юзернейм (например @dlz10)");
        uInput.setTextColor(t.ink);
        uInput.setHintTextColor(t.muted);
        uInput.setTextSize(15);
        uInput.setSingleLine(true);
        uInput.setBackground(t.bordered(this, t.surfaceVariant, t.outline, 0.8f, 16));
        uInput.setPadding(ThemePalette.dp(this, 14), ThemePalette.dp(this, 10), ThemePalette.dp(this, 14), ThemePalette.dp(this, 10));
        LinearLayout.LayoutParams ulp = new LinearLayout.LayoutParams(-1, -2);
        ulp.setMargins(0, ThemePalette.dp(this, 8), 0, ThemePalette.dp(this, 10));
        profSearch.addView(uInput, ulp);
        profSearch.addView(UiKit.btn(this, t, "Показать профиль", t.container, t.onContainer, 0, () -> {
            String h = uInput.getText().toString().trim().replaceFirst("^@+", "").toLowerCase();
            if (!h.matches("[a-z0-9_]{3,64}")) { notice("Введите корректный @юзернейм"); return; }
            showUserProfileSheet(null, h, null);
        }));
        content.addView(profSearch);

        // My badges if loaded
        if (api.loggedIn() && myProfile != null) {
            JSONArray bs = myProfile.optJSONArray("badges");
            if (bs != null && bs.length() > 0) {
                LinearLayout mb = UiKit.card(this, t);
                mb.addView(UiKit.label(this, "Мои значки (" + bs.length() + ")", 16, t.ink, true));
                for (int i = 0; i < bs.length(); i++) {
                    JSONObject b = bs.optJSONObject(i);
                    if (b == null) continue;
                    TextView row = UiKit.label(this, "• " + b.optString("label"), 14, t.accent, true);
                    row.setPadding(0, ThemePalette.dp(this, 6), 0, 0);
                    mb.addView(row);
                }
                content.addView(mb);
            }
        }
    }

    private void lookupBadgeCode(String code) {
        runAsync(() -> api.call("/api/redeem?code=" + Uri.encode(code), null, false), res -> {
            inspectedCode = res;
            if ("badges".equals(page)) showBadgesTab();
        }, true);
    }

    // ---------- ACCOUNT & THEME SETTINGS ----------
    void showAccount() {
        ThemePalette t = theme;
        buildFrame("account", "Профиль", true, false);

        if (api.loggedIn()) {
            JSONObject u = api.user();
            String handle = u.optString("handle");
            String name = u.optString("name", handle);

            LinearLayout pc = UiKit.card(this, t);
            LinearLayout top = UiKit.row(this);
            UiKit.AvatarView av = new UiKit.AvatarView(this);
            av.bind(this, u.optString("avatar"), name, t, "dlz10".equals(handle));
            int aSz = ThemePalette.dp(this, 62);
            LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(aSz, aSz);
            alp.setMargins(0, 0, ThemePalette.dp(this, 14), 0);
            top.addView(av, alp);

            LinearLayout meta = UiKit.col(this);
            meta.addView(UiKit.label(this, name, 20, t.ink, true));
            meta.addView(UiKit.label(this, "@" + handle + " · HerStore " + VERSION_NAME, 13, t.muted, false));
            if (myProfile != null) {
                JSONArray bs = myProfile.optJSONArray("badges");
                if (bs != null && bs.length() > 0) {
                    meta.addView(UiKit.label(this, "Значков: " + bs.length(), 12.5f, t.accent, true));
                }
            }
            top.addView(meta, new LinearLayout.LayoutParams(0, -2, 1));
            pc.addView(top);

            LinearLayout acts = UiKit.row(this);
            acts.setPadding(0, ThemePalette.dp(this, 14), 0, 0);
            TextView editBtn = UiKit.btn(this, t, "Изменить профиль", t.accent, t.onAccent, 0, this::openEditProfileSheet);
            LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(0, -2, 1);
            elp.setMargins(0, 0, ThemePalette.dp(this, 8), 0);
            acts.addView(editBtn, elp);
            acts.addView(UiKit.btn(this, t, "Профиль на сайте", t.surfaceVariant, t.ink, t.outline, () -> openExternal(ApiClient.HOME + "/#u=" + handle)),
                    new LinearLayout.LayoutParams(0, -2, 1));
            pc.addView(acts);
            content.addView(pc);

            // Privacy + Notifications
            LinearLayout priv = UiKit.card(this, t);
            priv.addView(UiKit.label(this, "Приватность и уведомления", 16.5f, t.ink, true));
            TextView polBtn = UiKit.btn(this, t, "Кто может писать: " + policyTitle(preferences.optString("messagePolicy", "everyone")),
                    t.surfaceVariant, t.ink, t.outline, this::openPolicySheet);
            LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(-1, -2);
            plp.setMargins(0, ThemePalette.dp(this, 10), 0, ThemePalette.dp(this, 8));
            priv.addView(polBtn, plp);
            priv.addView(UiKit.btn(this, t, "Уведомления об обновлениях", t.container, t.onContainer, 0, () -> {
                if (Build.VERSION.SDK_INT >= 33) requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 22);
                else notice("Проверка обновлений включена каждые 6 часов");
                persistSubscriptions();
            }));
            content.addView(priv);
        } else {
            LinearLayout loginCard = UiKit.card(this, t);
            loginCard.addView(UiKit.label(this, "Вход в профиль HerStore", 19, t.ink, true));
            TextView sub = UiKit.label(this, "Войдите через системный браузер — откроются личные сообщения, отзывы, выбор котика-аватара и подписки на обновления.", 13.5f, t.muted, false);
            sub.setPadding(0, ThemePalette.dp(this, 6), 0, ThemePalette.dp(this, 14));
            loginCard.addView(sub);
            loginCard.addView(UiKit.btn(this, t, "Войти через браузер", t.accent, t.onAccent, 0, this::beginLogin));
            content.addView(loginCard);
        }

        // Material You Theme & Palette Picker
        LinearLayout appearance = UiKit.card(this, t);
        appearance.addView(UiKit.label(this, "Оформление Material You", 16.5f, t.ink, true));
        TextView mLabel = UiKit.label(this, "Режим темы", 12.5f, t.muted, true);
        mLabel.setPadding(0, ThemePalette.dp(this, 10), 0, ThemePalette.dp(this, 6));
        appearance.addView(mLabel);

        View[] mChips = new View[ThemePalette.MODES.length];
        for (int i = 0; i < ThemePalette.MODES.length; i++) {
            final String mKey = ThemePalette.MODES[i];
            boolean act = mKey.equals(t.mode);
            TextView ch = UiKit.btn(this, t, ThemePalette.MODE_NAMES[i], act ? t.container : t.surfaceVariant,
                    act ? t.onContainer : t.muted, act ? t.accent : t.outline, () -> {
                        ThemePalette.saveTheme(this, mKey);
                        refreshTheme();
                        showAccount();
                    });
            ch.setTextSize(12.5f);
            ch.setMinimumHeight(ThemePalette.dp(this, 34));
            ch.setPadding(ThemePalette.dp(this, 12), ThemePalette.dp(this, 7), ThemePalette.dp(this, 12), ThemePalette.dp(this, 7));
            mChips[i] = ch;
        }
        appearance.addView(UiKit.wrapChipsRow(this, mChips));

        TextView sLabel = UiKit.label(this, "Цвет акцента", 12.5f, t.muted, true);
        sLabel.setPadding(0, ThemePalette.dp(this, 12), 0, ThemePalette.dp(this, 6));
        appearance.addView(sLabel);

        View[] sChips = new View[ThemePalette.SEEDS.length];
        for (int i = 0; i < ThemePalette.SEEDS.length; i++) {
            final String sKey = ThemePalette.SEEDS[i];
            boolean act = sKey.equals(t.seed);
            int preview = t.seedPreviewColor(sKey);
            TextView ch = UiKit.btn(this, t, ThemePalette.SEED_NAMES[i], act ? t.container : t.surfaceVariant,
                    act ? t.onContainer : preview, act ? preview : t.outline, () -> {
                        ThemePalette.saveSeed(this, sKey);
                        refreshTheme();
                        showAccount();
                    });
            ch.setTextSize(12.5f);
            ch.setMinimumHeight(ThemePalette.dp(this, 34));
            ch.setPadding(ThemePalette.dp(this, 12), ThemePalette.dp(this, 7), ThemePalette.dp(this, 12), ThemePalette.dp(this, 7));
            sChips[i] = ch;
        }
        appearance.addView(UiKit.wrapChipsRow(this, sChips));
        content.addView(appearance);

        // Downloads Cache Card
        LinearLayout dlCard = UiKit.card(this, t);
        List<File> apks = ApkDownloads.listVerified(this);
        long bytes = 0;
        for (File f : apks) bytes += f.length();
        dlCard.addView(UiKit.label(this, "Скачанные APK", 16.5f, t.ink, true));
        TextView dlSub = UiKit.label(this, apks.isEmpty() ? "Кэш установочных файлов пуст." : String.format(Locale.US, "Файлов: %d · %.1f МБ", apks.size(), bytes / 1048576.0),
                13.5f, t.muted, false);
        dlSub.setPadding(0, ThemePalette.dp(this, 4), 0, ThemePalette.dp(this, 10));
        dlCard.addView(dlSub);
        if (!apks.isEmpty()) {
            dlCard.addView(UiKit.btn(this, t, "Очистить кэш APK", t.surfaceVariant, t.danger, t.outline, () -> {
                long freed = ApkDownloads.clearVerified(this);
                notice(String.format(Locale.US, "Освобождено %.1f МБ", freed / 1048576.0));
                showAccount();
            }));
        }
        content.addView(dlCard);

        // Devices & Sign Out
        if (api.loggedIn()) {
            LinearLayout devCard = UiKit.card(this, t);
            devCard.addView(UiKit.label(this, "Подключённые устройства", 16.5f, t.ink, true));
            LinearLayout devList = UiKit.col(this);
            devList.addView(UiKit.label(this, "Загружаем устройства…", 13, t.muted, false));
            devCard.addView(devList);

            TextView logout = UiKit.btn(this, t, "Выйти из аккаунта", t.dangerContainer, t.danger, 0, this::confirmLogout);
            LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(-1, -2);
            llp.setMargins(0, ThemePalette.dp(this, 12), 0, 0);
            devCard.addView(logout, llp);
            content.addView(devCard);

            runAsync(() -> api.call("/api/app-auth", null, true), res -> {
                devList.removeAllViews();
                JSONArray sessions = res.optJSONArray("sessions");
                if (sessions == null) return;
                for (int i = 0; i < sessions.length(); i++) {
                    JSONObject s = sessions.optJSONObject(i);
                    if (s == null) continue;
                    LinearLayout row = UiKit.row(this);
                    row.setPadding(0, ThemePalette.dp(this, 8), 0, ThemePalette.dp(this, 8));
                    boolean cur = s.optBoolean("current");
                    row.addView(UiKit.label(this, s.optString("device") + (cur ? " · Текущее" : ""), 13.5f, t.ink, cur),
                            new LinearLayout.LayoutParams(0, -2, 1));
                    if (!cur) {
                        final String sid = s.optString("id");
                        TextView rev = UiKit.btn(this, t, "Откл.", t.dangerContainer, t.danger, 0,
                                () -> runAsync(() -> api.call("/api/app-auth", new JSONObject().put("action", "revoke").put("id", sid), true),
                                        done -> showAccount(), true));
                        rev.setTextSize(12);
                        rev.setMinimumHeight(ThemePalette.dp(this, 32));
                        rev.setPadding(ThemePalette.dp(this, 10), ThemePalette.dp(this, 4), ThemePalette.dp(this, 10), ThemePalette.dp(this, 4));
                        row.addView(rev);
                    }
                    devList.addView(row);
                }
            }, false);
        }

        content.addView(UiKit.btn(this, t, "Конфиденциальность", t.surfaceVariant, t.muted, t.outline,
                () -> openExternal(ApiClient.HOME + "/#privacy")));
    }

    private void openPolicySheet() {
        ThemePalette t = theme;
        LinearLayout body = UiKit.col(this);
        Dialog d = UiKit.bottomSheet(this, t, "Кто может писать мне", body);
        String[] vals = {"everyone", "initiated", "none"};
        String[] labels = {"Все пользователи HerStore", "Только после моего первого сообщения", "Никто"};
        for (int i = 0; i < vals.length; i++) {
            final String val = vals[i];
            body.addView(UiKit.sheetAction(this, t, labels[i], t.ink, () -> {
                runAsync(() -> api.call("/api/store", new JSONObject().put("messagePolicy", val), true), res -> {
                    preferences = res.optJSONObject("preferences") != null ? res.optJSONObject("preferences") : preferences;
                    notice("Настройка сохранена");
                    showAccount();
                }, true);
            }, d));
        }
        d.show();
    }

    private void openEditProfileSheet() {
        ThemePalette t = theme;
        JSONObject u = api.user();
        LinearLayout body = UiKit.col(this);
        Dialog d = UiKit.bottomSheet(this, t, "Редактировать профиль", body);

        EditText nameIn = new EditText(this);
        nameIn.setText(u.optString("name"));
        nameIn.setHint("Ваше имя");
        nameIn.setTextColor(t.ink);
        nameIn.setHintTextColor(t.muted);
        nameIn.setBackground(t.bordered(this, t.surfaceVariant, t.outline, 0.8f, 16));
        nameIn.setPadding(ThemePalette.dp(this, 14), ThemePalette.dp(this, 10), ThemePalette.dp(this, 14), ThemePalette.dp(this, 10));
        body.addView(nameIn);

        TextView saveName = UiKit.btn(this, t, "Сохранить имя", t.accent, t.onAccent, 0, () -> {
            String next = nameIn.getText().toString().trim();
            if (next.length() < 2 || next.length() > 40) { notice("Имя должно быть от 2 до 40 символов"); return; }
            d.dismiss();
            runAsync(() -> api.call("/api/store", new JSONObject().put("action", "profile").put("name", next), true), res -> {
                api.updateUser(res.optJSONObject("user"));
                notice("Имя обновлено");
                showAccount();
            }, true);
        });
        LinearLayout.LayoutParams snLp = new LinearLayout.LayoutParams(-1, -2);
        snLp.setMargins(0, ThemePalette.dp(this, 10), 0, ThemePalette.dp(this, 14));
        body.addView(saveName, snLp);

        body.addView(UiKit.label(this, "Выбрать котика-аватара", 14, t.muted, true));
        HorizontalScrollView hsv = new HorizontalScrollView(this);
        LinearLayout catsRow = UiKit.row(this);
        catsRow.setPadding(0, ThemePalette.dp(this, 8), 0, ThemePalette.dp(this, 12));
        for (int i = 0; i < CAT_AVATARS.length; i++) {
            final String path = CAT_AVATARS[i];
            LinearLayout cBox = UiKit.col(this);
            cBox.setGravity(Gravity.CENTER_HORIZONTAL);
            cBox.setPadding(ThemePalette.dp(this, 8), ThemePalette.dp(this, 8), ThemePalette.dp(this, 8), ThemePalette.dp(this, 8));
            cBox.setBackground(t.ripple(this, t.surfaceVariant, t.outline, 0.8f, 16));
            UiKit.AvatarView cav = new UiKit.AvatarView(this);
            cav.bind(this, path, CAT_LABELS[i], t, false);
            cBox.addView(cav, new LinearLayout.LayoutParams(ThemePalette.dp(this, 52), ThemePalette.dp(this, 52)));
            cBox.addView(UiKit.label(this, CAT_LABELS[i], 11.5f, t.ink, true));
            cBox.setOnClickListener(v -> {
                d.dismiss();
                runAsync(() -> api.call("/api/store", new JSONObject().put("action", "profile").put("avatar", path), true), res -> {
                    api.updateUser(res.optJSONObject("user"));
                    notice("Аватар обновлён");
                    showAccount();
                }, true);
            });
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-2, -2);
            clp.setMargins(0, 0, ThemePalette.dp(this, 8), 0);
            catsRow.addView(cBox, clp);
        }
        hsv.addView(catsRow);
        body.addView(hsv);

        body.addView(UiKit.sheetAction(this, t, "Загрузить фото из галереи", t.accent, this::launchAvatarPicker, d));
        d.show();
    }

    private void confirmLogout() {
        ThemePalette t = theme;
        LinearLayout body = UiKit.col(this);
        Dialog d = UiKit.bottomSheet(this, t, "Выйти из HerStore?", body);
        body.addView(UiKit.sheetAction(this, t, "Выйти", t.danger, () ->
                runAsync(() -> api.call("/api/app-auth", new JSONObject().put("action", "revoke").put("id", api.sessionId()), true), res -> {
                    api.clear();
                    chat.reset();
                    myProfile = null;
                    setUnreadCount(0);
                    getSharedPreferences("updates", 0).edit().clear().apply();
                    showCatalog();
                }, true), d));
        d.show();
    }

    // ---------- PUBLIC USER PROFILE SHEET ----------
    void showUserProfileSheet(JSONObject summary, String handle, Runnable onStartChat) {
        ThemePalette t = theme;
        LinearLayout body = UiKit.col(this);
        Dialog d = UiKit.bottomSheet(this, t, null, body);

        LinearLayout top = UiKit.row(this);
        UiKit.AvatarView av = new UiKit.AvatarView(this);
        String name = summary != null ? summary.optString("name", handle) : handle;
        String avatarUrl = summary != null ? summary.optString("avatar") : "";
        av.bind(this, avatarUrl, name, t, "dlz10".equals(handle));
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(ThemePalette.dp(this, 60), ThemePalette.dp(this, 60));
        alp.setMargins(0, 0, ThemePalette.dp(this, 14), 0);
        top.addView(av, alp);

        LinearLayout info = UiKit.col(this);
        TextView nameTv = UiKit.label(this, name, 19, t.ink, true);
        info.addView(nameTv);
        info.addView(UiKit.label(this, "@" + handle, 13.5f, t.muted, false));
        top.addView(info, new LinearLayout.LayoutParams(0, -2, 1));
        body.addView(top);

        LinearLayout badgesWrap = UiKit.col(this);
        badgesWrap.setPadding(0, ThemePalette.dp(this, 12), 0, ThemePalette.dp(this, 12));
        badgesWrap.addView(UiKit.label(this, "Загрузка значков…", 13, t.muted, false));
        body.addView(badgesWrap);

        if (onStartChat != null && api.loggedIn() && !handle.equalsIgnoreCase(api.user().optString("handle"))) {
            body.addView(UiKit.sheetAction(this, t, "Написать сообщение", t.accent, onStartChat, d));
        }
        body.addView(UiKit.sheetAction(this, t, "Открыть в браузере", t.ink, () -> openExternal(ApiClient.HOME + "/#u=" + handle), d));
        d.show();

        runAsync(() -> api.call("/api/store?profile=" + Uri.encode(handle), null, false), res -> {
            JSONObject prof = res.optJSONObject("profile");
            if (prof == null || !d.isShowing()) return;
            String pName = prof.optString("name", handle);
            nameTv.setText(pName);
            av.bind(this, prof.optString("avatar"), pName, t, prof.optBoolean("verified"));
            badgesWrap.removeAllViews();
            JSONArray bs = prof.optJSONArray("badges");
            if (bs != null && bs.length() > 0) {
                badgesWrap.addView(UiKit.label(this, "Значки (" + bs.length() + ")", 13, t.muted, true));
                StringBuilder sb = new StringBuilder();
                for (int i = 0; i < bs.length(); i++) {
                    JSONObject b = bs.optJSONObject(i);
                    if (b == null) continue;
                    if (sb.length() > 0) sb.append(" · ");
                    sb.append(b.optString("label"));
                }
                TextView bl = UiKit.label(this, sb.toString(), 13.5f, t.accent, true);
                bl.setPadding(0, ThemePalette.dp(this, 4), 0, 0);
                badgesWrap.addView(bl);
            } else {
                badgesWrap.addView(UiKit.label(this, "Пока нет значков профиля", 13, t.muted, false));
            }
            JSONArray revs = res.optJSONArray("reviews");
            if (revs != null && revs.length() > 0) {
                TextView rh = UiKit.label(this, "Отзывы (" + revs.length() + ")", 13, t.muted, true);
                rh.setPadding(0, ThemePalette.dp(this, 10), 0, 4);
                badgesWrap.addView(rh);
                for (int i = 0; i < Math.min(3, revs.length()); i++) {
                    JSONObject rv = revs.optJSONObject(i);
                    if (rv != null) {
                        badgesWrap.addView(UiKit.label(this, rv.optString("appName") + " ★" + rv.optInt("rating") + ": " + rv.optString("text"), 12.5f, t.ink, false));
                    }
                }
            }
        }, false);
    }

    // ---------- AUTH / DOWNLOADS / SYSTEM ----------
    void beginLogin() {
        runAsync(() -> {
            String verifier = ApiClient.random(), state = ApiClient.random();
            JSONObject result = api.call("/api/app-auth", new JSONObject()
                    .put("action", "begin")
                    .put("challenge", ApiClient.challenge(verifier))
                    .put("state", state)
                    .put("device", "Android · " + Build.MANUFACTURER + " " + Build.MODEL), false);
            api.saveFlow(new JSONObject()
                    .put("id", result.getString("id"))
                    .put("verifier", verifier)
                    .put("state", state)
                    .put("createdAt", System.currentTimeMillis()));
            return result;
        }, res -> openExternal(res.getString("url")), true);
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        setIntent(i);
        receive(i);
    }

    private void receive(Intent intent) {
        Uri u = intent == null ? null : intent.getData();
        if (u == null || !"herstore".equals(u.getScheme())) return;
        if ("redeem".equals(u.getHost())) {
            String code = u.getQueryParameter("code");
            if (code != null && !code.trim().isEmpty()) {
                redeemCodeInput = code.trim().toUpperCase(Locale.US);
                showBadgesTab();
                lookupBadgeCode(redeemCodeInput);
            }
            return;
        }
        if (!"auth".equals(u.getHost())) return;
        intent.setData(null);
        JSONObject flow = api.flow();
        String id = u.getQueryParameter("id"), code = u.getQueryParameter("code"), state = u.getQueryParameter("state");
        if (id == null || code == null || state == null
                || !id.equals(flow.optString("id"))
                || !state.equals(flow.optString("state"))
                || System.currentTimeMillis() - flow.optLong("createdAt") > 360000) {
            notice("Запрос входа не совпал или истёк. Начните вход заново.");
            return;
        }
        runAsync(() -> {
            JSONObject res = api.call("/api/app-auth", new JSONObject()
                    .put("action", "exchange")
                    .put("id", id)
                    .put("code", code)
                    .put("verifier", flow.getString("verifier")), false);
            api.save(res);
            api.clearFlow();
            return res;
        }, res -> {
            notice("Добро пожаловать, @" + api.user().optString("handle") + "!");
            startCatalogHome();
        }, true);
    }

    private void loadMyProfile() {
        String h = api.user().optString("handle");
        if (h.isEmpty()) return;
        runAsync(() -> api.call("/api/store?profile=" + Uri.encode(h), null, false), res -> {
            myProfile = res.optJSONObject("profile");
            if ("account".equals(page)) showAccount();
        }, false);
    }

    private void startApkDownload(JSONObject app, boolean preferMirror) {
        String id = app.optString("id");
        downloadingAppId = id;
        downloadPct = 0;
        downloadStatusText = "Подключение к серверу…";
        downloadCancelled = new AtomicBoolean(false);
        renderDetail();

        worker.execute(() -> {
            try {
                File apk = ApkDownloads.fetch(this, app, preferMirror, downloadCancelled, (pct, rec, tot, txt) -> main.post(() -> {
                    downloadPct = pct;
                    downloadStatusText = txt;
                    if ("detail".equals(page) && selectedApp != null && id.equals(selectedApp.optString("id"))) {
                        renderDetail();
                    }
                }));
                main.post(() -> {
                    downloadingAppId = "";
                    verifiedApkReady = apk;
                    if ("detail".equals(page) && selectedApp != null && id.equals(selectedApp.optString("id"))) {
                        renderDetail();
                    }
                    installApk(apk);
                });
            } catch (Exception e) {
                main.post(() -> {
                    downloadingAppId = "";
                    notice(e.getMessage() == null ? "Ошибка загрузки" : e.getMessage());
                    if ("detail".equals(page) && selectedApp != null && id.equals(selectedApp.optString("id"))) {
                        renderDetail();
                    }
                });
            }
        });
    }

    private void downloadSelfUpdate() {
        String sha = nativeInfo.optString("sha256");
        String relUrl = nativeInfo.optString("android", "/download/HerStore.apk");
        String url = relUrl.startsWith("https://") ? relUrl : ApiClient.HOME + relUrl;
        JSONObject fakeApp = new JSONObject();
        try {
            fakeApp.put("id", "herstore").put("name", "HerStore").put("version", nativeInfo.optString("version"))
                    .put("sha256", sha).put("apkUrl", url).put("sizeMb", "").put("minAndroid", "Android 7.0+");
        } catch (Exception ignored) { return; }
        notice("Загрузка обновления HerStore…");
        worker.execute(() -> {
            try {
                File f = ApkDownloads.fetch(this, fakeApp, false, new AtomicBoolean(false), (p, r, t, s) -> {});
                main.post(() -> installApk(f));
            } catch (Exception e) {
                main.post(() -> notice(e.getMessage()));
            }
        });
    }

    private void installApk(File file) {
        if (Build.VERSION.SDK_INT >= 26 && !getPackageManager().canRequestPackageInstalls()) {
            ThemePalette t = theme;
            LinearLayout body = UiKit.col(this);
            Dialog d = UiKit.bottomSheet(this, t, "Разрешите установку", body);
            TextView msg = UiKit.label(this, "Включите разрешение установки приложений для HerStore, затем вернитесь и нажмите «Установить».", 14, t.muted, false);
            msg.setPadding(0, 0, 0, ThemePalette.dp(this, 12));
            body.addView(msg);
            body.addView(UiKit.sheetAction(this, t, "Открыть настройки", t.accent,
                    () -> startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + getPackageName()))), d));
            d.show();
            return;
        }
        Uri uri = Uri.parse("content://" + getPackageName() + ".apk/" + file.getName());
        Intent intent = new Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        intent.setClipData(ClipData.newRawUri("APK", uri));
        try {
            startActivity(intent);
        } catch (Exception ignored) {
            notice("Не найден установщик APK");
        }
    }

    private String installedVersion(String pkg) {
        if (pkg == null || pkg.trim().isEmpty()) return null;
        try {
            PackageInfo pi = getPackageManager().getPackageInfo(pkg, 0);
            return pi != null ? pi.versionName : null;
        } catch (Exception ignored) {
            return null;
        }
    }

    private void launchApp(String pkg) {
        try {
            Intent i = getPackageManager().getLaunchIntentForPackage(pkg);
            if (i != null) startActivity(i);
            else notice("Приложение не найдено");
        } catch (Exception ignored) {
            notice("Не удалось запустить приложение");
        }
    }

    private JSONObject findApp(String id) {
        for (int i = 0; i < apps.length(); i++) {
            JSONObject a = apps.optJSONObject(i);
            if (a != null && id.equals(a.optString("id"))) return a;
        }
        return null;
    }

    private boolean hasSubscription(String id) {
        JSONArray ids = preferences.optJSONArray("subscriptions");
        if (ids != null) for (int i = 0; i < ids.length(); i++) if (id.equals(ids.optString(i))) return true;
        return false;
    }

    private void toggleSubscription(String id) {
        if (!api.loggedIn()) {
            notice("Войдите в аккаунт для подписок на обновления");
            return;
        }
        JSONArray next = new JSONArray(), old = preferences.optJSONArray("subscriptions");
        if (old != null) for (int i = 0; i < old.length(); i++) if (!id.equals(old.optString(i))) next.put(old.optString(i));
        if (!hasSubscription(id)) next.put(id);
        runAsync(() -> api.call("/api/store", new JSONObject().put("subscriptions", next), true), res -> {
            preferences = res.optJSONObject("preferences") != null ? res.optJSONObject("preferences") : preferences;
            persistSubscriptions();
            renderDetail();
        }, true);
    }

    private void persistSubscriptions() {
        JSONArray ids = preferences.optJSONArray("subscriptions");
        getSharedPreferences("updates", 0).edit().putString("subscriptions", ids == null ? "[]" : ids.toString()).apply();
        JobScheduler scheduler = (JobScheduler) getSystemService(JOB_SCHEDULER_SERVICE);
        if (scheduler != null) {
            scheduler.schedule(new JobInfo.Builder(2202, new ComponentName(this, UpdateJob.class))
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setPeriodic(6 * 60 * 60 * 1000L)
                    .build());
        }
    }

    private String policyTitle(String code) {
        if ("initiated".equals(code)) return "После моего сообщения";
        if ("none".equals(code)) return "Никто";
        return "Все";
    }

    void launchPhotoPicker() {
        Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE);
        startActivityForResult(pick, 24);
    }

    private void launchAvatarPicker() {
        Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE);
        startActivityForResult(pick, 25);
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (result != RESULT_OK || data == null || data.getData() == null) return;
        if (request == 24) chat.handlePickedImage(data.getData());
        else if (request == 25) uploadAvatarPhoto(data.getData());
    }

    private void uploadAvatarPhoto(Uri uri) {
        runAsync(() -> {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            try (InputStream in = getContentResolver().openInputStream(uri)) { BitmapFactory.decodeStream(in, null, bounds); }
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = 1;
            while (Math.max(bounds.outWidth, bounds.outHeight) / opts.inSampleSize > 1024) opts.inSampleSize *= 2;
            Bitmap bmp;
            try (InputStream in = getContentResolver().openInputStream(uri)) { bmp = BitmapFactory.decodeStream(in, null, opts); }
            if (bmp == null) throw new Exception("Не удалось открыть фото");
            float sc = Math.min(1f, 512f / Math.max(bmp.getWidth(), bmp.getHeight()));
            Bitmap scaled = Bitmap.createScaledBitmap(bmp, Math.max(1, Math.round(bmp.getWidth() * sc)), Math.max(1, Math.round(bmp.getHeight() * sc)), true);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            for (int q = 84; q >= 25; q -= 12) {
                out.reset();
                scaled.compress(Bitmap.CompressFormat.JPEG, q, out);
                if (out.size() < 120000) break;
            }
            if (scaled != bmp) scaled.recycle();
            bmp.recycle();
            String dataUrl = "data:image/jpeg;base64," + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP);
            return api.call("/api/store", new JSONObject().put("action", "profile").put("avatar", dataUrl), true);
        }, res -> {
            api.updateUser(res.optJSONObject("user"));
            notice("Аватар обновлён");
            if ("account".equals(page)) showAccount();
        }, true);
    }

    @Override
    protected void onResume() {
        super.onResume();
        visible = true;
        main.removeCallbacks(polling);
        main.postDelayed(polling, 2500);
    }

    @Override
    protected void onPause() {
        super.onPause();
        visible = false;
        main.removeCallbacks(polling);
    }

    @Override
    public void onBackPressed() {
        if ("chat".equals(page)) chat.showInbox();
        else if ("detail".equals(page)) showCatalog();
        else if (!"catalog".equals(page)) showCatalog();
        else super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        main.removeCallbacksAndMessages(null);
        worker.shutdownNow();
        super.onDestroy();
    }
}
