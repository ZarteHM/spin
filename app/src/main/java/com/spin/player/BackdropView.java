package com.spin.player;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;

/**
 * Fond du lecteur : les trois couleurs de la pochette en grandes nappes qui dérivent lentement
 * pendant la lecture et respirent avec le volume du morceau ; la pochette floutée en filigrane.
 */
public class BackdropView extends View {
    private Bitmap cur, prev;
    private long changedAt;
    private final Paint p = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final Paint blob = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shade = new Paint();
    private final Rect src = new Rect();
    private final RectF dst = new RectF();
    private int shadeH = -1;
    private int[] pal = {0, 0, 0}, prevPal = {0, 0, 0};
    /** Phase du mouvement : n'avance que pendant la lecture. */
    private double phase;
    private long lastFrame;
    private float level, kick;

    public BackdropView(Context c) { super(c); }

    public void setImage(Bitmap b, int[] palette) {
        int[] np = palette != null ? palette : new int[]{0, 0, 0};
        boolean same = b == cur && np[0] == pal[0] && np[1] == pal[1] && np[2] == pal[2];
        if (same) return;
        prevPal = currentPal();
        pal = np.clone();
        if (b != cur) { prev = cur; cur = b; }
        changedAt = System.currentTimeMillis();
        invalidate();
    }

    private float fade() { return Math.min(1f, (System.currentTimeMillis() - changedAt) / 900f); }

    private int[] currentPal() {
        float t = fade();
        int[] out = new int[3];
        for (int i = 0; i < 3; i++) out[i] = Style.mix(colorOr(prevPal[i], i), colorOr(pal[i], i), t);
        return out;
    }

    /** Sans pochette colorée : l'accent et deux variantes sombres. */
    private static int colorOr(int c, int i) {
        if (c != 0) return c;
        int a = Style.accent;
        return i == 0 ? a : i == 1 ? Style.mix(a, 0xFF3A3A48, 0.6f) : Style.mix(a, 0xFF101018, 0.5f);
    }

    private void drawCrop(Canvas c, Bitmap b, int alpha) {
        float w = getWidth(), h = getHeight();
        float s = Math.max(w / b.getWidth(), h / b.getHeight()) * 1.15f;
        float bw = b.getWidth() * s, bh = b.getHeight() * s;
        src.set(0, 0, b.getWidth(), b.getHeight());
        dst.set((w - bw) / 2, (h - bh) / 2 - h * 0.08f, (w + bw) / 2, (h + bh) / 2 - h * 0.08f);
        p.setAlpha(alpha);
        c.drawBitmap(b, src, dst, p);
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        c.drawColor(Style.BG);
        AudioEngine e = AudioEngine.shared;
        boolean playing = e != null && e.mode == AudioEngine.PLAY;
        long now = System.currentTimeMillis();
        float dt = lastFrame == 0 ? 0 : Math.min(0.1f, (now - lastFrame) / 1000f);
        lastFrame = now;
        if (playing) phase += dt * e.speed;

        // volume du moment : lissé pour la respiration, et ses à-coups pour la vibration
        float target = 0;
        Tape tp = e != null ? e.tape() : null;
        if (playing && tp != null && e.length() > 0) {
            int i = (int) Math.min(Tape.PEAKS - 1, Math.max(0, e.pos / e.length() * Tape.PEAKS));
            target = Math.min(1f, tp.peaks[i] * 1.4f);
        }
        float kickNow = Math.max(0, target - level);
        level += (target - level) * 0.15f;
        kick = Math.max(kick * 0.82f, kickNow);

        // la pochette, en filigrane
        float t = fade();
        if (prev != null && t < 1) drawCrop(c, prev, Math.round(55 * (1 - t)));
        if (cur != null) drawCrop(c, cur, Math.round(55 * t));

        // trois lumières, une par couleur, bien séparées, qui dérivent et vibrent avec le son
        int[] cp = currentPal();
        float big = Math.max(w, h);
        double ph = phase * 0.13;
        float[][] path = {
                {0.22f, 0.20f, 0.50f, 1.0f, 1.3f},
                {0.86f, 0.36f, 0.46f, 0.8f, 1.7f},
                {0.40f, 0.70f, 0.44f, 1.25f, 0.9f},
        };
        float jitter = 6f * kick;
        for (int i = 2; i >= 0; i--) {
            float[] q = path[i];
            float x = w * (q[0] + 0.16f * (float) Math.sin(ph * q[3] + i * 2.1)) + jitter * (float) Math.sin(phase * 47 + i * 3);
            float y = h * (q[1] + 0.10f * (float) Math.cos(ph * q[4] + i * 1.3)) + jitter * (float) Math.cos(phase * 53 + i);
            float r = big * q[2] * (1f + 0.16f * level + 0.14f * kick + 0.04f * (float) Math.sin(ph * 2.3 + i));
            int col = cp[i];
            // une lumière noire ne se verrait pas : elle devient un gris profond
            float[] hv = new float[3];
            android.graphics.Color.colorToHSV(col, hv);
            if (hv[2] < 0.3f) col = 0xFF3A3A44;
            int a0 = Math.min(0xFF, Math.round((i == 0 ? 0xD8 : 0xC8) * (0.85f + 0.15f * level + 0.2f * kick)));
            blob.setShader(new RadialGradient(x, y, r, new int[]{Style.alpha(col, a0), Style.alpha(col, a0 / 3), 0},
                    new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
            c.drawCircle(x, y, r, blob);
        }
        blob.setShader(null);

        // voile : couleurs en haut, sombre en bas pour les commandes
        if (shadeH != (int) h) {
            shadeH = (int) h;
            shade.setShader(new LinearGradient(0, 0, 0, h,
                    new int[]{0x40000000, 0x60000000, 0xC0000000, 0xEE000000}, new float[]{0f, 0.45f, 0.76f, 1f}, Shader.TileMode.CLAMP));
        }
        c.drawRect(0, 0, w, h, shade);

        if (t < 1) postInvalidateOnAnimation();
        else {
            prev = null;
            if (!playing) lastFrame = 0; // pendant la lecture, l'horloge du lecteur redessine (~30 images/s)
        }
    }
}
