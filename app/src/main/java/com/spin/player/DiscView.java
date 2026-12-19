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
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

/**
 * Le disque : la pochette tourne comme l'étiquette d'un vinyle (33 tours ⅓) au centre d'un
 * disque gravé, dans un cadran dont l'arc montre l'avancement. On le fait tourner au doigt
 * pour avancer ou reculer, avec de l'élan ; un simple toucher met en pause ou relance.
 */
public class DiscView extends View {
    /** Rotation du disque : 200° par seconde de musique (33 tours ⅓ par minute). */
    private static final double RAD_PER_SEC = Math.toRadians(200);
    private static final double DECAY_S = 0.9;
    private static final double MAX_VEL = 7 * RAD_PER_SEC;
    private static final double MIN_VEL = 0.3;

    private final AudioEngine engine;
    private final Runnable onTap;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arc = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rf = new RectF();
    private final Matrix m = new Matrix();
    private final float d;
    private final Drawable note;

    private float lastAngle, downX, downY;
    private long downAt;
    private boolean moved;
    private double tickAccum, velocity;
    private long lastMoveNs, lastFrameNs;
    private boolean flinging, touching;
    private float touchGlow;


    private final Runnable flingStep = new Runnable() {
        @Override public void run() {
            if (!flinging) return;
            long now = System.nanoTime();
            double dt = Math.min(0.05, (now - lastFrameNs) / 1e9);
            lastFrameNs = now;
            velocity *= Math.exp(-dt / DECAY_S);
            double motor = engine.mode == AudioEngine.PLAY ? (engine.reverse ? -engine.speed : engine.speed) : 0;
            double total = Math.max(-7.5, Math.min(7.5, velocity / RAD_PER_SEC + motor));
            double moved = total * AudioEngine.SR * dt;
            double before = engine.scrubTarget;
            engine.scrubBy(moved);
            tick(velocity * dt);
            boolean hitEdge = engine.scrubTarget == before && Math.abs(moved) > 1e-3;
            if (Math.abs(velocity) < MIN_VEL || hitEdge || !engine.hasTape()) {
                stopFling();
                engine.endScrub();
            } else postOnAnimation(this);
        }
    };

    public DiscView(Context c, AudioEngine e, Runnable onTap) {
        super(c);
        engine = e;
        this.onTap = onTap;
        d = c.getResources().getDisplayMetrics().density;
        note = c.getDrawable(R.drawable.ic_music).mutate();
        arc.setStyle(Paint.Style.STROKE);
        arc.setStrokeCap(Paint.Cap.ROUND);
        setContentDescription("Disque : tournez pour avancer ou reculer, touchez pour lecture ou pause");
    }

    public void stopSpin() {
        if (flinging) { stopFling(); engine.endScrub(); }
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
    static final int V_BLACK = 0, V_COLOR = 1, V_CLEAR = 2, V_MARBLE = 3, V_PICTURE = 4, V_WHITE = 5;
    /** Couches fixes (la lumière ne tourne pas) : sous la partie qui tourne, et par-dessus. */
    private Bitmap under, over, marble;
    private String layerKey, marbleKey;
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

    private void buildLayers(float D, float L, int style, int acc) {
        long sd = seed();
        String key = Math.round(D) + "/" + style + "/" + (style == V_BLACK || style == V_PICTURE ? 0 : acc) + "/" + sd;
        if (key.equals(layerKey)) return;
        layerKey = key;
        int S = (int) Math.ceil(2 * (D * 1.12f + 14 * d));
        float o = S / 2f;
        java.util.Random rnd = new java.util.Random(sd);
        boolean light = style == V_CLEAR || style == V_COLOR || style == V_MARBLE;

        // dessous : ombre portée et couleur de la galette
        under = Bitmap.createBitmap(S, S, Bitmap.Config.ARGB_8888);
        Canvas uc = new Canvas(under);
        Paint q = new Paint(Paint.ANTI_ALIAS_FLAG);
        // la lumière vient d'en haut à droite : l'ombre tombe en bas à gauche
        float sx = -7 * d, sy = 10 * d;
        q.setShader(new RadialGradient(o + sx, o + sy, D * 1.1f, new int[]{style == V_CLEAR ? 0x18000000 : 0xB0000000,
                style == V_CLEAR ? 0x26000000 : 0x90000000, 0}, new float[]{0f, 0.88f, 1f}, Shader.TileMode.CLAMP));
        uc.drawCircle(o + sx, o + sy, D * 1.1f, q);
        q.setShader(null);
        if (style == V_CLEAR) {
            // lumière colorée qui traverse le disque et se pose sur le verre, décalée en bas à gauche
            int tint = acc | 0xFF000000;
            float tx = o - D * 0.12f, ty = o + D * 0.16f;
            q.setShader(new RadialGradient(tx, ty, D * 1.05f, new int[]{Style.alpha(tint, 0x46), Style.alpha(tint, 0x30), 0},
                    new float[]{0f, 0.8f, 1f}, Shader.TileMode.CLAMP));
            uc.drawCircle(tx, ty, D * 1.05f, q);
            q.setShader(null);
        }
        if (style != V_MARBLE && style != V_PICTURE) {
            int base = vinylColor(style, acc);
            q.setShader(new RadialGradient(o, o - D * 0.2f, D * 1.25f, Style.mix(base, 0xFFFFFFFF, light ? 0.08f : 0.035f),
                    Style.mix(base, 0xFF000000, 0.25f) & 0xFFFFFFFF | (base & 0xFF000000), Shader.TileMode.CLAMP));
            uc.drawCircle(o, o, D, q);
            q.setShader(null);
        }

        // dessus : sillons, plages, zone de fin, reflets fixes, tranche
        over = Bitmap.createBitmap(S, S, Bitmap.Config.ARGB_8888);
        Canvas oc = new Canvas(over);
        q.setStyle(Paint.Style.STROKE);
        float rOut = D * 0.972f, rIn = D * 0.49f;
        // sillons : anneaux jointifs d'un pixel, à la luminosité qui varie doucement (pas de moiré)
        q.setStrokeWidth(1.05f);
        float ph1 = rnd.nextFloat() * 10, ph2 = rnd.nextFloat() * 10;
        for (float r = rOut; r > rIn; r -= 1f) {
            float x = r / d;
            float v = 0.5f + 0.3f * (float) Math.sin(x * 0.9f + ph1) * (float) Math.sin(x * 0.13f + ph2) + 0.2f * rnd.nextFloat();
            float gk = style == V_CLEAR ? 0.35f : 1f; // translucide : des sillons à peine marqués, on voit au travers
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
        if (style == V_CLEAR) {
            // diffusion : la matière s'éclaire du côté de la lumière (en haut à droite), dans la couleur du disque
            int tint = acc | 0xFF000000;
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
    }

    /** Marbre procédural : volutes entre l'accent, une teinte claire et une teinte sombre. */
    private void buildMarble(int acc) {
        int p0 = Style.paletteColor(0, acc), p1 = Style.paletteColor(1, Style.mix(acc, 0xFFFFFFFF, 0.5f)),
                p2 = Style.paletteColor(2, Style.mix(acc, 0xFF000000, 0.4f));
        String key = p0 + "/" + p1 + "/" + p2 + "/" + seed();
        if (key.equals(marbleKey)) return;
        marbleKey = key;
        int n = 256;
        int[] px = new int[n * n];
        java.util.Random r = new java.util.Random(seed());
        float[] g = new float[64 * 64];
        for (int i = 0; i < g.length; i++) g[i] = r.nextFloat();
        // les trois couleurs de la pochette, en volutes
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
        marble = Bitmap.createBitmap(px, n, n, Bitmap.Config.ARGB_8888);
    }

    private static float noise(float[] g, float x, float y) {
        int xi = (int) Math.floor(x), yi = (int) Math.floor(y);
        float fx = x - xi, fy = y - yi;
        fx = fx * fx * (3 - 2 * fx); fy = fy * fy * (3 - 2 * fy);
        float a = g[(xi & 63) + (yi & 63) * 64], b = g[((xi + 1) & 63) + (yi & 63) * 64];
        float c = g[(xi & 63) + ((yi + 1) & 63) * 64], e = g[((xi + 1) & 63) + ((yi + 1) & 63) * 64];
        return (a + (b - a) * fx) + ((c + (e - c) * fx) - (a + (b - a) * fx)) * fy;
    }

    private void drawBitmapCircle(Canvas c, Bitmap b, float cx, float cy, float r, float angle) {
        BitmapShader sh = new BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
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

    private void drawGlass(Canvas c, float cx, float cy, float R) {
        float half = R + 14 * d, rad = 34 * d;
        rf.set(cx - half, cy - half, cx + half, cy + half);
        p.setStyle(Paint.Style.FILL);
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

    private double rot, lastPos;
    private Tape lastTape;

    /** Animation du cœur quand on aime le morceau. */
    private long likedAt;
    void likePulse() { likedAt = System.currentTimeMillis(); invalidate(); }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        float cx = w / 2f, cy = h / 2f;
        float R = Math.min(w, h) / 2f - 20 * d;
        if (R <= 0) return;
        float D = R * 0.885f;
        float L = D * 0.40f;
        int acc = Style.accent;
        Player pl = Player.get();
        int style = Style.vinylFor(getContext(), pl != null ? pl.current() : null);
        Bitmap cov = pl != null ? pl.cover : null;
        Track cur = pl != null ? pl.current() : null;
        boolean liked = Likes.liked(getContext(), cur);
        if (style == V_PICTURE && cov == null) style = V_BLACK;
        int layerAcc = Style.paletteColor(0, Style.targetAccent(getContext(), pl != null ? pl.coverAccent : 0));
        buildLayers(D, L, style, layerAcc);
        boolean scrub = engine.scrubbing || touching;
        touchGlow += ((scrub ? 1f : 0f) - touchGlow) * 0.2f;

        double pos = engine.pos;
        int len = engine.length();
        float frac = len > 0 ? (float) Math.min(1, Math.max(0, pos / len)) : 0;
        // rotation continue : on additionne les avancées, pour ne pas sursauter au changement de morceau
        Tape tp = engine.tape();
        double dpos = pos - lastPos;
        if (tp == lastTape && (scrub || flinging || Math.abs(dpos) < AudioEngine.SR * 0.5)) rot += dpos / AudioEngine.SR * RAD_PER_SEC;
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
            p.setColor(i / 120f <= frac ? Style.alpha(acc, major ? 0xCC : 0x77) : (major ? 0x38FFFFFF : 0x1AFFFFFF));
            c.drawLine(cx + (float) Math.cos(a) * r0, cy + (float) Math.sin(a) * r0,
                    cx + (float) Math.cos(a) * r1, cy + (float) Math.sin(a) * r1, p);
        }
        // arc d'avancement
        float ar = R * 0.995f;
        rf.set(cx - ar, cy - ar, cx + ar, cy + ar);
        arc.setStrokeWidth((2.5f + touchGlow * 1.5f) * d);
        arc.setColor(0x14FFFFFF);
        c.drawArc(rf, -90, 360, false, arc);
        if (frac > 0) {
            arc.setColor(acc);
            arc.setShadowLayer((6 + 6 * touchGlow) * d, 0, 0, Style.alpha(acc, 0x99));
            c.drawArc(rf, -90, Math.max(0.6f, 360 * frac), false, arc);
            arc.clearShadowLayer();
            double ea = Math.toRadians(-90 + 360 * frac);
            float ex = cx + (float) Math.cos(ea) * ar, ey = cy + (float) Math.sin(ea) * ar;
            p.setStyle(Paint.Style.FILL);
            p.setColor(acc);
            c.drawCircle(ex, ey, (4.5f + 2 * touchGlow) * d, p);
            p.setColor(0xFFFFFFFF);
            c.drawCircle(ex, ey, 1.8f * d, p);
        }

        c.drawBitmap(under, cx - under.getWidth() / 2f, cy - under.getHeight() / 2f, bp);
        if (style == V_MARBLE) {
            buildMarble(layerAcc);
            drawBitmapCircle(c, marble, cx, cy, D, angle);
        } else if (style == V_PICTURE) {
            drawBitmapCircle(c, cov, cx, cy, D, angle);
        }
        c.drawBitmap(over, cx - over.getWidth() / 2f, cy - over.getHeight() / 2f, bp);

        // aimé : reflet irisé (fixe) sur toute la galette
        if (liked) {
            p.setStyle(Paint.Style.FILL);
            Shader mask = new RadialGradient(cx, cy, D, new int[]{0, 0, 0xFFFFFFFF, 0xFFFFFFFF},
                    new float[]{0f, L / D, 0.62f, 1f}, Shader.TileMode.CLAMP);
            Shader iris = new SweepGradient(cx, cy, new int[]{0x00FF6FA8, 0x30FF6FA8, 0x2CFFC145, 0x287CF2C2, 0x2C5CC8FF, 0x30B79CFF, 0x00B79CFF,
                    0x00FF6FA8, 0x26FF6FA8, 0x22FFC145, 0x1E7CF2C2, 0x225CC8FF, 0x00B79CFF},
                    new float[]{0.18f, 0.24f, 0.29f, 0.34f, 0.39f, 0.44f, 0.5f, 0.68f, 0.74f, 0.79f, 0.84f, 0.89f, 0.95f});
            p.setShader(new android.graphics.ComposeShader(mask, iris, android.graphics.PorterDuff.Mode.SRC_IN));
            c.drawCircle(cx, cy, D, p);
            p.setShader(null);
        }

        // le sillon lu : un anneau discret et un point qui tourne avec le disque et avance vers le centre
        float rIn = D * 0.5f, rOut = D * 0.955f;
        float gr = rOut - (rOut - rIn) * frac;
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.2f * d);
        p.setColor(Style.alpha(acc, len > 0 ? 0x3A : 0));
        c.drawCircle(cx, cy, gr, p);
        p.setStyle(Paint.Style.FILL);
        double da = Math.toRadians(angle - 90);
        float dx = cx + (float) Math.cos(da) * gr, dy = cy + (float) Math.sin(da) * gr;
        p.setColor(Style.alpha(acc, 0x55));
        c.drawCircle(dx, dy, 5.5f * d, p);
        p.setColor(acc);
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
            p.setShader(new SweepGradient(cx, cy, new int[]{0, 0x18FFFFFF, 0, 0, 0x10FFFFFF, 0},
                    new float[]{0.28f, 0.355f, 0.43f, 0.78f, 0.855f, 0.93f}));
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
        p.setShader(new RadialGradient(cx - sp * 0.3f, cy - sp * 0.3f, sp * 1.6f, 0xFFF2F3F5, 0xFF6E7078, Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, sp, p);
        p.setShader(null);
        p.setColor(0x66000000);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(0.8f * d);
        c.drawCircle(cx, cy, sp, p);
        p.setStyle(Paint.Style.FILL);

        boolean playing = engine.mode == AudioEngine.PLAY;
        if (playing || flinging || touchGlow > 0.01f || engine.scrubbing || since < 650) postInvalidateOnAnimation();
    }

    private float angleOf(MotionEvent e) {
        return (float) Math.atan2(e.getY() - getHeight() / 2f, e.getX() - getWidth() / 2f);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                float dx = e.getX() - getWidth() / 2f, dy = e.getY() - getHeight() / 2f;
                float R = Math.min(getWidth(), getHeight()) / 2f;
                if (dx * dx + dy * dy > R * R) return false;
                lastAngle = angleOf(e);
                downX = e.getX(); downY = e.getY();
                downAt = System.currentTimeMillis();
                moved = false;
                tickAccum = 0;
                velocity = 0;
                lastMoveNs = System.nanoTime();
                // attraper un disque lancé : il s'arrête sous le doigt (ce n'est pas un toucher)
                if (flinging) { stopFling(); moved = true; }
                touching = true;
                getParent().requestDisallowInterceptTouchEvent(true);
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                if (!moved && Math.hypot(e.getX() - downX, e.getY() - downY) > 8 * d) moved = true;
                if (!engine.hasTape()) return true;
                if (moved && !engine.scrubbing) engine.beginScrub();
                float a = angleOf(e);
                double da = a - lastAngle;
                if (da > Math.PI) da -= 2 * Math.PI;
                if (da < -Math.PI) da += 2 * Math.PI;
                lastAngle = a;
                long now = System.nanoTime();
                double dt = (now - lastMoveNs) / 1e9;
                lastMoveNs = now;
                if (dt > 1e-4) velocity = velocity * 0.6 + (da / dt) * 0.4;
                if (moved) {
                    engine.scrubBy(da / RAD_PER_SEC * AudioEngine.SR);
                    tick(da);
                }
                return true;
            }
            case MotionEvent.ACTION_UP: {
                touching = false;
                if (!moved && System.currentTimeMillis() - downAt < 350) {
                    performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                    if (onTap != null) onTap.run();
                    return true;
                }
                double idle = (System.nanoTime() - lastMoveNs) / 1e9;
                if (idle > 0.06) velocity = 0;
                velocity = Math.max(-MAX_VEL, Math.min(MAX_VEL, velocity));
                if (Math.abs(velocity) > 1.5 && engine.hasTape()) {
                    flinging = true;
                    lastFrameNs = System.nanoTime();
                    postOnAnimation(flingStep);
                } else engine.endScrub();
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                touching = false;
                stopFling();
                engine.endScrub();
                return true;
        }
        return super.onTouchEvent(e);
    }
}
