package com.spin.player;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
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
    static final float[] SPEEDS = {0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f};
    static final float MIN_SPEED = 0.5f, MAX_SPEED = 2f;
    static volatile boolean visible;
    private static final int REQ_TREE = 11;

    private Player player;
    private AudioEngine engine;
    private BackdropView backdrop;
    private DiscView disc;
    private WaveSeekView wave;
    private PlayButton playBtn;
    private IconButton shufBtn, repBtn, revBtn, fxBtn, queueBtn, prevBtn, nextBtn;
    private TextView titleView, artistView, contextView, speedPill;
    private View fxSheet, scrim;
    private LibraryPanel library;
    private final Handler h = new Handler(Looper.getMainLooper());
    private float dp;
    private int lastVersion = -1;
    private int insetTop, insetBottom;

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            animateAccent();
            refreshNowPlaying();
            refreshKeys();
            // la bibliothèque couvre le lecteur : on ne redessine rien dessous
            if (!playerHidden) {
                wave.refresh();
                // le disque s'anime seul pendant la lecture, mais il faut le réveiller quand elle démarre
                if (player.playing() || engine.scrubbing) disc.invalidate();
                if (player.playing()) backdrop.invalidate();
            }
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
        getWindow().setStatusBarColor(0);
        getWindow().setNavigationBarColor(0);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);

        player = Player.init(this);
        engine = player.engine;
        Style.accent = Style.targetAccent(this, player.coverAccent);

        FrameLayout frame = new FrameLayout(this);
        // le fond peint déjà tout l'écran : ni fond de fenêtre ni fond de cadre en dessous (deux couches de moins par image)
        getWindow().setBackgroundDrawable(null);
        backdrop = new BackdropView(this);
        // le fond change lentement : rendu dans sa propre texture, recomposé tel quel quand seul le disque bouge
        backdrop.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        frame.addView(backdrop, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setClipToPadding(false);

        // barre du haut : bibliothèque, contexte, menu
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(dp(8), 0, dp(8), 0);
        IconButton down = new IconButton(this, R.drawable.ic_library, 24, "Bibliothèque");
        down.setOnClickListener(v -> openLibrary(library.tab() == LibraryPanel.T_QUEUE ? LibraryPanel.T_HOME : -1));
        top.addView(down, new LinearLayout.LayoutParams(dp(48), dp(48)));
        LinearLayout ctx = new LinearLayout(this);
        ctx.setOrientation(LinearLayout.VERTICAL);
        ctx.setGravity(Gravity.CENTER);
        TextView lbl = new TextView(this);
        lbl.setText("EN LECTURE");
        lbl.setTextSize(10.5f);
        lbl.setLetterSpacing(0.18f);
        lbl.setTypeface(Style.medium());
        lbl.setTextColor(Style.TEXT3);
        lbl.setGravity(Gravity.CENTER);
        ctx.addView(lbl, new LinearLayout.LayoutParams(-2, -2));
        contextView = new TextView(this);
        contextView.setTextSize(13);
        contextView.setTypeface(Style.medium());
        contextView.setTextColor(Style.TEXT2);
        contextView.setSingleLine(true);
        contextView.setEllipsize(TextUtils.TruncateAt.END);
        contextView.setGravity(Gravity.CENTER);
        ctx.addView(contextView, new LinearLayout.LayoutParams(-2, -2));
        ctx.setOnClickListener(v -> { if (!openAlbumOf(player.current())) openLibrary(-1); });
        top.addView(ctx, new LinearLayout.LayoutParams(0, -2, 1));
        IconButton more = new IconButton(this, R.drawable.ic_more, 24, "Menu de Spin v" + appVersion());
        more.setOnClickListener(v -> showMenu());
        top.addView(more, new LinearLayout.LayoutParams(dp(48), dp(48)));
        root.addView(top, new LinearLayout.LayoutParams(-1, dp(56)));

        // le disque
        disc = new DiscView(this, engine, this::play);
        LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(-1, 0, 1);
        dl.setMargins(dp(12), dp(4), dp(12), 0);
        root.addView(disc, dl);

        // titre et artiste
        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        info.setPadding(dp(28), dp(12), dp(28), 0);
        titleView = new TextView(this);
        titleView.setTextSize(23);
        titleView.setTypeface(Style.bold());
        titleView.setTextColor(Style.TEXT);
        titleView.setSingleLine(true);
        titleView.setEllipsize(TextUtils.TruncateAt.MARQUEE);
        titleView.setMarqueeRepeatLimit(-1);
        titleView.setHorizontalFadingEdgeEnabled(true);
        titleView.setSelected(true);
        // titre + cœur sur la même ligne
        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        titleRow.addView(titleView, new LinearLayout.LayoutParams(0, -2, 1));
        likeBtn = new IconButton(this, R.drawable.ic_heart_outline, 26, "J'aime");
        likeBtn.setOnClickListener(v -> toggleLike());
        titleRow.addView(likeBtn, new LinearLayout.LayoutParams(dp(48), dp(48)));
        info.addView(titleRow);
        artistView = new TextView(this);
        artistView.setTextSize(16);
        artistView.setTextColor(Style.TEXT2);
        artistView.setSingleLine(true);
        artistView.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(-1, -2);
        al.topMargin = dp(2);
        info.addView(artistView, al);
        // titre → l'album, artiste → sa page
        titleView.setOnClickListener(v -> { if (!openAlbumOf(player.current())) openLibrary(LibraryPanel.T_QUEUE); });
        artistView.setOnClickListener(v -> {
            Track t = player.current();
            if (t != null && library.openArtist(t.artist)) revealLibrary();
        });
        titleView.setBackground(Style.ripple(null, dp(8)));
        artistView.setBackground(Style.ripple(null, dp(8)));
        // qualité du fichier et DJ en cours
        LinearLayout chips = new LinearLayout(this);
        chips.setGravity(Gravity.CENTER_VERTICAL);
        qualityView = chip(Style.TEXT2, Style.SURFACE2);
        chips.addView(qualityView);
        hiResView = chip(0xFF101014, 0xFFE8C46A);
        hiResView.setText("HI-RES");
        hiResView.setTypeface(Style.black());
        hiResView.setLetterSpacing(0.08f);
        LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(-2, -2);
        hl.leftMargin = dp(6);
        chips.addView(hiResView, hl);
        djView = chip(Style.TEXT, Style.SURFACE2);
        djView.setOnClickListener(v -> new Sheet(this).title("DJ « " + DJ.NAMES[Math.max(0, player.dj)] + " »",
                        "Il prolonge la file tout seul, à partir de votre bibliothèque")
                .add(R.drawable.ic_dj, "Changer de DJ", () -> library.djMenu(player.current()))
                .add(R.drawable.ic_close, "Arrêter le DJ", () -> { player.stopDj(); toast("DJ arrêté"); })
                .show());
        LinearLayout.LayoutParams jl = new LinearLayout.LayoutParams(-2, -2);
        jl.leftMargin = dp(6);
        chips.addView(djView, jl);
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(-1, -2);
        cl.topMargin = dp(10);
        info.addView(chips, cl);
        root.addView(info, new LinearLayout.LayoutParams(-1, -2));

        // l'onde
        wave = new WaveSeekView(this, player);
        LinearLayout.LayoutParams wl = new LinearLayout.LayoutParams(-1, dp(68));
        wl.setMargins(dp(28), dp(16), dp(28), 0);
        root.addView(wave, wl);

        // transport
        LinearLayout tr = new LinearLayout(this);
        tr.setGravity(Gravity.CENTER);
        tr.setPadding(dp(16), 0, dp(16), 0);
        shufBtn = new IconButton(this, R.drawable.ic_shuffle, 24, "Aléatoire");
        shufBtn.setOnClickListener(v -> { player.setShuffle(!player.shuffle); toast(player.shuffle ? "Aléatoire" : "Dans l'ordre"); });
        prevBtn = new IconButton(this, R.drawable.ic_prev, 34, "Précédent");
        prevBtn.setOnClickListener(v -> { disc.stopSpin(); player.prev(); });
        playBtn = new PlayButton(this);
        playBtn.setOnClickListener(v -> play());
        nextBtn = new IconButton(this, R.drawable.ic_next, 34, "Suivant");
        nextBtn.setOnClickListener(v -> { disc.stopSpin(); player.next(); });
        repBtn = new IconButton(this, R.drawable.ic_repeat, 24, "Répéter");
        repBtn.setOnClickListener(v -> {
            player.cycleRepeat();
            toast(player.repeat == Player.REPEAT_ALL ? "Répéter la file" : player.repeat == Player.REPEAT_ONE ? "Répéter ce morceau" : "Sans répétition");
        });
        tr.addView(shufBtn, new LinearLayout.LayoutParams(0, dp(56), 1));
        tr.addView(prevBtn, new LinearLayout.LayoutParams(0, dp(64), 1));
        tr.addView(playBtn, new LinearLayout.LayoutParams(dp(96), dp(96)));
        tr.addView(nextBtn, new LinearLayout.LayoutParams(0, dp(64), 1));
        tr.addView(repBtn, new LinearLayout.LayoutParams(0, dp(56), 1));
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(-1, -2);
        tl.topMargin = dp(6);
        root.addView(tr, tl);

        // vitesse, sens, effets, file
        LinearLayout bottom = new LinearLayout(this);
        bottom.setGravity(Gravity.CENTER_VERTICAL);
        bottom.setPadding(dp(24), 0, dp(16), 0);
        speedPill = new TextView(this);
        speedPill.setTextSize(13);
        speedPill.setTypeface(Style.medium());
        speedPill.setFontFeatureSettings("tnum");
        speedPill.setGravity(Gravity.CENTER);
        speedPill.setPadding(dp(14), 0, dp(14), 0);
        speedPill.setBackground(Style.round(0x1AFFFFFF, dp(16)));
        speedPill.setContentDescription("Vitesse : toucher pour changer, glisser pour régler, appui long pour revenir à 1");
        varispeed(speedPill);
        bottom.addView(speedPill, new LinearLayout.LayoutParams(-2, dp(32)));
        bottom.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
        revBtn = new IconButton(this, R.drawable.ic_reverse, 22, "Lecture à l'envers");
        revBtn.setOnClickListener(v -> { engine.reverse = !engine.reverse; toast(engine.reverse ? "À l'envers" : "À l'endroit"); });
        fxBtn = new IconButton(this, R.drawable.ic_tune, 22, "Effets de bande");
        fxBtn.setOnClickListener(v -> showFx(true));
        queueBtn = new IconButton(this, R.drawable.ic_queue, 22, "File d'attente");
        queueBtn.setOnClickListener(v -> openLibrary(LibraryPanel.T_QUEUE));
        for (IconButton ib : new IconButton[]{revBtn, fxBtn, queueBtn}) {
            ib.setColor(Style.TEXT2);
            bottom.addView(ib, new LinearLayout.LayoutParams(dp(52), dp(52)));
        }
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(-1, -2);
        bl.setMargins(0, dp(4), 0, dp(12));
        root.addView(bottom, bl);

        frame.addView(root, new FrameLayout.LayoutParams(-1, -1));
        playerRoot = root;

        // panneau des effets
        scrim = new View(this);
        scrim.setBackgroundColor(0x99000000);
        scrim.setOnClickListener(v -> showFx(false));
        scrim.setVisibility(View.GONE);
        frame.addView(scrim, new FrameLayout.LayoutParams(-1, -1));
        fxSheet = buildFxPanel();
        fxSheet.setVisibility(View.GONE);
        frame.addView(fxSheet, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));

        library = new LibraryPanel(this, player, this);
        library.setVisibility(View.GONE);
        frame.addView(library, new FrameLayout.LayoutParams(-1, -1));

        frame.setOnApplyWindowInsetsListener((v, ins) -> {
            insetTop = ins.getSystemWindowInsetTop();
            insetBottom = ins.getSystemWindowInsetBottom();
            root.setPadding(0, insetTop + dp(4), 0, insetBottom);
            fxSheet.setPadding(dp(16), dp(8), dp(16), insetBottom + dp(16));
            library.setInsets(insetTop, insetBottom);
            return ins.consumeSystemWindowInsets();
        });
        setContentView(frame);

        if (!handleIncoming(getIntent()) && player.current() == null) openLibrary(-1);
        if (BuildConfig.SELF_UPDATE) autoCheckUpdates();
        // Android 13+ : Retour passe par ce rappel (onBackPressed n'est plus appelé avec le retour prédictif)
        if (android.os.Build.VERSION.SDK_INT >= 33)
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::handleBack);
        // v2.1 : les genres des fichiers déjà connus sont lus une fois
        if (getSharedPreferences("spin", MODE_PRIVATE).getInt("libVersion", 0) < 2 && !Library.folders(this).isEmpty()) rescan();
        Servers.refresh(this, false, library::indexChanged);
    }

    /** L'accent glisse en douceur vers la couleur de la nouvelle pochette. */
    private void animateAccent() {
        int target = Style.targetAccent(this, player.coverAccent);
        int cur = Style.accent;
        if (cur == target) return;
        int next = Style.mix(cur, target, 0.14f);
        if (next == cur || Math.abs(android.graphics.Color.red(next) - android.graphics.Color.red(target))
                + Math.abs(android.graphics.Color.green(next) - android.graphics.Color.green(target))
                + Math.abs(android.graphics.Color.blue(next) - android.graphics.Color.blue(target)) < 6) next = target;
        Style.accent = next;
        disc.invalidate();
        playBtn.invalidate();
        backdrop.invalidate();
        for (IconButton ib : new IconButton[]{shufBtn, repBtn, revBtn, fxBtn}) ib.invalidate();
    }

    private TextView qualityView, hiResView, djView;
    private IconButton likeBtn;
    private int lastLikes = -1;
    private String lastLikeKey;

    private void toggleLike() {
        Track t = player.current();
        if (t == null) return;
        boolean on = Likes.toggle(this, t);
        if (on) disc.likePulse();
        refreshLike();
        toast(on ? "Ajouté aux titres aimés" : "Retiré des titres aimés");
    }

    private void refreshLike() {
        Track t = player.current();
        String k = t != null ? t.key() : null;
        if (Likes.version == lastLikes && java.util.Objects.equals(k, lastLikeKey)) return;
        lastLikes = Likes.version;
        lastLikeKey = k;
        boolean on = Likes.liked(this, t);
        likeBtn.setIcon(on ? R.drawable.ic_heart : R.drawable.ic_heart_outline);
        likeBtn.setColor(on ? 0xFFFF6FA8 : Style.TEXT2);
        likeBtn.setVisibility(t != null ? View.VISIBLE : View.INVISIBLE);
        disc.invalidate();
    }
    private String lastQuality = "", lastDj = "";
    private int djAccent;
    private Tape qualityTape;
    private float lastSpeed = -1;

    private TextView chip(int fg, int bg) {
        TextView t = new TextView(this);
        t.setTextSize(11);
        t.setTypeface(Style.medium());
        t.setTextColor(fg);
        t.setSingleLine(true);
        t.setPadding(dp(9), dp(3), dp(9), dp(3));
        t.setBackground(Style.round(bg, dp(8)));
        t.setVisibility(View.GONE);
        return t;
    }

    /** « FLAC · 24 bits · 96 kHz », « MP3 · 320 kbit/s · 44,1 kHz »… */
    static String quality(Tape tp) {
        if (tp == null || tp.codec == null) return "";
        StringBuilder b = new StringBuilder(tp.codec);
        if (tp.lossless && tp.srcBits > 0) b.append(" · ").append(tp.srcBits).append(" bits");
        else if (!tp.lossless && tp.srcKbps > 0) b.append(" · ").append(tp.srcKbps).append(" kbit/s");
        if (tp.srcRate > 0) {
            String k = tp.srcRate % 1000 == 0 ? String.valueOf(tp.srcRate / 1000)
                    : String.format(java.util.Locale.FRANCE, "%.1f", tp.srcRate / 1000f);
            b.append(" · ").append(k).append(" kHz");
        }
        if (tp.srcChannels == 1) b.append(" · mono");
        else if (tp.srcChannels > 2) b.append(" · ").append(tp.srcChannels).append(" canaux");
        return b.toString();
    }

    private void refreshInfoChips() {
        Tape tp = engine.tape();
        // la qualité ne change qu'avec la bande (ou quand son décodage livre le format)
        if (tp == qualityTape && tp != null && !lastQuality.isEmpty()) tp = null;
        else qualityTape = tp;
        String q = tp == null ? lastQuality : tp.track == player.current() ? quality(tp) : "";
        if (!q.equals(lastQuality)) {
            lastQuality = q;
            qualityView.setText(q);
            qualityView.setVisibility(q.isEmpty() ? View.GONE : View.VISIBLE);
            boolean hi = tp != null && tp.lossless && (tp.srcRate > 48000 || tp.srcBits > 16);
            hiResView.setVisibility(hi ? View.VISIBLE : View.GONE);
        }
        String dj = player.dj >= 0 ? "DJ · " + DJ.NAMES[player.dj] : "";
        if (!dj.equals(lastDj)) {
            lastDj = dj;
            djView.setText(dj);
            djView.setVisibility(dj.isEmpty() ? View.GONE : View.VISIBLE);
        }
        if (djAccent != Style.accent && djView.getVisibility() == View.VISIBLE) {
            djAccent = Style.accent;
            djView.setTextColor(Style.accent);
            djView.setBackground(Style.round(Style.alpha(Style.accent, 0x26), dp(8)));
        } else if (djView.getVisibility() != View.VISIBLE) djAccent = 0;
    }

    /** Ouvre la bibliothèque sur l'album du morceau. */
    private boolean openAlbumOf(Track t) {
        if (t == null || !library.openAlbum(t)) return false;
        revealLibrary();
        return true;
    }

    private void refreshNowPlaying() {
        refreshInfoChips();
        refreshLike();
        if (player.version == lastVersion) return;
        lastVersion = player.version;
        Track t = player.current();
        backdrop.setImage(player.backdrop, player.palette);
        disc.invalidate();
        if (t == null) {
            titleView.setText("Rien en lecture");
            artistView.setText("Choisissez un album dans la bibliothèque");
            contextView.setText("Spin");
            return;
        }
        if (!t.title.contentEquals(titleView.getText())) titleView.setText(t.title);
        artistView.setText(t.artist != null && !t.artist.isEmpty() ? t.artist : "Artiste inconnu");
        String src = t.kind == Track.JELLYFIN ? "Jellyfin" : t.kind == Track.PLEX ? "Plex" : null;
        String alb = t.album != null && !t.album.isEmpty() ? t.album : null;
        contextView.setText(alb != null ? alb + (src != null ? "  ·  " + src : "") : src != null ? src : "Mes fichiers");
    }

    // ---------- bibliothèque ----------
    private void openLibrary(int tab) {
        // bibliothèque vide : on commence par choisir un dossier
        if (tab < 0 && Library.all(this).isEmpty() && Library.folders(this).isEmpty() && !Jellyfin.connected(this) && !Plex.connected(this)) tab = LibraryPanel.T_SOURCES;
        // les sources ne s'ouvrent que sur demande : le bouton bibliothèque revient à l'accueil
        else if (tab < 0 && library.tab() == LibraryPanel.T_SOURCES) tab = LibraryPanel.T_HOME;
        Servers.refresh(this, false, library::indexChanged);
        if (tab >= 0 && tab != library.tab()) library.showTab(tab);
        else library.refresh();
        revealLibrary();
    }

    private boolean playerHidden;
    private View playerRoot;

    /** Lecteur caché sous la bibliothèque ouverte : ni dessin, ni composition. */
    private void showPlayer(boolean show) {
        if (library.getVisibility() != View.VISIBLE) show = true;
        playerHidden = !show;
        int v = show ? View.VISIBLE : View.INVISIBLE;
        backdrop.setVisibility(v);
        if (playerRoot != null) playerRoot.setVisibility(v);
        if (show) { disc.invalidate(); backdrop.invalidate(); wave.invalidate(); }
    }

    private void revealLibrary() {
        if (library.getVisibility() != View.VISIBLE) {
            library.setVisibility(View.VISIBLE);
            library.setTranslationY(dp(60));
            library.setAlpha(0f);
            library.animate().translationY(0).alpha(1f).setDuration(260)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator(2f)).withEndAction(() -> showPlayer(false)).start();
        }
        library.tick();
        library.revealTab();
    }

    @Override
    public void close() {
        if (library.getVisibility() != View.VISIBLE) return;
        showPlayer(true);
        library.animate().translationY(dp(60)).alpha(0f).setDuration(200)
                .setInterpolator(new android.view.animation.AccelerateInterpolator(1.5f))
                .withEndAction(() -> library.setVisibility(View.GONE)).start();
    }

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
        player.busy = "Analyse";
        new Thread(() -> {
            Library.scan(this, (n, name) -> player.busy = "Analyse · " + n);
            getSharedPreferences("spin", MODE_PRIVATE).edit().putInt("libVersion", 2).apply();
            int n = Library.all(this).size();
            h.post(() -> {
                player.busy = null;
                toast(Library.count(n) + " dans la bibliothèque");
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
            library.showTab(LibraryPanel.T_SOURCES);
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
        playBtn.setPlaying(player.playing());
        shufBtn.setActive(player.shuffle);
        repBtn.setActive(player.repeat != Player.REPEAT_OFF);
        repBtn.setIcon(player.repeat == Player.REPEAT_ONE ? R.drawable.ic_repeat_one : R.drawable.ic_repeat);
        revBtn.setActive(engine.reverse);
        fxBtn.setActive(engine.fxWow + engine.fxFlutter + engine.fxSat + engine.fxHiss + engine.fxLofi + engine.fxCrackle > 0.01f);
        boolean has = !player.queue().isEmpty();
        prevBtn.setEnabled(has);
        nextBtn.setEnabled(has);
        if (engine.speed != lastSpeed) {
            lastSpeed = engine.speed;
            speedPill.setText(String.format(Locale.FRANCE, "%.2f×", engine.speed));
        }
        boolean odd = Math.abs(engine.speed - 1f) > 0.004f;
        speedPill.setTextColor(odd ? Style.accent : Style.TEXT2);
    }

    /** Cran suivant ; après 2× on revient à 0,5×. */
    private void changeSpeed() {
        float sp = engine.speed, next = SPEEDS[0];
        for (float v : SPEEDS) if (v > sp + 0.001f) { next = v; break; }
        engine.speed = next;
    }

    /** Toucher = cran suivant ; glisser à gauche/droite = vitesse continue ; appui long = 1×. */
    @SuppressWarnings("ClickableViewAccessibility")
    private void varispeed(TextView k) {
        k.setOnClickListener(v -> changeSpeed());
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

    /** Pleurage, scintillement, saturation, souffle, lo-fi, moteur, craquements. */
    private static final Profile[] PROFILES = {
            new Profile("Neuf", 0f, 0f, 0f, 0f, 0f, 0.05f, 0f),
            new Profile("Vinyle", 0.05f, 0.03f, 0.15f, 0f, 0.08f, 0.45f, 0.3f),
            new Profile("Vinyle usé", 0.18f, 0.08f, 0.25f, 0f, 0.3f, 0.5f, 0.65f),
            new Profile("78 tours", 0.3f, 0.12f, 0.45f, 0.1f, 0.72f, 0.4f, 1f),
            new Profile("Studio", 0.04f, 0.05f, 0.45f, 0.08f, 0.04f, 0.3f, 0f),
            new Profile("Cassette", 0.35f, 0.25f, 0.3f, 0.3f, 0.3f, 0.3f, 0f),
            new Profile("Baladeur", 0.55f, 0.35f, 0.2f, 0.35f, 0.4f, 0.25f, 0f),
            new Profile("Radio", 0.1f, 0.3f, 0.6f, 0.25f, 0.75f, 0.2f, 0f),
            new Profile("Lo-fi", 0.45f, 0.15f, 0.25f, 0.35f, 0.6f, 0.35f, 0.15f),
            new Profile("Grenier", 0.85f, 0.45f, 0.35f, 0.5f, 0.55f, 0.8f, 0.4f),
    };
    private final KnobView[] fxKnobs = new KnobView[7];
    private final List<TextView> chips = new ArrayList<>();

    private View buildFxPanel() {
        LinearLayout pnl = new LinearLayout(this);
        pnl.setOrientation(LinearLayout.VERTICAL);
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setColor(Style.SURFACE);
        float r = dp(28);
        bg.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        pnl.setBackground(bg);
        pnl.setElevation(dp(16));
        pnl.setClickable(true);

        View handle = new View(this);
        handle.setBackground(Style.round(0x33FFFFFF, dp(2)));
        LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(dp(36), dp(4));
        hl.gravity = Gravity.CENTER_HORIZONTAL;
        hl.bottomMargin = dp(12);
        pnl.addView(handle, hl);

        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView t = new TextView(this);
        t.setText("Couleur du son");
        t.setTextSize(20);
        t.setTypeface(Style.bold());
        t.setTextColor(Style.TEXT);
        t.setPadding(dp(4), 0, 0, 0);
        head.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        IconButton close = new IconButton(this, R.drawable.ic_close, 22, "Fermer");
        close.setColor(Style.TEXT2);
        close.setOnClickListener(v -> showFx(false));
        head.addView(close, new LinearLayout.LayoutParams(dp(44), dp(44)));
        pnl.addView(head);

        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        hs.setOverScrollMode(View.OVER_SCROLL_NEVER);
        LinearLayout chipRow = new LinearLayout(this);
        chipRow.setGravity(Gravity.CENTER_VERTICAL);
        for (Profile pr : PROFILES) {
            TextView c = new TextView(this);
            c.setText(pr.name);
            c.setTextSize(14);
            c.setTypeface(Style.medium());
            c.setGravity(Gravity.CENTER);
            c.setPadding(dp(16), 0, dp(16), 0);
            c.setOnClickListener(v -> applyProfile(pr));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, dp(36));
            lp.rightMargin = dp(8);
            chipRow.addView(c, lp);
            chips.add(c);
        }
        hs.addView(chipRow, new FrameLayout.LayoutParams(-2, -1));
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(-1, dp(40));
        cl.topMargin = dp(8);
        cl.bottomMargin = dp(12);
        pnl.addView(hs, cl);

        fxKnobs[0] = new KnobView(this, "Pleurage", 0, 1, 0, engine.fxWow).format(this::pct).onChange(v -> { engine.fxWow = v; fxChanged(); });
        fxKnobs[1] = new KnobView(this, "Scintil.", 0, 1, 0, engine.fxFlutter).format(this::pct).onChange(v -> { engine.fxFlutter = v; fxChanged(); });
        fxKnobs[2] = new KnobView(this, "Saturation", 0, 1, 0, engine.fxSat).format(this::pct).onChange(v -> { engine.fxSat = v; fxChanged(); });
        fxKnobs[3] = new KnobView(this, "Souffle", 0, 1, 0, engine.fxHiss).format(this::pct).onChange(v -> { engine.fxHiss = v; fxChanged(); });
        fxKnobs[4] = new KnobView(this, "Lo-fi", 0, 1, 0, engine.fxLofi).format(this::pct).onChange(v -> { engine.fxLofi = v; fxChanged(); });
        fxKnobs[5] = new KnobView(this, "Moteur", 0, 1, 0.05f, engine.fxMotor)
                .format(v -> String.format(Locale.ROOT, "%.2f s", 0.006 + v * 0.9)).onChange(v -> { engine.fxMotor = v; fxChanged(); });
        fxKnobs[6] = new KnobView(this, "Craquem.", 0, 1, 0, engine.fxCrackle).format(this::pct).onChange(v -> { engine.fxCrackle = v; fxChanged(); });
        KnobView meca = new KnobView(this, "Méca", 0, 1, 0.25f, engine.meca).format(this::pct)
                .onChange(v -> { engine.meca = v; player.saveSettings(); });
        LinearLayout k1 = new LinearLayout(this);
        for (int i = 0; i < 4; i++) addKnob(k1, fxKnobs[i]);
        pnl.addView(k1, new LinearLayout.LayoutParams(-1, dp(92)));
        LinearLayout k2 = new LinearLayout(this);
        k2.setGravity(Gravity.CENTER_HORIZONTAL);
        k2.setWeightSum(4);
        addKnob(k2, fxKnobs[4]);
        addKnob(k2, fxKnobs[5]);
        addKnob(k2, fxKnobs[6]);
        addKnob(k2, meca);
        LinearLayout.LayoutParams k2l = new LinearLayout.LayoutParams(-1, dp(92));
        k2l.topMargin = dp(8);
        pnl.addView(k2, k2l);

        TextView foot = new TextView(this);
        foot.setText("Glissez une molette vers le haut ou le bas, double-touchez pour la remettre à zéro. Vinyle : craquements, poussière et bruit du sillon. Moteur : démarrage et arrêt de la platine. Méca : bruit du disque sous le doigt.");
        foot.setTextSize(12);
        foot.setLineSpacing(0, 1.15f);
        foot.setTextColor(Style.TEXT3);
        foot.setGravity(Gravity.CENTER);
        foot.setPadding(dp(8), dp(16), dp(8), 0);
        pnl.addView(foot, new LinearLayout.LayoutParams(-1, -2));
        refreshChips();
        return pnl;
    }

    private void showFx(boolean show) {
        if (show == (fxSheet.getVisibility() == View.VISIBLE)) return;
        if (show) {
            refreshChips();
            scrim.setVisibility(View.VISIBLE);
            scrim.setAlpha(0f);
            scrim.animate().alpha(1f).setDuration(220).start();
            fxSheet.setVisibility(View.VISIBLE);
            fxSheet.setTranslationY(dp(500));
            fxSheet.animate().translationY(0).setDuration(320)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator(2.2f)).start();
        } else {
            scrim.animate().alpha(0f).setDuration(200).withEndAction(() -> scrim.setVisibility(View.GONE)).start();
            fxSheet.animate().translationY(fxSheet.getHeight() + dp(20)).setDuration(220)
                    .setInterpolator(new android.view.animation.AccelerateInterpolator(1.5f))
                    .withEndAction(() -> fxSheet.setVisibility(View.GONE)).start();
        }
    }

    private String pct(float v) { return Math.round(v * 100) + " %"; }

    private void addKnob(LinearLayout row, KnobView k) {
        row.addView(k, new LinearLayout.LayoutParams(0, -1, 1));
    }

    private float[] currentFx() {
        return new float[]{engine.fxWow, engine.fxFlutter, engine.fxSat, engine.fxHiss, engine.fxLofi, engine.fxMotor, engine.fxCrackle};
    }

    private void fxChanged() {
        player.saveSettings();
        refreshChips();
    }

    private void applyProfile(Profile pr) {
        engine.fxWow = pr.v[0]; engine.fxFlutter = pr.v[1]; engine.fxSat = pr.v[2];
        engine.fxHiss = pr.v[3]; engine.fxLofi = pr.v[4]; engine.fxMotor = pr.v[5]; engine.fxCrackle = pr.v[6];
        for (int i = 0; i < 7; i++) fxKnobs[i].setValue(pr.v[i]);
        fxChanged();
    }

    private void refreshChips() {
        float[] cur = currentFx();
        for (int i = 0; i < chips.size(); i++) {
            boolean on = true;
            for (int k = 0; k < 7; k++) if (Math.abs(cur[k] - PROFILES[i].v[k]) > 0.005f) { on = false; break; }
            TextView c = chips.get(i);
            c.setBackground(Style.ripple(on ? Style.round(Style.accent, dp(18)) : Style.round(Style.SURFACE3, dp(18)), dp(18)));
            c.setTextColor(on ? Style.onAccent(Style.accent) : Style.TEXT);
        }
    }

    // ---------- menu ----------
    @Override
    public void showMenu() {
        new Sheet(this)
                .title("Spin", "Version " + appVersion())
                .add(R.drawable.ic_library, "Bibliothèque", () -> openLibrary(-1))
                .add(R.drawable.ic_server, "Sources de musique", sourcesSummary(), () -> openLibrary(LibraryPanel.T_SOURCES))
                .add(R.drawable.ic_tune, "Couleur du son", "Vinyle, cassette, radio, lo-fi…", () -> showFx(true))
                .add(R.drawable.ic_dj, "Lancer un DJ", player.dj >= 0 ? "En cours : " + DJ.NAMES[player.dj] : "Il choisit les morceaux pour vous", () -> library.djMenu(player.current()))
                .add(R.drawable.ic_palette, "Fond", Style.BACKDROP_NAMES[Style.backdropMode(this)], this::showBackdrops)
                .add(R.drawable.ic_album, "Vinyle", Style.VINYL_NAMES[Style.vinylMode(this)], this::showVinyls)
                .add(R.drawable.ic_palette, "Couleur d'accent", Style.ACCENT_NAMES[Style.accentMode(this)], this::showAccents)
                .addIf(BuildConfig.SELF_UPDATE, R.drawable.ic_update, "Rechercher une mise à jour", null, () -> checkUpdates(true))
                .show();
    }

    private String sourcesSummary() {
        List<String> l = new ArrayList<>();
        int f = Library.folders(this).size();
        if (f > 0) l.add(f + (f > 1 ? " dossiers" : " dossier"));
        if (Jellyfin.connected(this)) l.add("Jellyfin");
        if (Plex.connected(this)) l.add("Plex");
        return l.isEmpty() ? "Dossiers, Jellyfin, Plex" : android.text.TextUtils.join(" · ", l);
    }

    private void showVinyls() {
        Track t = player.current();
        Sheet sh = new Sheet(this).title("Vinyle", "La matière du disque, pour tous les albums");
        if (t != null && t.album != null && !t.album.isEmpty()) {
            boolean own = Style.hasAlbumVinyl(this, t);
            sh.add(R.drawable.ic_album, "Pour « " + t.album + " » seulement…",
                    own ? Style.VINYL_NAMES[Style.vinylFor(this, t)] : "Comme les autres albums", () -> showAlbumVinyl(this, t, disc));
        }
        int cur = Style.vinylMode(this);
        int acc = Style.targetAccent(this, player.coverAccent);
        int[] sw = Style.vinylSwatches(acc);
        for (int i = 0; i < Style.VINYL_NAMES.length; i++) {
            final int which = i;
            sh.swatch(sw[i], Style.VINYL_NAMES[i], i == cur, () -> { Style.setVinylMode(this, which); disc.invalidate(); });
        }
        sh.show();
    }

    /** Choix de la matière pour un seul album (aussi depuis la bibliothèque). */
    static void showAlbumVinyl(android.content.Context c, Track t, View refresh) {
        Sheet sh = new Sheet(c).title("Vinyle de « " + t.album + " »", "Seulement pour cet album");
        boolean own = Style.hasAlbumVinyl(c, t);
        int cur = Style.vinylFor(c, t);
        sh.add(R.drawable.ic_refresh, "Comme les autres albums", Style.VINYL_NAMES[Style.vinylMode(c)] + (own ? "" : "  ✓"),
                () -> { Style.setVinylForAlbum(c, t.albumKey(), -1); if (refresh != null) refresh.invalidate(); });
        int acc = Style.accent;
        int[] sw = Style.vinylSwatches(acc);
        for (int i = 0; i < Style.VINYL_NAMES.length; i++) {
            final int which = i;
            sh.swatch(sw[i], Style.VINYL_NAMES[i], own && i == cur, () -> { Style.setVinylForAlbum(c, t.albumKey(), which); if (refresh != null) refresh.invalidate(); });
        }
        sh.show();
    }

    private void showBackdrops() {
        Sheet sh = new Sheet(this).title("Fond", "Derrière le lecteur, tiré de la pochette");
        int cur = Style.backdropMode(this);
        for (int i = 0; i < Style.BACKDROP_NAMES.length; i++) {
            final int which = i;
            sh.add(i == 0 ? R.drawable.ic_palette : R.drawable.ic_album, Style.BACKDROP_NAMES[i] + (i == cur ? "  ✓" : ""),
                    Style.BACKDROP_DESCS[i], () -> { Style.setBackdropMode(this, which); backdrop.invalidate(); });
        }
        sh.show();
    }

    private void showAccents() {
        Sheet sh = new Sheet(this).title("Couleur d'accent", "Celle des boutons, de l'onde et du cadran");
        int cur = Style.accentMode(this);
        for (int i = 0; i < Style.ACCENTS.length; i++) {
            final int which = i;
            int sw = i == 0 ? Style.paletteColor(0, 0) : i == 7 ? Style.paletteColor(1, 0) : i == 8 ? Style.paletteColor(2, 0) : Style.ACCENTS[i];
            sh.swatch(sw, Style.ACCENT_NAMES[i], i == cur, () -> {
                Style.setAccentMode(this, which);
                library.refresh();
            });
        }
        sh.show();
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
        player.busy = "Mise à jour 0 %";
        new Thread(() -> {
            try {
                Updater.downloadAndInstall(this, r, f -> player.busy = "Mise à jour " + Math.round(f * 100) + " %");
                player.busy = "Installation";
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
    @Override
    public void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }

    private long backAt;

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() { handleBack(); }   // Android 12 et avant

    private void handleBack() {
        if (library.getVisibility() == View.VISIBLE) { library.back(); return; }
        if (fxSheet.getVisibility() == View.VISIBLE) { showFx(false); return; }
        // pas de sortie par accident : il faut appuyer deux fois
        long now = System.currentTimeMillis();
        if (now - backAt > 2000) { backAt = now; toast("Appuyez encore sur Retour pour quitter Spin"); return; }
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
