package com.spin.player;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.Drawable;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

/** Le grand bouton lecture/pause : disque plein couleur d'accent, avec un léger halo. */
public class PlayButton extends View {
    private final Drawable play, pause;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float d;
    private boolean playing;
    private float morph; // 0 = ▶, 1 = ❚❚

    public PlayButton(Context c) {
        super(c);
        d = c.getResources().getDisplayMetrics().density;
        play = c.getDrawable(R.drawable.ic_play).mutate();
        pause = c.getDrawable(R.drawable.ic_pause).mutate();
        setClickable(true);
        setContentDescription("Lecture");
    }

    public void setPlaying(boolean pl) {
        if (pl != playing) {
            playing = pl;
            setContentDescription(pl ? "Pause" : "Lecture");
            invalidate();
        }
    }

    @Override
    public boolean performClick() {
        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
        return super.performClick();
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) animate().scaleX(0.92f).scaleY(0.92f).setDuration(90).start();
        else if (e.getActionMasked() == MotionEvent.ACTION_UP || e.getActionMasked() == MotionEvent.ACTION_CANCEL)
            animate().scaleX(1f).scaleY(1f).setDuration(180).start();
        return super.onTouchEvent(e);
    }

    @Override
    protected void onDraw(Canvas c) {
        float cx = getWidth() / 2f, cy = getHeight() / 2f;
        float r = Math.min(getWidth(), getHeight()) / 2f - 8 * d;
        int acc = Style.accent;
        p.setColor(acc);
        p.setShadowLayer(14 * d, 0, 4 * d, Style.alpha(acc, 0x66));
        c.drawCircle(cx, cy, r, p);
        p.clearShadowLayer();
        float target = playing ? 1 : 0;
        morph += (target - morph) * 0.35f;
        if (Math.abs(target - morph) < 0.01f) morph = target; else postInvalidateOnAnimation();
        int on = Style.onAccent(acc);
        int s = Math.round(r * 0.95f);
        int ix = Math.round(cx), iy = Math.round(cy);
        // ▶ légèrement décalé à droite pour paraître centré
        int off = Math.round((1 - morph) * r * 0.06f);
        play.setTint(on);
        play.setAlpha(Math.round(255 * (1 - morph)));
        play.setBounds(ix - s / 2 + off, iy - s / 2, ix + s / 2 + off, iy + s / 2);
        play.draw(c);
        pause.setTint(on);
        pause.setAlpha(Math.round(255 * morph));
        pause.setBounds(ix - s / 2, iy - s / 2, ix + s / 2, iy + s / 2);
        pause.draw(c);
    }
}
