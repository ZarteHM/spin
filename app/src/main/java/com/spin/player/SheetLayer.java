package com.spin.player;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.view.animation.AccelerateInterpolator;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;

/**
 * Feuilles posées dans l'écran du bas (deux écrans) : un voile et une feuille à la fois, 85 % de la hauteur au plus.
 * Le voile sert aussi seul, pendant la saisie d'un nom en haut. Avec un seul écran, Sheet garde son Dialog.
 */
final class SheetLayer extends FrameLayout {
    private final View veil;
    private final float d;
    private View box;
    /** Saisie en cours en haut : toucher le voile l'annule. */
    private Runnable cover;
    private int insetBottom;

    SheetLayer(Context c) {
        super(c);
        d = c.getResources().getDisplayMetrics().density;
        setElevation(24 * d);   // au-dessus du panneau « Couleur du son »
        veil = new View(c);
        veil.setBackgroundColor(Style.SCRIM);
        veil.setOnClickListener(v -> { if (cover != null) cover.run(); else dismiss(); });
        addView(veil, new LayoutParams(-1, -1));
        setVisibility(GONE);
    }

    void setInsetBottom(int b) { insetBottom = b; }

    boolean isOpen() { return box != null; }

    /** Pose une feuille (elle remplace celle qui est là) ; rend de quoi la fermer. */
    Runnable show(View b) {
        if (box != null) out(box);
        box = b;
        b.setClickable(true);   // un toucher à côté des lignes ne ferme pas
        b.setPadding(b.getPaddingLeft(), b.getPaddingTop(), b.getPaddingRight(), b.getPaddingBottom() + insetBottom);
        addView(b, new LayoutParams(-1, -2, Gravity.BOTTOM));
        b.setTranslationY(80 * d);
        b.setAlpha(0f);
        b.animate().translationY(0).alpha(1f).setDuration(220).setInterpolator(new DecelerateInterpolator(2f)).start();
        shade();
        return () -> { if (box == b) dismiss(); };
    }

    void dismiss() {
        if (box == null) return;
        out(box);
        box = null;
        shade();
    }

    /** Voile seul, le temps d'une saisie en haut ; null : fini. */
    void setCover(Runnable cancel) {
        cover = cancel;
        shade();
    }

    /** Tout disparaît sans animation (changement d'écran). */
    void clear() {
        veil.animate().cancel();
        getOverlay().clear();
        if (box != null) { box.animate().cancel(); removeView(box); box = null; }
        cover = null;
        veil.setAlpha(0f);
        setVisibility(GONE);
    }

    /** La feuille qui sort est dessinée par-dessus, mais ne reçoit plus de toucher. */
    private void out(View b) {
        b.animate().cancel();
        getOverlay().add(b);
        b.animate().translationY(b.getHeight()).alpha(0f).setDuration(180).setInterpolator(new AccelerateInterpolator(1.5f))
                .withEndAction(() -> getOverlay().remove(b)).start();
    }

    private void shade() {
        boolean on = box != null || cover != null;
        veil.animate().cancel();
        if (on) {
            if (getVisibility() != VISIBLE) { veil.setAlpha(0f); setVisibility(VISIBLE); }
            veil.animate().alpha(1f).setDuration(150).start();
        } else veil.animate().alpha(0f).setDuration(180).withEndAction(() -> setVisibility(GONE)).start();
    }

    @Override
    protected void measureChildWithMargins(View ch, int ws, int wu, int hs, int hu) {
        if (ch == veil) { super.measureChildWithMargins(ch, ws, wu, hs, hu); return; }
        ch.measure(getChildMeasureSpec(ws, 0, -1), MeasureSpec.makeMeasureSpec(Math.round(MeasureSpec.getSize(hs) * 0.85f), MeasureSpec.AT_MOST));
    }
}
