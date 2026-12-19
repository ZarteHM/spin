package com.spin.player;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;

/**
 * Charte de Spin : fond quasi noir, surfaces légèrement relevées, texte blanc en trois
 * intensités, et une couleur d'accent prise dans la pochette du morceau en cours
 * (ou fixée par l'utilisateur).
 */
final class Style {
    private Style() {}

    static final int BG = 0xFF0B0B0E;
    static final int SURFACE = 0xFF16161B;
    static final int SURFACE2 = 0xFF202027;
    static final int SURFACE3 = 0xFF2B2B33;
    static final int TEXT = 0xFFF4F4F6;
    static final int TEXT2 = 0xA6F4F4F6;
    static final int TEXT3 = 0x66F4F4F6;
    static final int LINE = 0x14FFFFFF;
    static final int MINT = 0xFF7CF2C2;

    /** Accents proposés ; le premier (0) = « d'après la pochette ». */
    static final String[] ACCENT_NAMES = {"Pochette · couleur principale", "Menthe", "Corail", "Ambre", "Lilas", "Azur", "Rose",
            "Pochette · couleur secondaire", "Pochette · couleur tertiaire", "Blanc", "Noir"};
    static final int[] ACCENTS = {0, MINT, 0xFFFF7A59, 0xFFFFC145, 0xFFB79CFF, 0xFF5CC8FF, 0xFFFF6FA8, 0, 0, 0xFFF0F0F3, 0xFF4A4A54};
    /** Les trois couleurs de la pochette en cours (principale, secondaire, tertiaire), ou null. */
    static volatile int[] coverPalette;

    /** Couleur n (0, 1, 2) de la pochette, ou repli. */
    static int paletteColor(int n, int fallback) {
        int[] p = coverPalette;
        return p != null && n < p.length && p[n] != 0 ? p[n] : fallback;
    }

    /** Accent affiché (animé vers la cible quand le morceau change). */
    static volatile int accent = MINT;

    static Typeface medium() { return Typeface.create("sans-serif-medium", Typeface.NORMAL); }
    static Typeface bold() { return Typeface.create("sans-serif", Typeface.BOLD); }
    static Typeface regular() { return Typeface.create("sans-serif", Typeface.NORMAL); }
    static Typeface black() { return Typeface.create("sans-serif-black", Typeface.NORMAL); }

    static final String[] VINYL_NAMES = {"Noir", "Couleur de l'album", "Translucide", "Marbré", "Picture disc", "Blanc",
            "Liquide pailleté", "Couleur dans la couleur", "Éclaboussures", "Fumé", "Zootrope", "Galaxie"};

    /** Pastille de chaque matière dans le menu (0 : la pochette). */
    static int[] vinylSwatches(int acc) {
        int p0 = paletteColor(0, acc), p1 = paletteColor(1, mix(acc, 0xFFFFFFFF, 0.5f));
        return new int[]{0xFF121215, mix(acc, 0xFF000000, 0.38f), alpha(acc, 0x88), acc, 0, 0xFFE4E4E8,
                alpha(p0, 0xB0), p1, mix(p0, 0xFFFFFFFF, 0.2f), 0xAA3A3A44, mix(acc, 0xFF000000, 0.55f), 0xFF2A1F5C};
    }
    /** Vinyle propre à un album (clé d'album → matière), sinon celui de tous les albums. */
    private static org.json.JSONObject albumVinyls;   // lu une fois, puis gardé en mémoire (appelé à chaque image)

    private static synchronized org.json.JSONObject albumVinyls(Context c) {
        if (albumVinyls == null) {
            try { albumVinyls = new org.json.JSONObject(c.getSharedPreferences("spin", Context.MODE_PRIVATE).getString("vinylAlbums", "{}")); }
            catch (Exception e) { albumVinyls = new org.json.JSONObject(); }
        }
        return albumVinyls;
    }

    private static Track vfTrack;
    private static String vfKey;

    static int vinylFor(Context c, Track t) {
        if (t != null) {
            if (t != vfTrack) { vfTrack = t; vfKey = t.albumKey(); }
            org.json.JSONObject o = albumVinyls(c);
            int v = o.optInt(vfKey, -1);
            if (v >= 0) return v;
        }
        return vinylMode(c);
    }

    /** Fixe la matière d'un album ; -1 : comme les autres. */
    static void setVinylForAlbum(Context c, String albumKey, int m) {
        android.content.SharedPreferences sp = c.getSharedPreferences("spin", Context.MODE_PRIVATE);
        try {
            org.json.JSONObject o = albumVinyls(c);
            synchronized (Style.class) {
                if (m < 0) o.remove(albumKey); else o.put(albumKey, m);
                sp.edit().putString("vinylAlbums", o.toString()).apply();
            }
        } catch (Exception ignored) {}
    }

    static boolean hasAlbumVinyl(Context c, Track t) {
        if (t == null) return false;
        return albumVinyls(c).has(t.albumKey());
    }

    static final String[] BACKDROP_NAMES = {"Lumières", "Pochette fluide"};
    static final String[] BACKDROP_DESCS = {"Les trois couleurs de la pochette en lumières qui dérivent",
            "La pochette fondue en couleurs liquides qui tournent lentement"};
    // réglages lus à chaque image : gardés en mémoire (-1 : pas encore lu)
    private static int backdropM = -1, vinylM = -1, accentM = -1;

    private static android.content.SharedPreferences sp(Context c) { return c.getSharedPreferences("spin", Context.MODE_PRIVATE); }

    static int backdropMode(Context c) { if (backdropM < 0) backdropM = sp(c).getInt("backdrop", 0); return backdropM; }
    static void setBackdropMode(Context c, int m) { backdropM = m; sp(c).edit().putInt("backdrop", m).apply(); }
    static int vinylMode(Context c) { if (vinylM < 0) vinylM = sp(c).getInt("vinyl", 0); return vinylM; }
    static void setVinylMode(Context c, int m) { vinylM = m; sp(c).edit().putInt("vinyl", m).apply(); }

    static int accentMode(Context c) { if (accentM < 0) accentM = sp(c).getInt("accent", 0); return accentM; }
    static void setAccentMode(Context c, int m) { accentM = m; sp(c).edit().putInt("accent", m).apply(); }

    /** Couleur fixe choisie, ou celle tirée de la pochette. */
    static int targetAccent(Context c, int fromCover) {
        int m = accentMode(c);
        if (m == 7) return Art.readable(paletteColor(1, fromCover != 0 ? fromCover : MINT));
        if (m == 8) return Art.readable(paletteColor(2, fromCover != 0 ? fromCover : MINT));
        if (m > 0 && m < ACCENTS.length) return ACCENTS[m];
        return fromCover != 0 ? Art.readable(fromCover) : MINT;
    }

    static int alpha(int color, int a) { return (color & 0x00FFFFFF) | (a << 24); }

    static int mix(int a, int b, float t) {
        int ar = Color.red(a), ag = Color.green(a), ab = Color.blue(a), aa = Color.alpha(a);
        return Color.argb(Math.round(aa + (Color.alpha(b) - aa) * t), Math.round(ar + (Color.red(b) - ar) * t),
                Math.round(ag + (Color.green(b) - ag) * t), Math.round(ab + (Color.blue(b) - ab) * t));
    }

    /** Texte lisible posé sur l'accent (noir ou blanc). */
    static int onAccent(int acc) {
        double l = (0.299 * Color.red(acc) + 0.587 * Color.green(acc) + 0.114 * Color.blue(acc)) / 255;
        return l > 0.6 ? 0xFF101012 : 0xFFFFFFFF;
    }

    static GradientDrawable round(int color, float radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(radius);
        return g;
    }

    static GradientDrawable outline(int stroke, float width, float radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(0);
        g.setStroke(Math.round(width), stroke);
        g.setCornerRadius(radius);
        return g;
    }

    /** Fond avec ondulation au toucher. */
    static Drawable ripple(Drawable content, float radius) {
        GradientDrawable mask = round(0xFFFFFFFF, radius);
        return new RippleDrawable(ColorStateList.valueOf(0x22FFFFFF), content, mask);
    }

    static Drawable rippleOval() {
        return new RippleDrawable(ColorStateList.valueOf(0x26FFFFFF), null, null);
    }
}
