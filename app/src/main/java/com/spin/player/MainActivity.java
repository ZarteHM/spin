package com.spin.player;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity implements LibraryPanel.Host {
    static final int RED = 0xFFE4572E, MINT = 0xFF7CF2C2;
    /** Couleurs du boîtier, prises dans le thème au lancement. */
    static int BODY, GRAPHITE, CREAM, STONE, ON_STONE, ON_BODY, ON_PANEL, PANEL;
    static final float[] SPEEDS = {0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f};
    static final float MIN_SPEED = 0.5f, MAX_SPEED = 2f;
    static volatile boolean visible;
    private static final int REQ_TREE = 11;

    private Player player;
    private AudioEngine engine;
    private DisplayView display;
    private ReelView reel;
    private KeyView playKey, shufKey, repKey, revKey, fxKey;
    private View fxPanel;
    private LibraryPanel library;
    private final Handler h = new Handler(Looper.getMainLooper());
    private float dp;
    private int lastVersion = -1;

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            display.invalidate();
            reel.invalidate();
            refreshKeys();
            String m = player.message;
            if (m != null) { player.message = null; toast(m); }
            if (player.playing() && !PlaybackService.running) PlaybackService.start(MainActivity.this);
            if (library.getVisibility() == View.VISIBLE) library.tick();
            h.postDelayed(this, 33);
        }
    };

    private int dp(float v) { return Math.round(v * dp); }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        dp = getResources().getDisplayMetrics().density;
        Theme.load(this);
        Theme th = Theme.cur;
        BODY = th.body; GRAPHITE = th.dark; CREAM = th.cream; STONE = th.stone;
        ON_STONE = th.onStone; ON_BODY = th.onBody; ON_PANEL = th.onPanel; PANEL = th.panel;
        getWindow().setStatusBarColor(BODY);
        getWindow().setNavigationBarColor(BODY);
        getWindow().getDecorView().setSystemUiVisibility(th.lightBars
                ? View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR : 0);

        player = Player.init(this);
        engine = player.engine;

        FrameLayout frame = new FrameLayout(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BODY);
        root.setPadding(dp(18), dp(14), dp(18), dp(18));
        root.setClipToPadding(false);

        // en-tête : nom (menu), bibliothèque, file d'attente
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView brand = new TextView(this);
        brand.setText("spin ▾");
        brand.setTextColor(ON_BODY);
        brand.setTextSize(20);
        brand.setLetterSpacing(0.15f);
        brand.setTypeface(android.graphics.Typeface.create("sans-serif-black", android.graphics.Typeface.NORMAL));
        brand.setOnClickListener(v -> showMenu());
        brand.setContentDescription("Menu de Spin v" + appVersion());
        brand.setPadding(0, dp(6), 0, dp(6));
        head.addView(brand, new LinearLayout.LayoutParams(0, -2, 1));
        KeyView lib = new KeyView(this, "BIBLIO", GRAPHITE, CREAM, 0);
        lib.setOnClickListener(v -> openLibrary(library.tab() == LibraryPanel.T_QUEUE ? LibraryPanel.T_ALBUMS : -1));
        KeyView queue = new KeyView(this, "FILE", GRAPHITE, CREAM, 0);
        queue.setOnClickListener(v -> openLibrary(LibraryPanel.T_QUEUE));
        for (KeyView k : new KeyView[]{lib, queue}) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(84), dp(34));
            lp.leftMargin = dp(8);
            head.addView(k, lp);
        }
        root.addView(head, new LinearLayout.LayoutParams(-1, -2));

        display = new DisplayView(this, player);
        LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(-1, dp(150));
        dl.topMargin = dp(10);
        root.addView(display, dl);

        FrameLayout stage = new FrameLayout(this);
        reel = new ReelView(this, engine);
        stage.addView(reel, new FrameLayout.LayoutParams(-1, -1));
        fxPanel = buildFxPanel();
        fxPanel.setVisibility(View.GONE);
        FrameLayout.LayoutParams fl = new FrameLayout.LayoutParams(-1, -1);
        fl.leftMargin = fl.rightMargin = dp(14);
        stage.addView(fxPanel, fl);
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-1, 0, 1);
        rl.leftMargin = rl.rightMargin = -dp(14);
        rl.topMargin = dp(4);
        rl.bottomMargin = dp(4);
        root.addView(stage, rl);

        // transport
        LinearLayout r1 = row();
        shufKey = key(r1, "⤮", STONE, ON_STONE, MINT, 0.8f);
        shufKey.setOnClickListener(v -> { player.setShuffle(!player.shuffle); toast(player.shuffle ? "Aléatoire" : "Dans l'ordre"); });
        KeyView prev = key(r1, "⏮", GRAPHITE, CREAM, 0, 1);
        prev.setOnClickListener(v -> { reel.stopSpin(); player.prev(); });
        playKey = key(r1, "▶", GRAPHITE, CREAM, MINT, 1.4f);
        playKey.setOnClickListener(v -> play());
        KeyView next = key(r1, "⏭", GRAPHITE, CREAM, 0, 1);
        next.setOnClickListener(v -> { reel.stopSpin(); player.next(); });
        repKey = key(r1, "⟲", STONE, ON_STONE, MINT, 0.8f);
        repKey.setOnClickListener(v -> {
            player.cycleRepeat();
            toast(player.repeat == Player.REPEAT_ALL ? "Répéter la file" : player.repeat == Player.REPEAT_ONE ? "Répéter ce morceau" : "Sans répétition");
        });
        root.addView(r1, rowLp(64));

        // vitesse et effets
        LinearLayout r2 = row();
        KeyView slow = key(r2, "−", STONE, ON_STONE, 0, 1);
        KeyView fast = key(r2, "+", STONE, ON_STONE, 0, 1);
        varispeed(slow, -1);
        varispeed(fast, 1);
        revKey = key(r2, "REV", STONE, ON_STONE, MINT, 1);
        revKey.setOnClickListener(v -> engine.reverse = !engine.reverse);
        fxKey = key(r2, "FX", GRAPHITE, CREAM, MINT, 1);
        fxKey.setOnClickListener(v -> fxPanel.setVisibility(fxPanel.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE));
        root.addView(r2, rowLp(48));

        frame.addView(root, new FrameLayout.LayoutParams(-1, -1));
        library = new LibraryPanel(this, player, this);
        library.setVisibility(View.GONE);
        frame.addView(library, new FrameLayout.LayoutParams(-1, -1));
        setContentView(frame);

        if (!handleIncoming(getIntent()) && player.current() == null) openLibrary(-1);
        autoCheckUpdates();
    }

    // ---------- bibliothèque ----------
    private void openLibrary(int tab) {
        // bibliothèque vide : on commence par choisir un dossier
        if (tab < 0 && Library.all(this).isEmpty() && Library.folders(this).isEmpty() && !Jellyfin.connected(this) && !Plex.connected(this)) tab = LibraryPanel.T_FOLDERS;
        if (tab >= 0 && tab != library.tab()) library.showTab(tab);
        else library.refresh();
        library.setVisibility(View.VISIBLE);
        library.revealTab();
    }

    @Override public void close() { library.setVisibility(View.GONE); }

    @Override
    public void openUrl(String url) {
        try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); }
        catch (Exception e) { toast("Aucun navigateur pour ouvrir la page de connexion"); }
    }

    @Override
    public void addFolder() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try { startActivityForResult(i, REQ_TREE); }
        catch (Exception e) { toast("Aucun sélecteur de dossiers sur cet appareil"); }
    }

    @Override
    public void rescan() {
        if (player.busy != null) return;
        player.busy = "SCAN";
        new Thread(() -> {
            Library.scan(this, (n, name) -> player.busy = "SCAN " + n);
            int n = Library.all(this).size();
            h.post(() -> {
                player.busy = null;
                toast(n + " morceaux dans la bibliothèque");
                library.refresh();
            });
        }, "spin-scan").start();
    }

    @Override
    protected void onActivityResult(int rc, int res, Intent data) {
        if (rc == REQ_TREE && res == RESULT_OK && data != null && data.getData() != null) {
            Uri tree = data.getData();
            try {
                getContentResolver().takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (SecurityException e) {
                toast("Accès au dossier refusé");
                return;
            }
            List<String> fs = Library.folders(this);
            if (!fs.contains(tree.toString())) fs.add(tree.toString());
            Library.setFolders(this, fs);
            library.showTab(LibraryPanel.T_FOLDERS);
            rescan();
        }
    }

    // ---------- fichiers ouverts depuis d'autres apps ----------
    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (handleInstallStatus(intent)) return;
        handleIncoming(intent);
    }

    @SuppressWarnings("deprecation")
    private boolean handleIncoming(Intent in) {
        if (in == null) return false;
        if (handleInstallStatus(in)) return true;
        List<Uri> uris = new ArrayList<>();
        String a = in.getAction();
        if (Intent.ACTION_VIEW.equals(a) && in.getData() != null) uris.add(in.getData());
        else if (Intent.ACTION_SEND.equals(a)) {
            Uri u = in.getParcelableExtra(Intent.EXTRA_STREAM);
            if (u != null) uris.add(u);
        } else if (Intent.ACTION_SEND_MULTIPLE.equals(a)) {
            ArrayList<Uri> l = in.getParcelableArrayListExtra(Intent.EXTRA_STREAM);
            if (l != null) uris.addAll(l);
        }
        if (uris.isEmpty()) {
            ClipData cd = in.getClipData();
            if (cd != null && (Intent.ACTION_SEND.equals(a) || Intent.ACTION_SEND_MULTIPLE.equals(a)))
                for (int i = 0; i < cd.getItemCount(); i++) if (cd.getItemAt(i).getUri() != null) uris.add(cd.getItemAt(i).getUri());
        }
        if (uris.isEmpty()) return false;
        setIntent(new Intent(this, MainActivity.class)); // ne pas rejouer à la recréation
        close();
        new Thread(() -> {
            List<Track> ts = new ArrayList<>();
            for (Uri u : uris) {
                try { getContentResolver().takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION); }
                catch (Exception ignored) {}
                ts.add(Library.trackFor(this, u));
            }
            h.post(() -> {
                if (ts.size() == 1) player.playNow(ts.get(0));
                else player.playList(ts, 0, false);
                askNotificationsOnce();
            });
        }, "spin-open").start();
        return true;
    }

    // ---------- lecture ----------
    private void play() {
        if (player.current() == null) {
            if (player.queue().isEmpty()) { openLibrary(-1); toast("Choisissez un morceau"); return; }
        }
        player.toggle();
        if (player.playing()) askNotificationsOnce();
    }

    private void askNotificationsOnce() {
        if (Build.VERSION.SDK_INT < 33) return;
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return;
        android.content.SharedPreferences sp = getSharedPreferences("spin", MODE_PRIVATE);
        if (sp.getBoolean("askedNotif", false)) return;
        sp.edit().putBoolean("askedNotif", true).apply();
        requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 2);
    }

    private void refreshKeys() {
        playKey.setLabel(player.playing() ? "❚❚" : "▶");
        playKey.setActive(player.playing());
        shufKey.setActive(player.shuffle);
        repKey.setActive(player.repeat != Player.REPEAT_OFF);
        repKey.setLabel(player.repeat == Player.REPEAT_ONE ? "⟲1" : "⟲");
        revKey.setActive(engine.reverse);
        fxKey.setActive(fxPanel.getVisibility() == View.VISIBLE || engine.fxWow + engine.fxFlutter + engine.fxSat + engine.fxHiss + engine.fxLofi > 0.01f);
    }

    private void changeSpeed(int dir) {
        float sp = engine.speed, next = sp;
        if (dir > 0) { for (float v : SPEEDS) if (v > sp + 0.001f) { next = v; break; } }
        else for (int i = SPEEDS.length - 1; i >= 0; i--) if (SPEEDS[i] < sp - 0.001f) { next = SPEEDS[i]; break; }
        engine.speed = next;
    }

    /** Toucher = un cran ; glisser à gauche/droite sur − ou + = vitesse continue. */
    @SuppressWarnings("ClickableViewAccessibility")
    private void varispeed(KeyView k, int dir) {
        k.setOnClickListener(v -> changeSpeed(dir));
        k.setOnLongClickListener(v -> { engine.speed = 1f; toast("Vitesse normale"); return true; });
        final float slop = dp(10), span = dp(160);
        k.setOnTouchListener(new View.OnTouchListener() {
            float x0; float s0; boolean drag; int lastTick; long downAt; boolean longDone;
            final Runnable longPress = () -> { longDone = true; k.performLongClick(); };
            @Override public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        x0 = e.getRawX(); s0 = engine.speed; drag = false; longDone = false;
                        lastTick = Math.round(s0 * 20);
                        v.setPressed(true);
                        v.postDelayed(longPress, 600);
                        return true;
                    case MotionEvent.ACTION_MOVE: {
                        float dx = e.getRawX() - x0;
                        if (!drag && Math.abs(dx) > slop) {
                            drag = true;
                            v.removeCallbacks(longPress);
                            v.getParent().requestDisallowInterceptTouchEvent(true);
                        }
                        if (drag) {
                            float sp = (float) (s0 * Math.pow(2, dx / span));
                            sp = Math.max(MIN_SPEED, Math.min(MAX_SPEED, sp));
                            if (Math.abs(sp - 1f) < 0.02f) sp = 1f;
                            engine.speed = sp;
                            int tk = Math.round(sp * 20);
                            if (tk != lastTick) { lastTick = tk; v.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK); }
                        }
                        return true;
                    }
                    case MotionEvent.ACTION_UP:
                        v.removeCallbacks(longPress);
                        v.setPressed(false);
                        if (!drag && !longDone) v.performClick();
                        return true;
                    case MotionEvent.ACTION_CANCEL:
                        v.removeCallbacks(longPress);
                        v.setPressed(false);
                        return true;
                }
                return false;
            }
        });
    }

    // ---------- effets ----------
    static final class Profile {
        final String name; final float[] v;
        Profile(String n, float... v) { name = n; this.v = v; }
    }

    /** Pleurage, scintillement, saturation, souffle, lo-fi, moteur. */
    private static final Profile[] PROFILES = {
            new Profile("Neuf", 0f, 0f, 0f, 0f, 0f, 0.05f),
            new Profile("Studio", 0.04f, 0.05f, 0.45f, 0.08f, 0.04f, 0.3f),
            new Profile("Cassette", 0.35f, 0.25f, 0.3f, 0.3f, 0.3f, 0.3f),
            new Profile("Baladeur", 0.55f, 0.35f, 0.2f, 0.35f, 0.4f, 0.25f),
            new Profile("Radio", 0.1f, 0.3f, 0.6f, 0.25f, 0.75f, 0.2f),
            new Profile("Lo-fi", 0.45f, 0.15f, 0.25f, 0.35f, 0.6f, 0.35f),
            new Profile("Grenier", 0.85f, 0.45f, 0.35f, 0.5f, 0.55f, 0.8f),
    };
    private final KnobView[] fxKnobs = new KnobView[6];
    private final List<TextView> chips = new ArrayList<>();

    private View buildFxPanel() {
        LinearLayout pnl = new LinearLayout(this);
        pnl.setOrientation(LinearLayout.VERTICAL);
        pnl.setPadding(dp(12), dp(10), dp(12), dp(10));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(PANEL);
        bg.setCornerRadius(dp(18));
        pnl.setBackground(bg);
        pnl.setClickable(true);

        pnl.addView(section("COULEUR DE BANDE"));
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout chipRow = new LinearLayout(this);
        chipRow.setGravity(Gravity.CENTER_VERTICAL);
        for (Profile pr : PROFILES) {
            TextView t = new TextView(this);
            t.setText(pr.name);
            t.setTextSize(13);
            t.setGravity(Gravity.CENTER);
            t.setPadding(dp(14), 0, dp(14), 0);
            t.setOnClickListener(v -> applyProfile(pr));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, dp(30));
            lp.rightMargin = dp(6);
            chipRow.addView(t, lp);
            chips.add(t);
        }
        hs.addView(chipRow, new FrameLayout.LayoutParams(-2, -1));
        pnl.addView(hs, new LinearLayout.LayoutParams(-1, dp(36)));

        LinearLayout k1 = new LinearLayout(this);
        fxKnobs[0] = new KnobView(this, "PLEURAGE", 0, 1, 0, engine.fxWow).format(this::pct).onChange(v -> { engine.fxWow = v; fxChanged(); });
        fxKnobs[1] = new KnobView(this, "SCINTIL.", 0, 1, 0, engine.fxFlutter).format(this::pct).onChange(v -> { engine.fxFlutter = v; fxChanged(); });
        fxKnobs[2] = new KnobView(this, "SATUR.", 0, 1, 0, engine.fxSat).format(this::pct).onChange(v -> { engine.fxSat = v; fxChanged(); });
        fxKnobs[3] = new KnobView(this, "SOUFFLE", 0, 1, 0, engine.fxHiss).format(this::pct).onChange(v -> { engine.fxHiss = v; fxChanged(); });
        fxKnobs[4] = new KnobView(this, "LO-FI", 0, 1, 0, engine.fxLofi).format(this::pct).onChange(v -> { engine.fxLofi = v; fxChanged(); });
        fxKnobs[5] = new KnobView(this, "MOTEUR", 0, 1, 0.05f, engine.fxMotor)
                .format(v -> String.format(Locale.ROOT, "%.2f s", 0.006 + v * 0.9)).onChange(v -> { engine.fxMotor = v; fxChanged(); });
        for (int i = 0; i < 3; i++) addKnob(k1, fxKnobs[i]);
        pnl.addView(k1, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout k2 = new LinearLayout(this);
        for (int i = 3; i < 6; i++) addKnob(k2, fxKnobs[i]);
        addKnob(k2, new KnobView(this, "MÉCA", 0, 1, 0.25f, engine.meca).format(this::pct)
                .onChange(v -> { engine.meca = v; player.saveSettings(); }));
        pnl.addView(k2, new LinearLayout.LayoutParams(-1, 0, 1));

        TextView foot = new TextView(this);
        foot.setText("Glissez une molette vers le haut ou le bas · double-touchez pour la remettre à zéro · MOTEUR : temps de démarrage et d'arrêt de la bande · MÉCA : bruit des touches et de la bobine · Spin v" + appVersion());
        foot.setTextSize(10);
        foot.setTextColor(Theme.alpha(ON_PANEL, 0x99));
        foot.setGravity(Gravity.CENTER);
        pnl.addView(foot, new LinearLayout.LayoutParams(-1, -2));
        refreshChips();
        return pnl;
    }

    private String pct(float v) { return Math.round(v * 100) + " %"; }

    private TextView section(String t) {
        TextView tv = new TextView(this);
        tv.setText(t);
        tv.setTextSize(11);
        tv.setLetterSpacing(0.12f);
        tv.setTextColor(ON_PANEL);
        tv.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
        tv.setPadding(dp(4), dp(4), 0, dp(2));
        return tv;
    }

    private void addKnob(LinearLayout row, KnobView k) {
        row.addView(k, new LinearLayout.LayoutParams(0, -1, 1));
    }

    private float[] currentFx() {
        return new float[]{engine.fxWow, engine.fxFlutter, engine.fxSat, engine.fxHiss, engine.fxLofi, engine.fxMotor};
    }

    private void fxChanged() {
        player.saveSettings();
        refreshChips();
    }

    private void applyProfile(Profile pr) {
        engine.fxWow = pr.v[0]; engine.fxFlutter = pr.v[1]; engine.fxSat = pr.v[2];
        engine.fxHiss = pr.v[3]; engine.fxLofi = pr.v[4]; engine.fxMotor = pr.v[5];
        for (int i = 0; i < 6; i++) fxKnobs[i].setValue(pr.v[i]);
        fxChanged();
    }

    private void refreshChips() {
        float[] cur = currentFx();
        for (int i = 0; i < chips.size(); i++) {
            boolean on = true;
            for (int k = 0; k < 6; k++) if (Math.abs(cur[k] - PROFILES[i].v[k]) > 0.005f) { on = false; break; }
            GradientDrawable g = new GradientDrawable();
            g.setCornerRadius(dp(15));
            g.setColor(on ? GRAPHITE : STONE);
            chips.get(i).setBackground(g);
            chips.get(i).setTextColor(on ? CREAM : ON_STONE);
        }
    }

    // ---------- menu ----------
    private void showMenu() {
        String[] items = {
                "Bibliothèque…",
                "Ajouter un dossier de musique…",
                "Jellyfin…" + (Jellyfin.connected(this) ? "  (" + Jellyfin.serverName(this) + ")" : ""),
                "Plex…" + (Plex.connected(this) ? "  (" + Plex.serverName(this) + ")" : ""),
                "Boîtier…  (" + Theme.cur.name + ")",
                "Vérifier les mises à jour  (v" + appVersion() + ")",
        };
        new AlertDialog.Builder(this)
                .setTitle("Spin")
                .setItems(items, (d, which) -> {
                    switch (which) {
                        case 0: openLibrary(-1); break;
                        case 1: addFolder(); break;
                        case 2: openLibrary(LibraryPanel.T_JELLYFIN); break;
                        case 3: openLibrary(LibraryPanel.T_PLEX); break;
                        case 4: showThemes(); break;
                        default: checkUpdates(true);
                    }
                })
                .show();
    }

    private void showThemes() {
        String[] names = new String[Theme.ALL.length];
        for (int i = 0; i < names.length; i++) names[i] = Theme.ALL[i].name;
        new AlertDialog.Builder(this)
                .setTitle("Boîtier")
                .setSingleChoiceItems(names, Theme.index(), (d, which) -> {
                    d.dismiss();
                    if (which != Theme.index()) { Theme.save(this, which); recreate(); }
                })
                .show();
    }

    // ---------- mises à jour ----------
    private Updater.Release pendingUpdate;

    private String appVersion() {
        try { return getPackageManager().getPackageInfo(getPackageName(), 0).versionName; }
        catch (PackageManager.NameNotFoundException e) { return "0"; }
    }

    private void autoCheckUpdates() {
        android.content.SharedPreferences sp = getSharedPreferences("spin", MODE_PRIVATE);
        long last = sp.getLong("lastUpdateCheck", 0);
        if (System.currentTimeMillis() - last < 24L * 3600 * 1000) return;
        sp.edit().putLong("lastUpdateCheck", System.currentTimeMillis()).apply();
        checkUpdates(false);
    }

    private void checkUpdates(boolean manual) {
        if (manual) toast("Recherche de mises à jour…");
        new Thread(() -> {
            try {
                Updater.Release r = Updater.fetchLatest();
                h.post(() -> {
                    if (isFinishing()) return;
                    if (Updater.isNewer(r.version, appVersion())) offerUpdate(r);
                    else if (manual) toast("Spin est à jour (v" + appVersion() + ")");
                });
            } catch (Exception e) {
                if (manual) {
                    final String m = e.getMessage();
                    h.post(() -> toast("Vérification impossible" + (m != null ? " : " + m : "")));
                }
            }
        }, "spin-update-check").start();
    }

    private void offerUpdate(Updater.Release r) {
        String notes = r.notes == null ? "" : r.notes.replace("**", "").replace("`", "").trim();
        if (notes.length() > 600) notes = notes.substring(0, 600) + "…";
        new AlertDialog.Builder(this)
                .setTitle("Spin v" + r.version + " est disponible")
                .setMessage((notes.isEmpty() ? "" : notes + "\n\n") + "Vous avez la v" + appVersion()
                        + ". Votre bibliothèque et votre file d'attente sont conservées.")
                .setPositiveButton("Mettre à jour", (d, w) -> startUpdate(r))
                .setNegativeButton("Plus tard", null)
                .show();
    }

    private void startUpdate(Updater.Release r) {
        if (!getPackageManager().canRequestPackageInstalls()) {
            pendingUpdate = r;
            toast("Autorisez Spin à installer des applications, puis revenez");
            startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + getPackageName())));
            return;
        }
        player.busy = "MAJ 0%";
        new Thread(() -> {
            try {
                Updater.downloadAndInstall(this, r, f -> player.busy = "MAJ " + Math.round(f * 100) + "%");
                player.busy = "INSTALLATION";
            } catch (Exception e) {
                player.busy = null;
                final String m = e.getMessage();
                h.post(() -> toast("Mise à jour impossible" + (m != null ? " : " + m : "")));
            }
        }, "spin-update").start();
    }

    @SuppressWarnings("deprecation")
    private boolean handleInstallStatus(Intent in) {
        if (in == null || !Updater.ACTION_INSTALL_STATUS.equals(in.getAction())) return false;
        int st = in.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        if (st == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent confirm = in.getParcelableExtra(Intent.EXTRA_INTENT);
            if (confirm != null) startActivity(confirm);
        } else if (st != PackageInstaller.STATUS_SUCCESS) {
            player.busy = null;
            String m = in.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
            toast(st == PackageInstaller.STATUS_FAILURE_ABORTED ? "Mise à jour annulée"
                    : "Échec de l'installation" + (m != null ? " : " + m : ""));
        }
        return true;
    }

    // ---------- outils ----------
    private LinearLayout row() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.HORIZONTAL);
        return l;
    }

    private LinearLayout.LayoutParams rowLp(int hDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(hDp));
        lp.topMargin = dp(8);
        return lp;
    }

    private KeyView key(LinearLayout row, String label, int color, int text, int led, float weight) {
        KeyView k = new KeyView(this, label, color, text, led);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, weight);
        lp.leftMargin = dp(4);
        lp.rightMargin = dp(4);
        row.addView(k, lp);
        return k;
    }

    @Override
    public void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }

    @Override
    public void onBackPressed() {
        if (library.getVisibility() == View.VISIBLE) { library.back(); return; }
        if (fxPanel.getVisibility() == View.VISIBLE) { fxPanel.setVisibility(View.GONE); return; }
        moveTaskToBack(true); // la musique continue
    }

    @Override
    protected void onResume() {
        super.onResume();
        visible = true;
        engine.startOutput();
        library.onResume();
        if (pendingUpdate != null && getPackageManager().canRequestPackageInstalls()) {
            Updater.Release r = pendingUpdate;
            pendingUpdate = null;
            startUpdate(r);
        }
        h.post(tick);
    }

    @Override
    protected void onPause() {
        super.onPause();
        visible = false;
        h.removeCallbacks(tick);
        player.save();
        if (isChangingConfigurations()) return;
        // en pause et sans service : on libère la sortie audio
        if (!player.playing() && !PlaybackService.running) engine.shutdown();
    }
}
