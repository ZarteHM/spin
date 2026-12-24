package com.spin.player;

import android.content.Context;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewPropertyAnimator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Objects;

/**
 * Infos du morceau, à droite du vinyle (deux écrans, deux-ecrans.md §3) : on les lit, rien ne s'y touche.
 * Les vues ne changent que si un texte change, et en fondu : tout le bloc avec le morceau, sinon la ligne seule.
 */
final class TopInfo extends FrameLayout {
    /** Ce qu'il y a à dire ; title null : rien en lecture. Un autre champ null garde sa place, sauf l'album. */
    static final class Say {
        String state, title, artist, album, quality, source, nextTitle, nextArtist;
        boolean hiRes;
    }

    private static final String OUT = "sortie";

    private final float d;
    private final Column col;
    private final TextView state, title, artist, album, quality, hiRes, source, nextLabel, nextTitle, nextArtist;
    private final LinearLayout qualityRow, next;
    /** Ce qui est demandé ; la fin d'un fondu pose toujours la dernière demande. */
    private Say say = new Say();
    private boolean filled, covered;
    /** Étape de repli (grande police) : 0 normale, 5 la plus serrée. */
    private int step;

    TopInfo(Context c) {
        super(c);
        d = c.getResources().getDisplayMetrics().density;
        col = new Column(c);
        col.setOrientation(LinearLayout.VERTICAL);
        state = line(13, Style.medium(), Style.TEXT2);
        state.setLetterSpacing(0.18f);
        title = line(34, Style.bold(), Style.TEXT);
        artist = line(22, Style.medium(), Style.TEXT);
        album = line(18, Style.regular(), Style.TEXT2);
        quality = line(14, Style.regular(), Style.TEXT2);
        hiRes = line(11, Style.black(), 0xFF101014);
        hiRes.setText("HI-RES");
        hiRes.setLetterSpacing(0.08f);
        hiRes.setPadding(dp(9), dp(3), dp(9), dp(3));
        hiRes.setBackground(Style.round(0xFFE8C46A, dp(8)));
        hiRes.setVisibility(GONE);
        source = line(14, Style.regular(), Style.TEXT2);
        nextLabel = line(13, Style.medium(), Style.TEXT2);
        nextLabel.setText("À suivre");
        nextTitle = line(17, Style.regular(), Style.TEXT);
        nextArtist = line(14, Style.regular(), Style.TEXT2);

        add(col, state, 0);
        add(col, title, 12);
        add(col, artist, 12);
        add(col, album, 4);
        // qualité, puis sa pastille juste après ; si la place manque, c'est le texte qui se coupe
        qualityRow = new LinearLayout(c);
        qualityRow.setGravity(Gravity.CENTER_VERTICAL);
        qualityRow.setMinimumHeight(dp(22));
        qualityRow.addView(quality, new LinearLayout.LayoutParams(-2, -2, 1));
        LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(-2, -2);
        hl.leftMargin = dp(8);
        qualityRow.addView(hiRes, hl);
        LinearLayout.LayoutParams ql = new LinearLayout.LayoutParams(-2, -2);
        ql.topMargin = dp(16);
        col.addView(qualityRow, ql);
        add(col, source, 4);
        next = new LinearLayout(c);
        next.setOrientation(LinearLayout.VERTICAL);
        add(next, nextLabel, 0);
        add(next, nextTitle, 4);
        add(next, nextArtist, 2);
        add(col, next, 32);
        addView(col, new LayoutParams(-1, -2, Gravity.CENTER_VERTICAL));
        // TalkBack : un seul élément, décrit en entier
        col.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
    }

    private int dp(float v) { return Math.round(v * d); }

    private float sp(float v) { return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, getResources().getDisplayMetrics()); }

    private TextView line(float size, android.graphics.Typeface f, int color) {
        TextView t = new TextView(getContext());
        t.setTextSize(size);
        t.setTypeface(f);
        t.setTextColor(color);
        t.setIncludeFontPadding(false);
        t.setMaxLines(1);
        t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }

    private void add(LinearLayout to, View v, int before) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(before);
        to.addView(v, lp);
    }

    /** Nouveau contenu ; à n'appeler que s'il a changé (n n'est plus modifié ensuite). */
    void show(Say n) {
        Say o = say;
        say = n;
        describe();
        if (!filled || !isShown()) { settle(); return; }
        if (col.getTag() == OUT) return;   // le fondu en cours posera ce contenu
        if (!same(o.title, n.title) || !same(o.artist, n.artist) || !same(o.album, n.album)) {
            swap(col, this::applyAll);
            return;
        }
        if (!same(o.state, n.state)) swap(state, this::applyState);
        if (!same(o.quality, n.quality) || o.hiRes != n.hiRes) swap(qualityRow, this::applyQuality);
        if (!same(o.source, n.source)) swap(source, this::applySource);
        if (!same(o.nextTitle, n.nextTitle) || !same(o.nextArtist, n.nextArtist)) swap(next, this::applyNext);
    }

    private static boolean same(String a, String b) { return Objects.equals(a, b); }

    /** S'efface en 100 ms, change, revient en 100 ms, sans bouger. */
    private void swap(View v, Runnable change) {
        if (v.getTag() == OUT) return;
        v.setTag(OUT);
        ViewPropertyAnimator a = v.animate();
        a.cancel();
        a.alpha(0f).setDuration(100).withEndAction(() -> {
            v.setTag(null);
            change.run();
            v.animate().alpha(1f).setDuration(100).start();
        }).start();
    }

    /** Contenu demandé posé tout de suite, animations arrêtées (premier affichage, changement d'écran). */
    void settle() {
        for (View v : new View[]{col, state, qualityRow, source, next}) {
            v.animate().cancel();
            v.setTag(null);
            v.setAlpha(1f);
        }
        applyAll();
        filled = true;
    }

    /** Le champ du haut est ouvert : pas deux textes l'un sur l'autre. */
    void setCovered(boolean on) {
        if (on == covered) return;
        covered = on;
        animate().cancel();
        animate().alpha(on ? 0f : 1f).setDuration(150).start();
    }

    /** Montrées tout de suite, sans fondu (changement d'écran). */
    void uncover() {
        covered = false;
        animate().cancel();
        setAlpha(1f);
    }

    private void applyAll() {
        boolean on = say.title != null;
        put(title, on ? say.title : "Rien en lecture");
        put(artist, say.artist);
        put(album, say.album);
        applyState();
        applyQuality();
        applySource();
        applyNext();
        // d'autres lignes seules pouvaient être en fondu : elles ont maintenant leur contenu
        col.dirty = true;
        col.requestLayout();
    }

    private void applyState() { put(state, say.state); shown(); }

    private void applyQuality() {
        put(quality, say.quality);
        vis(hiRes, say.hiRes ? VISIBLE : GONE);
        shown();
    }

    private void applySource() { put(source, say.source); shown(); }

    private void applyNext() { put(nextTitle, say.nextTitle); put(nextArtist, say.nextArtist); shown(); }

    private static void put(TextView t, String s) {
        if (s == null) s = "";
        if (!s.contentEquals(t.getText())) t.setText(s);
    }

    /** Lignes affichées : une ligne vide garde sa place, une ligne repliée ou sans morceau n'en prend pas. */
    private void shown() {
        boolean on = say.title != null;
        vis(state, !on ? GONE : say.state != null ? VISIBLE : INVISIBLE);
        vis(artist, on ? VISIBLE : GONE);
        vis(album, on && say.album != null ? VISIBLE : GONE);
        vis(qualityRow, !on || step >= 4 ? GONE : say.quality != null ? VISIBLE : INVISIBLE);
        vis(source, !on || step >= 4 ? GONE : VISIBLE);
        vis(next, !on || step >= 5 ? GONE : say.nextTitle != null ? VISIBLE : INVISIBLE);
        vis(nextArtist, step >= 3 ? GONE : say.nextArtist != null ? VISIBLE : INVISIBLE);
    }

    private static void vis(View v, int s) { if (v.getVisibility() != s) v.setVisibility(s); }

    private void describe() {
        StringBuilder b = new StringBuilder();
        Say s = say;
        if (s.title == null) b.append("Rien en lecture");
        for (String x : new String[]{s.state, s.title, s.artist, s.album, s.quality, s.hiRes ? "haute résolution" : null, s.source})
            if (x != null) b.append(b.length() > 0 ? ". " : "").append(x);
        if (s.nextTitle != null) b.append(". À suivre : ").append(s.nextTitle);
        if (s.nextTitle != null && s.nextArtist != null) b.append(", ").append(s.nextArtist);
        setContentDescription(b);
    }

    /** Colonne centrée : part des tailles normales et replie jusqu'à tenir, seulement quand le contenu ou la place change. */
    private final class Column extends LinearLayout {
        boolean dirty = true;
        private int lastW = -1, lastMax = -1;

        Column(Context c) { super(c); }

        /** Les lignes ne se recouvrent pas : le fondu se passe d'une image intermédiaire. */
        @Override public boolean hasOverlappingRendering() { return false; }

        @Override protected void onMeasure(int ws, int hs) {
            int w = MeasureSpec.getSize(ws), max = Math.min(dp(428), MeasureSpec.getSize(hs) - dp(40));
            if (dirty || w != lastW || max != lastMax) {
                dirty = false;
                lastW = w;
                lastMax = max;
                for (int k = 0; k <= 5; k++) {
                    fold(k, w);
                    super.onMeasure(ws, MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
                    if (getMeasuredHeight() <= max) break;
                }
            }
            super.onMeasure(ws, hs);
        }

        private void fold(int k, int w) {
            step = k;
            shown();
            album.setMaxLines(k >= 2 ? 1 : 2);
            // titre : 34 sp, puis 28 s'il ne tient pas dans ses lignes ; à grande police, 48 dp au plus
            int lines = k >= 1 ? 2 : 3;
            float cap = k >= 1 ? 48 * d : Float.MAX_VALUE;
            title.setMaxLines(Integer.MAX_VALUE);
            title.setTextSize(TypedValue.COMPLEX_UNIT_PX, Math.min(cap, sp(34)));
            title.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
            if (title.getLineCount() > lines) title.setTextSize(TypedValue.COMPLEX_UNIT_PX, Math.min(cap, sp(28)));
            title.setMaxLines(lines);
        }
    }
}
