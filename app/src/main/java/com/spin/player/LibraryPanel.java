package com.spin.player;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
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
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * La bibliothèque : onglets Albums, Artistes, Morceaux, Dossiers, Jellyfin, Plex et File ;
 * albums en grille, pages d'album avec grande pochette, recherche, et un mini-lecteur en bas.
 */
final class LibraryPanel extends LinearLayout {
    interface Host {
        void close();
        void addFolder();
        void rescan();
        void toast(String s);
        /** Deux écrans : une feuille est posée par-dessus la bibliothèque. */
        boolean covered();
        void openUrl(String url);
        void showMenu();
        /** Deux écrans : ouvre le champ du haut pour cette saisie, ou le referme. */
        void input(TopField.Ask a);
        void closeInput();
    }

    static final String[] TABS = {"Accueil", "Albums", "Artistes", "Morceaux", "Genres", "Listes", "File"};
    static final int T_HOME = 0, T_ALBUMS = 1, T_ARTISTS = 2, T_TRACKS = 3, T_GENRES = 4, T_PLAYLISTS = 5, T_QUEUE = 6;
    /** Écran Sources (dossiers et serveurs) : hors des onglets. */
    static final int T_SOURCES = 7;

    /** Affichages : grandes pochettes (2 colonnes, 3 avec deux écrans), petites (3, ou 5), liste, étagère (albums). */
    static final int V_LARGE = 0, V_SMALL = 1, V_LIST = 2, V_SHELF = 3;

    /** Une ligne (ou une case de grille). */
    static final class Row {
        String title, sub, right, cover, number;
        /** Album : sa clé, qui choisit la planche de l'étagère. */
        String key;
        /** Album : date d'ajout du morceau qui donne la pochette (tri par couleur). */
        long added;
        int icon;
        boolean action, current, round, warn, section;
        /** Action qui détruit (texte et icône en Style.DANGER) ; separator : 24 dp d'espace puis un trait. */
        boolean danger, separator;
        /** Ligne d'état (avec action) : texte seul en TEXT3, 48 dp, non touchable. */
        boolean note;
        /** En liste : une tuile d'icône ; en grille : la pochette. */
        boolean iconTile;
        /** Carrousel horizontal (accueil) ; style : 0 pochettes, 1 cartes DJ. */
        List<Row> carousel;
        int carouselStyle;
        int tint;
        Runnable click, longClick;
        /** Liste de lecture représentée : nombre et pochette relus au Retour (contenu lu entre-temps). */
        Playlists.Pl pl;
    }

    /** En-tête d'une page d'album ou de liste de morceaux. */
    static final class Header {
        String cover, title, sub;
        /** Page d'album : l'artiste sous le titre (touchable s'il a sa page), ou null. */
        String artist;
        /** Sa page dans la bibliothèque, cherchée une fois (la recherche parcourt tous les artistes). */
        String artistTarget;
        boolean artistResolved;
        Runnable play, shuffle;
        /** Liste de serveur pas encore lue : 0 morceaux affichés, 1 chargement, 2 erreur (raison, Réessayer). */
        int state;
        String error;
        Runnable retry;
    }

    static final int H_LOADING = 1, H_ERROR = 2;

    /** Un écran de la pile. */
    static final class Page {
        String title;
        List<Row> rows = new ArrayList<>();
        View form;
        String empty;
        int emptyIcon = R.drawable.ic_library;
        String emptyAction;
        Runnable emptyRun;
        Runnable reload;
        boolean grid;
        /** Onglet Albums : ligne de tri en tête, tri par couleur possible. */
        boolean sortable;
        /** Affichage réglable (clé de préférence) ; null : fixe. */
        String viewKey;
        int viewDefault = V_LARGE;
        Header header;
        /** Racine d'un onglet (sinon page empilée). */
        boolean root;
        /** Identité de la page (album, artiste…) : pas deux fois de suite dans la pile. */
        String key;
        /** Défilement gardé quand on empile une page par-dessus. */
        int pos, off;
        /** Recherche en cours quand on a empilé une page par-dessus (null : aucune) ; pos compte dans ses résultats. */
        String query;
        /** Le ⋮ du haut : actions de cette page (null : menu de Spin) et sa description TalkBack. */
        Runnable menu;
        String menuDesc;
        /** Morceaux de la page (pages de morceaux) ; menuNeedsTracks : ⋮ masqué quand il n'y en a pas. */
        List<Track> tracks;
        boolean menuNeedsTracks;
    }

    /** Album aux artistes mêlés : pas de page d'artiste derrière (même texte que Library). */
    private static final String VARIOUS = "Artistes variés";

    private int viewMode(Page p) {
        if (p.viewKey == null) return p.grid ? V_LARGE : V_LIST;
        return getContext().getSharedPreferences("spin", Context.MODE_PRIVATE).getInt("view_" + p.viewKey, p.viewDefault);
    }

    // ---------- deux écrans ----------
    /** La bibliothèque est sur l'écran du bas : plus de colonnes, saisies dans le champ du haut. */
    private boolean two;
    /** Recherche en cours de frappe en haut : onglets et mini-lecteur laissent la place aux résultats. */
    private boolean typing;
    /** Défilement retrouvé quand la vue change de fenêtre (une ListView détachée repart du début). */
    private int keptPos, keptOff;
    private boolean kept;

    /** Passe d'un écran à deux, ou l'inverse, sur la même page, au même endroit, avec la même recherche. */
    void setTwoScreens(boolean on) {
        if (on == two) return;
        if (!kept) keep();
        int first = keptPos, off = keptOff;
        kept = false;
        Row at = rowAt(shown, first);
        Row[] under = new Row[stack.size()];
        for (int i = 0; i < under.length - 1; i++) under[i] = rowAt(lines(stack.get(i), sought(stack.get(i))), stack.get(i).pos);
        two = on;
        typing = false;
        for (int i = 0; i < under.length - 1; i++) stack.get(i).pos = lineOf(lines(stack.get(i), sought(stack.get(i))), under[i], stack.get(i).pos);
        fieldMode(search, this::openSearchField);
        for (Page p : stack) if (p.form != null) for (EditText e : fields(p.form)) {
            fieldMode(e, () -> openField(e));
            e.setSelection(e.length());
        }
        search.setSelection(search.length());   // recopié du champ du haut : le curseur y était resté au début
        list.setAdapter(adapter);   // les lignes gardées n'ont plus les bonnes tailles
        filter();
        list.setSelectionFromTop(lineOf(shown, at, first), off);
        refreshTyping();
    }

    /**
     * Retient la première ligne vraiment visible. Une ligne cachée dans la marge du haut ne compte pas : avec une manette
     * ou un clavier, la liste la ramènerait entière à l'écran, et reculerait d'une ligne à chaque passage.
     */
    private void keep() {
        kept = true;
        keptPos = list.getFirstVisiblePosition();
        keptOff = topOffset();
        View v0 = list.getChildAt(0), v1 = list.getChildAt(1);
        if (v1 == null || v0.getBottom() > list.getPaddingTop()) return;
        keptPos++;
        keptOff = v1.getTop() - list.getPaddingTop();
    }

    /** Décalage de la première ligne, tel que l'attend setSelectionFromTop (qui ajoute la marge de la liste). */
    private int topOffset() {
        View v0 = list.getChildAt(0);
        return v0 == null ? 0 : v0.getTop() - list.getPaddingTop();
    }

    /** Recherche gardée d'une page empilée dessous, prête pour lines(). */
    private static String sought(Page p) { return p.query == null ? "" : fold(p.query.trim()); }

    /** Première case de la ligne i, pour la retrouver quand le nombre de colonnes change. */
    private static Row rowAt(List<Object> lines, int i) {
        Object o = i >= 0 && i < lines.size() ? lines.get(i) : null;
        return o instanceof Row[] ? ((Row[]) o)[0] : o instanceof Row ? (Row) o : null;
    }

    private static int lineOf(List<Object> lines, Row r, int fallback) {
        if (r != null) for (int i = 0; i < lines.size(); i++) {
            Object o = lines.get(i);
            if (o == r) return i;
            if (o instanceof Row[]) for (Row x : (Row[]) o) if (x == r) return i;
        }
        return Math.max(0, Math.min(fallback, lines.size() - 1));
    }

    @Override protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (!kept) keep();
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (kept) { kept = false; list.setSelectionFromTop(keptPos, keptOff); }
    }

    /** Avec deux écrans, un champ garde son aspect mais devient un bouton qui ouvre le champ du haut. */
    private void fieldMode(EditText e, Runnable open) {
        e.setFocusable(!two);
        e.setFocusableInTouchMode(!two);
        e.setCursorVisible(!two);
        e.setLongClickable(!two);
        e.setOnClickListener(two ? v -> open.run() : null);
    }

    private static List<EditText> fields(View v) {
        List<EditText> l = new ArrayList<>();
        if (v instanceof EditText) l.add((EditText) v);
        else if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) l.addAll(fields(((ViewGroup) v).getChildAt(i)));
        return l;
    }

    private void openSearchField() {
        TopField.Ask a = new TopField.Ask("Rechercher");
        a.hint = "Rechercher";
        a.text = search.getText().toString();
        a.action = android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH;
        a.change = search::setText;
        a.closed = () -> { typing = false; refreshTyping(); };
        host.input(a);
        typing = true;
        refreshTyping();
    }

    /** Champ d'un formulaire : « Suivant » mène au champ d'après, « OK » au dernier. */
    private void openField(EditText e) {
        List<EditText> all = fields((View) e.getParent());
        int i = all.indexOf(e);
        TopField.Ask a = new TopField.Ask((String) e.getTag());
        a.hint = e.getHint() != null ? e.getHint().toString() : "";
        a.text = e.getText().toString();
        a.type = e.getInputType();
        a.change = e::setText;
        if (i + 1 < all.size()) {
            a.action = android.view.inputmethod.EditorInfo.IME_ACTION_NEXT;
            a.next = () -> openField(all.get(i + 1));
        }
        e.requestRectangleOnScreen(new android.graphics.Rect(0, 0, e.getWidth(), e.getHeight()));
        host.input(a);
    }

    private void refreshTyping() {
        Page p = stack.isEmpty() ? null : top();
        tabScroll.setVisibility(typing || p == null || !p.root || tab == T_SOURCES ? GONE : VISIBLE);
        mini.update();
    }

    private void cycleView() {
        Page p = top();
        if (p.viewKey == null) return;
        int old = viewMode(p);
        // les albums ont l'étagère en plus, entre les petites pochettes et la liste
        int m = !"albums".equals(p.viewKey) ? (old + 1) % 3
                : old == V_LARGE ? V_SMALL : old == V_SMALL ? V_SHELF : old == V_SHELF ? V_LIST : V_LARGE;
        reflow(() -> getContext().getSharedPreferences("spin", Context.MODE_PRIVATE).edit().putInt("view_" + p.viewKey, m).apply());
        host.toast(viewName(m));
        updateViewBtn();
    }

    private static String viewName(int m) {
        return m == V_LARGE ? "Grandes pochettes" : m == V_SMALL ? "Petites pochettes" : m == V_SHELF ? "Étagère" : "Liste";
    }

    /** Refait les lignes après un changement de disposition : le premier album visible reste en haut. */
    private void reflow(Runnable change) {
        keep();
        int first = keptPos, off = keptOff;
        kept = false;
        Row at = rowAt(shown, first);
        Row[] under = new Row[stack.size()];
        for (int i = 0; i < under.length - 1; i++) under[i] = rowAt(lines(stack.get(i), sought(stack.get(i))), stack.get(i).pos);
        change.run();
        for (int i = 0; i < under.length - 1; i++) stack.get(i).pos = lineOf(lines(stack.get(i), sought(stack.get(i))), under[i], stack.get(i).pos);
        filter();
        list.setSelectionFromTop(lineOf(shown, at, first), at == null ? off : 0);
    }

    /** Étagère : 3 colonnes, 5 avec deux écrans ; 2 et 3 en grande police ou sous 300 dp de large. */
    private int shelfCols() {
        int w = list.getWidth() > 0 ? list.getWidth() : dp(getResources().getConfiguration().screenWidthDp);
        boolean narrow = getResources().getConfiguration().fontScale >= 1.3f || w < dp(300);
        return two ? (narrow ? 3 : 5) : narrow ? 2 : 3;
    }

    private void updateViewBtn() {
        Page p = stack.isEmpty() ? null : top();
        boolean on = p != null && p.viewKey != null && p.form == null;
        viewBtn.setVisibility(on ? VISIBLE : GONE);
        if (on) {
            int m = viewMode(p);
            viewBtn.setIcon(m == V_LARGE ? R.drawable.ic_grid : m == V_SMALL ? R.drawable.ic_grid_small
                    : m == V_SHELF ? R.drawable.ic_shelf : R.drawable.ic_list);
            viewBtn.setContentDescription("Affichage : " + viewName(m));
        }
    }

    private final Host host;
    private final Player player;
    private final float d;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final List<Page> stack = new ArrayList<>();
    private final TextView title;
    private final IconButton back, homeBtn, searchBtn, viewBtn, more;
    private final EditText search;
    private final View searchBox;
    private final ListView list;
    private final FrameLayout content;
    private final LinearLayout emptyBox;
    private final ImageView emptyIcon;
    private final TextView emptyText, emptyAction;
    private final HorizontalScrollView tabScroll;
    private final List<TextView> tabViews = new ArrayList<>();
    private final Adapter adapter = new Adapter();
    private List<Object> shown = new ArrayList<>();
    /** Les lignes affichées sont celles de l’étagère, avec ce nombre de colonnes. */
    private boolean shelf;
    /** Albums triés par couleur : lecture en fond, instantané qui range la page, et ce qui la retient. */
    private boolean sortColor, readLater, touching, scrolling;
    private final CoverColors reader = new CoverColors();
    private java.util.Map<String, CoverColors.Entry> colors;
    private int colorsRevision, colorTotal;
    private long lastApply;
    private List<Row> colorRows;
    private TextView sortStatus;
    private int shelfColsShown;
    private int tab = T_HOME, prevTab = -1;
    /** Ouverte depuis le lecteur : Retour sur la première page de la pile referme la bibliothèque. */
    private boolean fromPlayer;
    /** Au-delà, la plus ancienne page (après la racine) est oubliée. */
    private static final int MAX_DEPTH = 12;
    private int lastQueueVersion = -1;
    private final MiniPlayer mini;

    private static final LruCache<String, Bitmap> covers = new LruCache<String, Bitmap>(24 * 1024 * 1024) {
        @Override protected int sizeOf(String k, Bitmap b) { return b.getByteCount(); }
    };
    private static final java.util.Set<String> missing = java.util.Collections.synchronizedSet(new java.util.HashSet<>());
    /** Pochettes de serveur non lues faute de réseau : réessayées à la prochaine relecture des listes. */
    private static final java.util.Set<String> failed = java.util.Collections.synchronizedSet(new java.util.HashSet<>());
    private final ExecutorService pool = Executors.newFixedThreadPool(3);

    LibraryPanel(Context c, Player p, Host host) {
        super(c);
        this.host = host;
        player = p;
        d = c.getResources().getDisplayMetrics().density;
        setOrientation(VERTICAL);
        setBackgroundColor(Style.BG);
        setClickable(true);
        sortColor = c.getSharedPreferences("spin", Context.MODE_PRIVATE).getInt("sort_albums", 0) == 1;
        if (sortColor) CoverColors.preload(c);

        // barre du haut
        LinearLayout top = new LinearLayout(c);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(dp(8), dp(8), dp(8), 0);
        back = new IconButton(c, R.drawable.ic_back, 24, "Retour");
        back.setOnClickListener(v -> back());   // exactement comme la touche Retour
        top.addView(back, new LayoutParams(dp(48), dp(48)));
        homeBtn = new IconButton(c, R.drawable.ic_home, 24, "Accueil");
        homeBtn.setOnClickListener(v -> selectTab(T_HOME));
        top.addView(homeBtn, new LayoutParams(dp(48), dp(48)));
        title = new TextView(c);
        title.setTextColor(Style.TEXT);
        title.setTypeface(Style.bold());
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setPadding(dp(8), 0, dp(8), 0);
        top.addView(title, new LayoutParams(0, -2, 1));
        viewBtn = new IconButton(c, R.drawable.ic_grid, 22, "Affichage");
        viewBtn.setOnClickListener(v -> cycleView());
        top.addView(viewBtn, new LayoutParams(dp(48), dp(48)));
        searchBtn = new IconButton(c, R.drawable.ic_search, 24, "Rechercher");
        searchBtn.setColor(Style.TEXT2);
        searchBtn.setOnClickListener(v -> toggleSearch());
        top.addView(searchBtn, new LayoutParams(dp(48), dp(48)));
        more = new IconButton(c, R.drawable.ic_more, 24, "Menu de Spin");
        // le ⋮ ouvre les actions de la page affichée (album, artiste, liste…), sinon le menu de Spin
        more.setOnClickListener(v -> {
            Page pg = stack.isEmpty() ? null : top();
            if (pg != null && pg.menu != null) pg.menu.run();
            else host.showMenu();
        });
        top.addView(more, new LayoutParams(dp(48), dp(48)));
        addView(top, new LayoutParams(-1, -2));

        // onglets
        HorizontalScrollView hs = new HorizontalScrollView(c);
        tabScroll = hs;
        hs.setHorizontalScrollBarEnabled(false);
        hs.setClipToPadding(false);
        hs.setPadding(dp(12), 0, dp(12), 0);
        LinearLayout tabs = new LinearLayout(c);
        for (int i = 0; i < TABS.length; i++) {
            final int t = i;
            TextView tv = new TextView(c);
            tv.setText(TABS[i]);
            tv.setTextSize(15);
            tv.setTypeface(Style.medium());
            tv.setGravity(Gravity.CENTER);
            tv.setPadding(dp(12), 0, dp(12), dp(4));
            tv.setOnClickListener(v -> selectTab(t));
            tabs.addView(tv, new LayoutParams(-2, dp(44)));
            tabViews.add(tv);
        }
        hs.addView(tabs);
        addView(hs, new LayoutParams(-1, -2));

        // recherche (masquée par défaut)
        LinearLayout sb = new LinearLayout(c);
        sb.setGravity(Gravity.CENTER_VERTICAL);
        sb.setBackground(Style.round(Style.SURFACE2, dp(22)));
        sb.setPadding(dp(14), 0, dp(6), 0);
        ImageView si = new ImageView(c);
        si.setImageResource(R.drawable.ic_search);
        si.setImageTintList(android.content.res.ColorStateList.valueOf(Style.TEXT3));
        sb.addView(si, new LayoutParams(dp(20), dp(20)));
        search = new EditText(c);
        search.setHint("Rechercher");
        search.setSingleLine(true);
        search.setTextSize(15);
        search.setTextColor(Style.TEXT);
        search.setHintTextColor(Style.TEXT3);
        search.setBackground(null);
        search.setPadding(dp(10), 0, dp(10), 0);
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int e) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int e) {}
            @Override public void afterTextChanged(Editable s) { filter(); }
        });
        sb.addView(search, new LayoutParams(0, -1, 1));
        IconButton clear = new IconButton(c, R.drawable.ic_close, 18, "Effacer");
        clear.setColor(Style.TEXT2);
        clear.setOnClickListener(v -> { search.setText(""); toggleSearch(); });
        sb.addView(clear, new LayoutParams(dp(36), dp(36)));
        searchBox = sb;
        LayoutParams sl = new LayoutParams(-1, dp(44));
        sl.setMargins(dp(16), dp(6), dp(16), dp(4));
        addView(sb, sl);
        sb.setVisibility(GONE);

        // contenu
        content = new FrameLayout(c);
        list = new ListView(c);
        list.setDivider(null);
        list.setSelector(android.R.color.transparent);
        list.setAdapter(adapter);
        list.setClipToPadding(false);
        list.setPadding(0, dp(4), 0, dp(12));
        list.setVerticalScrollBarEnabled(false);
        list.setOverScrollMode(OVER_SCROLL_NEVER);
        // fenêtre redimensionnée : l'étagère peut changer de nombre de colonnes
        list.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l != or - ol && shelf && shelfColsShown != shelfCols()) h.post(() -> { if (shelf) reflow(() -> {}); });
        });
        list.setOnScrollListener(new android.widget.AbsListView.OnScrollListener() {
            @Override public void onScrollStateChanged(android.widget.AbsListView v, int state) {
                scrolling = state != SCROLL_STATE_IDLE;
                if (!scrolling) h.post(applyColors);   // de retour en haut : le nouvel ordre s'applique
            }
            @Override public void onScroll(android.widget.AbsListView v, int first, int visible, int total) {}
        });
        content.addView(list, new FrameLayout.LayoutParams(-1, -1));

        emptyBox = new LinearLayout(c);
        emptyBox.setOrientation(VERTICAL);
        emptyBox.setGravity(Gravity.CENTER);
        emptyBox.setPadding(dp(40), 0, dp(40), dp(40));
        emptyIcon = new ImageView(c);
        emptyIcon.setImageTintList(android.content.res.ColorStateList.valueOf(Style.TEXT3));
        emptyBox.addView(emptyIcon, new LayoutParams(dp(56), dp(56)));
        emptyText = new TextView(c);
        emptyText.setTextColor(Style.TEXT2);
        emptyText.setTextSize(15);
        emptyText.setGravity(Gravity.CENTER);
        emptyText.setLineSpacing(0, 1.15f);
        LayoutParams el = new LayoutParams(-2, -2);
        el.topMargin = dp(16);
        emptyBox.addView(emptyText, el);
        emptyAction = pill(c, "", true, R.drawable.ic_add);
        LayoutParams eal = new LayoutParams(-2, dp(48));
        eal.topMargin = dp(24);
        emptyBox.addView(emptyAction, eal);
        content.addView(emptyBox, new FrameLayout.LayoutParams(-1, -1));
        addView(content, new LayoutParams(-1, 0, 1));

        mini = new MiniPlayer(c);
        LayoutParams ml = new LayoutParams(-1, dp(64));
        ml.setMargins(dp(10), dp(4), dp(10), dp(10));
        addView(mini, ml);
        showTab(tab);
    }

    private int dp(float v) { return Math.round(v * d); }

    /** Bouton en pilule : plein (couleur d'accent) ou discret. */
    static TextView pill(Context c, String text, boolean primary, int icon) {
        float d = c.getResources().getDisplayMetrics().density;
        TextView t = new TextView(c);
        t.setText(text);
        t.setTextSize(15);
        t.setTypeface(Style.medium());
        t.setGravity(Gravity.CENTER);
        t.setPadding(Math.round(20 * d), 0, Math.round(22 * d), 0);
        int fg = primary ? Style.onAccent(Style.accent) : Style.TEXT;
        t.setTextColor(fg);
        t.setBackground(Style.ripple(primary ? Style.accentRound(Style.accent, 24 * d, d) : Style.round(Style.SURFACE2, 24 * d), 24 * d));
        if (icon != 0) {
            Drawable ic = c.getDrawable(icon).mutate();
            ic.setTint(fg);
            int s = Math.round(20 * d);
            ic.setBounds(0, 0, s, s);
            t.setCompoundDrawables(ic, null, null, null);
            t.setCompoundDrawablePadding(Math.round(8 * d));
            // icône + texte centrés ensemble dans les boutons larges
            t.addOnLayoutChangeListener((v, l, tp, r, b, ol, ot, or, ob) -> {
                int content = s + Math.round(8 * d) + Math.round(t.getPaint().measureText(t.getText().toString()));
                int pad = Math.max(Math.round(16 * d), (r - l - content) / 2);
                if (pad != t.getPaddingLeft()) t.post(() -> t.setPadding(pad, 0, pad, 0));
            });
        }
        return t;
    }

    void setInsets(int topInset, int bottomInset) {
        setPadding(0, topInset, 0, bottomInset);
    }

    // ---------- navigation ----------
    /** Toucher un onglet (ou Accueil) : on navigue par les onglets, Retour suit la règle des onglets. */
    private void selectTab(int t) {
        fromPlayer = false;
        showTab(t);
    }

    void showTab(int t) {
        if (t == T_SOURCES && tab != T_SOURCES) prevTab = getVisibility() == VISIBLE ? tab : -1;
        markTab(t);
        revealTab();
        stack.clear();
        failed.clear();   // pochettes de serveur non lues : on les redemande
        // à l'ouverture de l'onglet, on range d'après tout ce qui est connu
        if (t == T_ALBUMS && sortColor) takeColors();
        push(rootPage(t));
        if (t == T_ALBUMS) readColors();
    }

    /** Onglet souligné, sans changer de page. */
    private void markTab(int t) {
        tab = t;
        for (int i = 0; i < tabViews.size(); i++) {
            TextView tv = tabViews.get(i);
            boolean on = i == t;
            tv.setTextColor(on ? Style.TEXT : Style.TEXT3);
            tv.setBackground(on ? new Underline(Style.accentInk, d) : null);
        }
    }

    private Page rootPage(int t) {
        Page p = root(t);
        p.root = true;
        return p;
    }

    /**
     * La bibliothèque s'ouvre depuis le lecteur sur la page qu'elle montrait : seule cette page reste dans la pile,
     * un Retour y ramène au lecteur (on n'y revoit pas des pages de la visite précédente).
     */
    void enterFromPlayer() {
        fromPlayer = true;
        prevTab = -1;
        while (stack.size() > 1) stack.remove(0);
    }

    /** Sur la racine d'un onglet (et non sur une page empilée). */
    private boolean atRoot() { return !stack.isEmpty() && stack.size() == 1 && top().root; }

    int tab() { return tab; }

    void revealTab() {
        if (tab >= tabViews.size()) return;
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
        // même page déjà en haut : on ne l'empile pas une seconde fois
        if (p.key != null && !stack.isEmpty() && p.key.equals(top().key)) return;
        if (!stack.isEmpty()) {
            // on retrouvera la page de dessous où on l'a laissée
            Page under = top();
            under.pos = list.getFirstVisiblePosition();
            under.off = topOffset();
            String q = searchBox.getVisibility() == VISIBLE ? search.getText().toString() : "";
            under.query = q.trim().isEmpty() ? null : q;
        }
        stack.add(p);
        if (stack.size() > MAX_DEPTH) stack.remove(1);
        if (searchBox.getVisibility() == VISIBLE) { search.setText(""); searchBox.setVisibility(GONE); searchBtn.setActive(false); hideKeyboard(); }
        render();
    }

    /** Vrai quand Retour (recherche fermée) referme la bibliothèque. */
    private boolean backCloses() {
        if (stack.size() > 1) return false;
        if (atRoot() && tab == T_SOURCES && prevTab >= 0) return false;
        if (fromPlayer) return true;
        return !atRoot() || tab == T_HOME || tab == T_SOURCES;
    }

    boolean back() {
        if (searchBox.getVisibility() == VISIBLE) { toggleSearch(); return true; }
        if (stack.size() > 1) {
            stack.remove(stack.size() - 1);
            Page p = top();
            if (p.reload != null) p.reload.run();
            if (p.root) syncPlaylistRows(p.rows);
            if (p.query != null) {   // page ouverte depuis une recherche : on la retrouve, sans rouvrir le clavier
                searchBox.setVisibility(VISIBLE);
                searchBtn.setActive(true);
                search.setText(p.query);
                search.setSelection(search.length());
                p.query = null;
            }
            render();
            list.setSelectionFromTop(p.pos, p.off);
            h.post(applyColors);
            return true;
        }
        if (atRoot() && tab == T_SOURCES && prevTab >= 0) { showTab(prevTab); return true; }
        if (!backCloses()) { showTab(T_HOME); return true; }
        host.close();
        return false;
    }

    private Page top() { return stack.get(stack.size() - 1); }

    void refresh() {
        if (stack.isEmpty()) return;
        if (atRoot()) {
            // on garde la position de défilement (l'index des serveurs peut arriver pendant qu'on fait défiler)
            int first = list.getFirstVisiblePosition();
            int topY = topOffset();
            stack.clear();
            stack.add(rootPage(tab));
            render(false);
            list.setSelectionFromTop(first, topY);
            if (tab == T_ALBUMS) { readColors(); h.post(applyColors); }
            return;
        }
        Page p = top();
        if (p.reload != null) { p.reload.run(); render(false); }
    }

    /** Appelé régulièrement : mini-lecteur et file d'attente suivent la lecture. */
    void tick() {
        mini.update();
        if (tab == T_QUEUE && atRoot() && player.version != lastQueueVersion) {
            lastQueueVersion = player.version;
            int first = list.getFirstVisiblePosition();
            int topY = topOffset();
            top().rows = queuePage().rows;
            filter();
            list.setSelectionFromTop(first, topY);
        }
    }

    private void toggleSearch() {
        boolean show = searchBox.getVisibility() != VISIBLE;
        searchBox.setVisibility(show ? VISIBLE : GONE);
        searchBtn.setActive(show);
        InputMethodManager im = (InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (show && two) openSearchField();
        else if (show) {
            search.requestFocus();
            if (im != null) im.showSoftInput(search, 0);
        } else {
            search.setText("");
            hideKeyboard();
        }
    }

    private void render() { render(true); }

    /** fresh : la page change (sinon la même est mise à jour, sans refaire ses lignes). */
    private void render(boolean fresh) {
        Page p = top();
        boolean nested = !p.root || tab == T_SOURCES;
        title.setText(p.title);
        title.setTextSize(nested ? 20 : 30);
        title.setTypeface(nested ? Style.bold() : Style.black());
        // le bouton en haut à gauche dit où mène Retour : chevron vers le bas quand il referme la bibliothèque
        boolean closes = backCloses();
        back.setIcon(closes ? R.drawable.ic_collapse : R.drawable.ic_back);
        back.setContentDescription(closes ? "Revenir au lecteur" : "Retour");
        boolean showBack = nested || closes;
        back.setVisibility(showBack ? VISIBLE : GONE);
        // Accueil : à la racine d'un onglet, ou pour rejoindre les onglets depuis une page ouverte du lecteur
        boolean home = closes ? nested : !nested && tab != T_HOME;
        homeBtn.setVisibility(home ? VISIBLE : GONE);
        title.setPadding(showBack || home ? dp(4) : dp(12), 0, dp(8), 0);
        tabScroll.setVisibility(nested || typing ? GONE : VISIBLE);
        updateMore();
        View old = content.findViewWithTag("form");
        if (old != null) content.removeView(old);
        if (p.form != null) {
            p.form.setTag("form");
            content.addView(p.form, new FrameLayout.LayoutParams(-1, -1));
            list.setVisibility(GONE);
            emptyBox.setVisibility(GONE);
            searchBtn.setVisibility(GONE);
            updateViewBtn();
            return;
        }
        updateViewBtn();
        searchBtn.setVisibility(tab == T_SOURCES ? GONE : VISIBLE);
        list.setVisibility(VISIBLE);
        // la liste change de hauteur avec les onglets : Android la ramènerait alors au défilement de ses anciennes
        // lignes. On les retire : une page s'ouvre en haut, et Retour retrouve sa place
        if (two || fresh) list.setAdapter(adapter);
        filter();
        list.setSelection(0);
    }

    /** Le ⋮ du haut suit la page : sa description, et masqué sur une liste vide sans action. */
    private void updateMore() {
        Page p = top();
        boolean own = p.menu != null;
        // liste de serveur en cours de lecture (ou illisible) : ⋮ visible mais inactif
        boolean busy = p.header != null && p.header.state != 0;
        boolean hide = own && p.menuNeedsTracks && (p.tracks == null || p.tracks.isEmpty()) && !busy;
        more.setVisibility(hide ? GONE : VISIBLE);
        more.setEnabled(!busy);
        more.setAlpha(busy ? 0.4f : 1f);
        more.setContentDescription(own ? p.menuDesc : "Menu de Spin");
    }

    private static String fold(String s) {
        if (s == null) return "";
        return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
    }

    /** Lignes d'une page pour cette recherche (en-tête, lignes, rangées de la grille). */
    private List<Object> lines(Page p, String q) {
        List<Row> rows = new ArrayList<>();
        for (Row r : p.sortable && sortColor ? byColor(p.rows) : p.rows) {
            if (r.carousel != null) {
                if (q.isEmpty()) rows.add(r);
                else for (Row x : r.carousel) if (x.carouselStyle == 0 && (fold(x.title).contains(q) || fold(x.sub).contains(q))) rows.add(x);
                continue;
            }
            if (q.isEmpty() || !r.action && (fold(r.title).contains(q) || fold(r.sub).contains(q))) rows.add(r);
        }
        List<Object> out = new ArrayList<>();
        if (p.header != null && q.isEmpty() && (!p.rows.isEmpty() || p.header.state != 0)) out.add(p.header);
        if (p.sortable && q.isEmpty() && !p.rows.isEmpty()) out.add(SORT_LINE);
        int mode = viewMode(p);
        if (mode != V_LIST) {
            int cols = mode == V_SHELF ? shelfCols() : mode == V_LARGE ? (two ? 3 : 2) : two ? 5 : 3;
            List<Row> cells = new ArrayList<>();
            for (Row r : rows) {
                if (r.action || r.section || r.carousel != null) {
                    // une ligne pleine coupe la grille
                    flushCells(out, cells, cols);
                    out.add(r);
                } else cells.add(r);
            }
            flushCells(out, cells, cols);
        } else out.addAll(rows);
        return out;
    }

    private void filter() {
        if (stack.isEmpty()) return;
        Page p = top();
        String q = fold(search.getText().toString().trim());
        List<Object> out = lines(p, q);
        shown = out;
        shelf = viewMode(p) == V_SHELF;
        if (shelf) shelfColsShown = shelfCols();
        adapter.notifyDataSetChanged();
        boolean noRows = out.isEmpty() && p.form == null;
        emptyBox.setVisibility(noRows ? VISIBLE : GONE);
        if (noRows) {
            emptyIcon.setImageResource(q.isEmpty() ? p.emptyIcon : R.drawable.ic_search);
            emptyText.setText(q.isEmpty() ? (p.empty != null ? p.empty : "Rien ici.") : "Aucun résultat pour « " + search.getText() + " »");
            boolean act = q.isEmpty() && p.emptyAction != null;
            emptyAction.setVisibility(act ? VISIBLE : GONE);
            if (act) {
                emptyAction.setText(p.emptyAction);
                emptyAction.setOnClickListener(v -> p.emptyRun.run());
            }
        }
    }

    private static void flushCells(List<Object> out, List<Row> cells, int cols) {
        for (int i = 0; i < cells.size(); i += cols) {
            Row[] line = new Row[cols];
            for (int k = 0; k < cols && i + k < cells.size(); k++) line[k] = cells.get(i + k);
            out.add(line);
        }
        cells.clear();
    }

    private void hideKeyboard() {
        if (two) { host.closeInput(); return; }
        InputMethodManager im = (InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (im != null) im.hideSoftInputFromWindow(getWindowToken(), 0);
    }

    // ---------- pages ----------
    private Page root(int t) {
        switch (t) {
            case T_TRACKS: {
                Page p = trackPage("Morceaux", Library.everything(getContext()), true, null);
                p.header.cover = null;
                p.header.title = null;
                emptyLibrary(p);
                return p;
            }
            case T_HOME: return homePage();
            case T_PLAYLISTS: return playlistsPage();
            case T_ALBUMS: {
                Page p = albumsPage("Albums", Library.albums(getContext()), null);
                p.sortable = true;
                return p;
            }
            case T_ARTISTS: return groupsPage("Artistes", Library.artists(getContext()), true);
            case T_GENRES: {
                Page p = groupsPage("Genres", Library.genres(getContext()), false);
                p.empty = "Aucun genre pour l'instant.\nLes genres viennent des étiquettes de vos fichiers et de vos serveurs Jellyfin ou Plex.";
                p.emptyIcon = R.drawable.ic_tag;
                p.emptyAction = null;
                return p;
            }
            case T_SOURCES: return sourcesPage();
            default: return queuePage();
        }
    }

    private void emptyLibrary(Page p) {
        p.empty = "Votre bibliothèque est vide.\nAjoutez un dossier de musique, ou connectez Jellyfin ou Plex.";
        p.emptyIcon = R.drawable.ic_library;
        p.emptyAction = "Ajouter de la musique";
        p.emptyRun = () -> showTab(T_SOURCES);
    }

    private Row action(int icon, String title, String sub, Runnable click) {
        Row r = new Row();
        r.icon = icon;
        r.title = title;
        r.sub = sub;
        r.action = true;
        r.click = click;
        return r;
    }

    private Page trackPage(String title, List<Track> tracks, boolean showAlbum, String empty) {
        Page p = new Page();
        p.title = title;
        p.empty = empty != null ? empty : "Aucun morceau.";
        p.emptyIcon = R.drawable.ic_music;
        fillTracks(p, tracks, showAlbum);
        return p;
    }

    private void fillTracks(Page p, List<Track> tracks, boolean showAlbum) {
        p.rows.clear();
        Header hd = new Header();
        long total = 0;
        for (Track t : tracks) total += t.durationMs;
        hd.title = p.title;
        hd.cover = !showAlbum && !tracks.isEmpty() ? coverKey(tracks.get(0)) : null;
        String artist = !tracks.isEmpty() ? tracks.get(0).artist : null;
        for (Track t : tracks) if (artist != null && !artist.equals(t.artist)) { artist = null; break; }
        p.tracks = tracks;
        // page d'album : l'artiste a sa propre ligne (touchable), l'information vient dessous
        if (!showAlbum && !tracks.isEmpty()) {
            boolean mixed = false;
            for (Track t : tracks) if (!TextUtils.equals(t.artist, tracks.get(0).artist)) { mixed = true; break; }
            hd.artist = mixed ? VARIOUS : artist;
        }
        hd.sub = Library.count(tracks.size()) + (total > 0 ? " · " + Track.clock(total) : "");
        hd.play = () -> { player.playList(tracks, 0, false); host.close(); };
        hd.shuffle = () -> { player.playList(tracks, -1, true); host.close(); };
        p.header = hd;
        for (int i = 0; i < tracks.size(); i++) {
            final int idx = i;
            Track t = tracks.get(i);
            Row r = new Row();
            r.title = t.title;
            r.sub = showAlbum ? t.subtitle() : (artist == null && t.artist != null ? t.artist : null);
            r.right = (t.kind != Track.LOCAL && Downloads.has(getContext(), t) ? "↓ " : "") + (t.durationMs > 0 ? Track.clock(t.durationMs) : "");
            if (showAlbum) r.cover = coverKey(t);
            else r.number = String.valueOf(t.number > 0 ? t.number : i + 1);
            Track now = player.current();
            r.current = now != null && now.key().equals(t.key());
            r.click = () -> { player.playList(tracks, idx, false); host.close(); };
            r.longClick = () -> trackMenu(t);
            p.rows.add(r);
        }
    }

    private Bitmap cachedArt(String key) {
        if (key == null) return null;
        Bitmap b = covers.get(key + "@160");
        return b != null ? b : covers.get(key + "@400");
    }

    private void trackMenu(Track t) { trackMenu(t, null); }

    /** Menu d'un morceau ; remove : « Retirer de la liste » quand on est dans une liste modifiable. */
    void trackMenu(Track t, Runnable remove) {
        Sheet sh = new Sheet(getContext())
                .title(t.title, t.subtitle()).art(cachedArt(coverKey(t)))
                .add(R.drawable.ic_play, "Lire maintenant", () -> { player.playNow(t); host.close(); })
                .add(R.drawable.ic_play_next, "Lire ensuite", () -> { player.playNext(t); host.toast("Lu juste après le morceau en cours"); })
                .add(R.drawable.ic_queue_add, "Ajouter à la file", () -> { player.enqueue(t); host.toast("Ajouté à la file"); })
                .add(Likes.liked(getContext(), t) ? R.drawable.ic_heart : R.drawable.ic_heart_outline,
                        Likes.liked(getContext(), t) ? "Je n'aime plus" : "J'aime", () -> {
                            boolean on = Likes.toggle(getContext(), t);
                            host.toast(on ? "Ajouté aux titres aimés" : "Retiré des titres aimés");
                            if (tab == T_PLAYLISTS || tab == T_HOME) refresh();
                        })
                .add(R.drawable.ic_playlist, "Ajouter à une liste…", () -> addToPlaylist(java.util.Collections.singletonList(t)))
                .add(R.drawable.ic_dj, "Lancer un DJ à partir de ce morceau", () -> djMenu(t));
        if (t.album != null && !t.album.isEmpty()) sh.add(R.drawable.ic_album, "Aller à l'album", t.album, () -> openAlbum(t));
        if (t.artist != null && !t.artist.isEmpty()) sh.add(R.drawable.ic_person, "Aller à l'artiste", t.artist, () -> openArtist(t.artist));
        if (remove != null) sh.add(R.drawable.ic_remove, "Retirer de la liste", remove);
        downloadItem(sh, java.util.Collections.singletonList(t));
        sh.show();
    }

    /** Choix du DJ ; seed nul : au hasard dans la bibliothèque. */
    void djMenu(Track seed) {
        Sheet sh = new Sheet(getContext()).title("Lancer un DJ", seed != null ? "À partir de « " + seed.title + " »"
                : "Il choisit les morceaux et prolonge la file tout seul");
        for (int i = 0; i < DJ.NAMES.length; i++) {
            final int m = i;
            sh.add(DJ.ICONS[i], DJ.NAMES[i], DJ.DESCS[i], () -> startDj(m, seed));
        }
        sh.show();
    }

    private void startDj(int mode, Track seed) {
        player.startDj(mode, seed);
        if (player.dj != mode) return;
        String notice = DJ.notice(getContext(), mode); // repli : il remplace l'annonce habituelle
        host.toast(notice != null ? notice : "DJ « " + DJ.NAMES[mode] + " » aux platines");
        host.close();
    }

    private void askName(String title, String initial, java.util.function.Consumer<String> done) {
        if (two) {
            TopField.Ask a = new TopField.Ask(title);
            a.text = initial;
            a.select = true;
            a.needed = true;
            a.key = "OK";
            a.done = n -> done.accept(n.trim());
            host.input(a);
            return;
        }
        EditText e = new EditText(getContext());
        e.setSingleLine(true);
        e.setText(initial);
        e.setSelectAllOnFocus(true);
        FrameLayout box = new FrameLayout(getContext());
        box.setPadding(dp(20), dp(8), dp(20), 0);
        box.addView(e);
        AlertDialog dlg = new AlertDialog.Builder(getContext())
                .setTitle(title)
                .setView(box)
                .setPositiveButton("OK", (dl, w) -> {
                    String n = e.getText().toString().trim();
                    if (!n.isEmpty()) done.accept(n);
                })
                .setNegativeButton("Annuler", null)
                .create();
        if (dlg.getWindow() != null) dlg.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        dlg.show();
        Sheet.opened(getContext(), dlg);
        e.requestFocus();
    }

    /** Ajoute des morceaux à une liste de Spin (ou en crée une). */
    private void addToPlaylist(List<Track> tracks) {
        Context c = getContext();
        Sheet sh = new Sheet(c).title("Ajouter à une liste", Library.count(tracks.size()));
        sh.add(R.drawable.ic_add, "Nouvelle liste…", () -> askName("Nouvelle liste", "", n -> {
            Playlists.Pl pl = Playlists.create(c, n);
            Playlists.add(c, pl, tracks);
            host.toast("Ajouté à « " + n + " »");
            if (tab == T_PLAYLISTS) refresh();
        }));
        for (Playlists.Pl pl : Playlists.local(c))
            sh.add(R.drawable.ic_playlist, pl.name, Library.count(pl.tracks.size()), () -> {
                Playlists.add(c, pl, tracks);
                host.toast("Ajouté à « " + pl.name + " »");
                if (tab == T_PLAYLISTS) refresh();
            });
        sh.show();
    }

    // ---------- accueil ----------
    private Row card(Library.Group g) {
        Row r = new Row();
        r.title = g.name;
        r.sub = g.artist != null ? g.artist : "";
        r.cover = coverKey(g.tracks.get(0));
        r.click = () -> push(albumPage(g));
        r.longClick = () -> albumMenu(g, false);
        return r;
    }

    private Row carousel(List<Row> items, int style) {
        Row r = new Row();
        r.carousel = items;
        r.carouselStyle = style;
        r.title = "";
        return r;
    }

    private static final int[] DJ_TINTS = {0xFF7CF2C2, 0xFF7FB2FF, 0xFFFFB45C, 0xFFC79BFF, 0xFFFF7A90, 0xFFFF7A59, 0xFFD4E86A};

    private Page homePage() {
        Context c = getContext();
        Page p = new Page();
        p.title = "Accueil";
        emptyLibrary(p);
        List<Library.Group> albums = Library.albums(c);
        if (albums.isEmpty()) return p;

        // les DJ
        p.rows.add(section("Les DJ de Spin"));
        List<Row> djs = new ArrayList<>();
        Track now = player.current();
        for (int i = 0; i < DJ.NAMES.length; i++) {
            final int m = i;
            Row r = new Row();
            r.title = DJ.NAMES[i];
            r.sub = DJ.DESCS[i];
            r.icon = DJ.ICONS[i];
            r.tint = DJ_TINTS[i];
            r.carouselStyle = 1;
            r.current = player.dj == i;
            // la lignée et la plongée partent du morceau en cours, s'il y en a un
            r.click = () -> startDj(m, (m == DJ.LIGNEE || m == DJ.PLONGEE) ? player.current() : null);
            djs.add(r);
        }
        p.rows.add(carousel(djs, 1));

        // récemment écoutés
        List<Row> recent = new ArrayList<>();
        for (Library.Group g : Library.recentAlbums(c, albums, 14)) recent.add(card(g));
        if (!recent.isEmpty()) { p.rows.add(section("Récemment écoutés")); p.rows.add(carousel(recent, 0)); }

        // ajoutés récemment
        List<Row> nw = new ArrayList<>();
        for (Library.Group g : Library.newestAlbums(albums, 14)) nw.add(card(g));
        if (!nw.isEmpty()) { p.rows.add(section("Ajoutés récemment")); p.rows.add(carousel(nw, 0)); }

        // listes : Titres aimés, listes de Spin, puis celles des serveurs déjà lues (relues en fond si besoin)
        refreshServerPlaylists();
        List<Playlists.Pl> pls = new ArrayList<>(Playlists.local(c));
        pls.addAll(Playlists.remote());
        List<Track> likedT = Likes.all(c);
        if (!pls.isEmpty() || !likedT.isEmpty()) {
            List<Row> lr = new ArrayList<>();
            if (!likedT.isEmpty()) {
                Row lk = new Row();
                lk.title = "Titres aimés";
                lk.sub = Library.count(likedT.size());
                lk.cover = coverKey(likedT.get(0));
                lk.icon = R.drawable.ic_heart;
                lk.click = () -> push(likedPage());
                lr.add(lk);
            }
            for (Playlists.Pl pl : pls) { if (lr.size() >= 14) break; lr.add(playlistRow(pl)); }
            p.rows.add(section("Vos listes"));
            p.rows.add(carousel(lr, 0));
        }

        // au hasard
        List<Library.Group> shuffled = new ArrayList<>(albums);
        java.util.Collections.shuffle(shuffled);
        List<Row> rnd = new ArrayList<>();
        for (int i = 0; i < Math.min(14, shuffled.size()); i++) rnd.add(card(shuffled.get(i)));
        p.rows.add(section("À redécouvrir"));
        p.rows.add(carousel(rnd, 0));
        return p;
    }

    // ---------- listes de lecture ----------
    /** Relit en fond les listes des serveurs si elles datent (5 min) ; l'écran se complète à leur retour. */
    private void refreshServerPlaylists() {
        Context c = getContext();
        if ((Jellyfin.connected(c) || Plex.connected(c)) && Playlists.stale())
            Playlists.refreshRemote(c, this::playlistsChanged);
    }

    /** Les listes des serveurs viennent d'être lues : Listes et Accueil se mettent à jour sur place. */
    private void playlistsChanged() {
        failed.clear();
        if (!stack.isEmpty() && atRoot() && (tab == T_PLAYLISTS || tab == T_HOME)) refresh();
    }

    /** Pochette d'une liste : image du serveur, sinon celle du 1er morceau (contenu déjà lu), sinon null (tuile). */
    private static String playlistCover(Playlists.Pl pl) {
        if (pl.art != null && !missing.contains(pl.art) && !failed.contains(pl.art)) return pl.art;
        List<Track> t = Playlists.cached(pl);
        return t != null && !t.isEmpty() ? coverKey(t.get(0)) : null;
    }

    /** Lignes et cartes de listes : nombre et pochette à jour (liste ouverte et lue entre-temps). */
    private static void syncPlaylistRows(List<Row> rows) {
        for (Row r : rows) {
            if (r.carousel != null) syncPlaylistRows(r.carousel);
            if (r.pl == null) continue;
            r.sub = Playlists.info(r.pl);
            r.cover = playlistCover(r.pl);
            r.iconTile = r.cover == null;
        }
    }

    private Row playlistRow(Playlists.Pl pl) {
        Row r = new Row();
        r.title = pl.name;
        r.sub = Playlists.info(pl);
        r.icon = R.drawable.ic_playlist;
        r.cover = playlistCover(pl);
        r.iconTile = r.cover == null;
        r.pl = pl;
        r.click = () -> openPlaylist(pl);
        r.longClick = pl.editable() ? () -> playlistMenu(pl, false) : () -> serverPlaylistMenu(pl, false);
        return r;
    }

    private Page playlistsPage() {
        Context c = getContext();
        Page p = new Page();
        p.title = "Listes";
        p.viewKey = "playlists";
        p.viewDefault = V_LIST;
        p.rows.add(action(R.drawable.ic_add, "Nouvelle liste", "Ajoutez-y des morceaux depuis leur menu ⋮", () ->
                askName("Nouvelle liste", "", n -> { Playlists.create(c, n); refresh(); })));
        List<Track> liked = Likes.all(c);
        Row lk = new Row();
        lk.title = "Titres aimés";
        lk.sub = liked.isEmpty() ? "Touchez le cœur du lecteur pour en ajouter" : Library.count(liked.size());
        lk.icon = R.drawable.ic_heart;
        lk.iconTile = true;
        lk.tint = 0xFFFF6FA8;
        lk.click = () -> push(likedPage());
        p.rows.add(lk);
        List<Track> off = Downloads.all(c);
        if (!off.isEmpty()) {
            Row dl = action(R.drawable.ic_down, "Téléchargés", Library.count(off.size()) + " · " + Downloads.size(c, off) + " · écoutables sans réseau",
                    () -> push(downloadsPage()));
            dl.action = false;
            dl.iconTile = true;
            p.rows.add(dl);
        }
        // une seule section : les listes de Spin dans leur ordre, puis celles des serveurs par nom
        refreshServerPlaylists();
        List<Playlists.Pl> rem = Playlists.remote();
        List<Row> rows = new ArrayList<>();
        for (Playlists.Pl pl : Playlists.local(c)) rows.add(playlistRow(pl));
        for (Playlists.Pl pl : rem) rows.add(playlistRow(pl));
        boolean jf = Jellyfin.connected(c), px = Plex.connected(c);
        if ((jf || px) && Playlists.loadingRemote && rem.isEmpty()) {
            // première lecture seulement : une relecture ne montre rien, les lignes se mettent à jour
            Row r = action(0, "Lecture des listes de " + (jf && px ? "Jellyfin et Plex" : jf ? "Jellyfin" : "Plex") + "…", null, null);
            r.note = true;
            rows.add(r);
        } else for (int kind : new int[]{Playlists.JELLYFIN, Playlists.PLEX}) {
            if (!(kind == Playlists.JELLYFIN ? jf : px) || Playlists.remoteError(kind) == null) continue;
            boolean shown = false;
            for (Playlists.Pl pl : rem) if (pl.kind == kind) { shown = true; break; }
            if (shown) continue;   // listes déjà visibles : l'erreur se verra à l'ouverture
            Row r = action(R.drawable.ic_warning, "Listes de " + (kind == Playlists.JELLYFIN ? "Jellyfin" : "Plex") + " indisponibles",
                    Playlists.remoteError(kind), () -> { Playlists.refreshRemote(c, this::playlistsChanged); refresh(); });
            r.warn = true;
            rows.add(r);
        }
        if (!rows.isEmpty()) {
            p.rows.add(section("Vos listes"));
            p.rows.addAll(rows);
        }
        return p;
    }

    private Page likedPage() {
        Page p = trackPage("Titres aimés", Likes.all(getContext()), true,
                "Aucun titre aimé.\nTouchez le cœur à côté du titre, dans le lecteur.");
        p.emptyIcon = R.drawable.ic_heart;
        p.header.title = "Titres aimés";
        if (!p.rows.isEmpty()) p.header.cover = p.rows.get(0).cover;
        p.reload = () -> {
            fillTracks(p, Likes.all(getContext()), true);
            p.header.title = "Titres aimés";
        };
        p.menu = () -> listMenu("Titres aimés", p.tracks);
        p.menuDesc = "Actions de la liste";
        p.menuNeedsTracks = true;
        return p;
    }

    /** Les morceaux téléchargés, lisibles sans réseau (même serveur déconnecté). */
    private Page downloadsPage() {
        Context c = getContext();
        Page p = trackPage("Téléchargés", Downloads.all(c), true, "Aucun morceau téléchargé.");
        p.emptyIcon = R.drawable.ic_down;
        p.reload = () -> fillTracks(p, Downloads.all(c), true);
        p.menu = () -> {
            List<Track> all = p.tracks;
            Sheet sh = new Sheet(c).title("Téléchargés", Library.count(all.size()) + " · " + Downloads.size(c, all));
            playItems(sh, all, true);
            sh.danger(R.drawable.ic_remove, "Tout supprimer…", null, () -> confirmDeleteDownloads(all));
            sh.show();
        };
        p.menuDesc = "Actions des téléchargements";
        p.menuNeedsTracks = true;
        return p;
    }

    private void confirmDeleteDownloads(List<Track> all) {
        Context c = getContext();
        String n = all.size() > 1 ? "les " + all.size() + " morceaux téléchargés" : "le morceau téléchargé";
        new Sheet(c).title("Supprimer " + n + " ?", (all.size() > 1 ? "Ils ne s'écouteront" : "Il ne s'écoutera")
                        + " plus sans réseau. " + Downloads.size(c, all) + " seront libérés.")
                .danger(R.drawable.ic_remove, "Supprimer", null, () -> {
                    Downloads.remove(c, all);
                    host.toast("Téléchargements supprimés");
                    if (stack.size() > 1) { back(); if (atRoot()) refresh(); }
                    else showTab(T_PLAYLISTS);   // page ouverte seule
                })
                .add(R.drawable.ic_close, "Annuler", null)
                .show();
    }

    private void openPlaylist(Playlists.Pl pl) {
        if (pl.editable()) { push(playlistPage(pl, pl.tracks)); return; }
        // liste de serveur : la page s'ouvre tout de suite (contenu gardé, ou « Chargement… »), relue en fond
        Page p = serverPlaylistPage(pl);
        push(p);
        loadServerPlaylist(pl, p);
    }

    /** Page d'une liste Jellyfin ou Plex : comme une liste de Spin, sans « Modifier la liste » ni « Retirer ». */
    private Page serverPlaylistPage(Playlists.Pl pl) {
        Page p = new Page();
        p.title = pl.name;
        p.empty = "Liste vide.";
        p.emptyIcon = R.drawable.ic_playlist;
        p.key = "pl:" + pl.kind + ":" + pl.id;
        p.reload = () -> fillServerPlaylist(p, pl);
        p.reload.run();
        p.menu = () -> serverPlaylistMenu(pl, true);
        p.menuDesc = "Actions de la liste";
        p.menuNeedsTracks = true;   // liste vide : rien à proposer
        return p;
    }

    private void fillServerPlaylist(Page p, Playlists.Pl pl) {
        List<Track> t = Playlists.cached(pl);
        // pas encore lue : l'état (chargement ou erreur) survit au remplissage
        int state = p.header != null ? p.header.state : H_LOADING;
        String err = p.header != null ? p.header.error : null;
        fillTracks(p, t != null ? new ArrayList<>(t) : new ArrayList<>(), true);
        Header hd = p.header;
        hd.title = pl.name;
        hd.cover = playlistCover(pl);
        hd.sub = Playlists.info(pl);
        if (t != null) { addDownloadRow(p, p.tracks); return; }
        hd.state = state;
        hd.error = err;
        hd.retry = () -> {
            p.header.state = H_LOADING;
            p.header.error = null;
            if (!stack.isEmpty() && top() == p) { filter(); updateMore(); }
            loadServerPlaylist(pl, p);
        };
    }

    /** Lit (ou relit) en fond le contenu d'une liste de serveur, puis met sa page à jour sans bouger le défilement. */
    private void loadServerPlaylist(Playlists.Pl pl, Page p) {
        Context c = getContext();
        List<Track> before = Playlists.cached(pl);
        long t0 = android.os.SystemClock.uptimeMillis();
        new Thread(() -> {
            List<Track> t = null;
            try { t = Playlists.items(c, pl); } catch (Exception ignored) {}
            final List<Track> ft = t;
            // échec rapide (hors ligne) : « Chargement… » reste au moins 400 ms, pour que Réessayer se voie
            long wait = ft == null && before == null ? Math.max(0, 400 - (android.os.SystemClock.uptimeMillis() - t0)) : 0;
            h.postDelayed(() -> {
                if (!stack.contains(p)) return;
                if (ft == null) {
                    if (before != null) return;   // contenu déjà affiché : on le garde
                    p.header.state = H_ERROR;
                    p.header.error = "Serveur injoignable";
                } else if (before != null && sameTracks(before, ft)) return;   // rien n'a changé : pas de clignotement
                p.reload.run();
                if (top() != p) return;
                int first = list.getFirstVisiblePosition();
                int topY = topOffset();
                filter();
                updateMore();
                list.setSelectionFromTop(first, topY);
            }, wait);
        }, "spin-pl").start();
    }

    private static boolean sameTracks(List<Track> a, List<Track> b) {
        if (a.size() != b.size()) return false;
        for (int i = 0; i < a.size(); i++) if (!a.get(i).key().equals(b.get(i).key())) return false;
        return true;
    }

    /** Fait l'action avec le contenu de la liste, lu d'abord s'il ne l'est pas encore (menu ouvert sans attendre). */
    private void withPlaylist(Playlists.Pl pl, java.util.function.Consumer<List<Track>> then) {
        List<Track> t = Playlists.cached(pl);
        if (t != null) { if (t.isEmpty()) host.toast("Liste vide."); else then.accept(new ArrayList<>(t)); return; }
        Context c = getContext();
        new Thread(() -> {
            List<Track> r = null;
            try { r = Playlists.items(c, pl); } catch (Exception ignored) {}
            final List<Track> fr = r;
            h.post(() -> {
                if (fr == null) host.toast("Liste illisible. Réessayez.");
                else if (fr.isEmpty()) host.toast("Liste vide.");
                else then.accept(new ArrayList<>(fr));
            });
        }, "spin-pl").start();
    }

    /**
     * Menu d'une liste de serveur, en lecture seule : ni Renommer ni Supprimer. fromPage : ouvert par le ⋮ de
     * sa page (Lire et Aléatoire y sont déjà). « Ajouter à une liste… » la copie dans une liste de Spin.
     */
    private void serverPlaylistMenu(Playlists.Pl pl, boolean fromPage) {
        Context c = getContext();
        Sheet sh = new Sheet(c).title(pl.name, Playlists.info(pl)).art(cachedArt(playlistCover(pl)));
        List<Track> t = Playlists.cached(pl);
        if (t != null) {
            List<Track> tracks = new ArrayList<>(t);
            playItems(sh, tracks, fromPage);
            if (!tracks.isEmpty()) sh.add(R.drawable.ic_playlist, "Ajouter à une liste…", () -> addToPlaylist(tracks));
            downloadItem(sh, tracks);
        } else {
            if (!fromPage) {
                sh.add(R.drawable.ic_play, "Lire", () -> withPlaylist(pl, x -> { player.playList(x, 0, false); host.close(); }));
                sh.add(R.drawable.ic_shuffle, "Lire en aléatoire", () -> withPlaylist(pl, x -> { player.playList(x, -1, true); host.close(); }));
            }
            sh.add(R.drawable.ic_play_next, "Lire ensuite", () -> withPlaylist(pl, this::playNextAll));
            sh.add(R.drawable.ic_queue_add, "Ajouter à la file", () -> withPlaylist(pl, this::enqueueAll));
            sh.add(R.drawable.ic_playlist, "Ajouter à une liste…", () -> withPlaylist(pl, this::addToPlaylist));
            // « Télécharger » attend que le contenu soit connu (page ouverte une fois) : pas de promesse sans réseau
        }
        sh.show();
    }

    /** Ligne Télécharger / téléchargée en haut d'une liste. */
    private void addDownloadRow(Page p, List<Track> tracks) {
        int server = 0, have = 0;
        for (Track t : tracks) if (t.kind != Track.LOCAL) { server++; if (Downloads.has(getContext(), t)) have++; }
        if (server == 0) return;
        int at = p.rows.isEmpty() || !p.rows.get(0).action ? 0 : 1;
        if (have < server) p.rows.add(at, action(R.drawable.ic_down, "Télécharger pour l'écoute hors ligne",
                have > 0 ? have + " sur " + server + " déjà sur le téléphone" : Library.count(server) + " à télécharger",
                () -> host.toast(Downloads.download(getContext(), tracks) > 0 ? "Téléchargement lancé" : "Déjà téléchargé ou en cours")));
        else p.rows.add(at, action(R.drawable.ic_down, "Disponible hors ligne", Library.count(have) + " · " + Downloads.size(getContext(), tracks)
                + " · toucher pour supprimer", () -> Sheet.confirm(getContext(), "Supprimer les téléchargements ?",
                "Les morceaux resteront écoutables en ligne.", R.drawable.ic_remove, "Supprimer", true,
                () -> { Downloads.remove(getContext(), tracks); refresh(); }, "Annuler")));
    }

    /** Page d'une liste de Spin (modifiable). */
    private Page playlistPage(Playlists.Pl pl, List<Track> tracks) {
        Page p = trackPage(pl.name, new ArrayList<>(tracks), true,
                "Liste vide.\nAjoutez des morceaux depuis leur menu ⋮ (« Ajouter à une liste… »).");
        p.emptyIcon = R.drawable.ic_playlist;
        if (!tracks.isEmpty()) p.header.cover = coverKey(tracks.get(0));
        p.header.title = pl.name;
        Runnable fill = () -> {
            List<Track> cur = new ArrayList<>(pl.tracks);
            fillTracks(p, cur, true);
            p.header.title = pl.name;
            p.title = pl.name;
            if (!cur.isEmpty()) p.header.cover = coverKey(cur.get(0));
            for (int i = 0; i < p.rows.size(); i++) {
                final int idx = i;
                Track t = cur.get(i);
                p.rows.get(i).longClick = () -> trackMenu(t, () -> {
                    if (idx < pl.tracks.size()) pl.tracks.remove(idx);
                    Playlists.save(getContext());
                    p.reload.run();
                    render();
                });
            }
            p.rows.add(0, action(R.drawable.ic_edit, "Modifier la liste", "Renommer ou supprimer", () -> playlistMenu(pl, true)));
            addDownloadRow(p, cur);
        };
        p.reload = fill;
        fill.run();
        p.menu = () -> playlistMenu(pl, true);
        p.menuDesc = "Actions de la liste";
        return p;
    }

    /** Menu d'une liste de Spin ; fromPage : ouvert depuis sa page (Lire et Aléatoire y sont déjà). */
    private void playlistMenu(Playlists.Pl pl, boolean fromPage) {
        Context c = getContext();
        List<Track> tracks = new ArrayList<>(pl.tracks);
        Sheet sh = new Sheet(c).title(pl.name, Library.count(pl.tracks.size()))
                .art(tracks.isEmpty() ? null : cachedArt(coverKey(tracks.get(0))));
        playItems(sh, tracks, fromPage);
        downloadItem(sh, tracks);
        sh.add(R.drawable.ic_edit, "Renommer…", () -> askName("Renommer la liste", pl.name, n -> {
                    pl.name = n;
                    Playlists.save(c);
                    if (!atRoot() && top().reload != null) { top().reload.run(); render(); } else refresh();
                }))
                .danger(R.drawable.ic_remove, "Supprimer la liste…", null, () -> Sheet.confirm(c, "Supprimer « " + pl.name + " » ?",
                        "Les morceaux restent dans la bibliothèque.", R.drawable.ic_remove, "Supprimer", true, () -> {
                            Playlists.delete(c, pl);
                            if (stack.size() > 1) {
                                // l'onglet dessous montrait encore la liste : refait, au même défilement
                                Page r = stack.get(0);
                                if (r.root) {
                                    Page n = rootPage(tab);
                                    n.pos = r.pos;
                                    n.off = r.off;
                                    stack.set(0, n);
                                }
                                back();
                            }
                            else if (!atRoot()) showTab(T_PLAYLISTS);   // liste ouverte seule depuis le lecteur
                            else refresh();
                        }, "Annuler"))
                .show();
    }

    private static String coverKey(Track t) { return Covers.key(t); }

    /** Grille d'albums ; avec un en-tête Lire / Aléatoire quand tracks n'est pas nul. */
    private Page albumsPage(String title, List<Library.Group> groups, List<Track> tracks) {
        return albumsPage(title, groups, tracks, false);
    }

    /** whole : les groupes ne gardent qu'une partie de l'album (page d'artiste ou de genre) ;
     *  on ouvre alors l'album entier de la bibliothèque. */
    private Page albumsPage(String title, List<Library.Group> groups, List<Track> tracks, boolean whole) {
        Page p = new Page();
        p.title = title;
        p.grid = true;
        p.viewKey = "albums";
        emptyLibrary(p);
        if (tracks != null && !tracks.isEmpty()) {
            Header hd = new Header();
            int n = groups.size();
            hd.sub = n + (n > 1 ? " albums · " : " album · ") + Library.count(tracks.size());
            hd.play = () -> { player.playList(tracks, 0, false); host.close(); };
            hd.shuffle = () -> { player.playList(tracks, -1, true); host.close(); };
            p.header = hd;
        }
        for (Library.Group g : groups) {
            Row r = new Row();
            r.title = g.name;
            r.sub = g.artist != null ? g.artist : "";
            r.cover = coverKey(g.tracks.get(0));
            r.key = g.key;
            r.added = g.tracks.get(0).added;
            r.click = () -> push(albumPage(whole ? wholeAlbum(g) : g));
            r.longClick = () -> albumMenu(whole ? wholeAlbum(g) : g, false);
            p.rows.add(r);
        }
        return p;
    }

    private Page albumPage(Library.Group g) {
        Page p = trackPage(g.name, g.tracks, false, null);
        addDownloadRow(p, g.tracks);
        p.reload = () -> { fillTracks(p, g.tracks, false); addDownloadRow(p, g.tracks); };
        p.key = "album:" + g.key;
        p.menu = () -> albumMenu(g, true);
        p.menuDesc = "Actions de l'album";
        return p;
    }

    /** Menu d'un album : celui d'un groupe, plus l'artiste et le vinyle propre à l'album. */
    private void albumMenu(Library.Group g, boolean fromPage) {
        String artist = artistPage(g.artist);
        groupMenu(g.name, g.tracks, fromPage, sh -> {
            if (artist != null) sh.add(R.drawable.ic_person, "Aller à l'artiste", artist, () -> goArtist(artist));
            sh.add(R.drawable.ic_album, "Vinyle de cet album…",
                    Style.hasAlbumVinyl(getContext(), g.tracks.get(0)) ? Style.VINYL_NAMES[Style.vinylFor(getContext(), g.tracks.get(0))] : "Comme les autres",
                    () -> MainActivity.showAlbumVinyl(getContext(), g.tracks.get(0), null));
        });
    }

    /** Menu d'un artiste (avec le DJ « Plongée ») ou d'un genre. */
    private void artistOrGenreMenu(Library.Group g, boolean artist, boolean fromPage) {
        groupMenu(g.name, g.tracks, fromPage, !artist || g.tracks.isEmpty() ? null : sh ->
                sh.add(R.drawable.ic_dj, "Lancer un DJ « " + DJ.NAMES[DJ.PLONGEE] + " »", DJ.DESCS[DJ.PLONGEE],
                        () -> startDj(DJ.PLONGEE, g.tracks.get(0))));
    }

    private Page groupAlbums(Library.Group g, boolean artist) {
        List<Track> sorted = new ArrayList<>();
        List<Library.Group> albums = Library.albums(g.tracks);
        for (Library.Group a : albums) sorted.addAll(a.tracks);
        Page p = albumsPage(g.name, albums, sorted, true);
        p.key = (artist ? "artist:" : "genre:") + g.name;
        p.menu = () -> artistOrGenreMenu(g, artist, true);
        p.menuDesc = artist ? "Actions de l'artiste" : "Actions du genre";
        return p;
    }

    /** L'album entier de la bibliothèque pour un groupe partiel (même clé), sinon le groupe lui-même. */
    private Library.Group wholeAlbum(Library.Group part) {
        for (Library.Group g : Library.albums(getContext())) if (g.key != null && g.key.equals(part.key)) return g;
        return part;
    }

    /** Nom de la page d'artiste de la bibliothèque pour ce nom (« A, B » : la page de A), ou null. */
    private String artistPage(String name) {
        if (name == null || name.isEmpty() || VARIOUS.equals(name)) return null;
        List<Library.Group> all = Library.artists(getContext());
        for (Library.Group g : all) if (g.name.equalsIgnoreCase(name)) return g.name;
        String first = name.split("\\s*(,|&|;| feat\\.? | ft\\.? )\\s*")[0].trim();
        if (first.isEmpty() || first.equalsIgnoreCase(name)) return null;
        for (Library.Group g : all) if (g.name.equalsIgnoreCase(first)) return g.name;
        return null;
    }

    /** Vrai si la page juste dessous est celle de cet artiste (Retour y mène déjà). */
    private boolean cameFromArtist(String name) {
        return stack.size() >= 2 && ("artist:" + name).equalsIgnoreCase(stack.get(stack.size() - 2).key);
    }

    /** Aller à l'artiste : on revient sur sa page si on en vient, sinon elle s'empile. */
    private void goArtist(String name) {
        if (cameFromArtist(name)) back();
        else openArtist(name);
    }

    /** L'album du morceau : même clé, sinon l'album qui contient ce morceau, sinon même nom et même artiste. */
    private Library.Group findAlbum(Track t) {
        List<Library.Group> all = Library.albums(getContext());
        String k = t.albumKey();
        for (Library.Group g : all) if (k.equals(g.key)) return g;
        String tk = t.key();
        for (Library.Group g : all) for (Track x : g.tracks) if (tk.equals(x.key())) return g;
        String al = fold(t.album), ar = fold(t.artist);
        if (al.isEmpty()) return null;
        Library.Group loose = null;
        for (Library.Group g : all)
            if (fold(g.name).equals(al)) {
                if (fold(g.artist).equals(ar) || fold(g.tracks.get(0).artist).equals(ar)) return g;
                if (loose == null) loose = g;
            }
        return loose;
    }

    /** Ouvre la page de l'album du morceau (depuis le lecteur ou un menu). */
    boolean openAlbum(Track t) {
        if (t == null) return false;
        Library.Group g = findAlbum(t);
        if (g != null) {
            if (getVisibility() != VISIBLE) startFromPlayer();
            push(albumPage(g));   // dans la bibliothèque : la page s'empile, l'onglet ne change pas
            return true;
        }
        host.toast("Cet album n'est pas dans la bibliothèque");
        return false;
    }

    /** Ouvre la page de l'artiste. */
    boolean openArtist(String name) {
        if (name == null || name.isEmpty()) return false;
        for (Library.Group g : Library.artists(getContext()))
            if (g.name.equalsIgnoreCase(name)) {
                if (getVisibility() != VISIBLE) startFromPlayer();
                push(groupAlbums(g, true));
                return true;
            }
        host.toast("Cet artiste n'est pas dans la bibliothèque");
        return false;
    }

    /** Album ou artiste du morceau en cours ouvert du lecteur : la pile ne contient que cette page. */
    private void startFromPlayer() {
        fromPlayer = true;
        prevTab = -1;
        if (tab == T_SOURCES) markTab(T_HOME);   // les Sources ne restent pas « dessous »
        stack.clear();
    }

    /** Liste d'artistes ou de genres ; chacun ouvre la grille de ses albums. */
    private Page groupsPage(String title, List<Library.Group> groups, boolean artists) {
        Page p = new Page();
        p.title = title;
        p.viewKey = artists ? "artists" : "genres";
        p.viewDefault = V_LIST;
        emptyLibrary(p);
        for (Library.Group g : groups) {
            Row r = new Row();
            r.title = g.name;
            r.sub = g.sub;
            r.cover = coverKey(g.tracks.get(0));
            if (artists) r.round = true;
            else {
                r.iconTile = true;
                r.icon = R.drawable.ic_tag;
            }
            r.click = () -> push(groupAlbums(g, artists));
            r.longClick = () -> artistOrGenreMenu(g, artists, false);
            p.rows.add(r);
        }
        return p;
    }

    /**
     * Menu d'un groupe de morceaux (album, artiste, genre). fromPage : ouvert par le ⋮ de sa page,
     * dont l'en-tête a déjà Lire et Aléatoire ; par un appui long, ils sont en tête du menu.
     */
    private void groupMenu(String name, List<Track> tracks, boolean fromPage, java.util.function.Consumer<Sheet> extra) {
        Sheet sh = new Sheet(getContext());
        sh.title(name, Library.count(tracks.size())).art(tracks.isEmpty() ? null : cachedArt(coverKey(tracks.get(0))));
        playItems(sh, tracks, fromPage);
        sh.add(R.drawable.ic_playlist, "Ajouter à une liste…", () -> addToPlaylist(tracks));
        downloadItem(sh, tracks);
        if (extra != null) extra.accept(sh);
        sh.show();
    }

    /** Lire et Aléatoire (appui long seulement), puis Lire ensuite et Ajouter à la file. */
    private void playItems(Sheet sh, List<Track> tracks, boolean fromPage) {
        if (tracks.isEmpty()) return;
        if (!fromPage) {
            sh.add(R.drawable.ic_play, "Lire", () -> { player.playList(tracks, 0, false); host.close(); });
            sh.add(R.drawable.ic_shuffle, "Lire en aléatoire", () -> { player.playList(tracks, -1, true); host.close(); });
        }
        sh.add(R.drawable.ic_play_next, "Lire ensuite", () -> playNextAll(tracks));
        sh.add(R.drawable.ic_queue_add, "Ajouter à la file", () -> enqueueAll(tracks));
    }

    private void playNextAll(List<Track> tracks) {
        player.playNext(new ArrayList<>(tracks));
        host.toast(tracks.size() > 1 ? tracks.size() + " morceaux lus juste après le morceau en cours" : "Lu juste après le morceau en cours");
    }

    private void enqueueAll(List<Track> tracks) {
        for (Track t : tracks) player.enqueue(t);
        host.toast(tracks.size() > 1 ? tracks.size() + " morceaux ajoutés à la file" : "Ajouté à la file");
    }

    /** Menu d'une page de morceaux sans autre action (Titres aimés, liste d'un serveur). */
    private void listMenu(String name, List<Track> tracks) {
        Sheet sh = new Sheet(getContext());
        sh.title(name, Library.count(tracks.size())).art(tracks.isEmpty() ? null : cachedArt(coverKey(tracks.get(0))));
        playItems(sh, tracks, true);
        downloadItem(sh, tracks);
        sh.show();
    }

    /** « Télécharger » ou « Supprimer les téléchargements » pour des morceaux de serveur. */
    private void downloadItem(Sheet sh, List<Track> tracks) {
        int server = 0, have = 0;
        for (Track t : tracks) if (t.kind != Track.LOCAL) { server++; if (Downloads.has(getContext(), t)) have++; }
        if (server == 0) return;
        if (have < server)
            sh.add(R.drawable.ic_down, "Télécharger pour l'écoute hors ligne",
                    have > 0 ? have + " sur " + server + " déjà sur le téléphone" : Library.count(server) + " · sans réseau ensuite",
                    () -> host.toast(Downloads.download(getContext(), tracks) > 0 ? "Téléchargement lancé" : "Déjà téléchargé ou en cours"));
        if (have > 0)
            sh.add(R.drawable.ic_remove, "Supprimer les téléchargements", Library.count(have) + " · " + Downloads.size(getContext(), tracks),
                    () -> { Downloads.remove(getContext(), tracks); host.toast("Téléchargements supprimés"); refresh(); });
    }

    /** 24 dp d'espace et un trait : isole une action qui détruit en bas de l'écran. */
    private Row separator() {
        Row r = new Row();
        r.title = "";
        r.section = true;
        r.separator = true;
        return r;
    }

    /** Dernière ligne d'un écran de serveur : « Se déconnecter… », séparée et en DANGER. */
    private void addLogout(Page p, String title, String sub, boolean plex) {
        p.rows.add(separator());
        Row r = action(R.drawable.ic_logout, title, sub, () -> confirmLogout(plex));
        r.danger = true;
        p.rows.add(r);
    }

    /** Toujours confirmé : les téléchargements restent, le jeton est oublié. */
    private void confirmLogout(boolean plex) {
        String name = plex ? "Plex" : "Jellyfin";
        new Sheet(getContext())
                .title("Se déconnecter de " + name + " ?", "Sa musique disparaîtra de la bibliothèque, sauf les morceaux téléchargés : "
                        + "ils restent sur le téléphone et s'écoutent sans réseau (Listes › Téléchargés).")
                .danger(R.drawable.ic_logout, "Se déconnecter", null, () -> {
                    Context c = getContext();
                    if (plex) Plex.logout(c); else Jellyfin.logout(c);
                    Playlists.forget(plex ? Playlists.PLEX : Playlists.JELLYFIN);
                    host.toast("Déconnecté de " + name);
                    // retour à Sources (sous laquelle on était), redessinée sans ce serveur
                    while (stack.size() > 1) stack.remove(stack.size() - 1);
                    serverChanged();
                    if (tab != T_SOURCES) showTab(T_SOURCES);
                })
                .add(R.drawable.ic_close, "Annuler", null)
                .show();
    }

    private Row section(String title) {
        Row r = new Row();
        r.title = title;
        r.section = true;
        return r;
    }

    private Page sourcesPage() {
        Context c = getContext();
        Page p = new Page();
        p.title = "Sources de musique";
        p.rows.add(section("Dossiers du téléphone"));
        List<String> fs = Library.folders(c);
        for (String f : fs) {
            Row r = action(R.drawable.ic_folder, Library.folderLabel(f), Library.count(Library.countIn(c, f)), null);
            r.click = () -> Sheet.confirm(c, "Retirer ce dossier ?",
                    Library.folderLabel(f) + "\n\nLes fichiers ne sont pas supprimés : Spin arrête simplement de les lister.",
                    R.drawable.ic_remove, "Retirer", true, () -> {
                        List<String> l = Library.folders(c);
                        l.remove(f);
                        Library.setFolders(c, l);
                        try {
                            c.getContentResolver().releasePersistableUriPermission(Uri.parse(f),
                                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);
                        } catch (Exception ignored) {}
                        host.rescan();
                    }, "Annuler");
            p.rows.add(r);
        }
        p.rows.add(action(R.drawable.ic_add, "Ajouter un dossier", "Spin parcourt aussi ses sous-dossiers", host::addFolder));
        if (!fs.isEmpty()) p.rows.add(action(R.drawable.ic_refresh, "Rescanner les dossiers",
                player.busy != null ? player.busy : "Après avoir ajouté ou retiré des fichiers", host::rescan));

        p.rows.add(section("Serveurs"));
        p.rows.add(action(R.drawable.ic_server, "Jellyfin",
                Jellyfin.connected(c) ? Jellyfin.serverName(c) + " · " + Servers.status(c, false) : "Non connecté · toucher pour se connecter",
                () -> push(Jellyfin.connected(c) ? jellyfinHome() : jellyfinLogin())));
        p.rows.add(action(R.drawable.ic_server, "Plex",
                Plex.connected(c) ? Plex.serverName(c) + " · " + Servers.status(c, true)
                        : Plex.signedIn(c) ? "Choisir le serveur" : "Non connecté · toucher pour se connecter",
                () -> push(Plex.connected(c) ? plexHome() : Plex.signedIn(c) ? plexServers() : plexLogin())));
        if (Jellyfin.connected(c) || Plex.connected(c))
            p.rows.add(action(R.drawable.ic_refresh, "Relire les serveurs", "Spin le fait seul toutes les 30 minutes",
                    () -> { Servers.refresh(c, true, this::indexChanged); Playlists.refreshRemote(c, this::playlistsChanged); host.toast("Lecture des serveurs…"); }));
        return p;
    }

    /** L'index des serveurs a avancé ou changé : on met à jour la page affichée. */
    void indexChanged() {
        if (stack.isEmpty()) return;
        failed.clear();   // le serveur a répondu
        if (atRoot()) { if (tab != T_QUEUE) refresh(); return; }
        // dans la pile : elle est gardée, la page du haut est rechargée sur place
        Page p = top();
        if (p.reload == null || p.form != null) return;
        int first = list.getFirstVisiblePosition();
        int topY = topOffset();
        p.reload.run();
        filter();
        list.setSelectionFromTop(first, topY);
    }

    /** Après connexion ou déconnexion d'un serveur. */
    private void serverChanged() {
        Servers.refresh(getContext(), true, this::indexChanged);
        Playlists.refreshRemote(getContext(), this::playlistsChanged);
        if (tab == T_SOURCES) showTab(T_SOURCES);
    }

    private Page queuePage() {
        Page p = new Page();
        p.title = "File d'attente";
        p.empty = "La file est vide.\nTouchez un morceau pour la remplir, ou faites un appui long pour l'y ajouter.";
        p.emptyIcon = R.drawable.ic_queue;
        List<Track> q = player.queue();
        int cur = player.index();
        if (player.dj >= 0) {
            Row dj = action(R.drawable.ic_dj, "DJ « " + DJ.NAMES[player.dj] + " »", "La file s'allonge toute seule · touchez pour arrêter", () -> {
                player.stopDj();
                host.toast("DJ arrêté : la file s'arrêtera après le dernier morceau");
            });
            dj.tint = Style.accentInk;
            p.rows.add(dj);
        }
        if (!q.isEmpty()) p.rows.add(action(R.drawable.ic_playlist, "Enregistrer comme liste", null, () ->
                askName("Nouvelle liste", "File du " + new java.text.SimpleDateFormat("d MMMM", Locale.FRANCE).format(new java.util.Date()), n -> {
                    Playlists.Pl pl = Playlists.create(getContext(), n);
                    Playlists.add(getContext(), pl, player.queue());
                    host.toast("Liste « " + n + " » créée");
                })));
        if (!q.isEmpty()) p.rows.add(action(R.drawable.ic_close, "Vider la file", Library.count(q.size()), () ->
                Sheet.confirm(getContext(), "Vider la file d'attente ?", null, R.drawable.ic_remove, "Vider", true, player::clearQueue, "Annuler")));
        for (int i = 0; i < q.size(); i++) {
            final int idx = i;
            Track t = q.get(i);
            Row r = new Row();
            r.title = t.title;
            r.sub = t.subtitle();
            r.right = (t.kind != Track.LOCAL && Downloads.has(getContext(), t) ? "↓ " : "") + (t.durationMs > 0 ? Track.clock(t.durationMs) : "");
            r.cover = coverKey(t);
            r.current = i == cur;
            r.click = () -> player.jump(idx);
            r.longClick = () -> {
                Sheet sh = new Sheet(getContext()).title(t.title, t.subtitle()).art(cachedArt(coverKey(t)))
                        .add(R.drawable.ic_play, "Lire maintenant", () -> player.jump(idx))
                        .add(R.drawable.ic_remove, "Retirer de la file", () -> player.removeAt(idx))
                        .add(R.drawable.ic_playlist, "Ajouter à une liste…", () -> addToPlaylist(java.util.Collections.singletonList(t)));
                downloadItem(sh, java.util.Collections.singletonList(t));
                sh.show();
            };
            p.rows.add(r);
        }
        lastQueueVersion = player.version;
        return p;
    }

    // ---------- formulaires (Jellyfin, Plex) ----------
    private LinearLayout formBox(ScrollView sv) {
        LinearLayout form = new LinearLayout(getContext());
        form.setOrientation(VERTICAL);
        form.setPadding(dp(20), dp(8), dp(20), dp(24));
        sv.addView(form);
        sv.setOverScrollMode(OVER_SCROLL_NEVER);
        return form;
    }

    private TextView paragraph(LinearLayout form, String text) {
        TextView t = new TextView(getContext());
        t.setText(text);
        t.setTextSize(15);
        t.setLineSpacing(0, 1.2f);
        t.setTextColor(Style.TEXT2);
        form.addView(t);
        return t;
    }

    private EditText field(LinearLayout form, String label, String hint, String value, int type) {
        TextView l = new TextView(getContext());
        l.setText(label.toUpperCase(Locale.FRANCE));
        l.setTextSize(11);
        l.setLetterSpacing(0.1f);
        l.setTypeface(Style.medium());
        l.setTextColor(Style.TEXT3);
        l.setPadding(dp(4), dp(18), 0, dp(6));
        form.addView(l);
        EditText e = new EditText(getContext());
        e.setHint(hint);
        e.setText(value);
        e.setSingleLine(true);
        e.setInputType(type);
        e.setTextSize(16);
        e.setTextColor(Style.TEXT);
        e.setHintTextColor(Style.TEXT3);
        e.setBackground(Style.round(Style.SURFACE2, dp(14)));
        e.setPadding(dp(16), 0, dp(16), 0);
        form.addView(e, new LayoutParams(-1, dp(52)));
        e.setTag(label);
        if (two) fieldMode(e, () -> openField(e));
        return e;
    }

    private TextView primaryButton(LinearLayout form, String text, int icon) {
        TextView b = pill(getContext(), text, true, icon);
        LayoutParams gl = new LayoutParams(-1, dp(52));
        gl.topMargin = dp(28);
        form.addView(b, gl);
        return b;
    }

    private Page jellyfinLogin() {
        Page p = new Page();
        p.title = "Jellyfin";
        ScrollView sv = new ScrollView(getContext());
        LinearLayout form = formBox(sv);
        paragraph(form, "Écoutez la musique de votre serveur Jellyfin. Le mot de passe sert uniquement à ouvrir la session : Spin ne garde que le jeton que le serveur lui donne.");
        EditText url = field(form, "Adresse du serveur", "192.168.1.20:8096", Jellyfin.server(getContext()),
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        EditText user = field(form, "Utilisateur", "", Jellyfin.userName(getContext()), InputType.TYPE_CLASS_TEXT);
        EditText pass = field(form, "Mot de passe", "vide si aucun", "",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        TextView go = primaryButton(form, "Se connecter", R.drawable.ic_server);
        go.setOnClickListener(v -> {
            String u = url.getText().toString().trim(), n = user.getText().toString().trim(), pw = pass.getText().toString();
            if (u.isEmpty() || n.isEmpty()) { host.toast("Adresse et utilisateur nécessaires"); return; }
            hideKeyboard();
            go.setEnabled(false);
            go.setText("Connexion…");
            new Thread(() -> {
                String err = null;
                try { Jellyfin.login(getContext(), u, n, pw); }
                catch (Exception e) { err = e.getMessage() != null ? e.getMessage() : "connexion impossible"; }
                final String fe = err;
                h.post(() -> {
                    go.setEnabled(true);
                    go.setText("Se connecter");
                    if (fe != null) { host.toast("Jellyfin : " + fe); return; }
                    host.toast("Connecté à " + Jellyfin.serverName(getContext()) + " · lecture de la bibliothèque…");
                    serverChanged();
                });
            }, "spin-jf-login").start();
        });
        p.form = sv;
        return p;
    }

    private Page jellyfinHome() {
        Context c = getContext();
        Page p = new Page();
        p.title = Jellyfin.serverName(c);
        p.rows.add(action(R.drawable.ic_server, Jellyfin.serverName(c), Jellyfin.userName(c) + " · " + Jellyfin.server(c), null));
        p.rows.add(action(R.drawable.ic_library, "Bibliothèque", Servers.status(c, false), null));
        p.rows.add(action(R.drawable.ic_refresh, "Relire le serveur", null,
                () -> { Servers.refresh(c, true, this::indexChanged); Playlists.refreshRemote(c, this::playlistsChanged); host.toast("Lecture du serveur…"); back(); }));
        addLogout(p, "Se déconnecter…", null, false);
        return p;
    }

    // ---------- Plex ----------
    private Plex.Pin pin;
    private long pinUntil;
    private TextView pinStatus, pinKey;

    private Page plexLogin() {
        Page p = new Page();
        p.title = "Plex";
        ScrollView sv = new ScrollView(getContext());
        LinearLayout form = formBox(sv);
        paragraph(form, "Écoutez la musique de votre serveur Plex. La connexion se fait sur le site de Plex, dans votre navigateur : Spin ne voit jamais votre mot de passe.\n\n1.  Touchez le bouton ci-dessous.\n2.  Connectez-vous à Plex avec le compte de votre serveur, et acceptez.\n3.  Revenez dans Spin.");
        pinKey = primaryButton(form, "Se connecter avec Plex", R.drawable.ic_server);
        pinStatus = new TextView(getContext());
        pinStatus.setTextSize(14);
        pinStatus.setTextColor(Style.TEXT2);
        pinStatus.setGravity(Gravity.CENTER);
        pinStatus.setPadding(0, dp(16), 0, 0);
        form.addView(pinStatus);
        pinKey.setOnClickListener(v -> startPin());
        if (pin != null && System.currentTimeMillis() < pinUntil) pinStatus.setText("En attente de votre accord sur le site de Plex…");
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
                        if (tab == T_SOURCES) { showTab(T_SOURCES); push(plexServers()); }
                    } else if (fe != null && fe.contains("expiré")) {
                        pin = null;
                        if (pinStatus != null) pinStatus.setText("Code expiré : touchez à nouveau le bouton.");
                    } else h.postDelayed(pollPin, 2000);
                });
            }, "spin-px-poll").start();
        }
    };

    void onResume() {
        if (pin != null) { h.removeCallbacks(pollPin); h.post(pollPin); }
    }

    private Page plexServers() {
        Page p = new Page();
        p.title = "Serveurs Plex";
        p.empty = "Recherche de vos serveurs…";
        p.emptyIcon = R.drawable.ic_server;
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
                    String t = fs == null ? "Impossible de lister vos serveurs" : "Aucun serveur trouvé sur ce compte";
                    Row r = action(R.drawable.ic_warning, t, (fe != null ? fe + " · " : "") + Plex.lastInfo, null);
                    r.warn = true;
                    r.click = () -> Sheet.confirm(getContext(), t,
                            r.sub + "\n\nVérifiez que le serveur est allumé et connecté au même compte Plex que celui utilisé ici.",
                            R.drawable.ic_close, "OK", false, null, null);
                    p.rows.add(r);
                    p.rows.add(action(R.drawable.ic_refresh, "Réessayer", null, () -> { back(); push(plexServers()); }));
                }
                if (fs != null) for (Plex.Server s : fs) {
                    p.rows.add(action(R.drawable.ic_server, s.name,
                            s.conns.isEmpty() ? "aucune adresse" : s.conns.size() + " adresse" + (s.conns.size() > 1 ? "s" : ""),
                            () -> pickServer(s)));
                }
                p.rows.add(action(R.drawable.ic_keyboard, "Entrer l'adresse du serveur", "Ex. : 192.168.1.20:32400", this::askPlexAddress));
                addLogout(p, "Se déconnecter de Plex…", "Pour vous reconnecter avec un autre compte", true);
                if (!stack.isEmpty() && top() == p) filter();
                new Thread(() -> {
                    String acc;
                    try { acc = Plex.account(getContext()); } catch (Exception e) { acc = null; }
                    final String fa = acc;
                    h.post(() -> {
                        if (fa == null || p.rows.isEmpty()) return;
                        String hint = (fs == null || fs.isEmpty()) ? "Est-ce bien le compte de votre app Plex ? Sinon, déconnectez-vous et reconnectez-vous avec celui-là." : null;
                        Row a = action(R.drawable.ic_person, "Compte : " + fa, hint, null);
                        a.click = () -> Sheet.confirm(getContext(), "Compte Plex connecté",
                                fa + (hint != null ? "\n\n" + hint : ""), R.drawable.ic_close, "OK", false, null, null);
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
        if (two) {
            TopField.Ask a = new TopField.Ask("Adresse du serveur Plex");
            a.hint = "192.168.1.20:32400";
            a.type = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI;
            a.action = android.view.inputmethod.EditorInfo.IME_ACTION_GO;
            a.key = "Connecter";
            a.needed = true;
            a.done = this::connectPlex;
            host.input(a);
            return;
        }
        EditText e = new EditText(getContext());
        e.setHint("192.168.1.20:32400");
        e.setSingleLine(true);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        FrameLayout box = new FrameLayout(getContext());
        box.setPadding(dp(20), dp(8), dp(20), 0);
        box.addView(e);
        Sheet.opened(getContext(), new AlertDialog.Builder(getContext())
                .setTitle("Adresse du serveur Plex")
                .setMessage("L'adresse IP de votre serveur (TrueNAS…) sur le réseau local, avec le port 32400.")
                .setView(box)
                .setPositiveButton("Connecter", (dl, w) -> connectPlex(e.getText().toString()))
                .setNegativeButton("Annuler", null)
                .show());
    }

    private void connectPlex(String address) {
        String u = address.trim();
        if (u.isEmpty()) return;
        host.toast("Connexion à " + u + "…");
        new Thread(() -> {
            String err = null;
            try { Plex.manual(getContext(), u); } catch (Exception ex) { err = ex.getMessage(); }
            final String fe = err;
            h.post(() -> {
                if (fe != null) Sheet.confirm(getContext(), "Connexion impossible", fe, R.drawable.ic_close, "OK", false, null, null);
                else { host.toast("Connecté à " + Plex.serverName(getContext()) + " · lecture de la bibliothèque…"); serverChanged(); }
            });
        }, "spin-px-manual").start();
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
                host.toast("Connecté à « " + s.name + " » · lecture de la bibliothèque…");
                serverChanged();
            });
        }, "spin-px-choose").start();
    }

    private Page plexHome() {
        Context c = getContext();
        Page p = new Page();
        p.title = Plex.serverName(c);
        p.rows.add(action(R.drawable.ic_server, Plex.serverName(c), Plex.server(c), null));
        p.rows.add(action(R.drawable.ic_library, "Bibliothèque", Servers.status(c, true), null));
        p.rows.add(action(R.drawable.ic_refresh, "Relire le serveur", null,
                () -> { Servers.refresh(c, true, this::indexChanged); Playlists.refreshRemote(c, this::playlistsChanged); host.toast("Lecture du serveur…"); back(); }));
        p.rows.add(action(R.drawable.ic_server, "Changer de serveur", null, () -> {
            Plex.sp(c).edit().remove("pxUrl").apply();
            stack.remove(stack.size() - 1);
            push(plexServers());
        }));
        addLogout(p, "Se déconnecter…", null, true);
        return p;
    }

    // ---------- pochettes ----------
    private void loadCover(String key, ImageView iv, int size, int icon) {
        String ck = key + "@" + size;
        Bitmap b = covers.get(ck);
        iv.setTag(ck);
        if (b != null) { iv.setImageBitmap(b); return; }
        iv.setImageDrawable(null);
        if (missing.contains(key) || failed.contains(key)) return;
        pool.execute(() -> {
            if (!ck.equals(iv.getTag())) return;
            Bitmap bm = null;
            boolean offline = false;
            try {
                bm = Covers.decode(Covers.bytes(getContext(), key, size), size);
            } catch (java.io.IOException e) {
                // réponse du serveur (« 404 »…) : vraiment absente ; sinon réseau coupé, on réessaiera
                offline = !Covers.absent(e);
            } catch (Exception ignored) {}
            final Bitmap fb = bm;
            if (fb == null) {
                (offline ? failed : missing).add(key);
                h.post(() -> { if (ck.equals(iv.getTag())) placeholder(iv, icon); });
                return;
            }
            covers.put(ck, fb);
            h.post(() -> {
                if (ck.equals(iv.getTag())) {
                    iv.setImageBitmap(fb);
                    iv.setAlpha(0f);
                    iv.animate().alpha(1f).setDuration(180).start();
                }
            });
        });
    }

    private ImageView art(float radius, boolean round) {
        ImageView iv = new ImageView(getContext());
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        iv.setBackground(Style.round(Style.SURFACE2, radius));
        iv.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline o) {
                float r = round ? Math.min(view.getWidth(), view.getHeight()) / 2f : radius;
                o.setRoundRect(0, 0, view.getWidth(), view.getHeight(), r);
            }
        });
        iv.setClipToOutline(true);
        return iv;
    }

    /** Image vide : une icône discrète sur la tuile. */
    private void placeholder(ImageView iv, int icon) {
        iv.setTag(null);
        Drawable dr = getContext().getDrawable(icon).mutate();
        dr.setTint(Style.TEXT3);
        iv.setImageDrawable(dr);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        ViewGroup.LayoutParams lp = iv.getLayoutParams();
        int size = iv.getWidth() > 0 ? iv.getWidth() : lp != null && lp.height > 0 ? lp.height : dp(48);
        int pad = Math.max(dp(12), Math.round(size * 0.3f));
        iv.setPadding(pad, pad, pad, pad);
    }

    private void showArt(ImageView iv, String key, int size, int icon) {
        if (key == null) { placeholder(iv, icon); return; }
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        iv.setPadding(0, 0, 0, 0);
        if (missing.contains(key) || failed.contains(key)) { placeholder(iv, icon); return; }
        loadCover(key, iv, size, icon);
    }

    // ---------- vues de la liste ----------
    private final class Adapter extends BaseAdapter {
        @Override public int getCount() { return shown.size(); }
        @Override public Object getItem(int i) { return shown.get(i); }
        @Override public long getItemId(int i) { return i; }
        @Override public int getViewTypeCount() { return 8; }
        @Override public int getItemViewType(int i) {
            Object o = shown.get(i);
            if (o instanceof Header) return 0;
            if (o == SORT_LINE) return 7;
            if (o instanceof Row[] && shelf) return 6;
            if (o instanceof Row[]) {   // 2 ou 3 colonnes, 3 ou 5 avec deux écrans
                int n = ((Row[]) o).length;
                return n == 5 ? 5 : n == 3 ? 3 : 2;
            }
            return ((Row) o).carousel != null ? 4 : 1;
        }
        @Override public boolean isEnabled(int i) { return false; }

        @Override
        public View getView(int i, View v, ViewGroup parent) {
            Object o = shown.get(i);
            if (o instanceof Header) return headerView((Header) o);
            if (o == SORT_LINE) return sortLine();
            if (o instanceof Row[] && shelf) return shelfView((Row[]) o, v, parent.getWidth());
            if (o instanceof Row[]) return gridView((Row[]) o, v, parent.getWidth());
            if (((Row) o).carousel != null) return carouselView((Row) o);
            return rowView((Row) o, v);
        }
    }

    private static final class Holder { ImageView art; TextView num, title, sub, right; IconButton more; }

    private View rowView(Row r, View v) {
        Holder hd;
        if (v == null) {
            hd = new Holder();
            LinearLayout row = new LinearLayout(getContext());
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(16), dp(8), dp(4), dp(8));
            row.setMinimumHeight(dp(64));
            hd.num = new TextView(getContext());
            hd.num.setTextSize(14);
            hd.num.setTypeface(Style.medium());
            hd.num.setFontFeatureSettings("tnum");
            hd.num.setGravity(Gravity.CENTER);
            row.addView(hd.num, new LayoutParams(dp(32), -2));
            hd.art = art(dp(8), false);
            LayoutParams al = new LayoutParams(dp(48), dp(48));
            al.rightMargin = dp(14);
            row.addView(hd.art, al);
            LinearLayout txt = new LinearLayout(getContext());
            txt.setOrientation(VERTICAL);
            hd.title = new TextView(getContext());
            hd.title.setTextSize(16);
            hd.title.setSingleLine(true);
            hd.title.setEllipsize(TextUtils.TruncateAt.END);
            txt.addView(hd.title);
            hd.sub = new TextView(getContext());
            hd.sub.setTextSize(13);
            hd.sub.setSingleLine(true);
            hd.sub.setEllipsize(TextUtils.TruncateAt.END);
            hd.sub.setTextColor(Style.TEXT2);
            LayoutParams subl = new LayoutParams(-2, -2);
            subl.topMargin = dp(2);
            txt.addView(hd.sub, subl);
            row.addView(txt, new LayoutParams(0, -2, 1));
            hd.right = new TextView(getContext());
            hd.right.setTextSize(13);
            hd.right.setTextColor(Style.TEXT3);
            hd.right.setFontFeatureSettings("tnum");
            hd.right.setPadding(dp(8), 0, dp(4), 0);
            row.addView(hd.right);
            hd.more = new IconButton(getContext(), R.drawable.ic_more, 20, "Options");
            hd.more.setColor(Style.TEXT3);
            row.addView(hd.more, new LayoutParams(dp(40), dp(40)));
            row.setTag(hd);
            v = row;
        } else hd = (Holder) v.getTag();

        if (r.separator) {
            // 24 dp d'espace puis un trait de 1 dp, marges de 16 dp
            for (View x : new View[]{hd.num, hd.art, hd.title, hd.sub, hd.right, hd.more}) x.setVisibility(GONE);
            int line = Math.max(1, dp(1));
            v.setBackground(new android.graphics.drawable.InsetDrawable(
                    new android.graphics.drawable.ColorDrawable(Style.LINE), dp(16), dp(24), dp(16), 0));
            v.setPadding(0, dp(24) + line, 0, 0);
            v.setMinimumHeight(0);
            v.setOnClickListener(null);
            v.setOnLongClickListener(null);
            v.setClickable(false);
            return v;
        }
        hd.title.setVisibility(VISIBLE);
        if (r.note) {
            // ligne d'état : texte seul, discret, non touchable
            hd.title.setText(r.title);
            hd.title.setTextSize(14);
            hd.title.setLetterSpacing(0);
            hd.title.setTypeface(Style.regular());
            hd.title.setTextColor(Style.TEXT3);
            for (View x : new View[]{hd.num, hd.art, hd.sub, hd.right, hd.more}) x.setVisibility(GONE);
            v.setBackground(null);
            v.setPadding(dp(20), 0, dp(16), 0);
            v.setMinimumHeight(dp(48));
            v.setOnClickListener(null);
            v.setOnLongClickListener(null);
            v.setClickable(false);
            return v;
        }
        if (r.section) {
            hd.title.setText(r.title.toUpperCase(Locale.FRANCE));
            hd.title.setTextSize(12);
            hd.title.setLetterSpacing(0.12f);
            hd.title.setTypeface(Style.medium());
            hd.title.setTextColor(Style.TEXT3);
            for (View x : new View[]{hd.num, hd.art, hd.sub, hd.right, hd.more}) x.setVisibility(GONE);
            v.setBackground(null);
            v.setPadding(dp(20), dp(20), dp(16), dp(4));
            v.setMinimumHeight(0);
            v.setOnClickListener(null);
            v.setOnLongClickListener(null);
            v.setClickable(false);
            return v;
        }
        v.setMinimumHeight(dp(64));
        hd.title.setTextSize(16);
        hd.title.setLetterSpacing(0);
        hd.title.setText(r.title);
        hd.title.setTextColor(r.current ? Style.accentInk : r.warn ? 0xFFFFB45C : r.danger ? Style.DANGER : Style.TEXT);
        hd.title.setTypeface(r.action || r.current ? Style.medium() : Style.regular());
        boolean hasSub = r.sub != null && !r.sub.isEmpty();
        hd.sub.setText(hasSub ? r.sub : "");
        hd.sub.setVisibility(hasSub ? VISIBLE : GONE);
        hd.sub.setMaxLines(r.action ? 2 : 1);
        hd.sub.setSingleLine(!r.action);
        hd.right.setText(r.right == null ? "" : r.right);
        hd.right.setVisibility(r.right == null || r.right.isEmpty() ? GONE : VISIBLE);
        hd.num.setVisibility(r.number != null ? VISIBLE : GONE);
        hd.num.setText(r.number);
        hd.num.setTextColor(r.current ? Style.accentInk : Style.TEXT3);

        LayoutParams al = (LayoutParams) hd.art.getLayoutParams();
        if (r.number != null) {
            hd.art.setVisibility(GONE);
            ((LayoutParams) hd.num.getLayoutParams()).rightMargin = dp(10);
        } else if ((r.action || r.iconTile) && r.icon != 0) {
            hd.art.setVisibility(VISIBLE);
            al.width = al.height = dp(44);
            hd.art.setBackground(Style.round(r.warn ? 0x33FFB45C : Style.SURFACE2, dp(12)));
            if (r.tint != 0) hd.art.setBackground(Style.round(Style.alpha(r.tint, 0x40), dp(12)));
            Drawable ic = getContext().getDrawable(r.icon).mutate();
            ic.setTint(r.warn ? 0xFFFFB45C : r.danger ? Style.DANGER : r.tint != 0 ? r.tint : Style.TEXT);
            hd.art.setTag(null);
            hd.art.setImageDrawable(ic);
            hd.art.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
            hd.art.setPadding(dp(11), dp(11), dp(11), dp(11));
            hd.art.setOutlineProvider(new ViewOutlineProvider() {
                @Override public void getOutline(View view, Outline o) { o.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(12)); }
            });
            hd.art.setClipToOutline(true);
        } else {
            hd.art.setVisibility(VISIBLE);
            al.width = al.height = dp(r.round ? 52 : 48);
            hd.art.setBackground(Style.round(Style.SURFACE2, r.round ? dp(26) : dp(8)));
            final boolean round = r.round;
            hd.art.setOutlineProvider(new ViewOutlineProvider() {
                @Override public void getOutline(View view, Outline o) {
                    o.setRoundRect(0, 0, view.getWidth(), view.getHeight(), round ? view.getWidth() / 2f : dp(8));
                }
            });
            showArt(hd.art, r.cover, 160, r.round ? R.drawable.ic_person : R.drawable.ic_music);
        }
        hd.art.setLayoutParams(al);
        hd.more.setVisibility(r.longClick != null ? VISIBLE : GONE);
        hd.more.setOnClickListener(r.longClick != null ? x -> r.longClick.run() : null);
        v.setBackground(new android.graphics.drawable.InsetDrawable(
                Style.ripple(r.current ? Style.round(Style.alpha(Style.accent, 0x1C), dp(14)) : null, dp(14)), dp(8), 0, dp(8), 0));
        v.setPadding(dp(16), dp(8), dp(4), dp(8)); // le fond en retrait imposerait son propre espacement
        v.setOnClickListener(r.click != null ? x -> { hideKeyboard(); r.click.run(); } : null);
        v.setOnLongClickListener(r.longClick != null ? x -> { r.longClick.run(); return true; } : null);
        v.setClickable(r.click != null || r.longClick != null);
        return v;
    }

    private View gridView(Row[] pair, View v, int parentW) {
        LinearLayout line;
        int cols = pair.length;
        boolean small = cols > (two ? 3 : 2);
        if (v == null) {
            line = new LinearLayout(getContext());
            line.setPadding(dp(10), 0, dp(10), dp(small ? 2 : 6));
            for (int k = 0; k < cols; k++) {
                LinearLayout cell = new LinearLayout(getContext());
                cell.setOrientation(VERTICAL);
                cell.setPadding(dp(6), dp(6), dp(6), dp(8));
                ImageView iv = art(dp(12), false);
                iv.setElevation(dp(2));
                cell.addView(iv, new LayoutParams(-1, 0));
                TextView t = new TextView(getContext());
                t.setTextSize(small ? 13 : 15);
                t.setTypeface(Style.medium());
                t.setTextColor(Style.TEXT);
                t.setSingleLine(true);
                t.setEllipsize(TextUtils.TruncateAt.END);
                LayoutParams tl = new LayoutParams(-1, -2);
                tl.topMargin = dp(small ? 6 : 10);
                cell.addView(t, tl);
                TextView s = new TextView(getContext());
                s.setTextSize(small ? 11 : 13);
                s.setTextColor(Style.TEXT2);
                s.setSingleLine(true);
                s.setEllipsize(TextUtils.TruncateAt.END);
                cell.addView(s);
                line.addView(cell, new LayoutParams(0, -2, 1));
            }
        } else line = (LinearLayout) v;
        int cellW = Math.max(dp(small ? 70 : 100), (parentW - dp(20)) / cols - dp(12));
        for (int k = 0; k < cols; k++) {
            LinearLayout cell = (LinearLayout) line.getChildAt(k);
            Row r = pair[k];
            if (r == null) { cell.setVisibility(INVISIBLE); cell.setOnClickListener(null); continue; }
            cell.setVisibility(VISIBLE);
            ImageView iv = (ImageView) cell.getChildAt(0);
            LayoutParams il = (LayoutParams) iv.getLayoutParams();
            il.height = cellW;
            iv.setLayoutParams(il);
            final boolean round = r.round;
            final float rad = dp(small ? 10 : 12);
            iv.setOutlineProvider(new ViewOutlineProvider() {
                @Override public void getOutline(View view, Outline o) {
                    o.setRoundRect(0, 0, view.getWidth(), view.getHeight(), round ? view.getWidth() / 2f : rad);
                }
            });
            iv.setBackground(Style.round(Style.SURFACE2, round ? cellW / 2f : rad));
            showArt(iv, r.cover, small ? 240 : 400, r.round ? R.drawable.ic_person : r.icon != 0 ? r.icon : R.drawable.ic_album);
            TextView tt = (TextView) cell.getChildAt(1);
            tt.setText(r.title);
            tt.setGravity(round ? Gravity.CENTER_HORIZONTAL : Gravity.START);
            tt.setTextColor(r.current ? Style.accentInk : Style.TEXT);
            TextView s = (TextView) cell.getChildAt(2);
            s.setText(r.sub == null ? "" : r.sub);
            s.setGravity(round ? Gravity.CENTER_HORIZONTAL : Gravity.START);
            cell.setBackground(Style.ripple(null, dp(16)));
            cell.setOnClickListener(x -> { hideKeyboard(); if (r.click != null) r.click.run(); });
            cell.setOnLongClickListener(r.longClick != null ? x -> { r.longClick.run(); return true; } : null);
        }
        return line;
    }

    private View shelfView(Row[] cells, View v, int parentW) {
        ShelfRow line = v instanceof ShelfRow && ((ShelfRow) v).getChildCount() == cells.length
                ? (ShelfRow) v : new ShelfRow(getContext(), cells.length);
        line.fit(parentW);
        line.setVariant(cells[0].key != null ? cells[0].key.hashCode() : 0);
        for (int k = 0; k < cells.length; k++) {
            ShelfRow.Cell cell = line.cell(k);
            Row r = cells[k];
            cell.settle();
            if (r == null) {
                cell.setVisibility(INVISIBLE);
                cell.art.setTag(null);
                cell.setOnClickListener(null);
                cell.setOnLongClickListener(null);
                cell.setClickable(false);
                continue;
            }
            cell.setVisibility(VISIBLE);
            showArt(cell.art, r.cover, line.side() > 240 ? 400 : 240, R.drawable.ic_album);
            cell.title.setText(r.title);
            cell.title.setTextColor(r.current ? Style.accentInk : Style.TEXT);
            cell.sub.setText(r.sub == null ? "" : r.sub);
            cell.setContentDescription(r.sub == null || r.sub.isEmpty() ? r.title : r.title + ", " + r.sub);
            cell.setBackground(Style.ripple(null, dp(8)));
            cell.setOnClickListener(x -> { hideKeyboard(); if (r.click != null) r.click.run(); });
            cell.setOnLongClickListener(r.longClick != null ? x -> { r.longClick.run(); return true; } : null);
        }
        return line;
    }

    // ---------- tri des albums ----------
    private static final Object SORT_LINE = new Object();

    /** Les albums rangés d'après l'instantané des couleurs ; à égalité, l'ordre par nom reste. */
    private List<Row> byColor(List<Row> rows) {
        if (colors == null) takeColors();
        List<Row> l = new ArrayList<>(rows);
        java.util.Collections.sort(l, (a, b) -> Integer.compare(CoverColors.code(colors, a.cover, a.added),
                CoverColors.code(colors, b.cover, b.added)));
        return l;
    }

    private void takeColors() {
        colorsRevision = CoverColors.revision();
        colors = CoverColors.snapshot(getContext());
    }

    /** Lit en fond les pochettes encore inconnues de l'onglet Albums ; seulement avec le tri par couleur. */
    private void readColors() {
        if (!sortColor) return;
        if (!stack.isEmpty() && stack.get(0).sortable) colorRows = stack.get(0).rows;
        if (colorRows == null) return;
        if (getWindowVisibility() != VISIBLE) { readLater = true; return; }
        readLater = false;
        List<CoverColors.Job> jobs = new ArrayList<>();
        colorTotal = 0;
        for (Row r : colorRows) {
            if (r.cover == null) continue;
            colorTotal++;
            jobs.add(new CoverColors.Job(r.cover, r.added));
        }
        boolean was = reader.running();
        reader.read(getContext(), jobs, failed, () -> h.post(() -> {
            updateSortStatus();
            showRecovered();
            h.post(applyColors);
        }));
        if (!was) lastApply = 0;
        h.removeCallbacks(colorTick);
        h.postDelayed(colorTick, 500);
        updateSortStatus();
    }

    /** Pendant la lecture : l'avancement, et le rangement 1 s après le début puis toutes les 5 s au plus. */
    private final Runnable colorTick = new Runnable() {
        @Override public void run() {
            updateSortStatus();
            showRecovered();
            if (!reader.running()) return;
            long now = android.os.SystemClock.uptimeMillis();
            if (lastApply == 0 ? now - reader.startedAt() >= 1000 : now - lastApply >= 5000) applyColors.run();
            h.postDelayed(this, 500);
        }
    };

    /** Serveur revenu : les cases restées grises redemandent leur pochette, sans changer de place. */
    private void showRecovered() {
        if (!touching && !scrolling && reader.takeRecovered()) adapter.notifyDataSetChanged();
    }

    /** Range à nouveau, seulement si rien ne risque de sauter sous le doigt. */
    private final Runnable applyColors = this::applyColors;

    private void applyColors() {
        if (!sortColor || !atRoot() || tab != T_ALBUMS || colorsRevision == CoverColors.revision()) return;
        if (search.getText().length() > 0 || touching || scrolling) return;
        View first = list.getChildAt(0);
        if (first != null && (list.getFirstVisiblePosition() > 0 || first.getTop() < list.getPaddingTop())) return;
        if (!list.isInTouchMode() && list.hasFocus()) return;   // un album est choisi à la manette
        if (two ? host.covered() : isShown() && !hasWindowFocus()) return;   // une feuille ou un dialogue est ouvert
        lastApply = android.os.SystemClock.uptimeMillis();
        takeColors();
        filter();
        list.setSelection(0);
    }

    /** Avancement, ou ce qui reste à lire quand le serveur répondra ; null : rien à dire. */
    private String sortStatusText() {
        if (!sortColor) return null;
        if (reader.running()) {
            if (android.os.SystemClock.uptimeMillis() - reader.startedAt() < 800) return null;
            int done = Math.max(0, colorTotal - reader.left() - reader.failed());
            return String.format(Locale.FRANCE, "Lecture des couleurs : %,d sur %,d", done, colorTotal);
        }
        int n = reader.failed();
        return n == 0 ? null : String.format(Locale.FRANCE, "%,d %s à lire quand le serveur répondra", n, n > 1 ? "pochettes" : "pochette");
    }

    private void updateSortStatus() {
        if (sortStatus == null) return;
        String s = sortStatusText();
        sortStatus.setVisibility(s == null ? GONE : VISIBLE);
        if (s != null && !s.contentEquals(sortStatus.getText())) sortStatus.setText(s);
    }

    private View sortLine() {
        Context c = getContext();
        LinearLayout row = new LinearLayout(c);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(48));
        row.setBackground(new android.graphics.drawable.InsetDrawable(Style.ripple(null, dp(14)), dp(8), 0, dp(8), 0));
        row.setPadding(dp(16), dp(6), dp(16), dp(6));
        ImageView ic = new ImageView(c);
        Drawable dr = c.getDrawable(R.drawable.ic_sort).mutate();
        dr.setTint(Style.TEXT2);
        ic.setImageDrawable(dr);
        LayoutParams il = new LayoutParams(dp(18), dp(18));
        il.rightMargin = dp(8);
        row.addView(ic, il);
        LinearLayout txt = new LinearLayout(c);
        txt.setOrientation(VERTICAL);
        TextView t = new TextView(c);
        android.text.SpannableString label = new android.text.SpannableString(sortColor ? "Triés par couleur ▾" : "Triés par nom ▾");
        label.setSpan(new android.text.style.ForegroundColorSpan(Style.TEXT3), label.length() - 1, label.length(), 0);
        t.setText(label);
        t.setTextSize(13);
        t.setTypeface(Style.medium());
        t.setTextColor(Style.TEXT2);
        txt.addView(t);
        sortStatus = new TextView(c);
        sortStatus.setTextSize(12);
        sortStatus.setTypeface(Style.regular());
        sortStatus.setTextColor(Style.TEXT3);
        txt.addView(sortStatus);
        updateSortStatus();
        row.addView(txt, new LayoutParams(0, -2, 1));
        row.setOnClickListener(v -> sortSheet());
        return row;
    }

    private void sortSheet() {
        hideKeyboard();
        new Sheet(getContext()).title("Trier les albums", null)
                .choice(R.drawable.ic_album, "Par nom", "De A à Z", !sortColor, () -> setSort(false))
                .choice(R.drawable.ic_palette, "Par couleur", "D'après la pochette : du rouge au rose, puis les clairs et les sombres",
                        sortColor, () -> setSort(true))
                .show();
    }

    private void setSort(boolean color) {
        getContext().getSharedPreferences("spin", Context.MODE_PRIVATE).edit().putInt("sort_albums", color ? 1 : 0).apply();
        sortColor = color;
        readLater = false;
        if (color) takeColors();
        else {
            h.removeCallbacks(colorTick);
            reader.stop(getContext());
        }
        filter();
        list.setSelection(0);
        list.setAlpha(0f);
        list.animate().alpha(1f).setDuration(180).start();
        if (color) readColors();
    }

    /** Appli plus à l'écran : la lecture s'arrête et reprendra là où elle en était. */
    @Override protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (visibility == VISIBLE) {
            if (readLater) h.post(this::readColors);
        } else if (reader != null && reader.running()) {
            readLater = true;
            h.removeCallbacks(colorTick);
            reader.stop(getContext());
        }
    }

    @Override public void onWindowFocusChanged(boolean focus) {
        super.onWindowFocusChanged(focus);
        if (focus) h.post(applyColors);   // feuille refermée
    }

    @Override public boolean dispatchTouchEvent(android.view.MotionEvent e) {
        int a = e.getActionMasked();
        if (a == android.view.MotionEvent.ACTION_DOWN) touching = true;
        else if (a == android.view.MotionEvent.ACTION_UP || a == android.view.MotionEvent.ACTION_CANCEL) touching = false;
        return super.dispatchTouchEvent(e);
    }

    private View carouselView(Row row) {
        HorizontalScrollView hs = new HorizontalScrollView(getContext());
        hs.setHorizontalScrollBarEnabled(false);
        hs.setClipToPadding(false);
        hs.setPadding(dp(14), dp(4), dp(14), dp(8));
        LinearLayout line = new LinearLayout(getContext());
        boolean dj = row.carouselStyle == 1;
        // cartes DJ plus larges quand la police est agrandie
        float scale = Math.max(1f, Math.min(1.3f, getResources().getConfiguration().fontScale));
        for (Row r : row.carousel) {
            LinearLayout cell = new LinearLayout(getContext());
            cell.setOrientation(VERTICAL);
            if (dj) {
                cell.setPadding(dp(16), dp(14), dp(16), dp(14));
                android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable(
                        android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                        new int[]{Style.alpha(r.tint, r.current ? 0x70 : 0x46), Style.alpha(r.tint, 0x12)});
                bg.setCornerRadius(dp(18));
                if (r.current) bg.setStroke(dp(2), r.tint);
                cell.setBackground(Style.ripple(bg, dp(18)));
                ImageView ic = new ImageView(getContext());
                Drawable dr = getContext().getDrawable(r.icon).mutate();
                dr.setTint(r.tint);
                ic.setImageDrawable(dr);
                cell.addView(ic, new LayoutParams(dp(28), dp(28)));
                TextView t = new TextView(getContext());
                t.setText(r.title);
                t.setTextSize(16);
                t.setTypeface(Style.bold());
                t.setTextColor(Style.TEXT);
                t.setMaxLines(2);
                t.setEllipsize(TextUtils.TruncateAt.END);
                LayoutParams tl = new LayoutParams(-1, -2);
                tl.topMargin = dp(18);
                cell.addView(t, tl);
                TextView sb = new TextView(getContext());
                sb.setText(r.current ? "En cours" : r.sub);
                sb.setTextSize(12);
                sb.setMaxLines(2);
                sb.setEllipsize(TextUtils.TruncateAt.END);
                sb.setTextColor(r.current ? r.tint : Style.TEXT2);
                cell.addView(sb);
                // 150 dp au moins ; toutes les cartes prennent la hauteur de la plus haute
                cell.setMinimumHeight(dp(150));
                LayoutParams cl = new LayoutParams(dp(Math.round(156 * scale)), -1);
                cl.rightMargin = dp(10);
                line.addView(cell, cl);
            } else {
                cell.setPadding(dp(4), dp(4), dp(4), dp(4));
                cell.setBackground(Style.ripple(null, dp(14)));
                ImageView iv = art(dp(12), false);
                iv.setBackground(Style.round(Style.SURFACE2, dp(12)));
                cell.addView(iv, new LayoutParams(dp(140), dp(140)));
                showArt(iv, r.cover, 400, r.icon != 0 ? r.icon : R.drawable.ic_album);
                TextView t = new TextView(getContext());
                t.setText(r.title);
                t.setTextSize(14);
                t.setTypeface(Style.medium());
                t.setTextColor(Style.TEXT);
                t.setSingleLine(true);
                t.setEllipsize(TextUtils.TruncateAt.END);
                LayoutParams tl = new LayoutParams(dp(140), -2);
                tl.topMargin = dp(8);
                cell.addView(t, tl);
                TextView sb = new TextView(getContext());
                sb.setText(r.sub == null ? "" : r.sub);
                sb.setTextSize(12);
                sb.setTextColor(Style.TEXT2);
                sb.setSingleLine(true);
                sb.setEllipsize(TextUtils.TruncateAt.END);
                cell.addView(sb, new LayoutParams(dp(140), -2));
                LayoutParams cl = new LayoutParams(-2, -2);
                cl.rightMargin = dp(6);
                line.addView(cell, cl);
            }
            cell.setOnClickListener(x -> { if (two) hideKeyboard(); if (r.click != null) r.click.run(); });
            if (r.longClick != null) cell.setOnLongClickListener(x -> { r.longClick.run(); return true; });
        }
        hs.addView(line);
        return hs;
    }

    /**
     * Écran du bas : pochette de 120 dp au plus, un peu moins quand le titre prend deux lignes ou que la police est
     * grande, pour que « Lire » se voie sans défiler.
     */
    private int lowCover(Header hd) {
        android.text.TextPaint tp = new android.text.TextPaint(Paint.ANTI_ALIAS_FLAG);
        tp.setTypeface(Style.bold());
        float sp = getResources().getDisplayMetrics().scaledDensity;
        tp.setTextSize(24 * sp);
        int lines = hd.title != null && tp.measureText(hd.title) > getWidth() - dp(48) ? 2 : 1;
        // marges, titre, artiste, information, boutons
        float rest = 42 + (24 * 1.2f * lines + 14 * 1.2f) * sp / d + (hd.artist != null ? 50 : 6) + 48;
        return Math.round(Math.max(64, Math.min(120, list.getHeight() / d - rest)));
    }

    private View headerView(Header hd) {
        LinearLayout box = new LinearLayout(getContext());
        box.setOrientation(VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(dp(24), dp(8), dp(24), dp(16));
        if (hd.cover != null) {
            ImageView iv = art(dp(18), false);
            iv.setElevation(dp(12));
            int s = Math.min(dp(two ? lowCover(hd) : 260), Math.round(getWidth() * 0.62f));
            LayoutParams il = new LayoutParams(s, s);
            il.topMargin = dp(two ? 0 : 8);
            box.addView(iv, il);
            showArt(iv, hd.cover, 600, R.drawable.ic_album);
        }
        if (hd.title != null && hd.cover != null) {
            TextView t = new TextView(getContext());
            t.setText(hd.title);
            t.setTextSize(24);
            t.setTypeface(Style.bold());
            t.setTextColor(Style.TEXT);
            t.setGravity(Gravity.CENTER);
            t.setMaxLines(2);
            t.setEllipsize(TextUtils.TruncateAt.END);
            LayoutParams tl = new LayoutParams(-1, -2);
            tl.topMargin = dp(two ? 10 : 20);
            box.addView(t, tl);
        }
        boolean artistLine = hd.artist != null;
        if (artistLine) box.addView(artistLink(hd), new LayoutParams(-2, dp(48)));
        if (hd.sub != null) {
            TextView s = new TextView(getContext());
            s.setText(hd.sub);
            s.setTextSize(14);
            s.setTextColor(Style.TEXT2);
            s.setGravity(Gravity.CENTER);
            LayoutParams sl = new LayoutParams(-1, -2);
            sl.topMargin = dp(artistLine ? 2 : hd.cover != null ? 6 : 0);
            box.addView(s, sl);
        }
        LinearLayout btns = new LinearLayout(getContext());
        btns.setGravity(Gravity.CENTER);
        TextView play = pill(getContext(), "Lire", true, R.drawable.ic_play);
        play.setOnClickListener(x -> hd.play.run());
        TextView shuf = pill(getContext(), "Aléatoire", false, R.drawable.ic_shuffle);
        shuf.setOnClickListener(x -> hd.shuffle.run());
        LayoutParams bl = new LayoutParams(0, dp(48), 1);
        bl.rightMargin = dp(6);
        btns.addView(play, bl);
        LayoutParams bl2 = new LayoutParams(0, dp(48), 1);
        bl2.leftMargin = dp(6);
        btns.addView(shuf, bl2);
        LayoutParams btl = new LayoutParams(-1, -2);
        btl.topMargin = dp(two ? 10 : 18);
        box.addView(btns, btl);
        if (hd.state != 0) {
            // liste de serveur pas encore lue : boutons inactifs, puis l'état à la place des morceaux
            for (View x : new View[]{play, shuf}) { x.setEnabled(false); x.setAlpha(0.4f); }
            boolean err = hd.state == H_ERROR;
            ImageView ic = new ImageView(getContext());
            Drawable dr = getContext().getDrawable(err ? R.drawable.ic_warning : R.drawable.ic_playlist).mutate();
            dr.setTint(Style.TEXT3);
            ic.setImageDrawable(dr);
            LayoutParams icl = new LayoutParams(dp(48), dp(48));
            icl.topMargin = dp(40);
            box.addView(ic, icl);
            TextView t = new TextView(getContext());
            t.setText(err ? "Liste illisible." : "Chargement…");
            t.setTextSize(err ? 16 : 14);
            t.setTextColor(err ? Style.TEXT : Style.TEXT2);
            t.setGravity(Gravity.CENTER);
            LayoutParams tl = new LayoutParams(-1, -2);
            tl.topMargin = dp(12);
            box.addView(t, tl);
            if (err) {
                if (hd.error != null) {
                    TextView why = new TextView(getContext());
                    why.setText(hd.error);
                    why.setTextSize(14);
                    why.setTextColor(Style.TEXT2);
                    why.setGravity(Gravity.CENTER);
                    LayoutParams wl = new LayoutParams(-1, -2);
                    wl.topMargin = dp(4);
                    box.addView(why, wl);
                }
                TextView retry = pill(getContext(), "Réessayer", false, R.drawable.ic_refresh);
                retry.setOnClickListener(x -> { if (hd.retry != null) hd.retry.run(); });
                LayoutParams rl = new LayoutParams(-2, dp(48));
                rl.topMargin = dp(16);
                box.addView(retry, rl);
            }
        }
        return box;
    }

    /**
     * L'artiste sous le titre de l'album : « Nom › », touchable, qui ouvre sa page. Texte simple quand il n'a
     * pas de page (artistes mêlés, absent de la bibliothèque) ou quand on vient de sa page.
     */
    private View artistLink(Header hd) {
        String name = hd.artist;
        if (!hd.artistResolved) { hd.artistTarget = artistPage(name); hd.artistResolved = true; }
        String target = hd.artistTarget;
        boolean link = target != null && !cameFromArtist(target);
        LinearLayout row = new LinearLayout(getContext());
        row.setGravity(Gravity.CENTER);
        row.setPadding(dp(12), 0, dp(12), 0);
        TextView t = new TextView(getContext());
        t.setText(name);
        t.setTextSize(15);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setTypeface(link ? Style.medium() : Style.regular());
        t.setTextColor(link ? Style.TEXT : Style.TEXT2);
        // le nom prend sa largeur, et (lien) se coupe si la place manque : le « › » reste visible
        row.addView(t, new LayoutParams(-2, -2, link ? 1 : 0));
        if (!link) return row;
        TextView chev = new TextView(getContext());
        chev.setText("\u2009›");   // espace fine, puis le chevron, toujours visible
        chev.setTextSize(15);
        chev.setTypeface(Style.medium());
        chev.setTextColor(Style.TEXT2);
        row.addView(chev, new LayoutParams(-2, -2));
        row.setBackground(Style.ripple(null, dp(24)));
        row.setContentDescription("Aller à l'artiste " + target);
        row.setOnClickListener(v -> goArtist(target));
        return row;
    }

    /** Trait sous l'onglet actif. */
    private static final class Underline extends Drawable {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float d;
        Underline(int color, float d) { p.setColor(color); this.d = d; }
        @Override public void draw(Canvas c) {
            android.graphics.Rect b = getBounds();
            float w = Math.min(b.width() - 24 * d, 28 * d);
            RectF r = new RectF(b.centerX() - w / 2, b.bottom - 4 * d, b.centerX() + w / 2, b.bottom - 1 * d);
            c.drawRoundRect(r, 2 * d, 2 * d, p);
        }
        @Override public void setAlpha(int a) {}
        @Override public void setColorFilter(ColorFilter cf) {}
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    // ---------- mini-lecteur ----------
    private final class MiniPlayer extends LinearLayout {
        private final ImageView cov;
        private final TextView t1, t2;
        private final IconButton play, next;
        private final Paint pr = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int ver = -1;

        MiniPlayer(Context c) {
            super(c);
            setGravity(Gravity.CENTER_VERTICAL);
            setPadding(dp(8), 0, dp(4), 0);
            setBackground(Style.ripple(Style.round(Style.SURFACE2, dp(18)), dp(18)));
            setElevation(dp(8));
            setWillNotDraw(false);
            cov = art(dp(10), false);
            addView(cov, new LayoutParams(dp(48), dp(48)));
            LinearLayout tx = new LinearLayout(c);
            tx.setOrientation(VERTICAL);
            tx.setPadding(dp(12), 0, dp(8), 0);
            t1 = new TextView(c);
            t1.setTextSize(15);
            t1.setTypeface(Style.medium());
            t1.setTextColor(Style.TEXT);
            t1.setSingleLine(true);
            t1.setEllipsize(TextUtils.TruncateAt.END);
            tx.addView(t1);
            t2 = new TextView(c);
            t2.setTextSize(13);
            t2.setTextColor(Style.TEXT2);
            t2.setSingleLine(true);
            t2.setEllipsize(TextUtils.TruncateAt.END);
            tx.addView(t2);
            addView(tx, new LayoutParams(0, -2, 1));
            play = new IconButton(c, R.drawable.ic_play, 28, "Lecture");
            play.setOnClickListener(v -> player.toggle());
            addView(play, new LayoutParams(dp(48), dp(48)));
            next = new IconButton(c, R.drawable.ic_next, 26, "Suivant");
            next.setOnClickListener(v -> player.next());
            addView(next, new LayoutParams(dp(48), dp(48)));
            setOnClickListener(v -> host.close());
        }

        private boolean lastPlaying;

        void update() {
            Track t = player.current();
            setVisibility(t == null || typing ? GONE : VISIBLE);
            if (t == null) return;
            if (player.version != ver) {
                ver = player.version;
                t1.setText(t.title);
                t2.setText(t.subtitle());
                Bitmap b = player.cover;
                if (b != null) {
                    cov.setScaleType(ImageView.ScaleType.CENTER_CROP);
                    cov.setPadding(0, 0, 0, 0);
                    cov.setImageBitmap(b);
                } else placeholder(cov, R.drawable.ic_music);
            }
            boolean pl = player.playing();
            if (pl != lastPlaying) { lastPlaying = pl; play.setIcon(pl ? R.drawable.ic_pause : R.drawable.ic_play); }
            // la barre de progression : on ne redessine que si elle avance d'un pixel
            int len = player.engine.length();
            int px = len > 0 ? (int) (Math.min(1, player.engine.pos / len) * getWidth()) : -1;
            if (px != lastPx || Style.accentInk != lastAcc) { lastPx = px; lastAcc = Style.accentInk; invalidate(); }
        }

        private int lastPx = -2, lastAcc;

        @Override
        protected void dispatchDraw(Canvas c) {
            super.dispatchDraw(c);
            int len = player.engine.length();
            if (len <= 0) return;
            float f = (float) Math.min(1, player.engine.pos / len);
            float inset = dp(18);
            float y = getHeight() - dp(2);
            pr.setStrokeWidth(dp(2));
            pr.setStrokeCap(Paint.Cap.ROUND);
            pr.setColor(0x1AFFFFFF);
            c.drawLine(inset, y, getWidth() - inset, y, pr);
            pr.setColor(Style.accentInk);
            c.drawLine(inset, y, inset + (getWidth() - 2 * inset) * f, y, pr);
        }
    }
}
