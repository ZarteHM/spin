package com.spin.player;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.Drawable;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

/**
 * Bouton-icône rond, sans fond : couleur choisie (TEXT2 pour les boutons à deux états), ou, actif,
 * icône TEXT sur une pastille ronde de 40 dp teintée de l'encre de l'accent, avec un point dessous.
 */
public class IconButton extends View {
    private Drawable icon;
    private final float d;
    private final int sizeDp;
    private boolean active;
    private int color = Style.TEXT;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float press;
    /** Pastille d'état actif : apparition 160 ms, disparition 120 ms. */
    private float shown, shownFrom;
    private long shownAt;
    private static final android.view.animation.DecelerateInterpolator EASE = new android.view.animation.DecelerateInterpolator();

    public IconButton(Context c, int res, int sizeDp, String desc) {
        super(c);
        d = c.getResources().getDisplayMetrics().density;
        this.sizeDp = sizeDp;
        setIcon(res);
        setContentDescription(desc);
        setClickable(true);
        setBackground(Style.rippleOval());
        setHapticFeedbackEnabled(true);
    }

    private int iconRes;

    public void setIcon(int res) {
        if (res == iconRes && icon != null) return; // même icône : rien à refaire
        iconRes = res;
        icon = getContext().getDrawable(res).mutate();
        invalidate();
    }

    public void setActive(boolean a) {
        if (a == active) return;
        active = a;
        shownFrom = isLaidOut() ? shown : (a ? 1f : 0f);   // avant le premier affichage : sans animation
        shown = shownFrom;
        shownAt = android.os.SystemClock.uptimeMillis();
        invalidate();
    }
    public void setColor(int c) { if (c != color) { color = c; invalidate(); } }

    /** Ombre portée sous l'icône (Style.SHADOW) : pour rester lisible posée sur la pochette ou le disque. */
    private boolean shadow;
    public void setShadow(boolean on) { if (on != shadow) { shadow = on; invalidate(); } }

    @Override
    public boolean performClick() {
        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
        return super.performClick();
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) animate().scaleX(0.88f).scaleY(0.88f).setDuration(90).start();
        else if (e.getActionMasked() == MotionEvent.ACTION_UP || e.getActionMasked() == MotionEvent.ACTION_CANCEL)
            animate().scaleX(1f).scaleY(1f).setDuration(160).start();
        return super.onTouchEvent(e);
    }

    @Override
    protected void onDraw(Canvas c) {
        int s = Math.round(sizeDp * d);
        int cx = getWidth() / 2, cy = getHeight() / 2;
        int ink = Style.accentInk;
        // pastille : opacité 0 → 1 et échelle 0,8 → 1 en apparaissant
        float goal = active ? 1f : 0f;
        if (shown != goal) {
            float k = Math.min(1f, (android.os.SystemClock.uptimeMillis() - shownAt) / (active ? 160f : 120f));
            shown = k >= 1f ? goal : shownFrom + (goal - shownFrom) * EASE.getInterpolation(k);
            if (shown != goal) postInvalidateOnAnimation();
        }
        if (shown > 0f) {
            p.setColor(Style.alpha(ink, Math.round(0x33 * shown)));
            c.drawCircle(cx, cy, 20 * d * (0.8f + 0.2f * shown), p);
        }
        int col = active ? Style.TEXT : color;   // l'actif est toujours plus clair que l'inactif
        if (!isEnabled()) col = Style.alpha(col, 0x55);
        if (shadow) {
            int o = Math.round(d);
            icon.setTint(Style.SHADOW);
            icon.setBounds(cx - s / 2, cy - s / 2 + o, cx + s / 2, cy + s / 2 + o);
            icon.draw(c);
        }
        icon.setTint(col);
        icon.setBounds(cx - s / 2, cy - s / 2, cx + s / 2, cy + s / 2);
        icon.draw(c);
        if (active) {
            p.setColor(ink);
            c.drawCircle(cx, cy + s / 2f + 5 * d, 2 * d, p);
        }
    }
}
