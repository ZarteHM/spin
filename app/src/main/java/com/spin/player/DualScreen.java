package com.spin.player;

import android.app.Activity;
import android.app.ActivityOptions;
import android.app.Presentation;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.hardware.display.DisplayManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.util.Log;
import android.util.SparseArray;
import android.view.Display;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;

/**
 * Deux écrans (consoles du genre AYN Thor) : repère l'écran du bas, y tient une fenêtre tant que l'activité
 * est à l'écran, et prévient l'activité, qui déplace ses vues. Rien de tout cela avec un seul écran.
 */
final class DualScreen implements DisplayManager.DisplayListener {
    interface Host {
        /** Contenu de la fenêtre du bas : le même à chaque ouverture, les vues y restent. */
        ViewGroup floor();
        /** Passe à deux écrans (la fenêtre du bas est déjà ouverte), ou revient à un seul. */
        void twoScreens(boolean on);
        /** L'activité est au premier plan (pas sous une demande d'autorisation). */
        boolean front();
    }

    /** Réglage du menu ⋮ ; absent : selon le nombre de dalles tactiles. */
    private static final String PREF = "twoScreens";

    private final Activity a;
    private final Host host;
    private final DisplayManager dm;
    private final Handler h = new Handler(Looper.getMainLooper());
    private Low window;
    private boolean on, started;
    /** Déplacement vers l'écran du haut déjà demandé. */
    private boolean moved;

    private final Runnable check = () -> check(false);
    private final Runnable leave = this::leaveIfGone;
    private final Runnable settled = this::settled;

    DualScreen(Activity a, Host host) {
        this.a = a;
        this.host = host;
        // contexte de l'app : celui de l'activité donnerait à son écran les mesures de sa propre fenêtre
        dm = (DisplayManager) a.getApplicationContext().getSystemService(Context.DISPLAY_SERVICE);
    }

    // ---------- vie de l'activité ----------
    void start() {
        started = true;
        dm.registerDisplayListener(this, h);
        moved = false;
        check(true);
        follow();
    }

    /**
     * L'activité n'apprend son écran qu'après onStart, et le quitter en plein lancement laisserait le système et
     * elle en désaccord : on regarde de nouveau trois fois, une fois au premier plan, puis plus rien.
     */
    private void follow() {
        h.removeCallbacks(settled);
        h.postDelayed(settled, 500);
        h.postDelayed(settled, 1200);
        h.postDelayed(settled, 2500);
    }

    /** Arrière-plan : l'écran du bas est rendu au système ; les vues gardent leur place dans le contenu. */
    void stop() {
        started = false;
        dm.unregisterDisplayListener(this);
        h.removeCallbacksAndMessages(null);
        close();
    }

    /** Configuration changée : l'activité vient peut-être de changer d'écran, sans repasser par onStart. */
    void configured() {
        if (!started) return;
        follow();
        if (onTop()) h.post(settled);
    }

    private void settled() {
        if (!started) return;
        if (onTop()) { if (!on) check(false); }
        else if (!moved) moveUp();
        else if (host.front() && lost()) a.recreate();   // elle repart avec le bon écran
    }

    /**
     * Déplacée en haut, mais jamais prévenue : Android laisse parfois tomber cet avis quand l'écran tourne en même
     * temps. La fenêtre a alors les mesures de l'écran du haut, et pas celles de l'écran où l'activité se croit.
     */
    @SuppressWarnings("deprecation")
    private boolean lost() {
        if (Build.VERSION.SDK_INT < 30) return false;
        Display top = dm.getDisplay(Display.DEFAULT_DISPLAY), low = dm.getDisplay(displayId());
        if (top == null || low == null) return false;
        android.graphics.Rect r = a.getWindowManager().getMaximumWindowMetrics().getBounds();
        return same(r, top) && !same(r, low);
    }

    /** Mêmes mesures, dans un sens ou dans l'autre. */
    @SuppressWarnings("deprecation")
    private static boolean same(android.graphics.Rect r, Display d) {
        DisplayMetrics m = new DisplayMetrics();
        d.getRealMetrics(m);
        return Math.min(r.width(), r.height()) == Math.min(m.widthPixels, m.heightPixels)
                && Math.max(r.width(), r.height()) == Math.max(m.widthPixels, m.heightPixels);
    }

    // ---------- réglage ----------
    /** Un écran du bas est retenu : le réglage a un sens. */
    boolean available() { return onTop() && find() != null; }

    boolean on() { return on; }

    boolean wanted() {
        SharedPreferences sp = a.getSharedPreferences("spin", Context.MODE_PRIVATE);
        return sp.contains(PREF) ? sp.getBoolean(PREF, false) : touchPanels() >= 2;
    }

    void setWanted(boolean w) {
        a.getSharedPreferences("spin", Context.MODE_PRIVATE).edit().putBoolean(PREF, w).apply();
        check(true);
    }

    /** Vrai si Spin va passer à deux écrans dès son affichage. */
    boolean expected() { return onTop() && pick() != null; }

    // ---------- lancement depuis l'écran du bas ----------
    /**
     * Spin ouvert sur l'écran du bas : il demande à passer sur celui du haut. L'activité est en singleTask : le
     * système déplace sa tâche, sans la recréer (un fichier partagé, déjà en cours de lecture, n'est pas perdu).
     * Une seule tentative ; refusée, Spin reste où il est, sur un écran.
     */
    private void moveUp() {
        if (onTop() || moved || !host.front() || !wanted()) return;
        Display here = dm.getDisplay(displayId());
        if (here == null || !fits(here, true)) return;
        moved = true;
        bring();
        follow();
    }

    private long focusedAt;

    /**
     * Le système a pu donner le focus à l'écran du bas (son accueil, quand il s'allume) : Retour et le clavier iraient
     * à cet accueil, caché sous Spin. L'activité se rappelle alors elle-même, ce qui rend le focus à l'écran du haut.
     */
    void focusTop() {
        long now = android.os.SystemClock.uptimeMillis();
        if (!started || !on || !host.front() || a.hasWindowFocus() || now - focusedAt < 500) return;
        focusedAt = now;
        bring();
    }

    private void bring() {
        Intent i = new Intent(a, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION);
        try {
            a.startActivity(i, ActivityOptions.makeBasic().setLaunchDisplayId(Display.DEFAULT_DISPLAY).toBundle());
        } catch (RuntimeException ignored) {} // refusé par le système
    }

    boolean onTop() { return displayId() == Display.DEFAULT_DISPLAY; }

    @SuppressWarnings("deprecation")
    private int displayId() {
        Display d = Build.VERSION.SDK_INT >= 30 ? a.getDisplay() : a.getWindowManager().getDefaultDisplay();
        return d != null ? d.getDisplayId() : Display.DEFAULT_DISPLAY;
    }

    // ---------- choix de l'écran ----------
    private Display pick() { return wanted() ? find() : null; }

    /** Parmi les écrans qui conviennent, celui qui a le moins de pixels (le premier à égalité), ou null. */
    private Display find() {
        Display best = null;
        long size = 0;
        for (Display d : dm.getDisplays()) {
            if (d.getDisplayId() == Display.DEFAULT_DISPLAY || !fits(d, false)) continue;
            DisplayMetrics m = real(d);
            long s = (long) m.widthPixels * m.heightPixels;
            if (best == null || s < size) { best = d; size = s; }
        }
        return best;
    }

    /**
     * De présentation, allumé, non privé, de 3 à 7 pouces, au moins 480 × 400 dp à la densité de l'écran du haut.
     * La taille est comptée avec xdpi/ydpi puis avec densityDpi, et une seule suffit : certains constructeurs
     * renseignent mal xdpi/ydpi. Avec densityDpi seule, un écran allongé (1,6 ou plus) est refusé : ce peut être une
     * télé, dont la densité est supposée et non mesurée.
     * turned : Spin est dessus, en portrait ; l'écran a donc pu tourner avec lui.
     */
    @SuppressWarnings("deprecation")
    private boolean fits(Display d, boolean turned) {
        int f = d.getFlags();
        if ((f & Display.FLAG_PRESENTATION) == 0 || (f & Display.FLAG_PRIVATE) != 0 || !lit(d)) return false;
        DisplayMetrics m = real(d);
        if (!handheld(m, m.xdpi, m.ydpi)) {
            if (!handheld(m, m.densityDpi, m.densityDpi)) return false;
            int big = Math.max(m.widthPixels, m.heightPixels), small = Math.min(m.widthPixels, m.heightPixels);
            if (big * 10L >= small * 16L) return false;
        }
        Display top = dm.getDisplay(Display.DEFAULT_DISPLAY);
        if (top == null) return false;
        DisplayMetrics mt = real(top);
        int w = m.widthPixels, hh = m.heightPixels;
        if (turned && w < hh) { w = hh; hh = m.widthPixels; }
        return w >= 480 * mt.density && hh >= 400 * mt.density;
    }

    /** Diagonale de 3 à 7 pouces ; une valeur nulle ou négative ne compte pas. */
    private static boolean handheld(DisplayMetrics m, float xdpi, float ydpi) {
        if (!(xdpi > 0) || !(ydpi > 0)) return false;
        double in = Math.hypot(m.widthPixels / xdpi, m.heightPixels / ydpi);
        return in >= 3 && in <= 7;
    }

    @SuppressWarnings("deprecation")
    private static DisplayMetrics real(Display d) {
        DisplayMetrics m = new DisplayMetrics();
        d.getRealMetrics(m);
        return m;
    }

    /** Dernière ligne écrite pour chaque écran secondaire. */
    private final SparseArray<String> logged = new SparseArray<>();

    /** Diagnostic (adb logcat -s Spin) : une ligne par écran secondaire, seulement quand elle change ; réglage coupé compris. */
    private void report() {
        Display[] all = dm.getDisplays();
        for (int i = logged.size() - 1; i >= 0; i--) {   // écran retiré : décrit de nouveau s'il revient
            boolean here = false;
            for (Display d : all) here |= d.getDisplayId() == logged.keyAt(i);
            if (!here) logged.removeAt(i);
        }
        if (all.length < 2) return;
        Display best = find();
        int touch = touchPanels();
        for (Display d : all) {
            int id = d.getDisplayId();
            if (id == Display.DEFAULT_DISPLAY) continue;
            DisplayMetrics m = real(d);
            String s = "Écran " + id + " : " + m.widthPixels + "x" + m.heightPixels + ", xdpi " + m.xdpi + ", ydpi " + m.ydpi
                    + ", densityDpi " + m.densityDpi + ", drapeaux 0x" + Integer.toHexString(d.getFlags()) + ", état " + d.getState()
                    + ", retenu " + (best != null && best.getDisplayId() == id ? "oui" : "non") + ", dalles tactiles " + touch;
            if (s.equals(logged.get(id))) continue;
            logged.put(id, s);
            Log.i("Spin", s);
        }
    }

    private static boolean lit(Display d) {
        int s = d.getState();
        return s == Display.STATE_ON || s == Display.STATE_UNKNOWN;
    }

    /** Dalles tactiles de l'appareil lui-même. */
    private static int touchPanels() {
        int n = 0;
        for (int id : InputDevice.getDeviceIds()) {
            InputDevice d = InputDevice.getDevice(id);
            if (d == null || d.isVirtual() || !d.supportsSource(InputDevice.SOURCE_TOUCHSCREEN)) continue;
            if (Build.VERSION.SDK_INT >= 29 && d.isExternal()) continue;
            n++;
        }
        return n;
    }

    // ---------- passages ----------
    /** now : un écran du bas absent est quitté tout de suite (retour dans Spin, réglage), sinon après 500 ms. */
    private void check(boolean now) {
        h.removeCallbacks(check);
        h.removeCallbacks(leave);
        if (!started) return;
        report();
        Display d = onTop() ? pick() : null;
        if (d != null) {
            if (window != null && window.isShowing() && window.getDisplay().getDisplayId() == d.getDisplayId()) return;
            close();
            if (open(d)) {
                if (!on) { on = true; host.twoScreens(true); }
                h.postDelayed(this::focusTop, 600);
                return;
            }
        }
        if (!on) return;
        if (now) leave(); else h.postDelayed(leave, 500);
    }

    private boolean open(Display d) {
        ViewGroup floor = host.floor();
        if (floor.getParent() != null) ((ViewGroup) floor.getParent()).removeView(floor);
        Low w = new Low(a, d, floor);
        try {
            w.show();
        } catch (WindowManager.InvalidDisplayException | WindowManager.BadTokenException e) {
            return false;   // l'écran est parti entre-temps, ou le système refuse : on reste à un écran
        }
        window = w;
        // fermée par le système (écran retiré ou changé) : on regarde ce qu'il reste
        w.setOnDismissListener(x -> { if (window == w) { window = null; h.post(check); } });
        return true;
    }

    private void close() {
        Low w = window;
        window = null;
        if (w != null) w.dismiss();
    }

    /** L'écran du bas manque depuis 500 ms : un seul écran, sauf si l'appareil se met en veille. */
    private void leaveIfGone() {
        if (!started || !on) return;
        if (onTop() && pick() != null) { check(false); return; }
        Display top = dm.getDisplay(Display.DEFAULT_DISPLAY);
        if (top == null || lit(top)) leave();   // haut éteint aussi : on attend, l'activité va s'arrêter
    }

    private void leave() {
        on = false;
        host.twoScreens(false);   // les vues repartent d'abord en haut
        close();
    }

    private void later() {
        h.removeCallbacks(check);
        h.post(check);
    }

    @Override public void onDisplayAdded(int id) { later(); }
    @Override public void onDisplayRemoved(int id) { later(); }
    @Override public void onDisplayChanged(int id) { later(); }

    /** Fenêtre de l'écran du bas : jamais le focus (Retour et clavier restent à l'activité), mais elle reçoit les touchers. */
    private static final class Low extends Presentation {
        private final View content;

        Low(Context c, Display d, View content) {
            super(c, d, R.style.Spin);
            this.content = content;
            setCancelable(false);
        }

        @SuppressWarnings("deprecation")
        @Override protected void onCreate(Bundle b) {
            super.onCreate(b);
            setContentView(content, new ViewGroup.LayoutParams(-1, -1));
            Window w = getWindow();
            if (w == null) return;
            w.addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN);
            w.setLayout(-1, -1);
            w.setStatusBarColor(0);
            w.setNavigationBarColor(0);
            w.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        }
    }

    /** Fond de l'écran du bas : la lumière de l'écran du haut qui déborde (accent à 16 %, puis BG dès 60 % de la hauteur). */
    static final class Floor extends FrameLayout {
        private final Paint p = new Paint();
        private int tint, shadeH = -1;
        private final Runnable onDown;

        /** onDown : au début de chaque toucher. */
        Floor(Context c, Runnable onDown) {
            super(c);
            this.onDown = onDown;
            setWillNotDraw(false);
            refresh();
        }

        @Override public boolean dispatchTouchEvent(MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) onDown.run();
            return super.dispatchTouchEvent(e);
        }

        /** L'accent a changé. */
        void refresh() {
            int t = Style.mix(Style.BG, Style.accent | 0xFF000000, 0.16f);
            if (t == tint) return;
            tint = t;
            shadeH = -1;
            invalidate();
        }

        @Override protected void onDraw(Canvas c) {
            int w = getWidth(), hh = getHeight();
            if (shadeH != hh) {   // seulement si l'accent ou la taille changent
                shadeH = hh;
                p.setShader(new LinearGradient(0, 0, 0, hh * 0.6f, tint, Style.BG, Shader.TileMode.CLAMP));
            }
            c.drawRect(0, 0, w, hh, p);
        }
    }
}
