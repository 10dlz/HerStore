package xyz.dlz10.herstore;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.util.TypedValue;

final class ThemePalette {
    static final String[] SEEDS = {"violet", "ocean", "lime", "blossom", "sage", "gold"};
    static final String[] SEED_NAMES = {"Фиалка", "Океан", "Лайм", "Роза", "Шалфей", "Золото"};
    static final String[] MODES = {"system", "light", "dark", "amoled"};
    static final String[] MODE_NAMES = {"Как в системе", "Светлая", "Тёмная", "AMOLED"};

    final String seed;
    final String mode;
    final boolean dark;
    final boolean amoled;
    final int background;
    final int surface;
    final int surfaceVariant;
    final int surfaceHighest;
    final int outline;
    final int ink;
    final int muted;
    final int accent;
    final int onAccent;
    final int container;
    final int onContainer;
    final int heroStart;
    final int heroEnd;
    final int success;
    final int successContainer;
    final int danger;
    final int dangerContainer;
    final int gold;
    final int verified;

    private ThemePalette(String seed, String mode, boolean dark, boolean amoled) {
        this.seed = seed;
        this.mode = mode;
        this.dark = dark;
        this.amoled = amoled;

        int lightAccent, darkAccent, lightContainer, darkContainer, lightOnCont, darkOnCont, hStart, hEnd;
        switch (seed) {
            case "ocean":
                lightAccent = 0xFF006782; darkAccent = 0xFF6CD3F5;
                lightContainer = 0xFFCDEEFB; darkContainer = 0xFF0E3947;
                lightOnCont = 0xFF00202A; darkOnCont = 0xFFCDEEFB;
                hStart = dark ? 0xFF0B2834 : 0xFF0D4E66; hEnd = dark ? 0xFF173D52 : 0xFF157699;
                break;
            case "lime":
                lightAccent = 0xFF4F6600; darkAccent = 0xFFBBE743;
                lightContainer = 0xFFE3F5AD; darkContainer = 0xFF2B380B;
                lightOnCont = 0xFF162000; darkOnCont = 0xFFE3F5AD;
                hStart = dark ? 0xFF1E280B : 0xFF425906; hEnd = dark ? 0xFF2D3C12 : 0xFF668714;
                break;
            case "blossom":
                lightAccent = 0xFF9C3D63; darkAccent = 0xFFFFB0CD;
                lightContainer = 0xFFFFD8E6; darkContainer = 0xFF4C1C30;
                lightOnCont = 0xFF3E081F; darkOnCont = 0xFFFFD8E6;
                hStart = dark ? 0xFF321623 : 0xFF7D274A; hEnd = dark ? 0xFF4B2135 : 0xFFB44973;
                break;
            case "sage":
                lightAccent = 0xFF236B48; darkAccent = 0xFF8BD8AC;
                lightContainer = 0xFFC5F2D6; darkContainer = 0xFF153826;
                lightOnCont = 0xFF042213; darkOnCont = 0xFFC5F2D6;
                hStart = dark ? 0xFF11291D : 0xFF1C573B; hEnd = dark ? 0xFF1D3F2E : 0xFF2F845A;
                break;
            case "gold":
                lightAccent = 0xFF8C5600; darkAccent = 0xFFFFBA57;
                lightContainer = 0xFFFFE1B8; darkContainer = 0xFF422A06;
                lightOnCont = 0xFF2E1A00; darkOnCont = 0xFFFFE1B8;
                hStart = dark ? 0xFF2B1C08 : 0xFF704200; hEnd = dark ? 0xFF422B0D : 0xFFA6680B;
                break;
            default:
                lightAccent = 0xFF6747B8; darkAccent = 0xFFD0BCFF;
                lightContainer = 0xFFEBDDFF; darkContainer = 0xFF3A2864;
                lightOnCont = 0xFF220956; darkOnCont = 0xFFEBDDFF;
                hStart = dark ? 0xFF23183C : 0xFF4D2F8B; hEnd = dark ? 0xFF36245A : 0xFF764FD1;
                break;
        }

        if (dark) {
            background = amoled ? 0xFF000000 : 0xFF110F16;
            surface = amoled ? 0xFF121117 : 0xFF1B1823;
            surfaceVariant = amoled ? 0xFF1B1922 : 0xFF252130;
            surfaceHighest = amoled ? 0xFF24212D : 0xFF302B3D;
            outline = amoled ? 0xFF2E2A3A : 0xFF383247;
            ink = 0xFFF2ECF9;
            muted = 0xFFABA1BC;
            accent = darkAccent;
            onAccent = 0xFF1B102E;
            container = darkContainer;
            onContainer = darkOnCont;
            success = 0xFF6CE59A;
            successContainer = 0xFF133622;
            danger = 0xFFFF7A85;
            dangerContainer = 0xFF44161D;
            gold = 0xFFFFCA64;
            verified = 0xFF69C5FF;
        } else {
            background = 0xFFF7F4FB;
            surface = 0xFFFFFFFF;
            surfaceVariant = 0xFFEFEAF7;
            surfaceHighest = 0xFFE5DEF0;
            outline = 0xFFDAD1E8;
            ink = 0xFF1C1826;
            muted = 0xFF6B627B;
            accent = lightAccent;
            onAccent = 0xFFFFFFFF;
            container = lightContainer;
            onContainer = lightOnCont;
            success = 0xFF1A7F49;
            successContainer = 0xFFD4F4E0;
            danger = 0xFFC52C3D;
            dangerContainer = 0xFFFFDCE0;
            gold = 0xFFD98200;
            verified = 0xFF1D9BF0;
        }
        heroStart = hStart;
        heroEnd = hEnd;
    }

    static ThemePalette load(Context c) {
        SharedPreferences p = c.getSharedPreferences("herstore_ui", 0);
        String mode = p.getString("theme", "system");
        String seed = p.getString("seed", "violet");
        boolean sysDark = (c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        boolean isDark = "dark".equals(mode) || "amoled".equals(mode) || ("system".equals(mode) && sysDark);
        boolean isAmoled = "amoled".equals(mode);
        return new ThemePalette(seed, mode, isDark, isAmoled);
    }

    static void saveTheme(Context c, String mode) {
        c.getSharedPreferences("herstore_ui", 0).edit().putString("theme", mode).apply();
    }

    static void saveSeed(Context c, String seed) {
        c.getSharedPreferences("herstore_ui", 0).edit().putString("seed", seed).apply();
    }

    static int dp(Context c, float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics()));
    }

    int rippleColor() {
        return Color.argb(dark ? 42 : 28, Color.red(accent), Color.green(accent), Color.blue(accent));
    }

    GradientDrawable rounded(Context c, int color, float radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(c, radiusDp));
        return d;
    }

    GradientDrawable bordered(Context c, int color, int strokeColor, float strokeDp, float radiusDp) {
        GradientDrawable d = rounded(c, color, radiusDp);
        d.setStroke(Math.max(1, dp(c, strokeDp)), strokeColor);
        return d;
    }

    GradientDrawable sheetBg(Context c, float radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(surface);
        float r = dp(c, radiusDp);
        d.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        return d;
    }

    GradientDrawable bubbleBg(Context c, int color, int strokeColor, float tl, float tr, float br, float bl) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        if (strokeColor != 0) d.setStroke(Math.max(1, dp(c, 0.8f)), strokeColor);
        d.setCornerRadii(new float[]{
                dp(c, tl), dp(c, tl), dp(c, tr), dp(c, tr),
                dp(c, br), dp(c, br), dp(c, bl), dp(c, bl)
        });
        return d;
    }

    GradientDrawable heroGradient(Context c, float radiusDp) {
        GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{heroStart, heroEnd});
        d.setCornerRadius(dp(c, radiusDp));
        return d;
    }

    RippleDrawable ripple(Context c, int color, int strokeColor, float strokeDp, float radiusDp) {
        GradientDrawable content = strokeColor != 0
                ? bordered(c, color, strokeColor, strokeDp, radiusDp)
                : rounded(c, color, radiusDp);
        GradientDrawable mask = rounded(c, 0xFFFFFFFF, radiusDp);
        return new RippleDrawable(ColorStateList.valueOf(rippleColor()), content, mask);
    }

    int seedPreviewColor(String key) {
        switch (key) {
            case "ocean": return dark ? 0xFF6CD3F5 : 0xFF006782;
            case "lime": return dark ? 0xFFBBE743 : 0xFF4F6600;
            case "blossom": return dark ? 0xFFFFB0CD : 0xFF9C3D63;
            case "sage": return dark ? 0xFF8BD8AC : 0xFF236B48;
            case "gold": return dark ? 0xFFFFBA57 : 0xFF8C5600;
            default: return dark ? 0xFFD0BCFF : 0xFF6747B8;
        }
    }
}
