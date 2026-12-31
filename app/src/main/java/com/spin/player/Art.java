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

    /**
     * Les trois couleurs les plus marquées de la pochette (principale, secondaire, tertiaire),
     * en teintes bien distinctes ; null si la pochette est grise ou noire.
     */
    static int[] palette(Bitmap src) {
        if (src == null) return null;
        Bitmap s = Bitmap.createScaledBitmap(src.copy(Bitmap.Config.ARGB_8888, false), 40, 40, true);
        int[] px = new int[40 * 40];
        s.getPixels(px, 0, 40, 0, 0, 40, 40);
        // 24 teintes, puis trois neutres : noir (24), blanc (25), gris (26)
        float[] weight = new float[27];
        float[][] sum = new float[27][3];
        float[] hsv = new float[3];
        for (int c : px) {
            Color.colorToHSV(c, hsv);
            int b;
            float wgt;
            if (hsv[2] < 0.16f) { b = 24; wgt = 0.6f; }
            else if (hsv[1] < 0.14f) { b = hsv[2] > 0.78f ? 25 : 26; wgt = 0.6f; }
            else {
                b = Math.min(23, (int) (hsv[0] / 15f));
                wgt = hsv[1] * (0.35f + hsv[2]);
            }
            weight[b] += wgt;
            sum[b][0] += hsv[0] * wgt; sum[b][1] += hsv[1] * wgt; sum[b][2] += hsv[2] * wgt;
        }
        int[] out = new int[3];
        int n = 0;
        boolean[] used = new boolean[27];
        float first = 0;
        while (n < 3) {
            int best = -1;
            float bw = 0;
            for (int i = 0; i < 27; i++) {
                if (used[i]) continue;
                float wv = i < 24 ? weight[i] + 0.5f * (weight[(i + 23) % 24] + weight[(i + 1) % 24]) : weight[i];
                if (wv > bw) { bw = wv; best = i; }
            }
            // une couleur trop discrète ne compte pas (moins de 6 % de la principale)
            if (best < 0 || weight[best] < 1.5f || (n > 0 && bw < first * 0.06f)) break;
            if (n == 0) first = bw;
            if (best < 24) {
                // les teintes voisines (±30°) appartiennent à la même couleur
                for (int k = -2; k <= 2; k++) used[(best + k + 24) % 24] = true;
                out[n++] = tone(sum[best][0] / weight[best], sum[best][1] / weight[best]);
            } else {
                used[best] = true;
                out[n++] = best == 24 ? BLACK : best == 25 ? WHITE : GRAY;
            }
        }
        if (n == 0) return null;
        // pochette presque d'une seule couleur : variations autour de la principale
        float[] h0 = new float[3];
        Color.colorToHSV(out[0], h0);
        if (n < 2) out[1] = h0[1] < 0.1f ? (out[0] == WHITE ? GRAY : WHITE) : tone((h0[0] + 28) % 360, h0[1] * 0.8f);
        if (n < 3) out[2] = h0[1] < 0.1f ? (out[0] == BLACK ? GRAY : BLACK) : tone((h0[0] + 332) % 360, h0[1] * 0.9f);
        return out;
    }

    /** Tri par couleur : groupes après les couleurs et les neutres. */
    static final int NO_COVER = 2 << 16, NOT_READ = 3 << 16;

    /**
     * Rang d'une pochette dans le tri par couleur (petit d'abord) : en couleur, par tranche de teinte (rouge
     * en premier) puis de la plus claire à la plus sombre ; neutre (moins de 15 % de pixels colorés), après,
     * du plus clair au plus sombre.
     */
    static int sortCode(Bitmap src) {
        Bitmap s = Bitmap.createScaledBitmap(src.copy(Bitmap.Config.ARGB_8888, false), 32, 32, true);
        int[] px = new int[32 * 32];
        s.getPixels(px, 0, 32, 0, 0, 32, 32);
        float[] weight = new float[24];
        float[] hsv = new float[3];
        int colored = 0;
        double light = 0;
        for (int c : px) {
            light += Style.luminance(c);
            Color.colorToHSV(c, hsv);
            if (hsv[2] < 0.18f || hsv[1] < 0.25f) continue;
            colored++;
            weight[(int) ((hsv[0] + 7.5f) % 360 / 15f) % 24] += hsv[1] * hsv[1] * (0.4f + hsv[2]);
        }
        // luminance moyenne ramenée à l'échelle de l'œil (0 à 255)
        int dark = 255 - Color.red(Style.gray(light / px.length));
        if (colored < px.length * 0.15f) return (1 << 16) | dark;
        int best = 0;
        float bw = -1;
        for (int i = 0; i < 24; i++) {
            float wv = weight[i] + 0.5f * (weight[(i + 23) % 24] + weight[(i + 1) % 24]);
            if (wv > bw) { bw = wv; best = i; }
        }
        return (best << 8) | dark;
    }

    /** Les neutres de la palette. */
    static final int BLACK = 0xFF16161A, WHITE = 0xFFECECEF, GRAY = 0xFF8E8E98;

    /** Couleur utilisable comme accent sur fond sombre : éclaircie juste assez pour 3:1 sur le fond. */
    static int readable(int c) {
        return Style.legible(c, Style.BG, 3.0);
    }

    /** Pour le fond fluide : la pochette floutée, ronde, aux bords fondus. */
    static Bitmap softRound(Bitmap blurred) {
        if (blurred == null) return null;
        int w = blurred.getWidth(), h = blurred.getHeight();
        int[] px = new int[w * h];
        blurred.getPixels(px, 0, w, 0, 0, w, h);
        for (int pass = 0; pass < 2; pass++) { px = boxH(px, w, h, 5); px = boxV(px, w, h, 5); }
        float cx = (w - 1) / 2f, cy = (h - 1) / 2f, r = Math.min(w, h) / 2f;
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++) {
                float dd = (float) Math.hypot(x - cx, y - cy) / r;
                float a = dd >= 1 ? 0 : dd < 0.35f ? 1 : (float) Math.pow(1 - (dd - 0.35f) / 0.65f, 1.6);
                int i = y * w + x;
                px[i] = (Math.round(a * 255) << 24) | (px[i] & 0xFFFFFF);
            }
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        out.setPixels(px, 0, w, 0, 0, w, h);
        return out;
    }

    /** Une teinte rendue lisible sur fond noir (comme l'accent). */
    private static int tone(float hue, float sat) {
        sat = Math.max(0.42f, Math.min(0.8f, sat));
        float val = (hue > 45 && hue < 170) ? 0.86f : 0.97f;
        return Color.HSVToColor(new float[]{hue, sat, val});
    }
}
