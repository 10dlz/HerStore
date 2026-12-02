package xyz.dlz10.herstore;

import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/** Shared Material You UI components, circular AvatarView, bottom sheets, and image viewer. */
final class UiKit {
    static final class AvatarView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private Bitmap bitmap;
        private BitmapShader shader;
        private final Matrix matrix = new Matrix();
        private String letter = "?";
        private int bgColor;
        private int fgColor;
        private boolean verified;
        private int badgeFill;
        private String tagUrl;

        AvatarView(Context c) {
            super(c);
        }

        void bind(Context c, String avatarUrl, String displayName, ThemePalette t, boolean isVerified) {
            String src = displayName == null || displayName.trim().isEmpty() ? "?" : displayName.trim();
            this.letter = src.substring(0, 1).toUpperCase();
            this.bgColor = t.container;
            this.fgColor = t.onContainer;
            this.verified = isVerified;
            this.badgeFill = t.verified;
            String cleanUrl = avatarUrl == null ? "" : avatarUrl.trim();
            if (!cleanUrl.equals(tagUrl)) {
                tagUrl = cleanUrl;
                bitmap = null;
                shader = null;
                invalidate();
                if (!cleanUrl.isEmpty()) {
                    final String expected = cleanUrl;
                    ImageLoader.loadUrl(c, cleanUrl, 256, null, bmp -> {
                        if (!expected.equals(tagUrl) || bmp == null) return;
                        bitmap = bmp;
                        shader = new BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                        invalidate();
                    });
                }
            } else {
                invalidate();
            }
        }

        @Override
        protected void onDraw(Canvas c) {
            super.onDraw(c);
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            float side = Math.min(w, h);
            float cx = w * 0.5f, cy = h * 0.5f, r = side * 0.5f;

            paint.reset();
            paint.setFlags(Paint.ANTI_ALIAS_FLAG);
            if (bitmap != null && shader != null && !bitmap.isRecycled()) {
                float bw = bitmap.getWidth(), bh = bitmap.getHeight();
                float scale = Math.max(side / bw, side / bh);
                matrix.reset();
                matrix.setScale(scale, scale);
                matrix.postTranslate(cx - (bw * scale) * 0.5f, cy - (bh * scale) * 0.5f);
                shader.setLocalMatrix(matrix);
                paint.setShader(shader);
                c.drawCircle(cx, cy, r - 1f, paint);
                paint.setShader(null);
            } else {
                paint.setColor(bgColor);
                c.drawCircle(cx, cy, r - 1f, paint);
                textPaint.setColor(fgColor);
                textPaint.setTypeface(Typeface.DEFAULT_BOLD);
                textPaint.setTextAlign(Paint.Align.CENTER);
                textPaint.setTextSize(side * 0.42f);
                Paint.FontMetrics fm = textPaint.getFontMetrics();
                c.drawText(letter, cx, cy - (fm.ascent + fm.descent) * 0.5f, textPaint);
            }

            if (verified) {
                float vr = side * 0.19f;
                float vx = cx + r * 0.68f;
                float vy = cy + r * 0.68f;
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(Color.WHITE);
                c.drawCircle(vx, vy, vr + side * 0.03f, paint);
                paint.setColor(badgeFill);
                c.drawCircle(vx, vy, vr, paint);
                paint.setColor(Color.WHITE);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(Math.max(2f, side * 0.045f));
                paint.setStrokeCap(Paint.Cap.ROUND);
                c.drawLine(vx - vr * 0.38f, vy + vr * 0.05f, vx - vr * 0.08f, vy + vr * 0.36f, paint);
                c.drawLine(vx - vr * 0.08f, vy + vr * 0.36f, vx + vr * 0.42f, vy - vr * 0.30f, paint);
            }
        }
    }

    static LinearLayout col(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    static LinearLayout row(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    static TextView label(Context c, String value, float sizeSp, int color, boolean bold) {
        TextView tv = new TextView(c);
        tv.setText(value == null ? "" : value);
        tv.setTextSize(sizeSp);
        tv.setTextColor(color);
        if (bold) tv.setTypeface(Typeface.DEFAULT_BOLD);
        return tv;
    }

    static TextView pill(Context c, String text, int bg, int fg) {
        TextView tv = label(c, text, 11.5f, fg, true);
        int ph = ThemePalette.dp(c, 10), pv = ThemePalette.dp(c, 4);
        tv.setPadding(ph, pv, ph, pv);
        ThemePalette t = ThemePalette.load(c);
        tv.setBackground(t.rounded(c, bg, 50));
        return tv;
    }

    static TextView btn(Context c, ThemePalette t, String label, int bg, int fg, int stroke, Runnable onClick) {
        TextView tv = label(c, label, 14f, fg, true);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(ThemePalette.dp(c, 18), ThemePalette.dp(c, 12), ThemePalette.dp(c, 18), ThemePalette.dp(c, 12));
        tv.setMinimumHeight(ThemePalette.dp(c, 46));
        tv.setBackground(t.ripple(c, bg, stroke, stroke == 0 ? 0f : 1f, 22));
        if (onClick != null) tv.setOnClickListener(v -> onClick.run());
        return tv;
    }

    static LinearLayout card(Context c, ThemePalette t) {
        LinearLayout l = col(c);
        int p = ThemePalette.dp(c, 16);
        l.setPadding(p, p, p, p);
        l.setBackground(t.bordered(c, t.surface, t.outline, 0.8f, 22));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, 0, 0, ThemePalette.dp(c, 12));
        l.setLayoutParams(lp);
        return l;
    }

    static Dialog bottomSheet(Context c, ThemePalette t, String titleText, LinearLayout bodyOut) {
        Dialog d = new Dialog(c);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout root = col(c);
        root.setBackground(t.sheetBg(c, 28));
        int h = ThemePalette.dp(c, 18);
        root.setPadding(h, ThemePalette.dp(c, 10), h, ThemePalette.dp(c, 22));

        View handle = new View(c);
        handle.setBackground(t.rounded(c, t.outline, 4));
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(ThemePalette.dp(c, 38), ThemePalette.dp(c, 4));
        hlp.gravity = Gravity.CENTER_HORIZONTAL;
        hlp.setMargins(0, 0, 0, ThemePalette.dp(c, 14));
        root.addView(handle, hlp);

        if (titleText != null && !titleText.isEmpty()) {
            TextView title = label(c, titleText, 19, t.ink, true);
            title.setPadding(ThemePalette.dp(c, 4), 0, ThemePalette.dp(c, 4), ThemePalette.dp(c, 10));
            root.addView(title);
        }

        ScrollView scroll = new ScrollView(c);
        scroll.addView(bodyOut);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, -2));

        d.setContentView(root);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setGravity(Gravity.BOTTOM);
            w.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT);
        }
        return d;
    }

    static View sheetAction(Context c, ThemePalette t, String title, int color, Runnable action, Dialog dialog) {
        TextView tv = label(c, title, 15.5f, color, true);
        tv.setPadding(ThemePalette.dp(c, 14), ThemePalette.dp(c, 14), ThemePalette.dp(c, 14), ThemePalette.dp(c, 14));
        tv.setBackground(t.ripple(c, t.surfaceVariant, 0, 0, 16));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, 0, 0, ThemePalette.dp(c, 8));
        tv.setLayoutParams(lp);
        tv.setOnClickListener(v -> {
            dialog.dismiss();
            if (action != null) action.run();
        });
        return tv;
    }

    static void showFullscreenImage(Context c, ThemePalette t, Bitmap bmp, String caption) {
        Dialog d = new Dialog(c, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        LinearLayout root = col(c);
        root.setBackgroundColor(0xF508070B);
        int p = ThemePalette.dp(c, 16);
        LinearLayout top = row(c);
        top.setPadding(p, p, p, p);
        TextView cap = label(c, caption == null ? "" : caption, 15, 0xFFF2ECF9, true);
        top.addView(cap, new LinearLayout.LayoutParams(0, -2, 1));
        TextView close = label(c, "Закрыть", 14, t.accent, true);
        close.setPadding(ThemePalette.dp(c, 12), ThemePalette.dp(c, 8), ThemePalette.dp(c, 12), ThemePalette.dp(c, 8));
        close.setBackground(t.rounded(c, 0x33FFFFFF, 20));
        close.setOnClickListener(v -> d.dismiss());
        top.addView(close);
        root.addView(top);

        ImageView img = new ImageView(c);
        img.setAdjustViewBounds(true);
        img.setScaleType(ImageView.ScaleType.FIT_CENTER);
        img.setImageBitmap(bmp);
        img.setOnClickListener(v -> d.dismiss());
        root.addView(img, new LinearLayout.LayoutParams(-1, 0, 1));
        d.setContentView(root);
        d.show();
    }

    static View wrapChipsRow(Context c, View... chips) {
        HorizontalScrollView hsv = new HorizontalScrollView(c);
        hsv.setHorizontalScrollBarEnabled(false);
        LinearLayout r = row(c);
        for (View v : chips) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.setMargins(0, 0, ThemePalette.dp(c, 8), 0);
            r.addView(v, lp);
        }
        hsv.addView(r);
        return hsv;
    }

    static void copy(Context c, String label, String value, String toastMsg) {
        ClipboardManager cm = (ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText(label, value));
            Toast.makeText(c, toastMsg, Toast.LENGTH_SHORT).show();
        }
    }
}
