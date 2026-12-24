package com.spin.player;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

/**
 * Le disque : la pochette tourne comme l'étiquette d'un vinyle (16 tours ⅔) au centre d'un
 * disque gravé, dans un cadran dont l'arc montre l'avancement. On le fait tourner au doigt
 * pour avancer ou reculer, avec de l'élan ; retenu et frotté d'avant en arrière, il scratche ;
 * un simple toucher met en pause ou relance.
 */
public class DiscView extends View {
    /** Rotation du disque en lecture : 100° par seconde de musique (16 tours ⅔ par minute). Au doigt : voir Course. */
    private static final double RAD_PER_SEC = Math.toRadians(100);
    private static final double DECAY_S = 0.9;
    private static final double MAX_VEL = 10 * RAD_PER_SEC;
    private static final double MIN_VEL = 0.15;

    private final AudioEngine engine;
    private final Runnable onTap;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arc = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rf = new RectF();
    private final Matrix m = new Matrix();
    private final float d;
    private final Drawable note;

    private float lastAngle, downX, downY;
    private boolean moved;
    private double tickAccum, velocity;
    /** Doigt suivi (le premier posé), -1 si aucun. */
    private int finger = -1;
    /** Disque pris : il s'arrête sous le doigt et le suit. */
    private boolean held;
    private final Course course = new Course();
    /** Rotation due au geste, pas encore dessinée. */
    private double turn;
    /** Vitesse du doigt : rotation et heure (ms) depuis la dernière mesure. */
    private double velTurn;
    private long downAt, lastMoveAt, lastFrameNs;
    private static final int HOLD_MS = 120, TAP_MS = 450;
    private final Runnable hold = this::grab;
    private boolean flinging, touching;
    private float touchGlow;

    // ---------- bulle de temps : position visée et écart pendant qu'on tourne le disque ----------
    private static final String BUB_WIDE = "88:88\u2009/\u200988:88", BUB_WIDE_H = "8:88:88\u2009/\u20098:88:88";
    private static final String BUB_EDGE = "Pas encore chargé";
    private final Paint bubBg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bubT1 = new Paint(Paint.ANTI_ALIAS_FLAG), bubT2 = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF bubRf = new RectF();
    private final DecelerateInterpolator bubEase = new DecelerateInterpolator();
    private static final android.view.animation.AccelerateDecelerateInterpolator PULSE = new android.view.animation.AccelerateDecelerateInterpolator();
    /** Bulle à l'écran (y compris pendant sa disparition) ; au-dessus du centre (doigt posé en bas). */
    private boolean bubOn, bubAbove, bubHours;
    /** La bulle suit le geste en cours (grand tour ou élan) ; sinon elle reste cachée ou finit de disparaître. */
    private boolean bubLive;
    private long bubShownAt, bubIdleAt;
    private double bubAnchor, bubTarget;
    private float bubSize1, bubSize2, bubW, bubWH;
    // textes refaits seulement quand une valeur affichée change (pas d'allocation à chaque image)
    private long bubT = -1, bubL = -2, bubD = Long.MIN_VALUE;
    private boolean bubEdge;
    private String bubLine1 = "", bubLine2 = "";
    private int bubColor2 = Style.TEXT2;


    private final Runnable flingStep = new Runnable() {
        @Override public void run() {
            if (!flinging) return;
            long now = System.nanoTime();
            double dt = Math.min(0.05, (now - lastFrameNs) / 1e9);
            lastFrameNs = now;
            velocity *= Math.exp(-dt / DECAY_S);
            double motor = engine.mode == AudioEngine.PLAY ? (engine.reverse ? -engine.speed : engine.speed) : 0;
            double lim = 11 * dt;
            double moved = Math.max(-lim, Math.min(lim, course.add(Math.toDegrees(velocity * dt)) + motor * dt)) * AudioEngine.SR;
            double before = engine.scrubTarget;
            advance(moved, (velocity + motor * RAD_PER_SEC) * dt, now);
            tick(velocity * dt);
            boolean hitEdge = engine.scrubTarget == before && Math.abs(moved) > 1e-3;
            if (Math.abs(velocity) < MIN_VEL || hitEdge || !engine.hasTape()) {
                stopFling();
                release();
            } else postOnAnimation(this);
        }
    };

    public DiscView(Context c, AudioEngine e, Runnable onTap) {
        super(c);
        engine = e;
        this.onTap = onTap;
        setClickable(true);       // annoncé touchable par TalkBack
        setFocusable(false);      // mais pas d'arrêt de plus à la croix directionnelle
        d = c.getResources().getDisplayMetrics().density;
        note = c.getDrawable(R.drawable.ic_music).mutate();
        arc.setStyle(Paint.Style.STROKE);
        arc.setStrokeCap(Paint.Cap.ROUND);
        bubBg.setStyle(Paint.Style.FILL);
        bubT1.setTypeface(Style.bold());
        bubT1.setFontFeatureSettings("tnum");
        bubT1.setTextAlign(Paint.Align.CENTER);
        bubT2.setTypeface(Style.medium());
        bubT2.setFontFeatureSettings("tnum");
        bubT2.setTextAlign(Paint.Align.CENTER);
        setContentDescription("Disque : touchez pour lecture ou pause, tournez pour avancer ou reculer, faites des va-et-vient pour scratcher");
    }

    /** Lecture ou pause : toucher simple, ou double-toucher de TalkBack. */
    @Override public boolean performClick() {
        super.performClick();
        if (onTap != null) onTap.run();
        return true;
    }

    /** Arrête l'élan. Un disque retenu au doigt le reste (morceau suivant pendant un scratch). */
    public void stopSpin() {
        if (flinging) { stopFling(); release(); }
    }

    /** Lâche le disque, sans élan ni toucher : geste interrompu, disque caché ou déplacé, application quittée. */
    public void letGo() {
        finger = -1;
        touching = false;
        removeCallbacks(hold);
        boolean was = held || flinging;
        stopFling();
        if (was) release();
        invalidate();
    }

    @Override protected void onDetachedFromWindow() { letGo(); super.onDetachedFromWindow(); }

    @Override public void onVisibilityAggregated(boolean visible) {
        super.onVisibilityAggregated(visible);
        if (!visible) letGo();
    }

    /** Le doigt prend le disque : il s'arrête dessous. */
    private void grab() {
        removeCallbacks(hold);
        if (held || !engine.hasTape()) return;
        held = true;
        engine.beginScrub();
        invalidate();
    }

    /** Fin du geste : la lecture reprend, et le disque tourne à partir d'où il est. */
    private void release() {
        held = false;
        bubLive = false;
        engine.endScrub();
        lastPos = engine.pos;
    }

    /** Avance la musique (trames) et le disque (radians) ; contre une limite, il bute et glisse sous le doigt. */
    private void advance(double samples, double da, long ns) {
        double before = engine.scrubTarget;
        engine.scrubBy(samples, ns);
        double part = samples == 0 ? 1 : (engine.scrubTarget - before) / samples;
        turn += da * Math.max(0, Math.min(1, part));
    }

    private void showBubble(float y) {
        if (bubLive) return;
        bubLive = true;
        bubD = Long.MIN_VALUE;
        long now = SystemClock.uptimeMillis();
        // encore à l'écran (elle disparaissait) : elle revient tout de suite
        bubShownAt = bubOn ? now - 120 : now;
        if (!bubOn) bubAbove = y >= getHeight() / 2f;   // dans la moitié opposée au doigt
        bubIdleAt = now;
        bubOn = true;
    }

    private void stopFling() {
        flinging = false;
        removeCallbacks(flingStep);
    }

    private void tick(double da) {
        tickAccum += da;
        if (Math.abs(tickAccum) > Math.PI / 16) {
            tickAccum = 0;
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        }
    }

    // ---------- rendu ----------
    static final int V_BLACK = 0, V_COLOR = 1, V_CLEAR = 2, V_MARBLE = 3, V_PICTURE = 4, V_WHITE = 5,
            V_LIQUID = 6, V_CINC = 7, V_SPLATTER = 8, V_SMOKE = 9, V_ZOETROPE = 10, V_GALAXY = 11;

    /** Matières transparentes : on voit le verre au travers. */
    private static boolean clear(int st) { return st == V_CLEAR || st == V_SMOKE || st == V_LIQUID; }

    /** Matières dessinées dans une texture qui tourne avec le disque. */
    private static boolean textured(int st) { return st == V_MARBLE || st == V_CINC || st == V_SPLATTER || st == V_SMOKE || st == V_GALAXY; }
    /** Couches fixes (la lumière ne tourne pas) : sous la partie qui tourne, et par-dessus. */
    private Bitmap under, over;
    private String layerKey;
    private final Paint bp = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final android.graphics.Path path = new android.graphics.Path();

    private static int vinylColor(int style, int acc) {
        switch (style) {
            case V_COLOR: {
                float[] h = new float[3];
                android.graphics.Color.colorToHSV(acc, h);
                // noir ou blanc de la pochette : le disque est noir ou blanc
                if (h[1] < 0.1f) return Style.mix(acc, 0xFF000000, 0.12f) | 0xFF000000;
                return Style.mix(acc, 0xFF000000, 0.5f) | 0xFF000000;
            }
            case V_CLEAR: return Style.alpha(acc, 0x2A);
            case V_LIQUID: return Style.alpha(acc, 0x1E);
            case V_SMOKE: return 0x3A2A2A32;
            case V_ZOETROPE: {
                float[] h = new float[3];
                android.graphics.Color.colorToHSV(acc, h);
                return h[1] < 0.1f ? 0xFF16161A : Style.mix(acc, 0xFF000000, 0.62f) | 0xFF000000;
            }
            case V_MARBLE: return Style.mix(acc, 0xFF000000, 0.3f) | 0xFF000000;
            case V_WHITE: return 0xFFE4E4E8;
            default: return 0xFF121215;
        }
    }

    /** Graine stable par album : les plages gravées (et le marbre) ne changent pas d'un morceau à l'autre. */
    private static long seed() {
        Player pl = Player.get();
        Track t = pl != null ? pl.current() : null;
        return t == null ? 7 : t.albumKey().hashCode();
    }

    /** Travail lourd (sillons, textures) : sur un fil à part, l'image d'avant reste affichée en attendant. */
    private static final java.util.concurrent.ExecutorService worker = java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "spin-disc");
        t.setPriority(Thread.MIN_PRIORITY + 1);
        return t;
    });
    private String pendingLayers, pendingTex;

    private void ensureLayers(float D, float L, int style, int acc) {
        long sd = seed();
        String key = Math.round(D) + "/" + style + "/" + (style == V_BLACK || style == V_PICTURE ? 0 : acc) + "/" + sd;
        if (key.equals(layerKey)) return;
        if (under == null) {               // premier affichage : tout de suite
            Bitmap[] r = buildLayers(D, L, style, acc, sd);
            under = r[0]; over = r[1]; layerKey = key;
            return;
        }
        if (key.equals(pendingLayers)) return;
        pendingLayers = key;
        worker.execute(() -> {
            Bitmap[] r = buildLayers(D, L, style, acc, sd);
            post(() -> {
                if (!key.equals(pendingLayers)) return;
                under = r[0]; over = r[1]; layerKey = key; pendingLayers = null;
                invalidate();
            });
        });
    }

    private Bitmap[] buildLayers(float D, float L, int style, int acc, long sd) {
        int S = (int) Math.ceil(2 * (D * 1.12f + 14 * d));
        float o = S / 2f;
        java.util.Random rnd = new java.util.Random(sd);
        boolean light = style != V_BLACK && style != V_PICTURE;
        boolean clr = clear(style);
        int tintAcc = style == V_SMOKE ? 0xFF6A6A78 : acc;

        // dessous : ombre portée et couleur de la galette
        Bitmap under = Bitmap.createBitmap(S, S, Bitmap.Config.ARGB_8888);
        Canvas uc = new Canvas(under);
        Paint q = new Paint(Paint.ANTI_ALIAS_FLAG);
        // la lumière vient d'en haut à droite : l'ombre tombe en bas à gauche
        float sx = -7 * d, sy = 10 * d;
        q.setShader(new RadialGradient(o + sx, o + sy, D * 1.1f, new int[]{clr ? 0x18000000 : 0xB0000000,
                clr ? 0x26000000 : 0x90000000, 0}, new float[]{0f, 0.88f, 1f}, Shader.TileMode.CLAMP));
        uc.drawCircle(o + sx, o + sy, D * 1.1f, q);
        q.setShader(null);
        if (clr) {
            // lumière colorée qui traverse le disque et se pose sur le verre, décalée en bas à gauche
            int tint = tintAcc | 0xFF000000;
            float tx = o - D * 0.12f, ty = o + D * 0.16f;
            q.setShader(new RadialGradient(tx, ty, D * 1.05f, new int[]{Style.alpha(tint, 0x46), Style.alpha(tint, 0x30), 0},
                    new float[]{0f, 0.8f, 1f}, Shader.TileMode.CLAMP));
            uc.drawCircle(tx, ty, D * 1.05f, q);
            q.setShader(null);
        }
        if (!textured(style) && style != V_PICTURE) {
            int base = vinylColor(style, acc);
            q.setShader(new RadialGradient(o, o - D * 0.2f, D * 1.25f, Style.mix(base, 0xFFFFFFFF, light ? 0.08f : 0.035f),
                    Style.mix(base, 0xFF000000, 0.25f) & 0xFFFFFFFF | (base & 0xFF000000), Shader.TileMode.CLAMP));
            uc.drawCircle(o, o, D, q);
            q.setShader(null);
        }

        // dessus : sillons, plages, zone de fin, reflets fixes, tranche
        Bitmap over = Bitmap.createBitmap(S, S, Bitmap.Config.ARGB_8888);
        Canvas oc = new Canvas(over);
        q.setStyle(Paint.Style.STROKE);
        float rOut = D * 0.972f, rIn = D * 0.49f;
        // sillons : anneaux jointifs d'un pixel, à la luminosité qui varie doucement (pas de moiré)
        q.setStrokeWidth(1.05f);
        float ph1 = rnd.nextFloat() * 10, ph2 = rnd.nextFloat() * 10;
        for (float r = rOut; r > rIn; r -= 1f) {
            float x = r / d;
            float v = 0.5f + 0.3f * (float) Math.sin(x * 0.9f + ph1) * (float) Math.sin(x * 0.13f + ph2) + 0.2f * rnd.nextFloat();
            float gk = clr ? 0.35f : 1f; // translucide : des sillons à peine marqués, on voit au travers
            if (v > 0.55f) q.setColor(Style.alpha(0xFFFFFF, Math.round((v - 0.55f) * (light ? 60 : 44) * gk)));
            else q.setColor(Style.alpha(0x000000, Math.round((0.55f - v) * 90 * gk)));
            oc.drawCircle(o, o, r, q);
        }
        // plages : des séparations plus lisses entre les morceaux
        int bands = 5 + rnd.nextInt(5);
        float span = rOut - rIn - 8 * d;
        float[] cuts = new float[bands];
        for (int k = 0; k < bands; k++) cuts[k] = rIn + 4 * d + span * (k + 0.3f + rnd.nextFloat() * 0.4f) / bands;
        for (float r : cuts) {
            q.setStrokeWidth(2.2f * d);
            q.setColor(Style.alpha(0x000000, light ? 0x30 : 0x55));
            oc.drawCircle(o, o, r, q);
            q.setStrokeWidth(0.8f * d);
            q.setColor(Style.alpha(0xFFFFFF, 0x12));
            oc.drawCircle(o, o, r + 1.3f * d, q);
        }
        // zone de fin (lisse) et sillon d'arrivée
        q.setStrokeWidth(0.8f * d);
        q.setColor(Style.alpha(0xFFFFFF, 0x0C));
        oc.drawCircle(o, o, rIn - 3 * d, q);
        oc.drawCircle(o, o, L + (rIn - L) * 0.45f, q);
        // reflets : la lumière fixe accroche les sillons en deux pinceaux opposés
        q.setStyle(Paint.Style.FILL);
        q.setStrokeWidth(0);
        Shader mask = new RadialGradient(o, o, D, new int[]{0, 0, 0xFFFFFFFF, 0xC0FFFFFF},
                new float[]{0f, L / D, 0.72f, 1f}, Shader.TileMode.CLAMP);
        int hi = light ? 0x80FFFFFF : 0x70FFFFFF, lo = light ? 0x2AFFFFFF : 0x22FFFFFF;
        Shader sweep = new SweepGradient(o, o,
                new int[]{0, lo, 0, 0, hi, 0, 0, 0, lo, 0, 0, hi, 0, 0},
                new float[]{0f, 0.05f, 0.1f, 0.27f, 0.355f, 0.44f, 0.5f, 0.5f, 0.55f, 0.6f, 0.77f, 0.855f, 0.94f, 1f});
        q.setShader(new android.graphics.ComposeShader(mask, sweep, android.graphics.PorterDuff.Mode.SRC_IN));
        oc.drawCircle(o, o, D, q);
        q.setShader(null);
        if (clr) {
            // diffusion : la matière s'éclaire du côté de la lumière (en haut à droite), dans la couleur du disque
            int tint = tintAcc | 0xFF000000;
            float lx = o + D * 0.55f, ly = o - D * 0.55f;
            q.setStyle(Paint.Style.FILL);
            Shader glow = new RadialGradient(lx, ly, D * 1.15f,
                    new int[]{Style.alpha(Style.mix(tint, 0xFFFFFFFF, 0.6f), 0x70), Style.alpha(Style.mix(tint, 0xFFFFFFFF, 0.25f), 0x38),
                            Style.alpha(tint, 0x10), 0}, new float[]{0f, 0.35f, 0.75f, 1f}, Shader.TileMode.CLAMP);
            Shader disc = new RadialGradient(o, o, D, new int[]{0, 0, 0xFFFFFFFF}, new float[]{0f, L / D - 0.001f, L / D}, Shader.TileMode.CLAMP);
            q.setShader(new android.graphics.ComposeShader(disc, glow, android.graphics.PorterDuff.Mode.SRC_IN));
            oc.drawCircle(o, o, D, q);
            // la tranche : brillante là où la lumière entre, colorée là où elle ressort (en bas à gauche)
            q.setStyle(Paint.Style.STROKE);
            q.setStrokeWidth(2.4f * d);
            q.setShader(new SweepGradient(o, o,
                    new int[]{Style.alpha(tint, 0x30), Style.alpha(tint, 0xB0), Style.alpha(tint, 0x30), 0x20FFFFFF, 0xC0FFFFFF, 0x20FFFFFF, Style.alpha(tint, 0x30)},
                    new float[]{0f, 0.375f, 0.55f, 0.7f, 0.875f, 0.97f, 1f}));
            oc.drawCircle(o, o, D - 1.3f * d, q);
            q.setShader(null);
            q.setStyle(Paint.Style.FILL);
        }
        // tranche : liseré clair en haut, sombre en bas
        q.setStyle(Paint.Style.STROKE);
        q.setStrokeWidth(1.4f * d);
        q.setShader(new android.graphics.LinearGradient(o, o - D, o, o + D, 0x55FFFFFF, 0x33000000, Shader.TileMode.CLAMP));
        oc.drawCircle(o, o, D - 0.7f * d, q);
        q.setShader(null);
        q.setStrokeWidth(1f * d);
        q.setColor(0x26000000);
        oc.drawCircle(o, o, rOut + 1.5f * d, q);
        return new Bitmap[]{under, over};
    }

    // ---------- matières en texture ----------
    private Bitmap tex;
    private String texKey;

    /** Texture de la matière (calculée une fois par album et par matière). */
    private int texStyle = -1;

    /** Texture prête pour cette matière, ou null le temps qu'elle se calcule. */
    private Bitmap texture(int style, int acc) {
        int p0 = Style.paletteColor(0, acc), p1 = Style.paletteColor(1, Style.mix(acc, 0xFFFFFFFF, 0.5f)),
                p2 = Style.paletteColor(2, Style.mix(acc, 0xFF000000, 0.4f));
        long sd = seed();
        String key = style + "/" + p0 + "/" + p1 + "/" + p2 + "/" + sd;
        if (key.equals(texKey) && tex != null) return tex;
        if (!key.equals(pendingTex)) {
            pendingTex = key;
            worker.execute(() -> {
                Bitmap b = makeTexture(style, sd, p0, p1, p2);
                post(() -> {
                    if (!key.equals(pendingTex)) return;
                    tex = b; texKey = key; texStyle = style; pendingTex = null;
                    invalidate();
                });
            });
        }
        // en attendant : l'ancienne texture si c'est la même matière (autre album), sinon rien
        return texStyle == style ? tex : null;
    }

    private static Bitmap makeTexture(int style, long sd, int p0, int p1, int p2) {
        java.util.Random r = new java.util.Random(sd * 31 + style);
        float[] g = new float[64 * 64];
        for (int i = 0; i < g.length; i++) g[i] = r.nextFloat();
        switch (style) {
            case V_MARBLE: return marble(sd, p0, p1, p2);
            case V_CINC: return colorInColor(g, p0, p1);
            case V_SPLATTER: return splatter(r, p0, p1, p2);
            case V_SMOKE: return smoke(g);
            default: return galaxy(g, r, p0, p1, p2);
        }
    }

    private static float fbm(float[] g, float x, float y, int oct) {
        float f = 0, amp = 0.5f;
        for (int o = 0; o < oct; o++) { f += amp * noise(g, x, y); x *= 2.03f; y *= 2.03f; amp *= 0.5f; }
        return f;
    }

    private static float smooth(float a, float b, float x) {
        float t = Math.max(0, Math.min(1, (x - a) / (b - a)));
        return t * t * (3 - 2 * t);
    }

    /** Couleur dans la couleur : une galette, et au centre une seconde couleur aux bords qui ondulent. */
    private static Bitmap colorInColor(float[] g, int p0, int p1) {
        int n = 320, h = n / 2;
        int[] px = new int[n * n];
        int outer = Style.mix(p0, 0xFF000000, 0.18f), inner = Style.mix(p1, 0xFFFFFFFF, 0.05f);
        if (Math.abs(lum(outer) - lum(inner)) < 0.12f) inner = lum(outer) > 0.5f ? Style.mix(inner, 0xFF000000, 0.55f) : Style.mix(inner, 0xFFFFFFFF, 0.55f);
        for (int y = 0; y < n; y++)
            for (int x = 0; x < n; x++) {
                float dx = (x - h) / (float) h, dy = (y - h) / (float) h;
                float rr = (float) Math.sqrt(dx * dx + dy * dy), th = (float) Math.atan2(dy, dx);
                float edge = 0.66f + 0.07f * (fbm(g, (float) Math.cos(th) * 2 + 9, (float) Math.sin(th) * 2 + 9, 3) - 0.5f) * 2
                        + 0.03f * (fbm(g, x * 0.03f, y * 0.03f, 3) - 0.5f) * 2;
                float t = smooth(edge - 0.035f, edge + 0.035f, rr);
                int col = Style.mix(inner, outer, t);
                // un léger voile clair au cœur de la couleur intérieure
                col = Style.mix(col, 0xFFFFFFFF, 0.06f * (1 - t) * (1 - rr));
                px[y * n + x] = col | 0xFF000000;
            }
        return Bitmap.createBitmap(px, n, n, Bitmap.Config.ARGB_8888);
    }

    private static float lum(int c) {
        return (0.299f * ((c >> 16) & 255) + 0.587f * ((c >> 8) & 255) + 0.114f * (c & 255)) / 255f;
    }

    /** Éclaboussures : des taches de peinture et leurs gouttelettes sur une galette de couleur. */
    private static Bitmap splatter(java.util.Random r, int p0, int p1, int p2) {
        int n = 512;
        Bitmap b = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        int base = Style.mix(p0, 0xFF000000, 0.22f) | 0xFF000000;
        c.drawColor(base);
        boolean dark = lum(base) < 0.5f;
        int[] paints = {p1 | 0xFF000000, p2 | 0xFF000000, dark ? 0xFFF2F2F4 : 0xFF141418};
        // une couleur trop proche du fond ressort mal : on l'éclaircit ou on l'assombrit
        for (int i = 0; i < paints.length; i++)
            if (Math.abs(lum(paints[i]) - lum(base)) < 0.15f) paints[i] = dark ? Style.mix(paints[i], 0xFFFFFFFF, 0.5f) : Style.mix(paints[i], 0xFF000000, 0.5f);
        Paint q = new Paint(Paint.ANTI_ALIAS_FLAG);
        android.graphics.Path path = new android.graphics.Path();
        for (int k = 0; k < 3; k++) {
            q.setColor(paints[k]);
            int splats = 4 + r.nextInt(3);
            for (int s = 0; s < splats; s++) {
                float cx = n * (0.12f + 0.76f * r.nextFloat()), cy = n * (0.12f + 0.76f * r.nextFloat());
                float rad = n * (0.025f + 0.05f * r.nextFloat());
                // la tache : un contour irrégulier
                path.reset();
                int pts = 22;
                float[] w = new float[5];
                for (int i = 0; i < 5; i++) w[i] = r.nextFloat() * 6.28f;
                for (int i = 0; i <= pts; i++) {
                    double a = i * 2 * Math.PI / pts;
                    float rr = rad * (1 + 0.28f * (float) Math.sin(a * 3 + w[0]) + 0.18f * (float) Math.sin(a * 5 + w[1]) + 0.12f * (float) Math.sin(a * 8 + w[2]));
                    float x = cx + (float) Math.cos(a) * rr, y = cy + (float) Math.sin(a) * rr;
                    if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
                }
                path.close();
                c.drawPath(path, q);
                // projections : traînées fines et gouttes autour
                int drops = 10 + r.nextInt(14);
                for (int i = 0; i < drops; i++) {
                    double a = r.nextFloat() * 2 * Math.PI;
                    float dist = rad * (1.2f + 2.6f * r.nextFloat() * r.nextFloat());
                    float dr = rad * (0.05f + 0.18f * r.nextFloat()) * (1.6f - dist / (rad * 4));
                    float x = cx + (float) Math.cos(a) * dist, y = cy + (float) Math.sin(a) * dist;
                    if (r.nextFloat() < 0.35f) {
                        q.setStrokeWidth(Math.max(1.5f, dr * 0.9f));
                        q.setStyle(Paint.Style.STROKE);
                        q.setStrokeCap(Paint.Cap.ROUND);
                        c.drawLine(cx + (float) Math.cos(a) * rad * 0.8f, cy + (float) Math.sin(a) * rad * 0.8f, x, y, q);
                        q.setStyle(Paint.Style.FILL);
                    }
                    c.drawCircle(x, y, Math.max(1.2f, dr), q);
                }
            }
            // poussière de peinture fine sur toute la surface
            for (int i = 0; i < 160; i++) c.drawCircle(r.nextFloat() * n, r.nextFloat() * n, 0.8f + 1.6f * r.nextFloat(), q);
        }
        return b;
    }

    /** Fumé : des volutes grises dans une galette transparente. */
    private static Bitmap smoke(float[] g) {
        int n = 320;
        int[] px = new int[n * n];
        for (int y = 0; y < n; y++)
            for (int x = 0; x < n; x++) {
                float u = x * 0.012f, v = y * 0.012f;
                // déformation du domaine : des volutes plutôt que des taches
                float wx = fbm(g, u + 3.1f, v + 1.7f, 4), wy = fbm(g, u + 8.3f, v + 2.8f, 4);
                float f = fbm(g, u + 2.4f * wx, v + 2.4f * wy, 5);
                float dens = smooth(0.32f, 0.72f, f);
                float wisp = smooth(0.55f, 0.75f, fbm(g, u * 2 + 5 * wy, v * 2 + 5 * wx, 3));
                int col = Style.mix(0xFF101014, 0xFF9A9AA6, wisp * 0.55f);
                int a = Math.round(40 + 175 * dens);
                px[y * n + x] = (a << 24) | (col & 0xFFFFFF);
            }
        return Bitmap.createBitmap(px, n, n, Bitmap.Config.ARGB_8888);
    }

    /** Galaxie : une nébuleuse en spirale aux couleurs de la pochette, et des étoiles. */
    private static Bitmap galaxy(float[] g, java.util.Random r, int p0, int p1, int p2) {
        int n = 384, h = n / 2;
        int[] px = new int[n * n];
        int deep = 0xFF07070E;
        int c1 = Style.mix(p0, 0xFFFFFFFF, lum(p0) < 0.2f ? 0.35f : 0.05f), c2 = Style.mix(p1, 0xFFFFFFFF, lum(p1) < 0.2f ? 0.45f : 0.1f);
        int c3 = Style.mix(p2, 0xFF5A3CFF, 0.55f);
        for (int y = 0; y < n; y++)
            for (int x = 0; x < n; x++) {
                float dx = (x - h) / (float) h, dy = (y - h) / (float) h;
                float rr = (float) Math.sqrt(dx * dx + dy * dy) + 1e-4f, th = (float) Math.atan2(dy, dx);
                float arm = 0.5f + 0.5f * (float) Math.cos(2 * th - 5.2f * Math.log(rr) + 3 * fbm(g, x * 0.02f, y * 0.02f, 3));
                float neb = fbm(g, x * 0.018f + 4, y * 0.018f + 7, 5);
                float k = smooth(0.25f, 0.95f, arm) * smooth(0.3f, 0.75f, neb) * (1 - smooth(0.75f, 1.02f, rr));
                float tone = smooth(0.36f, 0.64f, fbm(g, x * 0.012f + 11, y * 0.012f + 3, 3));
                int neb1 = tone < 0.5f ? Style.mix(c3, c1, tone * 2) : Style.mix(c1, c2, (tone - 0.5f) * 2);
                // un voile violet profond entre les bras, puis la nébuleuse
                int col = Style.mix(deep, Style.mix(c3, 0xFF000000, 0.55f), 0.55f * smooth(0.2f, 0.7f, neb) * (1 - smooth(0.7f, 1f, rr)));
                col = Style.mix(col, neb1, Math.min(1, k * 1.35f));
                // le bulbe : un cœur lumineux
                col = Style.mix(col, Style.mix(c2, 0xFFFFFFFF, 0.6f), 0.5f * (1 - smooth(0f, 0.6f, rr)) * smooth(0.3f, 0.6f, neb));
                px[y * n + x] = col | 0xFF000000;
            }
        Bitmap b = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888); // modifiable : on y dessine les étoiles
        b.setPixels(px, 0, n, 0, 0, n, n);
        Canvas c = new Canvas(b);
        Paint q = new Paint(Paint.ANTI_ALIAS_FLAG);
        for (int i = 0; i < 420; i++) {
            float sz = r.nextFloat();
            q.setColor(Style.alpha(0xFFFFFF, (int) (70 + 185 * r.nextFloat())));
            c.drawCircle(r.nextFloat() * n, r.nextFloat() * n, 0.35f + sz * sz * 1.3f, q);
        }
        // quelques étoiles brillantes avec un halo
        for (int i = 0; i < 9; i++) {
            float x = r.nextFloat() * n, y = r.nextFloat() * n;
            q.setShader(new RadialGradient(x, y, 7, 0xCCFFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
            c.drawCircle(x, y, 7, q);
            q.setShader(null);
            q.setColor(0xFFFFFFFF);
            c.drawCircle(x, y, 1.4f, q);
        }
        return b;
    }

    // ---------- liquide : une chambre de liquide pailleté qui traîne derrière le disque ----------
    private float[][] flakes;
    private Shader liqShader;
    private String liqKey;
    private final Matrix liqM = new Matrix();
    private double liqPos, liqVel, lastAngleDeg = Double.NaN;

    private void drawLiquid(Canvas c, float cx, float cy, float D, float L, int acc, float angle) {
        if (flakes == null) {
            java.util.Random r = new java.util.Random(5);
            flakes = new float[150][];
            for (int i = 0; i < flakes.length; i++)
                flakes[i] = new float[]{r.nextFloat(), r.nextFloat() * 360, 0.6f + r.nextFloat() * 1.6f, r.nextFloat() * 6.28f, r.nextFloat() * 0.6f - 0.3f, r.nextInt(3)};
        }
        // le liquide suit la rotation avec retard, puis continue un peu quand le disque s'arrête
        if (!Double.isNaN(lastAngleDeg)) {
            double da = angle - lastAngleDeg;
            if (da > 180) da -= 360;
            if (da < -180) da += 360;
            liqVel += (da - liqVel) * 0.035;
            liqPos += liqVel;
        }
        lastAngleDeg = angle;
        float rA = L * 1.16f, rB = D * 0.84f;
        int liq = Style.paletteColor(0, acc);
        int liq2 = Style.paletteColor(1, Style.mix(acc, 0xFFFFFFFF, 0.4f));
        // le liquide
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(rB - rA);
        float mid = (rA + rB) / 2;
        String lk = cx + "/" + cy + "/" + liq + "/" + liq2;
        if (liqShader == null || !lk.equals(liqKey)) {
            liqKey = lk;
            liqShader = new SweepGradient(cx, cy, new int[]{Style.alpha(liq, 0xA8), Style.alpha(Style.mix(liq, liq2, 0.6f), 0xA0), Style.alpha(liq, 0xA8),
                    Style.alpha(Style.mix(liq, 0xFF000000, 0.3f), 0xB0), Style.alpha(liq, 0xA8)}, null);
        }
        liqM.setRotate((float) liqPos, cx, cy);
        liqShader.setLocalMatrix(liqM);
        p.setShader(liqShader);
        c.drawCircle(cx, cy, mid, p);
        p.setShader(null);
        // paillettes : elles scintillent quand elles passent dans la lumière (en haut à droite)
        p.setStyle(Paint.Style.FILL);
        int[] fc = {0xFFFFFFFF, Style.mix(liq2, 0xFFFFFFFF, 0.5f), 0xFFFFE08A};
        for (float[] f : flakes) {
            double a = Math.toRadians(f[1] + liqPos * (0.85f + f[4] * 0.3f));
            float rr = rA + (rB - rA) * (0.08f + 0.84f * f[0]) + (float) Math.sin(a * 3 + f[3]) * 2 * d;
            float x = cx + (float) Math.cos(a) * rr, y = cy + (float) Math.sin(a) * rr;
            float lit = 0.5f + 0.5f * (float) Math.cos(a + Math.PI / 4 + f[3] * 0.3f);
            float tw = 0.35f + 0.65f * (0.5f + 0.5f * (float) Math.sin(f[3] + liqPos * 0.30f));
            p.setColor(Style.alpha(fc[(int) f[5]], Math.round(60 + 195 * lit * tw)));
            c.drawCircle(x, y, f[2] * d * (0.7f + 0.6f * lit), p);
        }
        // une bulle d'air qui dérive avec le liquide
        double ba = Math.toRadians(liqPos * 0.9 + 40);
        float br = mid + (rB - rA) * 0.2f;
        float bx = cx + (float) Math.cos(ba) * br, by = cy + (float) Math.sin(ba) * br;
        p.setColor(0x30FFFFFF);
        c.drawCircle(bx, by, 7 * d, p);
        p.setColor(0x90FFFFFF);
        c.drawCircle(bx + 2 * d, by - 2 * d, 2 * d, p);
        // parois de la chambre
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.6f * d);
        p.setColor(0x50FFFFFF);
        c.drawCircle(cx, cy, rA, p);
        c.drawCircle(cx, cy, rB, p);
        p.setStrokeWidth(3f * d);
        p.setColor(0x22000000);
        c.drawCircle(cx, cy, rB + 2.2f * d, p);
        p.setStyle(Paint.Style.FILL);
    }

    // ---------- zootrope : sous la lumière stroboscopique, les dessins s'animent ----------
    private double zooDeg;

    private void drawZoetrope(Canvas c, float cx, float cy, float D, float L, int acc, float angle, float dAngle) {
        zooDeg += dAngle;
        final int N = 12;
        // le stroboscope « fige » les positions : à chaque cran, chaque case montre l'image suivante
        // (un cran tous les 15° : 6,7 images par seconde, sans déplacer les cases)
        int step = (int) Math.floor(zooDeg / 15);
        int ink = Style.paletteColor(1, Style.mix(acc, 0xFFFFFFFF, 0.6f));
        if (lum(ink) < 0.35f) ink = Style.mix(ink, 0xFFFFFFFF, 0.6f);
        int ink2 = 0xFFF4F4F6;
        p.setStyle(Paint.Style.FILL);
        // anneau extérieur : une balle qui rebondit
        float rz = D * 0.8f, cell = D * 0.19f;
        for (int j = 0; j < N; j++) {
            int f = Math.floorMod(j + step, N);
            float ph = f / (float) N;
            float hgt = (float) Math.abs(Math.sin(Math.PI * ph));
            float squash = hgt < 0.15f ? 1 + (0.15f - hgt) * 2.4f : 1;
            c.save();
            c.rotate(j * 360f / N, cx, cy);
            float gx = cx, gy = cy - rz + cell * 0.55f;   // le sol, vers le centre
            p.setColor(Style.alpha(ink2, 0x55));
            c.drawRect(gx - cell * 0.32f, gy, gx + cell * 0.32f, gy + 2f * d, p);
            float br = cell * 0.2f;
            float by = gy - br / squash - hgt * cell * 0.75f;
            p.setColor(ink);
            c.drawOval(gx - br * squash, by - br / squash, gx + br * squash, by + br / squash, p);
            c.restore();
        }
        // anneau intérieur : une fleur qui tourne et respire
        final int N2 = 12;
        float rf = D * 0.6f, fs = D * 0.085f;
        for (int j = 0; j < N2; j++) {
            int f = Math.floorMod(j + step, N2);
            float ph = f / (float) N2;
            c.save();
            c.rotate(j * 360f / N2 + 15, cx, cy);
            float fx = cx, fy = cy - rf;
            c.rotate(ph * 72, fx, fy);
            float pet = fs * (0.7f + 0.3f * (float) Math.sin(ph * 2 * Math.PI));
            p.setColor(Style.alpha(ink2, 0xE0));
            for (int k = 0; k < 5; k++) {
                c.save();
                c.rotate(k * 72, fx, fy);
                c.drawOval(fx - pet * 0.22f, fy - pet, fx + pet * 0.22f, fy, p);
                c.restore();
            }
            p.setColor(ink);
            c.drawCircle(fx, fy, pet * 0.22f, p);
            c.restore();
        }
    }

    /** Marbre procédural : volutes entre la couleur principale, une teinte claire et une teinte sombre. */
    private static Bitmap marble(long sd, int p0, int p1, int p2) {
        int n = 256;
        int[] px = new int[n * n];
        java.util.Random r = new java.util.Random(sd);
        float[] g = new float[64 * 64];
        for (int i = 0; i < g.length; i++) g[i] = r.nextFloat();
        int c0 = Style.mix(p2, 0xFF000000, 0.35f), c1 = p0, c2 = Style.mix(p1, 0xFFFFFFFF, 0.25f);
        float ph = r.nextFloat() * 6f;
        for (int y = 0; y < n; y++)
            for (int x = 0; x < n; x++) {
                float f = 0, amp = 1, fr = 4f / n;
                for (int oct = 0; oct < 4; oct++) { f += amp * noise(g, x * fr, y * fr); amp *= 0.5f; fr *= 2; }
                float v = (float) Math.sin(x * 0.03f + y * 0.012f + f * 7f + ph) * 0.5f + 0.5f;
                int col = v < 0.5f ? Style.mix(c0, c1, v * 2) : Style.mix(c1, c2, (v - 0.5f) * 2);
                px[y * n + x] = col | 0xFF000000;
            }
        return Bitmap.createBitmap(px, n, n, Bitmap.Config.ARGB_8888);
    }

    private static float noise(float[] g, float x, float y) {
        int xi = (int) Math.floor(x), yi = (int) Math.floor(y);
        float fx = x - xi, fy = y - yi;
        fx = fx * fx * (3 - 2 * fx); fy = fy * fy * (3 - 2 * fy);
        float a = g[(xi & 63) + (yi & 63) * 64], b = g[((xi + 1) & 63) + (yi & 63) * 64];
        float c = g[(xi & 63) + ((yi + 1) & 63) * 64], e = g[((xi + 1) & 63) + ((yi + 1) & 63) * 64];
        return (a + (b - a) * fx) + ((c + (e - c) * fx) - (a + (b - a) * fx)) * fy;
    }

    /** Un shader par image (pochette, texture), réutilisé d'une image à l'autre. */
    private final java.util.Map<Bitmap, BitmapShader> shaders = new java.util.WeakHashMap<>();

    private void drawBitmapCircle(Canvas c, Bitmap b, float cx, float cy, float r, float angle) {
        BitmapShader sh = shaders.get(b);
        if (sh == null) {
            if (shaders.size() > 6) shaders.clear();
            sh = new BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            shaders.put(b, sh);
        }
        float sc = 2 * r / Math.min(b.getWidth(), b.getHeight());
        m.setScale(sc, sc);
        m.postTranslate(cx - b.getWidth() * sc / 2f, cy - b.getHeight() * sc / 2f);
        m.postRotate(angle, cx, cy);
        sh.setLocalMatrix(m);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFFFFFFFF); // le shader prend l'alpha de la couleur : opaque
        p.setShader(sh);
        c.drawCircle(cx, cy, r, p);
        p.setShader(null);
    }

    // ---------- verre sablé derrière le disque ----------
    private Bitmap grain;

    private Bitmap grain() {
        if (grain != null) return grain;
        int n = 160;
        int[] px = new int[n * n];
        java.util.Random r = new java.util.Random(11);
        for (int i = 0; i < px.length; i++) {
            int v = r.nextInt(256);
            // grain fin et irrégulier, clair ou sombre : l'aspect d'un verre dépoli au sable
            px[i] = v > 200 ? Style.alpha(0xFFFFFF, (v - 200) / 3) : v < 40 ? Style.alpha(0x000000, (40 - v) / 2) : 0;
        }
        grain = Bitmap.createBitmap(px, n, n, Bitmap.Config.ARGB_8888);
        return grain;
    }

    private Bitmap glassBmp;
    private String glassKey;

    /** La plaque de verre ne bouge pas : dessinée une fois dans une image, puis recopiée. */
    private void drawGlass(Canvas c, float cx, float cy, float R) {
        float half = R + 14 * d;
        float ext = half * 1.25f;
        String key = cx + "/" + cy + "/" + R;
        if (glassBmp == null || !key.equals(glassKey)) {
            glassKey = key;
            int bw = (int) Math.ceil(2 * ext), bh = (int) Math.ceil(2 * ext + 16 * d);
            glassBmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
            Canvas gc = new Canvas(glassBmp);
            gc.translate(ext - cx, ext - cy);
            paintGlass(gc, cx, cy, R);
        }
        c.drawBitmap(glassBmp, cx - ext, cy - ext, bp);
    }

    private void paintGlass(Canvas c, float cx, float cy, float R) {
        float half = R + 14 * d, rad = 34 * d;
        rf.set(cx - half, cy - half, cx + half, cy + half);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFF000000);   // plaque refaite à une autre taille : le pinceau garde l'opacité du dernier dessin
        // ombre douce sous la plaque
        p.setShader(new RadialGradient(cx, cy + 16 * d, half * 1.25f, new int[]{0x40000000, 0x26000000, 0}, new float[]{0f, 0.75f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy + 16 * d, half * 1.25f, p);
        // la plaque : un voile clair, plus lumineux en haut à gauche
        p.setShader(new android.graphics.LinearGradient(rf.left, rf.top, rf.right, rf.bottom,
                new int[]{0x2EFFFFFF, 0x14FFFFFF, 0x0AFFFFFF}, new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
        c.drawRoundRect(rf, rad, rad, p);
        // la texture sablée
        BitmapShader gs = new BitmapShader(grain(), Shader.TileMode.REPEAT, Shader.TileMode.REPEAT);
        p.setShader(gs);
        c.drawRoundRect(rf, rad, rad, p);
        // stries obliques très légères : verre structuré
        p.setShader(new android.graphics.LinearGradient(rf.left, rf.top, rf.left + 9 * d, rf.top + 9 * d,
                new int[]{0x00FFFFFF, 0x0CFFFFFF, 0x00FFFFFF}, null, Shader.TileMode.MIRROR));
        c.drawRoundRect(rf, rad, rad, p);
        p.setShader(null);
        // tranche : liseré clair en haut, discret en bas
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.2f * d);
        p.setShader(new android.graphics.LinearGradient(0, rf.top, 0, rf.bottom, 0x55FFFFFF, 0x12FFFFFF, Shader.TileMode.CLAMP));
        c.drawRoundRect(rf, rad, rad, p);
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
    }

    private double rot, lastPos, rotDelta;
    private Shader irisShader, labelShine, spindle;
    private String irisKey;
    private float labelShineX = Float.NaN, labelShineY = Float.NaN;
    private Tape lastTape;

    /** Animation du cœur quand on aime le morceau. */
    private long likedAt;
    void likePulse() { likedAt = System.currentTimeMillis(); invalidate(); }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        float cx = w / 2f, cy = h / 2f;
        float R = dialRadius();
        if (R <= 0) return;
        float D = R * 0.885f;
        float L = D * 0.40f;
        int acc = Style.accent, ink = Style.accentInk;   // remplissage (étiquette) et encre (cadran, sillon)
        Player pl = Player.get();
        int style = Style.vinylFor(getContext(), pl != null ? pl.current() : null);
        Bitmap cov = pl != null ? pl.cover : null;
        Track cur = pl != null ? pl.current() : null;
        boolean liked = Likes.liked(getContext(), cur);
        if (style == V_PICTURE && cov == null) style = V_BLACK;
        int layerAcc = Style.paletteColor(0, Style.targetAccent(getContext(), pl != null ? pl.coverAccent : 0));
        ensureLayers(D, L, style, layerAcc);
        boolean scrub = engine.scrubbing || touching;
        touchGlow += ((scrub ? 1f : 0f) - touchGlow) * 0.2f;

        double pos = engine.pos;
        int len = engine.length();
        float frac = len > 0 ? (float) Math.min(1, Math.max(0, pos / len)) : 0;
        // rotation continue : on additionne les avancées, pour ne pas sursauter au changement de morceau
        Tape tp = engine.tape();
        double dpos = pos - lastPos;
        // pendant un geste, il suit l'angle du doigt et non la position lue
        rotDelta = turn;
        turn = 0;
        if (!held && !flinging && tp == lastTape && Math.abs(dpos) < AudioEngine.SR * 0.5) rotDelta += dpos / AudioEngine.SR * RAD_PER_SEC;
        rot += rotDelta;
        lastTape = tp;
        lastPos = pos;
        rot %= Math.PI * 2;
        float angle = (float) Math.toDegrees(rot);

        drawGlass(c, cx, cy, R);

        // cadran : graduations fines
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        for (int i = 0; i < 120; i++) {
            double a = i * Math.PI * 2 / 120 - Math.PI / 2;
            boolean major = i % 10 == 0;
            float r0 = R * (major ? 0.935f : 0.952f), r1 = R * 0.968f;
            p.setStrokeWidth((major ? 1.6f : 1f) * d);
            p.setColor(i / 120f <= frac ? Style.alpha(ink, major ? 0xCC : 0x77) : (major ? 0x38FFFFFF : 0x1AFFFFFF));
            c.drawLine(cx + (float) Math.cos(a) * r0, cy + (float) Math.sin(a) * r0,
                    cx + (float) Math.cos(a) * r1, cy + (float) Math.sin(a) * r1, p);
        }
        // arc d'avancement
        float ar = R * 0.995f;
        rf.set(cx - ar, cy - ar, cx + ar, cy + ar);
        arc.setStrokeWidth((2.5f + touchGlow * 1.5f) * d);
        arc.setColor(0x14FFFFFF);
        c.drawArc(rf, -90, 360, false, arc);
        // flux qui se charge : le point du cadran pulse (100 % → 35 % → 100 %, 900 ms), rien d'autre ne bouge
        boolean loading = engine.mode == AudioEngine.PLAY && tp != null && tp.error == null && (engine.starving || tp.decoded == 0);
        if (frac > 0 || loading) {
            double ea = Math.toRadians(-90 + 360 * frac);
            float ex = cx + (float) Math.cos(ea) * ar, ey = cy + (float) Math.sin(ea) * ar;
            float dotR = (4.5f + 2 * touchGlow) * d;
            // liseré sombre sous l'arc et sous son point (tracés pleins) : net même sur une pochette claire
            int rim = Style.alpha(Style.VEIL, 0xB3);
            if (frac > 0) {
                arc.setStrokeWidth((2.5f + touchGlow * 1.5f + 3f) * d);
                arc.setColor(rim);
                c.drawArc(rf, -90, Math.max(0.6f, 360 * frac), false, arc);
                arc.setStrokeWidth((2.5f + touchGlow * 1.5f) * d);
            }
            p.setStyle(Paint.Style.FILL);
            p.setColor(rim);
            c.drawCircle(ex, ey, dotR + 1.5f * d, p);
            if (frac > 0) {
                arc.setColor(ink);
                arc.setShadowLayer((6 + 6 * touchGlow) * d, 0, 0, Style.alpha(ink, 0x99));
                c.drawArc(rf, -90, Math.max(0.6f, 360 * frac), false, arc);
                arc.clearShadowLayer();
            }
            int da0 = 0xFF;
            if (loading) {
                float ph = (SystemClock.uptimeMillis() % 900) / 900f;
                da0 = Math.round(0xFF * (1f - 0.65f * PULSE.getInterpolation(ph < 0.5f ? ph * 2 : (1 - ph) * 2)));
            }
            p.setColor(Style.alpha(ink, Math.round((ink >>> 24) * da0 / 255f)));
            c.drawCircle(ex, ey, dotR, p);
            p.setColor(Style.alpha(Style.TEXT, da0));
            c.drawCircle(ex, ey, 1.8f * d, p);
        }

        c.drawBitmap(under, cx - under.getWidth() / 2f, cy - under.getHeight() / 2f, bp);
        if (textured(style)) {
            Bitmap tx = texture(style, layerAcc);
            if (tx != null) drawBitmapCircle(c, tx, cx, cy, D, angle);
            else { p.setStyle(Paint.Style.FILL); p.setColor(style == V_SMOKE ? 0x50202028 : Style.mix(layerAcc, 0xFF000000, 0.4f) | 0xFF000000); c.drawCircle(cx, cy, D, p); }
        }
        else if (style == V_PICTURE) drawBitmapCircle(c, cov, cx, cy, D, angle);
        else if (style == V_LIQUID) drawLiquid(c, cx, cy, D, L, layerAcc, angle);
        else if (style == V_ZOETROPE) drawZoetrope(c, cx, cy, D, L, layerAcc, angle, (float) Math.toDegrees(rotDelta));
        c.drawBitmap(over, cx - over.getWidth() / 2f, cy - over.getHeight() / 2f, bp);

        // aimé : reflet irisé (fixe) sur toute la galette
        if (liked) {
            p.setStyle(Paint.Style.FILL);
            String ik = cx + "/" + cy + "/" + D;
            if (irisShader == null || !ik.equals(irisKey)) {
            irisKey = ik;
            Shader mask = new RadialGradient(cx, cy, D, new int[]{0, 0, 0xFFFFFFFF, 0xFFFFFFFF},
                    new float[]{0f, L / D, 0.62f, 1f}, Shader.TileMode.CLAMP);
            Shader iris = new SweepGradient(cx, cy, new int[]{0x00FF6FA8, 0x30FF6FA8, 0x2CFFC145, 0x287CF2C2, 0x2C5CC8FF, 0x30B79CFF, 0x00B79CFF,
                    0x00FF6FA8, 0x26FF6FA8, 0x22FFC145, 0x1E7CF2C2, 0x225CC8FF, 0x00B79CFF},
                    new float[]{0.18f, 0.24f, 0.29f, 0.34f, 0.39f, 0.44f, 0.5f, 0.68f, 0.74f, 0.79f, 0.84f, 0.89f, 0.95f});
            irisShader = new android.graphics.ComposeShader(mask, iris, android.graphics.PorterDuff.Mode.SRC_IN);
            }
            p.setShader(irisShader);
            c.drawCircle(cx, cy, D, p);
            p.setShader(null);
        }

        // le sillon lu : un anneau discret et un point qui tourne avec le disque et avance vers le centre
        float rIn = D * 0.5f, rOut = D * 0.955f;
        float gr = rOut - (rOut - rIn) * frac;
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.2f * d);
        p.setColor(Style.alpha(ink, len > 0 ? 0x3A : 0));
        c.drawCircle(cx, cy, gr, p);
        p.setStyle(Paint.Style.FILL);
        double da = Math.toRadians(angle - 90);
        float dx = cx + (float) Math.cos(da) * gr, dy = cy + (float) Math.sin(da) * gr;
        p.setColor(Style.alpha(ink, 0x55));
        c.drawCircle(dx, dy, 5.5f * d, p);
        p.setColor(Style.alpha(Style.VEIL, 0xB3));   // liseré sombre sous le point (vinyle clair, pochette claire)
        c.drawCircle(dx, dy, 4.5f * d, p);
        p.setColor(ink);
        c.drawCircle(dx, dy, 3f * d, p);
        p.setColor(0xFFFFFFFF);
        c.drawCircle(dx, dy, 1.3f * d, p);

        // étiquette : la pochette, ou une étiquette à la couleur de l'accent avec le titre
        if (style != V_PICTURE) {
            if (cov != null) drawBitmapCircle(c, cov, cx, cy, L, angle);
            else {
                c.save();
                c.rotate(angle, cx, cy);
                p.setStyle(Paint.Style.FILL);
                p.setShader(new RadialGradient(cx, cy - L * 0.4f, L * 1.4f, Style.mix(acc, 0xFFFFFFFF, 0.15f),
                        Style.mix(acc, 0xFF000000, 0.4f), Shader.TileMode.CLAMP));
                c.drawCircle(cx, cy, L, p);
                p.setShader(null);
                p.setTextAlign(Paint.Align.CENTER);
                p.setColor(Style.alpha(Style.onAccent(acc), 0xCC));
                p.setTypeface(Style.black());
                p.setTextSize(L * 0.16f);
                p.setLetterSpacing(0.25f);
                c.drawText("SPIN", cx, cy - L * 0.42f, p);
                p.setLetterSpacing(0);
                if (cur != null) {
                    p.setTypeface(Style.medium());
                    p.setTextSize(L * 0.13f);
                    String tt = cur.title.length() > 22 ? cur.title.substring(0, 21) + "…" : cur.title;
                    c.drawText(tt, cx, cy + L * 0.45f, p);
                    if (cur.artist != null) {
                        p.setTextSize(L * 0.1f);
                        p.setColor(Style.alpha(Style.onAccent(acc), 0x99));
                        c.drawText(cur.artist.length() > 28 ? cur.artist.substring(0, 27) + "…" : cur.artist, cx, cy + L * 0.62f, p);
                    }
                }
                c.restore();
            }
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1.4f * d);
            p.setColor(0x50000000);
            c.drawCircle(cx, cy, L, p);
            p.setStyle(Paint.Style.FILL);
            if (labelShine == null || labelShineX != cx || labelShineY != cy) {
                labelShineX = cx; labelShineY = cy;
                labelShine = new SweepGradient(cx, cy, new int[]{0, 0x18FFFFFF, 0, 0, 0x10FFFFFF, 0},
                        new float[]{0.28f, 0.355f, 0.43f, 0.78f, 0.855f, 0.93f});
                float sp0 = 4.5f * d;
                spindle = new RadialGradient(cx - sp0 * 0.3f, cy - sp0 * 0.3f, sp0 * 1.6f, 0xFFF2F3F5, 0xFF6E7078, Shader.TileMode.CLAMP);
            }
            p.setShader(labelShine);
            c.drawCircle(cx, cy, L, p);
            p.setShader(null);
        }

        // aimé : un halo rose s'ouvre au moment du j'aime
        long since = System.currentTimeMillis() - likedAt;
        float pulse = since < 600 ? (float) Math.sin(Math.PI * since / 600.0) : 0;
        if (pulse > 0) {
            // halo rose qui s'ouvre puis s'éteint
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(3 * d * pulse);
            p.setColor(Style.alpha(0xFF6FA8, Math.round(0x90 * pulse)));
            c.drawCircle(cx, cy, D * (1.0f + 0.04f * (since / 600f)), p);
            p.setStyle(Paint.Style.FILL);
        }

        // axe métallique
        float sp = 4.5f * d;
        if (spindle == null || labelShineX != cx || labelShineY != cy) {
            spindle = new RadialGradient(cx - sp * 0.3f, cy - sp * 0.3f, sp * 1.6f, 0xFFF2F3F5, 0xFF6E7078, Shader.TileMode.CLAMP);
        }
        p.setShader(spindle);
        c.drawCircle(cx, cy, sp, p);
        p.setShader(null);
        p.setColor(0x66000000);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(0.8f * d);
        c.drawCircle(cx, cy, sp, p);
        p.setStyle(Paint.Style.FILL);

        drawBubble(c, cx, cy, R);

        boolean playing = engine.mode == AudioEngine.PLAY;
        if (playing || flinging || touchGlow > 0.01f || engine.scrubbing || since < 650 || bubOn) postInvalidateOnAnimation();
    }

    /** Bulle « 2:34 / 4:10 » et écart « +0:42 », dans la moitié du disque opposée au doigt. */
    private void drawBubble(Canvas c, float cx, float cy, float R) {
        if (!bubOn) return;
        long now = SystemClock.uptimeMillis();
        // tailles en sp : la bulle grandit avec la police ; largeur fixe, mesurée une fois par taille
        float s1 = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 22, getResources().getDisplayMetrics());
        float s2 = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 13, getResources().getDisplayMetrics());
        if (s1 != bubSize1 || s2 != bubSize2) {
            bubSize1 = s1; bubSize2 = s2;
            bubT1.setTextSize(s1);
            bubT2.setTextSize(s2);
            float edge = bubT2.measureText(BUB_EDGE);
            bubW = Math.max(bubT1.measureText(BUB_WIDE), edge) + 28 * d;
            bubWH = Math.max(bubT1.measureText(BUB_WIDE_H), edge) + 28 * d;
        }
        if (bubLive) {
            // grand tour ou élan : la bulle reste pleine et suit la position visée
            bubIdleAt = now;
            bubTarget = engine.scrubbing ? engine.scrubTarget : engine.pos;
            Tape t = engine.tape();
            int len = engine.length();
            boolean unknown = t == null || !t.done && t.expected <= 0;
            // au-delà de la partie chargée : c'est la position voulue (sans limite) qui compte, pas la tête bloquée
            double asked = engine.scrubbing ? engine.scrubWant : bubTarget;
            boolean atEdge = t != null && !t.done && asked >= t.decoded - AudioEngine.SR * 0.25;
            long ts = (long) (bubTarget / AudioEngine.SR), ls = unknown ? -1 : len / AudioEngine.SR;
            long ds = Math.round((bubTarget - bubAnchor) / AudioEngine.SR);   // au plus proche : l'écart bouge dès une demi-seconde
            if (ts != bubT || ls != bubL) {
                bubT = ts; bubL = ls;
                bubHours = ls >= 3600 || ts >= 3600;
                String a = Track.clock(ts * 1000);
                bubLine1 = ls < 0 ? a : a + "\u2009/\u2009" + Track.clock(ls * 1000);
            }
            if (ds != bubD || atEdge != bubEdge) {
                bubD = ds; bubEdge = atEdge;
                if (atEdge) { bubLine2 = BUB_EDGE; bubColor2 = Style.TEXT2; }
                else if (ds == 0) { bubLine2 = "0:00"; bubColor2 = Style.TEXT2; }
                else { bubLine2 = (ds > 0 ? "+" : "\u2212") + Track.clock(Math.abs(ds) * 1000); bubColor2 = 0; }
            }
        }
        long idle = now - bubIdleAt;
        boolean anim = android.animation.ValueAnimator.areAnimatorsEnabled();   // animations réduites : ni fondu ni échelle
        if (idle >= (anim ? 800 : 600)) { bubOn = false; return; }
        float in = !anim ? 1f : bubEase.getInterpolation(Math.min(1f, (now - bubShownAt) / 120f));
        float a = in * (idle <= 600 ? 1f : 1f - (idle - 600) / 200f);
        float sc = 0.92f + 0.08f * in;

        float h1 = bubT1.descent() - bubT1.ascent(), h2 = bubT2.descent() - bubT2.ascent();
        float bw = bubHours ? bubWH : bubW, bh = 16 * d + h1 + 2 * d + h2;
        // grande police ou petit disque : la bulle rétrécit pour tenir dans la vue, et y reste entière
        float fit = Math.min(1f, Math.min((getWidth() - 8 * d) / bw, (getHeight() - 8 * d) / bh));
        float half = bh * fit / 2f;
        float by = bubAbove ? cy - 0.62f * R : cy + 0.62f * R;
        by = Math.max(4 * d + half, Math.min(getHeight() - 4 * d - half, by));
        c.save();
        c.scale(sc * fit, sc * fit, cx, by);
        bubRf.set(cx - bw / 2, by - bh / 2, cx + bw / 2, by + bh / 2);
        bubBg.setColor(Style.alpha(Style.BG, Math.round(0xD9 * a)));
        c.drawRoundRect(bubRf, 14 * d, 14 * d, bubBg);
        float y1 = bubRf.top + 8 * d - bubT1.ascent();
        bubT1.setColor(Style.alpha(Style.TEXT, Math.round(0xFF * a)));
        c.drawText(bubLine1, cx, y1, bubT1);
        int c2 = bubColor2 == 0 ? Style.accentInk : bubColor2;   // l'accent peut changer pendant la bulle
        bubT2.setColor(Style.alpha(c2, Math.round((c2 >>> 24) * a)));
        c.drawText(bubLine2, cx, y1 + bubT1.descent() + 2 * d - bubT2.ascent(), bubT2);
        c.restore();
    }

    /** Rayon du cadran dessiné (l'arc d'avancement est à 99,5 % de ce rayon). */
    private float dialRadius() { return Math.min(getWidth(), getHeight()) / 2f - 20 * d; }

    /** Angle du doigt autour de l'axe ; NaN tout près de l'axe, où il est instable. */
    private float angleOf(float x, float y) {
        float dx = x - getWidth() / 2f, dy = y - getHeight() / 2f;
        return dx * dx + dy * dy < 400 * d * d ? Float.NaN : (float) Math.atan2(dy, dx);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                float dx = e.getX() - getWidth() / 2f, dy = e.getY() - getHeight() / 2f;
                // prise limitée au disque dessiné + 8 dp : à côté, le toucher passe (geste Retour du bord)
                float R = dialRadius() + 8 * d;
                if (R <= 8 * d || dx * dx + dy * dy > R * R) return false;
                finger = e.getPointerId(0);
                downX = e.getX(); downY = e.getY();
                lastAngle = angleOf(downX, downY);
                moved = false;
                tickAccum = 0;
                velocity = velTurn = 0;
                course.reset();
                downAt = lastMoveAt = e.getEventTime();
                bubLive = false;
                bubAnchor = engine.scrubbing ? engine.scrubTarget : engine.pos;   // l'écart compte depuis la pose
                // attraper un disque lancé : il s'arrête sous le doigt (ce n'est pas un toucher)
                if (flinging) { stopFling(); held = moved = true; }
                else postDelayed(hold, HOLD_MS);
                touching = true;
                requestUnbufferedDispatch(e);   // le doigt sans attendre l'image suivante : moins de retard au son
                getParent().requestDisallowInterceptTouchEvent(true);
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                int i = finger < 0 ? -1 : e.findPointerIndex(finger);
                if (i < 0) return true;
                float x = e.getX(i), y = e.getY(i);
                double far = Math.hypot(x - downX, y - downY);
                if (far > 8 * d) moved = true;
                if (!held) {
                    if (far < 3 * d) return true;
                    grab();
                    if (!held) return true;   // rien de chargé : seul le toucher simple agit
                }
                float a = angleOf(x, y);
                double da = Float.isNaN(a) || Float.isNaN(lastAngle) ? 0 : a - lastAngle;
                if (da > Math.PI) da -= 2 * Math.PI;
                if (da < -Math.PI) da += 2 * Math.PI;
                lastAngle = a;
                velTurn += da;
                long dt = e.getEventTime() - lastMoveAt;
                if (dt > 0) {
                    velocity += (velTurn / dt * 1000 - velocity) * (1 - Math.exp(-dt / 32.0));
                    velTurn = 0;
                    lastMoveAt = e.getEventTime();
                }
                if (da == 0) return true;
                course.slide(da * Math.hypot(x - getWidth() / 2f, y - getHeight() / 2f) / d);
                long ns = Build.VERSION.SDK_INT >= 34 ? e.getEventTimeNanos() : e.getEventTime() * 1_000_000L;
                advance(course.add(Math.toDegrees(da)) * AudioEngine.SR, da, ns);
                // un scratch reste nu : bulle et crans seulement quand on cherche un endroit
                if (course.angle > Course.SCRATCH) { showBubble(y); tick(da); }
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_POINTER_UP:
                if (e.getPointerId(e.getActionIndex()) == finger) lift(e);
                return true;
            case MotionEvent.ACTION_UP:
                if (finger >= 0) lift(e);
                return true;
            case MotionEvent.ACTION_CANCEL:
                letGo();
                return true;
        }
        return super.onTouchEvent(e);
    }

    /** Le doigt suivi se lève : toucher simple, élan, ou reprise de la lecture. */
    private void lift(MotionEvent e) {
        float y = e.getY(e.getActionIndex());
        finger = -1;
        touching = false;
        removeCallbacks(hold);
        invalidate();
        if (!moved && !course.rocked && e.getEventTime() - downAt < TAP_MS) {
            if (held) release();
            performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            performClick();
            return;
        }
        if (!held) return;
        if (e.getEventTime() - lastMoveAt > 60) velocity = 0;
        velocity = Math.max(-MAX_VEL, Math.min(MAX_VEL, velocity));
        if (!course.turned && course.angle >= 60 && velocity * course.dir > 2 && engine.hasTape()) {
            held = false;
            flinging = true;
            showBubble(y);
            lastFrameNs = System.nanoTime();
            postOnAnimation(flingStep);
        } else release();
    }
}
