package com.spin.player;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.LruCache;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.inputmethod.InputMethodManager;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * La bibliothèque, par-dessus le lecteur : onglets Morceaux, Albums, Artistes, Dossiers,
 * Jellyfin et File d'attente ; recherche ; on descend dans un album ou un artiste et
 * « ← » remonte.
 */
final class LibraryPanel extends LinearLayout {
    interface Host {
        void close();
        void addFolder();
        void rescan();
        void toast(String s);
        void openUrl(String url);
    }

    static final String[] TABS = {"MORCEAUX", "ALBUMS", "ARTISTES", "DOSSIERS", "JELLYFIN", "PLEX", "FILE"};
    static final int T_TRACKS = 0, T_ALBUMS = 1, T_ARTISTS = 2, T_FOLDERS = 3, T_JELLYFIN = 4, T_PLEX = 5, T_QUEUE = 6;

    /** Une ligne de liste. */
    static final class Row {
        String title, sub, right, cover;
        boolean action, current;
        Runnable click, longClick;
    }

    /** Un écran de la pile : titre + lignes, ou un formulaire. */
    static final class Page {
        String title;
        List<Row> rows = new ArrayList<>();
        View form;
        String empty;
        Runnable reload;
    }

    private final Host host;
    private final Player player;
    private final float d;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final List<Page> stack = new ArrayList<>();
    private final TextView title;
    private final KeyView back;
    private final EditText search;
    private final ListView list;
    private final FrameLayout content;
    private final TextView emptyView;
    private final List<TextView> tabViews = new ArrayList<>();
    private final HorizontalScrollView tabScroll;
    private final Adapter adapter = new Adapter();
    private List<Row> shown = new ArrayList<>();
    private int tab = T_ALBUMS;
    private int lastQueueVersion = -1;

    private static final LruCache<String, Bitmap> covers = new LruCache<String, Bitmap>(12 * 1024 * 1024) {
        @Override protected int sizeOf(String k, Bitmap b) { return b.getByteCount(); }
    };
    private static final java.util.Set<String> missing = java.util.Collections.synchronizedSet(new java.util.HashSet<>());
    private final ExecutorService pool = Executors.newFixedThreadPool(2);

    LibraryPanel(Context c, Player p, Host host) {
        super(c);
        this.host = host;
        player = p;
        d = c.getResources().getDisplayMetrics().density;
        setOrientation(VERTICAL);
        setBackgroundColor(MainActivity.BODY);
        setPadding(dp(14), dp(12), dp(14), dp(10));
        setClickable(true);

        LinearLayout top = new LinearLayout(c);
        top.setGravity(Gravity.CENTER_VERTICAL);
        back = new KeyView(c, "←", MainActivity.GRAPHITE, MainActivity.CREAM, 0);
        back.setOnClickListener(v -> back());
        top.addView(back, new LayoutParams(dp(52), dp(38)));
        title = new TextView(c);
        title.setTextColor(MainActivity.ON_BODY);
        title.setTextSize(19);
        title.setTypeface(Typeface.create("sans-serif-black", Typeface.NORMAL));
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setPadding(dp(12), 0, dp(8), 0);
        top.addView(title, new LayoutParams(0, -2, 1));
        KeyView close = new KeyView(c, "LECTEUR", MainActivity.GRAPHITE, MainActivity.CREAM, 0);
        close.setOnClickListener(v -> host.close());
        top.addView(close, new LayoutParams(dp(96), dp(38)));
        addView(top, new LayoutParams(-1, -2));

        HorizontalScrollView hs = new HorizontalScrollView(c);
        tabScroll = hs;
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout tabs = new LinearLayout(c);
        for (int i = 0; i < TABS.length; i++) {
            final int t = i;
            TextView tv = new TextView(c);
            tv.setText(TABS[i]);
            tv.setTextSize(12);
            tv.setLetterSpacing(0.08f);
            tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            tv.setGravity(Gravity.CENTER);
            tv.setPadding(dp(14), 0, dp(14), 0);
            tv.setOnClickListener(v -> { if (AudioEngine.shared != null) AudioEngine.shared.clack(); showTab(t); });
            LayoutParams lp = new LayoutParams(-2, dp(32));
            lp.rightMargin = dp(6);
            tabs.addView(tv, lp);
            tabViews.add(tv);
        }
        hs.addView(tabs);
        LayoutParams hl = new LayoutParams(-1, -2);
        hl.topMargin = dp(10);
        addView(hs, hl);

        search = new EditText(c);
        search.setHint("Rechercher");
        search.setSingleLine(true);
        search.setTextSize(15);
        search.setTextColor(MainActivity.ON_STONE);
        search.setHintTextColor(Theme.alpha(MainActivity.ON_STONE, 0x88));
        GradientDrawable sb = new GradientDrawable();
        sb.setColor(MainActivity.STONE);
        sb.setCornerRadius(dp(12));
        search.setBackground(sb);
        search.setPadding(dp(14), 0, dp(14), 0);
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int e) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int e) {}
            @Override public void afterTextChanged(Editable s) { filter(); }
        });
        LayoutParams sl = new LayoutParams(-1, dp(42));
        sl.topMargin = dp(10);
        addView(search, sl);

        content = new FrameLayout(c);
        list = new ListView(c);
        list.setDivider(null);
        list.setSelector(android.R.color.transparent);
        list.setAdapter(adapter);
        list.setFastScrollEnabled(true);
        list.setOnItemClickListener((pa, v, pos, id) -> {
            Row r = shown.get(pos);
            if (r.click != null) { hideKeyboard(); r.click.run(); }
        });
        list.setOnItemLongClickListener((pa, v, pos, id) -> {
            Row r = shown.get(pos);
            if (r.longClick == null) return false;
            r.longClick.run();
            return true;
        });
        content.addView(list, new FrameLayout.LayoutParams(-1, -1));
        emptyView = new TextView(c);
        emptyView.setTextColor(Theme.alpha(MainActivity.ON_BODY, 0xAA));
        emptyView.setTextSize(14);
        emptyView.setGravity(Gravity.CENTER);
        emptyView.setPadding(dp(24), 0, dp(24), 0);
        content.addView(emptyView, new FrameLayout.LayoutParams(-1, -1));
        LayoutParams cl = new LayoutParams(-1, 0, 1);
        cl.topMargin = dp(8);
        addView(content, cl);
        showTab(tab);
    }

    private int dp(float v) { return Math.round(v * d); }

    // ---------- navigation ----------
    void showTab(int t) {
        tab = t;
        for (int i = 0; i < tabViews.size(); i++) {
            TextView tv = tabViews.get(i);
            boolean on = i == t;
            GradientDrawable g = new GradientDrawable();
            g.setCornerRadius(dp(16));
            g.setColor(on ? MainActivity.GRAPHITE : MainActivity.STONE);
            tv.setBackground(g);
            tv.setTextColor(on ? MainActivity.CREAM : MainActivity.ON_STONE);
        }
        revealTab();
        stack.clear();
        push(root(t));
    }

    int tab() { return tab; }

    /** Fait défiler les onglets jusqu'à celui choisi, une fois la mise en page faite. */
    void revealTab() {
        TextView sel = tabViews.get(tab);
        getViewTreeObserver().addOnPreDrawListener(new android.view.ViewTreeObserver.OnPreDrawListener() {
            @Override public boolean onPreDraw() {
                getViewTreeObserver().removeOnPreDrawListener(this);
                tabScroll.scrollTo(Math.max(0, sel.getLeft() - (tabScroll.getWidth() - sel.getWidth()) / 2), 0);
                return true;
            }
        });
        invalidate();
    }

    private void push(Page p) {
        stack.add(p);
        search.setText("");
        render();
    }

    /** true si on a pu remonter d'un cran. */
    boolean back() {
        if (stack.size() > 1) {
            stack.remove(stack.size() - 1);
            Page p = top();
            if (p.reload != null) p.reload.run();
            search.setText("");
            render();
            return true;
        }
        host.close();
        return false;
    }

    private Page top() { return stack.get(stack.size() - 1); }

    /** Recharge l'onglet en cours (après un scan, une connexion…). */
    void refresh() {
        if (stack.isEmpty()) return;
        if (stack.size() == 1) { stack.clear(); push(root(tab)); return; }
        Page p = top();
        if (p.reload != null) { p.reload.run(); render(); }
    }

    /** Appelé régulièrement : la file d'attente suit le lecteur. */
    void tick() {
        if (tab == T_QUEUE && stack.size() == 1 && player.version != lastQueueVersion) {
            lastQueueVersion = player.version;
            int first = list.getFirstVisiblePosition();
            View v0 = list.getChildAt(0);
            int top = v0 == null ? 0 : v0.getTop();
            Page p = top();
            Page n = queuePage();
            p.rows = n.rows;
            filter();
            list.setSelectionFromTop(first, top);
        }
    }

    private void render() {
        Page p = top();
        title.setText(p.title);
        back.setLabel(stack.size() > 1 ? "←" : "✕");
        View old = content.findViewWithTag("form");
        if (old != null) content.removeView(old);
        if (p.form != null) {
            p.form.setTag("form");
            content.addView(p.form, new FrameLayout.LayoutParams(-1, -1));
            list.setVisibility(GONE);
            emptyView.setVisibility(GONE);
            search.setVisibility(GONE);
            return;
        }
        search.setVisibility(VISIBLE);
        list.setVisibility(VISIBLE);
        filter();
        list.setSelection(0);
    }

    private static String fold(String s) {
        if (s == null) return "";
        return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
    }

    private void filter() {
        if (stack.isEmpty()) return;
        Page p = top();
        String q = fold(search.getText().toString().trim());
        List<Row> out = new ArrayList<>();
        for (Row r : p.rows) {
            if (q.isEmpty() || r.action && q.isEmpty() || !r.action && (fold(r.title).contains(q) || fold(r.sub).contains(q))) out.add(r);
        }
        shown = out;
        adapter.notifyDataSetChanged();
        boolean noRows = out.isEmpty() && p.form == null;
        emptyView.setVisibility(noRows ? VISIBLE : GONE);
        emptyView.setText(q.isEmpty() ? (p.empty != null ? p.empty : "Rien ici.") : "Aucun résultat pour « " + search.getText() + " ».");
    }

    private void hideKeyboard() {
        InputMethodManager im = (InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (im != null) im.hideSoftInputFromWindow(getWindowToken(), 0);
    }

    // ---------- pages ----------
    private Page root(int t) {
        switch (t) {
            case T_TRACKS: return trackPage("Morceaux", Library.all(getContext()), true,
                    "Aucun morceau.\n\nAjoutez un dossier de musique (onglet Dossiers) ou connectez un serveur Jellyfin.");
            case T_ALBUMS: return groupsPage("Albums", Library.albums(getContext()), true);
            case T_ARTISTS: return groupsPage("Artistes", Library.artists(getContext()), false);
            case T_FOLDERS: return foldersPage();
            case T_JELLYFIN: return Jellyfin.connected(getContext()) ? jellyfinHome() : jellyfinLogin();
            case T_PLEX: return Plex.connected(getContext()) ? plexHome() : Plex.signedIn(getContext()) ? plexServers() : plexLogin();
            default: return queuePage();
        }
    }

    private Row action(String title, String sub, Runnable click) {
        Row r = new Row();
        r.title = title;
        r.sub = sub;
        r.action = true;
        r.click = click;
        return r;
    }

    private Page trackPage(String title, List<Track> tracks, boolean showAlbum, String empty) {
        Page p = new Page();
        p.title = title;
        p.empty = empty;
        fillTracks(p, tracks, showAlbum);
        return p;
    }

    private void fillTracks(Page p, List<Track> tracks, boolean showAlbum) {
        p.rows.clear();
        if (tracks.isEmpty()) return;
        long total = 0;
        for (Track t : tracks) total += t.durationMs;
        p.rows.add(action("▶  Tout lire", Library.count(tracks.size()) + " · " + Track.clock(total),
                () -> { player.playList(tracks, 0, false); host.close(); }));
        p.rows.add(action("⤮  Aléatoire", null, () -> { player.playList(tracks, -1, true); host.close(); }));
        for (int i = 0; i < tracks.size(); i++) {
            final int idx = i;
            Track t = tracks.get(i);
            Row r = new Row();
            r.title = t.title;
            r.sub = showAlbum ? t.subtitle() : (t.artist != null ? t.artist : "");
            r.right = t.durationMs > 0 ? Track.clock(t.durationMs) : "";
            r.cover = showAlbum ? coverKey(t) : null;
            r.click = () -> { player.playList(tracks, idx, false); host.close(); };
            r.longClick = () -> trackMenu(t);
            p.rows.add(r);
        }
    }

    private void trackMenu(Track t) {
        new AlertDialog.Builder(getContext())
                .setTitle(t.title)
                .setItems(new String[]{"Lire maintenant", "Lire ensuite", "Ajouter à la file"}, (dl, w) -> {
                    if (w == 0) { player.playNow(t); host.close(); }
                    else if (w == 1) { player.playNext(t); host.toast("Lu juste après le morceau en cours"); }
                    else { player.enqueue(t); host.toast("Ajouté à la file"); }
                })
                .show();
    }

    private static String coverKey(Track t) {
        if (t.kind == Track.JELLYFIN) return "jf:" + (t.albumRef != null ? t.albumRef : t.ref);
        if (t.kind == Track.PLEX) return t.albumRef != null ? "px:" + t.albumRef : null;
        return "loc:" + t.ref;
    }

    private Page groupsPage(String title, List<Library.Group> groups, boolean albums) {
        Page p = new Page();
        p.title = title;
        p.empty = "Rien pour l'instant.\n\nAjoutez un dossier de musique (onglet Dossiers) : Spin lit les titres, artistes et albums de vos fichiers.";
        for (Library.Group g : groups) {
            Row r = new Row();
            r.title = g.name;
            r.sub = g.sub;
            r.cover = albums && !g.tracks.isEmpty() ? coverKey(g.tracks.get(0)) : null;
            r.click = () -> push(trackPage(g.name, g.tracks, !albums, null));
            r.longClick = () -> groupMenu(g.name, g.tracks);
            p.rows.add(r);
        }
        return p;
    }

    private void groupMenu(String name, List<Track> tracks) {
        new AlertDialog.Builder(getContext())
                .setTitle(name)
                .setItems(new String[]{"Lire", "Lire en aléatoire", "Ajouter à la file"}, (dl, w) -> {
                    if (w == 0) { player.playList(tracks, 0, false); host.close(); }
                    else if (w == 1) { player.playList(tracks, -1, true); host.close(); }
                    else { for (Track t : tracks) player.enqueue(t); host.toast(tracks.size() > 1 ? tracks.size() + " morceaux ajoutés à la file" : "Ajouté à la file"); }
                })
                .show();
    }

    private Page foldersPage() {
        Page p = new Page();
        p.title = "Dossiers";
        p.rows.add(action("＋  Ajouter un dossier de musique", "Spin parcourt aussi ses sous-dossiers", host::addFolder));
        List<String> fs = Library.folders(getContext());
        if (!fs.isEmpty()) p.rows.add(action("⟳  Rescanner", "Après avoir ajouté ou retiré des fichiers", host::rescan));
        for (String f : fs) {
            Row r = new Row();
            r.title = "📁  " + Library.folderLabel(f);
            r.sub = "Dossier choisi · appui long pour le retirer";
            r.longClick = () -> new AlertDialog.Builder(getContext())
                    .setTitle("Retirer ce dossier ?")
                    .setMessage(Library.folderLabel(f) + "\n\nLes fichiers ne sont pas supprimés : Spin arrête simplement de les lister.")
                    .setPositiveButton("Retirer", (dl, w) -> {
                        List<String> l = Library.folders(getContext());
                        l.remove(f);
                        Library.setFolders(getContext(), l);
                        try {
                            getContext().getContentResolver().releasePersistableUriPermission(Uri.parse(f),
                                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);
                        } catch (Exception ignored) {}
                        host.rescan();
                    })
                    .setNegativeButton("Annuler", null)
                    .show();
            r.click = r.longClick;
            p.rows.add(r);
        }
        for (Library.Group g : Library.folderGroups(getContext())) {
            Row r = new Row();
            r.title = g.name;
            r.sub = g.sub;
            r.cover = coverKey(g.tracks.get(0));
            r.click = () -> push(trackPage(g.name, g.tracks, true, null));
            r.longClick = () -> groupMenu(g.name, g.tracks);
            p.rows.add(r);
        }
        return p;
    }

    private Page queuePage() {
        Page p = new Page();
        p.title = "File d'attente";
        p.empty = "La file est vide.\n\nTouchez un morceau dans la bibliothèque pour la remplir ; appui long sur un morceau pour l'ajouter.";
        List<Track> q = player.queue();
        int cur = player.index();
        if (!q.isEmpty()) p.rows.add(action("✕  Vider la file", Library.count(q.size()), () ->
                new AlertDialog.Builder(getContext()).setTitle("Vider la file d'attente ?")
                        .setPositiveButton("Vider", (dl, w) -> player.clearQueue())
                        .setNegativeButton("Annuler", null).show()));
        for (int i = 0; i < q.size(); i++) {
            final int idx = i;
            Track t = q.get(i);
            Row r = new Row();
            r.title = (i == cur ? "▶  " : "") + t.title;
            r.sub = t.subtitle();
            r.right = t.durationMs > 0 ? Track.clock(t.durationMs) : "";
            r.cover = coverKey(t);
            r.current = i == cur;
            r.click = () -> player.jump(idx);
            r.longClick = () -> new AlertDialog.Builder(getContext())
                    .setTitle(t.title)
                    .setItems(new String[]{"Lire maintenant", "Retirer de la file"}, (dl, w) -> {
                        if (w == 0) player.jump(idx); else player.removeAt(idx);
                    }).show();
            p.rows.add(r);
        }
        lastQueueVersion = player.version;
        return p;
    }

    // ---------- Jellyfin ----------
    private EditText field(LinearLayout form, String label, String hint, String value, int type) {
        TextView l = new TextView(getContext());
        l.setText(label);
        l.setTextSize(12);
        l.setLetterSpacing(0.08f);
        l.setTextColor(MainActivity.ON_BODY);
        l.setPadding(dp(2), dp(12), 0, dp(4));
        form.addView(l);
        EditText e = new EditText(getContext());
        e.setHint(hint);
        e.setText(value);
        e.setSingleLine(true);
        e.setInputType(type);
        e.setTextSize(16);
        e.setTextColor(MainActivity.ON_STONE);
        e.setHintTextColor(Theme.alpha(MainActivity.ON_STONE, 0x77));
        GradientDrawable g = new GradientDrawable();
        g.setColor(MainActivity.STONE);
        g.setCornerRadius(dp(12));
        e.setBackground(g);
        e.setPadding(dp(14), 0, dp(14), 0);
        form.addView(e, new LayoutParams(-1, dp(46)));
        return e;
    }

    private Page jellyfinLogin() {
        Page p = new Page();
        p.title = "Jellyfin";
        android.widget.ScrollView sv = new android.widget.ScrollView(getContext());
        LinearLayout form = new LinearLayout(getContext());
        form.setOrientation(VERTICAL);
        form.setPadding(dp(4), 0, dp(4), dp(20));
        TextView intro = new TextView(getContext());
        intro.setText("Écoutez la musique de votre serveur Jellyfin. Le mot de passe sert uniquement à ouvrir la session : Spin ne garde que le jeton que le serveur lui donne.");
        intro.setTextSize(13);
        intro.setTextColor(Theme.alpha(MainActivity.ON_BODY, 0xCC));
        form.addView(intro);
        EditText url = field(form, "ADRESSE DU SERVEUR", "http://192.168.1.20:8096", Jellyfin.server(getContext()),
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        EditText user = field(form, "UTILISATEUR", "", Jellyfin.userName(getContext()), InputType.TYPE_CLASS_TEXT);
        EditText pass = field(form, "MOT DE PASSE", "vide si aucun", "",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        KeyView go = new KeyView(getContext(), "SE CONNECTER", MainActivity.GRAPHITE, MainActivity.CREAM, 0);
        LayoutParams gl = new LayoutParams(-1, dp(52));
        gl.topMargin = dp(18);
        form.addView(go, gl);
        go.setOnClickListener(v -> {
            String u = url.getText().toString().trim(), n = user.getText().toString().trim(), pw = pass.getText().toString();
            if (u.isEmpty() || n.isEmpty()) { host.toast("Adresse et utilisateur nécessaires"); return; }
            hideKeyboard();
            go.setEnabled(false);
            go.setLabel("CONNEXION…");
            new Thread(() -> {
                String err = null;
                try { Jellyfin.login(getContext(), u, n, pw); }
                catch (Exception e) { err = e.getMessage() != null ? e.getMessage() : "connexion impossible"; }
                final String fe = err;
                h.post(() -> {
                    go.setEnabled(true);
                    go.setLabel("SE CONNECTER");
                    if (fe != null) { host.toast("Jellyfin : " + fe); return; }
                    host.toast("Connecté à " + Jellyfin.serverName(getContext()));
                    if (tab == T_JELLYFIN) showTab(T_JELLYFIN);
                });
            }, "spin-jf-login").start();
        });
        sv.addView(form);
        p.form = sv;
        return p;
    }

    private Page jellyfinHome() {
        Context c = getContext();
        Page p = new Page();
        p.title = Jellyfin.serverName(c);
        p.rows.add(action("💿  Albums", null, () -> pushAsync("Albums", () -> jfAlbumsRows(null))));
        p.rows.add(action("🎤  Artistes", null, () -> pushAsync("Artistes", this::jfArtistRows)));
        p.rows.add(action("🎵  Tous les morceaux", null, () -> pushAsyncTracks("Tous les morceaux", null)));
        p.rows.add(action("⏏  Se déconnecter", Jellyfin.userName(c) + " · " + Jellyfin.server(c), () -> {
            Jellyfin.logout(c);
            showTab(T_JELLYFIN);
        }));
        return p;
    }

    private interface RowsLoader { List<Row> load() throws Exception; }
    private interface TracksLoader { List<Track> load() throws Exception; }

    // ---------- Plex ----------
    private Plex.Pin pin;
    private long pinUntil;
    private TextView pinStatus;
    private KeyView pinKey;

    private Page plexLogin() {
        Page p = new Page();
        p.title = "Plex";
        android.widget.ScrollView sv = new android.widget.ScrollView(getContext());
        LinearLayout form = new LinearLayout(getContext());
        form.setOrientation(VERTICAL);
        form.setPadding(dp(4), 0, dp(4), dp(20));
        TextView intro = new TextView(getContext());
        intro.setText("Écoutez la musique de votre serveur Plex. La connexion se fait sur le site de Plex, dans votre navigateur : Spin ne voit jamais votre mot de passe et ne garde que l'autorisation que Plex lui donne.\n\n1. Touchez le bouton ci-dessous.\n2. Connectez-vous à Plex dans la page qui s'ouvre et acceptez.\n3. Revenez dans Spin.");
        intro.setTextSize(14);
        intro.setTextColor(Theme.alpha(MainActivity.ON_BODY, 0xCC));
        form.addView(intro);
        pinKey = new KeyView(getContext(), "SE CONNECTER AVEC PLEX", MainActivity.GRAPHITE, MainActivity.CREAM, 0);
        LayoutParams gl = new LayoutParams(-1, dp(52));
        gl.topMargin = dp(18);
        form.addView(pinKey, gl);
        pinStatus = new TextView(getContext());
        pinStatus.setTextSize(13);
        pinStatus.setTextColor(Theme.alpha(MainActivity.ON_BODY, 0xAA));
        pinStatus.setPadding(dp(2), dp(14), 0, 0);
        form.addView(pinStatus);
        pinKey.setOnClickListener(v -> startPin());
        if (pin != null && System.currentTimeMillis() < pinUntil) pinStatus.setText("En attente de votre accord sur le site de Plex…");
        sv.addView(form);
        p.form = sv;
        return p;
    }

    private void startPin() {
        pinKey.setEnabled(false);
        pinStatus.setText("Ouverture de la page Plex…");
        new Thread(() -> {
            try {
                Plex.Pin np = Plex.newPin(getContext());
                h.post(() -> {
                    pin = np;
                    pinUntil = System.currentTimeMillis() + 25 * 60_000L;
                    pinKey.setEnabled(true);
                    pinStatus.setText("En attente de votre accord sur le site de Plex…");
                    host.openUrl(Plex.authUrl(getContext(), np));
                    h.removeCallbacks(pollPin);
                    h.postDelayed(pollPin, 2500);
                });
            } catch (Exception e) {
                h.post(() -> {
                    pinKey.setEnabled(true);
                    pinStatus.setText("Plex ne répond pas : " + e.getMessage());
                });
            }
        }, "spin-px-pin").start();
    }

    private final Runnable pollPin = new Runnable() {
        @Override public void run() {
            final Plex.Pin p = pin;
            if (p == null) return;
            if (System.currentTimeMillis() > pinUntil) {
                pin = null;
                if (pinStatus != null) pinStatus.setText("Délai dépassé : touchez à nouveau le bouton.");
                return;
            }
            new Thread(() -> {
                String tok = null, err = null;
                try { tok = Plex.checkPin(getContext(), p); }
                catch (Exception e) { err = e.getMessage(); }
                final String ft = tok, fe = err;
                h.post(() -> {
                    if (pin != p) return;
                    if (ft != null) {
                        pin = null;
                        host.toast("Connecté à Plex");
                        if (tab == T_PLEX) showTab(T_PLEX);
                    } else if (fe != null && fe.contains("expiré")) {
                        pin = null;
                        if (pinStatus != null) pinStatus.setText("Code expiré : touchez à nouveau le bouton.");
                    } else h.postDelayed(pollPin, 2000);
                });
            }, "spin-px-poll").start();
        }
    };

    /** Retour du navigateur : on vérifie tout de suite. */
    void onResume() {
        if (pin != null) { h.removeCallbacks(pollPin); h.post(pollPin); }
    }

    private Page plexServers() {
        Page p = new Page();
        p.title = "Serveurs Plex";
        p.empty = "Recherche de vos serveurs…";
        new Thread(() -> {
            List<Plex.Server> ss = null;
            String err = null;
            try { ss = Plex.servers(getContext()); }
            catch (Exception e) { err = e.getMessage(); }
            final List<Plex.Server> fs = ss;
            final String fe = err;
            h.post(() -> {
                p.rows.clear();
                if (fs == null || fs.isEmpty()) {
                    Row r = new Row();
                    r.title = fs == null ? "⚠  Impossible de lister vos serveurs" : "⚠  Aucun serveur trouvé sur ce compte";
                    r.sub = (fe != null ? fe + " · " : "") + Plex.lastInfo;
                    r.click = () -> new AlertDialog.Builder(getContext()).setTitle(r.title.substring(3))
                            .setMessage(r.sub + "\n\nVérifiez que le serveur est allumé et connecté au même compte Plex que celui utilisé ici.")
                            .setPositiveButton("OK", null).show();
                    p.rows.add(r);
                    p.rows.add(action("⟳  Réessayer", null, () -> showTab(T_PLEX)));
                }
                p.rows.add(action("⌨  Entrer l'adresse du serveur", "Ex. : 192.168.1.20:32400", this::askPlexAddress));
                if (fs != null) {
                    for (Plex.Server s : fs) {
                        Row r = new Row();
                        r.title = "🖥  " + s.name;
                        r.sub = s.conns.isEmpty() ? "aucune adresse" : s.conns.size() + " adresse" + (s.conns.size() > 1 ? "s" : "");
                        r.click = () -> pickServer(s);
                        p.rows.add(r);
                    }
                }
                p.rows.add(action("⏏  Se déconnecter de Plex", "Pour vous reconnecter avec un autre compte",
                        () -> { Plex.logout(getContext()); showTab(T_PLEX); }));
                if (!stack.isEmpty() && top() == p) filter();
                // quel compte est connecté ? (souvent la cause d'une liste vide)
                new Thread(() -> {
                    String acc;
                    try { acc = Plex.account(getContext()); } catch (Exception e) { acc = null; }
                    final String fa = acc;
                    h.post(() -> {
                        if (fa == null || p.rows.isEmpty()) return;
                        Row a = new Row();
                        a.title = "👤  Compte : " + fa;
                        a.sub = (fs == null || fs.isEmpty()) ? "Est-ce bien le compte de votre app Plex ? Sinon, déconnectez-vous et reconnectez-vous avec celui-là." : "";
                        a.click = () -> new AlertDialog.Builder(getContext()).setTitle("Compte Plex connecté")
                                .setMessage(fa + "\n\n" + a.sub).setPositiveButton("OK", null).show();
                        p.rows.add(0, a);
                        if (!stack.isEmpty() && top() == p) filter();
                    });
                }, "spin-px-user").start();
                if (fs != null && fs.size() == 1 && !Plex.connected(getContext())) pickServer(fs.get(0));
            });
        }, "spin-px-servers").start();
        return p;
    }

    private void askPlexAddress() {
        EditText e = new EditText(getContext());
        e.setHint("192.168.1.20:32400");
        e.setSingleLine(true);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        FrameLayout box = new FrameLayout(getContext());
        box.setPadding(dp(20), dp(8), dp(20), 0);
        box.addView(e);
        new AlertDialog.Builder(getContext())
                .setTitle("Adresse du serveur Plex")
                .setMessage("L'adresse IP de votre serveur (TrueNAS…) sur le réseau local, avec le port 32400.")
                .setView(box)
                .setPositiveButton("Connecter", (d, w) -> {
                    String u = e.getText().toString().trim();
                    if (u.isEmpty()) return;
                    host.toast("Connexion à " + u + "…");
                    new Thread(() -> {
                        String err = null;
                        try { Plex.manual(getContext(), u); } catch (Exception ex) { err = ex.getMessage(); }
                        final String fe = err;
                        h.post(() -> {
                            if (fe != null) new AlertDialog.Builder(getContext()).setTitle("Connexion impossible")
                                    .setMessage(fe).setPositiveButton("OK", null).show();
                            else if (tab == T_PLEX) showTab(T_PLEX);
                        });
                    }, "spin-px-manual").start();
                })
                .setNegativeButton("Annuler", null)
                .show();
    }

    private void pickServer(Plex.Server s) {
        host.toast("Connexion à « " + s.name + " »…");
        new Thread(() -> {
            String err = null;
            try { Plex.choose(getContext(), s); }
            catch (Exception e) { err = e.getMessage(); }
            final String fe = err;
            h.post(() -> {
                if (fe != null) { host.toast(fe); return; }
                if (tab == T_PLEX) showTab(T_PLEX);
            });
        }, "spin-px-choose").start();
    }

    private Page plexHome() {
        Context c = getContext();
        Page p = new Page();
        p.title = Plex.serverName(c);
        p.rows.add(action("💿  Albums", null, () -> pushAsync("Albums", () -> pxAlbumRows(null))));
        p.rows.add(action("🎤  Artistes", null, () -> pushAsync("Artistes", this::pxArtistRows)));
        p.rows.add(action("🎵  Tous les morceaux", null, () -> pushTracks("Tous les morceaux", true, () -> Plex.tracks(c, null))));
        p.rows.add(action("🖥  Changer de serveur", Plex.server(c), () -> {
            Plex.sp(c).edit().remove("pxUrl").apply();
            showTab(T_PLEX);
        }));
        p.rows.add(action("⏏  Se déconnecter", null, () -> { Plex.logout(c); showTab(T_PLEX); }));
        return p;
    }

    private List<Row> pxAlbumRows(String artistKey) throws Exception {
        List<Row> rows = new ArrayList<>();
        for (Jellyfin.Item it : Plex.albums(getContext(), artistKey)) {
            Row r = new Row();
            r.title = it.name;
            r.sub = it.sub;
            r.cover = it.thumb != null ? "px:" + it.thumb : null;
            r.click = () -> pushTracks(it.name, false, () -> Plex.tracks(getContext(), it.id));
            rows.add(r);
        }
        return rows;
    }

    private List<Row> pxArtistRows() throws Exception {
        List<Row> rows = new ArrayList<>();
        for (Jellyfin.Item it : Plex.artists(getContext())) {
            Row r = new Row();
            r.title = it.name;
            r.sub = "";
            r.cover = it.thumb != null ? "px:" + it.thumb : null;
            r.click = () -> pushAsync(it.name, () -> pxAlbumRows(it.id));
            rows.add(r);
        }
        return rows;
    }

    /** Page de morceaux chargés depuis un serveur. */
    private void pushTracks(String title, boolean showAlbum, TracksLoader loader) {
        Page p = new Page();
        p.title = title;
        p.empty = "Chargement…";
        push(p);
        new Thread(() -> {
            List<Track> tracks = null;
            String err = null;
            try { tracks = loader.load(); }
            catch (Exception e) { err = e.getMessage(); }
            final List<Track> ft = tracks;
            final String fe = err;
            h.post(() -> {
                if (ft != null) { fillTracks(p, ft, showAlbum); p.empty = "Aucun morceau."; }
                else p.empty = "Le serveur ne répond pas" + (fe != null ? " : " + fe : "");
                if (!stack.isEmpty() && top() == p) filter();
            });
        }, "spin-px").start();
    }

    /** Ouvre une page dont les lignes viennent du serveur. */
    private void pushAsync(String title, RowsLoader loader) {
        Page p = new Page();
        p.title = title;
        p.empty = "Chargement…";
        push(p);
        new Thread(() -> {
            List<Row> rows = null;
            String err = null;
            try { rows = loader.load(); }
            catch (Exception e) { err = e.getMessage(); }
            final List<Row> fr = rows;
            final String fe = err;
            h.post(() -> {
                if (fr != null) { p.rows = fr; p.empty = "Rien sur le serveur."; }
                else p.empty = "Le serveur ne répond pas" + (fe != null ? " : " + fe : "");
                if (!stack.isEmpty() && top() == p) filter();
            });
        }, "spin-jf").start();
    }

    private void pushAsyncTracks(String title, String parentId) {
        Page p = new Page();
        p.title = title;
        p.empty = "Chargement…";
        push(p);
        new Thread(() -> {
            List<Track> tracks = null;
            String err = null;
            try { tracks = Jellyfin.tracks(getContext(), parentId); }
            catch (Exception e) { err = e.getMessage(); }
            final List<Track> ft = tracks;
            final String fe = err;
            h.post(() -> {
                if (ft != null) { fillTracks(p, ft, parentId == null); p.empty = "Aucun morceau."; }
                else p.empty = "Le serveur ne répond pas" + (fe != null ? " : " + fe : "");
                if (!stack.isEmpty() && top() == p) filter();
            });
        }, "spin-jf").start();
    }

    private List<Row> jfAlbumsRows(String artistId) throws Exception {
        List<Row> rows = new ArrayList<>();
        for (Jellyfin.Item it : Jellyfin.albums(getContext(), artistId)) {
            Row r = new Row();
            r.title = it.name;
            r.sub = it.sub;
            r.cover = "jf:" + it.id;
            r.click = () -> pushAsyncTracks(it.name, it.id);
            rows.add(r);
        }
        return rows;
    }

    private List<Row> jfArtistRows() throws Exception {
        List<Row> rows = new ArrayList<>();
        for (Jellyfin.Item it : Jellyfin.artists(getContext())) {
            Row r = new Row();
            r.title = it.name;
            r.sub = "";
            r.cover = "jf:" + it.id;
            r.click = () -> pushAsync(it.name, () -> jfAlbumsRows(it.id));
            rows.add(r);
        }
        return rows;
    }

    // ---------- pochettes ----------
    private void loadCover(String key, ImageView iv) {
        Bitmap b = covers.get(key);
        iv.setTag(key);
        if (b != null) { iv.setImageBitmap(b); return; }
        iv.setImageDrawable(null);
        if (missing.contains(key)) return;
        pool.execute(() -> {
            if (!key.equals(iv.getTag())) return; // ligne déjà réutilisée
            Bitmap bm = null;
            try {
                byte[] data;
                if (key.startsWith("jf:")) data = Jellyfin.fetch(getContext(), Jellyfin.imageUrl(getContext(), key.substring(3), 160));
                else if (key.startsWith("px:")) data = Plex.fetch(getContext(), Plex.imageUrl(getContext(), key.substring(3), 160));
                else {
                    MediaMetadataRetriever r = new MediaMetadataRetriever();
                    try { r.setDataSource(getContext(), Uri.parse(key.substring(4))); data = r.getEmbeddedPicture(); }
                    finally { try { r.release(); } catch (Exception ignored) {} }
                }
                if (data != null) {
                    BitmapFactory.Options o = new BitmapFactory.Options();
                    o.inJustDecodeBounds = true;
                    BitmapFactory.decodeByteArray(data, 0, data.length, o);
                    int s = 1;
                    while (Math.max(o.outWidth, o.outHeight) / (s * 2) >= 128) s *= 2;
                    o = new BitmapFactory.Options();
                    o.inSampleSize = s;
                    bm = BitmapFactory.decodeByteArray(data, 0, data.length, o);
                }
            } catch (Exception ignored) {}
            final Bitmap fb = bm;
            if (fb == null) { missing.add(key); return; }
            covers.put(key, fb);
            h.post(() -> { if (key.equals(iv.getTag())) iv.setImageBitmap(fb); });
        });
    }

    // ---------- lignes ----------
    private final class Adapter extends BaseAdapter {
        @Override public int getCount() { return shown.size(); }
        @Override public Object getItem(int i) { return shown.get(i); }
        @Override public long getItemId(int i) { return i; }

        @Override
        public View getView(int i, View v, ViewGroup parent) {
            Holder hd;
            if (v == null) {
                hd = new Holder();
                LinearLayout row = new LinearLayout(getContext());
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(8), dp(7), dp(8), dp(7));
                row.setMinimumHeight(dp(58));
                hd.art = new ImageView(getContext());
                hd.art.setScaleType(ImageView.ScaleType.CENTER_CROP);
                GradientDrawable ab = new GradientDrawable();
                ab.setColor(MainActivity.STONE);
                ab.setCornerRadius(dp(8));
                hd.art.setBackground(ab);
                hd.art.setOutlineProvider(new ViewOutlineProvider() {
                    @Override public void getOutline(View view, Outline o) { o.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(8)); }
                });
                hd.art.setClipToOutline(true);
                LayoutParams al = new LayoutParams(dp(44), dp(44));
                al.rightMargin = dp(12);
                row.addView(hd.art, al);
                LinearLayout txt = new LinearLayout(getContext());
                txt.setOrientation(VERTICAL);
                hd.title = new TextView(getContext());
                hd.title.setTextSize(15);
                hd.title.setSingleLine(true);
                hd.title.setEllipsize(TextUtils.TruncateAt.END);
                txt.addView(hd.title);
                hd.sub = new TextView(getContext());
                hd.sub.setTextSize(12);
                hd.sub.setSingleLine(true);
                hd.sub.setEllipsize(TextUtils.TruncateAt.END);
                txt.addView(hd.sub);
                row.addView(txt, new LayoutParams(0, -2, 1));
                hd.right = new TextView(getContext());
                hd.right.setTextSize(12);
                hd.right.setTypeface(Typeface.MONOSPACE);
                hd.right.setPadding(dp(8), 0, 0, 0);
                row.addView(hd.right);
                row.setTag(hd);
                v = row;
            } else hd = (Holder) v.getTag();
            Row r = shown.get(i);
            int fg = MainActivity.ON_BODY;
            hd.title.setText(r.title);
            hd.title.setTextColor(r.current ? MainActivity.RED : fg);
            hd.title.setTypeface(Typeface.create(r.action ? "sans-serif-medium" : "sans-serif", Typeface.NORMAL));
            hd.sub.setText(r.sub == null ? "" : r.sub);
            hd.sub.setVisibility(r.sub == null || r.sub.isEmpty() ? GONE : VISIBLE);
            hd.sub.setTextColor(Theme.alpha(fg, 0x99));
            hd.right.setText(r.right == null ? "" : r.right);
            hd.right.setTextColor(Theme.alpha(fg, 0x99));
            if (r.cover != null) {
                hd.art.setVisibility(VISIBLE);
                loadCover(r.cover, hd.art);
            } else {
                hd.art.setTag(null);
                hd.art.setImageDrawable(null);
                hd.art.setVisibility(r.action ? GONE : INVISIBLE);
            }
            if (r.action) {
                GradientDrawable g = new GradientDrawable();
                g.setColor(Theme.alpha(MainActivity.STONE, 0xFF));
                g.setCornerRadius(dp(12));
                v.setBackground(new android.graphics.drawable.InsetDrawable(g, 0, dp(3), 0, dp(3)));
                v.setPadding(dp(16), dp(7), dp(12), dp(7));
            } else {
                v.setBackground(null);
                v.setPadding(dp(8), dp(7), dp(8), dp(7));
            }
            return v;
        }
    }

    private static final class Holder { ImageView art; TextView title, sub, right; }
}
