package com.spin.player;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.text.TextUtils;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

/** Molette : glisser vers le haut/bas pour régler, double-toucher pour revenir à la valeur par défaut. */
public class KnobView extends View {
    public interface Listener { void onChange(float value); }
    public interface Format { String of(float value); }

    private final String label;
    private final float min, max, def;
    private float value;
    private Listener listener;
    private Format format;
    private boolean dragging;
    private float downY, downValue;
    private long lastTap;
    private int lastStep = -1;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rf = new RectF();
    private final float d;
    /** Libellé en sp (10,5 sp) et hauteur de sa ligne : grandit avec la police du système. */
    private final float labelSize, labelH;
    private final android.text.TextPaint tp = new android.text.TextPaint(Paint.ANTI_ALIAS_FLAG);
    // libellé raccourci refait seulement quand le texte ou la place changent (rien d'alloué à chaque image)
    private String fitSrc, fitOut;
    private float fitW = -1;

    public KnobView(Context c, String label, float min, float max, float def, float value) {
        super(c);
        this.label = label;
        this.min = min;
        this.max = max;
        this.def = def;
        this.value = value;
        d = c.getResources().getDisplayMetrics().density;
        p.setTextAlign(Paint.Align.CENTER);
        labelSize = android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP, 10.5f, c.getResources().getDisplayMetrics());
        labelH = Math.max(14 * d, labelSize * 1.34f);
        tp.setTextAlign(Paint.Align.CENTER);
        tp.setTypeface(Style.medium());
        setContentDescription(label);
    }

    public KnobView onChange(Listener l) { listener = l; return this; }
    public KnobView format(Format f) { format = f; return this; }

    /** Change la valeur sans prévenir le listener (chargement d'un profil). */
    public void setValue(float v) {
        value = Math.max(min, Math.min(max, v));
        lastStep = Math.round(norm() * 20);
        invalidate();
    }

    private float norm() { return (value - min) / (max - min); }

    private void set(float v) {
        v = Math.max(min, Math.min(max, v));
        if (v == value) return;
        value = v;
        int step = Math.round(norm() * 20);
        if (step != lastStep) { lastStep = step; performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); }
        if (listener != null) listener.onChange(v);
        invalidate();
    }

    /** 92 dp à la police normale ; plus haut quand le libellé grandit, pour garder la taille de la molette. */
    @Override
    protected void onMeasure(int ws, int hs) {
        int want = Math.round(64 * d + 2 * labelH);
        setMeasuredDimension(getDefaultSize(getSuggestedMinimumWidth(), ws), resolveSize(want, hs));
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        float R = Math.min(w, h - labelH * 2) / 2f - 3 * d;
        if (R <= 0) return;
        float cx = w / 2f, cy = labelH * 0.2f + R + 3 * d;

        // piste de l'arc (270°)
        float ar = R;
        rf.set(cx - ar, cy - ar, cx + ar, cy + ar);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(3.5f * d);
        p.setColor(0x1FFFFFFF);
        c.drawArc(rf, 135, 270, false, p);
        p.setColor(Style.accentInk);
        boolean bipolar = min < 0 && max > 0;
        float n = norm();
        if (bipolar) {
            float zero = (0 - min) / (max - min);
            float a0 = 135 + 270 * Math.min(zero, n), a1 = 135 + 270 * Math.max(zero, n);
            c.drawArc(rf, a0, Math.max(0.5f, a1 - a0), false, p);
        } else {
            c.drawArc(rf, 135, Math.max(0.5f, 270 * n), false, p);
        }

        // corps
        p.setStyle(Paint.Style.FILL);
        p.setColor(Style.SURFACE3);
        p.setShadowLayer(6 * d, 0, 2 * d, 0x66000000);
        c.drawCircle(cx, cy, R * 0.72f, p);
        p.clearShadowLayer();
        p.setColor(0x0DFFFFFF);
        c.drawCircle(cx, cy - R * 0.05f, R * 0.6f, p);
        // index
        double a = Math.toRadians(135 + 270 * n);
        p.setStrokeWidth(2.5f * d);
        p.setStyle(Paint.Style.STROKE);
        p.setColor(Style.TEXT);
        c.drawLine(cx + (float) Math.cos(a) * R * 0.25f, cy + (float) Math.sin(a) * R * 0.25f,
                cx + (float) Math.cos(a) * R * 0.62f, cy + (float) Math.sin(a) * R * 0.62f, p);
        p.setStrokeCap(Paint.Cap.BUTT);

        // libellé ou valeur
        // une ligne : réduit jusqu'à 85 % au plus, puis points de suspension
        String txt = dragging && format != null ? format.of(value) : label;
        float room = w - 2 * d;
        if (!txt.equals(fitSrc) || room != fitW) {
            fitSrc = txt; fitW = room;
            tp.setTextSize(labelSize);
            float tw = tp.measureText(txt);
            float sz = tw > room ? Math.max(labelSize * 0.85f, labelSize * room / tw) : labelSize;
            tp.setTextSize(sz);
            fitOut = tp.measureText(txt) > room
                    ? TextUtils.ellipsize(txt, tp, room, TextUtils.TruncateAt.END).toString() : txt;
        }
        tp.setColor(dragging ? Style.accentInk : Style.TEXT2);
        c.drawText(fitOut, cx, cy + R + labelH, tp);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                getParent().requestDisallowInterceptTouchEvent(true);
                long now = System.currentTimeMillis();
                if (now - lastTap < 300) { set(def); lastTap = 0; }
                else lastTap = now;
                downY = e.getY();
                downValue = value;
                dragging = true;
                invalidate();
                return true;
            case MotionEvent.ACTION_MOVE:
                // 160 dp de course = toute la plage
                set(downValue + (downY - e.getY()) / (160 * d) * (max - min));
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                dragging = false;
                invalidate();
                return true;
        }
        return super.onTouchEvent(e);
    }
}
