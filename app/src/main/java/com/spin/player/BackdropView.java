package com.spin.player;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;

/** Fond du lecteur : la pochette très floue, assombrie, en fondu quand le morceau change. */
public class BackdropView extends View {
    private Bitmap cur, prev;
    private long changedAt;
    private final Paint p = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final Paint shade = new Paint();
    private final Rect src = new Rect();
    private final RectF dst = new RectF();
    private int shadeH = -1, glowAcc;

    public BackdropView(Context c) { super(c); }

    public void setImage(Bitmap b) {
        if (b == cur) return;
        prev = cur;
        cur = b;
        changedAt = System.currentTimeMillis();
        invalidate();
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
        float t = Math.min(1f, (System.currentTimeMillis() - changedAt) / 700f);
        if (prev != null && t < 1) drawCrop(c, prev, 255);
        if (cur != null) drawCrop(c, cur, Math.round(255 * t));
        else if (prev != null && t < 1) { p.setAlpha(Math.round(255 * t)); c.drawColor(Style.alpha(Style.BG, Math.round(255 * t))); }
        if (t < 1) postInvalidateOnAnimation(); else prev = null;
        // voile : laisse deviner les couleurs en haut, sombre en bas pour les commandes
        if (shadeH != (int) h) {
            shadeH = (int) h;
            shade.setShader(new LinearGradient(0, 0, 0, h,
                    new int[]{0x99000000, 0xB3000000, 0xE6000000, 0xF5000000}, new float[]{0f, 0.4f, 0.72f, 1f}, Shader.TileMode.CLAMP));
        }
        c.drawRect(0, 0, w, h, shade);
        // halo de l'accent derrière le disque
        int acc = Style.accent;
        Paint g = new Paint();
        g.setShader(new RadialGradient(w / 2, h * 0.38f, w * 0.75f, Style.alpha(acc, 0x22), 0, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, g);
    }
}
