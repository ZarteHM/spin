package com.spin.player;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

import java.util.Locale;

/**
 * Barre d'avancement en forme d'onde (le morceau entier), avec le temps écoulé, le temps
 * restant et, au centre, la vitesse ou l'état du chargement. Toucher ou glisser pour se placer.
 */
public class WaveSeekView extends View {
    private final Player player;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rf = new RectF();
    private final float d;
    private boolean seeking;
    private double preview = -1;
    private float barsTop, barsBottom, left, width;
    private int lastStep = -1;

    public WaveSeekView(Context c, Player pl) {
        super(c);
        player = pl;
        d = c.getResources().getDisplayMetrics().density;
        p.setTypeface(Style.medium());
        p.setFontFeatureSettings("tnum");
        setContentDescription("Position dans le morceau");
    }

    private long lastKey = Long.MIN_VALUE;

    /** Redessine seulement si une barre, la couleur ou le décodage ont changé. */
    void refresh() {
        AudioEngine e = player.engine;
        Tape t = e.tape();
        int len = e.length();
        int bars = Math.max(1, (int) (getWidth() / (4f * d)));
        double pos = preview >= 0 ? preview : e.pos;
        long fb = len > 0 ? (long) (Math.min(1, Math.max(0, pos / len)) * bars * 2) : 0;   // demi-barre près
        long dec = t != null && len > 0 ? (long) (t.decoded / (float) len * bars) : 0;
        long key = fb * 31 + dec * 1_000_003L + Style.accent * 7L + (t != null ? System.identityHashCode(t) : 0) * 131L;
        if (key != lastKey) { lastKey = key; invalidate(); }
    }

    @Override
    protected void onDraw(Canvas c) {
        AudioEngine e = player.engine;
        float w = getWidth(), h = getHeight();
        int acc = Style.accent;
        Tape tape = e.tape();
        int len = e.length();
        double pos = preview >= 0 ? preview : e.pos;
        double frac = len > 0 ? Math.min(1, Math.max(0, pos / len)) : 0;

        left = 0; width = w;
        barsTop = 0; barsBottom = h - 22 * d;
        float mid = (barsTop + barsBottom) / 2f, amp = (barsBottom - barsTop) / 2f;
        float step = 4f * d, bw = 2.4f * d;
        int bars = Math.max(1, (int) (w / step));
        float gap = (w - bars * step) / 2f;
        p.setStyle(Paint.Style.FILL);
        if (tape != null) {
            float[] pk = tape.peaks;
            int expected = tape.expected > 0 ? tape.expected : AudioEngine.SR * 300;
            double scale = len > 0 ? (double) len / expected : 1;
            float dec = len > 0 ? Math.min(1f, tape.decoded / (float) len) : 0;
            for (int i = 0; i < bars; i++) {
                float f0 = i / (float) bars, f1 = (i + 1) / (float) bars;
                int a = (int) (f0 * scale * Tape.PEAKS), b = Math.max(a + 1, (int) (f1 * scale * Tape.PEAKS));
                float m = 0;
                for (int k = a; k < b && k < pk.length; k++) m = Math.max(m, pk[k]);
                boolean known = f0 <= dec;
                float bh = known ? Math.max(1.5f * d, (float) Math.pow(m, 0.7) * amp) : 1.5f * d;
                p.setColor(!known ? 0x14FFFFFF : f1 <= frac ? acc : f0 < frac ? Style.mix(acc, 0x55FFFFFF, 0.5f) : 0x38FFFFFF);
                float x = gap + i * step;
                rf.set(x, mid - bh, x + bw, mid + bh);
                c.drawRoundRect(rf, bw / 2, bw / 2, p);
            }
        } else {
            p.setColor(0x1AFFFFFF);
            rf.set(0, mid - 1 * d, w, mid + 1 * d);
            c.drawRoundRect(rf, d, d, p);
        }
        if (seeking && len > 0) {
            float hx = (float) (frac * w);
            p.setColor(0xFFFFFFFF);
            rf.set(hx - 1.2f * d, barsTop - 2 * d, hx + 1.2f * d, barsBottom + 2 * d);
            c.drawRoundRect(rf, d, d, p);
        }

        // temps
        float ty = h - 4 * d;
        p.setTextSize(12 * d);
        p.setTextAlign(Paint.Align.LEFT);
        p.setColor(seeking ? acc : Style.TEXT2);
        c.drawText(Track.clock((long) (pos * 1000 / AudioEngine.SR)), 0, ty, p);
        p.setTextAlign(Paint.Align.RIGHT);
        p.setColor(Style.TEXT3);
        c.drawText(len > 0 ? "-" + Track.clock(Math.max(0, (long) ((len - pos) * 1000 / AudioEngine.SR))) : "--:--", w, ty, p);
        // centre : chargement, vitesse, sens
        String mid1 = null;
        if (tape != null && tape.error != null) mid1 = "Lecture impossible";
        else if (e.mode == AudioEngine.PLAY && (e.starving || tape != null && tape.decoded == 0)) mid1 = "Chargement…";
        else if (player.busy != null) mid1 = player.busy;
        else if (Math.abs(e.speed - 1f) > 0.004f || e.reverse)
            mid1 = (e.reverse ? "◂ " : "") + String.format(Locale.FRANCE, "×%.2f", e.speed);
        if (mid1 != null) {
            p.setTextAlign(Paint.Align.CENTER);
            p.setColor(acc);
            p.setTextSize(11 * d);
            p.setLetterSpacing(0.06f);
            c.drawText(mid1.toUpperCase(Locale.FRANCE), w / 2, ty, p);
            p.setLetterSpacing(0);
        }
        if (e.mode == AudioEngine.PLAY || seeking || e.scrubbing || tape != null && !tape.done) postInvalidateDelayed(50);
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        AudioEngine e = player.engine;
        int len = e.length();
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (len <= 0) return false;
                seeking = true;
                lastStep = -1;
                getParent().requestDisallowInterceptTouchEvent(true);
            case MotionEvent.ACTION_MOVE: {
                if (!seeking) return false;
                float f = Math.max(0, Math.min(1, ev.getX() / Math.max(1, width)));
                preview = f * (double) len;
                int st = (int) (f * 40);
                if (st != lastStep) { if (lastStep >= 0) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); lastStep = st; }
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_UP:
                if (seeking) {
                    Tape t = e.tape();
                    double f = preview;
                    if (t != null && !t.done) f = Math.min(f, Math.max(0, t.decoded - AudioEngine.SR));
                    e.seek(f);
                }
            case MotionEvent.ACTION_CANCEL:
                seeking = false;
                preview = -1;
                invalidate();
                return true;
        }
        return false;
    }
}
