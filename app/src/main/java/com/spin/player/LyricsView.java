package com.spin.player;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.text.Layout;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.style.MetricAffectingSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewTreeObserver;
import android.view.accessibility.AccessibilityManager;
import android.view.animation.DecelerateInterpolator;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.function.LongConsumer;

/**
 * Paroles qui avancent avec la musique (paroles.md §3 et §4). Une ligne = un texte : on la touche pour s'y placer,
 * on glisse pour lire ailleurs. Rien n'est redessiné tant que la ligne active ne change pas.
 */
final class LyricsView extends ScrollView {
    /** Lignes créées par image : l'arrivée des paroles ne fait pas sauter le disque. */
    private static final int BATCH = 12;
    private static final long BACK_AFTER = 4000;

    private final float d;
    private final LinearLayout col;
    private final LongConsumer onSeek;
    private final AccessibilityManager am;
    private Lyrics lyrics;
    private Runnable onReady;
    private int built;
    private float size = 22;
    /** Ligne active ; -2 : à placer sans animation. */
    private int active = -2;
    /** L'utilisateur a fait défiler ; il l'a déjà fait pour ces paroles. */
    private boolean free, moved;
    private boolean touching, own;
    private long lastTouch;

    private final ValueAnimator glide = ValueAnimator.ofFloat(0f, 1f);
    private int glideFrom, glideTo;
    private final ValueAnimator tint = ValueAnimator.ofFloat(0f, 1f);
    private TextView tintIn, tintOut;

    /** onSeek : temps (ms) de la ligne touchée. */
    LyricsView(Context c, LongConsumer onSeek) {
        super(c);
        this.onSeek = onSeek;
        d = c.getResources().getDisplayMetrics().density;
        am = (AccessibilityManager) c.getSystemService(Context.ACCESSIBILITY_SERVICE);
        setVerticalScrollBarEnabled(false);
        setOverScrollMode(OVER_SCROLL_NEVER);
        setVerticalFadingEdgeEnabled(true);
        setFadingEdgeLength(dp(48));
        setDefaultFocusHighlightEnabled(false);   // Android poserait un voile gris sur toutes les paroles
        col = new Rows(c);
        col.setOrientation(LinearLayout.VERTICAL);
        addView(col, new LayoutParams(-1, -2));
        glide.setInterpolator(new DecelerateInterpolator(1.6f));
        glide.addUpdateListener(a -> to(Math.round(glideFrom + (glideTo - glideFrom) * a.getAnimatedFraction())));
        tint.setDuration(150);
        tint.addUpdateListener(a -> {
            float f = a.getAnimatedFraction();
            if (tintIn != null) tintIn.setTextColor(Style.mix(Style.TEXT3, Style.TEXT, f));
            if (tintOut != null) tintOut.setTextColor(Style.mix(Style.TEXT, Style.TEXT3, f));
        });
    }

    private int dp(float v) { return Math.round(v * d); }

    // ---------- croix directionnelle (deux écrans, manette) ----------
    /** Dernière touche de direction ; le repère s'efface seul quand on ne s'en sert plus. */
    private long keyAt = -BACK_AFTER;
    /** Touche qui n'a servi qu'à montrer le repère. */
    private int eaten;
    private final ViewTreeObserver.OnTouchModeChangeListener touchMode = touch -> {
        if (touch) hideMark(); else keyed();   // la première touche n'arrive pas jusqu'ici : Android la garde
    };

    /** Marge à gauche du texte, où se dessine le repère. */
    int gutter() { return dp(12); }

    private boolean marked() { return SystemClock.uptimeMillis() - keyAt < BACK_AFTER; }

    private void keyed() {
        keyAt = lastTouch = SystemClock.uptimeMillis();
        glide.cancel();
        col.invalidate();
        col.removeCallbacks(unmark);
        col.postDelayed(unmark, BACK_AFTER);
    }

    private void hideMark() {
        keyAt = -BACK_AFTER;
        col.invalidate();
    }

    private final Runnable unmark = this::hideMark;

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        getViewTreeObserver().addOnTouchModeChangeListener(touchMode);
    }

    @Override protected void onDetachedFromWindow() {
        getViewTreeObserver().removeOnTouchModeChangeListener(touchMode);
        super.onDetachedFromWindow();
    }

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        int k = e.getKeyCode();
        boolean ok = k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER;
        if (!ok && k != KeyEvent.KEYCODE_DPAD_UP && k != KeyEvent.KEYCODE_DPAD_DOWN) return super.dispatchKeyEvent(e);
        if (e.getAction() == KeyEvent.ACTION_UP) {
            if (k != eaten) return super.dispatchKeyEvent(e);
            eaten = 0;
            return true;
        }
        View row = col.getFocusedChild();
        boolean shown = marked();
        keyed();
        if (row == null || shown) return k == eaten || super.dispatchKeyEvent(e);
        // repère effacé : cette touche le remet sur la ligne en cours, la suivante agit
        if (!free && active >= 0) col.getChildAt(active).requestFocus();
        eaten = k;
        return true;
    }

    /** Les lignes, et un trait fin dans la marge à côté de celle que vise la croix : le texte garde son contraste. */
    private final class Rows extends LinearLayout {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Rows(Context c) { super(c); p.setColor(Style.TEXT2); }

        @Override protected void dispatchDraw(Canvas c) {
            super.dispatchDraw(c);
            View v = getFocusedChild();
            if (v != null && marked()) c.drawRoundRect(0, v.getTop() + 9 * d, 3 * d, v.getBottom() - 9 * d, 1.5f * d, 1.5f * d, p);
        }
    }

    /** Taille en pixels : suit la police du téléphone, 36 dp au plus pour la ligne principale (les autres en proportion). */
    private float px(float sp) {
        float v = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, getResources().getDisplayMetrics());
        return Math.min(v, 36 * d * sp / size);
    }

    /** Taille du texte (sp), selon l'écran ; prise en compte aux prochaines paroles. */
    void setTextSize(float sp) { size = sp; }

    Lyrics lyrics() { return lyrics; }

    /** L'utilisateur a déjà fait défiler ces paroles. */
    boolean moved() { return moved; }

    /** Nouvelles paroles ; ready est appelé quand toutes les lignes sont là. */
    void set(Lyrics l, Runnable ready) {
        clear();
        lyrics = l;
        onReady = ready;
        build.run();
    }

    void clear() {
        removeCallbacks(build);
        glide.cancel();
        tint.cancel();
        tintIn = tintOut = null;
        col.removeAllViews();
        lyrics = null;
        onReady = null;
        built = 0;
        active = -2;
        free = moved = touching = false;
        fling(0);
        to(0);
    }

    private final Runnable build = new Runnable() {
        @Override public void run() {
            if (lyrics == null) return;
            int n = lyrics.lines.size();
            for (int k = 0; k < BATCH && built < n; k++) col.addView(row(lyrics.lines.get(built++)), new LinearLayout.LayoutParams(-1, -2));
            if (built < n) { postOnAnimation(this); return; }
            TextView s = text(px(13), Style.regular(), Style.TEXT2);
            s.setText((lyrics.synced ? "Paroles : " : "Texte non synchronisé · Paroles : ") + lyrics.source);
            s.setPadding(0, dp(18), 0, dp(9));
            col.addView(s, new LinearLayout.LayoutParams(-1, -2));
            Runnable r = onReady;
            onReady = null;
            if (r != null) r.run();
        }
    };

    private TextView text(float px, Typeface f, int color) {
        TextView t = new TextView(getContext());
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, px);
        t.setTypeface(f);
        t.setTextColor(color);
        t.setIncludeFontPadding(false);
        t.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        t.setBreakStrategy(Layout.BREAK_STRATEGY_SIMPLE);
        t.setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE);
        return t;
    }

    private View row(Lyrics.Line l) {
        if (!lyrics.synced) {
            TextView t = text(px(20), Style.regular(), Style.TEXT);
            t.setText(l.text);
            // une ligne vide sépare deux couplets
            t.setPadding(0, dp(l.text.isEmpty() ? 0 : 9), 0, dp(l.text.isEmpty() ? 0 : 9));
            if (l.text.isEmpty()) t.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            return t;
        }
        TextView t = text(px(size), Style.bold(), Style.TEXT3);
        if (l.head < l.text.length()) {   // traduction, sous la ligne
            SpannableString s = new SpannableString(l.text);
            s.setSpan(new Small(px(17)), l.head, l.text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            t.setText(s);
        } else t.setText(l.text);
        if (l.dots) t.setContentDescription("Passage instrumental");
        // 18 dp entre deux lignes, partagés : toute la hauteur se touche, sur 48 dp au moins
        t.setPadding(0, dp(9), 0, dp(9));
        t.setMinHeight(dp(48));
        t.setDefaultFocusHighlightEnabled(false);
        t.setOnFocusChangeListener((v, on) -> col.invalidate());
        t.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            free = false;   // on suit de nouveau, à partir d'ici
            onSeek.accept(l.ms);
        });
        return t;
    }

    /** Lignes de traduction : police normale, plus petite. */
    private static final class Small extends MetricAffectingSpan {
        private final float px;
        Small(float px) { this.px = px; }
        @Override public void updateMeasureState(TextPaint p) { p.setTypeface(Style.regular()); p.setTextSize(px); }
        @Override public void updateDrawState(TextPaint p) { updateMeasureState(p); }
    }

    // ---------- suivre la musique ----------
    /** ms : position lue ; live : la musique joue ; scrub : un doigt tient le disque ou l'onde. Appelé à chaque tour. */
    void update(double ms, boolean live, boolean scrub) {
        if (lyrics == null || !lyrics.synced || onReady != null || built < lyrics.lines.size() || !col.isLaidOut() || isLayoutRequested()) return;
        boolean first = active == -2;
        int a = lyrics.at(ms);
        boolean change = a != active;
        if (change) {
            paint(a, first);
            active = a;
        }
        if (touching) return;
        if (free) {
            // en pause, on reste là ; TalkBack : pas de retour automatique
            if (!(live || scrub) || SystemClock.uptimeMillis() - lastTouch < BACK_AFTER || am.isTouchExplorationEnabled()) return;
            free = false;
            change = true;
        }
        int y = target(a);
        if (first) { glide.cancel(); to(y); return; }
        if (change || !glide.isRunning() && y != getScrollY()) {
            if (glide.isRunning() && y == glideTo) return;
            glide.cancel();
            glideFrom = getScrollY();
            glideTo = y;
            if (glideFrom == y) return;
            if (!ValueAnimator.areAnimatorsEnabled()) { to(y); return; }
            glide.setDuration(scrub ? 120 : 300);
            glide.start();
        }
    }

    private void paint(int a, boolean now) {
        tint.end();   // une couleur en route va à son terme : deux lignes au plus changent ensemble
        tintOut = active >= 0 ? (TextView) col.getChildAt(active) : null;
        tintIn = a >= 0 ? (TextView) col.getChildAt(a) : null;
        if (now || !ValueAnimator.areAnimatorsEnabled()) {
            if (tintIn != null) tintIn.setTextColor(Style.TEXT);
            if (tintOut != null) tintOut.setTextColor(Style.TEXT3);
            tintIn = tintOut = null;
        } else tint.start();
    }

    /** Défilement qui met le milieu de la ligne à 40 % de la hauteur. */
    private int target(int a) {
        View v = col.getChildAt(Math.max(0, a));
        if (v == null) return 0;
        int y = v.getTop() + Math.min(v.getHeight(), getHeight() / 2) / 2 - Math.round(getHeight() * 0.4f);
        return Math.max(0, Math.min(y, Math.max(0, col.getHeight() - getHeight())));
    }

    /** Défilement décidé par Spin, pas par le doigt. */
    private void to(int y) {
        own = true;
        scrollTo(0, y);
        own = false;
    }

    @Override protected void onScrollChanged(int l, int t, int ol, int ot) {
        super.onScrollChanged(l, t, ol, ot);
        // glissé, élan, croix directionnelle ou TalkBack
        if (!own && t != ot) { glide.cancel(); free = moved = true; }
    }

    @Override public boolean dispatchTouchEvent(MotionEvent e) {
        int a = e.getActionMasked();
        if (a == MotionEvent.ACTION_DOWN) { touching = true; glide.cancel(); }
        lastTouch = SystemClock.uptimeMillis();
        boolean r = super.dispatchTouchEvent(e);
        if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) touching = false;
        return r;
    }

    @Override protected void onMeasure(int ws, int hs) {
        // la première et la dernière ligne peuvent venir à 40 % ; un texte simple commence sous le fondu du haut
        int hh = MeasureSpec.getSize(hs);
        boolean s = lyrics != null && lyrics.synced;
        int top = s ? Math.max(0, Math.round(hh * 0.4f) - dp(24)) : dp(40), bottom = s ? Math.round(hh * 0.5f) : dp(48);
        if (top != col.getPaddingTop() || bottom != col.getPaddingBottom()) col.setPadding(gutter(), top, 0, bottom);
        super.onMeasure(ws, hs);
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        own = true;
        super.onLayout(changed, l, t, r, b);
        own = false;
        if (changed && !free) active = active >= 0 ? replace() : active;
    }

    /** La place a changé : la ligne active est reposée sans glisser. */
    private int replace() {
        glide.cancel();
        to(target(active));
        return active;
    }

    @Override protected float getTopFadingEdgeStrength() { return 1f; }
    @Override protected float getBottomFadingEdgeStrength() { return 1f; }
}
