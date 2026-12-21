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
 * restant et, au centre, l'état du chargement, un message bref ou la vitesse. Toucher ou glisser pour se placer.
 */
public class WaveSeekView extends View {
    private final Player player;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rf = new RectF();
    private final float d;
    /** Temps (12 sp) et centre (11 sp) : en sp, ils grandissent avec la police du système. */
    private final float timeSize, midSize;
    private boolean seeking;
    private double preview = -1;
    private float barsTop, barsBottom, left, width;
    private int lastStep = -1;

    public WaveSeekView(Context c, Player pl) {
        super(c);
        player = pl;
        d = c.getResources().getDisplayMetrics().density;
        timeSize = android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP, 12, c.getResources().getDisplayMetrics());
        midSize = android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP, 11, c.getResources().getDisplayMetrics());
        p.setTypeface(Style.medium());
        p.setFontFeatureSettings("tnum");
        setContentDescription("Position dans le morceau");
    }

    /** Hauteur d'une ligne de temps (px) : la vue se dimensionne d'après elle (police 200 %). */
    float timeLineHeight() {
        p.setTextSize(timeSize);
        return p.descent() - p.ascent();
    }

    private long lastKey = Long.MIN_VALUE;
    /** Message bref au centre (« À REBOURS », « À L'ENDROIT ») et son échéance. */
    private String flashText;
    private long flashUntil;
    /** La pastille vitesse est à l'écran : le centre ne répète pas la vitesse. */
    private boolean speedShown = true;

    void flash(String text, long ms) {
        flashText = text;
        flashUntil = android.os.SystemClock.uptimeMillis() + ms;
        invalidate();
    }

    void setSpeedShown(boolean shown) { if (shown != speedShown) { speedShown = shown; invalidate(); } }

    /** Le bandeau d'erreur est à l'écran : le centre ne répète pas « Lecture impossible ». */
    private boolean errorShown;
    /** Fin de la file : le centre le dit à la place du reste. */
    private boolean ended;

    void setErrorShown(boolean shown) { if (shown != errorShown) { errorShown = shown; invalidate(); } }
    void setEnded(boolean on) { if (on != ended) { ended = on; invalidate(); } }

    // « CHARGEMENT JUSQU'À 3:20… » : refait seulement quand la seconde visée change (rien d'alloué à chaque image)
    private long wantSec = -1;
    private String wantText;

    /** Redessine seulement si une barre, la couleur ou le décodage ont changé. */
    void refresh() {
        AudioEngine e = player.engine;
        Tape t = e.tape();
        int len = e.length();
        int bars = Math.max(1, (int) (getWidth() / (4f * d)));
        double pos = preview >= 0 ? preview : e.pos;
        long fb = len > 0 ? (long) (Math.min(1, Math.max(0, pos / len)) * bars * 2) : 0;   // demi-barre près
        long dec = t != null && len > 0 ? (long) (t.decoded / (float) len * bars) : 0;
        long key = fb * 31 + dec * 1_000_003L + Style.accentInk * 7L + (t != null ? System.identityHashCode(t) : 0) * 131L + (e.scrubbing ? 17 : 0)
                + (long) (e.want / AudioEngine.SR) * 7919L;
        if (key != lastKey) { lastKey = key; invalidate(); }
    }

    @Override
    protected void onDraw(Canvas c) {
        AudioEngine e = player.engine;
        float w = getWidth(), h = getHeight();
        int acc = Style.accentInk;
        Tape tape = e.tape();
        int len = e.length();
        double pos = preview >= 0 ? preview : e.pos;
        double frac = len > 0 ? Math.min(1, Math.max(0, pos / len)) : 0;

        left = 0; width = w;
        // la ligne des temps prend la hauteur de sa police (sp) ; les barres, le reste
        p.setTextSize(timeSize);
        float tDesc = p.descent(), tLine = tDesc - p.ascent();
        barsTop = 0; barsBottom = Math.max(barsTop + 8 * d, h - tLine - 8 * d);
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
                // au-delà de la partie chargée : à peine visible, pour qu'on voie la limite
                p.setColor(!known ? Style.alpha(Style.TEXT, 0x14) : f1 <= frac ? acc : f0 < frac ? Style.mix(acc, 0x55FFFFFF, 0.5f) : Style.alpha(Style.TEXT, Style.UNREAD));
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
        float ty = h - tDesc - d;
        p.setTextSize(timeSize);
        p.setTextAlign(Paint.Align.LEFT);
        p.setColor(seeking || e.scrubbing ? acc : Style.TEXT2);   // aussi quand on tourne le disque
        String t0 = Track.clock((long) (pos * 1000 / AudioEngine.SR));
        c.drawText(t0, 0, ty, p);
        p.setTextAlign(Paint.Align.RIGHT);
        p.setColor(Style.TEXT2);
        String t1 = len > 0 ? "-" + Track.clock(Math.max(0, (long) ((len - pos) * 1000 / AudioEngine.SR))) : "--:--";
        c.drawText(t1, w, ty, p);
        // le centre tient entre les deux temps (grande police : il rétrécit plutôt que de les chevaucher)
        float side = Math.max(p.measureText(t0), p.measureText(t1));
        // centre : fin de file, erreur, chargement, message bref, vitesse
        String mid1 = null;
        double want = e.want;
        if (ended) mid1 = "Fin de la file";
        else if (tape != null && tape.error != null) mid1 = errorShown ? null : "Lecture impossible";
        else if (want >= 0) {
            long ws = (long) (want / AudioEngine.SR);
            if (ws != wantSec) { wantSec = ws; wantText = "Chargement jusqu'à " + Track.clock(ws * 1000) + "…"; }
            mid1 = wantText;
        }
        else if (e.mode == AudioEngine.PLAY && (e.starving || tape != null && tape.decoded == 0)) mid1 = "Chargement…";
        else if (flashText != null && android.os.SystemClock.uptimeMillis() < flashUntil) mid1 = flashText;
        else if (player.busy != null) mid1 = player.busy;
        // le sens est dit par la pastille « À rebours » ; la vitesse, seulement si sa pastille n'est pas là
        else if (!speedShown && Math.abs(e.speed - 1f) > 0.004f)
            mid1 = String.format(Locale.FRANCE, "×%.2f", e.speed);
        if (mid1 != null) {
            p.setTextAlign(Paint.Align.CENTER);
            p.setColor(acc);
            p.setTextSize(midSize);
            p.setLetterSpacing(0.06f);
            String mt = mid1.toUpperCase(Locale.FRANCE);
            float room = w - 2 * side - 16 * d, mw = p.measureText(mt);
            if (mw > room && room > 0) p.setTextSize(Math.max(midSize * 0.5f, midSize * room / mw));
            c.drawText(mt, w / 2, ty, p);
            p.setLetterSpacing(0);
        }
        long rest = flashUntil - android.os.SystemClock.uptimeMillis();
        if (rest <= 0) flashText = null;
        if (e.mode == AudioEngine.PLAY || seeking || e.scrubbing || want >= 0 || tape != null && !tape.done) postInvalidateDelayed(50);
        else if (flashText != null) postInvalidateDelayed(rest + 16);   // pour l'effacer, même en pause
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
                // au-delà de la partie chargée : la tête va à la limite et la position demandée est retenue
                if (seeking) e.seekToward(preview);
            case MotionEvent.ACTION_CANCEL:
                seeking = false;
                preview = -1;
                invalidate();
                return true;
        }
        return false;
    }
}
