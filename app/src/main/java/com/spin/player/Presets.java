package com.spin.player;

/** Préréglages de « Couleur du son », et reprise des réglages enregistrés avant l'arrivée du son de disque. */
final class Presets {
    final String name;
    /** Famille de son : Vinyl.TAPE, LP33 ou SP78. */
    final int disc;
    /** Pleurage, scintillement, saturation, souffle, lo-fi, moteur, craquements. */
    final float[] v;

    private Presets(String n, int disc, float... v) { name = n; this.disc = disc; this.v = v; }

    static final Presets[] ALL = {
            new Presets("Neuf", Vinyl.LP33, 0f, 0f, 0f, 0f, 0f, 0.05f, 0f),
            new Presets("Vinyle", Vinyl.LP33, 0.15f, 0f, 0f, 0f, 0.05f, 0.25f, 0.3f),
            new Presets("Vinyle usé", Vinyl.LP33, 0.3f, 0f, 0.2f, 0f, 0.25f, 0.3f, 0.65f),
            new Presets("78 tours", Vinyl.SP78, 0.4f, 0f, 0.35f, 0f, 0.6f, 0.25f, 0.85f),
            new Presets("Studio", Vinyl.TAPE, 0.04f, 0.05f, 0.45f, 0.08f, 0.04f, 0.3f, 0f),
            new Presets("Cassette", Vinyl.TAPE, 0.35f, 0.25f, 0.3f, 0.3f, 0.3f, 0.3f, 0f),
            new Presets("Baladeur", Vinyl.TAPE, 0.55f, 0.35f, 0.2f, 0.35f, 0.4f, 0.25f, 0f),
            new Presets("Radio", Vinyl.TAPE, 0.1f, 0.3f, 0.6f, 0.25f, 0.75f, 0.2f, 0f),
            new Presets("Lo-fi", Vinyl.TAPE, 0.45f, 0.15f, 0.25f, 0.35f, 0.6f, 0.35f, 0.15f),
            new Presets("Grenier", Vinyl.TAPE, 0.85f, 0.45f, 0.35f, 0.5f, 0.55f, 0.8f, 0.4f),
    };

    /** Anciennes valeurs (jusqu'à la v4.0.1) de Vinyle, Vinyle usé et 78 tours, dans l'ordre de ALL à partir de 1. */
    private static final float[][] OLD_VINYL = {
            {0.05f, 0.03f, 0.15f, 0f, 0.08f, 0.45f, 0.3f},
            {0.18f, 0.08f, 0.25f, 0f, 0.3f, 0.5f, 0.65f},
            {0.3f, 0.12f, 0.45f, 0.1f, 0.72f, 0.4f, 1f},
    };

    static boolean same(float[] a, float[] b) {
        for (int i = 0; i < a.length; i++) if (Math.abs(a[i] - b[i]) > 0.005f) return false;
        return true;
    }

    /** Réglages d'avant la famille de son : donne la famille qui leur convient, et corrige v sur place si besoin. */
    static int migrate(float[] v) {
        for (int i = 0; i < OLD_VINYL.length; i++)
            if (same(v, OLD_VINYL[i])) {
                System.arraycopy(ALL[i + 1].v, 0, v, 0, v.length);
                return ALL[i + 1].disc;
            }
        for (Presets p : ALL) if (same(v, p.v)) return p.disc;
        // retouchés à la main : des craquements sans vrai souffle, c'était un vinyle
        if (v[6] > 0 && v[3] <= 0.15f) { v[1] = v[3] = 0; return Vinyl.LP33; }
        return Vinyl.TAPE;
    }
}
