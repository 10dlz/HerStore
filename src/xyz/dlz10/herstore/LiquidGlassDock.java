package xyz.dlz10.herstore;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Floating Liquid Glass capsule navigation dock with spring morphing chromatic lens. */
final class LiquidGlassDock extends FrameLayout {
    interface OnTabSelect {
        void onSelect(int index);
    }

    static final class TabSpec {
        final String id, icon, label;
        final boolean withBadge;
        TabSpec(String id, String icon, String label, boolean withBadge) {
            this.id = id;
            this.icon = icon;
            this.label = label;
            this.withBadge = withBadge;
        }
    }

    private final ThemePalette t;
    private final TabSpec[] tabs;
    private final OnTabSelect onSelect;
    private final LinearLayout row;
    private final Glyph[] glyphs;
    private final TextView[] labels;
    private TextView unreadBadge;

    private final Paint dockBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dockBorderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint lensFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint lensSpecPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint lensChromaPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint lensSubGlowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF dockRect = new RectF();
    private final RectF lensRect = new RectF();
    private final Path tmpPath = new Path();

    private final Handler animHandler = new Handler(Looper.getMainLooper());
    private int activeIndex;
    private int previewIndex;
    private float pos;
    private float targetPos;
    private float velocity;
    private float lift;
    private float targetLift;
    private float liftVel;
    private long lastNs;
    private boolean dragging;
    private boolean animScheduled;
    private float downX;
    private boolean movedEnough;

    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            animScheduled = false;
            stepPhysics();
        }
    };

    LiquidGlassDock(Context c, ThemePalette t, TabSpec[] tabs, int initialIndex, int unreadCount, OnTabSelect onSelect) {
        super(c);
        this.t = t;
        this.tabs = tabs;
        this.onSelect = onSelect;
        this.activeIndex = Math.max(0, Math.min(tabs.length - 1, initialIndex));
        this.previewIndex = this.activeIndex;
        this.pos = this.activeIndex;
        this.targetPos = this.activeIndex;

        setWillNotDraw(false);
        setClipChildren(false);
        setClipToPadding(false);

        int padH = ThemePalette.dp(c, 6);
        int padV = ThemePalette.dp(c, 6);
        setPadding(padH, padV, padH, padV);

        row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setClipChildren(false);
        row.setClipToPadding(false);
        glyphs = new Glyph[tabs.length];
        labels = new TextView[tabs.length];

        for (int i = 0; i < tabs.length; i++) {
            TabSpec spec = tabs[i];
            LinearLayout cell = new LinearLayout(c);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(Gravity.CENTER);
            cell.setClipChildren(false);

            FrameLayout iconWrap = new FrameLayout(c);
            Glyph g = new Glyph(c, spec.icon, i == activeIndex ? t.accent : t.muted);
            glyphs[i] = g;
            int icSz = ThemePalette.dp(c, 21);
            iconWrap.addView(g, new FrameLayout.LayoutParams(icSz, icSz, Gravity.CENTER));

            if (spec.withBadge) {
                TextView badge = UiKit.label(c, unreadCount > 99 ? "99+" : String.valueOf(unreadCount), 9.5f, 0xFFFFFFFF, true);
                badge.setBackground(t.rounded(c, t.danger, 10));
                badge.setPadding(ThemePalette.dp(c, 5), ThemePalette.dp(c, 1), ThemePalette.dp(c, 5), ThemePalette.dp(c, 1));
                badge.setVisibility(unreadCount > 0 ? View.VISIBLE : View.GONE);
                FrameLayout.LayoutParams bLp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.END);
                bLp.setMargins(0, 0, ThemePalette.dp(c, 2), 0);
                iconWrap.addView(badge, bLp);
                unreadBadge = badge;
            }

            cell.addView(iconWrap, new LinearLayout.LayoutParams(ThemePalette.dp(c, 42), ThemePalette.dp(c, 26)));
            TextView lbl = UiKit.label(c, spec.label, 11f, i == activeIndex ? t.accent : t.muted, i == activeIndex);
            lbl.setMaxLines(1);
            lbl.setPadding(0, ThemePalette.dp(c, 2), 0, 0);
            labels[i] = lbl;
            cell.addView(lbl);

            row.addView(cell, new LinearLayout.LayoutParams(0, ThemePalette.dp(c, 52), 1));
        }

        addView(row, new FrameLayout.LayoutParams(-1, -2));
        setElevation(ThemePalette.dp(c, 14));
        setOutlineProvider(null);
    }

    void setUnreadCount(int count) {
        if (unreadBadge == null) return;
        unreadBadge.setVisibility(count > 0 ? View.VISIBLE : View.GONE);
        unreadBadge.setText(count > 99 ? "99+" : String.valueOf(count));
    }

    void setActiveTab(int index, boolean animate) {
        int clamped = clampIndex(index);
        if (clamped == activeIndex && Math.abs(targetPos - clamped) < 0.01f) return;
        activeIndex = clamped;
        previewIndex = clamped;
        targetPos = clamped;
        if (animate && isAttachedToWindow() && getWidth() > 0) {
            targetLift = 1f;
            ensureTick();
        } else {
            pos = clamped;
            velocity = 0f;
            lift = 0f;
            targetLift = 0f;
            updateIconColors();
            invalidate();
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(ticker);
        animScheduled = false;
        super.onDetachedFromWindow();
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent ev) {
        return true;
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        int count = tabs.length;
        float padH = getPaddingLeft();
        float innerW = Math.max(1f, getWidth() - padH - getPaddingRight());
        float slotW = innerW / count;

        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                dragging = true;
                movedEnough = false;
                downX = ev.getX();
                targetLift = 1f;
                int hitDown = clampIndex((int) ((ev.getX() - padH) / slotW));
                if (hitDown != previewIndex) {
                    previewIndex = hitDown;
                    updateIconColors();
                }
                ensureTick();
                return true;

            case MotionEvent.ACTION_MOVE:
                if (Math.abs(ev.getX() - downX) > ThemePalette.dp(getContext(), 7)) movedEnough = true;
                float rawPos = ((ev.getX() - padH) / slotW) - 0.5f;
                targetPos = Math.max(-0.18f, Math.min(count - 1 + 0.18f, rawPos));
                targetLift = 1f;
                if (movedEnough) {
                    pos = pos + (targetPos - pos) * 0.42f;
                    int near = clampIndex(Math.round(pos));
                    if (near != previewIndex) {
                        previewIndex = near;
                        updateIconColors();
                    }
                    invalidate();
                }
                ensureTick();
                return true;

            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                dragging = false;
                int chosen = movedEnough
                        ? clampIndex(Math.round(pos))
                        : clampIndex((int) ((ev.getX() - padH) / slotW));
                targetPos = chosen;
                targetLift = 1f;
                previewIndex = chosen;
                updateIconColors();
                ensureTick();
                if (ev.getActionMasked() == MotionEvent.ACTION_UP) {
                    activeIndex = chosen;
                    mainPostCommit(chosen);
                }
                return true;
        }
        return super.onTouchEvent(ev);
    }

    private void mainPostCommit(int idx) {
        animHandler.postDelayed(() -> {
            if (isAttachedToWindow() && onSelect != null) onSelect.onSelect(idx);
        }, 170);
    }

    private int clampIndex(int idx) {
        return Math.max(0, Math.min(tabs.length - 1, idx));
    }

    private void updateIconColors() {
        for (int i = 0; i < tabs.length; i++) {
            boolean sel = i == previewIndex;
            int col = sel ? t.accent : t.muted;
            glyphs[i].setIcon(tabs[i].icon, col, 0);
            labels[i].setTextColor(col);
            labels[i].setTypeface(sel ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            float sc = sel ? (1f + 0.08f * lift) : 1f;
            row.getChildAt(i).setScaleX(sc);
            row.getChildAt(i).setScaleY(sc);
        }
    }

    private void ensureTick() {
        if (!animScheduled) {
            animScheduled = true;
            lastNs = System.nanoTime();
            postOnAnimation(ticker);
        }
    }

    private void stepPhysics() {
        long now = System.nanoTime();
        float dt = Math.min(0.032f, Math.max(0.004f, (now - lastNs) / 1_000_000_000f));
        lastNs = now;

        // Position spring
        if (!dragging || !movedEnough) {
            float force = (targetPos - pos) * 320f - velocity * 24f;
            velocity += force * dt;
            pos += velocity * dt;
        }

        // Release swell once nearly settled
        if (!dragging && Math.abs(targetPos - pos) < 0.045f && Math.abs(velocity) < 0.25f) {
            targetLift = 0f;
        }

        // Lift spring
        float liftForce = (targetLift - lift) * 260f - liftVel * 22f;
        liftVel += liftForce * dt;
        lift = Math.max(0f, Math.min(1.18f, lift + liftVel * dt));

        updateIconColors();
        invalidate();

        boolean settled = !dragging
                && Math.abs(targetPos - pos) < 0.003f && Math.abs(velocity) < 0.01f
                && Math.abs(targetLift - lift) < 0.004f && Math.abs(liftVel) < 0.01f;
        if (settled) {
            pos = targetPos;
            lift = targetLift;
            velocity = 0f;
            liftVel = 0f;
            updateIconColors();
            invalidate();
        } else {
            animScheduled = true;
            postOnAnimation(ticker);
        }
    }

    @Override
    protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        Context ctx = getContext();

        // 1. Floating frosted glass capsule dock background
        dockRect.set(0, 0, w, h);
        float dockRadius = h * 0.5f;

        dockBgPaint.setStyle(Paint.Style.FILL);
        int bgColor = t.dark
                ? (t.amoled ? 0xEB131218 : 0xE61F1C29)
                : 0xEEFFFFFF;
        dockBgPaint.setColor(bgColor);
        dockBgPaint.setShadowLayer(ThemePalette.dp(ctx, 18), 0, ThemePalette.dp(ctx, 6), t.dark ? 0x99000000 : 0x331C1826);
        c.drawRoundRect(dockRect, dockRadius, dockRadius, dockBgPaint);
        dockBgPaint.clearShadowLayer();

        // Subtle glass rim gradient on outer capsule
        dockBorderPaint.setStyle(Paint.Style.STROKE);
        dockBorderPaint.setStrokeWidth(Math.max(1f, ThemePalette.dp(ctx, 1f)));
        dockBorderPaint.setShader(new LinearGradient(
                0, 0, 0, h,
                t.dark ? 0x45FFFFFF : 0xFFFFFFFF,
                t.dark ? 0x12FFFFFF : 0x30C8BFE0,
                Shader.TileMode.CLAMP
        ));
        c.drawRoundRect(dockRect, dockRadius, dockRadius, dockBorderPaint);
        dockBorderPaint.setShader(null);

        // 2. Liquid Glass Lens geometry (expands vertically outside dock + stretches horizontally with velocity!)
        float padH = getPaddingLeft();
        float padV = getPaddingTop();
        float innerW = w - padH - getPaddingRight();
        float slotW = innerW / tabs.length;

        float velStretch = Math.min(0.28f, Math.abs(velocity) * 0.028f);
        float lensCenterX = padH + (pos + 0.5f) * slotW;
        float baseLensW = slotW - ThemePalette.dp(ctx, 4);
        float lensW = baseLensW * (1f + 0.08f * lift + velStretch);
        float restLensH = h - padV * 2f;
        float swellV = ThemePalette.dp(ctx, 9.5f) * lift;
        float lensTop = padV - swellV;
        float lensBot = (h - padV) + swellV;
        float lensRadius = (lensBot - lensTop) * 0.5f;
        lensRect.set(lensCenterX - lensW * 0.5f, lensTop, lensCenterX + lensW * 0.5f, lensBot);

        // Soft tinted shadow when lifted
        if (lift > 0.02f) {
            lensSubGlowPaint.setStyle(Paint.Style.FILL);
            lensSubGlowPaint.setColor(Color.argb(Math.round(54 * Math.min(1f, lift)), 0, 0, 0));
            lensSubGlowPaint.setShadowLayer(ThemePalette.dp(ctx, 14 * lift), 0, ThemePalette.dp(ctx, 4 * lift), Color.argb(Math.round(90 * lift), 0, 0, 0));
            c.drawRoundRect(lensRect, lensRadius, lensRadius, lensSubGlowPaint);
            lensSubGlowPaint.clearShadowLayer();
        }

        // Translucent frosted interior of lens
        lensFillPaint.setStyle(Paint.Style.FILL);
        int restFill = t.dark ? 0x1EFFFFFF : 0x1A6747B8;
        int activeFill = t.dark ? 0x26FFFFFF : 0x24FFFFFF;
        lensFillPaint.setColor(blendColor(restFill, activeFill, Math.min(1f, lift)));
        c.drawRoundRect(lensRect, lensRadius, lensRadius, lensFillPaint);

        // Internal top specular dome shine
        lensSpecPaint.setStyle(Paint.Style.FILL);
        lensSpecPaint.setShader(new LinearGradient(
                lensRect.left, lensRect.top, lensRect.left, lensRect.bottom,
                new int[]{
                        Color.argb(Math.round(52 + 48 * lift), 255, 255, 255),
                        Color.argb(Math.round(8 + 10 * lift), 255, 255, 255),
                        Color.argb(Math.round(28 * lift), Color.red(t.accent), Color.green(t.accent), Color.blue(t.accent))
                },
                new float[]{0f, 0.55f, 1f},
                Shader.TileMode.CLAMP
        ));
        c.drawRoundRect(lensRect, lensRadius, lensRadius, lensSpecPaint);
        lensSpecPaint.setShader(null);

        // Prismatic Chromatic Dispersion Glass Rim (matches cyan + amber + violet refraction from video)
        if (lift > 0.01f) {
            int alpha = Math.min(255, Math.round(220 * lift));
            int[] chroma = new int[]{
                    Color.argb(alpha, 92, 225, 255),   // cyan
                    Color.argb(alpha, 255, 255, 255),  // bright white top gloss
                    Color.argb(alpha, 255, 166, 64),   // amber gold
                    Color.argb(alpha, 185, 128, 255),  // violet
                    Color.argb(alpha, 255, 152, 82),   // warm orange
                    Color.argb(alpha, 92, 225, 255)    // back to cyan
            };
            lensChromaPaint.setStyle(Paint.Style.STROKE);
            lensChromaPaint.setStrokeWidth(ThemePalette.dp(ctx, 1.5f + 0.8f * lift));
            lensChromaPaint.setShader(new SweepGradient(lensCenterX, (lensTop + lensBot) * 0.5f, chroma, null));
            c.drawRoundRect(lensRect, lensRadius, lensRadius, lensChromaPaint);
            lensChromaPaint.setShader(null);
        } else {
            // Subtle crisp inner highlight at rest (00:04)
            lensChromaPaint.setStyle(Paint.Style.STROKE);
            lensChromaPaint.setStrokeWidth(Math.max(1f, ThemePalette.dp(ctx, 0.9f)));
            lensChromaPaint.setShader(new LinearGradient(
                    0, lensRect.top, 0, lensRect.bottom,
                    t.dark ? 0x38FFFFFF : 0x55FFFFFF,
                    t.dark ? 0x0CFFFFFF : 0x186747B8,
                    Shader.TileMode.CLAMP
            ));
            c.drawRoundRect(lensRect, lensRadius, lensRadius, lensChromaPaint);
            lensChromaPaint.setShader(null);
        }

        super.onDraw(c);
    }

    private static int blendColor(int a, int b, float t) {
        int alpha = Math.round(Color.alpha(a) + (Color.alpha(b) - Color.alpha(a)) * t);
        int red = Math.round(Color.red(a) + (Color.red(b) - Color.red(a)) * t);
        int green = Math.round(Color.green(a) + (Color.green(b) - Color.green(a)) * t);
        int blue = Math.round(Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t);
        return Color.argb(alpha, red, green, blue);
    }
}
