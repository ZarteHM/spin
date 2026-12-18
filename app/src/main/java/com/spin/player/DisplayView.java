package com.spin.player;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.MotionEvent;
import android.view.View;

import java.util.Locale;

/**
 * Le petit écran vert : état, titre qui défile, artiste, temps, vitesse,
 * et la forme d'onde du morceau entier (toucher ou glisser dessus pour s'y placer).
 */
public class DisplayView extends View {
    private static final int BG = 0xFF0F1A1C, FG = 0xFF7CF2C2, DIM = 0x447CF2C2, MID = 0x997CF2C2, RED = 0xFFE4572E;
    private final Player player;
    private final TextPaint p = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rf = new RectF();
    private final float d;
    private float wTop, wBottom, wLeft, wWidth;
    private boolean seeking;
    private double seekPreview = -1;
    private long titleStart;
    private String lastTitle;

    public DisplayView(Context c, Player pl) {
        super(c);
        player = pl;
        d = c.getResources().getDisplayMetrics().density;
        p.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.BOLD));
        setContentDescription("Écran");
    }

    @Override
    protected void onDraw(Canvas c) {
        AudioEngine e = player.engine;
        float w = getWidth(), h = getHeight();
        float pad = 14 * d;
        p.setStyle(Paint.Style.FILL);
        p.setColor(BG);
        rf.set(0, 0, w, h);
        c.drawRoundRect(rf, 14 * d, 14 * d, p);

        Track t = player.current();
        Tape tape = e.tape();
        boolean blink = (System.currentTimeMillis() / 400) % 2 == 0;

        // ligne 1 : état + position dans la file
        p.setTextSize(12 * d);
        p.setTextAlign(Paint.Align.LEFT);
        String st;
        String busy = player.busy;
        if (busy != null) { p.setColor(blink ? FG : DIM); st = "⟳ " + busy; }
        else if (tape != null && tape.error != null) { p.setColor(RED); st = "✕ ILLISIBLE"; }
        else if (e.mode == AudioEngine.PLAY && (e.starving || tape != null && tape.decoded == 0)) { p.setColor(blink ? FG : DIM); st = "⟳ CHARGEMENT"; }
        else if (e.scrubbing) { p.setColor(FG); st = "◎ BOBINE"; }
        else if (e.mode == AudioEngine.PLAY) { p.setColor(FG); st = "▶ LECTURE"; }
        else if (t == null) { p.setColor(DIM); st = "■ VIDE"; }
        else { p.setColor(FG); st = "❚❚ PAUSE"; }
        float y1 = pad + 12 * d;
        c.drawText(st, pad, y1, p);
        p.setTextAlign(Paint.Align.RIGHT);
        p.setColor(MID);
        java.util.List<Track> q = player.queue();
        String right = (player.shuffle ? "⤮ " : "") + (player.repeat == Player.REPEAT_ALL ? "⟲ " : player.repeat == Player.REPEAT_ONE ? "⟲1 " : "")
                + (q.isEmpty() ? "" : (player.index() + 1) + "/" + q.size());
        c.drawText(right, w - pad, y1, p);

        // titre (défile s'il est trop long) et artiste
        String title = t == null ? "Choisissez de la musique" : t.title;
        if (!title.equals(lastTitle)) { lastTitle = title; titleStart = System.currentTimeMillis(); }
        p.setTextAlign(Paint.Align.LEFT);
        p.setColor(FG);
        p.setTextSize(20 * d);
        float y2 = y1 + 28 * d;
        float tw = p.measureText(title), avail = w - 2 * pad;
        c.save();
        c.clipRect(pad, y2 - 24 * d, w - pad, y2 + 6 * d);
        if (tw <= avail) c.drawText(title, pad, y2, p);
        else {
            float gap = 48 * d, period = tw + gap;
            long el = System.currentTimeMillis() - titleStart;
            float off = el < 2000 ? 0 : ((el - 2000) * 0.03f * d) % period;
            c.drawText(title, pad - off, y2, p);
            c.drawText(title, pad - off + period, y2, p);
        }
        c.restore();
        p.setTextSize(12 * d);
        p.setColor(MID);
        String sub = t == null ? "Bibliothèque : touche ☰" : t.subtitle();
        float y3 = y2 + 18 * d;
        c.drawText(TextUtils.ellipsize(sub, p, avail, TextUtils.TruncateAt.END).toString(), pad, y3, p);

        // temps et vitesse
        double pos = seekPreview >= 0 ? seekPreview : e.pos;
        int len = e.length();
        p.setColor(FG);
        p.setTextSize(28 * d);
        float y4 = y3 + 34 * d;
        String tm = Track.clock((long) (pos * 1000 / AudioEngine.SR));
        c.drawText(tm, pad, y4, p);
        float tmW = p.measureText(tm);
        p.setTextSize(12 * d);
        p.setColor(DIM);
        c.drawText(" / " + (len > 0 ? Track.clock(len * 1000L / AudioEngine.SR) : "--:--"), pad + tmW, y4, p);
        p.setTextAlign(Paint.Align.RIGHT);
        p.setColor(FG);
        boolean off1 = Math.abs(e.speed - 1f) > 0.004f || e.reverse;
        p.setColor(off1 ? FG : DIM);
        c.drawText(String.format(Locale.ROOT, "%s×%.2f", e.reverse ? "◀ " : "", e.speed), w - pad, y4, p);

        // forme d'onde du morceau entier
        float wy0 = y4 + 12 * d, wy1 = h - pad;
        wTop = wy0; wBottom = wy1; wLeft = pad; wWidth = w - 2 * pad;
        float mid = (wy0 + wy1) / 2f, amp = (wy1 - wy0) / 2f;
        int bars = (int) (wWidth / (3 * d));
        float bw = wWidth / Math.max(1, bars);
        double frac = len > 0 ? Math.min(1, pos / len) : 0;
        if (tape != null) {
            float[] pk = tape.peaks;
            int expected = tape.expected > 0 ? tape.expected : AudioEngine.SR * 300;
            // les crêtes sont rangées sur la longueur prévue : on recadre si le réel diffère
            double scale = len > 0 ? (double) len / expected : 1;
            float decodedFrac = len > 0 ? Math.min(1f, tape.decoded / (float) len) : 0;
            for (int i = 0; i < bars; i++) {
                float f0 = i / (float) bars, f1 = (i + 1) / (float) bars;
                int a = (int) (f0 * scale * Tape.PEAKS), b = Math.max(a + 1, (int) (f1 * scale * Tape.PEAKS));
                float m = 0;
                for (int k = a; k < b && k < pk.length; k++) m = Math.max(m, pk[k]);
                float bh = Math.max(1.2f * d, (float) Math.sqrt(m) * amp);
                boolean played = f1 <= frac;
                p.setColor(f0 > decodedFrac ? 0x1A7CF2C2 : played ? FG : DIM);
                c.drawRect(pad + i * bw, mid - bh, pad + i * bw + bw * 0.62f, mid + bh, p);
            }
        } else {
            p.setColor(DIM);
            c.drawRect(pad, mid - 0.6f * d, w - pad, mid + 0.6f * d, p);
        }
        // tête de lecture
        float hx = pad + (float) frac * wWidth;
        p.setColor(RED);
        c.drawRect(hx - 1 * d, wy0, hx + 1 * d, wy1, p);

        if (e.mode == AudioEngine.PLAY || e.scrubbing || seeking || busy != null || title.length() > 0 && tw > avail) postInvalidateOnAnimation();
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        AudioEngine e = player.engine;
        int len = e.length();
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (ev.getY() < wTop - 8 * d || len <= 0) return false;
                seeking = true;
                getParent().requestDisallowInterceptTouchEvent(true);
            case MotionEvent.ACTION_MOVE:
                if (!seeking) return false;
                seekPreview = frameAt(ev.getX(), len);
                invalidate();
                return true;
            case MotionEvent.ACTION_UP:
                if (seeking) {
                    Tape t = e.tape();
                    double f = frameAt(ev.getX(), len);
                    // impossible d'aller plus loin que ce qui est déjà chargé
                    if (t != null && !t.done) f = Math.min(f, Math.max(0, t.decoded - AudioEngine.SR));
                    e.seek(f);
                    if (AudioEngine.shared != null) AudioEngine.shared.clack();
                }
            case MotionEvent.ACTION_CANCEL:
                seeking = false;
                seekPreview = -1;
                invalidate();
                return true;
        }
        return false;
    }

    private double frameAt(float x, int len) {
        float f = Math.max(0, Math.min(1, (x - wLeft) / Math.max(1, wWidth)));
        return f * (double) len;
    }
}
