package com.maximasoft.ecoblast.kit;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.RectF;

import java.io.InputStream;
import java.util.HashMap;

/** Path-traced pictures from assets/pix, resized once per size and coloured on demand. */
public final class Pix {
    private static Context app;
    private static final HashMap<String, Bitmap> src = new HashMap<>();
    private static final HashMap<String, Bitmap> sized = new HashMap<>();
    private static long bytes;
    private static final Paint P = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
    private static final RectF R = new RectF();

    public static void init(Context c) { app = c.getApplicationContext(); }

    public static synchronized Bitmap get(String n) {
        Bitmap b = src.get(n);
        if (b != null || src.containsKey(n)) return b;
        try (InputStream in = app.getAssets().open("pix/" + n + ".webp")) { b = BitmapFactory.decodeStream(in); if (b != null) b.setHasMipMap(true); } catch (Exception e) { b = null; }
        src.put(n, b);
        return b;
    }

    /** Picture n at w x h pixels; tint 0 = as rendered, otherwise the neutral picture multiplied by that colour. */
    public static synchronized Bitmap get(String n, int w, int h, int tint) {
        w = Math.max(1, w); h = Math.max(1, h);
        String k = n + '|' + w + '|' + h + '|' + tint;
        Bitmap b = sized.get(k);
        if (b != null) return b;
        Bitmap s = get(n);
        if (s == null) return null;
        if (bytes > 48_000_000L) { sized.clear(); bytes = 0; }
        while (s.getWidth() > w * 2 && s.getHeight() > h * 2) s = Bitmap.createScaledBitmap(s, s.getWidth() / 2, s.getHeight() / 2, true);
        b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        if (tint != 0) {
            float r = Color.red(tint) / 255f, g = Color.green(tint) / 255f, l = Color.blue(tint) / 255f;
            p.setColorFilter(new ColorMatrixColorFilter(new ColorMatrix(new float[]{r, 0, 0, 0, 0, 0, g, 0, 0, 0, 0, 0, l, 0, 0, 0, 0, 0, 1, 0})));
        }
        new Canvas(b).drawBitmap(s, null, new RectF(0, 0, w, h), p);
        sized.put(k, b);
        bytes += (long) w * h * 4;
        return b;
    }

    /** Draws at a steady size (cached). */
    public static void draw(Canvas c, String n, float cx, float cy, float w, float h, float alpha, int tint) {
        Bitmap b = get(n, Math.round(w), Math.round(h), tint);
        if (b == null) return;
        P.setAlpha((int) (255 * Math.max(0, Math.min(1, alpha))));
        R.set(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2);
        c.drawBitmap(b, null, R, P);
    }

    public static void draw(Canvas c, String n, float cx, float cy, float w, float h) { draw(c, n, cx, cy, w, h, 1, 0); }

    /** For sizes that change every frame: scales the source (or its tinted copy) directly. */
    public static void live(Canvas c, String n, float cx, float cy, float w, float h, float alpha, int tint) {
        Bitmap s = get(n);
        if (s == null) return;
        if (tint != 0) s = get(n, s.getWidth(), s.getHeight(), tint);
        P.setAlpha((int) (255 * Math.max(0, Math.min(1, alpha))));
        R.set(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2);
        c.drawBitmap(s, null, R, P);
    }

    /** Fills the rectangle, cropping the picture. */
    public static void cover(Canvas c, String n, float l, float t, float r, float b, float alpha) {
        Bitmap s = get(n);
        if (s == null) return;
        float k = Math.max((r - l) / s.getWidth(), (b - t) / s.getHeight()), w = s.getWidth() * k, h = s.getHeight() * k;
        c.save();
        c.clipRect(l, t, r, b);
        live(c, n, (l + r) / 2, (t + b) / 2, w, h, alpha, 0);
        c.restore();
    }

    private Pix() { }
}
