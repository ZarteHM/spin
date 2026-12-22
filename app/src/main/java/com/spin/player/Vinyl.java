package com.spin.player;

/**
 * Chaîne « disque » : voile, distorsion de fin de face, et bruits gravés dans le sillon (tics, défauts qui
 * reviennent à chaque tour, bruit de fond, grondement), plus la pose et le relevé du diamant.
 * Les bruits dépendent de l'endroit du disque, pas de l'horloge : le même endroit redonne le même tic,
 * et ralentir, accélérer ou inverser les fait suivre. Une instance garde son propre état ; rien n'est alloué ensuite.
 */
final class Vinyl {
    /** Familles de son : bande (FxChain seule), 33 tours, 78 tours. */
    static final int TAPE = 0, LP33 = 1, SP78 = 2;
    private static final int SR = AudioEngine.SR;
    private static final double TWO_PI = Math.PI * 2;
    /** Trames par cellule du sillon : au plus un tic tiré au sort par cellule. */
    private static final int CELL = 64;
    private static final int VOICES = 6, FLAWS = 3;

    // ---- réglages, recalculés seulement quand une molette bouge ----
    private int family = -1;
    private float crackle, wow, sat;
    /** Bruits du disque présents (Craquem. au-dessus de zéro). */
    private boolean noisy;
    private double turnLen = 1.8 * SR;
    private float pDust, pTick, pPop, tickG, surfG, rumbG;
    private double wowK;

    void set(int fam, float k, float w, float s) {
        if (fam == family && k == crackle && w == wow && s == sat) return;
        family = fam; crackle = k; wow = w; sat = s;
        turnLen = fam == SP78 ? 60.0 / 78 * SR : 1.8 * SR;
        turn = Long.MIN_VALUE;
        noisy = fam != TAPE && k > 0.001f;
        float cells = (float) SR / CELL;
        pDust = 30 * k * k / cells;
        pTick = 4 * k * k / cells;
        pPop = 0.35f * k * k / cells;
        float in = Math.min(1f, k / 0.1f);       // extinction douce vers zéro
        tickG = db(-12 + 12 * k) * in;
        surfG = db(-64 + 22 * k) * in / 0.235f;
        rumbG = db(-56 + 16 * k) * in / 0.0172f;
        wowK = w > 0.001f ? w * 0.008 : 0;
        if (wowK == 0) wowMod = 0;
    }

    private static float db(double x) { return (float) Math.pow(10, x / 20); }

    // ---- place dans le sillon ----
    private int seed;
    /** Longueur des morceaux déjà enchaînés : le tour continue d'un morceau à l'autre. */
    private double base;
    private long cell = Long.MIN_VALUE, turn = Long.MIN_VALUE;

    /** Autre morceau posé sur la platine. */
    void track(int s) { seed = s; base = 0; cell = turn = Long.MIN_VALUE; }

    /** Enchaînement sans blanc : le morceau fini (en trames) reste derrière la tête, le sillon continue. */
    void follow(double frames) { base += frames; }

    /** Hachage entier : même graine, même endroit, même tirage. */
    private static int hash(int seed, long n, int salt) {
        int x = seed ^ (int) (n * 0x9E3779B9L) ^ salt * 0x85EBCA6B;
        x ^= x >>> 16; x *= 0x7FEB352D;
        x ^= x >>> 15; x *= 0x846CA68B;
        x ^= x >>> 16; x += 0x6D2B79F5 * salt;
        x ^= x >>> 15; x *= 0x2C1B3C6D;
        return x ^ x >>> 14;
    }

    /** Tirage entre 0 et 1 pour cet endroit. */
    private float draw(long n, int salt) { return (hash(seed, n, salt) >>> 8) / 16777216f; }

    // ---- musique : voile et distorsion ----
    private double wowMod;
    private float bend, sqL, sqR;
    private static final float A_DC = pole(20);

    /** Écart de vitesse dû au voile du disque, à ajouter au multiplicateur de vitesse. */
    double warp() { return wowMod; }

    /** Avancement du morceau (0..1) : la distorsion grandit vers l'étiquette. */
    void progress(double f) { bend = (float) (sat * 0.25 * (0.3 + 0.7 * f * f)); }

    /** La musique telle que le disque la rend : 78 tours en mono, puis distorsion (sans compression). */
    void shape(float[] fr) {
        if (family == SP78) fr[0] = fr[1] = (fr[0] + fr[1]) * 0.5f;
        if (sat <= 0.001f) return;
        float l2 = fr[0] * fr[0], r2 = fr[1] * fr[1];
        sqL += (l2 - sqL) * A_DC;
        sqR += (r2 - sqR) * A_DC;
        fr[0] += bend * (l2 - sqL);              // carré sans sa composante continue
        fr[1] += bend * (r2 - sqR);
    }

    // ---- voix des tics : sinus amortis, par rotation complexe ----
    private final float[] re = new float[VOICES], im = new float[VOICES], cr = new float[VOICES], ci = new float[VOICES];
    private final float[] gl = new float[VOICES], gr = new float[VOICES];
    private final int[] left = new int[VOICES];

    /** Gain d'un sinus amorti pour que sa crête vaille 1. */
    private static double norm(double w, double tau) {
        double th = Math.atan(w * tau);
        return Math.exp(th / (w * tau)) / Math.sin(th);
    }

    /**
     * @param rnd   tirage : signe et position gauche-droite
     * @param speed vitesse de la tête : hauteur et durée la suivent
     */
    private void ring(double hz, double tau, float amp, int rnd, double speed) {
        double s = Math.max(0.25, Math.min(3, speed));
        hz = Math.min(16000, hz * s);
        tau /= s;
        int v = 0;
        float low = Float.MAX_VALUE;
        for (int i = 0; i < VOICES; i++) {
            float e = left[i] <= 0 ? -1 : (re[i] * re[i] + im[i] * im[i]) * Math.max(gl[i] * gl[i], gr[i] * gr[i]);
            if (e < low) { low = e; v = i; }
        }
        double w = TWO_PI * hz / SR, dec = Math.exp(-1 / (tau * SR));
        float a = (float) (amp * norm(TWO_PI * hz, tau)) * ((rnd & 1) == 0 ? 1 : -1);
        float pan = family == SP78 ? 0 : ((rnd >>> 8 & 0xFFFF) / 65535f * 2 - 1) * 0.6f;
        re[v] = 1; im[v] = 0;
        cr[v] = (float) (dec * Math.cos(w));
        ci[v] = (float) (dec * Math.sin(w));
        gl[v] = a * Math.min(1f, 1 - pan);
        gr[v] = a * Math.min(1f, 1 + pan);
        left[v] = (int) (tau * SR * 9) + 1;      // -78 dB
    }

    // ---- défauts : un même tic à chaque tour, au même angle, pendant 8 tours ----
    private final long[] flawCell = new long[FLAWS];
    private final float[] flawAmp = new float[FLAWS];
    private final double[] flawHz = new double[FLAWS];
    private final int[] flawRnd = new int[FLAWS];

    private void planTurn(long n) {
        turn = n;
        for (int j = 0; j < FLAWS; j++) {
            long at = n - Math.round(8.0 * j / FLAWS);
            long key = Math.floorDiv(at, 8L) * FLAWS + j;
            if (draw(key, 11) >= 0.9f * crackle) { flawCell[j] = Long.MIN_VALUE; continue; }
            double angle = 0.05 + 0.9 * draw(key, 12);
            // à une cellule près (1,5 ms) d'un tour à l'autre
            flawCell[j] = (long) Math.floor((n + angle) * turnLen / CELL) + Math.round(draw(n * FLAWS + j, 13) * 2 - 1);
            flawAmp[j] = db(-24 + 10 * draw(key, 14)) * (float) Math.sqrt(Math.sin(Math.PI * (Math.floorMod(at, 8L) + 0.5) / 8));
            flawHz[j] = 2000 + 2500 * draw(key, 15);
            flawRnd[j] = hash(seed, key, 16);
        }
    }

    /** La tête entre dans une cellule du sillon : le hachage décide si un tic part, et lequel. */
    private void enter(long c, double speed) {
        double at = (c + 0.5) * CELL / turnLen;
        long n = (long) Math.floor(at);
        if (n != turn) planTurn(n);
        // densité tirée par quart de tour : des passages calmes, d'autres sales
        float q = draw((long) Math.floor(at * 4), 1);
        float relief = q < 0.5f ? 0.25f : q < 0.85f ? 1f : 4f;
        float u = draw(c, 2) / relief;
        if (u < pDust + pTick + pPop) {
            float level = draw(c, 3), tone = draw(c, 4);
            int rnd = hash(seed, c, 5);
            if (u < pPop) ring(350 + 450 * tone, 0.002, db(-18 + 6 * level) * tickG, rnd, speed);
            else if (u < pPop + pTick) ring(2000 + 2500 * tone, 0.00035, db(-24 + 10 * level) * tickG, rnd, speed);
            else ring(5000 + 4000 * tone, 0.00012, db(-36 + 12 * level) * tickG, rnd, speed);
        }
        for (int j = 0; j < FLAWS; j++)
            if (flawCell[j] == c) ring(flawHz[j], 0.00035, flawAmp[j] * tickG, flawRnd[j], speed);
    }

    // ---- diamant : pose et relevé ----
    /** Le diamant est posé (lecture lancée, relevé pas encore fait). */
    private boolean down;
    /** Relevé en cours : le plateau finit de s'arrêter sans qu'on entende la musique. */
    private boolean lifted;
    private int idle;
    /** Montée du bruit de fond après la pose. */
    private float rise = 1;
    private static final float RISE = 1f / (0.150f * SR);
    private static final int[] DROP_AT = {0, 35 * SR / 1000, 90 * SR / 1000};
    private static final float[] DROP_DB = {-6, -10, -14};
    private static final double[] DROP_HZ = {2600, 3500, 3000};
    private int dropT = -1;
    private double thumpPh, thumpHz, thumpSweep;
    private float thumpA, thumpDec, sweepDec, touchG;
    private float tRe, tIm, tCr, tCi;
    private int tLeft;

    /**
     * Suit le diamant, une fois par bloc de n trames.
     * @param data le morceau peut avancer (un flux en attente ne fait pas poser le diamant)
     */
    void needle(boolean play, boolean scrub, double rate, boolean data, float meca, int n) {
        if (play || scrub) { idle = 0; lifted = false; }
        if (play) {
            if (down || !data) return;
            down = true;
            // repris pendant un geste au doigt : on touche déjà le disque, pas de choc
            if (noisy && !scrub) {
                rise = 0;
                dropT = 0;
                thump(-12, 45, 25, 0.028, meca);
            }
        } else if (down && !scrub && (idle += n) >= SR / 5 && Math.abs(rate) < 0.15) {
            down = false;
            if (noisy) {
                lifted = true;
                dropT = -1;
                thump(-18, 55, 0, 0.015, meca);
                touchTick(900, 0.001, -6);
            }
        }
    }

    boolean lifted() { return lifted; }
    /** Le relevé est encore à venir : le fil audio ne doit pas s'endormir. */
    boolean waiting() { return noisy && down; }

    private void thump(double level, double hz, double sweep, double tau, float meca) {
        thumpHz = hz;
        thumpSweep = sweep;
        thumpPh = 0;
        thumpDec = (float) Math.exp(-1 / (tau * SR));
        sweepDec = thumpDec;
        touchG = db(level) * meca;
        thumpA = (float) norm(TWO_PI * (hz + sweep), tau);
        tLeft = 0;
    }

    private void touchTick(double hz, double tau, double under) {
        double w = TWO_PI * hz / SR, dec = Math.exp(-1 / (tau * SR));
        tCr = (float) (dec * Math.cos(w));
        tCi = (float) (dec * Math.sin(w));
        tRe = (float) (db(under) * norm(TWO_PI * hz, tau));
        tIm = 0;
        tLeft = (int) (tau * SR * 9) + 1;
    }

    /** Choc et tics de la pose ou du relevé, trame suivante. */
    private float touch() {
        float s = 0;
        if (thumpA > 0) {
            thumpPh += TWO_PI * (thumpHz + thumpSweep) / SR;
            thumpSweep *= sweepDec;
            thumpA *= thumpDec;
            s = (float) Math.sin(thumpPh) * thumpA;
            if (thumpA < 1e-4f) thumpA = 0;
        }
        if (dropT >= 0) {
            for (int i = 0; i < DROP_AT.length; i++) if (dropT == DROP_AT[i]) touchTick(DROP_HZ[i], 0.00035, DROP_DB[i]);
            if (++dropT > DROP_AT[DROP_AT.length - 1]) dropT = -1;
        }
        if (tLeft > 0) {
            tLeft--;
            float a = tRe * tCr - tIm * tCi;
            tIm = tRe * tCi + tIm * tCr;
            tRe = a;
            s += tIm;
        }
        return s * touchG;
    }

    // ---- bruit de sillon et grondement ----
    private int rng = 0x1F123BB5, slow;
    private float v, breath = 1, aLp;
    private float lpL, lpR, hpL, hpR, ru1, ru2, ru3;
    private static final float A_V = (float) (1 - Math.exp(-1 / (0.005 * SR)));
    private static final float A_HP = pole(150), A_RUMBLE = pole(45), A_SUB = pole(15);

    private static float pole(double hz) { return (float) (1 - Math.exp(-TWO_PI * hz / SR)); }

    private float noise() {
        rng ^= rng << 13;
        rng ^= rng >>> 17;
        rng ^= rng << 5;
        return rng / 2147483648f;
    }

    /**
     * Ajoute les bruits du disque à la trame.
     * @param p place dans le morceau (trames)
     * @param r avance de la tête pendant cette trame (0 : arrêtée, ou flux en attente)
     */
    void add(double p, double r, float volume, float[] fr) {
        double speed = Math.abs(r), g = p + base;
        v += ((float) Math.min(1, speed) - v) * A_V;
        if (v < 1e-6f) v = 0;
        // ce qui change lentement avec le tour et la vitesse : toutes les 32 trames
        if ((slow++ & 31) == 0 && (noisy || wowK > 0)) {
            double a = g / turnLen;
            a = TWO_PI * (a - Math.floor(a));
            double s1 = Math.sin(a), s2 = 2 * s1 * Math.cos(a);
            wowMod = wowK * (s1 + 0.3 * s2);
            breath = (float) (1 + 0.20 * s1 + 0.10 * s2);
            aLp = pole(2500 * Math.max(0.3, Math.min(2, speed)));
        }
        float L = 0, R = 0;
        if (noisy) {
            long c = (long) Math.floor(g / CELL);
            if (c != cell) {
                // saut plus grand qu'une cellule (placement) : on se recale sans rien jouer
                if (c == cell + 1 || c == cell - 1) enter(c, speed);
                cell = c;
            }
            for (int i = 0; i < VOICES; i++) {
                if (left[i] <= 0) continue;
                left[i]--;
                float a = re[i] * cr[i] - im[i] * ci[i], b = re[i] * ci[i] + im[i] * cr[i];
                re[i] = a;
                im[i] = b;
                L += b * gl[i];
                R += b * gr[i];
            }
            L = Math.max(-0.25f, Math.min(0.25f, L));
            R = Math.max(-0.25f, Math.min(0.25f, R));
            if (rise < 1) rise = Math.min(1f, rise + RISE);
            if (v > 0) {
                float w = noise() * 0.85f;
                lpL += (w + noise() * 0.5f - lpL) * aLp;
                lpR += (w + noise() * 0.5f - lpR) * aLp;
                hpL += (lpL - hpL) * A_HP;
                hpR += (lpR - hpR) * A_HP;
                ru1 += (noise() - ru1) * A_RUMBLE;
                ru2 += (ru1 - ru2) * A_RUMBLE;
                ru3 += (ru2 - ru3) * A_SUB;
                float s = surfG * breath * rise, low = (ru2 - ru3) * rumbG * rise;
                L += (lpL - hpL) * s + low;
                R += (lpR - hpR) * s + low;
            }
            L *= v;
            R *= v;
        }
        float t = touch();
        fr[0] += (L + t) * volume;
        fr[1] += (R + t) * volume;
    }
}
