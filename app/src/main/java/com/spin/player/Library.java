package com.spin.player;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.provider.DocumentsContract;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Bibliothèque locale : les dossiers choisis par l'utilisateur (accès accordé une fois,
 * gardé ensuite), parcourus en entier. Titre, artiste, album et durée sont lus dans chaque
 * fichier puis gardés en cache : un nouveau scan ne relit que les fichiers ajoutés ou modifiés.
 */
final class Library {
    private Library() {}

    interface Progress { void on(int done, String current); }

    private static volatile List<Track> all = null;

    private static final java.util.concurrent.atomic.AtomicInteger changes = new java.util.concurrent.atomic.AtomicInteger();
    /** Morceaux, listes ou téléchargements modifiés : ce que montre la voiture est à revoir. */
    static void changed() { changes.incrementAndGet(); }
    static int changes() { return changes.get(); }

    static List<String> folders(Context c) {
        List<String> l = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(Jellyfin.sp(c).getString("folders", "[]"));
            for (int i = 0; i < a.length(); i++) l.add(a.getString(i));
        } catch (JSONException ignored) {}
        return l;
    }

    static void setFolders(Context c, List<String> l) {
        Jellyfin.sp(c).edit().putString("folders", new JSONArray(l).toString()).apply();
    }

    static String folderLabel(String treeUri) {
        String id = DocumentsContract.getTreeDocumentId(Uri.parse(treeUri));
        int colon = id.indexOf(':');
        String vol = colon > 0 ? id.substring(0, colon) : "";
        String path = colon >= 0 ? id.substring(colon + 1) : id;
        if (path.isEmpty()) path = "/";
        return ("primary".equals(vol) ? "" : vol + " : ") + path;
    }

    private static File indexFile(Context c) { return new File(c.getFilesDir(), "library.json"); }

    /** Morceaux connus (depuis le cache), triés par album puis numéro. */
    static synchronized List<Track> all(Context c) {
        if (all != null) return all;
        List<Track> l = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(new String(Files.readAllBytes(indexFile(c).toPath()), StandardCharsets.UTF_8));
            for (int i = 0; i < a.length(); i++) l.add(Track.fromJson(a.getJSONObject(i)));
        } catch (Exception ignored) {}
        sort(l);
        all = l;
        return l;
    }

    static void sort(List<Track> l) {
        Collections.sort(l, (x, y) -> {
            int k = cmp(x.album, y.album);
            if (k != 0) return k;
            if (x.number != y.number) return Integer.compare(x.number, y.number);
            return cmp(x.title, y.title);
        });
    }

    private static int cmp(String a, String b) {
        return (a == null ? "" : a.toLowerCase(Locale.ROOT)).compareTo(b == null ? "" : b.toLowerCase(Locale.ROOT));
    }

    /** Parcourt tous les dossiers ; à lancer hors du thread principal. */
    static void scan(Context c, Progress prog) {
        Map<String, Track> known = new HashMap<>();
        Map<String, Long> knownMod = new HashMap<>();
        try {
            JSONArray a = new JSONArray(new String(Files.readAllBytes(indexFile(c).toPath()), StandardCharsets.UTF_8));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Track t = Track.fromJson(o);
                known.put(t.ref, t);
                // fichiers lus avant la v2.1 : on les relit une fois pour avoir le genre
                knownMod.put(t.ref, o.has("g") ? o.optLong("m") : -1L);
            }
        } catch (Exception ignored) {}
        List<Track> out = new ArrayList<>();
        Map<String, Long> mods = new HashMap<>();
        int[] count = {0};
        for (String tree : folders(c)) {
            Uri treeUri = Uri.parse(tree);
            String rootId = DocumentsContract.getTreeDocumentId(treeUri);
            walk(c, treeUri, rootId, folderName(rootId), out, mods, known, knownMod, prog, count);
        }
        JSONArray a = new JSONArray();
        for (Track t : out) {
            JSONObject o = t.toJson();
            try { o.put("m", mods.getOrDefault(t.ref, 0L)); } catch (JSONException ignored) {}
            a.put(o);
        }
        try { Files.write(indexFile(c).toPath(), a.toString().getBytes(StandardCharsets.UTF_8)); }
        catch (Exception ignored) {}
        sort(out);
        synchronized (Library.class) { all = out; }
        changed();
    }

    private static String folderName(String docId) {
        int colon = docId.indexOf(':');
        String p = colon >= 0 ? docId.substring(colon + 1) : docId;
        int slash = p.lastIndexOf('/');
        p = slash >= 0 ? p.substring(slash + 1) : p;
        return p.isEmpty() ? "Racine" : p;
    }

    private static boolean isAudio(String mime, String name) {
        if (mime != null && (mime.startsWith("audio/") || mime.equals("application/ogg"))) return true;
        String n = name.toLowerCase(Locale.ROOT);
        return n.endsWith(".mp3") || n.endsWith(".flac") || n.endsWith(".m4a") || n.endsWith(".aac")
                || n.endsWith(".ogg") || n.endsWith(".opus") || n.endsWith(".wav");
    }

    private static void walk(Context c, Uri tree, String docId, String folder, List<Track> out, Map<String, Long> mods,
                             Map<String, Track> known, Map<String, Long> knownMod, Progress prog, int[] count) {
        Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, docId);
        ContentResolver cr = c.getContentResolver();
        List<String[]> dirs = new ArrayList<>();
        try (Cursor cur = cr.query(children, new String[]{
                DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE, DocumentsContract.Document.COLUMN_LAST_MODIFIED}, null, null, null)) {
            if (cur == null) return;
            while (cur.moveToNext()) {
                String id = cur.getString(0), name = cur.getString(1), mime = cur.getString(2);
                long mod = cur.isNull(3) ? 0 : cur.getLong(3);
                if (name == null || name.startsWith(".")) continue;
                if (DocumentsContract.Document.MIME_TYPE_DIR.equals(mime)) { dirs.add(new String[]{id, name}); continue; }
                if (!isAudio(mime, name)) continue;
                String uri = DocumentsContract.buildDocumentUriUsingTree(tree, id).toString();
                Track t = known.get(uri);
                Long km = knownMod.get(uri);
                if (t == null || km == null || km != mod) t = readTags(c, uri, name, folder);
                if (t.albumRef == null) t.albumRef = folder;
                t.added = mod;
                out.add(t);
                mods.put(uri, mod);
                count[0]++;
                if (prog != null && count[0] % 5 == 0) prog.on(count[0], name);
            }
        } catch (Exception ignored) {}
        for (String[] d : dirs) walk(c, tree, d[0], d[1], out, mods, known, knownMod, prog, count);
    }

    /** Morceau ouvert depuis une autre app (fichier partagé ou « Ouvrir avec »). */
    static Track trackFor(Context c, Uri uri) {
        String name = null;
        try (Cursor cur = c.getContentResolver().query(uri, new String[]{android.provider.OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cur != null && cur.moveToFirst()) name = cur.getString(0);
        } catch (Exception ignored) {}
        if (name == null) name = uri.getLastPathSegment() != null ? uri.getLastPathSegment() : "Morceau";
        Track t = readTags(c, uri.toString(), name, "Ouverts depuis d'autres apps");
        if ("Ouverts depuis d'autres apps".equals(t.album)) t.album = null;
        return t;
    }

    private static Track readTags(Context c, String uri, String fileName, String folder) {
        Track t = new Track(Track.LOCAL, uri);
        int dot = fileName.lastIndexOf('.');
        String base = dot > 0 ? fileName.substring(0, dot) : fileName;
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            r.setDataSource(c, Uri.parse(uri));
            t.title = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE);
            t.artist = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST);
            String aa = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST);
            if ((t.artist == null || t.artist.isEmpty()) && aa != null) t.artist = aa;
            t.album = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM);
            t.genre = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_GENRE);
            if (t.genre != null && t.genre.trim().isEmpty()) t.genre = null;
            String d = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            t.durationMs = d != null ? Long.parseLong(d) : 0;
            String n = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER);
            if (n != null) {
                int s = n.indexOf('/');
                t.number = Integer.parseInt((s > 0 ? n.substring(0, s) : n).trim());
            }
        } catch (Exception ignored) {
        } finally {
            try { r.release(); } catch (Exception ignored) {}
        }
        if (t.title == null || t.title.trim().isEmpty()) t.title = base;
        if (t.album == null || t.album.trim().isEmpty()) t.album = folder;
        t.albumRef = folder;
        return t;
    }

    // ---------- regroupements ----------
    static final class Group {
        final String name; String sub, artist, key; final List<Track> tracks = new ArrayList<>();
        Group(String n) { name = n; }
    }

    /** Tous les morceaux : fichiers du téléphone, serveurs connectés, et morceaux téléchargés
     *  (ceux-ci restent même quand leur serveur est déconnecté : ils sont sur le téléphone). */
    static List<Track> everything(Context c) {
        List<Track> l = new ArrayList<>(all(c));
        List<Track> server = Servers.tracks(c);
        l.addAll(server);
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (Track t : server) seen.add(t.key());
        for (Track t : Downloads.all(c)) if (seen.add(t.key())) l.add(t);
        sort(l);
        return l;
    }

    /** Morceaux d'un dossier choisi. */
    static int countIn(Context c, String tree) {
        int n = 0;
        for (Track t : all(c)) if (t.ref.startsWith(tree)) n++;
        return n;
    }

    static List<Group> albums(Context c) { return albums(everything(c)); }

    /** Les n albums écoutés le plus récemment, parmi albums. */
    static List<Group> recentAlbums(Context c, List<Group> albums, int n) {
        Map<String, Group> byKey = new HashMap<>();
        for (Group g : albums) byKey.put(g.key, g);
        List<Group> l = new ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (Track t : History.recent(c, 300)) {
            Group g = byKey.get(t.albumKey());
            if (g != null && seen.add(g.key)) l.add(g);
            if (l.size() >= n) break;
        }
        return l;
    }

    /** Les n albums ajoutés le plus récemment (date de leur morceau le plus neuf), parmi albums. */
    static List<Group> newestAlbums(List<Group> albums, int n) {
        List<Group> byDate = new ArrayList<>();
        final Map<Group, Long> added = new HashMap<>();
        for (Group g : albums) {
            long m = 0;
            for (Track t : g.tracks) m = Math.max(m, t.added);
            if (m > 0) { added.put(g, m); byDate.add(g); }
        }
        Collections.sort(byDate, (a, b) -> Long.compare(added.get(b), added.get(a)));
        return new ArrayList<>(byDate.subList(0, Math.min(n, byDate.size())));
    }

    /** Regroupe des morceaux par album, triés par nom. */
    static List<Group> albums(List<Track> tracks) {
        Map<String, Group> m = new LinkedHashMap<>();
        for (Track t : tracks) {
            String k = t.albumKey();
            Group g = m.get(k);
            if (g == null) { g = new Group(t.album == null || t.album.isEmpty() ? "Album inconnu" : t.album); g.key = k; m.put(k, g); }
            g.tracks.add(t);
        }
        for (Group g : m.values()) {
            Collections.sort(g.tracks, (x, y) -> x.number != y.number ? Integer.compare(x.number, y.number) : cmp(x.title, y.title));
            String a = g.tracks.get(0).artist;
            boolean same = true;
            for (Track t : g.tracks) if (!eq(a, t.artist)) { same = false; break; }
            g.artist = same ? a : "Artistes variés";
            g.sub = (same && a != null ? a + " · " : (same ? "" : "Artistes variés · ")) + count(g.tracks.size());
        }
        List<Group> l = new ArrayList<>(m.values());
        Collections.sort(l, (x, y) -> cmp(x.name, y.name));
        return l;
    }

    static List<Group> artists(Context c) { return artists(everything(c)); }

    static List<Group> artists(List<Track> tracks) {
        Map<String, Group> m = new HashMap<>();
        for (Track t : tracks) {
            String k = t.artist == null || t.artist.isEmpty() ? "Artiste inconnu" : t.artist;
            Group g = m.get(k.toLowerCase(Locale.ROOT));
            if (g == null) { g = new Group(k); m.put(k.toLowerCase(Locale.ROOT), g); }
            g.tracks.add(t);
        }
        List<Group> l = new ArrayList<>(m.values());
        Collections.sort(l, (x, y) -> cmp(x.name, y.name));
        for (Group g : l) {
            int n = albums(g.tracks).size();
            g.sub = (n > 1 ? n + " albums · " : "") + count(g.tracks.size());
        }
        return l;
    }

    static List<Group> genres(Context c) { return genres(everything(c)); }

    static List<Group> genres(List<Track> tracks) {
        Map<String, Group> m = new HashMap<>();
        for (Track t : tracks)
            for (String gn : t.genres()) {
                String k = gn.toLowerCase(Locale.ROOT);
                Group g = m.get(k);
                if (g == null) { g = new Group(gn); m.put(k, g); }
                g.tracks.add(t);
            }
        List<Group> l = new ArrayList<>(m.values());
        Collections.sort(l, (x, y) -> cmp(x.name, y.name));
        for (Group g : l) {
            int n = albums(g.tracks).size();
            g.sub = n + (n > 1 ? " albums · " : " album · ") + count(g.tracks.size());
        }
        return l;
    }

    static String count(int n) { return n + (n > 1 ? " morceaux" : " morceau"); }

    private static boolean eq(String a, String b) { return a == null ? b == null : a.equals(b); }
}
