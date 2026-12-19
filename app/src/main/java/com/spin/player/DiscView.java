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
    static final int V_BLACK = 0, V_COLOR = 1, V_CLEAR = 2, V_MARBLE = 3, V_PICTURE = 4;
    /** Couches fixes (la lumière ne tourne pas) : sous la partie qui tourne, et par-dessus. */
    private Bitmap under, over, marble;
    private String layerKey, marbleKey;
    private float armAngle = Float.NaN, armLift = 1f;
    private final Paint bp = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final android.graphics.Path path = new android.graphics.Path();

    private static int vinylColor(int style, int acc) {
        switch (style) {
            case V_COLOR: return Style.mix(acc, 0xFF000000, 0.5f) | 0xFF000000;
            case V_CLEAR: return Style.alpha(Style.mix(acc, 0xFFFFFFFF, 0.12f), 0x5C);
            case V_MARBLE: return Style.mix(acc, 0xFF000000, 0.3f) | 0xFF000000;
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
        q.setShader(new RadialGradient(o, o + 9 * d, D * 1.1f, new int[]{style == V_CLEAR ? 0x55000000 : 0xB0000000,
                style == V_CLEAR ? 0x40000000 : 0x90000000, 0}, new float[]{0f, 0.88f, 1f}, Shader.TileMode.CLAMP));
        uc.drawCircle(o, o + 9 * d, D * 1.1f, q);
        q.setShader(null);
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
            if (v > 0.55f) q.setColor(Style.alpha(0xFFFFFF, Math.round((v - 0.55f) * (light ? 60 : 44))));
            else q.setColor(Style.alpha(0x000000, Math.round((0.55f - v) * 90)));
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
        String key = acc + "/" + seed();
        if (key.equals(marbleKey)) return;
        marbleKey = key;
        int n = 256;
        int[] px = new int[n * n];
        java.util.Random r = new java.util.Random(seed());
        float[] g = new float[64 * 64];
        for (int i = 0; i < g.length; i++) g[i] = r.nextFloat();
        int c0 = Style.mix(acc, 0xFF000000, 0.45f), c1 = acc, c2 = Style.mix(acc, 0xFFFFFFFF, 0.55f);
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

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        float S = Math.min(w, h);
        if (S <= 0) return;
        // le disque laisse la place du bras en haut à droite
        float D = S * 0.41f;
        float cx = w / 2f - S * 0.05f, cy = h / 2f + S * 0.055f;
        float L = D * 0.40f;
        int acc = Style.accent;
        int style = Style.vinylMode(getContext());
        Player pl = Player.get();
        Bitmap cov = pl != null ? pl.cover : null;
        if (style == V_PICTURE && cov == null) style = V_BLACK;
        int layerAcc = Style.targetAccent(getContext(), pl != null ? pl.coverAccent : 0);
        buildLayers(D, L, style, layerAcc);
        boolean scrub = engine.scrubbing || touching;
        touchGlow += ((scrub ? 1f : 0f) - touchGlow) * 0.2f;

        double pos = engine.pos;
        int len = engine.length();
        float frac = len > 0 ? (float) Math.min(1, Math.max(0, pos / len)) : 0;
        float angle = (float) Math.toDegrees((pos / AudioEngine.SR) * RAD_PER_SEC);

        c.drawBitmap(under, cx - under.getWidth() / 2f, cy - under.getHeight() / 2f, bp);
        // la partie qui tourne : marbre ou image imprimée sur toute la galette
        if (style == V_MARBLE) {
            buildMarble(layerAcc);
            drawBitmapCircle(c, marble, cx, cy, D, angle);
        } else if (style == V_PICTURE) {
            drawBitmapCircle(c, cov, cx, cy, D, angle);
        }
        c.drawBitmap(over, cx - over.getWidth() / 2f, cy - over.getHeight() / 2f, bp);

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
                Track t = pl != null ? pl.current() : null;
                p.setTextAlign(Paint.Align.CENTER);
                p.setColor(Style.alpha(Style.onAccent(acc), 0xCC));
                p.setTypeface(Style.black());
                p.setTextSize(L * 0.16f);
                p.setLetterSpacing(0.25f);
                c.drawText("SPIN", cx, cy - L * 0.42f, p);
                p.setLetterSpacing(0);
                if (t != null) {
                    p.setTypeface(Style.medium());
                    p.setTextSize(L * 0.13f);
                    String tt = t.title.length() > 22 ? t.title.substring(0, 21) + "…" : t.title;
                    c.drawText(tt, cx, cy + L * 0.45f, p);
                    if (t.artist != null) {
                        p.setTextSize(L * 0.1f);
                        p.setColor(Style.alpha(Style.onAccent(acc), 0x99));
                        c.drawText(t.artist.length() > 28 ? t.artist.substring(0, 27) + "…" : t.artist, cx, cy + L * 0.62f, p);
                    }
                }
                c.restore();
            }
            // bord de l'étiquette et léger reflet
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

        // bras : posé sur le sillon qui correspond à l'avancement, levé en pause, au repos sans morceau
        boolean playing = engine.mode == AudioEngine.PLAY;
        boolean animating = drawArm(c, cx, cy, D, L, frac, len > 0, playing || scrub, acc);

        if (playing || flinging || touchGlow > 0.01f || engine.scrubbing || animating) postInvalidateOnAnimation();
    }

    /** Angle du bras (radians) pour que la pointe soit à la distance r du centre. */
    private static float armFor(float px, float py, float cx, float cy, float len, float r, int sign) {
        float vx = px - cx, vy = py - cy;
        float vv = (float) Math.hypot(vx, vy);
        float k = (r * r - vv * vv - len * len) / (2 * len);
        float cos = Math.max(-1f, Math.min(1f, k / vv));
        return (float) (Math.atan2(vy, vx) + sign * Math.acos(cos));
    }

    private boolean drawArm(Canvas c, float cx, float cy, float D, float L, float frac, boolean loaded, boolean down, int acc) {
        // pivot en haut à droite : la pointe part vers 4 h et descend en diagonale vers le centre
        float px = Math.min(getWidth() - 16 * d, cx + D * 0.95f), py = Math.max(20 * d, cy - D * 0.95f);
        float len = D * 1.55f;
        // côté du bras : celui où la pointe passe à droite du centre
        float t1 = armFor(px, py, cx, cy, len, D * 0.8f, 1), t2 = armFor(px, py, cx, cy, len, D * 0.8f, -1);
        int sign = px + len * Math.cos(t1) > px + len * Math.cos(t2) ? 1 : -1;
        float target = loaded ? armFor(px, py, cx, cy, len, D * 0.955f - (D * 0.955f - D * 0.5f) * frac, sign)
                : armFor(px, py, cx, cy, len, D * 1.13f, sign);
        if (Float.isNaN(armAngle)) armAngle = target;
        float diff = target - armAngle;
        boolean moving = Math.abs(diff) > 0.002f;
        armAngle += Math.abs(diff) < 0.02f ? diff : diff * 0.12f;
        float liftT = down && loaded ? 0f : 1f;
        armLift += (liftT - armLift) * 0.15f;
        boolean lifting = Math.abs(liftT - armLift) > 0.01f;

        float ux = (float) Math.cos(armAngle), uy = (float) Math.sin(armAngle);
        // ombre (plus décalée quand le bras est levé), puis le bras
        float sx = (3 + 7 * armLift) * d, sy = (5 + 11 * armLift) * d;
        armShape(c, px + sx, py + sy, ux, uy, len, D, true, acc);
        armShape(c, px, py, ux, uy, len, D, false, acc);
        return moving || lifting;
    }

    private void armShape(Canvas c, float px, float py, float ux, float uy, float len, float D, boolean shadow, int acc) {
        int sh = 0x55000000;
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        // contrepoids
        float cwx = px - ux * D * 0.2f, cwy = py - uy * D * 0.2f;
        p.setStrokeWidth(D * 0.075f);
        p.setColor(shadow ? sh : 0xFF3A3B42);
        c.drawLine(px - ux * D * 0.12f, py - uy * D * 0.12f, cwx, cwy, p);
        // tube
        float ex = px + ux * len * 0.84f, ey = py + uy * len * 0.84f;
        p.setStrokeWidth(4.2f * d);
        if (!shadow) p.setShader(new android.graphics.LinearGradient(px, py, ex, ey, 0xFFE6E8EC, 0xFFA7AAB2, Shader.TileMode.CLAMP));
        else p.setColor(sh);
        c.drawLine(px, py, ex, ey, p);
        p.setShader(null);
        if (!shadow) {
            p.setStrokeWidth(1f * d);
            p.setColor(0x66FFFFFF);
            c.drawLine(px - uy * 1.2f * d, py + ux * 1.2f * d, ex - uy * 1.2f * d, ey + ux * 1.2f * d, p);
        }
        // tête de lecture, légèrement décalée comme sur une vraie platine
        double a = Math.atan2(uy, ux) + Math.toRadians(-24);
        float hx = (float) Math.cos(a), hy = (float) Math.sin(a);
        float hl = D * 0.17f;
        p.setStrokeCap(Paint.Cap.SQUARE);
        p.setStrokeWidth(D * 0.07f);
        p.setColor(shadow ? sh : 0xFF26272D);
        c.drawLine(ex, ey, ex + hx * hl, ey + hy * hl, p);
        if (!shadow) {
            // lève-bras, à la couleur de l'accent
            p.setStrokeWidth(2.2f * d);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setColor(acc);
            float mx = ex + hx * hl * 0.55f, my = ey + hy * hl * 0.55f;
            c.drawLine(mx, my, mx - hy * D * 0.07f, my + hx * D * 0.07f, p);
        }
        p.setStrokeCap(Paint.Cap.ROUND);
        // pivot
        p.setStyle(Paint.Style.FILL);
        if (shadow) {
            p.setColor(sh);
            c.drawCircle(px, py, D * 0.1f, p);
            return;
        }
        p.setShader(new RadialGradient(px - D * 0.03f, py - D * 0.03f, D * 0.14f, 0xFF3C3D44, 0xFF17181C, Shader.TileMode.CLAMP));
        c.drawCircle(px, py, D * 0.1f, p);
        p.setShader(new RadialGradient(px - D * 0.015f, py - D * 0.015f, D * 0.06f, 0xFFF0F1F4, 0xFF80838C, Shader.TileMode.CLAMP));
        c.drawCircle(px, py, D * 0.048f, p);
        p.setShader(null);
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
