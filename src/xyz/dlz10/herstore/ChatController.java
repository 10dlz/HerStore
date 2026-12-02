package xyz.dlz10.herstore;

import android.app.Dialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Handler;
import android.text.Editable;
import android.text.InputFilter;
import android.text.TextWatcher;
import android.text.format.DateFormat;
import android.util.Base64;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.Calendar;
import java.util.HashMap;
import java.util.UUID;

/** Modern Telegram-style Inbox, People discovery, and Left/Right Bubble Chat for HerStore 2.1. */
final class ChatController {
    private final MainActivity act;
    private final ApiClient api;
    private final Handler main;
    private final HashMap<String, String> drafts = new HashMap<>();
    private final HashMap<String, View> bubbleViews = new HashMap<>();

    private JSONArray conversations = new JSONArray();
    private JSONArray people = new JSONArray();
    private JSONObject chat = new JSONObject();
    private JSONObject imageDraft;

    private String peer = "";
    private String replyTo = "";
    private String replyPreview = "";
    private String draftId = UUID.randomUUID().toString();
    private String filterMode = "all"; // all | unread | blocked
    private String inboxQuery = "";
    private String lastPaintedSig = "";
    private long lastTyping;
    private boolean sending;
    private boolean loading;

    private LinearLayout listHost;
    private LinearLayout peopleHost;
    private ScrollView chatScroll;
    private LinearLayout chatLog;
    private TextView headerTitle;
    private TextView headerSub;
    private UiKit.AvatarView headerAvatar;
    private TextView chatLimitBanner;
    private LinearLayout draftBanner;
    private EditText composer;
    private View sendBtn;

    ChatController(MainActivity act, ApiClient api, Handler main) {
        this.act = act;
        this.api = api;
        this.main = main;
    }

    boolean isInChat() {
        return "chat".equals(act.currentPage());
    }

    boolean isInInbox() {
        return "inbox".equals(act.currentPage());
    }

    void reset() {
        drafts.clear();
        conversations = new JSONArray();
        chat = new JSONObject();
        imageDraft = null;
        peer = "";
        replyTo = "";
        replyPreview = "";
        lastPaintedSig = "";
    }

    void pollTick() {
        if (!api.loggedIn() || sending || loading) return;
        if (isInChat() && !peer.isEmpty()) {
            loadChat(false);
        } else if (isInInbox()) {
            refreshInbox(false);
        }
    }

    void backgroundUnreadCheck() {
        if (!api.loggedIn()) {
            act.setUnreadCount(0);
            return;
        }
        act.runAsync(() -> api.call("/api/messages", null, true), result -> {
            JSONArray list = result.optJSONArray("conversations");
            if (list != null) {
                conversations = list;
                act.setUnreadCount(countUnread(list));
            }
        }, false);
    }

    private int countUnread(JSONArray list) {
        int total = 0;
        if (list == null) return 0;
        for (int i = 0; i < list.length(); i++) {
            JSONObject item = list.optJSONObject(i);
            if (item == null) continue;
            if (item.optBoolean("unread")) {
                int c = item.optInt("unreadCount", 1);
                total += Math.max(1, c);
            }
        }
        return total;
    }

    void showInbox() {
        ThemePalette t = act.palette();
        act.buildFrame("inbox", "Сообщения", true, true);
        LinearLayout content = act.contentHost();
        if (!api.loggedIn()) {
            renderLoggedOutMessages(content, t);
            return;
        }

        // Search + Start chat bar
        LinearLayout searchCard = UiKit.card(act, t);
        LinearLayout searchRow = UiKit.row(act);
        Glyph sIcon = new Glyph(act, "search", t.muted);
        int is = ThemePalette.dp(act, 20);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(is, is);
        slp.setMargins(0, 0, ThemePalette.dp(act, 10), 0);
        searchRow.addView(sIcon, slp);

        EditText searchInput = new EditText(act);
        searchInput.setHint("@юзернейм или имя человека");
        searchInput.setTextColor(t.ink);
        searchInput.setHintTextColor(t.muted);
        searchInput.setTextSize(15);
        searchInput.setSingleLine(true);
        searchInput.setBackground(null);
        searchInput.setText(inboxQuery);
        searchRow.addView(searchInput, new LinearLayout.LayoutParams(0, -2, 1));

        TextView writeBtn = UiKit.btn(act, t, "Открыть", t.accent, t.onAccent, 0, () -> {
            String clean = searchInput.getText().toString().trim().replaceFirst("^@+", "").toLowerCase();
            if (!clean.matches("[a-z0-9_]{3,64}")) {
                act.notice("Введите корректный @юзернейм (от 3 символов)");
                return;
            }
            openChat(clean, null);
        });
        writeBtn.setPadding(ThemePalette.dp(act, 14), ThemePalette.dp(act, 8), ThemePalette.dp(act, 14), ThemePalette.dp(act, 8));
        writeBtn.setMinimumHeight(ThemePalette.dp(act, 36));
        searchRow.addView(writeBtn);
        searchCard.addView(searchRow);
        content.addView(searchCard);

        // People discovery shelf
        TextView peopleTitle = UiKit.label(act, "Люди в HerStore", 13.5f, t.muted, true);
        peopleTitle.setPadding(ThemePalette.dp(act, 4), ThemePalette.dp(act, 2), 0, ThemePalette.dp(act, 8));
        content.addView(peopleTitle);

        android.widget.HorizontalScrollView hsv = new android.widget.HorizontalScrollView(act);
        hsv.setHorizontalScrollBarEnabled(false);
        peopleHost = UiKit.row(act);
        hsv.addView(peopleHost);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(-1, -2);
        hlp.setMargins(0, 0, 0, ThemePalette.dp(act, 14));
        content.addView(hsv, hlp);

        // Filter chips
        LinearLayout filters = UiKit.row(act);
        String[] keys = {"all", "unread", "blocked"};
        String[] titles = {"Все чаты", "Непрочитанные", "Чёрный список"};
        for (int i = 0; i < keys.length; i++) {
            final String k = keys[i];
            boolean active = k.equals(filterMode);
            TextView chip = UiKit.btn(act, t, titles[i], active ? t.container : t.surfaceVariant,
                    active ? t.onContainer : t.muted, active ? t.accent : t.outline, () -> {
                        filterMode = k;
                        showInbox();
                    });
            chip.setTextSize(12.5f);
            chip.setPadding(ThemePalette.dp(act, 14), ThemePalette.dp(act, 7), ThemePalette.dp(act, 14), ThemePalette.dp(act, 7));
            chip.setMinimumHeight(ThemePalette.dp(act, 34));
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-2, -2);
            clp.setMargins(0, 0, ThemePalette.dp(act, 8), 0);
            filters.addView(chip, clp);
        }
        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(-1, -2);
        flp.setMargins(0, 0, 0, ThemePalette.dp(act, 12));
        content.addView(filters, flp);

        listHost = UiKit.col(act);
        content.addView(listHost);

        paintPeople(t);
        paintConversations(t);

        searchInput.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void afterTextChanged(Editable s) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {
                inboxQuery = s.toString();
                paintPeople(t);
                paintConversations(t);
            }
        });

        refreshInbox(true);
        loadPeople();
    }

    private void renderLoggedOutMessages(LinearLayout content, ThemePalette t) {
        LinearLayout hero = UiKit.col(act);
        int p = ThemePalette.dp(act, 22);
        hero.setPadding(p, p, p, p);
        hero.setBackground(t.heroGradient(act, 26));
        hero.addView(UiKit.label(act, "Личные сообщения HerStore", 21, 0xFFFFFFFF, true));
        TextView sub = UiKit.label(act, "Общайтесь с @dlz10 и другими пользователями: фото, ответы на сообщения, статусы прочтения и защита от спама.", 14, 0xE6FFFFFF, false);
        sub.setPadding(0, ThemePalette.dp(act, 8), 0, ThemePalette.dp(act, 16));
        hero.addView(sub);
        hero.addView(UiKit.btn(act, t, "Войти через браузер", 0xFFFFFFFF, 0xFF1C1826, 0, act::beginLogin));
        content.addView(hero);
    }

    private void loadPeople() {
        act.runAsync(() -> api.call("/api/store?people=", null, false), res -> {
            JSONArray arr = res.optJSONArray("users");
            if (arr != null) {
                people = arr;
                if (isInInbox() && peopleHost != null) paintPeople(act.palette());
            }
        }, false);
    }

    private void refreshInbox(boolean showErrors) {
        if (loading) return;
        loading = true;
        act.runAsync(() -> api.call("/api/messages", null, true), result -> {
            loading = false;
            JSONArray arr = result.optJSONArray("conversations");
            if (arr != null) {
                conversations = arr;
                act.setUnreadCount(countUnread(arr));
                if (isInInbox() && listHost != null) paintConversations(act.palette());
            }
        }, showErrors, () -> loading = false);
    }

    private void paintPeople(ThemePalette t) {
        if (peopleHost == null) return;
        peopleHost.removeAllViews();
        String q = inboxQuery.trim().replaceFirst("^@+", "").toLowerCase();
        String myHandle = api.user().optString("handle").toLowerCase();
        int shown = 0;
        for (int i = 0; i < people.length(); i++) {
            JSONObject u = people.optJSONObject(i);
            if (u == null) continue;
            String h = u.optString("handle").toLowerCase();
            String n = u.optString("name", h);
            if (h.equals(myHandle)) continue;
            if (!q.isEmpty() && !h.contains(q) && !n.toLowerCase().contains(q)) continue;

            LinearLayout chip = UiKit.col(act);
            chip.setGravity(Gravity.CENTER_HORIZONTAL);
            int pad = ThemePalette.dp(act, 12);
            chip.setPadding(pad, ThemePalette.dp(act, 12), pad, ThemePalette.dp(act, 10));
            chip.setBackground(t.ripple(act, t.surface, t.outline, 0.8f, 20));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ThemePalette.dp(act, 92), -2);
            lp.setMargins(0, 0, ThemePalette.dp(act, 10), 0);
            chip.setLayoutParams(lp);

            UiKit.AvatarView av = new UiKit.AvatarView(act);
            av.bind(act, u.optString("avatar"), n, t, u.optBoolean("verified"));
            int avSize = ThemePalette.dp(act, 44);
            chip.addView(av, new LinearLayout.LayoutParams(avSize, avSize));

            TextView name = UiKit.label(act, n, 12.5f, t.ink, true);
            name.setMaxLines(1);
            name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            name.setPadding(0, ThemePalette.dp(act, 6), 0, 0);
            chip.addView(name);

            TextView handle = UiKit.label(act, "@" + h, 11f, t.muted, false);
            handle.setMaxLines(1);
            handle.setEllipsize(android.text.TextUtils.TruncateAt.END);
            chip.addView(handle);

            chip.setOnClickListener(v -> act.showUserProfileSheet(u, h, () -> openChat(h, u)));
            peopleHost.addView(chip);
            shown++;
            if (shown >= 15) break;
        }
        if (shown == 0) {
            peopleHost.addView(UiKit.label(act, q.isEmpty() ? "Загрузка профилей…" : "Нет совпадений по людям", 13, t.muted, false));
        }
    }

    private void paintConversations(ThemePalette t) {
        if (listHost == null) return;
        listHost.removeAllViews();
        String q = inboxQuery.trim().replaceFirst("^@+", "").toLowerCase();
        int count = 0;

        for (int i = 0; i < conversations.length(); i++) {
            JSONObject item = conversations.optJSONObject(i);
            if (item == null) continue;
            JSONObject u = item.optJSONObject("peer");
            if (u == null) continue;
            boolean blocked = item.optBoolean("blockedByMe");
            boolean unread = item.optBoolean("unread");
            if ("blocked".equals(filterMode) && !blocked) continue;
            if (!"blocked".equals(filterMode) && blocked) continue;
            if ("unread".equals(filterMode) && !unread) continue;

            String h = u.optString("handle");
            String n = u.optString("name", h);
            if (!q.isEmpty() && !h.toLowerCase().contains(q) && !n.toLowerCase().contains(q)) continue;

            LinearLayout card = UiKit.row(act);
            int p = ThemePalette.dp(act, 14);
            card.setPadding(p, p, p, p);
            card.setBackground(t.ripple(act, unread ? t.surfaceVariant : t.surface, unread ? t.accent : t.outline, unread ? 1.2f : 0.8f, 20));
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-1, -2);
            clp.setMargins(0, 0, 0, ThemePalette.dp(act, 10));
            card.setLayoutParams(clp);

            UiKit.AvatarView av = new UiKit.AvatarView(act);
            av.bind(act, u.optString("avatar"), n, t, "dlz10".equals(h) || u.optBoolean("verified"));
            int avSize = ThemePalette.dp(act, 50);
            LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(avSize, avSize);
            alp.setMargins(0, 0, ThemePalette.dp(act, 14), 0);
            card.addView(av, alp);

            LinearLayout mid = UiKit.col(act);
            LinearLayout top = UiKit.row(act);
            TextView title = UiKit.label(act, n, 16, t.ink, true);
            title.setMaxLines(1);
            title.setEllipsize(android.text.TextUtils.TruncateAt.END);
            top.addView(title, new LinearLayout.LayoutParams(0, -2, 1));

            JSONObject last = item.optJSONObject("last");
            String timeText = last != null && last.optLong("ts") > 0 ? shortDayTime(last.optLong("ts")) : "";
            TextView time = UiKit.label(act, timeText, 12, unread ? t.accent : t.muted, unread);
            top.addView(time);
            mid.addView(top);

            LinearLayout bot = UiKit.row(act);
            bot.setPadding(0, ThemePalette.dp(act, 4), 0, 0);
            String previewText;
            if (last == null) previewText = "Пока нет сообщений";
            else previewText = (last.optBoolean("mine") ? "Вы: " : "") + last.optString("text", "Фотография");
            TextView preview = UiKit.label(act, previewText, 13.5f, unread ? t.ink : t.muted, unread);
            preview.setMaxLines(1);
            preview.setEllipsize(android.text.TextUtils.TruncateAt.END);
            bot.addView(preview, new LinearLayout.LayoutParams(0, -2, 1));

            if (blocked) {
                bot.addView(UiKit.pill(act, "Блок", t.dangerContainer, t.danger));
            } else if (unread) {
                int uCount = Math.max(1, item.optInt("unreadCount", 1));
                TextView badge = UiKit.pill(act, String.valueOf(uCount), t.accent, t.onAccent);
                bot.addView(badge);
            }
            mid.addView(bot);
            card.addView(mid, new LinearLayout.LayoutParams(0, -2, 1));

            card.setOnClickListener(v -> openChat(h, u));
            listHost.addView(card);
            count++;
        }

        if (count == 0) {
            LinearLayout empty = UiKit.card(act, t);
            empty.setGravity(Gravity.CENTER_HORIZONTAL);
            String msg = "unread".equals(filterMode) ? "Непрочитанных диалогов нет"
                    : "blocked".equals(filterMode) ? "Заблокированных пользователей нет"
                    : "Пока нет диалогов. Выберите человека сверху или введите @юзернейм — до первого ответа доступны 3 сообщения.";
            TextView et = UiKit.label(act, msg, 14, t.muted, false);
            et.setGravity(Gravity.CENTER);
            et.setPadding(ThemePalette.dp(act, 8), ThemePalette.dp(act, 12), ThemePalette.dp(act, 8), ThemePalette.dp(act, 12));
            empty.addView(et);
            listHost.addView(empty);
        }
    }

    void openChat(String handle, JSONObject knownPeer) {
        if (!peer.equals(handle)) {
            imageDraft = null;
            replyTo = "";
            replyPreview = "";
            draftId = UUID.randomUUID().toString();
            chat = new JSONObject();
            lastPaintedSig = "";
            bubbleViews.clear();
        }
        peer = handle;
        ThemePalette t = act.palette();

        // Build full-screen Telegram-like chat layout without bottom navigation tabs
        act.buildRawShell("chat");
        LinearLayout shell = act.shellHost();

        // Top Bar
        LinearLayout bar = UiKit.row(act);
        bar.setBackgroundColor(t.surface);
        bar.setPadding(ThemePalette.dp(act, 8), ThemePalette.dp(act, 10), ThemePalette.dp(act, 10), ThemePalette.dp(act, 10));

        FrameLayout backWrap = new FrameLayout(act);
        int btnSz = ThemePalette.dp(act, 42);
        backWrap.setBackground(t.ripple(act, 0, 0, 0, 21));
        Glyph backIcon = new Glyph(act, "back", t.ink);
        int icSz = ThemePalette.dp(act, 22);
        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(icSz, icSz, Gravity.CENTER);
        backWrap.addView(backIcon, blp);
        backWrap.setOnClickListener(v -> showInbox());
        bar.addView(backWrap, new LinearLayout.LayoutParams(btnSz, btnSz));

        LinearLayout peerBtn = UiKit.row(act);
        peerBtn.setBackground(t.ripple(act, 0, 0, 0, 16));
        peerBtn.setPadding(ThemePalette.dp(act, 6), ThemePalette.dp(act, 4), ThemePalette.dp(act, 8), ThemePalette.dp(act, 4));

        headerAvatar = new UiKit.AvatarView(act);
        String pName = knownPeer != null ? knownPeer.optString("name", handle) : handle;
        String pAv = knownPeer != null ? knownPeer.optString("avatar", "") : "";
        headerAvatar.bind(act, pAv, pName, t, "dlz10".equals(handle));
        int avSz = ThemePalette.dp(act, 40);
        LinearLayout.LayoutParams avLp = new LinearLayout.LayoutParams(avSz, avSz);
        avLp.setMargins(0, 0, ThemePalette.dp(act, 10), 0);
        peerBtn.addView(headerAvatar, avLp);

        LinearLayout meta = UiKit.col(act);
        headerTitle = UiKit.label(act, pName, 16.5f, t.ink, true);
        headerTitle.setMaxLines(1);
        headerTitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
        meta.addView(headerTitle);

        headerSub = UiKit.label(act, "@" + handle + " · загрузка…", 12, t.muted, false);
        headerSub.setMaxLines(1);
        meta.addView(headerSub);
        peerBtn.addView(meta, new LinearLayout.LayoutParams(0, -2, 1));
        peerBtn.setOnClickListener(v -> openChatMenuOrProfile(true));
        bar.addView(peerBtn, new LinearLayout.LayoutParams(0, -2, 1));

        FrameLayout menuWrap = new FrameLayout(act);
        menuWrap.setBackground(t.ripple(act, 0, 0, 0, 21));
        menuWrap.addView(new Glyph(act, "more", t.ink), new FrameLayout.LayoutParams(icSz, icSz, Gravity.CENTER));
        menuWrap.setOnClickListener(v -> openChatMenuOrProfile(false));
        bar.addView(menuWrap, new LinearLayout.LayoutParams(btnSz, btnSz));

        shell.addView(bar);

        View div = new View(act);
        div.setBackgroundColor(t.outline);
        shell.addView(div, new LinearLayout.LayoutParams(-1, 1));

        // Scrollable chat log
        chatScroll = new ScrollView(act);
        chatScroll.setFillViewport(true);
        chatScroll.setBackgroundColor(t.background);
        chatLog = UiKit.col(act);
        chatLog.setPadding(ThemePalette.dp(act, 12), ThemePalette.dp(act, 12), ThemePalette.dp(act, 12), ThemePalette.dp(act, 12));
        chatScroll.addView(chatLog);
        shell.addView(chatScroll, new LinearLayout.LayoutParams(-1, 0, 1));

        // Bottom composer area
        LinearLayout composerDock = UiKit.col(act);
        composerDock.setBackgroundColor(t.surface);
        View topLine = new View(act);
        topLine.setBackgroundColor(t.outline);
        composerDock.addView(topLine, new LinearLayout.LayoutParams(-1, 1));

        chatLimitBanner = UiKit.label(act, "", 12, t.muted, false);
        chatLimitBanner.setPadding(ThemePalette.dp(act, 14), ThemePalette.dp(act, 6), ThemePalette.dp(act, 14), 0);
        chatLimitBanner.setVisibility(View.GONE);
        composerDock.addView(chatLimitBanner);

        draftBanner = UiKit.row(act);
        draftBanner.setPadding(ThemePalette.dp(act, 14), ThemePalette.dp(act, 8), ThemePalette.dp(act, 14), ThemePalette.dp(act, 4));
        draftBanner.setVisibility(View.GONE);
        composerDock.addView(draftBanner);

        LinearLayout inputRow = UiKit.row(act);
        inputRow.setPadding(ThemePalette.dp(act, 10), ThemePalette.dp(act, 8), ThemePalette.dp(act, 10), ThemePalette.dp(act, 10));

        FrameLayout photoWrap = new FrameLayout(act);
        photoWrap.setBackground(t.ripple(act, t.surfaceVariant, 0, 0, 22));
        photoWrap.addView(new Glyph(act, "photo", t.accent), new FrameLayout.LayoutParams(icSz, icSz, Gravity.CENTER));
        photoWrap.setOnClickListener(v -> act.launchPhotoPicker());
        int cBtn = ThemePalette.dp(act, 44);
        LinearLayout.LayoutParams pBtnLp = new LinearLayout.LayoutParams(cBtn, cBtn);
        pBtnLp.setMargins(0, 0, ThemePalette.dp(act, 8), 0);
        inputRow.addView(photoWrap, pBtnLp);

        composer = new EditText(act);
        composer.setHint("Сообщение…");
        composer.setTextColor(t.ink);
        composer.setHintTextColor(t.muted);
        composer.setTextSize(15.5f);
        composer.setMaxLines(4);
        composer.setFilters(new InputFilter[]{new InputFilter.LengthFilter(2000)});
        composer.setBackground(t.bordered(act, t.surfaceVariant, t.outline, 0.8f, 22));
        composer.setPadding(ThemePalette.dp(act, 14), ThemePalette.dp(act, 10), ThemePalette.dp(act, 14), ThemePalette.dp(act, 10));
        composer.setText(drafts.containsKey(peer) ? drafts.get(peer) : "");
        inputRow.addView(composer, new LinearLayout.LayoutParams(0, -2, 1));

        FrameLayout sendWrap = new FrameLayout(act);
        sendWrap.addView(new Glyph(act, "send", t.onAccent), new FrameLayout.LayoutParams(icSz, icSz, Gravity.CENTER));
        sendWrap.setOnClickListener(v -> send());
        sendBtn = sendWrap;
        LinearLayout.LayoutParams sBtnLp = new LinearLayout.LayoutParams(cBtn, cBtn);
        sBtnLp.setMargins(ThemePalette.dp(act, 8), 0, 0, 0);
        inputRow.addView(sendWrap, sBtnLp);

        composerDock.addView(inputRow);
        shell.addView(composerDock);

        composer.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void afterTextChanged(Editable s) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {
                drafts.put(peer, s.toString());
                updateSendVisual(t);
                if (!sending) {
                    draftId = UUID.randomUUID().toString();
                    if (chat.optInt("sequence") > 0 && System.currentTimeMillis() - lastTyping > 3000) {
                        lastTyping = System.currentTimeMillis();
                        final String target = peer;
                        final boolean active = s.toString().trim().length() > 0;
                        act.runSilent(() -> api.call("/api/messages", new JSONObject().put("action", "typing").put("peer", target).put("active", active), true));
                    }
                }
            }
        });

        updateDraftBanner(t);
        updateSendVisual(t);
        loadChat(true);
    }

    private void loadChat(boolean initial) {
        if (loading) return;
        loading = true;
        final String target = peer;
        act.runAsync(() -> api.call("/api/messages?peer=" + Uri.encode(target), null, true), result -> {
            loading = false;
            if (!isInChat() || !peer.equals(target)) return;
            chat = result;
            paintChat(initial);
        }, initial, () -> loading = false);
    }

    private void paintChat(boolean forceScrollBottom) {
        ThemePalette t = act.palette();
        JSONObject peerObj = chat.optJSONObject("peer");
        if (peerObj != null) {
            String pName = peerObj.optString("name", peer);
            headerTitle.setText(pName);
            headerAvatar.bind(act, peerObj.optString("avatar", ""), pName, t, "dlz10".equals(peer));
        }

        // Subtitle in header
        boolean typing = chat.optBoolean("typing");
        boolean locked = isLocked();
        String sub;
        if (typing) {
            sub = "печатает…";
            headerSub.setTextColor(t.accent);
        } else if (chat.optBoolean("blockedByMe")) {
            sub = "вы заблокировали";
            headerSub.setTextColor(t.danger);
        } else if (chat.optBoolean("blockedByPeer") || chat.optBoolean("privacyLocked")) {
            sub = "переписка ограничена";
            headerSub.setTextColor(t.danger);
        } else if (!chat.optBoolean("unlimited") && !chat.isNull("remaining")) {
            sub = "@" + peer + " · осталось " + chat.optInt("remaining") + "/3";
            headerSub.setTextColor(t.muted);
        } else {
            sub = "@" + peer;
            headerSub.setTextColor(t.muted);
        }
        headerSub.setText(sub);

        // Limit banner only when restricted or waiting for first reply
        if (locked) {
            chatLimitBanner.setVisibility(View.VISIBLE);
            chatLimitBanner.setTextColor(t.danger);
            chatLimitBanner.setText(chat.optBoolean("blockedByMe") ? "Вы заблокировали этого пользователя."
                    : (chat.optBoolean("blockedByPeer") || chat.optBoolean("privacyLocked")) ? "Собеседник ограничил входящие сообщения."
                    : "Отправлены 3 сообщения. Дождитесь первого ответа.");
        } else if (!chat.optBoolean("unlimited") && chat.isNull("remaining") && chat.optInt("sequence") > 0) {
            chatLimitBanner.setVisibility(View.VISIBLE);
            chatLimitBanner.setTextColor(t.accent);
            chatLimitBanner.setText("Ответьте собеседнику, чтобы открыть общение без лимита.");
        } else {
            chatLimitBanner.setVisibility(View.GONE);
        }

        updateSendVisual(t);

        JSONArray msgs = chat.optJSONArray("messages");
        int peerRead = chat.optInt("peerReadSequence");
        boolean hasOlder = chat.optBoolean("hasOlder");
        StringBuilder sig = new StringBuilder();
        sig.append(peerRead).append('|').append(hasOlder).append('|');
        if (msgs != null) {
            for (int i = 0; i < msgs.length(); i++) {
                JSONObject m = msgs.optJSONObject(i);
                if (m != null) sig.append(m.optString("id")).append(':');
            }
        }

        if (!sig.toString().equals(lastPaintedSig)) {
            boolean atBottom = forceScrollBottom || chatLog.getChildCount() == 0
                    || (chatScroll.getChildAt(0).getHeight() - chatScroll.getScrollY() - chatScroll.getHeight() < ThemePalette.dp(act, 120));
            lastPaintedSig = sig.toString();
            chatLog.removeAllViews();
            bubbleViews.clear();

            if (hasOlder && msgs != null && msgs.length() > 0) {
                int firstSeq = msgs.optJSONObject(0).optInt("sequence");
                TextView olderBtn = UiKit.btn(act, t, "Загрузить предыдущие сообщения", t.surfaceVariant, t.ink, t.outline, () -> loadOlder(firstSeq));
                LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(-1, -2);
                olp.setMargins(0, 0, 0, ThemePalette.dp(act, 12));
                chatLog.addView(olderBtn, olp);
            }

            if (msgs == null || msgs.length() == 0) {
                LinearLayout empty = UiKit.card(act, t);
                empty.setGravity(Gravity.CENTER_HORIZONTAL);
                TextView t1 = UiKit.label(act, "Начните переписку с @" + peer, 16, t.ink, true);
                t1.setPadding(0, ThemePalette.dp(act, 8), 0, ThemePalette.dp(act, 4));
                empty.addView(t1);
                TextView t2 = UiKit.label(act, "До первого ответа доступны 3 сообщения. После ответа — без ограничений.", 13.5f, t.muted, false);
                t2.setGravity(Gravity.CENTER);
                empty.addView(t2);
                chatLog.addView(empty);
            } else {
                String lastDay = "";
                for (int i = 0; i < msgs.length(); i++) {
                    JSONObject m = msgs.optJSONObject(i);
                    if (m == null) continue;
                    String day = dayLabel(m.optLong("ts"));
                    if (!day.equals(lastDay)) {
                        lastDay = day;
                        LinearLayout dayWrap = UiKit.row(act);
                        dayWrap.setGravity(Gravity.CENTER);
                        dayWrap.setPadding(0, ThemePalette.dp(act, 8), 0, ThemePalette.dp(act, 10));
                        dayWrap.addView(UiKit.pill(act, day, t.surfaceVariant, t.muted));
                        chatLog.addView(dayWrap);
                    }
                    chatLog.addView(buildBubbleRow(m, t, peerRead));
                }
            }
            if (atBottom) chatScroll.post(() -> chatScroll.fullScroll(View.FOCUS_DOWN));
        }

        int seq = chat.optInt("sequence");
        if (seq > 0) {
            final String target = peer;
            act.runSilent(() -> api.call("/api/messages", new JSONObject().put("action", "read").put("peer", target).put("sequence", seq), true));
        }
    }

    private View buildBubbleRow(JSONObject m, ThemePalette t, int peerRead) {
        boolean mine = m.optBoolean("mine");
        String id = m.optString("id");
        DisplayMetrics dm = act.getResources().getDisplayMetrics();
        int maxW = Math.round(dm.widthPixels * 0.78f);

        LinearLayout outer = UiKit.row(act);
        outer.setGravity(mine ? Gravity.END : Gravity.START);
        LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(-1, -2);
        olp.setMargins(0, ThemePalette.dp(act, 2), 0, ThemePalette.dp(act, 6));
        outer.setLayoutParams(olp);

        LinearLayout bubble = UiKit.col(act);
        bubble.setMinimumWidth(ThemePalette.dp(act, 96));
        int bg = mine ? t.container : t.surface;
        int fg = mine ? t.onContainer : t.ink;
        int stroke = mine ? 0 : t.outline;
        bubble.setBackground(t.bubbleBg(act, bg, stroke, 18, 18, mine ? 5 : 18, mine ? 18 : 5));
        bubble.setPadding(ThemePalette.dp(act, 13), ThemePalette.dp(act, 9), ThemePalette.dp(act, 13), ThemePalette.dp(act, 8));

        // Quoted Reply
        JSONObject quote = m.optJSONObject("reply");
        if (quote != null) {
            LinearLayout qBox = UiKit.row(act);
            qBox.setBackground(t.rounded(act, mine ? 0x1F000000 : t.surfaceVariant, 10));
            qBox.setPadding(ThemePalette.dp(act, 8), ThemePalette.dp(act, 6), ThemePalette.dp(act, 8), ThemePalette.dp(act, 6));
            View bar = new View(act);
            bar.setBackground(t.rounded(act, t.accent, 2));
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ThemePalette.dp(act, 3), -1);
            blp.setMargins(0, 0, ThemePalette.dp(act, 8), 0);
            qBox.addView(bar, blp);

            LinearLayout qCopy = UiKit.col(act);
            qCopy.addView(UiKit.label(act, quote.optBoolean("mine") ? "Вы" : "@" + peer, 11.5f, t.accent, true));
            TextView qText = UiKit.label(act, quote.optString("text", "Фотография"), 12.5f, t.muted, false);
            qText.setMaxLines(2);
            qText.setEllipsize(android.text.TextUtils.TruncateAt.END);
            qCopy.addView(qText);
            qBox.addView(qCopy);
            qBox.setOnClickListener(v -> jumpToMessage(quote.optString("id")));
            LinearLayout.LayoutParams qlp = new LinearLayout.LayoutParams(-1, -2);
            qlp.setMargins(0, 0, 0, ThemePalette.dp(act, 6));
            bubble.addView(qBox, qlp);
        }

        // Cached Chat Image
        if (m.has("image")) {
            ImageView iv = new ImageView(act);
            iv.setAdjustViewBounds(true);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setBackground(t.rounded(act, t.surfaceVariant, 14));
            iv.setClipToOutline(true);
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(Math.min(maxW - ThemePalette.dp(act, 26), ThemePalette.dp(act, 260)), ThemePalette.dp(act, 190));
            ilp.setMargins(0, 0, 0, ThemePalette.dp(act, 6));
            bubble.addView(iv, ilp);

            final String cacheKey = "chatimg:" + id;
            Bitmap cached = ImageLoader.cached(cacheKey);
            if (cached != null && !cached.isRecycled()) {
                iv.setImageBitmap(cached);
                iv.setOnClickListener(v -> UiKit.showFullscreenImage(act, t, cached, "Фото из диалога"));
            } else {
                final String target = peer;
                act.runAsync(() -> api.call("/api/messages?peer=" + Uri.encode(target) + "&image=" + Uri.encode(id), null, true), res -> {
                    String data = res.getJSONObject("image").getString("data");
                    Bitmap bmp = ImageLoader.decodeDataUrl(data, 1280);
                    if (bmp == null) return;
                    ImageLoader.putMemory(cacheKey, bmp);
                    if (iv.isAttachedToWindow()) {
                        iv.setImageBitmap(bmp);
                        iv.setOnClickListener(v -> UiKit.showFullscreenImage(act, t, bmp, "Фото из диалога"));
                    }
                }, false);
            }
        }

        // Message body
        String msgText = m.optString("text", "").trim();
        if (!msgText.isEmpty()) {
            TextView body = UiKit.label(act, msgText, 15.5f, fg, false);
            body.setMaxWidth(maxW - ThemePalette.dp(act, 26));
            body.setLineSpacing(ThemePalette.dp(act, 2), 1f);
            bubble.addView(body);
        }

        // Footer: Time + Checkmarks
        LinearLayout foot = UiKit.row(act);
        foot.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        foot.setPadding(0, ThemePalette.dp(act, 4), 0, 0);
        String timeStr = DateFormat.format("HH:mm", m.optLong("ts")).toString();
        foot.addView(UiKit.label(act, timeStr, 11f, t.muted, false));

        if (mine) {
            boolean read = m.optInt("sequence") <= peerRead;
            Glyph tick = new Glyph(act, read ? "double_check" : "check", read ? t.accent : t.muted);
            int ts = ThemePalette.dp(act, 14);
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(ts, ts);
            tlp.setMargins(ThemePalette.dp(act, 5), 0, 0, 0);
            foot.addView(tick, tlp);
        }
        bubble.addView(foot);

        View.OnClickListener menuClick = v -> showBubbleMenu(m, t);
        bubble.setOnClickListener(menuClick);
        bubble.setOnLongClickListener(v -> {
            showBubbleMenu(m, t);
            return true;
        });

        bubbleViews.put(id, outer);
        outer.addView(bubble, new LinearLayout.LayoutParams(-2, -2));
        return outer;
    }

    private void jumpToMessage(String id) {
        View target = bubbleViews.get(id);
        if (target == null) {
            act.notice("Сообщение выше в истории. Нажмите «Загрузить предыдущие».");
            return;
        }
        chatScroll.smoothScrollTo(0, Math.max(0, target.getTop() - ThemePalette.dp(act, 24)));
    }

    private void showBubbleMenu(JSONObject m, ThemePalette t) {
        LinearLayout body = UiKit.col(act);
        Dialog d = UiKit.bottomSheet(act, t, "Сообщение", body);
        body.addView(UiKit.sheetAction(act, t, "Ответить", t.accent, () -> {
            replyTo = m.optString("id");
            String txt = m.optString("text", "").trim();
            replyPreview = txt.isEmpty() ? "Фотография" : txt;
            draftId = UUID.randomUUID().toString();
            updateDraftBanner(t);
            if (composer != null) composer.requestFocus();
        }, d));
        String txt = m.optString("text", "").trim();
        if (!txt.isEmpty()) {
            body.addView(UiKit.sheetAction(act, t, "Копировать текст", t.ink, () -> UiKit.copy(act, "Сообщение", txt, "Текст скопирован"), d));
        }
        JSONObject q = m.optJSONObject("reply");
        if (q != null) {
            body.addView(UiKit.sheetAction(act, t, "Перейти к цитируемому", t.ink, () -> jumpToMessage(q.optString("id")), d));
        }
        d.show();
    }

    private void openChatMenuOrProfile(boolean directProfile) {
        ThemePalette t = act.palette();
        JSONObject peerObj = chat.optJSONObject("peer");
        if (directProfile) {
            act.showUserProfileSheet(peerObj, peer, null);
            return;
        }
        LinearLayout body = UiKit.col(act);
        Dialog d = UiKit.bottomSheet(act, t, "@" + peer, body);
        body.addView(UiKit.sheetAction(act, t, "Открыть профиль @" + peer, t.ink, () -> act.showUserProfileSheet(peerObj, peer, null), d));
        boolean blocked = chat.optBoolean("blockedByMe");
        body.addView(UiKit.sheetAction(act, t, blocked ? "Разблокировать" : "Заблокировать", blocked ? t.success : t.danger, this::toggleBlock, d));
        d.show();
    }

    private void loadOlder(int seq) {
        final String target = peer;
        act.runAsync(() -> api.call("/api/messages?peer=" + Uri.encode(target) + "&before=" + seq, null, true), result -> {
            if (!isInChat() || !peer.equals(target)) return;
            JSONArray oldMsgs = result.optJSONArray("messages");
            JSONArray curMsgs = chat.optJSONArray("messages");
            if (oldMsgs == null || oldMsgs.length() == 0) return;
            JSONArray merged = new JSONArray();
            for (int i = 0; i < oldMsgs.length(); i++) merged.put(oldMsgs.opt(i));
            if (curMsgs != null) for (int i = 0; i < curMsgs.length(); i++) merged.put(curMsgs.opt(i));
            chat.put("messages", merged);
            chat.put("hasOlder", result.optBoolean("hasOlder"));
            lastPaintedSig = "";
            paintChat(false);
        }, true);
    }

    private boolean isLocked() {
        return chat.optBoolean("blockedByMe") || chat.optBoolean("blockedByPeer") || chat.optBoolean("privacyLocked")
                || (!chat.optBoolean("unlimited") && !chat.isNull("remaining") && chat.optInt("remaining") == 0);
    }

    private void updateSendVisual(ThemePalette t) {
        if (composer == null || sendBtn == null) return;
        boolean locked = isLocked();
        composer.setEnabled(!locked && !sending);
        boolean ready = !locked && !sending && (composer.getText().toString().trim().length() > 0 || imageDraft != null);
        sendBtn.setEnabled(ready);
        sendBtn.setBackground(t.ripple(act, ready ? t.accent : t.surfaceVariant, 0, 0, 22));
        sendBtn.setAlpha(ready ? 1f : 0.45f);
    }

    private void updateDraftBanner(ThemePalette t) {
        if (draftBanner == null) return;
        draftBanner.removeAllViews();
        if (imageDraft == null && replyTo.isEmpty()) {
            draftBanner.setVisibility(View.GONE);
            return;
        }
        draftBanner.setVisibility(View.VISIBLE);
        draftBanner.setBackground(t.rounded(act, t.surfaceVariant, 14));

        if (imageDraft != null) {
            ImageView thumb = new ImageView(act);
            thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
            Bitmap bmp = ImageLoader.decodeDataUrl(imageDraft.optString("data"), 256);
            if (bmp != null) thumb.setImageBitmap(bmp);
            thumb.setClipToOutline(true);
            thumb.setBackground(t.rounded(act, t.outline, 8));
            int sz = ThemePalette.dp(act, 40);
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(sz, sz);
            tlp.setMargins(0, 0, ThemePalette.dp(act, 10), 0);
            draftBanner.addView(thumb, tlp);
        }

        LinearLayout copy = UiKit.col(act);
        if (!replyTo.isEmpty()) {
            copy.addView(UiKit.label(act, "Ответ на сообщение", 12, t.accent, true));
            TextView rp = UiKit.label(act, replyPreview, 13, t.muted, false);
            rp.setMaxLines(1);
            rp.setEllipsize(android.text.TextUtils.TruncateAt.END);
            copy.addView(rp);
        } else {
            copy.addView(UiKit.label(act, "Фотография готова к отправке", 13, t.ink, true));
        }
        draftBanner.addView(copy, new LinearLayout.LayoutParams(0, -2, 1));

        FrameLayout close = new FrameLayout(act);
        int cs = ThemePalette.dp(act, 34);
        close.setBackground(t.ripple(act, 0, 0, 0, 17));
        close.addView(new Glyph(act, "close", t.muted), new FrameLayout.LayoutParams(ThemePalette.dp(act, 18), ThemePalette.dp(act, 18), Gravity.CENTER));
        close.setOnClickListener(v -> {
            imageDraft = null;
            replyTo = "";
            replyPreview = "";
            draftId = UUID.randomUUID().toString();
            updateDraftBanner(t);
            updateSendVisual(t);
        });
        draftBanner.addView(close, new LinearLayout.LayoutParams(cs, cs));
    }

    private void send() {
        if (sending || composer == null || !composer.isEnabled()) return;
        String text = composer.getText().toString();
        if (text.trim().isEmpty() && imageDraft == null) return;
        ThemePalette t = act.palette();
        sending = true;
        updateSendVisual(t);

        final JSONObject img = imageDraft;
        final String rep = replyTo, id = draftId, target = peer;
        act.runAsync(() -> {
            JSONObject body = new JSONObject().put("action", "send").put("peer", target).put("id", id).put("text", text);
            if (img != null) body.put("image", img);
            if (!rep.isEmpty()) body.put("replyTo", rep);
            return api.call("/api/messages", body, true);
        }, result -> {
            sending = false;
            if (text.equals(drafts.get(target))) drafts.remove(target);
            if (!isInChat() || !peer.equals(target)) return;
            chat = result;
            composer.setText("");
            imageDraft = null;
            replyTo = "";
            replyPreview = "";
            draftId = UUID.randomUUID().toString();
            updateDraftBanner(act.palette());
            paintChat(true);
        }, true, () -> {
            sending = false;
            updateSendVisual(act.palette());
        });
    }

    private void toggleBlock() {
        ThemePalette t = act.palette();
        boolean blocked = !chat.optBoolean("blockedByMe");
        LinearLayout body = UiKit.col(act);
        Dialog d = UiKit.bottomSheet(act, t, blocked ? "Заблокировать @" + peer + "?" : "Разблокировать @" + peer + "?", body);
        TextView desc = UiKit.label(act, blocked ? "Новые сообщения в обе стороны будут запрещены, но история сохранится." : "Собеседник снова сможет писать вам.", 14, t.muted, false);
        desc.setPadding(0, 0, 0, ThemePalette.dp(act, 14));
        body.addView(desc);
        body.addView(UiKit.sheetAction(act, t, blocked ? "Заблокировать" : "Разблокировать", blocked ? t.danger : t.success, () -> {
            final String target = peer;
            act.runAsync(() -> api.call("/api/messages", new JSONObject().put("action", "block").put("peer", target).put("blocked", blocked), true),
                    res -> {
                        if (isInChat() && peer.equals(target)) {
                            chat = res;
                            paintChat(false);
                        }
                    }, true);
        }, d));
        d.show();
    }

    void handlePickedImage(Uri uri) {
        act.runAsync(() -> {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            try (InputStream input = act.getContentResolver().openInputStream(uri)) {
                BitmapFactory.decodeStream(input, null, bounds);
            }
            if (bounds.outWidth < 1 || bounds.outHeight < 1 || (long) bounds.outWidth * bounds.outHeight > 50000000) {
                throw new Exception("Слишком большое изображение");
            }
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = 1;
            while (Math.max(bounds.outWidth, bounds.outHeight) / opts.inSampleSize > 1920) opts.inSampleSize *= 2;
            Bitmap bitmap;
            try (InputStream input = act.getContentResolver().openInputStream(uri)) {
                bitmap = BitmapFactory.decodeStream(input, null, opts);
            }
            if (bitmap == null) throw new Exception("Фотография не открылась");
            float scale = Math.min(1f, 1280f / Math.max(bitmap.getWidth(), bitmap.getHeight()));
            Bitmap scaled = Bitmap.createScaledBitmap(bitmap, Math.max(1, Math.round(bitmap.getWidth() * scale)), Math.max(1, Math.round(bitmap.getHeight() * scale)), true);
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            for (int q = 82; q >= 22; q -= 12) {
                output.reset();
                scaled.compress(Bitmap.CompressFormat.JPEG, q, output);
                if (output.size() < 134000) break;
            }
            if (output.size() > 134000) throw new Exception("Не удалось сжать фотографию");
            JSONObject photo = new JSONObject()
                    .put("data", "data:image/jpeg;base64," + Base64.encodeToString(output.toByteArray(), Base64.NO_WRAP))
                    .put("width", scaled.getWidth())
                    .put("height", scaled.getHeight());
            if (scaled != bitmap) scaled.recycle();
            bitmap.recycle();
            return photo;
        }, photo -> {
            imageDraft = photo;
            draftId = UUID.randomUUID().toString();
            ThemePalette t = act.palette();
            updateDraftBanner(t);
            updateSendVisual(t);
        }, true);
    }

    private String dayLabel(long ts) {
        if (ts <= 0) return "Недавно";
        Calendar msg = Calendar.getInstance();
        msg.setTimeInMillis(ts);
        Calendar now = Calendar.getInstance();
        if (sameDay(msg, now)) return "Сегодня";
        now.add(Calendar.DAY_OF_YEAR, -1);
        if (sameDay(msg, now)) return "Вчера";
        return DateFormat.format("d MMM yyyy", ts).toString();
    }

    private String shortDayTime(long ts) {
        Calendar msg = Calendar.getInstance();
        msg.setTimeInMillis(ts);
        Calendar now = Calendar.getInstance();
        if (sameDay(msg, now)) return DateFormat.format("HH:mm", ts).toString();
        now.add(Calendar.DAY_OF_YEAR, -1);
        if (sameDay(msg, now)) return "Вчера";
        return DateFormat.format("dd.MM", ts).toString();
    }

    private static boolean sameDay(Calendar a, Calendar b) {
        return a.get(Calendar.YEAR) == b.get(Calendar.YEAR) && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR);
    }
}
