package com.spin.player;

/**
 * Bruits de mécanique, synthétisés à la volée (mono) : frottement du sillon quand on fait tourner
 * le disque au doigt, et clics du métronome. Rien de tout ça n'est enregistré ni exporté.
 */
final class Mechanics {
    private static final float SR = AudioEngine.SR;
    private int seed = 0x2545F491;
    // frottement : bruit dans un passe-bande dont le centre suit le geste
    private static final double Q = 0.8;
    private static final float A_ENV = (float) (1 - Math.exp(-1 / (0.003 * SR)));
    private static final float TURN_DEC = (float) Math.exp(-1 / (0.040 * SR));
    private float rubEnv, rubTarget, rubTurn, bp1, bp2, a1, a2;
    private int slow, dir;
    // métronome
    private int clickT = -1;
    private float clickHz = 1400;
    private double clickPh = 0;

    private float noise() {
        seed ^= seed << 13; seed ^= seed >>> 17; seed ^= seed << 5;
        return (seed & 0xFFFF) / 32768f - 1f;
    }

    void click(boolean accent) {
        clickT = 0;
        clickPh = 0;
        clickHz = accent ? 2200 : 1400;
    }

    /**
     * Frottement du sillon sous le doigt.
     * @param level molette Méca (0..1)
     * @param r     vitesse du disque pendant un geste (1 = lecture normale, négative à rebours), 0 sinon
     */
    float next(float level, double r) {
        if (level <= 0.001f || r == 0 && rubEnv < 1e-5f) { rubEnv = rubTarget = rubTurn = bp1 = bp2 = 0; dir = 0; return 0; }
        double speed = Math.abs(r);
        if (speed > 0.02) {
            int s = r > 0 ? 1 : -1;
            if (dir != 0 && s != dir) rubTurn = 1;   // changement de sens : +6 dB qui retombent
            dir = s;
        }
        if ((slow++ & 15) == 0 || rubEnv == 0) {
            double fc = Math.min(4500, 500 + 1800 * speed), g = Math.tan(Math.PI * fc / SR);
            a1 = (float) (1 / (1 + g * (g + 1 / Q)));
            a2 = (float) (g * a1);
            // même niveau quel que soit le centre : la bande passante s'élargit avec lui
            rubTarget = (float) (Math.pow(Math.min(1, speed / 1.5), 0.7) * Math.sqrt(3200 / fc));
        }
        rubEnv += ((r == 0 ? 0 : rubTarget) - rubEnv) * A_ENV;
        rubTurn *= TURN_DEC;
        // passe-bande à variables d'état
        float n = noise() - bp2;
        float band = a1 * bp1 + a2 * n, low = bp2 + a2 * bp1 + a2 * a2 / a1 * n;
        bp1 = 2 * band - bp1;
        bp2 = 2 * low - bp2;
        return band * rubEnv * (1 + rubTurn) * level * RUB;
    }

    /** -28 dB efficaces à Méca 100 %, réglé à la mesure. */
    private static final float RUB = 0.184f;

    /** Clic du métronome, indépendant du volume des bruits de mécanique. */
    float nextClick() {
        if (clickT < 0) return 0;
        float t = clickT / SR;
        clickPh += 2 * Math.PI * clickHz / SR;
        float s = (float) Math.sin(clickPh) * (float) Math.exp(-t / 0.006) * 0.4f;
        if (++clickT > SR * 0.04f) clickT = -1;
        return s;
    }
}
