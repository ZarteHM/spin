package com.spin.player;

import android.graphics.Bitmap;
import android.graphics.Color;

/** Outils d'image : flou du fond et couleur d'accent tirée d'une pochette. */
final class Art {
    private Art() {}

    /** Version très floue de la pochette, petite (le flou s'agrandit sans défaut). */
    static Bitmap blurred(Bitmap src) {
        if (src == null) return null;
        int w = 72, h = 72;
        Bitmap small = Bitmap.createScaledBitmap(src.copy(Bitmap.Config.ARGB_8888, false), w, h, true);
        int[] px = new int[w * h];
        small.getPixels(px, 0, w, 0, 0, w, h);
        for (int pass = 0; pass < 3; pass++) {
            px = boxH(px, w, h, 6);
            px = boxV(px, w, h, 6);
        }
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        out.setPixels(px, 0, w, 0, 0, w, h);
        return out;
    }

    private static int[] boxH(int[] in, int w, int h, int r) {
        int[] out = new int[in.length];
        for (int y = 0; y < h; y++) {
            int sr = 0, sg = 0, sb = 0, n = 0;
            for (int x = -r; x <= r; x++) {
                int c = in[y * w + Math.max(0, Math.min(w - 1, x))];
                sr += (c >> 16) & 255; sg += (c >> 8) & 255; sb += c & 255; n++;
            }
            for (int x = 0; x < w; x++) {
                out[y * w + x] = 0xFF000000 | ((sr / n) << 16) | ((sg / n) << 8) | (sb / n);
                int a = in[y * w + Math.max(0, x - r)], b = in[y * w + Math.min(w - 1, x + r + 1)];
                sr += ((b >> 16) & 255) - ((a >> 16) & 255);
                sg += ((b >> 8) & 255) - ((a >> 8) & 255);
                sb += (b & 255) - (a & 255);
            }
        }
        return out;
    }

    private static int[] boxV(int[] in, int w, int h, int r) {
        int[] out = new int[in.length];
        for (int x = 0; x < w; x++) {
            int sr = 0, sg = 0, sb = 0, n = 0;
            for (int y = -r; y <= r; y++) {
                int c = in[Math.max(0, Math.min(h - 1, y)) * w + x];
                sr += (c >> 16) & 255; sg += (c >> 8) & 255; sb += c & 255; n++;
            }
            for (int y = 0; y < h; y++) {
                out[y * w + x] = 0xFF000000 | ((sr / n) << 16) | ((sg / n) << 8) | (sb / n);
                int a = in[Math.max(0, y - r) * w + x], b = in[Math.min(h - 1, y + r + 1) * w + x];
                sr += ((b >> 16) & 255) - ((a >> 16) & 255);
                sg += ((b >> 8) & 255) - ((a >> 8) & 255);
                sb += (b & 255) - (a & 255);
            }
        }
        return out;
    }

    /**
     * Couleur vive représentative de la pochette, rendue lisible sur fond sombre.
     * On regroupe les pixels par teinte (pondérés par la saturation) et on garde la teinte dominante.
     */
    static int accentOf(Bitmap src) {
        if (src == null) return 0;
        Bitmap s = Bitmap.createScaledBitmap(src.copy(Bitmap.Config.ARGB_8888, false), 32, 32, true);
        int[] px = new int[32 * 32];
        s.getPixels(px, 0, 32, 0, 0, 32, 32);
        float[] weight = new float[24];
        float[] hsv = new float[3];
        float[][] sum = new float[24][3];
        for (int c : px) {
            Color.colorToHSV(c, hsv);
            if (hsv[2] < 0.18f || hsv[1] < 0.18f) continue;
            float wgt = hsv[1] * hsv[1] * (0.4f + hsv[2]);
            int b = Math.min(23, (int) (hsv[0] / 15f));
            weight[b] += wgt;
            sum[b][0] += hsv[0] * wgt; sum[b][1] += hsv[1] * wgt; sum[b][2] += hsv[2] * wgt;
        }
        int best = -1;
        float bw = 0;
        for (int i = 0; i < 24; i++) {
            // une teinte voisine renforce (les dégradés ne se dispersent pas)
            float wv = weight[i] + 0.5f * (weight[(i + 23) % 24] + weight[(i + 1) % 24]);
            if (wv > bw) { bw = wv; best = i; }
        }
        if (best < 0 || weight[best] < 3f) return 0; // pochette grise ou noire : accent par défaut
        float hue = sum[best][0] / weight[best];
        float sat = sum[best][1] / weight[best];
        sat = Math.max(0.42f, Math.min(0.78f, sat));
        // clair sur fond noir ; jaunes et verts restent un peu plus sombres pour ne pas baver
        float val = (hue > 45 && hue < 170) ? 0.86f : 0.97f;
        return Color.HSVToColor(new float[]{hue, sat, val});
    }
}
