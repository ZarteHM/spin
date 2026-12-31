package com.spin.player;

import android.Manifest;
import android.app.Activity;
import android.app.Dialog;
import android.content.ClipData;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity implements LibraryPanel.Host, Sheet.Stage {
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
    private IconButton shufBtn, repBtn, revBtn, lyBtn, fxBtn, queueBtn, prevBtn, nextBtn;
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
            refreshStates();
            refreshKeys();
            refreshLyrics();
            // la bibliothèque couvre le lecteur : on ne redessine rien dessous
            if (!playerHidden) wave.refresh();
            if (!playerHidden || two) {   // deux écrans : rien ne couvre le disque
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
        dual = new DualScreen(this, new DualScreen.Host() {
            @Override public ViewGroup floor() { return floorView(); }
            @Override public void twoScreens(boolean on) { setTwoScreens(on); }
            @Override public boolean front() { return resumed; }
        });
        // un écran du bas attend : tout de suite en paysage, sans passer par le portrait
        if (dual.expected()) setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE);
        dp = getResources().getDisplayMetrics().density;
        getWindow().setStatusBarColor(0);
        getWindow().setNavigationBarColor(0);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);

        player = Player.init(this);
        player.ready();
        engine = player.engine;
        lastSkipped = player.skipped;
        Style.setAccent(this, Style.targetAccent(this, player.coverAccent));

        frame = new TopFrame(this);
        // le fond peint déjà tout l'écran : ni fond de fenêtre ni fond de cadre en dessous (deux couches de moins par image)
        getWindow().setBackgroundDrawable(null);
        backdrop = new BackdropView(this);
        // le fond change lentement : rendu dans sa propre texture, recomposé tel quel quand seul le disque bouge
        backdrop.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        frame.addView(backdrop, new FrameLayout.LayoutParams(-1, -1));

        // la colonne choisit sa disposition d'après la place qui reste au disque (B2)
        LinearLayout root = new PlayerColumn(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setClipToPadding(false);

        // barre du haut : bibliothèque, contexte, menu
        LinearLayout top = topBar = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(dp(8), 0, dp(8), 0);
        IconButton down = new IconButton(this, R.drawable.ic_library, 24, "Bibliothèque");
        down.setOnClickListener(v -> openLibraryFromPlayer());
        top.addView(down, new LinearLayout.LayoutParams(dp(48), dp(48)));
        LinearLayout ctx = new LinearLayout(this);
        ctx.setOrientation(LinearLayout.VERTICAL);
        ctx.setGravity(Gravity.CENTER);
        TextView lbl = stateView = new TextView(this);
        // « EN LECTURE », « EN PAUSE », « FIN DE LA FILE » : suit l'état (refreshStates)
        lbl.setVisibility(View.INVISIBLE);   // place gardée : la barre ne grandit pas quand un morceau arrive
        lbl.setTextSize(10.5f);
        lbl.setSingleLine(true);
        lbl.setEllipsize(TextUtils.TruncateAt.END);
        lbl.setLetterSpacing(0.18f);
        lbl.setTypeface(Style.medium());
        lbl.setTextColor(Style.TEXT2);
        lbl.setShadowLayer(4 * dp, 0, dp, Style.SHADOW);
        lbl.setGravity(Gravity.CENTER);
        ctx.addView(lbl, new LinearLayout.LayoutParams(-2, -2));
        contextView = new TextView(this);
        contextView.setTextSize(13);
        contextView.setTypeface(Style.medium());
        contextView.setTextColor(Style.TEXT);
        contextView.setShadowLayer(4 * dp, 0, dp, Style.SHADOW);
        contextView.setSingleLine(true);
        contextView.setEllipsize(TextUtils.TruncateAt.END);
        contextView.setGravity(Gravity.CENTER);
        ctx.addView(contextView, new LinearLayout.LayoutParams(-2, -2));
        ctx.setOnClickListener(v -> { if (!openAlbumOf(player.current())) openLibrary(-1); });
        contextBox = ctx;
        top.addView(ctx, new LinearLayout.LayoutParams(0, -2, 1));
        // deux écrans : l'état et l'album sont en haut ; ici, seulement le mot du premier Retour
        quitView = new TextView(this);
        quitView.setText(QUIT);
        quitView.setMaxLines(1);
        quitView.setTypeface(Style.medium());
        quitView.setTextColor(Style.TEXT);
        quitView.setGravity(Gravity.CENTER);
        int max = Math.max(9, Math.round(14 * getResources().getConfiguration().fontScale));
        quitView.setAutoSizeTextTypeUniformWithConfiguration(8, max, 1, android.util.TypedValue.COMPLEX_UNIT_DIP);
        quitView.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        quitView.setVisibility(View.GONE);
        top.addView(quitView, new LinearLayout.LayoutParams(0, dp(48), 1));
        IconButton more = new IconButton(this, R.drawable.ic_more, 24, "Menu de Spin v" + appVersion());
        more.setOnClickListener(v -> showMenu());
        top.addView(more, new LinearLayout.LayoutParams(dp(48), dp(48)));
        top.setMinimumHeight(dp(48));   // minimum et non hauteur fixe : grande police
        root.addView(top, new LinearLayout.LayoutParams(-1, -2));

        // place en trop (grands écrans) : au-dessus du disque, la colonne reste en bas ; sans disque, le reste se centre
        spaceTop = new View(this);
        root.addView(spaceTop, new LinearLayout.LayoutParams(-1, 0, 1));
        // le disque, dans un carré posé par applyLayout (largeur − 2 × 12 dp) ;
        // quand la place manque, ⌄ et ⋮ viennent dans ses coins (la barre du haut se pose sur le disque)
        FrameLayout box = discBox = new FrameLayout(this);
        disc = new DiscView(this, engine, this::play);
        box.addView(disc, new FrameLayout.LayoutParams(-1, -1));
        cornerLib = new IconButton(this, R.drawable.ic_library, 24, "Bibliothèque");
        cornerLib.setShadow(true);
        cornerLib.setOnClickListener(v -> openLibraryFromPlayer());
        cornerLib.setVisibility(View.GONE);
        box.addView(cornerLib, new FrameLayout.LayoutParams(dp(48), dp(48), Gravity.TOP | Gravity.START));
        cornerMore = new IconButton(this, R.drawable.ic_more, 24, "Menu de Spin v" + appVersion());
        cornerMore.setShadow(true);
        cornerMore.setOnClickListener(v -> showMenu());
        cornerMore.setVisibility(View.GONE);
        box.addView(cornerMore, new FrameLayout.LayoutParams(dp(48), dp(48), Gravity.TOP | Gravity.END));
        LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(-1, 0);
        dl.gravity = Gravity.CENTER_HORIZONTAL;
        root.addView(box, dl);

        // titre et artiste
        // glisser vers le haut sur ce bloc ouvre la bibliothèque (ni le disque, ni l'onde, ni les commandes)
        LinearLayout info = new SwipeUpBlock(this);
        info.setOrientation(LinearLayout.VERTICAL);
        info.setPadding(dp(28), dp(8), dp(28), 0);   // écart disque / titre : posé par applyLayout
        titleView = new TextView(this);
        titleView.setTextSize(23);
        titleView.setTypeface(Style.bold());
        titleView.setTextColor(Style.TEXT);
        titleView.setSingleLine(true);
        titleView.setEllipsize(TextUtils.TruncateAt.MARQUEE);
        titleView.setMarqueeRepeatLimit(-1);
        titleView.setHorizontalFadingEdgeEnabled(true);
        titleView.setSelected(true);
        // touchable sur toute la hauteur de la rangée (48 dp, comme le cœur) : la rangée ne grandit pas
        titleView.setMinHeight(dp(48));
        titleView.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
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
        // toute la ligne est touchable, sur 48 dp ; elle partage sa ligne avec les pastilles (ajoutée plus bas)
        artistView.setMinHeight(dp(48));
        artistView.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        // titre → l'album, artiste → sa page
        titleView.setOnClickListener(v -> { if (!openAlbumOf(player.current())) openLibrary(LibraryPanel.T_QUEUE); });
        artistView.setOnClickListener(v -> {
            Track t = player.current();
            if (t != null && library.openArtist(t.artist)) revealLibrary();
        });
        titleView.setBackground(Style.ripple(null, dp(8)));
        artistView.setBackground(Style.ripple(null, dp(8)));
        // qualité du fichier et DJ en cours
        ChipRow chips = chipRow = new ChipRow(this);
        chips.setGravity(Gravity.CENTER_VERTICAL);
        // lecture à l'envers : signalée en premier, la toucher remet à l'endroit (même gabarit que la pastille DJ)
        revChip = chip(Style.TEXT, Style.SURFACE2);
        revChip.setText("◂ À rebours");
        revChip.setTextSize(12);
        revChip.setGravity(Gravity.CENTER);
        revChip.setMinHeight(dp(48));
        revChip.setMinWidth(dp(48));
        revChip.setContentDescription("Lecture à rebours : toucher pour remettre à l'endroit");
        revChip.setOnClickListener(v -> {
            v.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP);
            setReverse(false);
        });
        // artiste à gauche (poids 1, au moins 96 dp), puis À rebours, qualité, HI-RES, DJ, 6 dp entre eux
        chips.addView(artistView, new LinearLayout.LayoutParams(0, -1, 1));
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-2, -2);
        rl.leftMargin = dp(6);
        chips.addView(revChip, rl);
        qualityView = chip(Style.TEXT2, Style.SURFACE2);
        LinearLayout.LayoutParams ql = new LinearLayout.LayoutParams(-2, -2);
        ql.leftMargin = dp(6);
        chips.addView(qualityView, ql);
        hiResView = chip(0xFF101014, 0xFFE8C46A);
        hiResView.setText("HI-RES");
        hiResView.setTypeface(Style.black());
        hiResView.setLetterSpacing(0.08f);
        LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(-2, -2);
        hl.leftMargin = dp(6);
        chips.addView(hiResView, hl);
        djView = chip(Style.TEXT, Style.SURFACE2);
        // pastille DJ : dessin de 28 dp dans une vue de 48 dp
        djView.setTextSize(12);
        djView.setGravity(Gravity.CENTER);
        djView.setMinHeight(dp(48));
        djView.setMinWidth(dp(48));
        djView.setEllipsize(TextUtils.TruncateAt.END);   // si même à côté d'À rebours elle ne tient pas : « DJ · Plon… »
        djView.setOnClickListener(v -> new Sheet(this).title("DJ « " + DJ.NAMES[Math.max(0, player.dj)] + " »",
                        "Il prolonge la file tout seul, à partir de votre bibliothèque")
                .add(R.drawable.ic_dj, "Changer de DJ", () -> library.djMenu(player.current()))
                .add(R.drawable.ic_close, "Arrêter le DJ", () -> { player.stopDj(); toast("DJ arrêté"); })
                .show());
        LinearLayout.LayoutParams jl = new LinearLayout.LayoutParams(-2, -2);
        jl.leftMargin = dp(6);
        chips.addView(djView, jl);
        // hauteur réservée fixe (48 dp, plus à grande police) : une pastille qui arrive ne bouge pas le disque
        info.addView(chips, new LinearLayout.LayoutParams(-1, Math.max(dp(48), revChip.getLineHeight() + dp(32))));
        // sous la ligne artiste, seulement quand il y a lieu : les actions de fin de file, ou le bandeau d'erreur
        FrameLayout slot = new FrameLayout(this);
        endRow = new LinearLayout(this);
        endRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView replay = endPill("Rejouer la file", R.drawable.ic_refresh);
        replay.setOnClickListener(v -> {
            if (engine.reverse) setReverse(false);   // à l'envers, la file repartirait aussitôt à sa fin
            player.replay();
        });
        endRow.addView(replay, new LinearLayout.LayoutParams(-2, -2));
        TextView djGo = endPill("Lancer un DJ", R.drawable.ic_dj);
        djGo.setOnClickListener(v -> library.djMenu(player.current()));
        LinearLayout.LayoutParams gl = new LinearLayout.LayoutParams(-2, -2);
        gl.leftMargin = dp(8);
        endRow.addView(djGo, gl);
        endRow.setVisibility(View.GONE);
        endRow.setMinimumHeight(dp(48));
        slot.addView(endRow, new FrameLayout.LayoutParams(-1, -2));
        banner = new ErrorBanner(this);
        banner.setOnAction(this::bannerAction);
        slot.addView(banner, new FrameLayout.LayoutParams(-1, -2));
        slot.setVisibility(View.GONE);
        stateRow = slot;
        info.addView(slot, new LinearLayout.LayoutParams(-1, -2));
        root.addView(info, new LinearLayout.LayoutParams(-1, -2));
        infoBlock = info;

        // l'onde
        wave = new WaveSeekView(this, player);
        // hauteur et marge posées par applyLayout (68 dp au moins, plus à grande police)
        LinearLayout.LayoutParams wl = new LinearLayout.LayoutParams(-1, dp(68));
        wl.setMargins(dp(28), dp(8), dp(28), 0);
        root.addView(wave, wl);

        // transport
        LinearLayout tr = new LinearLayout(this);
        tr.setGravity(Gravity.CENTER);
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
        shufBtn.setColor(Style.TEXT2);
        repBtn.setColor(Style.TEXT2);
        tr.addView(shufBtn, new LinearLayout.LayoutParams(0, dp(56), 1));
        tr.addView(prevBtn, new LinearLayout.LayoutParams(0, dp(64), 1));
        // le bouton lecture déborde de sa place de PlayButton.HALO dp (marges négatives) : son halo n'est pas coupé
        LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(dp(96) + 2 * dp(PlayButton.HALO), dp(96) + 2 * dp(PlayButton.HALO));
        pl.setMargins(-dp(PlayButton.HALO), -dp(PlayButton.HALO), -dp(PlayButton.HALO), -dp(PlayButton.HALO));
        tr.addView(playBtn, pl);
        tr.addView(nextBtn, new LinearLayout.LayoutParams(0, dp(64), 1));
        tr.addView(repBtn, new LinearLayout.LayoutParams(0, dp(56), 1));
        // la rangée a la même marge en haut et en bas, rendue par des marges négatives : même place dans la colonne
        tr.setPadding(dp(16), dp(PlayButton.HALO), dp(16), dp(PlayButton.HALO));
        LinearLayout.LayoutParams trl = new LinearLayout.LayoutParams(-1, -2);
        trl.setMargins(0, -dp(PlayButton.HALO), 0, -dp(PlayButton.HALO));
        root.addView(tr, trl);

        // « À suivre » : seulement quand le disque garde toute sa place (étape 1 de applyLayout)
        nextRow = new LinearLayout(this);
        nextRow.setGravity(Gravity.CENTER);
        nextRow.setMinimumHeight(dp(48));
        nextRow.setPadding(dp(8), 0, dp(8), 0);
        nextRow.setBackground(Style.ripple(null, dp(12)));
        TextView nl = new TextView(this);
        nl.setText("À suivre");
        nl.setTextSize(13);
        nl.setTypeface(Style.medium());
        nl.setTextColor(Style.TEXT2);
        nl.setSingleLine(true);
        nextRow.addView(nl, new LinearLayout.LayoutParams(-2, -2));
        nextText = new TextView(this);
        nextText.setTextSize(13);
        nextText.setTypeface(Style.regular());
        nextText.setTextColor(Style.TEXT2);
        nextText.setSingleLine(true);
        nextText.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams ntl = new LinearLayout.LayoutParams(-2, -2);
        ntl.leftMargin = dp(5);
        nextRow.addView(nextText, ntl);
        nextRow.setOnClickListener(v -> openLibrary(LibraryPanel.T_QUEUE));
        nextRow.setVisibility(View.GONE);
        LinearLayout.LayoutParams nrl = new LinearLayout.LayoutParams(-1, -2);
        nrl.setMargins(dp(28), 0, dp(28), 0);
        root.addView(nextRow, nrl);
        spaceBottom = new View(this);
        spaceBottom.setVisibility(View.GONE);
        root.addView(spaceBottom, new LinearLayout.LayoutParams(-1, 0, 1));

        // vitesse, sens · effets, file, bibliothèque (le plus à droite : sous le pouce)
        LinearLayout bottom = new BottomRow(this);
        bottom.setGravity(Gravity.CENTER_VERTICAL);
        bottom.setPadding(dp(24), 0, dp(16), 0);
        speedPill = new TextView(this);
        speedPill.setTextSize(13);
        speedPill.setTypeface(Style.medium());
        speedPill.setFontFeatureSettings("tnum");
        speedPill.setGravity(Gravity.CENTER);
        // vue de 48 dp, pilule dessinée de 40 dp (4 dp de marge en haut et en bas)
        speedPill.setBackground(new android.graphics.drawable.InsetDrawable(
                Style.ripple(Style.round(Style.FILL, dp(20)), dp(20)), 0, dp(4), 0, dp(4)));
        speedPill.setPadding(dp(14), 0, dp(14), 0);   // après le fond : l'encart remplace les marges internes
        speedPill.setMinHeight(dp(48));
        speedPill.setMinWidth(dp(64));
        speedPill.setContentDescription("Vitesse : toucher pour changer, glisser pour régler, appui long pour revenir à 1");
        varispeed(speedPill);
        // Android 10+ : la pastille n'est pas prise par le geste Retour du bord gauche
        if (Build.VERSION.SDK_INT >= 29)
            speedPill.addOnLayoutChangeListener((v, l, t, r, btm, ol, ot, or, ob) ->
                    v.setSystemGestureExclusionRects(java.util.Collections.singletonList(new android.graphics.Rect(0, 0, r - l, btm - t))));
        LinearLayout.LayoutParams spl = new LinearLayout.LayoutParams(-2, -2);
        spl.rightMargin = dp(4);
        bottom.addView(speedPill, spl);
        revBtn = new IconButton(this, R.drawable.ic_reverse, 22, "Lecture à l'envers");
        revBtn.setOnClickListener(v -> setReverse(!engine.reverse));
        lyBtn = new IconButton(this, R.drawable.ic_lyrics, 22, "Afficher les paroles");
        lyBtn.setOnClickListener(v -> toggleLyrics());
        lyBtn.setOnLongClickListener(v -> { showLyricsMenu(); return true; });
        fxBtn = new IconButton(this, R.drawable.ic_tune, 22, "Couleur du son");
        fxBtn.setOnClickListener(v -> showFx(true));
        queueBtn = new IconButton(this, R.drawable.ic_queue, 22, "File d'attente");
        queueBtn.setOnClickListener(v -> openLibrary(LibraryPanel.T_QUEUE));
        IconButton libBtn = bottomLib = new IconButton(this, R.drawable.ic_library, 22, "Bibliothèque");
        libBtn.setOnClickListener(v -> openLibraryFromPlayer());
        // À l'envers reste près de la vitesse, loin de la file : plus d'inversion par erreur
        bottomKeys = new IconButton[]{revBtn, lyBtn, fxBtn, queueBtn, libBtn};
        for (IconButton ib : new IconButton[]{revBtn, null, lyBtn, fxBtn, queueBtn, libBtn}) {
            if (ib == null) { bottom.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1)); continue; }
            ib.setColor(Style.TEXT2);
            bottom.addView(ib, new LinearLayout.LayoutParams(dp(52), dp(52)));
        }
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(-1, -2);
        bl.setMargins(0, dp(4), 0, dp(12));
        root.addView(bottom, bl);
        bottomRow = bottom;

        frame.addView(root, new FrameLayout.LayoutParams(-1, -1));
        playerRoot = root;

        // le voile du milieu du fond se cale sur le haut du bloc titre (toutes dispositions, avec ou sans disque)
        View.OnLayoutChangeListener place = (v, l, t, r, btm, ol, ot, or, ob) -> {
            if (!two && !veilMove.isRunning()) backdrop.setContentTop(veilTop());
        };
        infoBlock.addOnLayoutChangeListener(place);

        // les paroles, à la place du disque (ou des infos, à deux écrans) ; TopFrame les place
        lyrics = new LyricsView(this, this::seekLyrics);
        lyrics.setVisibility(View.GONE);
        lyBox = new LyricsBox(this);
        lyBox.addView(lyrics);
        frame.addView(lyBox, new FrameLayout.LayoutParams(-1, -1));
        lyricsOn = getSharedPreferences("spin", MODE_PRIVATE).getBoolean("lyrics", false);
        nameLyrics();
        finder = new LyricsFinder(this);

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
            if (!two) applyInsets(insetTop, insetBottom);
            else topField.setKeyboard(Build.VERSION.SDK_INT >= 30 ? ins.isVisible(android.view.WindowInsets.Type.ime()) : insetBottom > dp(100));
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

    // ---------- deux écrans (deux-ecrans.md) : le vinyle en haut, tout ce qui se touche en bas ----------
    private DualScreen dual;
    /** Les commandes, la bibliothèque et les feuilles sont dans la fenêtre du bas. */
    private boolean two;
    private boolean started, resumed;
    private FrameLayout frame;
    /** Contenu de la fenêtre du bas, sa couche de feuilles et le champ du haut : créés au premier passage à deux écrans. */
    private DualScreen.Floor floor;
    private SheetLayer sheets;
    private TopField topField;
    private int floorTop, floorBottom;
    /** Dernier dialogue ouvert avec un seul écran. */
    private Dialog lastDialog;

    /** Infos du morceau, à droite du disque ; créées avec la fenêtre du bas. */
    private TopInfo info;

    /**
     * Cadre de l'activité ; avec deux écrans, il donne au disque un carré du plus petit côté, collé à gauche,
     * et le reste aux infos ; s'il reste moins de 240 dp de texte, pas d'infos et disque centré.
     */
    private final class TopFrame extends FrameLayout {
        TopFrame(android.content.Context c) { super(c); }

        /**
         * Paroles : à un écran, le carré du disque et la place en trop au-dessus ; à deux, la place des infos.
         * Posées ici, une fois la colonne placée.
         */
        @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
            super.onLayout(changed, l, t, r, b);
            if (lyrics.getVisibility() == View.GONE) return;
            if (two) {
                int x = discBox.getMeasuredWidth() + dp(8);
                lyBox.place(x, dp(20), Math.max(0, getWidth() - dp(28) - x), Math.max(0, getHeight() - dp(40)));
                return;
            }
            int top = lyricsTop();
            lyBox.place(dp(28), top, Math.max(0, getWidth() - dp(56)), Math.max(0, playerRoot.getTop() + infoBlock.getTop() - top));
            if (!veilMove.isRunning()) backdrop.setContentTop(veilTop());
        }

        @Override protected void onMeasure(int ws, int hs) {
            if (two) {
                int s = Math.min(MeasureSpec.getSize(ws), MeasureSpec.getSize(hs));
                size(discBox, Math.max(1, s), Math.max(1, s));
                // 8 + 20 dp d'écart avec le cadran (DiscView garde 20 dp de marge), 28 dp avec le bord
                boolean room = MeasureSpec.getSize(ws) - s - dp(36) >= dp(240);
                ((LayoutParams) discBox.getLayoutParams()).gravity = room ? Gravity.CENTER_VERTICAL | Gravity.LEFT : Gravity.CENTER;
                LayoutParams il = (LayoutParams) info.getLayoutParams();
                il.leftMargin = s + dp(8);
                il.rightMargin = dp(28);
                setShown(info, room);
                topRoom = room;
                backdrop.setSide(room ? s : 0);
            }
            super.onMeasure(ws, hs);
        }
    }

    private ViewGroup floorView() {
        if (floor != null) return floor;
        floor = new DualScreen.Floor(this, () -> { lastTouch = android.os.SystemClock.uptimeMillis(); dual.focusTop(); });
        sheets = new SheetLayer(this);
        floor.addView(sheets, new FrameLayout.LayoutParams(-1, -1));
        floor.setOnApplyWindowInsetsListener((v, ins) -> {
            floorTop = ins.getSystemWindowInsetTop();
            floorBottom = ins.getSystemWindowInsetBottom();
            if (two) applyInsets(floorTop, floorBottom);
            return ins.consumeSystemWindowInsets();
        });
        info = new TopInfo(this);
        topField = new TopField(this, () -> {
            sheets.setCover(topField.covers() ? () -> topField.close(false) : null);
            coverInfo();
            if (lyReady && !lyLeaving) lyrics.animate().alpha(topField.isOpen() ? 0f : 1f).setDuration(150).start();
        });
        frame.addView(topField, new FrameLayout.LayoutParams(-1, -1));
        return floor;
    }

    private void applyInsets(int top, int bottom) {
        playerRoot.setPadding(0, top + dp(4), 0, bottom);
        fxSheet.setPadding(dp(16), dp(8), dp(16), bottom + dp(16));
        library.setInsets(top, bottom);
        if (two) sheets.setInsetBottom(bottom);
        else backdrop.setInsetTop(top);
    }

    /** Déplace les vues d'une fenêtre à l'autre, sans rien recréer : même page, même défilement, même musique. */
    private void setTwoScreens(boolean on) {
        if (on == two) return;
        settle();
        if (on) {
            if (lastDialog != null && lastDialog.isShowing()) lastDialog.dismiss();
        } else {
            topField.drop();
            sheets.clear();
        }
        lastDialog = null;
        two = on;
        // elles reviennent tout de suite, à la taille de l'autre écran ; d'ici là, le disque ou les infos
        dropLyrics();
        screenShown = true;
        info.uncover();
        disc.setVisibility(View.VISIBLE);

        LinearLayout root = (LinearLayout) playerRoot;
        ViewGroup from = on ? frame : floor, to = on ? floor : frame;
        for (View v : new View[]{playerRoot, scrim, fxSheet, library}) from.removeView(v);
        ((ViewGroup) discBox.getParent()).removeView(discBox);
        FrameLayout slot = (FrameLayout) stateRow;
        if (on) {
            frame.addView(discBox, frame.indexOfChild(backdrop) + 1, new FrameLayout.LayoutParams(1, 1, Gravity.CENTER));
            frame.addView(info, frame.indexOfChild(discBox) + 1, new FrameLayout.LayoutParams(-1, -1));
            discBox.setVisibility(View.VISIBLE);
            cornerLib.setVisibility(View.GONE);
            cornerMore.setVisibility(View.GONE);
        } else {
            LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(-1, 0);
            dl.gravity = Gravity.CENTER_HORIZONTAL;
            root.addView(discBox, root.indexOfChild(spaceTop) + 1, dl);
            info.settle();   // aucun fondu à moitié fait
            frame.removeView(info);
            // ce que la disposition du bas a changé et que applyLayout ne règle pas
            slot.getLayoutParams().height = -2;
            chipRow.setVisibility(View.VISIBLE);
            ((LinearLayout.LayoutParams) ((View) playBtn.getParent()).getLayoutParams()).topMargin = -dp(PlayButton.HALO);
        }
        // en bas, l'emplacement réservé passe au-dessus du titre ; état, album et « À suivre » sont en haut
        ((ViewGroup) infoBlock).removeView(slot);
        ((ViewGroup) infoBlock).addView(slot, on ? 0 : -1);
        setShown(contextBox, !on);
        setShown(nextRow, !on);
        quitView.setVisibility(on ? View.INVISIBLE : View.GONE);
        chipRow.requestLayout();   // la qualité n'est montrée qu'à un endroit
        int slotGravity = on ? Gravity.CENTER_VERTICAL : Gravity.NO_GRAVITY;
        for (View v : new View[]{endRow, banner}) ((FrameLayout.LayoutParams) v.getLayoutParams()).gravity = slotGravity;
        // en bas, la couleur du son passe au-dessus de la bibliothèque ; les feuilles restent tout au-dessus
        int at = 0;
        for (View v : on ? new View[]{playerRoot, library, scrim, fxSheet} : new View[]{playerRoot, scrim, fxSheet, library})
            to.addView(v, on ? at++ : -1, v == fxSheet ? new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM) : new FrameLayout.LayoutParams(-1, -1));

        frame.removeView(lyBox);
        frame.addView(lyBox, frame.indexOfChild(on ? info : playerRoot) + 1, new FrameLayout.LayoutParams(-1, -1));

        banner.setLow(on);
        backdrop.setBare(on);
        library.setTwoScreens(on);
        layoutStep = -1;   // la colonne refait sa disposition
        lowStep = -1;
        infoVersion = -1;
        applyInsets(on ? floorTop : insetTop, on ? floorBottom : insetBottom);
        showPlayer(!libraryOpen);
        refreshStates();

        setRequestedOrientation(on ? ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE : ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
        hideBars(on);
        frame.requestLayout();
        frame.requestApplyInsets();
        // une autorisation est demandée par-dessus : la suite dépend de l'écran du bas
        if (started && !resumed) { if (on) wake(); else sleep(); }
    }

    /** Mène à leur terme les animations en cours avant de déplacer les vues. */
    private void settle() {
        disc.letGo();
        quitView.removeCallbacks(quitOff);
        quitView.setTag(null);
        veilMove.cancel();
        for (View v : new View[]{library, scrim, fxSheet, infoBlock, disc, lyrics, nextRow, nextText, endRow, stateView, quitView}) {
            v.animate().cancel();
            v.setAlpha(1f);
            v.setTranslationY(0);
        }
        nextRow.setTag(null);
        nextRow.setVisibility(View.INVISIBLE);
        nextText.setText(upNextText != null ? upNextText : "");
        endRow.setTag(null);
        endRow.setVisibility(View.INVISIBLE);
        if (stateText != null) stateView.setText(stateText);
        // couleur du son ouverte depuis la bibliothèque : les deux tiennent ensemble en bas ; en haut, elle se ferme
        if (fxBackToLibrary) { fxBackToLibrary = false; libraryOpen = true; }
        if (two) fxOpen = false;
        setShown(scrim, fxOpen);
        setShown(fxSheet, fxOpen);
        setShown(library, libraryOpen);
    }

    /** Écran du haut sans barres du système : elles reviennent en glissant depuis le bord. */
    @SuppressWarnings("deprecation")
    private void hideBars(boolean on) {
        View decor = getWindow().getDecorView();
        if (Build.VERSION.SDK_INT >= 30) {
            android.view.WindowInsetsController c = decor.getWindowInsetsController();
            if (c == null) return;
            c.setSystemBarsBehavior(android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            if (on) c.hide(android.view.WindowInsets.Type.systemBars());
            else c.show(android.view.WindowInsets.Type.systemBars());
            return;
        }
        int f = View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY;
        int cur = decor.getSystemUiVisibility();
        decor.setSystemUiVisibility(on ? cur | f : cur & ~f);
    }

    @Override public boolean covered() { return sheets != null && sheets.isOpen(); }

    @Override public SheetLayer sheets() {
        if (!two) return null;
        topField.close(false);   // un menu ouvert depuis les résultats : la saisie est finie
        return sheets;
    }

    @Override public void opened(Dialog d) { lastDialog = d; }

    @Override public void input(TopField.Ask a) {
        if (!two) return;
        dual.focusTop();
        topField.open(a);
    }

    @Override public void closeInput() { if (two) topField.close(false); }

    /** Étape de repli des commandes du bas (§4) : 0 normale, 5 la plus serrée ; -1 à refaire. */
    private int lowStep = -1;
    /** Le bandeau ou la fin de file occupent l'emplacement réservé ; le bandeau seul. */
    private boolean slotBusy, slotBanner;

    /**
     * Commandes de l'écran du bas : l'emplacement au-dessus du titre a une hauteur fixe, rien ne bouge quand son
     * contenu change ; si la hauteur manque (police, barres), on replie dans l'ordre jusqu'à ce que tout tienne.
     */
    private void applyLow(int k) {
        int gap = k >= 1 ? 0 : dp(8);
        lowStep = k;
        compactTop = false;
        setShown(topBar, true);
        setShown(spaceBottom, false);
        setArtistLine();
        infoBlock.setPadding(dp(28), 0, dp(28), 0);
        setShown(chipRow, k < 5 || !slotBanner);
        stateRow.getLayoutParams().height = Math.max(dp(60), banner.lowHeight());
        setShown(stateRow, k < 4 || slotBusy);
        float lh = wave.timeLineHeight();
        LinearLayout.LayoutParams wl = (LinearLayout.LayoutParams) wave.getLayoutParams();
        wl.height = k >= 2 ? Math.max(dp(48), Math.round(lh) + dp(34)) : Math.max(dp(72), Math.round(2 * lh) + dp(24));
        wl.topMargin = gap;
        boolean small = k >= 3;
        int pb = dp(small ? 72 : 80) + 2 * dp(PlayButton.HALO), pad = dp(PlayButton.HALO) + (small ? 0 : dp(4));
        size(playBtn, pb, pb);
        size(prevBtn, 0, dp(56));
        size(nextBtn, 0, dp(56));
        size(shufBtn, 0, dp(48));
        size(repBtn, 0, dp(48));
        View tr = (View) playBtn.getParent();
        tr.setPadding(dp(16), pad, dp(16), pad);
        ((LinearLayout.LayoutParams) tr.getLayoutParams()).topMargin = gap - dp(PlayButton.HALO);
        LinearLayout.LayoutParams bl = (LinearLayout.LayoutParams) bottomRow.getLayoutParams();
        bl.topMargin = gap;
        bl.bottomMargin = dp(8);
        for (IconButton ib : bottomKeys) size(ib, dp(48), dp(48));
    }

    /** « À suivre » a sa place : elle n'apparaît que s'il y a un morceau après. */
    private boolean nextShown() {
        return upNextText != null && !two && layoutStep == 1;
    }

    // infos de l'écran du haut : ce qui y est affiché, pour ne les refaire que si quelque chose a changé
    private int infoVersion = -1, infoDj;
    private Track infoNext;
    private String infoState, infoQuality;
    private boolean infoHiRes, infoOffline;

    /** Appelé à chaque tour ; ne crée rien tant que rien ne change. */
    private void refreshTopInfo() {
        Track t = player.current();
        Tape tp = engine.tape();
        boolean offline = t != null && (t.kind == Track.JELLYFIN || t.kind == Track.PLEX) && tp != null && tp.track == t && tp.offline;
        int dj = player.dj;
        if (infoVersion == player.version && infoNext == upNextTrack && infoState == stateText && infoQuality == lastQuality
                && infoHiRes == chipRow.wantHiRes && infoOffline == offline && infoDj == dj) return;
        infoVersion = player.version;
        infoNext = upNextTrack;
        infoState = stateText;
        infoQuality = lastQuality;
        infoHiRes = chipRow.wantHiRes;
        infoOffline = offline;
        infoDj = dj;
        TopInfo.Say s = new TopInfo.Say();
        if (t != null) {
            s.state = stateText;
            s.title = t.title;
            s.artist = artistLine;
            s.album = albumLine;
            s.quality = lastQuality.isEmpty() ? null : lastQuality;
            s.hiRes = infoHiRes && s.quality != null;
            s.source = (t.kind == Track.JELLYFIN ? "Jellyfin" : t.kind == Track.PLEX ? "Plex" : "Mes fichiers")
                    + (offline ? " · ↓" : "") + (dj >= 0 ? " · DJ " + DJ.NAMES[dj] : "");
            if (upNextTrack != null) {
                s.nextTitle = upNextTrack.title;
                s.nextArtist = upNextTrack.artist != null && !upNextTrack.artist.isEmpty() ? upNextTrack.artist : null;
            }
        }
        info.show(s);
    }

    /** L'accent glisse en douceur vers la couleur de la nouvelle pochette. */
    private void animateAccent() {
        int target = Style.targetAccent(this, player.coverAccent);
        int cur = Style.accent;
        if (cur == target) {
            // l'accent n'a pas bougé mais le mode a pu changer (Noir : encre blanche)
            int ink = Style.accentInk;
            Style.setAccent(this, cur);
            if (ink != Style.accentInk) invalidateAccent();
            return;
        }
        int next = Style.mix(cur, target, 0.14f);
        if (next == cur || Math.abs(android.graphics.Color.red(next) - android.graphics.Color.red(target))
                + Math.abs(android.graphics.Color.green(next) - android.graphics.Color.green(target))
                + Math.abs(android.graphics.Color.blue(next) - android.graphics.Color.blue(target)) < 6) next = target;
        Style.setAccent(this, next);
        invalidateAccent();
    }

    private void invalidateAccent() {
        disc.invalidate();
        playBtn.invalidate();
        backdrop.invalidate();
        if (two) floor.refresh();
        for (IconButton ib : new IconButton[]{shufBtn, repBtn, revBtn, lyBtn, fxBtn}) ib.invalidate();
    }

    private TextView qualityView, hiResView, djView, revChip;
    private int revAccent;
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
        boolean none = player.current() == null;   // file vidée : la qualité du dernier morceau s'en va avec lui
        String q = none ? "" : tp == null ? lastQuality : tp.track == player.current() ? quality(tp) : "";
        if (!q.equals(lastQuality)) {
            lastQuality = q;
            qualityView.setText(q);
            // la rangée décide de ce qui tient (qualité d'abord masquée, puis HI-RES)
            chipRow.wantQuality = !q.isEmpty();
            chipRow.wantHiRes = !none && tp != null && tp.lossless && (tp.srcRate > 48000 || tp.srcBits > 16);
            chipRow.requestLayout();
        }
        String dj = player.dj >= 0 ? "DJ · " + DJ.NAMES[player.dj] : "";
        if (!dj.equals(lastDj)) {
            lastDj = dj;
            djView.setText(dj);
            djView.setVisibility(dj.isEmpty() ? View.GONE : View.VISIBLE);
        }
        if (djAccent != Style.accentInk && djView.getVisibility() == View.VISIBLE) {
            djAccent = Style.accentInk;
            djView.setTextColor(Style.TEXT);   // texte blanc sur une teinte d'accent
            djView.setBackground(new android.graphics.drawable.InsetDrawable(
                    Style.ripple(Style.round(Style.alpha(Style.accentInk, 0x33), dp(14)), dp(14)), 0, dp(10), 0, dp(10)));
            djView.setPadding(dp(10), dp(16), dp(10), dp(16));   // 10 dp d'encart + 6 dp dans la pastille
        } else if (djView.getVisibility() != View.VISIBLE) djAccent = 0;
    }

    // ---------- états du lecteur : pause, fin de file, chargement, erreur ----------
    private TextView stateView;
    private LinearLayout endRow;
    private View stateRow, infoBlock;
    private ErrorBanner banner;
    private String stateText;
    /** Bande dont l'erreur a été traitée par l'action du bandeau : il ne revient pas pour elle. */
    private Tape bannerDone;
    /** Chargement en lecture : depuis quand, et pour quelle bande (15 s → « Chargement trop long »). */
    private long loadingSince;
    private Tape loadingTape, slowDone;
    private boolean lastEnded;
    private int lastSkipped;

    /** Pilule de fin de file : 40 dp dessinés dans une vue de 48 dp, style discret des pilules de la bibliothèque. */
    private TextView endPill(String text, int icon) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(14);
        t.setTypeface(Style.medium());
        t.setTextColor(Style.TEXT);
        t.setSingleLine(true);
        t.setGravity(Gravity.CENTER);
        t.setBackground(new android.graphics.drawable.InsetDrawable(
                Style.ripple(Style.round(Style.SURFACE2, dp(20)), dp(20)), 0, dp(4), 0, dp(4)));
        t.setPadding(dp(14), 0, dp(16), 0);   // après le fond : l'encart remplace les marges internes
        // vue de 48 dp (pilule visible de 40 dp dans l'encart), plus haute si la police grandit
        t.setMinHeight(Math.max(dp(48), t.getLineHeight() + dp(16)));
        android.graphics.drawable.Drawable ic = getDrawable(icon).mutate();
        ic.setTint(Style.TEXT);
        ic.setBounds(0, 0, dp(18), dp(18));
        t.setCompoundDrawables(ic, null, null, null);
        t.setCompoundDrawablePadding(dp(8));
        return t;
    }

    /** Fondu de 150 ms vers visible ou caché (la place reste réservée : rien ne bouge autour). */
    private static void fade(View v, boolean show) {
        boolean shown = v.getVisibility() == View.VISIBLE && v.getTag() == null;
        if (show == shown) return;
        v.animate().cancel();
        if (show) {
            v.setTag(null);
            if (v.getVisibility() != View.VISIBLE) { v.setAlpha(0f); v.setVisibility(View.VISIBLE); }
            v.animate().alpha(1f).setDuration(150).start();
        } else {
            v.setTag("sortie");
            v.animate().alpha(0f).setDuration(150).withEndAction(() -> {
                v.setVisibility(View.INVISIBLE);
                v.setTag(null);
            }).start();
        }
    }

    private void bannerAction(int a) {
        Tape t = engine.tape();
        bannerDone = t;
        slowDone = t;
        banner.hide();
        if (a == ErrorBanner.NEXT) { disc.stopSpin(); player.next(); }
        else if (a == ErrorBanner.SOURCES) openLibrary(LibraryPanel.T_SOURCES);   // Retour revient au lecteur
        else player.retry();
    }

    /** Étiquette du haut, fin de file, bandeau d'erreur et délai de chargement : appelé à chaque tour. */
    private void refreshStates() {
        if (engine.hitStart) { engine.hitStart = false; player.ended = true; }
        if (player.playing()) player.ended = false;
        Track cur = player.current();
        Tape tp = engine.tape();
        boolean ended = player.ended && cur != null;
        if (ended != lastEnded) { lastEnded = ended; refreshUpNext(); }   // « À suivre » vide en fin de file

        // chargement en lecture depuis 15 s : « Chargement trop long »
        boolean loading = player.playing() && tp != null && tp.error == null && (engine.starving || tp.decoded == 0);
        long now = android.os.SystemClock.uptimeMillis();
        if (!loading || tp != loadingTape) { loadingTape = loading ? tp : null; loadingSince = now; }
        if (!loading && slowDone == tp) slowDone = null;   // les données sont arrivées : un nouveau retard pourra se signaler
        boolean slow = loading && now - loadingSince >= 15000 && slowDone != tp
                || !player.playing() && player.stuck() && tp.error == null;   // voiture reliée : le service a déjà mis en pause

        // erreur de la bande en cours (classée par le décodeur), tant que son action n'a pas été faite
        boolean failed = !ended && tp != null && tp.error != null && tp.done && tp != bannerDone;   // la fin de file remplace le bandeau
        banner.refreshInk();
        if (failed) banner.show(tp.fail, cur);
        else if (slow) banner.show(ErrorBanner.SLOW, cur);
        else banner.hide();
        if (tp != bannerDone) bannerDone = null;   // autre bande (Réessayer, autre morceau) : le bandeau pourra revenir
        boolean bannerUp = failed || slow;
        wave.setErrorShown(bannerUp);
        wave.setEnded(ended && !bannerUp);

        // étiquette : EN LECTURE, EN PAUSE, FIN DE LA FILE ; masquée sans morceau ou pendant une erreur (le bandeau parle) ;
        // fondu enchaîné de 150 ms
        String s = cur == null || bannerUp ? null : ended ? "FIN DE LA FILE" : player.playing() ? "EN LECTURE" : "EN PAUSE";
        if (!java.util.Objects.equals(s, stateText)) {
            boolean first = stateText == null;
            stateText = s;
            stateView.animate().cancel();
            boolean hidden = compactTop || two;   // deux écrans : dit en haut
            if (s == null || hidden) {
                // sans morceau : masquée, place gardée ; disposition compacte : pas d'étiquette du tout
                stateView.setText(s != null ? s : "");
                stateView.setAlpha(1f);
                stateView.setVisibility(hidden ? View.GONE : View.INVISIBLE);
            } else if (first || stateView.getVisibility() != View.VISIBLE) {
                stateView.setText(s);
                stateView.setAlpha(1f);
                stateView.setVisibility(View.VISIBLE);
            } else {
                stateView.animate().alpha(0f).setDuration(75).withEndAction(() -> {
                    stateView.setText(stateText != null ? stateText : "");
                    stateView.animate().alpha(1f).setDuration(75).start();
                }).start();
            }
        }

        // sous la ligne artiste : les actions de fin de file, ou le bandeau ; la colonne refait sa disposition
        // (la place vient d'abord de la place en trop au-dessus du disque)
        fade(endRow, ended && !bannerUp);
        if (two) {
            // emplacement réservé : rien ne bouge, sauf si la place manque au point qu'il n'existe plus à vide
            boolean busy = ended || bannerUp;
            if (busy != slotBusy || bannerUp != slotBanner) {
                slotBusy = busy;
                slotBanner = bannerUp;
                if (lowStep >= 4) { lowStep = -1; playerRoot.requestLayout(); }
            }
            refreshTopInfo();
        } else setShown(stateRow, ended || bannerUp);

        // morceau illisible sauté de lui-même : un mot bref, sans message technique
        int sk = player.skipped;
        if (sk != lastSkipped) {
            lastSkipped = sk;
            int f = player.skippedFail;
            wave.flash(f == Tape.FAIL_MISSING ? "Fichier introuvable, morceau suivant"
                    : f == Tape.FAIL_FORMAT ? "Format non pris en charge, morceau suivant"
                    : "Illisible, morceau suivant", 2000);
        }
    }

    /** Sens de lecture : pas de toast, un mot bref au centre de l'onde ; la pastille suit dans refreshReverse. */
    private void setReverse(boolean on) {
        if (engine.reverse == on) return;
        engine.reverse = on;
        wave.flash(on ? "À REBOURS" : "À L'ENDROIT", 1500);
        refreshReverse();
    }

    /** Pastille « À rebours » : visible tant que la lecture est inversée, disparaît en 150 ms. */
    private void refreshReverse() {
        boolean on = engine.reverse;
        boolean shown = revChip.getVisibility() == View.VISIBLE && revChip.getTag() == null;
        if (on && !shown) {
            revChip.animate().cancel();
            revChip.setTag(null);
            revChip.setAlpha(1f);
            revChip.setVisibility(View.VISIBLE);
        } else if (!on && shown) {
            revChip.setTag("sortie");
            revChip.animate().alpha(0f).setDuration(150).withEndAction(() -> {
                revChip.setVisibility(View.GONE);
                revChip.setTag(null);
                revChip.setAlpha(1f);
            }).start();
        }
        if (revAccent != Style.accentInk) {
            revAccent = Style.accentInk;
            revChip.setTextColor(Style.TEXT);   // texte blanc sur une teinte d'accent
            revChip.setBackground(new android.graphics.drawable.InsetDrawable(
                    Style.ripple(Style.round(Style.alpha(Style.accentInk, 0x33), dp(14)), dp(14)), 0, dp(10), 0, dp(10)));
            revChip.setPadding(dp(10), dp(16), dp(10), dp(16));   // 10 dp d'encart + 6 dp dans la pastille
        }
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
        refreshUpNext();
        Track t = player.current();
        backdrop.setImage(player.backdrop, player.palette);
        disc.invalidate();
        if (t == null) {
            titleView.setText("Rien en lecture");
            artistLine = "Choisissez un album dans la bibliothèque";
            albumLine = null;
            setArtistLine();
            contextView.setText("Spin");
            return;
        }
        if (!t.title.contentEquals(titleView.getText())) titleView.setText(t.title);
        artistLine = t.artist != null && !t.artist.isEmpty() ? t.artist : "Artiste inconnu";
        albumLine = t.album != null && !t.album.isEmpty() ? t.album : null;
        setArtistLine();
        String src = t.kind == Track.JELLYFIN ? "Jellyfin" : t.kind == Track.PLEX ? "Plex" : null;
        String alb = t.album != null && !t.album.isEmpty() ? t.album : null;
        // téléchargé : la flèche dit qu'il se lit sans réseau
        Tape tp = engine.tape();
        if (src != null && tp != null && tp.track == t && tp.offline) src += "  ·  ↓";
        contextView.setText(alb != null ? alb + (src != null ? "  ·  " + src : "") : src != null ? src : "Mes fichiers");
    }

    // ---------- disposition : grand vinyle, commandes en bas (lecteur-disposition.md) ----------
    /**
     * Étape de repli (§3) : 1 normale avec « À suivre », 2 sans « À suivre », 3 écarts à 0, 4 onde de 48 dp,
     * 5 commandes de 72 dp, 6 barre du haut posée sur le disque, 7 disque réduit, 8 sans disque.
     */
    private int layoutStep = -1;
    private boolean compactTop;
    private LinearLayout topBar, bottomRow, nextRow;
    private ChipRow chipRow;
    private View spaceTop, spaceBottom;
    private FrameLayout discBox;
    private IconButton cornerLib, cornerMore;
    private IconButton[] bottomKeys;
    private TextView nextText;
    private String upNextText;
    private Track upNextTrack;
    private View contextBox;
    /** Artiste et album du morceau : l'album passe sur la ligne artiste quand la barre du haut est sur le disque. */
    private String artistLine = "", albumLine;

    /**
     * Colonne du lecteur : à chaque changement de taille (écran partagé, pliable, barres système, police) ou quand
     * la rangée sous l'artiste apparaît, part de la disposition normale et replie étape par étape jusqu'à ce que
     * le carré du disque (largeur − 2 × 12 dp) tienne ; la place en trop va au-dessus du disque.
     * Rien n'est rejoué tant que rien ne change : pas de sursaut du vinyle pendant un morceau.
     */
    private final class PlayerColumn extends LinearLayout {
        private int lastW = -1, lastH = -1;
        private boolean lastState;

        PlayerColumn(android.content.Context c) { super(c); }

        /** Écran du bas : première étape où tout tient. */
        private void measureLow(int ws, int hs) {
            int w = MeasureSpec.getSize(ws), hh = MeasureSpec.getSize(hs) - getPaddingTop() - getPaddingBottom();
            if (w != lastW || hh != lastH || lowStep < 0) {
                lastW = w; lastH = hh;
                for (int k = 0; k <= 5; k++) {
                    applyLow(k);
                    if (others(ws) <= hh) break;
                }
            }
            super.onMeasure(ws, hs);
        }

        /** Hauteur prise par tout sauf le disque et la place en trop. */
        private int others(int ws) {
            super.onMeasure(ws, MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
            return getMeasuredHeight() - getPaddingTop() - getPaddingBottom();
        }

        @Override protected void onMeasure(int ws, int hs) {
            if (two) { measureLow(ws, hs); return; }
            int w = MeasureSpec.getSize(ws), hh = MeasureSpec.getSize(hs) - getPaddingTop() - getPaddingBottom();
            boolean st = stateRow.getVisibility() == View.VISIBLE;
            if (w != lastW || hh != lastH || st != lastState || layoutStep < 0) {
                lastW = w; lastH = hh; lastState = st;
                int full = w - getPaddingLeft() - getPaddingRight() - dp(24);
                int step = 8, sq = 0, room = 0;
                for (int k = 1; k <= 6; k++) {
                    applyLayout(k, 0);
                    room = hh - others(ws);
                    if (room >= full) { step = k; sq = full; break; }
                }
                if (step == 8 && room >= dp(160)) { step = 7; sq = room; }   // le carré rétrécit en dernier
                applyLayout(step, sq);
            }
            super.onMeasure(ws, hs);
        }
    }

    /** Pose une étape de repli et la taille du carré du disque (on est déjà en train de mesurer). */
    private void applyLayout(int k, int sq) {
        boolean noDisc = k == 8, onDisc = k == 6 || k == 7;
        // barre du haut : sa ligne de 48 dp, ou ⌄ et ⋮ dans les coins du disque (l'album passe sur la ligne artiste)
        compactTop = onDisc;
        setShown(topBar, !onDisc);
        setShown(cornerLib, onDisc);
        setShown(cornerMore, onDisc);
        stateView.animate().cancel();
        stateView.setAlpha(1f);
        stateView.setText(stateText != null ? stateText : "");
        stateView.setVisibility(onDisc ? View.GONE : stateText != null ? View.VISIBLE : View.INVISIBLE);
        setArtistLine();
        // disque : un carré centré, ou rien (ni dessiné, ni touchable) ; sans disque, le reste se centre
        if (noDisc && discBox.getVisibility() != View.GONE) disc.stopSpin();
        setShown(discBox, !noDisc);
        setShown(spaceBottom, noDisc);
        size(discBox, Math.max(sq, 1), sq);
        // écart disque / titre 8 dp, onde 4 dp ; 0 à partir de l'étape 3
        boolean tight = k >= 3;
        infoBlock.setPadding(dp(28), dp(tight ? 0 : 8), dp(28), 0);
        // onde : max(56 dp, deux lignes de temps + 24 dp) ; 48 dp (une ligne + 34 dp à grande police) dès l'étape 4
        float lh = wave.timeLineHeight();
        LinearLayout.LayoutParams wl = (LinearLayout.LayoutParams) wave.getLayoutParams();
        wl.height = k >= 4 ? Math.max(dp(48), Math.round(lh) + dp(34)) : Math.max(dp(56), Math.round(2 * lh) + dp(24));
        wl.topMargin = dp(tight ? 0 : 4);
        // commandes : lecture 80 dp dans une rangée de 88, puis 72 dans 72 (étape 5) ; précédent et suivant 56,
        // aléatoire et répéter 48 ; le bouton lecture garde son débord HALO (marges négatives de la rangée)
        boolean small = k >= 5;
        int pb = dp(small ? 72 : 80) + 2 * dp(PlayButton.HALO);
        size(playBtn, pb, pb);
        size(prevBtn, 0, dp(56));
        size(nextBtn, 0, dp(56));
        size(shufBtn, 0, dp(48));
        size(repBtn, 0, dp(48));
        View tr = (View) playBtn.getParent();
        tr.setPadding(dp(16), dp(PlayButton.HALO + (small ? 0 : 4)), dp(16), dp(PlayButton.HALO + (small ? 0 : 4)));
        // « À suivre » : seulement à l'étape 1 (place gardée s'il n'y a rien après)
        nextRow.animate().cancel();
        nextRow.setTag(null);
        nextRow.setAlpha(1f);
        nextRow.setVisibility(k == 1 ? (upNextText != null ? View.VISIBLE : View.INVISIBLE) : View.GONE);
        // rangée du bas : 48 dp, marge du bas 4 dp
        LinearLayout.LayoutParams bl = (LinearLayout.LayoutParams) bottomRow.getLayoutParams();
        bl.topMargin = 0;
        bl.bottomMargin = dp(4);
        for (IconButton ib : bottomKeys) size(ib, dp(48), dp(48));
        layoutStep = k;
    }

    /** Ligne artiste : « Artiste », ou « Artiste · Album » quand la barre du haut est posée sur le disque. */
    private void setArtistLine() {
        String s = compactTop && albumLine != null ? artistLine + "  ·  " + albumLine : artistLine;
        if (!s.contentEquals(artistView.getText())) artistView.setText(s);
    }

    private static void setShown(View v, boolean on) {
        int vis = on ? View.VISIBLE : View.GONE;
        if (v.getVisibility() != vis) v.setVisibility(vis);
    }

    /** Taille d'une vue dans sa rangée, changée en place (largeur 0 = elle garde son poids). */
    private static void size(View v, int w, int h) {
        android.view.ViewGroup.LayoutParams lp = v.getLayoutParams();
        if (w > 0) lp.width = w;
        lp.height = h;
    }

    /**
     * Ligne artiste + pastilles : l'artiste garde au moins 96 dp ; si tout ne tient pas, la qualité est masquée
     * d'abord, puis HI-RES, puis le libellé du DJ se réduit à « DJ ». À rebours et DJ restent.
     */
    private final class ChipRow extends LinearLayout {
        boolean wantQuality, wantHiRes;

        ChipRow(android.content.Context c) { super(c); }

        private int need(View v) {
            int u = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
            v.measure(u, u);
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) v.getLayoutParams();
            return v.getMeasuredWidth() + lp.leftMargin + lp.rightMargin;
        }

        @Override protected void onMeasure(int ws, int hs) {
            boolean q = wantQuality && !two, hi = wantHiRes && !two;   // deux écrans : dites en haut
            if (MeasureSpec.getMode(ws) != MeasureSpec.UNSPECIFIED) {
                int room = MeasureSpec.getSize(ws) - getPaddingLeft() - getPaddingRight() - dp(96);
                boolean dj = djView.getVisibility() == View.VISIBLE;
                // largeur du libellé entier, mesurée sans le poser (pas de nouvelle mise en page à chaque mesure)
                int wdj = !dj ? 0 : Math.max(dp(48), (int) Math.ceil(djView.getPaint().measureText(lastDj))
                        + djView.getTotalPaddingLeft() + djView.getTotalPaddingRight())
                        + ((LinearLayout.LayoutParams) djView.getLayoutParams()).leftMargin;
                int base = (revChip.getVisibility() == View.VISIBLE ? need(revChip) : 0) + wdj;
                int wq = q ? need(qualityView) : 0, wh = hi ? need(hiResView) : 0;
                if (base + wq + wh > room) q = false;
                if (base + wh > room) hi = false;
                String want = dj && base > room ? "DJ" : lastDj;
                if (dj && !want.contentEquals(djView.getText())) djView.setText(want);
            }
            setShown(qualityView, q);
            setShown(hiResView, hi);
            super.onMeasure(ws, hs);
        }
    }

    /** Ligne « À suivre » : le morceau qui suivra vraiment (aléatoire, DJ) ; fondu enchaîné de 200 ms. */
    private void refreshUpNext() {
        Track n = upNextTrack = player.upNext();
        String s = n == null ? null
                : n.title + (n.artist != null && !n.artist.isEmpty() ? " — " + n.artist : "");
        if (!java.util.Objects.equals(s, upNextText)) {
            boolean had = upNextText != null;
            upNextText = s;
            nextRow.setContentDescription(s != null ? "À suivre : " + s + ". Toucher pour ouvrir la file" : null);
            nextText.animate().cancel();
            if (s != null && had && nextRow.getVisibility() == View.VISIBLE) {
                nextText.animate().alpha(0f).setDuration(100).withEndAction(() -> {
                    nextText.setText(upNextText != null ? upNextText : "");
                    nextText.animate().alpha(1f).setDuration(100).start();
                }).start();
            } else if (s != null) {
                nextText.setAlpha(1f);
                nextText.setText(s);
            }
        }
        if (!two && layoutStep == 1) fade(nextRow, nextShown());
    }

    // ---------- bibliothèque ----------
    private void openLibrary(int tab) {
        // bibliothèque vide : on commence par choisir un dossier
        if (tab < 0 && Library.all(this).isEmpty() && Library.folders(this).isEmpty() && !Jellyfin.connected(this) && !Plex.connected(this)) tab = LibraryPanel.T_SOURCES;
        // les sources ne s'ouvrent que sur demande : le bouton bibliothèque revient à l'accueil
        else if (tab < 0 && library.tab() == LibraryPanel.T_SOURCES) tab = LibraryPanel.T_HOME;
        Servers.refresh(this, false, library::indexChanged);
        // depuis le lecteur : la bibliothèque retient qu'un Retour doit y ramener
        boolean entering = library.getVisibility() != View.VISIBLE;
        if (entering) library.enterFromPlayer();
        if (tab >= 0 && (entering || tab != library.tab())) library.showTab(tab);
        else library.refresh();
        revealLibrary();
    }

    /** Bouton du haut, bouton du bas, glisser sur le titre : le dernier onglet (la file renvoie à l'accueil). */
    private void openLibraryFromPlayer() {
        openLibrary(library.tab() == LibraryPanel.T_QUEUE ? LibraryPanel.T_HOME : -1);
    }

    /**
     * Bloc titre + artiste + pastilles : glisser vers le haut ouvre la bibliothèque.
     * Le geste n'est pris qu'une fois nettement vertical ; un toucher reste un toucher (titre, artiste, DJ).
     */
    private final class SwipeUpBlock extends LinearLayout {
        private final int slop = android.view.ViewConfiguration.get(MainActivity.this).getScaledTouchSlop();
        private float x0, y0;
        private boolean dragging;
        private android.view.VelocityTracker vt;

        SwipeUpBlock(android.content.Context c) { super(c); }

        /** Suivi en coordonnées d'écran : le bloc bouge sous le doigt. */
        private void track(MotionEvent e) {
            if (vt == null) vt = android.view.VelocityTracker.obtain();
            MotionEvent ev = MotionEvent.obtain(e);
            ev.setLocation(e.getRawX(), e.getRawY());
            vt.addMovement(ev);
            ev.recycle();
        }

        private void down(MotionEvent e) {
            x0 = e.getRawX(); y0 = e.getRawY();
            dragging = false;
            if (vt != null) vt.clear();
            animate().cancel();
            track(e);
        }

        /** Vrai quand le doigt monte nettement (plus de deux fois plus que de côté). */
        private boolean upward(MotionEvent e) {
            float up = y0 - e.getRawY(), side = Math.abs(e.getRawX() - x0);
            return up > slop && up > 2 * side;
        }

        @Override public boolean onInterceptTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: down(e); return false;
                case MotionEvent.ACTION_MOVE:
                    track(e);
                    if (upward(e)) { dragging = true; return true; }
                    return false;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL: release(); return false;
            }
            return false;
        }

        @SuppressWarnings("ClickableViewAccessibility")
        @Override public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: down(e); return true;   // toucher hors des enfants : on suit quand même
                case MotionEvent.ACTION_MOVE: {
                    track(e);
                    if (!dragging && upward(e)) dragging = true;
                    if (dragging) {
                        float up = Math.max(0, y0 - e.getRawY());
                        setTranslationY(-Math.min(dp(20), up * 0.35f));
                        setAlpha(0.7f);
                    }
                    return true;
                }
                case MotionEvent.ACTION_UP: {
                    track(e);
                    float up = y0 - e.getRawY(), side = Math.abs(e.getRawX() - x0);
                    float vy = 0;
                    if (vt != null) { vt.computeCurrentVelocity(1000); vy = -vt.getYVelocity() / dp; }   // dp/s, vers le haut positif
                    boolean open = dragging && ((up >= dp(56) && up > 2 * side) || (vy >= 1000 && up >= dp(24)));
                    if (open) {
                        performHapticFeedback(android.view.HapticFeedbackConstants.CONTEXT_CLICK);
                        animate().cancel();
                        setTranslationY(0);
                        setAlpha(1f);
                        dragging = false;
                        openLibraryFromPlayer();
                    } else release();
                    return true;
                }
                case MotionEvent.ACTION_CANCEL: release(); return true;
            }
            return true;
        }

        /** Sous le seuil : le bloc revient en place. */
        private void release() {
            dragging = false;
            if (getTranslationY() != 0 || getAlpha() != 1f)
                animate().translationY(0).alpha(1f).setDuration(180).start();
        }
    }

    private boolean playerHidden;
    /** Bibliothèque ouverte (faux dès qu'elle commence à se fermer). */
    private boolean libraryOpen;
    private View playerRoot;

    /** Lecteur caché sous la bibliothèque ouverte : ni dessin, ni composition. */
    private void showPlayer(boolean show) {
        if (library.getVisibility() != View.VISIBLE) show = true;
        playerHidden = !show;
        int v = show ? View.VISIBLE : View.INVISIBLE;
        backdrop.setVisibility(two ? View.VISIBLE : v);   // deux écrans : la bibliothèque ne couvre que le bas
        if (playerRoot != null) playerRoot.setVisibility(v);
        if (!two && lyrics.getVisibility() != View.GONE) lyrics.setVisibility(v);
        if (show) { disc.invalidate(); backdrop.invalidate(); wave.invalidate(); }
    }

    private void revealLibrary() {
        if (library.getVisibility() != View.VISIBLE) {
            libraryOpen = true;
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
        libraryOpen = false;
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
        if (MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH.equals(a)) {
            // « Mets X sur Spin » dit au téléphone
            try { PlaybackService.search(this, in.getStringExtra(android.app.SearchManager.QUERY), in.getExtras()); }
            catch (RuntimeException ignored) {} // demande illisible
            setIntent(new Intent(this, MainActivity.class));
            return true;
        }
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
        refreshReverse();
        fxBtn.setActive(engine.fxWow + engine.fxFlutter + engine.fxSat + engine.fxHiss + engine.fxLofi + engine.fxCrackle > 0.01f);
        boolean has = !player.queue().isEmpty();
        prevBtn.setEnabled(has);
        nextBtn.setEnabled(has);
        // sans disque (écran partagé) ou sans place pour les infos, rien où les montrer
        setShown(lyBtn, two ? topRoom : layoutStep != 8);
        lyBtn.setEnabled(player.current() != null);
        lyBtn.setActive(lyricsOn);
        if (engine.speed != lastSpeed) {
            lastSpeed = engine.speed;
            speedPill.setText(String.format(Locale.FRANCE, "%.2f×", engine.speed));
        }
        boolean odd = Math.abs(engine.speed - 1f) > 0.004f;
        speedPill.setTextColor(odd ? Style.accentInk : Style.TEXT2);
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
    private final KnobView[] fxKnobs = new KnobView[7];
    private final List<TextView> chips = new ArrayList<>();

    private TextView fxFoot;

    /** Panneau des effets ; sur l'écran du bas, le texte d'aide s'efface s'il empêche le reste de tenir. */
    private final class FxPanel extends LinearLayout {
        FxPanel(android.content.Context c) { super(c); }

        @Override protected void onMeasure(int ws, int hs) {
            setShown(fxFoot, true);
            if (two) {
                super.onMeasure(ws, MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
                if (getMeasuredHeight() > MeasureSpec.getSize(hs)) setShown(fxFoot, false);
            }
            super.onMeasure(ws, hs);
        }
    }

    private View buildFxPanel() {
        LinearLayout pnl = new FxPanel(this);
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
        head.addView(close, new LinearLayout.LayoutParams(dp(48), dp(48)));
        pnl.addView(head);

        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        hs.setOverScrollMode(View.OVER_SCROLL_NEVER);
        // fondu au bord : on voit qu'il y a d'autres préréglages
        hs.setHorizontalFadingEdgeEnabled(true);
        hs.setFadingEdgeLength(dp(32));
        LinearLayout chipRow = new LinearLayout(this);
        chipRow.setGravity(Gravity.CENTER_VERTICAL);
        for (Presets pr : Presets.ALL) {
            TextView c = new TextView(this);
            c.setText(pr.name);
            c.setTextSize(14);
            c.setTypeface(Style.medium());
            c.setGravity(Gravity.CENTER);
            c.setPadding(dp(16), 0, dp(16), 0);
            c.setOnClickListener(v -> applyProfile(pr));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, dp(48));   // dessin de 36 dp
            lp.rightMargin = dp(8);
            chipRow.addView(c, lp);
            chips.add(c);
        }
        hs.addView(chipRow, new FrameLayout.LayoutParams(-2, -1));
        // rangée de 48 dp : marges réduites d'autant, l'écart visible ne change pas
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(-1, dp(48));
        cl.topMargin = dp(4);
        cl.bottomMargin = dp(8);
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
        pnl.addView(k1, new LinearLayout.LayoutParams(-1, -2));   // 92 dp, plus à grande police (KnobView.onMeasure)
        LinearLayout k2 = new LinearLayout(this);
        k2.setGravity(Gravity.CENTER_HORIZONTAL);
        k2.setWeightSum(4);
        addKnob(k2, fxKnobs[4]);
        addKnob(k2, fxKnobs[5]);
        addKnob(k2, fxKnobs[6]);
        addKnob(k2, meca);
        LinearLayout.LayoutParams k2l = new LinearLayout.LayoutParams(-1, -2);
        k2l.topMargin = dp(8);
        pnl.addView(k2, k2l);

        TextView foot = fxFoot = new TextView(this);
        foot.setText("Glissez une molette vers le haut ou le bas, double-touchez pour la remettre à zéro. Craquem. : tics et bruit du sillon. Moteur : démarrage et arrêt. Méca : pose du diamant et disque sous le doigt.");
        foot.setTextSize(12);
        foot.setLineSpacing(0, 1.15f);
        foot.setTextColor(Style.TEXT2);
        foot.setGravity(Gravity.CENTER);
        foot.setPadding(dp(8), dp(16), dp(8), 0);
        pnl.addView(foot, new LinearLayout.LayoutParams(-1, -2));
        refreshChips();
        return pnl;
    }

    /** Couleur du son ouvert depuis la bibliothèque : le fermer y ramène. */
    private boolean fxBackToLibrary;
    /** Panneau ouvert (faux dès qu'il commence à se fermer). */
    private boolean fxOpen;

    private void showFx(boolean show) {
        if (show == (fxSheet.getVisibility() == View.VISIBLE)) return;
        fxOpen = show;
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
            if (fxBackToLibrary) { fxBackToLibrary = false; revealLibrary(); }   // la pile et son origine sont gardées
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

    private void applyProfile(Presets pr) {
        engine.fxDisc = pr.disc;
        engine.fxWow = pr.v[0]; engine.fxFlutter = pr.v[1]; engine.fxSat = pr.v[2];
        engine.fxHiss = pr.v[3]; engine.fxLofi = pr.v[4]; engine.fxMotor = pr.v[5]; engine.fxCrackle = pr.v[6];
        for (int i = 0; i < 7; i++) fxKnobs[i].setValue(pr.v[i]);
        fxChanged();
    }

    private void refreshChips() {
        float[] cur = currentFx();
        for (int i = 0; i < chips.size(); i++) {
            boolean on = engine.fxDisc == Presets.ALL[i].disc && Presets.same(cur, Presets.ALL[i].v);
            TextView c = chips.get(i);
            c.setBackground(new android.graphics.drawable.InsetDrawable(
                    Style.ripple(on ? Style.accentRound(Style.accent, dp(18), dp) : Style.round(Style.SURFACE3, dp(18)), dp(18)), 0, dp(6), 0, dp(6)));
            c.setPadding(dp(16), 0, dp(16), 0);   // l'encart du fond remplace les marges internes
            c.setTextColor(on ? Style.onAccent(Style.accent) : Style.TEXT);
        }
    }

    // ---------- paroles (paroles.md) ----------
    private LyricsView lyrics;
    private LyricsBox lyBox;
    private LyricsFinder finder;
    /** Bouton Bibliothèque du bas : cède sa place quand la rangée est trop étroite. */
    private IconButton bottomLib;
    /** Paroles demandées (gardé d'un morceau et d'un lancement à l'autre). */
    private boolean lyricsOn;
    /** Le disque (un écran) ou les infos (deux écrans) sont montrés ; sinon les paroles, ou rien entre deux morceaux. */
    private boolean screenShown = true;
    /** Paroles prêtes et affichées ; en train de s'effacer ; place à droite du disque (deux écrans). */
    private boolean lyReady, lyLeaving, topRoom;
    private Track lyTrack;
    private long lySince;
    /** L'accord peut être demandé jusqu'à cet instant : seulement juste après un toucher sur le bouton. */
    private long lyAskUntil;
    private boolean lyTold, lyWaiting;
    private long lastTouch;
    private final android.animation.ValueAnimator veilMove = android.animation.ValueAnimator.ofFloat(0f, 1f);
    private int veilFrom;
    { veilMove.setDuration(200); veilMove.addUpdateListener(a -> backdrop.setContentTop(Math.round(veilFrom + (veilTop() - veilFrom) * a.getAnimatedFraction()))); }

    /** Calque des paroles : leur place dépend de la colonne, TopFrame la donne après l'avoir posée. */
    private final class LyricsBox extends ViewGroup {
        LyricsBox(android.content.Context c) { super(c); }

        void place(int x, int y, int w, int h) {
            int g = lyrics.gutter();   // le repère de la croix tient dans la marge, le texte reste à x
            lyrics.measure(MeasureSpec.makeMeasureSpec(w + g, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY));
            lyrics.layout(x - g, y, x + w, y + h);
        }

        @Override protected void onMeasure(int ws, int hs) { setMeasuredDimension(MeasureSpec.getSize(ws), MeasureSpec.getSize(hs)); }
        @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {}
    }

    /** Rangée du bas : si elle ne tient pas (petit écran, grande police), la Bibliothèque reste seulement en haut. */
    private final class BottomRow extends LinearLayout {
        BottomRow(android.content.Context c) { super(c); }

        @Override protected void onMeasure(int ws, int hs) {
            int u = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
            speedPill.measure(u, u);
            int need = getPaddingLeft() + getPaddingRight() + speedPill.getMeasuredWidth() + dp(4);
            for (IconButton ib : bottomKeys) if (ib == bottomLib || ib.getVisibility() != GONE) need += ib.getLayoutParams().width;
            setShown(bottomLib, need <= MeasureSpec.getSize(ws));
            super.onMeasure(ws, hs);
        }
    }

    /** Haut des paroles à un écran (px) : sous la barre du haut, ou sous les boutons posés sur les coins du disque. */
    private int lyricsTop() {
        return playerRoot.getTop() + (compactTop ? discBox.getTop() + dp(48) : spaceTop.getTop());
    }

    /** Où se cale le voile du milieu : en haut des paroles, ou du titre. */
    private int veilTop() {
        return (screenShown ? playerRoot.getTop() + infoBlock.getTop() : lyricsTop()) - backdrop.getTop();
    }

    private void toggleLyrics() {
        lyAskUntil = lyricsOn ? 0 : android.os.SystemClock.uptimeMillis() + 5000;
        setLyrics(!lyricsOn);
        if (!lyricsOn) return;
        // masquées pour ce morceau : le bouton répond quand même
        if (LyricsFinder.hidden(this, player.current())) wave.flash("Pas de paroles pour ce morceau", 2000);
    }

    private void setLyrics(boolean on) {
        if (lyricsOn == on) return;
        lyricsOn = on;
        getSharedPreferences("spin", MODE_PRIVATE).edit().putBoolean("lyrics", on).apply();
        nameLyrics();
        lyTold = false;
        if (!on) {
            endWait();
            // une recherche abandonnée ou en échec sera refaite ; un résultat reste, pour réafficher aussitôt
            if (finder.state == LyricsFinder.SEARCHING || finder.state == LyricsFinder.ERROR) finder.drop();
        }
        refreshLyrics();
    }

    private void nameLyrics() { lyBtn.setContentDescription(lyricsOn ? "Masquer les paroles" : "Afficher les paroles"); }

    /** Ligne touchée : même règles que l'onde pour une partie pas encore chargée. */
    private void seekLyrics(long ms) {
        engine.seekToward(ms / 1000.0 * AudioEngine.SR);
        wave.invalidate();
    }

    /** Appelé à chaque tour : suit le morceau, lance la recherche, montre ce qu'il y a à montrer. */
    private void refreshLyrics() {
        long now = android.os.SystemClock.uptimeMillis();
        Track t = player.current();
        if (t != lyTrack) {
            // même morceau relu depuis la file : rien ne change
            boolean same = t != null && lyTrack != null && t.key().equals(lyTrack.key());
            lyTrack = t;
            if (!same) {
                lySince = now;
                lyTold = false;
                lyAskUntil = 0;
                endWait();
                finder.drop();
            }
        }
        boolean room = two ? topRoom : layoutStep != 8, hidden = lyricsOn && LyricsFinder.hidden(this, t);
        boolean want = lyricsOn && t != null && room && !hidden;
        // après 1 s sur le morceau, et seulement si l'on voit le lecteur : passer vite n'envoie rien
        if (want && finder.state == LyricsFinder.IDLE && now - lySince >= 1000 && (two || !playerHidden)) finder.start(t);
        if (want && finder.state != LyricsFinder.IDLE) tellLyrics(now);

        Lyrics l = want ? finder.lyrics : null;
        Lyrics cur = lyrics.lyrics();
        // un texte déjà lu à la main ne cède pas sa place à une version synchronisée
        if (l != null && cur != null && l != cur && lyrics.moved() && finder.lyrics != null && !lyLeaving && !cur.synced && curTrack == t) l = cur;
        if (cur != null && l != cur && !lyLeaving) {
            lyLeaving = true;
            lyrics.setKeepScreenOn(false);
            lyrics.animate().cancel();
            lyrics.animate().alpha(0f).setDuration(curTrack != t ? 100 : 200).withEndAction(this::dropLyrics).start();
        } else if (cur == null && l != null) {
            curTrack = t;
            lyReady = false;
            lyrics.setAlpha(0f);
            lyrics.setVisibility(playerHidden && !two ? View.INVISIBLE : View.VISIBLE);
            lyrics.setTextSize(two ? 24 : 22);
            lyrics.set(l, () -> {
                lyReady = true;
                if (!two || !topField.isOpen()) lyrics.animate().alpha(1f).setDuration(200).start();
            });
        }
        // on attend encore : l'écran reste tel qu'il est, disque ou place vide, 500 ms de recherche au plus
        boolean waiting = want && l == null && (finder.state == LyricsFinder.IDLE || finder.state == LyricsFinder.SEARCHING && now - finder.startedAt < 500);
        boolean screen = l != null ? screenShown && !lyReady : !waiting || screenShown;
        if (screen != screenShown) showScreen(screen);

        boolean lit = lyReady && !lyLeaving;
        Tape tp = engine.tape();
        if (lit && tp != null && tp.track == t && lyrics.getVisibility() == View.VISIBLE)
            lyrics.update(lyricsPos() * 1000.0 / AudioEngine.SR, player.playing(), engine.scrubbing);
        lyrics.setKeepScreenOn(lit && player.playing() && now - lastTouch < 10 * 60_000);
    }

    private double lyPos;
    private long lyPosAt;

    /**
     * Position lue, continue : le moteur l'avance par paquets de son (jusqu'à 0,1 s selon l'appareil), on compte
     * le temps passé depuis le dernier, plus un demi-tour d'horloge.
     */
    private double lyricsPos() {
        double p = engine.pos;
        long now = System.nanoTime();
        if (p != lyPos) { lyPos = p; lyPosAt = now; }
        if (!player.playing() || engine.scrubbing) return p;
        double s = Math.min(0.12, (now - lyPosAt) / 1e9) + 0.016;
        return Math.max(0, p + s * AudioEngine.SR * (engine.reverse ? -engine.speed : engine.speed));
    }

    /** Morceau des paroles posées dans la vue. */
    private Track curTrack;

    private void dropLyrics() {
        lyrics.animate().cancel();
        lyrics.clear();
        lyrics.setVisibility(View.GONE);
        lyLeaving = lyReady = false;
        curTrack = null;
    }

    /** Le disque ou les infos reviennent, ou laissent la place : fondu de 200 ms, rien d'autre ne bouge. */
    private void showScreen(boolean on) {
        screenShown = on;
        coverInfo();
        if (two) return;
        disc.animate().cancel();
        if (on) { disc.setVisibility(View.VISIBLE); disc.animate().alpha(1f).setDuration(200).withEndAction(null).start(); }
        else disc.animate().alpha(0f).setDuration(200).withEndAction(() -> disc.setVisibility(View.INVISIBLE)).start();
        veilFrom = backdrop.contentTop();
        veilMove.start();
    }

    /** Pas deux textes l'un sur l'autre : les infos s'effacent sous le champ du haut et sous les paroles. */
    private void coverInfo() { if (info != null) info.setCovered(topField.isOpen() || !screenShown); }

    private void endWait() {
        if (lyWaiting) wave.flash(null, 0);
        lyWaiting = false;
    }

    /** Le mot bref au centre de l'onde, une fois par recherche ; ou la feuille d'accord. */
    private void tellLyrics(long now) {
        if (finder.state == LyricsFinder.SEARCHING) {
            if (!lyWaiting && finder.lyrics == null && now - finder.startedAt >= 500) {
                lyWaiting = true;
                wave.flash("Recherche des paroles…", 60_000);
            }
            if (finder.lyrics != null) endWait();
            return;
        }
        endWait();
        if (lyTold) return;
        lyTold = true;
        Track t = finder.track;
        boolean known = t.title != null && !t.title.trim().isEmpty() && t.artist != null && !t.artist.trim().isEmpty();
        boolean ask = now < lyAskUntil && known && LyricsFinder.unasked(this) && !(finder.lyrics != null && finder.lyrics.synced);
        lyAskUntil = 0;
        if (ask) { askOnline(); return; }
        if (finder.state == LyricsFinder.NONE) wave.flash("Pas de paroles pour ce morceau", 2000);
        else if (finder.state == LyricsFinder.INSTRUMENTAL) wave.flash("Morceau instrumental", 2000);
        else if (finder.state == LyricsFinder.ERROR) wave.flash("Paroles indisponibles pour l'instant", 2000);
    }

    /** Rien n'est envoyé à LRCLIB avant ce choix ; fermer sans choisir ne le fait pas. */
    private void askOnline() {
        new Sheet(this).title("Chercher les paroles en ligne ?", "Spin peut les demander à LRCLIB, un service gratuit. Il lui envoie le titre, l'artiste, l'album et la durée du morceau.")
                .add(R.drawable.ic_lyrics, "Chercher en ligne", "À couper quand vous voulez : ⋮ › Paroles", this::goOnline)
                .add(R.drawable.ic_close, "Non merci", "Fichiers et serveurs seulement", () -> LyricsFinder.setOnline(this, false))
                .show();
    }

    private void goOnline() {
        LyricsFinder.setOnline(this, true);
        if (finder.lyrics != null && finder.lyrics.synced) return;   // rien de mieux à trouver
        finder.drop();   // « rien trouvé » ne valait que pour les fichiers et les serveurs
        if (lyricsOn) searchAgain(false);
    }

    /** Recherche refaite pour le morceau en cours, paroles affichées ; forget : oublie aussi « introuvable ». */
    private void searchAgain(boolean forget) {
        setLyrics(true);
        lyTold = false;
        Track t = player.current();
        if (t == null || LyricsFinder.hidden(this, t)) return;
        if (forget) finder.again(t);
        else finder.start(t);
    }

    private void showLyricsMenu() {
        Track t = player.current();
        boolean hidden = LyricsFinder.hidden(this, t), online = LyricsFinder.online(this);
        Lyrics l = finder.lyrics;
        String src = l != null && !hidden ? ("fichier".equals(l.source) ? "Fichier" : l.source) : hidden ? "Masquées pour ce morceau" : "Aucune pour ce morceau";
        new Sheet(this).title("Paroles", src)
                .addIf(l != null && !hidden, R.drawable.ic_close, "Masquer pour ce morceau", null, () -> LyricsFinder.setHidden(this, t, true))
                .addIf(hidden, R.drawable.ic_lyrics, "Afficher à nouveau", null, () -> { LyricsFinder.setHidden(this, t, false); setLyrics(true); })
                .addIf(t != null && !hidden, R.drawable.ic_refresh, "Chercher à nouveau", null, () -> searchAgain(true))
                .add(R.drawable.ic_search, "Recherche en ligne", online ? "Activée · LRCLIB" : "Désactivée", () -> {
                    if (online) LyricsFinder.setOnline(this, false);
                    else if (!LyricsFinder.agreed(this)) askOnline();
                    else goOnline();
                }).show();
    }

    @Override public void onUserInteraction() { lastTouch = android.os.SystemClock.uptimeMillis(); }

    // ---------- menu ----------
    @Override
    public void showMenu() {
        // depuis la bibliothèque, l'entrée « Bibliothèque » n'aurait pas de sens
        boolean inLibrary = library.getVisibility() == View.VISIBLE;
        // deux écrans : le vrai disque est entièrement visible en haut, la bibliothèque ne se ferme plus avant
        Runnable seePlayer = () -> { if (!two) close(); };
        new Sheet(this)
                .title("Spin", "Version " + appVersion())
                .addIf(!inLibrary, R.drawable.ic_library, "Bibliothèque", null, () -> openLibrary(-1))
                .add(R.drawable.ic_server, "Sources de musique", sourcesSummary(), () -> openLibrary(LibraryPanel.T_SOURCES))
                .add(R.drawable.ic_tune, "Couleur du son", "Vinyle, cassette, radio, lo-fi…", () -> {
                    if (two) { showFx(true); return; }   // en bas, il s'ouvre au-dessus de la bibliothèque
                    // le panneau est sous la bibliothèque : on la ferme d'abord, et on y revient en le fermant
                    fxBackToLibrary = library.getVisibility() == View.VISIBLE;
                    close();
                    showFx(true);
                })
                .addIf(two, R.drawable.ic_two_screens, "Deux écrans", "Vinyle en haut, commandes en bas", () -> dual.setWanted(false))
                .add(R.drawable.ic_lyrics, "Paroles", null, this::showLyricsMenu)
                .add(R.drawable.ic_dj, "Lancer un DJ", player.dj >= 0 ? "En cours : " + DJ.NAMES[player.dj] : "Il choisit les morceaux pour vous", () -> library.djMenu(player.current()))
                // réglages d'apparence : la bibliothèque se ferme d'abord, on voit le lecteur pendant l'essai
                .add(R.drawable.ic_backdrop, "Fond", Style.BACKDROP_NAMES[Style.backdropMode(this)], () -> { seePlayer.run(); showBackdrops(); })
                .add(R.drawable.ic_album, "Vinyle", Style.VINYL_NAMES[Style.vinylMode(this)], () -> { seePlayer.run(); showVinyls(); })
                .add(R.drawable.ic_palette, "Couleur d'accent", Style.ACCENT_NAMES[Style.accentMode(this)], () -> { seePlayer.run(); showAccents(); })
                .addIf(!two && dual.available(), R.drawable.ic_two_screens, "Deux écrans", "Désactivé", () -> dual.setWanted(true))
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

    /** Vinyle : la feuille d'aperçu, avec la portée si un morceau est en cours ; le disque change sous les yeux. */
    private void showVinyls() {
        Track t = player.current();
        // sans morceau, la couleur de l'album est Menthe
        int acc = t != null ? Style.targetAccent(this, player.coverAccent) : Style.MINT;
        Sheet.Live sh = vinylSheet(this, "Vinyle", t, disc, acc);
        if (t != null) sh.scope("Tous les albums", "Cet album seulement", Style.hasAlbumVinyl(this, t));
        sh.show();
    }

    /** Choix de la matière pour un seul album (depuis la bibliothèque). */
    static void showAlbumVinyl(android.content.Context c, Track t, View refresh) {
        if (c instanceof MainActivity && ((MainActivity) c).two) refresh = ((MainActivity) c).disc;   // visible en haut
        vinylSheet(c, "Vinyle de « " + t.album + " »", t, refresh, Style.accent).at(1).show();
    }

    /** Vignettes des matières ; portée 1 : cet album seulement, avec « Comme les autres » en tête. */
    private static Sheet.Live vinylSheet(android.content.Context c, String title, Track t, View refresh, int acc) {
        int[] sw = Style.vinylSwatches(acc);
        return Sheet.live(c, title).tiles(new Sheet.Tiles() {
            @Override public Sheet.Tile[] list(int scope) {
                boolean album = scope == 1 && t != null;
                int n = Style.VINYL_NAMES.length, o = album ? 1 : 0;
                Sheet.Tile[] l = new Sheet.Tile[n + o];
                if (album) l[0] = new Sheet.Tile(Style.SURFACE2, R.drawable.ic_refresh, 24, "Comme les autres", () -> {
                    Style.setVinylForAlbum(c, t.albumKey(), -1);
                    if (refresh != null) refresh.invalidate();
                });
                for (int i = 0; i < n; i++) {
                    final int which = i;
                    l[i + o] = new Sheet.Tile(sw[i], 0, 0, Style.VINYL_NAMES[i], () -> {
                        if (album) Style.setVinylForAlbum(c, t.albumKey(), which);
                        else Style.setVinylMode(c, which);
                        if (refresh != null) refresh.invalidate();
                    });
                }
                return l;
            }
            @Override public int chosen(int scope) {
                if (scope == 1 && t != null) return Style.hasAlbumVinyl(c, t) ? 1 + Style.vinylFor(c, t) : 0;
                return Style.vinylMode(c);
            }
        });
    }

    private void showBackdrops() {
        int[] icons = {R.drawable.ic_lights, R.drawable.ic_fluid};
        Sheet.live(this, "Fond").tiles(new Sheet.Tiles() {
            @Override public Sheet.Tile[] list(int scope) {
                Sheet.Tile[] l = new Sheet.Tile[Style.BACKDROP_NAMES.length];
                for (int i = 0; i < l.length; i++) {
                    final int which = i;
                    l[i] = new Sheet.Tile(Style.SURFACE2, icons[Math.min(i, icons.length - 1)], 24, Style.BACKDROP_NAMES[i],
                            () -> { Style.setBackdropMode(MainActivity.this, which); backdrop.invalidate(); });
                }
                return l;
            }
            @Override public int chosen(int scope) { return Style.backdropMode(MainActivity.this); }
        }).show();
    }

    private void showAccents() {
        Sheet.live(this, "Couleur d'accent").tiles(new Sheet.Tiles() {
            @Override public Sheet.Tile[] list(int scope) {
                Sheet.Tile[] l = new Sheet.Tile[Style.ACCENTS.length];
                for (int i = 0; i < l.length; i++) {
                    final int which = i;
                    int sw = i == 0 ? Style.paletteColor(0, 0) : i == 7 ? Style.paletteColor(1, 0) : i == 8 ? Style.paletteColor(2, 0) : Style.ACCENTS[i];
                    Runnable run = () -> { Style.setAccentMode(MainActivity.this, which); library.refresh(); };
                    // pochette sans palette : un rond neutre avec l'icône d'album
                    l[i] = sw == 0 ? new Sheet.Tile(Style.SURFACE3, R.drawable.ic_album, 20, Style.ACCENT_NAMES[i], run)
                            : new Sheet.Tile(sw, 0, 0, Style.ACCENT_NAMES[i], run);
                }
                return l;
            }
            @Override public int chosen(int scope) { return Style.accentMode(MainActivity.this); }
        }).show();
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
        if (!two && notes.length() > 600) notes = notes.substring(0, 600) + "…";
        Sheet.confirm(this, "Spin v" + r.version + " est disponible",
                (notes.isEmpty() ? "" : notes + "\n\n") + "Vous avez la v" + appVersion()
                        + ". Votre bibliothèque et votre file d'attente sont conservées.",
                R.drawable.ic_update, "Mettre à jour", false, () -> startUpdate(r), "Plus tard");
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

    private static final String QUIT = "Appuyez encore sur Retour pour quitter Spin";
    private long backAt;
    /** Le mot du premier Retour, dans la barre du haut de l'écran du bas : le regard et les pouces y sont. */
    private TextView quitView;
    private final Runnable quitOff = () -> fade(quitView, false);

    private void showQuit() {
        quitView.removeCallbacks(quitOff);
        fade(quitView, true);
        quitView.postDelayed(quitOff, 2000);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() { handleBack(); }   // Android 12 et avant

    private void handleBack() {
        if (two) {
            // même effet quel que soit l'écran touché en dernier ; la fenêtre du bas ne se ferme jamais ainsi
            if (topField.isOpen()) { topField.close(false); return; }
            if (sheets.isOpen()) { sheets.dismiss(); return; }
            if (fxOpen) { showFx(false); return; }
        }
        if (library.getVisibility() == View.VISIBLE) { library.back(); return; }
        if (fxSheet.getVisibility() == View.VISIBLE) { showFx(false); return; }
        if (!two && !screenShown) { setLyrics(false); return; }   // un écran : Retour ramène d'abord le disque
        // pas de sortie par accident : il faut appuyer deux fois
        long now = System.currentTimeMillis();
        if (now - backAt > 2000) { backAt = now; if (two) showQuit(); else toast(QUIT); return; }
        moveTaskToBack(true); // la musique continue
    }

    /** À l'écran : la sortie audio est prête et l'horloge du lecteur tourne. */
    private void wake() {
        visible = true;
        lastTouch = android.os.SystemClock.uptimeMillis();
        engine.startOutput();
        h.removeCallbacks(tick);
        h.post(tick);
    }

    /** Hors de l'écran : l'horloge s'arrête ; en pause et sans service, on libère la sortie audio. */
    private void sleep() {
        visible = false;
        h.removeCallbacks(tick);
        if (isChangingConfigurations()) return;
        if (!player.playing() && !PlaybackService.running) engine.shutdown();
    }

    @Override
    protected void onStart() {
        super.onStart();
        started = true;
        dual.start();
        if (two) wake();   // deux écrans : l'horloge tourne de onStart à onStop, même en pause
        // écran du bas attendu mais refusé : retour au portrait demandé dans onCreate
        else if (getRequestedOrientation() != ActivityInfo.SCREEN_ORIENTATION_PORTRAIT)
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
    }

    @Override
    public void onConfigurationChanged(android.content.res.Configuration c) {
        super.onConfigurationChanged(c);
        dual.configured();
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        wake();
        library.onResume();
        if (pendingUpdate != null && getPackageManager().canRequestPackageInstalls()) {
            Updater.Release r = pendingUpdate;
            pendingUpdate = null;
            startUpdate(r);
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        resumed = false;
        player.save();
        if (!two) sleep();   // deux écrans : une simple demande d'autorisation n'arrête rien en bas
    }

    @Override
    protected void onStop() {
        super.onStop();
        started = false;
        if (two) sleep();
        dual.stop();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        h.removeCallbacks(tick);
        dual.stop();
    }
}
