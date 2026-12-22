package com.spin.player;

import android.content.ContentResolver;
import android.content.Context;
import android.media.MediaDescription;
import android.media.browse.MediaBrowser;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * Ce que la voiture montre de la bibliothèque (quatre onglets, puis leur contenu), et ce que lance chaque
 * élément. Lit des fichiers et trie : toujours sur le fil de travail du service, jamais sur le fil principal.
 */
final class CarCatalog {
    static final String ROOT = "root", HOME = "home", LISTS = "lists", ALBUMS = "albums", ARTISTS = "artists";
    private static final String DJ_ID = "dj:", ALBUM_ID = "album:", ARTIST_ID = "artist:", LIST_ID = "list:", LIKED = "liked", OFFLINE = "offline";

    // clés de présentation comprises par Android Auto (hors du SDK)
    private static final String STYLE_BROWSABLE = "android.media.browse.CONTENT_STYLE_BROWSABLE_HINT";
    private static final String STYLE_PLAYABLE = "android.media.browse.CONTENT_STYLE_PLAYABLE_HINT";
    private static final String STYLE_ITEM = "android.media.browse.CONTENT_STYLE_SINGLE_ITEM_HINT";
    private static final String GROUP_TITLE = "android.media.browse.CONTENT_STYLE_GROUP_TITLE_HINT";
    private static final int LIST = 1, GRID = 2, ICON_GRID = 4;
    private static final int HOME_ALBUMS = 8;

    /** Ce qu'un choix lance. */
    static final class Choice {
        List<Track> tracks = new ArrayList<>();
        int start;
        boolean shuffle;
        /** DJ à lancer, -1 sinon. */
        int dj = -1;
        /** Liste de serveur pas encore lue : à lire avant de la lancer. */
        Playlists.Pl remote;
    }

    private final Context c;

    // bibliothèque regroupée une fois, refaite quand elle change
    private int at = -1;
    private List<Track> tracks;
    private List<Library.Group> albums, artists;

    CarCatalog(Context c) { this.c = c.getApplicationContext(); }

    private void sync() {
        int now = Library.changes();
        if (tracks != null && at == now) return;
        at = now;
        tracks = Library.everything(c);
        albums = artists = null;
    }

    private List<Library.Group> albums() {
        sync();
        if (albums == null) albums = CarLogic.sorted(Library.albums(tracks), g -> g.name);
        return albums;
    }

    private List<Library.Group> artists() {
        sync();
        if (artists == null) artists = CarLogic.sorted(Library.artists(tracks), g -> g.name);
        return artists;
    }

    boolean empty() { sync(); return tracks.isEmpty(); }

    // ---------- pages ----------
    /** Contenu d'un élément parcourable ; null si on ne le connaît pas. */
    List<MediaBrowser.MediaItem> children(String id) {
        List<MediaBrowser.MediaItem> l = new ArrayList<>();
        if (ROOT.equals(id)) {
            l.add(tab(HOME, "Accueil", R.drawable.ic_home, GRID));
            l.add(tab(LISTS, "Listes", R.drawable.ic_playlist, LIST));
            l.add(tab(ALBUMS, "Albums", R.drawable.ic_album, GRID));
            l.add(tab(ARTISTS, "Artistes", R.drawable.ic_person, LIST));
            return l;
        }
        if (HOME.equals(id)) { home(l); return l; }
        if (LISTS.equals(id)) { lists(l); return l; }
        int slash = id.indexOf('/');
        String tab = slash < 0 ? id : id.substring(0, slash), path = slash < 0 ? "" : id.substring(slash + 1);
        boolean al = ALBUMS.equals(tab);
        if (!al && !ARTISTS.equals(tab)) return null;
        CarLogic.Level<Library.Group> v = CarLogic.level(al ? albums() : artists(), g -> g.name, path);
        for (CarLogic.Slice<Library.Group> s : v.slices) {
            int n = s.items.size();
            String sub = v.ranges ? "De " + s.items.get(0).name + " à " + s.items.get(n - 1).name
                    : n + (al ? " album" : " artiste") + (n > 1 ? "s" : "");
            l.add(item(tab + "/" + s.path, s.title, sub, null, styles(al ? GRID : LIST), MediaBrowser.MediaItem.FLAG_BROWSABLE));
        }
        for (Library.Group g : v.items) l.add(al ? album(g, null) : artist(g));
        return l;
    }

    private void home(List<MediaBrowser.MediaItem> l) {
        if (empty()) return;
        for (int i = 0; i < DJ.NAMES.length; i++) {
            Bundle x = group("Les DJ de Spin");
            x.putInt(STYLE_ITEM, ICON_GRID);
            l.add(play(DJ_ID + i, DJ.NAMES[i], DJ.DESCS[i], icon(DJ.ICONS[i]), x));
        }
        for (Library.Group g : Library.recentAlbums(c, albums(), HOME_ALBUMS)) l.add(album(g, "Récemment écoutés"));
        for (Library.Group g : Library.newestAlbums(albums(), HOME_ALBUMS)) l.add(album(g, "Ajoutés récemment"));
    }

    private void lists(List<MediaBrowser.MediaItem> l) {
        int liked = Likes.all(c).size(), off = Downloads.all(c).size();
        if (liked > 0) l.add(play(LIKED, "Titres aimés", Library.count(liked), icon(R.drawable.ic_heart), null));
        if (off > 0) l.add(play(OFFLINE, "Téléchargés", "Lecture aléatoire · " + Library.count(off), icon(R.drawable.ic_down), null));
        for (Playlists.Pl p : playlists()) {
            if (l.size() >= CarLogic.PAGE) break;
            List<Track> t = Playlists.cached(p);
            String art = p.art != null ? p.art : t != null && !t.isEmpty() ? Covers.key(t.get(0)) : null;
            l.add(play(LIST_ID + p.kind + ":" + p.id, p.name, Playlists.info(p),
                    art != null ? CoverProvider.uri(c, art, CoverProvider.PLAYLIST) : icon(R.drawable.ic_playlist), group("Vos listes")));
        }
    }

    /** Listes de Spin dans leur ordre, puis celles des serveurs par nom. */
    private List<Playlists.Pl> playlists() {
        List<Playlists.Pl> l = Playlists.localCopy(c);
        l.addAll(Playlists.remote());
        return l;
    }

    private MediaBrowser.MediaItem album(Library.Group g, String title) {
        return play(ALBUM_ID + g.key, g.name, g.artist == null || g.artist.isEmpty() ? "Artiste inconnu" : g.artist,
                cover(g, CoverProvider.ALBUM), title == null ? null : group(title));
    }

    private MediaBrowser.MediaItem artist(Library.Group g) {
        return play(artistId(g), g.name, "Lecture aléatoire · " + Library.count(g.tracks.size()),
                cover(Library.albums(g.tracks).get(0), CoverProvider.PERSON), null);
    }

    private static String artistId(Library.Group g) { return ARTIST_ID + g.name.toLowerCase(Locale.ROOT); }

    private Uri cover(Library.Group album, int icon) {
        String k = Covers.key(album.tracks.get(0));
        return k != null ? CoverProvider.uri(c, k, icon) : icon(icon == CoverProvider.PERSON ? R.drawable.ic_person : R.drawable.ic_album);
    }

    // ---------- choix ----------
    /** Ce que lance un élément touché ; null s'il a disparu depuis l'affichage. */
    Choice choice(String id) {
        if (id == null) return null;
        if (id.startsWith(DJ_ID)) {
            for (int i = 0; i < DJ.NAMES.length; i++) if (id.equals(DJ_ID + i)) return dj(i);
            return null;
        }
        if (LIKED.equals(id)) return of(Likes.all(c), 0, false);
        if (OFFLINE.equals(id)) return of(Downloads.all(c), -1, true);
        if (id.startsWith(ALBUM_ID)) {
            for (Library.Group g : albums()) if (id.equals(ALBUM_ID + g.key)) return of(g.tracks, 0, false);
            return null;
        }
        if (id.startsWith(ARTIST_ID)) {
            for (Library.Group g : artists()) if (id.equals(artistId(g))) return of(g.tracks, -1, true);
            return null;
        }
        if (id.startsWith(LIST_ID)) {
            for (Playlists.Pl p : playlists()) if (id.equals(LIST_ID + p.kind + ":" + p.id)) return list(p);
            // liste de serveur affichée avant un redémarrage de Spin : ses listes ne sont pas encore relues
            String[] k = id.split(":", 3);
            int kind = source(id);
            if (kind == Track.LOCAL || k.length < 3 || Playlists.known(kind) || !connected(kind)) return null;
            Playlists.Pl p = new Playlists.Pl();
            p.kind = kind; // mêmes valeurs que Track
            p.id = k[2];
            p.name = "Liste";
            return list(p);
        }
        return null;
    }

    /** Ce qu'on dit d'un élément introuvable : son serveur est peut-être simplement déconnecté. */
    String gone(String id) {
        int kind = source(id);
        return kind == Track.LOCAL || connected(kind) ? CarLogic.GONE : CarLogic.failure(Tape.FAIL_EXPIRED, kind);
    }

    /** Source d'un album ou d'une liste (Track.JELLYFIN, Track.PLEX), Track.LOCAL sinon. */
    private static int source(String id) {
        for (String t : new String[]{ALBUM_ID, LIST_ID})
            for (int k : new int[]{Track.JELLYFIN, Track.PLEX}) if (id != null && id.startsWith(t + k + ":")) return k;
        return Track.LOCAL;
    }

    private boolean connected(int kind) { return kind == Track.JELLYFIN ? Jellyfin.connected(c) : Plex.connected(c); }

    static Choice dj(int mode) {
        Choice r = new Choice();
        r.dj = mode;
        return r;
    }

    private static Choice of(List<Track> l, int start, boolean shuffle) {
        Choice r = new Choice();
        r.tracks = l;
        r.start = start;
        r.shuffle = shuffle;
        return r;
    }

    private static Choice list(Playlists.Pl p) {
        List<Track> t = Playlists.cached(p);
        Choice r = of(t != null ? new ArrayList<>(t) : new ArrayList<>(), 0, false);
        if (t == null && p.count != 0) r.remote = p; // annoncée vide par le serveur : rien à attendre
        return r;
    }

    // ---------- voix ----------
    /** Ce que lance une demande à la voix ; x : ce que l'assistant a précisé (peut être null). Rien trouvé : null. */
    Choice search(String query, Bundle x) {
        CarLogic.Index ix = new CarLogic.Index();
        for (String n : DJ.NAMES) ix.names[CarLogic.DJ].add(n);
        List<Playlists.Pl> pls = playlists();
        List<Track> liked = Likes.all(c), off = Downloads.all(c);
        List<Choice> lists = new ArrayList<>();
        if (!liked.isEmpty()) { ix.names[CarLogic.LIST].add("Titres aimés"); lists.add(of(liked, 0, false)); }
        if (!off.isEmpty()) { ix.names[CarLogic.LIST].add("Téléchargés"); lists.add(of(off, -1, true)); }
        for (Playlists.Pl p : pls) { ix.names[CarLogic.LIST].add(p.name); lists.add(list(p)); }
        for (Library.Group g : artists()) ix.names[CarLogic.ARTIST].add(g.name);
        for (Library.Group g : albums()) { ix.names[CarLogic.ALBUM].add(g.name); ix.albumArtists.add(Objects.toString(g.artist, "")); }
        for (Track t : tracks) {
            ix.names[CarLogic.TITLE].add(Objects.toString(t.title, ""));
            ix.titleArtists.add(Objects.toString(t.artist, ""));
            ix.titleAlbums.add(Objects.toString(t.album, ""));
        }
        List<Library.Group> genres = Library.genres(tracks);
        for (Library.Group g : genres) ix.names[CarLogic.GENRE].add(g.name);

        int type = CarLogic.ANY;
        String name = null, by = null;
        String focus = x == null ? null : x.getString(MediaStore.EXTRA_MEDIA_FOCUS);
        if (focus != null) {
            by = x.getString(MediaStore.EXTRA_MEDIA_ARTIST);
            if (focus.equals(MediaStore.Audio.Artists.ENTRY_CONTENT_TYPE)) { type = CarLogic.ARTIST; name = by; by = null; }
            else if (focus.equals(MediaStore.Audio.Albums.ENTRY_CONTENT_TYPE)) { type = CarLogic.ALBUM; name = x.getString(MediaStore.EXTRA_MEDIA_ALBUM); }
            else if (focus.equals("vnd.android.cursor.item/audio")) { type = CarLogic.TITLE; name = x.getString(MediaStore.EXTRA_MEDIA_TITLE); }
            else if (focus.equals(MediaStore.Audio.Genres.ENTRY_CONTENT_TYPE)) { type = CarLogic.GENRE; name = x.getString(MediaStore.EXTRA_MEDIA_GENRE); }
            else if (focus.equals(MediaStore.Audio.Playlists.ENTRY_CONTENT_TYPE)) { type = CarLogic.LIST; name = x.getString(MediaStore.EXTRA_MEDIA_PLAYLIST); }
            if (name == null) name = query;
        }
        int[] r = CarLogic.find(ix, query, type, name, by);
        if (r == null) return null;
        switch (r[0]) {
            case CarLogic.DJ: return dj(r[1]);
            case CarLogic.LIST: return lists.get(r[1]);
            case CarLogic.ARTIST: return of(artists().get(r[1]).tracks, -1, true);
            case CarLogic.ALBUM: return of(albums().get(r[1]).tracks, 0, false);
            case CarLogic.GENRE: return of(genres.get(r[1]).tracks, -1, true);
            default:
                // un titre : son album, à partir de lui
                Track t = tracks.get(r[1]);
                for (Library.Group g : albums()) if (g.key.equals(t.albumKey())) return of(g.tracks, Math.max(0, g.tracks.indexOf(t)), false);
                return null;
        }
    }

    // ---------- éléments ----------
    private MediaBrowser.MediaItem tab(String id, String title, int icon, int playable) {
        return item(id, title, null, icon(icon), styles(playable), MediaBrowser.MediaItem.FLAG_BROWSABLE);
    }

    private static Bundle styles(int playable) {
        Bundle x = new Bundle();
        x.putInt(STYLE_BROWSABLE, LIST);
        x.putInt(STYLE_PLAYABLE, playable);
        return x;
    }

    private static Bundle group(String title) {
        Bundle x = new Bundle();
        x.putString(GROUP_TITLE, title);
        return x;
    }

    private static MediaBrowser.MediaItem play(String id, String title, String sub, Uri art, Bundle extras) {
        return item(id, title, sub, art, extras, MediaBrowser.MediaItem.FLAG_PLAYABLE);
    }

    private static MediaBrowser.MediaItem item(String id, String title, String sub, Uri art, Bundle extras, int flag) {
        return new MediaBrowser.MediaItem(new MediaDescription.Builder()
                .setMediaId(id).setTitle(title).setSubtitle(sub).setIconUri(art).setExtras(extras).build(), flag);
    }

    /** Par numéro et non par nom : la version publiée peut raccourcir les noms des ressources. */
    private Uri icon(int res) {
        return Uri.parse(ContentResolver.SCHEME_ANDROID_RESOURCE + "://" + c.getPackageName() + "/" + res);
    }

    /** Empreinte d'une page, pour ne prévenir la voiture que si elle a vraiment changé. */
    static int hash(List<MediaBrowser.MediaItem> l) {
        int r = 1;
        if (l != null) for (MediaBrowser.MediaItem i : l)
            r = 31 * r + Objects.hash(i.getMediaId(), i.getDescription().getTitle(), i.getDescription().getSubtitle(), i.getDescription().getIconUri());
        return r;
    }
}
