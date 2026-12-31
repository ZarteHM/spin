package com.spin.player;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Random;

/**
 * Affichage « Étagère » : une ligne = une planche de noyer, bord à bord, et les pochettes posées dessus.
 * La planche et les ombres de contact sont dessinées ici, derrière les cases.
 */
final class ShelfRow extends LinearLayout {
    private static final int VARIANTS = 4;
    /** Les planches, dessinées une fois par largeur. */
    private static final Bitmap[] wood = new Bitmap[VARIANTS];

    private final float d;
    private final Paint under = new Paint(), contact = new Paint();
    private int side, variant;

    ShelfRow(Context c, int cols) {
        super(c);
        d = c.getResources().getDisplayMetrics().density;
        // avec la marge des cases (7 dp) : 16 dp sur les côtés, 14 dp entre les pochettes
        setPadding(dp(9), 0, dp(9), 0);
        under.setShader(new LinearGradient(0, 0, 0, dp(10), 0x66000000, 0, Shader.TileMode.CLAMP));
        contact.setShader(new LinearGradient(0, 0, 0, dp(4), 0x80000000, 0, Shader.TileMode.CLAMP));
        for (int k = 0; k < cols; k++) addView(new Cell(c), new LayoutParams(0, -2, 1));
        setWillNotDraw(false);
    }

    private int dp(float v) { return Math.round(v * d); }

    Cell cell(int k) { return (Cell) getChildAt(k); }

    void setVariant(int v) {
        variant = Math.floorMod(v, VARIANTS);
        invalidate();
    }

    /** Côté des pochettes pour cette largeur : la colonne, 168 dp au plus. */
    void fit(int width) {
        int cols = getChildCount();
        side = Math.max(dp(48), Math.min(dp(168), (width - getPaddingLeft() - getPaddingRight()) / cols - dp(14)));
        for (int k = 0; k < cols; k++) {
            Cell cell = cell(k);
            cell.art.getLayoutParams().width = side;
            cell.art.getLayoutParams().height = side;
            cell.title.getLayoutParams().width = side;
            cell.sub.getLayoutParams().width = side;
        }
    }

    int side() { return side; }

    @Override protected void onMeasure(int w, int h) {
        fit(MeasureSpec.getSize(w));
        for (int k = 0; k < getChildCount(); k++) cell(k).forceLayout();
        super.onMeasure(w, h);
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        prepare(w);
    }

    @Override protected void onDraw(Canvas c) {
        int w = getWidth(), yb = dp(14) + side;
        prepare(w);
        if (wood[variant] == null) return;
        c.drawBitmap(wood[variant], 0, yb - dp(5), null);
        c.save();
        c.translate(0, yb + dp(15));
        c.drawRect(0, 0, w, dp(10), under);
        c.restore();
        // ombre de contact : elle reste en place quand la pochette se soulève
        for (int k = 0; k < getChildCount(); k++) {
            Cell cell = cell(k);
            if (cell.getVisibility() != VISIBLE) continue;
            int x = cell.getLeft() + cell.art.getLeft();
            c.save();
            c.translate(x, yb);
            c.drawRect(0, 0, cell.art.getWidth(), dp(4), contact);
            c.restore();
        }
    }

    /** Ne fait rien tant que la largeur ne change pas (rien n'est alloué pendant le défilement). */
    private void prepare(int w) {
        int h = dp(20);
        if (w <= 0 || wood[0] != null && wood[0].getWidth() == w && wood[0].getHeight() == h) return;
        for (int i = 0; i < VARIANTS; i++) wood[i] = plank(w, h, 71 + i);
    }

    private Bitmap plank(int w, int h, int seed) {
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        int mid = dp(10);
        p.setColor(Style.WOOD_TOP);
        c.drawRect(0, 0, w, mid, p);
        p.setColor(Style.WOOD_FRONT);
        c.drawRect(0, mid, w, h, p);
        // veinage : traits horizontaux légèrement ondulés, de longueurs inégales
        Random r = new Random(seed);
        Path path = new Path();
        p.setStyle(Paint.Style.STROKE);
        int n = 12 + r.nextInt(5);
        for (int i = 0; i < n; i++) {
            float len = w * (0.12f + 0.45f * r.nextFloat());
            float x = r.nextFloat() * w - len / 3, y = d + r.nextFloat() * (h - 2 * d);
            p.setStrokeWidth((0.5f + 0.5f * r.nextFloat()) * d);
            p.setColor(r.nextInt(3) < 2 ? Style.WOOD_DARK : Style.alpha(Style.WOOD_LIGHT, (Style.WOOD_LIGHT >>> 24) / 2));
            path.rewind();
            path.moveTo(x, y);
            float step = len / 4;
            for (int s = 0; s < 4; s++)
                path.quadTo(x + step * (s + 0.5f), y + (r.nextFloat() - 0.5f) * 2.4f * d, x + step * (s + 1), y);
            c.drawPath(path, p);
        }
        p.setStyle(Paint.Style.FILL);
        if (r.nextBoolean()) {   // au plus un nœud
            float x = r.nextFloat() * (w - 14 * d), y = (r.nextBoolean() ? 3.5f : 14) * d;
            p.setColor(Style.WOOD_DARK);
            c.drawOval(x, y, x + 14 * d, y + 3 * d, p);
        }
        // arête éclairée entre le dessus et le chant
        p.setColor(Style.WOOD_LIGHT);
        c.drawRect(0, mid, w, mid + Math.max(1, dp(1)), p);
        return b;
    }

    /** Une case : pochette, album, artiste. La pochette se soulève pendant qu'on touche la case. */
    static final class Cell extends LinearLayout {
        final ImageView art;
        final TextView title, sub;

        Cell(Context c) {
            super(c);
            final float d = c.getResources().getDisplayMetrics().density;
            setOrientation(VERTICAL);
            setGravity(Gravity.CENTER_HORIZONTAL);
            setClipToPadding(false);   // la pochette soulevée entre dans la marge du haut
            setPadding(Math.round(7 * d), Math.round(14 * d), Math.round(7 * d), Math.round(4 * d));
            art = new ImageView(c);
            final float rad = 3 * d;
            art.setBackground(Style.round(Style.SURFACE2, rad));
            art.setOutlineProvider(new ViewOutlineProvider() {
                @Override public void getOutline(View view, Outline o) { o.setRoundRect(0, 0, view.getWidth(), view.getHeight(), rad); }
            });
            art.setClipToOutline(true);
            art.setForeground(new Edge(d));
            addView(art, new LayoutParams(0, 0));
            title = new TextView(c);
            title.setTextSize(13);
            title.setTypeface(Style.medium());
            title.setEllipsize(TextUtils.TruncateAt.END);
            // grande police : deux lignes réservées, pour que les cases d'une planche aient la même hauteur
            if (c.getResources().getConfiguration().fontScale >= 1.3f) title.setLines(2);
            else title.setSingleLine(true);
            LayoutParams tl = new LayoutParams(0, -2);
            tl.topMargin = Math.round(23 * d);
            addView(title, tl);
            sub = new TextView(c);
            sub.setTextSize(12);
            sub.setTypeface(Style.regular());
            sub.setTextColor(Style.TEXT2);
            sub.setSingleLine(true);
            sub.setEllipsize(TextUtils.TruncateAt.END);
            addView(sub, new LayoutParams(0, -2));
        }

        @Override public void setPressed(boolean pressed) {
            boolean was = isPressed();
            super.setPressed(pressed);
            if (pressed == was) return;
            float up = -4 * getResources().getDisplayMetrics().density;
            art.animate().translationY(pressed ? up : 0).setDuration(pressed ? 90 : 160).start();
        }

        /** Case réutilisée : la pochette revient à sa place. */
        void settle() {
            art.animate().cancel();
            art.setTranslationY(0);
            art.setAlpha(1f);
        }
    }

    /** Liseré clair en haut et à gauche : une pochette noire reste détachée du fond. */
    private static final class Edge extends Drawable {
        private final Paint p = new Paint();
        private final float w;

        Edge(float d) {
            w = Math.max(1, Math.round(d));
            p.setColor(0x1FFFFFFF);
        }

        @Override public void draw(Canvas c) {
            android.graphics.Rect b = getBounds();
            c.drawRect(b.left, b.top, b.right, b.top + w, p);
            c.drawRect(b.left, b.top + w, b.left + w, b.bottom, p);
        }
        @Override public void setAlpha(int a) {}
        @Override public void setColorFilter(ColorFilter cf) {}
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
