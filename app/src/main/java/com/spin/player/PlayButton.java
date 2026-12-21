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
    /**
     * Débord de la vue autour de la place du bouton (dp), de chaque côté : le halo y est dessiné en entier.
     * Le parent compense par des marges négatives ; les touchers dans ce débord ne sont pas pris.
     */
    static final int HALO = 20;
    private final Drawable play, pause;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float d;
    private boolean playing;
    private float morph; // 0 = ▶, 1 = ❚❚
    /** Accent trop sombre pour le fond (Noir) : liseré TEXT de 1,5 dp à l'intérieur du disque. */
    private int ringFor = 0;
    private boolean ring;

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
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
            // seule la place du bouton est touchable, pas le débord du halo (il recouvre les voisins)
            float in = HALO * d;
            if (e.getX() < in || e.getY() < in || e.getX() > getWidth() - in || e.getY() > getHeight() - in) return false;
        }
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) animate().scaleX(0.92f).scaleY(0.92f).setDuration(90).start();
        else if (e.getActionMasked() == MotionEvent.ACTION_UP || e.getActionMasked() == MotionEvent.ACTION_CANCEL)
            animate().scaleX(1f).scaleY(1f).setDuration(180).start();
        return super.onTouchEvent(e);
    }

    @Override
    protected void onDraw(Canvas c) {
        float cx = getWidth() / 2f, cy = getHeight() / 2f;
        float r = Math.min(getWidth(), getHeight()) / 2f - (HALO + 8) * d;
        int acc = Style.accent;
        p.setColor(acc);
        p.setShadowLayer(14 * d, 0, 4 * d, Style.alpha(acc, 0x66));
        c.drawCircle(cx, cy, r, p);
        p.clearShadowLayer();
        if (acc != ringFor) { ringFor = acc; ring = Style.contrast(acc | 0xFF000000, Style.BG) < 3; }
        if (ring) {
            float sw = 1.5f * d;
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(sw);
            p.setColor(Style.TEXT);
            c.drawCircle(cx, cy, r - sw / 2, p);
            p.setStyle(Paint.Style.FILL);
        }
        float target = playing ? 1 : 0;
        morph += (target - morph) * 0.35f;
        if (Math.abs(target - morph) < 0.01f) morph = target; else postInvalidateOnAnimation();
        int on = Style.onAccent(acc);
        // cx, cy : centre de la place du bouton (le débord HALO est le même de chaque côté)
        float s = r * 0.95f, h = s / 2;
        // ▶ : son cadre (x 8 à 19,8 sur 24 dans ic_play) centré, puis poussé de 4 % du rayon vers la droite,
        // à mi-chemin entre le cadre et le centre de gravité : il paraît centré
        float off = (1 - morph) * (r * 0.04f - s * (13.9f - 12f) / 24f);
        play.setTint(on);
        play.setAlpha(Math.round(255 * (1 - morph)));
        play.setBounds(Math.round(cx - h + off), Math.round(cy - h), Math.round(cx + h + off), Math.round(cy + h));
        play.draw(c);
        // ❚❚ : ic_pause est symétrique (x 6 à 18, y 5 à 19 sur 24) : centrée exactement
        pause.setTint(on);
        pause.setAlpha(Math.round(255 * morph));
        pause.setBounds(Math.round(cx - h), Math.round(cy - h), Math.round(cx + h), Math.round(cy + h));
        pause.draw(c);
    }
}
