package com.spin.player;

import android.app.AlertDialog;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * Menu qui monte du bas de l'écran : un en-tête (pochette, titre) puis des actions avec icônes.
 * Sheet.live() : feuille d'aperçu sans voile, avec une rangée de vignettes, qui reste ouverte.
 * Avec deux écrans, les mêmes feuilles sont posées dans la fenêtre du bas (SheetLayer) au lieu d'un Dialog.
 */
final class Sheet {
    static final class Item {
        final int icon;
        final String title, sub;
        final Runnable run;
        int swatch;
        /** Couleur du texte et de l'icône (0 : TEXT) ; Style.DANGER pour les actions qui détruisent. */
        int color;
        boolean checked;
        Item(int icon, String title, String sub, Runnable run) { this.icon = icon; this.title = title; this.sub = sub; this.run = run; }
    }

    /** L'activité : dit où se posent les feuilles. */
    interface Stage {
        /** Couche des feuilles de l'écran du bas, ou null avec un seul écran. */
        SheetLayer sheets();
        /** Dernier dialogue ouvert avec un seul écran : fermé si l'écran du bas arrive. */
        void opened(Dialog d);
    }

    private static SheetLayer low(Context c) { return c instanceof Stage ? ((Stage) c).sheets() : null; }
    static void opened(Context c, Dialog d) { if (c instanceof Stage) ((Stage) c).opened(d); }

    /**
     * Confirmation ou message : le dialogue habituel avec un seul écran, une feuille en bas avec deux.
     * no nul : un simple message à fermer ; danger : l'action détruit.
     */
    static void confirm(Context c, String title, String message, int icon, String yes, boolean danger, Runnable run, String no) {
        if (low(c) == null) {
            AlertDialog.Builder b = new AlertDialog.Builder(c).setTitle(title).setMessage(message)
                    .setPositiveButton(yes, run == null ? null : (dl, w) -> run.run());
            if (no != null) b.setNegativeButton(no, null);
            opened(c, b.show());
            return;
        }
        Sheet sh = new Sheet(c).title(title, null);
        sh.message = message;
        if (danger) sh.danger(icon, yes, null, run); else sh.add(icon, yes, run);
        if (no != null) sh.add(R.drawable.ic_close, no, null);
        sh.show();
    }

    private final Context c;
    private final float d;
    private final List<Item> items = new ArrayList<>();
    private String title, subtitle, message;
    private android.graphics.Bitmap art;

    Sheet(Context c) {
        this.c = c;
        d = c.getResources().getDisplayMetrics().density;
    }

    Sheet title(String t, String sub) { title = t; subtitle = sub; return this; }
    Sheet art(android.graphics.Bitmap b) { art = b; return this; }
    Sheet add(int icon, String t, Runnable r) { items.add(new Item(icon, t, null, r)); return this; }
    Sheet add(int icon, String t, String sub, Runnable r) { items.add(new Item(icon, t, sub, r)); return this; }
    Sheet addIf(boolean show, int icon, String t, String sub, Runnable r) { return show ? add(icon, t, sub, r) : this; }
    /** Action qui détruit : texte et icône en Style.DANGER. */
    Sheet danger(int icon, String t, String sub, Runnable r) {
        Item it = new Item(icon, t, sub, r);
        it.color = Style.DANGER;
        items.add(it);
        return this;
    }
    Sheet swatch(int color, String t, boolean checked, Runnable r) {
        Item it = new Item(0, t, null, r);
        it.swatch = color;
        it.checked = checked;
        items.add(it);
        return this;
    }

    /** Choix parmi plusieurs : icône, titre et sous-titre ; le choix en cours est à l'accent. */
    Sheet choice(int icon, String t, String sub, boolean checked, Runnable r) {
        Item it = new Item(icon, t, sub, r);
        it.checked = checked;
        items.add(it);
        return this;
    }

    private int dp(float v) { return Math.round(v * d); }

    void show() {
        SheetLayer low = low(c);
        Runnable[] shut = new Runnable[1];   // ferme la feuille, où qu'elle soit
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Style.SURFACE);
        float r = dp(28);
        bg.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        box.setBackground(bg);
        box.setPadding(dp(8), dp(10), dp(8), dp(16));

        View handle = new View(c);
        handle.setBackground(Style.round(Style.HANDLE, dp(2)));
        LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(dp(36), dp(4));
        hl.gravity = Gravity.CENTER_HORIZONTAL;
        hl.bottomMargin = dp(8);
        box.addView(handle, hl);

        if (title != null) {
            LinearLayout head = new LinearLayout(c);
            head.setGravity(Gravity.CENTER_VERTICAL);
            head.setPadding(dp(16), dp(8), dp(16), dp(12));
            if (art != null) {
                ImageView iv = new ImageView(c);
                iv.setImageBitmap(art);
                iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                iv.setClipToOutline(true);
                iv.setBackground(Style.round(Style.SURFACE2, dp(10)));
                LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(dp(52), dp(52));
                al.rightMargin = dp(14);
                head.addView(iv, al);
            }
            LinearLayout tx = new LinearLayout(c);
            tx.setOrientation(LinearLayout.VERTICAL);
            TextView t = new TextView(c);
            t.setText(title);
            t.setTextSize(art != null ? 17 : 20);
            t.setTypeface(Style.bold());
            t.setTextColor(Style.TEXT);
            t.setMaxLines(2);
            t.setEllipsize(TextUtils.TruncateAt.END);
            tx.addView(t);
            if (subtitle != null && !subtitle.isEmpty()) {
                TextView s = new TextView(c);
                s.setText(subtitle);
                s.setTextSize(14);
                s.setTextColor(Style.TEXT2);
                // sans pochette (confirmations), la phrase peut tenir sur plusieurs lignes
                s.setMaxLines(art != null ? 1 : low != null ? 12 : 4);
                s.setEllipsize(TextUtils.TruncateAt.END);
                tx.addView(s);
            }
            head.addView(tx, new LinearLayout.LayoutParams(0, -2, 1));
            box.addView(head);
            View line = new View(c);
            line.setBackgroundColor(Style.LINE);
            LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(-1, Math.max(1, dp(1)));
            ll.setMargins(dp(16), 0, dp(16), dp(6));
            box.addView(line, ll);
        }

        if (message != null) {
            // le message entier ; long (notes de mise à jour), il défile et les boutons restent visibles
            TextView m = new TextView(c);
            m.setText(message);
            m.setTextSize(14);
            m.setLineSpacing(0, 1.15f);
            m.setTextColor(Style.TEXT2);
            m.setPadding(dp(16), dp(6), dp(16), dp(10));
            ScrollView ms = new ScrollView(c);
            ms.setOverScrollMode(View.OVER_SCROLL_NEVER);
            ms.addView(m);
            box.addView(ms, new LinearLayout.LayoutParams(-1, -2, 1));
        }

        LinearLayout list = new LinearLayout(c);
        list.setOrientation(LinearLayout.VERTICAL);
        for (Item it : items) {
            LinearLayout row = new LinearLayout(c);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(16), dp(6), dp(16), dp(6));
            row.setMinimumHeight(dp(56));
            row.setBackground(Style.ripple(null, dp(14)));
            View lead;
            if (it.icon != 0) {
                ImageView iv = new ImageView(c);
                Drawable ic = c.getDrawable(it.icon).mutate();
                ic.setTint(it.color != 0 ? it.color : Style.TEXT);
                iv.setImageDrawable(ic);
                lead = iv;
            } else {
                View sw = new View(c);
                GradientDrawable g = new GradientDrawable();
                g.setShape(GradientDrawable.OVAL);
                if (it.swatch != 0) g.setColor(it.swatch);
                else g.setColors(Style.RAINBOW);
                if (it.checked) g.setStroke(dp(2), Style.TEXT);
                sw.setBackground(g);
                lead = sw;
            }
            LinearLayout.LayoutParams il = new LinearLayout.LayoutParams(dp(24), dp(24));
            il.rightMargin = dp(18);
            row.addView(lead, il);
            LinearLayout tx = new LinearLayout(c);
            tx.setOrientation(LinearLayout.VERTICAL);
            TextView t = new TextView(c);
            t.setText(it.title);
            t.setTextSize(16);
            t.setTextColor(it.checked ? Style.accentInk : it.color != 0 ? it.color : Style.TEXT);
            t.setTypeface(it.checked ? Style.medium() : Style.regular());
            tx.addView(t);
            if (it.sub != null) {
                TextView s = new TextView(c);
                s.setText(it.sub);
                s.setTextSize(13);
                s.setTextColor(Style.TEXT2);
                tx.addView(s);
            }
            row.addView(tx, new LinearLayout.LayoutParams(0, -2, 1));
            row.setOnClickListener(v -> {
                shut[0].run();
                if (it.run != null) it.run.run();
            });
            list.addView(row, new LinearLayout.LayoutParams(-1, -2));
        }
        ScrollView sv = new ScrollView(c);
        sv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        sv.addView(list);
        box.addView(sv, new LinearLayout.LayoutParams(-1, -2));

        if (low != null) { shut[0] = low.show(box); return; }
        Dialog dlg = new Dialog(c);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        shut[0] = dlg::dismiss;
        dlg.setContentView(box);
        Window w = dlg.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(0));
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setGravity(Gravity.BOTTOM);
            w.setDimAmount(0.6f);
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            w.setWindowAnimations(android.R.style.Animation_InputMethod);
            w.setNavigationBarColor(Style.SURFACE);
        }
        dlg.show();
        opened(c, dlg);
    }

    // ---------- feuille d'aperçu ----------

    /** Vignette d'une feuille d'aperçu : un rond (couleur, ou fond et icône) et un nom. */
    static final class Tile {
        final int color, icon, iconDp;
        final String name;
        final Runnable run;
        /** color 0 sans icône : le dégradé de Style.RAINBOW. */
        Tile(int color, int icon, int iconDp, String name, Runnable run) {
            this.color = color; this.icon = icon; this.iconDp = iconDp; this.name = name; this.run = run;
        }
    }

    /** Les vignettes selon la portée (0, ou 1 = « Cet album seulement »), et celle qui est choisie. */
    interface Tiles {
        Tile[] list(int scope);
        int chosen(int scope);
    }

    /** Feuille d'aperçu (Vinyle, Fond, Couleur d'accent) : sans voile, elle reste ouverte pendant les essais. */
    static Live live(Context c, String title) { return new Live(c, title); }

    static final class Live {
        private final Context c;
        private final float d;
        private final String title;
        private String segA, segB;
        private int scope;
        private Tiles tiles;
        private HorizontalScrollView hs;
        private RingRow row;
        private TextView[] segs;
        private TextView[] names = new TextView[0];

        private Live(Context c, String title) {
            this.c = c;
            this.title = title;
            d = c.getResources().getDisplayMetrics().density;
        }

        private int dp(float v) { return Math.round(v * d); }

        /** Sélecteur à deux segments (le second choisi si second). */
        Live scope(String a, String b, boolean second) { segA = a; segB = b; scope = second ? 1 : 0; return this; }
        /** Portée fixe, sans sélecteur. */
        Live at(int s) { segA = null; scope = s; return this; }
        Live tiles(Tiles t) { tiles = t; return this; }

        void show() {
            Runnable[] shut = new Runnable[1];
            DragBox box = new DragBox(c, () -> shut[0].run());
            box.setOrientation(LinearLayout.VERTICAL);
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(Style.SURFACE);
            float r = dp(28);
            bg.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
            box.setBackground(bg);
            box.setPadding(dp(16), dp(10), dp(16), dp(16));

            View handle = new View(c);
            handle.setBackground(Style.round(Style.HANDLE, dp(2)));
            LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(dp(36), dp(4));
            hl.gravity = Gravity.CENTER_HORIZONTAL;
            hl.bottomMargin = dp(8);
            box.addView(handle, hl);

            // en-tête : titre à gauche, OK à droite
            LinearLayout head = new LinearLayout(c);
            head.setGravity(Gravity.CENTER_VERTICAL);
            head.setMinimumHeight(dp(56));
            TextView t = new TextView(c);
            t.setText(title);
            t.setTextSize(18);
            t.setTypeface(Style.bold());
            t.setTextColor(Style.TEXT);
            t.setSingleLine(true);
            t.setEllipsize(TextUtils.TruncateAt.END);
            head.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
            TextView ok = new TextView(c);
            ok.setText("OK");
            ok.setTextSize(15);
            ok.setTypeface(Style.medium());
            ok.setTextColor(Style.accentInk);
            ok.setGravity(Gravity.CENTER);
            ok.setBackground(Style.ripple(null, dp(12)));
            ok.setOnClickListener(v -> shut[0].run());
            head.addView(ok, new LinearLayout.LayoutParams(dp(64), dp(48)));
            box.addView(head, new LinearLayout.LayoutParams(-1, -2));

            // portée : tous les albums | cet album seulement
            if (segA != null) {
                LinearLayout seg = new LinearLayout(c);
                seg.setBackground(new android.graphics.drawable.InsetDrawable(
                        Style.round(Style.SURFACE2, dp(20)), 0, dp(4), 0, dp(4)));
                segs = new TextView[2];
                for (int i = 0; i < 2; i++) {
                    final int which = i;
                    TextView s = new TextView(c);
                    s.setText(i == 0 ? segA : segB);
                    s.setTextSize(14);
                    s.setTypeface(Style.medium());
                    s.setGravity(Gravity.CENTER);
                    s.setSingleLine(true);
                    s.setEllipsize(TextUtils.TruncateAt.END);
                    s.setMinHeight(dp(48));   // dessin de 40 dp dans une vue de 48 dp
                    s.setOnClickListener(v -> {
                        if (scope == which) return;
                        v.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP);
                        scope = which;
                        paintSegments();
                        fillRow();
                    });
                    seg.addView(s, new LinearLayout.LayoutParams(0, -2, 1));
                    segs[i] = s;
                }
                paintSegments();
                box.addView(seg, new LinearLayout.LayoutParams(-1, -2));
            }

            // rangée de vignettes
            hs = new HorizontalScrollView(c);
            hs.setHorizontalScrollBarEnabled(false);
            hs.setOverScrollMode(View.OVER_SCROLL_NEVER);
            hs.setHorizontalFadingEdgeEnabled(true);
            hs.setFadingEdgeLength(dp(32));
            row = new RingRow(c, d);
            hs.addView(row, new ViewGroup.LayoutParams(-2, -2));
            hs.setMinimumHeight(dp(112));
            box.addView(hs, new LinearLayout.LayoutParams(-1, -2));
            fillRow();

            SheetLayer low = low(c);
            if (low != null) { shut[0] = low.show(box); return; }
            Dialog dlg = new Dialog(c);
            dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
            shut[0] = dlg::dismiss;
            dlg.setContentView(box);
            dlg.setCanceledOnTouchOutside(true);
            Window w = dlg.getWindow();
            if (w != null) {
                w.setBackgroundDrawable(new ColorDrawable(0));
                w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                w.setGravity(Gravity.BOTTOM);
                // sans voile : on voit le disque changer au-dessus
                w.setDimAmount(0f);
                w.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
                w.setWindowAnimations(android.R.style.Animation_InputMethod);
                w.setNavigationBarColor(Style.SURFACE);
            }
            dlg.show();
            opened(c, dlg);
        }

        private void paintSegments() {
            for (int i = 0; i < 2; i++) {
                boolean on = i == scope;
                segs[i].setTextColor(on ? Style.TEXT : Style.TEXT2);
                segs[i].setBackground(on ? new android.graphics.drawable.InsetDrawable(
                        Style.ripple(Style.round(Style.SURFACE3, dp(20)), dp(20)), 0, dp(4), 0, dp(4))
                        : new android.graphics.drawable.InsetDrawable(Style.ripple(null, dp(20)), 0, dp(4), 0, dp(4)));
            }
        }

        /** (Re)construit la rangée pour la portée choisie, la vignette choisie amenée au centre. */
        private void fillRow() {
            row.removeAllViews();
            Tile[] list = tiles.list(scope);
            int chosen = tiles.chosen(scope);
            names = new TextView[list.length];
            for (int i = 0; i < list.length; i++) {
                final int idx = i;
                Tile tl = list[i];
                LinearLayout tile = new LinearLayout(c);
                tile.setOrientation(LinearLayout.VERTICAL);
                tile.setGravity(Gravity.CENTER_HORIZONTAL);
                tile.setPadding(dp(4), dp(12), dp(4), dp(8));
                tile.setMinimumHeight(dp(112));
                tile.setBackground(Style.rippleOval());
                tile.setContentDescription(tl.name);

                android.widget.FrameLayout dot = new android.widget.FrameLayout(c);
                GradientDrawable g = new GradientDrawable();
                g.setShape(GradientDrawable.OVAL);
                if (tl.color != 0) g.setColor(tl.color);
                else if (tl.icon == 0) g.setColors(Style.RAINBOW);
                dot.setBackground(g);
                if (tl.icon != 0) {
                    ImageView iv = new ImageView(c);
                    Drawable ic = c.getDrawable(tl.icon).mutate();
                    ic.setTint(Style.TEXT);
                    iv.setImageDrawable(ic);
                    dot.addView(iv, new android.widget.FrameLayout.LayoutParams(dp(tl.iconDp), dp(tl.iconDp), Gravity.CENTER));
                }
                tile.addView(dot, new LinearLayout.LayoutParams(dp(48), dp(48)));

                TextView n = new TextView(c);
                n.setText(tl.name);
                n.setTextSize(12);
                n.setGravity(Gravity.CENTER_HORIZONTAL);
                n.setMaxLines(2);
                n.setEllipsize(TextUtils.TruncateAt.END);
                LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(-1, -2);
                nl.topMargin = dp(6);
                tile.addView(n, nl);
                names[i] = n;

                tile.setOnClickListener(v -> {
                    v.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP);
                    if (tl.run != null) tl.run.run();
                    choose(tiles.chosen(scope));
                });
                row.addView(tile, new LinearLayout.LayoutParams(dp(76), -2));
            }
            row.jump(chosen);
            paintNames(chosen);
            hs.post(() -> {
                View ch = row.getChildAt(Math.max(0, Math.min(row.getChildCount() - 1, chosen)));
                if (ch != null) hs.scrollTo(ch.getLeft() + ch.getWidth() / 2 - hs.getWidth() / 2, 0);
            });
        }

        private void choose(int i) {
            row.slideTo(i);
            paintNames(i);
        }

        private void paintNames(int chosen) {
            for (int i = 0; i < names.length; i++) {
                boolean on = i == chosen;
                names[i].setTextColor(on ? Style.TEXT : Style.TEXT2);
                names[i].setTypeface(on ? Style.medium() : Style.regular());
            }
        }
    }

    /** Rangée de vignettes : dessine l'anneau de la vignette choisie, qui glisse en 160 ms. */
    private static final class RingRow extends LinearLayout {
        private final float d;
        private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int from = -1, to = -1;
        private float k = 1f;
        private android.animation.ValueAnimator anim;

        RingRow(Context c, float d) {
            super(c);
            this.d = d;
            setWillNotDraw(false);
            ring.setStyle(Paint.Style.STROKE);
            ring.setStrokeWidth(2 * d);
            ring.setColor(Style.TEXT);
        }

        void jump(int i) {
            if (anim != null) anim.cancel();
            from = to = i;
            k = 1f;
            invalidate();
        }

        void slideTo(int i) {
            if (i == to) return;
            if (anim != null) anim.cancel();
            from = to;
            to = i;
            k = 0f;
            anim = android.animation.ValueAnimator.ofFloat(0f, 1f);
            anim.setDuration(160);
            anim.setInterpolator(new android.view.animation.DecelerateInterpolator());
            anim.addUpdateListener(a -> { k = (float) a.getAnimatedValue(); invalidate(); });
            anim.start();
        }

        /** Centre horizontal du rond de la vignette i, ou -1. */
        private float centerOf(int i) {
            View v = i >= 0 && i < getChildCount() ? getChildAt(i) : null;
            return v == null ? -1 : v.getLeft() + v.getWidth() / 2f;
        }

        @Override protected void dispatchDraw(Canvas c) {
            super.dispatchDraw(c);
            float x1 = centerOf(to);
            if (x1 < 0) return;
            float x0 = centerOf(from);
            float x = x0 < 0 ? x1 : x0 + (x1 - x0) * k;
            View v = getChildAt(to);
            float cy = v.getTop() + v.getPaddingTop() + 24 * d;
            // anneau de 2 dp, à 3 dp du rond de 48 dp
            c.drawCircle(x, cy, 28 * d, ring);
        }
    }

    /** Feuille qu'on referme en la glissant vers le bas de plus de 64 dp. */
    private static final class DragBox extends LinearLayout {
        private final Runnable shut;
        private final int slop;
        private float x0, y0;
        private boolean dragging;

        DragBox(Context c, Runnable shut) {
            super(c);
            this.shut = shut;
            slop = android.view.ViewConfiguration.get(c).getScaledTouchSlop();
        }

        @Override public boolean onInterceptTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: x0 = e.getRawX(); y0 = e.getRawY(); dragging = false; return false;
                case MotionEvent.ACTION_MOVE: {
                    float dy = e.getRawY() - y0, dx = Math.abs(e.getRawX() - x0);
                    if (dy > slop && dy > dx) { dragging = true; return true; }
                    return false;
                }
            }
            return false;
        }

        @SuppressWarnings("ClickableViewAccessibility")
        @Override public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: x0 = e.getRawX(); y0 = e.getRawY(); dragging = false; return true;
                case MotionEvent.ACTION_MOVE: {
                    float dy = e.getRawY() - y0;
                    if (!dragging && dy > slop && dy > Math.abs(e.getRawX() - x0)) dragging = true;
                    if (dragging) setTranslationY(Math.max(0, dy));
                    return true;
                }
                case MotionEvent.ACTION_UP:
                    if (dragging && e.getRawY() - y0 > 64 * getResources().getDisplayMetrics().density) { shut.run(); return true; }
                    // fall through
                case MotionEvent.ACTION_CANCEL:
                    dragging = false;
                    if (getTranslationY() != 0) animate().translationY(0).setDuration(180).start();
                    return true;
            }
            return true;
        }
    }
}
