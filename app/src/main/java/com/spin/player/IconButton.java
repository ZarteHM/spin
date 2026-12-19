package com.spin.player;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.Drawable;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

/** Bouton-icône rond, sans fond : blanc, ou couleur d'accent avec un point dessous quand il est actif. */
public class IconButton extends View {
    private Drawable icon;
    private final float d;
    private final int sizeDp;
    private boolean active;
    private int color = Style.TEXT;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float press;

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

    public void setActive(boolean a) { if (a != active) { active = a; invalidate(); } }
    public void setColor(int c) { if (c != color) { color = c; invalidate(); } }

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
        int col = active ? Style.accent : color;
        if (!isEnabled()) col = Style.alpha(col, 0x55);
        icon.setTint(col);
        icon.setBounds(cx - s / 2, cy - s / 2, cx + s / 2, cy + s / 2);
        icon.draw(c);
        if (active) {
            p.setColor(Style.accent);
            c.drawCircle(cx, cy + s / 2f + 5 * d, 2 * d, p);
        }
    }
}
