package com.maximasoft.ecoblast.kit;

import android.content.Context;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;

/** Rendered sounds in assets/snd: mono IMA ADPCM (header: "ADP1", sample rate, sample count, little endian). */
public final class Pcm {
    private static final int[] IDX = {-1, -1, -1, -1, 2, 4, 6, 8};
    private static final int[] STEP = new int[89];
    static { double v = 7; for (int i = 0; i < 89; i++) { STEP[i] = (int) v; v = Math.max(v + 1, v * 1.1); if (v > 32767) v = 32767; } }

    /** @return mono 16-bit samples at sr, or null when the file is missing */
    public static short[] load(Context c, String name, int sr) {
        try (InputStream in = c.getAssets().open("snd/" + name + ".adp")) {
            ByteArrayOutputStream o = new ByteArrayOutputStream(1 << 16);
            byte[] buf = new byte[1 << 15];
            for (int k; (k = in.read(buf)) > 0; ) o.write(buf, 0, k);
            return decode(o.toByteArray(), sr);
        } catch (Exception e) {
            return null;
        }
    }

    static short[] decode(byte[] b, int sr) {
        int rate = le(b, 4), n = le(b, 8), pred = 0, ix = 0;
        short[] out = new short[n];
        for (int i = 0; i < n; i++) {
            int q = (b[12 + (i >> 1)] >> ((i & 1) * 4)) & 15, st = STEP[ix], d = st >> 3;
            if ((q & 4) != 0) d += st;
            if ((q & 2) != 0) d += st >> 1;
            if ((q & 1) != 0) d += st >> 2;
            pred = Math.max(-32768, Math.min(32767, (q & 8) != 0 ? pred - d : pred + d));
            ix = Math.max(0, Math.min(88, ix + IDX[q & 7]));
            out[i] = (short) pred;
        }
        if (rate == sr) return out;
        short[] r = new short[(int) ((long) n * sr / rate)];
        for (int i = 0; i < r.length; i++) {
            double p = (double) i * rate / sr;
            int k = Math.min(n - 1, (int) p);
            float fr = (float) (p - k);
            r[i] = (short) (out[k] * (1 - fr) + out[Math.min(n - 1, k + 1)] * fr);
        }
        return r;
    }

    private static int le(byte[] b, int o) { return (b[o] & 255) | (b[o + 1] & 255) << 8 | (b[o + 2] & 255) << 16 | (b[o + 3] & 255) << 24; }

    private Pcm() { }
}
