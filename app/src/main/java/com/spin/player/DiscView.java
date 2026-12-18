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

    private BitmapShader coverShader;
    private Bitmap coverSrc;
    private Shader discShade, sheen, shadow;
    private int shaderSize = -1;
    private Bitmap discCache;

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

    private void buildShaders(float cx, float cy, float D) {
        int key = Math.round(D);
        if (key == shaderSize) return;
        shaderSize = key;
        discCache = null;
        discShade = new RadialGradient(cx, cy - D * 0.15f, D * 1.15f,
                new int[]{0xFF1E1E25, 0xFF141419, 0xFF0C0C0F}, new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP);
        sheen = new SweepGradient(cx, cy,
                new int[]{0x00FFFFFF, 0x16FFFFFF, 0x00FFFFFF, 0x00FFFFFF, 0x0EFFFFFF, 0x00FFFFFF, 0x00FFFFFF},
                new float[]{0.05f, 0.13f, 0.22f, 0.55f, 0.63f, 0.72f, 1f});
        shadow = new RadialGradient(cx, cy + 10 * d, D * 1.12f,
                new int[]{0xAA000000, 0xAA000000, 0x00000000}, new float[]{0f, 0.86f, 1f}, Shader.TileMode.CLAMP);
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        float cx = w / 2f, cy = h / 2f;
        float R = Math.min(w, h) / 2f - 6 * d;
        if (R <= 0) return;
        int acc = Style.accent;
        double pos = engine.pos;
        int len = engine.length();
        float frac = len > 0 ? (float) Math.min(1, Math.max(0, pos / len)) : 0;
        boolean scrub = engine.scrubbing || touching;
        touchGlow += ((scrub ? 1f : 0f) - touchGlow) * 0.2f;

        float D = R * 0.885f;
        buildShaders(cx, cy, D);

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

        // ombre portée, disque et sillons : symétriques, dessinés une fois dans une image
        float L = D * 0.62f;
        int bs = (int) Math.ceil(D * 1.12f + 10 * d) * 2;
        if (discCache == null || discCache.getWidth() != bs) {
            discCache = Bitmap.createBitmap(bs, bs, Bitmap.Config.ARGB_8888);
            Canvas bc = new Canvas(discCache);
            float o = bs / 2f;
            bc.translate(o - cx, o - cy);
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xFFFFFFFF);
            p.setShader(shadow);
            bc.drawCircle(cx, cy + 10 * d, D * 1.12f, p);
            p.setShader(discShade);
            bc.drawCircle(cx, cy, D, p);
            p.setShader(null);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(0.8f * d);
            int k = 0;
            for (float r = L + 6 * d; r < D - 4 * d; r += 2.4f * d, k++) {
                p.setColor((k % 17 == 0) ? 0x14FFFFFF : 0x08FFFFFF);
                bc.drawCircle(cx, cy, r, p);
            }
            p.setStyle(Paint.Style.FILL);
        }
        c.drawBitmap(discCache, cx - bs / 2f, cy - bs / 2f, null);

        float angle = (float) Math.toDegrees((pos / AudioEngine.SR) * RAD_PER_SEC);

        c.save();
        c.rotate(angle, cx, cy);
        // repère sur la tranche : on voit le disque tourner
        p.setStyle(Paint.Style.FILL);
        p.setColor(0x33FFFFFF);
        c.drawCircle(cx, cy - D + 7 * d, 2 * d, p);

        // étiquette : la pochette
        Bitmap cov = Player.get() != null ? Player.get().cover : null;
        p.setColor(0xFFFFFFFF); // le shader prend l'alpha de la couleur : opaque
        if (cov != null) {
            if (coverShader == null || coverSrc != cov) {
                coverSrc = cov;
                coverShader = new BitmapShader(cov, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            }
            float sc = 2 * L / Math.min(cov.getWidth(), cov.getHeight());
            m.setScale(sc, sc);
            m.postTranslate(cx - cov.getWidth() * sc / 2f, cy - cov.getHeight() * sc / 2f);
            coverShader.setLocalMatrix(m);
            p.setShader(coverShader);
            c.drawCircle(cx, cy, L, p);
            p.setShader(null);
        } else {
            p.setShader(new RadialGradient(cx, cy - L * 0.4f, L * 1.4f, Style.mix(acc, 0xFFFFFFFF, 0.15f),
                    Style.mix(acc, 0xFF000000, 0.45f), Shader.TileMode.CLAMP));
            c.drawCircle(cx, cy, L, p);
            p.setShader(null);
            int s = Math.round(L * 0.5f);
            note.setTint(Style.alpha(0xFF000000, 0x88));
            note.setBounds(Math.round(cx - s / 2f), Math.round(cy - L * 0.55f), Math.round(cx + s / 2f), Math.round(cy - L * 0.55f + s));
            note.draw(c);
        }
        c.restore();

        // reflets fixes (la lumière ne tourne pas avec le disque)
        p.setShader(sheen);
        c.drawCircle(cx, cy, D, p);
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.2f * d);
        p.setColor(0x33000000);
        c.drawCircle(cx, cy, L, p);
        p.setColor(0x14FFFFFF);
        c.drawCircle(cx, cy, D - 0.6f * d, p);

        // axe
        p.setStyle(Paint.Style.FILL);
        p.setColor(Style.BG);
        c.drawCircle(cx, cy, 5.5f * d, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.2f * d);
        p.setColor(0x40FFFFFF);
        c.drawCircle(cx, cy, 5.5f * d, p);

        if (engine.mode == AudioEngine.PLAY || flinging || touchGlow > 0.01f || engine.scrubbing) postInvalidateOnAnimation();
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
