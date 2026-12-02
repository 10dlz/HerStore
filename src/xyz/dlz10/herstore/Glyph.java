package xyz.dlz10.herstore;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

/** Crisp procedural icons and genuine HerStore app badges (no emoji placeholders). */
final class Glyph extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path tmp = new Path();
    private final RectF rect = new RectF();
    private String name;
    private int color;
    private int bgColor;

    Glyph(Context c, String name, int color) {
        this(c, name, color, 0);
    }

    Glyph(Context c, String name, int color, int bgColor) {
        super(c);
        this.name = name == null ? "store" : name;
        this.color = color;
        this.bgColor = bgColor;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    void setIcon(String name, int color, int bgColor) {
        this.name = name == null ? "store" : name;
        this.color = color;
        this.bgColor = bgColor;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;

        if ("hermax".equals(name) || "hergram".equals(name) || "hertok".equals(name)
                || "herlauncher".equals(name) || "herstore".equals(name) || "app_herstore".equals(name)) {
            drawAppBadge(c, w, h);
            return;
        }

        c.save();
        float s = Math.min(w, h) / 24f;
        c.translate((w - 24f * s) * 0.5f, (h - 24f * s) * 0.5f);
        c.scale(s, s);
        paint.reset();
        paint.setFlags(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(color);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.9f);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);

        switch (name) {
            case "store":
                c.drawRoundRect(3.2f, 3.2f, 10.2f, 10.2f, 2.2f, 2.2f, paint);
                c.drawRoundRect(13.8f, 3.2f, 20.8f, 10.2f, 2.2f, 2.2f, paint);
                c.drawRoundRect(3.2f, 13.8f, 10.2f, 20.8f, 2.2f, 2.2f, paint);
                c.drawRoundRect(13.8f, 13.8f, 20.8f, 20.8f, 2.2f, 2.2f, paint);
                break;
            case "sparkles":
                tmp.reset();
                tmp.moveTo(12, 2.5f); tmp.lineTo(14.3f, 9.7f); tmp.lineTo(21.5f, 12);
                tmp.lineTo(14.3f, 14.3f); tmp.lineTo(12, 21.5f); tmp.lineTo(9.7f, 14.3f);
                tmp.lineTo(2.5f, 12); tmp.lineTo(9.7f, 9.7f); tmp.close();
                c.drawPath(tmp, paint);
                c.drawCircle(19f, 5f, 1.1f, paint);
                break;
            case "chat":
                tmp.reset();
                tmp.moveTo(20.5f, 11.5f);
                rect.set(3.5f, 3.5f, 20.5f, 19.5f);
                c.drawRoundRect(rect, 5.5f, 5.5f, paint);
                c.drawLine(7.5f, 9.2f, 16.5f, 9.2f, paint);
                c.drawLine(7.5f, 13.5f, 13.5f, 13.5f, paint);
                break;
            case "person":
                c.drawCircle(12, 7.5f, 3.8f, paint);
                tmp.reset();
                tmp.moveTo(4.5f, 20.5f);
                tmp.quadTo(4.5f, 14.5f, 12, 14.5f);
                tmp.quadTo(19.5f, 14.5f, 19.5f, 20.5f);
                c.drawPath(tmp, paint);
                break;
            case "back":
                c.drawLine(19, 12, 5, 12, paint);
                c.drawLine(11, 6, 5, 12, paint);
                c.drawLine(11, 18, 5, 12, paint);
                break;
            case "search":
                c.drawCircle(10.8f, 10.8f, 6.2f, paint);
                c.drawLine(15.4f, 15.4f, 20.2f, 20.2f, paint);
                break;
            case "download":
                c.drawLine(12, 3.5f, 12, 15.2f, paint);
                c.drawLine(7.2f, 10.8f, 12, 15.5f, paint);
                c.drawLine(16.8f, 10.8f, 12, 15.5f, paint);
                c.drawLine(4.5f, 19.8f, 19.5f, 19.8f, paint);
                break;
            case "send":
                tmp.reset();
                tmp.moveTo(21, 3.2f);
                tmp.lineTo(14.5f, 20.8f);
                tmp.lineTo(10.8f, 13.2f);
                tmp.lineTo(3.2f, 9.5f);
                tmp.close();
                c.drawPath(tmp, paint);
                c.drawLine(20.6f, 3.6f, 10.8f, 13.2f, paint);
                break;
            case "photo":
                c.drawRoundRect(3.2f, 4.2f, 20.8f, 19.8f, 3.5f, 3.5f, paint);
                c.drawCircle(8.5f, 9.2f, 1.4f, paint);
                tmp.reset();
                tmp.moveTo(4.2f, 17.5f); tmp.lineTo(9.2f, 12.6f);
                tmp.lineTo(13.2f, 16.2f); tmp.lineTo(16.2f, 13.2f); tmp.lineTo(19.8f, 17.5f);
                c.drawPath(tmp, paint);
                break;
            case "more":
                paint.setStyle(Paint.Style.FILL);
                c.drawCircle(12, 5.8f, 1.6f, paint);
                c.drawCircle(12, 12f, 1.6f, paint);
                c.drawCircle(12, 18.2f, 1.6f, paint);
                break;
            case "refresh":
                c.drawArc(4.5f, 4.5f, 19.5f, 19.5f, -30, 290, false, paint);
                c.drawLine(19.5f, 5.2f, 19.2f, 9.6f, paint);
                c.drawLine(14.8f, 9.4f, 19.2f, 9.6f, paint);
                break;
            case "close":
                c.drawLine(6.2f, 6.2f, 17.8f, 17.8f, paint);
                c.drawLine(17.8f, 6.2f, 6.2f, 17.8f, paint);
                break;
            case "check":
                c.drawLine(4.5f, 12.6f, 9.5f, 17.5f, paint);
                c.drawLine(9.5f, 17.5f, 19.5f, 6.8f, paint);
                break;
            case "double_check":
                c.drawLine(2.2f, 12.8f, 6.4f, 17.2f, paint);
                c.drawLine(6.4f, 17.2f, 14.8f, 7.2f, paint);
                c.drawLine(10.8f, 14.5f, 13.4f, 17.2f, paint);
                c.drawLine(13.4f, 17.2f, 21.8f, 7.2f, paint);
                break;
            case "verified":
                paint.setStyle(Paint.Style.FILL);
                c.drawCircle(12, 12, 9.5f, paint);
                paint.setColor(0xFFFFFFFF);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(2.3f);
                c.drawLine(7.6f, 12.2f, 10.6f, 15.2f, paint);
                c.drawLine(10.6f, 15.2f, 16.6f, 8.8f, paint);
                break;
            case "star":
                paint.setStyle(Paint.Style.FILL);
                tmp.reset();
                for (int i = 0; i < 10; i++) {
                    double ang = Math.toRadians(i * 36 - 90);
                    float rad = (i % 2 == 0) ? 9.5f : 4.2f;
                    float x = (float) (12 + rad * Math.cos(ang));
                    float y = (float) (12 + rad * Math.sin(ang));
                    if (i == 0) tmp.moveTo(x, y); else tmp.lineTo(x, y);
                }
                tmp.close();
                c.drawPath(tmp, paint);
                break;
            case "shield":
                tmp.reset();
                tmp.moveTo(12, 3.2f);
                tmp.lineTo(19.2f, 6.2f);
                tmp.lineTo(19.2f, 11.8f);
                tmp.quadTo(19.2f, 17.5f, 12, 20.8f);
                tmp.quadTo(4.8f, 17.5f, 4.8f, 11.8f);
                tmp.lineTo(4.8f, 6.2f);
                tmp.close();
                c.drawPath(tmp, paint);
                c.drawLine(9.2f, 12f, 11.2f, 14.2f, paint);
                c.drawLine(11.2f, 14.2f, 15.2f, 9.8f, paint);
                break;
            default:
                c.drawCircle(12, 12, 8f, paint);
                break;
        }
        c.restore();
    }

    private void drawAppBadge(Canvas c, int w, int h) {
        c.save();
        float side = Math.min(w, h);
        c.translate((w - side) * 0.5f, (h - side) * 0.5f);
        float scale = side / 108f;
        c.scale(scale, scale);

        paint.reset();
        paint.setFlags(Paint.ANTI_ALIAS_FLAG);
        int bg = bgColor != 0 ? bgColor : 0xFF4D2F8B;
        paint.setColor(bg);
        paint.setStyle(Paint.Style.FILL);
        c.drawRoundRect(0, 0, 108, 108, 28, 28, paint);

        // Draw signature Material You scalloped flower cookie
        tmp.reset();
        int lobes = 10;
        for (int i = 0; i <= 180; i++) {
            double theta = i * Math.PI * 2.0 / 180.0;
            double r = 30.5 + 3.4 * Math.cos(lobes * theta);
            float x = (float) (54 + r * Math.cos(theta));
            float y = (float) (54 + r * Math.sin(theta));
            if (i == 0) tmp.moveTo(x, y); else tmp.lineTo(x, y);
        }
        tmp.close();
        paint.setColor(color);
        c.drawPath(tmp, paint);

        // Inner glyph cut out in tile color
        paint.setColor(bg);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);

        if ("hermax".equals(name)) {
            paint.setStyle(Paint.Style.FILL);
            c.drawRoundRect(39.5f, 40f, 45.5f, 68f, 3f, 3f, paint);
            c.drawRoundRect(62.5f, 40f, 68.5f, 68f, 3f, 3f, paint);
            c.drawRoundRect(41f, 50.8f, 67f, 57.2f, 2f, 2f, paint);
        } else if ("hergram".equals(name)) {
            paint.setStyle(Paint.Style.FILL);
            tmp.reset();
            tmp.moveTo(67.5f, 40.5f);
            tmp.lineTo(38.5f, 51.8f);
            tmp.lineTo(50.2f, 56.5f);
            tmp.lineTo(54.8f, 68.5f);
            tmp.close();
            c.drawPath(tmp, paint);
        } else if ("hertok".equals(name)) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(6.2f);
            c.drawCircle(47.2f, 62.5f, 7.2f, paint);
            paint.setStyle(Paint.Style.FILL);
            c.drawRoundRect(52.5f, 37.5f, 58.5f, 63f, 3f, 3f, paint);
            tmp.reset();
            tmp.moveTo(55.5f, 37.8f);
            tmp.quadTo(60f, 46.5f, 69f, 47.5f);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(5.8f);
            c.drawPath(tmp, paint);
        } else if ("herlauncher".equals(name)) {
            paint.setStyle(Paint.Style.FILL);
            tmp.reset();
            tmp.moveTo(54f, 38.2f);
            tmp.lineTo(69f, 51f);
            tmp.lineTo(65f, 51f);
            tmp.lineTo(65f, 67f);
            tmp.lineTo(57.5f, 67f);
            tmp.lineTo(57.5f, 57.5f);
            tmp.lineTo(50.5f, 57.5f);
            tmp.lineTo(50.5f, 67f);
            tmp.lineTo(43f, 67f);
            tmp.lineTo(43f, 51f);
            tmp.lineTo(39f, 51f);
            tmp.close();
            c.drawPath(tmp, paint);
        } else {
            // HerStore 2x2 grid
            paint.setStyle(Paint.Style.FILL);
            c.drawRoundRect(41f, 41f, 52f, 52f, 3f, 3f, paint);
            c.drawRoundRect(56f, 41f, 67f, 52f, 3f, 3f, paint);
            c.drawRoundRect(41f, 56f, 52f, 67f, 3f, 3f, paint);
            c.drawRoundRect(56f, 56f, 67f, 67f, 3f, 3f, paint);
        }
        c.restore();
    }
}
