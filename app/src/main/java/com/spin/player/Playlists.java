package com.spin.player;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/**
 * Listes de lecture : celles de Spin (gardées sur le téléphone, modifiables, pouvant mêler
 * fichiers locaux, Jellyfin et Plex) et celles des serveurs (en lecture seule).
 */
final class Playlists {
    private Playlists() {}

    static final int LOCAL = 0, JELLYFIN = 1, PLEX = 2;

    static final class Pl {
        int kind;
        String id, name;
        int count = -1;
        /** Image de la liste fournie par le serveur, en clé de pochette (« jf:… », « px:… ») ; null : aucune. */
        String art;
        final List<Track> tracks = new ArrayList<>();
        boolean editable() { return kind == LOCAL; }
    }

    private static List<Pl> local;
    /** Listes des serveurs, gardées en mémoire après la première lecture. */
    private static volatile List<Pl> remote = new ArrayList<>();
    static volatile boolean loadingRemote;
    /** Dernière erreur de lecture des listes, par serveur (indice JELLYFIN ou PLEX) ; null : lues. */
    private static final String[] remoteError = new String[3];
    /** Heure de la dernière lecture des listes des serveurs (0 : jamais). */
    private static volatile long remoteAt;
    /** Contenu des listes des serveurs déjà ouvertes, gardé pour la session (clé : serveur + identifiant). */
    private static final java.util.Map<String, List<Track>> cache = new java.util.HashMap<>();

    private static File file(Context c) { return new File(c.getFilesDir(), "playlists.json"); }

    static synchronized List<Pl> local(Context c) {
        if (local != null) return local;
        local = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(new String(Files.readAllBytes(file(c).toPath()), StandardCharsets.UTF_8));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Pl p = new Pl();
                p.kind = LOCAL;
                p.id = o.getString("id");
                p.name = o.getString("name");
                JSONArray t = o.getJSONArray("t");
                for (int k = 0; k < t.length(); k++) p.tracks.add(Track.fromJson(t.getJSONObject(k)));
                p.count = p.tracks.size();
                local.add(p);
            }
        } catch (Exception ignored) {}
        return local;
    }

    /** Copies des listes de Spin, sûres hors du fil principal. */
    static synchronized List<Pl> localCopy(Context c) {
        List<Pl> l = new ArrayList<>();
        for (Pl p : local(c)) {
            Pl q = new Pl();
            q.kind = p.kind;
            q.id = p.id;
            q.name = p.name;
            q.tracks.addAll(p.tracks);
            q.count = q.tracks.size();
            l.add(q);
        }
        return l;
    }

    static synchronized void save(Context c) {
        JSONArray a = new JSONArray();
        try {
            for (Pl p : local(c)) {
                JSONArray t = new JSONArray();
                for (Track x : p.tracks) t.put(x.toJson());
                a.put(new JSONObject().put("id", p.id).put("name", p.name).put("t", t));
                p.count = p.tracks.size();
            }
            Files.write(file(c).toPath(), a.toString().getBytes(StandardCharsets.UTF_8));
        } catch (Exception ignored) {}
        Library.changed();
    }

    static synchronized Pl create(Context c, String name) {
        Pl p = new Pl();
        p.kind = LOCAL;
        p.id = Long.toString(System.currentTimeMillis(), 36);
        p.name = name;
        p.count = 0;
        local(c).add(0, p);
        save(c);
        return p;
    }

    static synchronized void add(Context c, Pl p, List<Track> tracks) {
        p.tracks.addAll(tracks);
        save(c);
    }

    static synchronized void delete(Context c, Pl p) {
        local(c).remove(p);
        save(c);
    }

    static List<Pl> remote() { return remote; }

    static String remoteError(int kind) { return remoteError[kind]; }

    /** Vrai si les listes des serveurs n'ont jamais été lues, ou plus depuis 5 minutes. */
    static boolean stale() { return remoteAt == 0 || System.currentTimeMillis() - remoteAt > 5 * 60_000L; }

    /** Vrai une fois les listes de ce serveur vraiment lues dans cette session. */
    static boolean known(int kind) { return remoteAt != 0 && remoteError[kind] == null; }

    /** Vrai si la dernière lecture a échoué (au moins en partie) il y a plus d'une minute. */
    static boolean failedAWhileAgo() {
        return (remoteError[JELLYFIN] != null || remoteError[PLEX] != null) && System.currentTimeMillis() - remoteAt > 60_000L;
    }

    /** « 24 morceaux · Plex » ; « 12 morceaux » pour une liste de Spin ; « Plex » seul si le nombre est inconnu. */
    static String info(Pl pl) {
        List<Track> t = cached(pl);
        int n = t != null ? t.size() : pl.count;
        String src = pl.kind == JELLYFIN ? "Jellyfin" : pl.kind == PLEX ? "Plex" : null;
        String cnt = n >= 0 ? Library.count(n) : null;
        if (src == null) return cnt != null ? cnt : "";
        return cnt != null ? cnt + " · " + src : src;
    }

    /** Après la déconnexion d'un serveur : ses listes (et leur contenu gardé) ne sont plus montrées. */
    static void forget(int kind) {
        List<Pl> l = new ArrayList<>();
        for (Pl p : remote) if (p.kind != kind) l.add(p);
        remote = l;
        remoteError[kind] = null;
        synchronized (cache) { cache.keySet().removeIf(k -> k.startsWith(kind + ":")); }
        Library.changed();
    }

    /** Relit les listes des serveurs connectés, en arrière-plan ; celles d'un serveur injoignable restent. */
    static void refreshRemote(Context c, Runnable done) {
        if (loadingRemote) return;
        loadingRemote = true;
        Context app = c.getApplicationContext();
        List<Pl> before = remote;
        new Thread(() -> {
            List<Pl> out = new ArrayList<>();
            for (int kind : new int[]{JELLYFIN, PLEX}) {
                boolean on = kind == JELLYFIN ? Jellyfin.connected(app) : Plex.connected(app);
                if (!on) { remoteError[kind] = null; continue; }
                try {
                    for (String[] r : kind == JELLYFIN ? Jellyfin.playlists(app) : Plex.playlists(app)) out.add(make(kind, r));
                    remoteError[kind] = null;
                } catch (Exception e) {
                    remoteError[kind] = "Serveur injoignable";
                    for (Pl p : before) if (p.kind == kind) out.add(p);
                }
            }
            // par nom, sans tenir compte de la casse ni des accents
            java.util.Collections.sort(out, (a, b) -> fold(a.name).compareTo(fold(b.name)));
            remote = out;
            remoteAt = System.currentTimeMillis();
            loadingRemote = false;
            Library.changed();
            if (done != null) new android.os.Handler(android.os.Looper.getMainLooper()).post(done);
        }, "spin-playlists").start();
    }

    private static String fold(String s) {
        if (s == null) return "";
        return java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(java.util.Locale.ROOT);
    }

    private static Pl make(int kind, String[] r) {
        Pl p = new Pl();
        p.kind = kind;
        p.id = r[0];
        p.name = r[1];
        try { p.count = Integer.parseInt(r[2]); } catch (Exception ignored) {}
        if (r.length > 3 && r[3] != null && !r[3].isEmpty()) p.art = (kind == JELLYFIN ? "jf:" : "px:") + r[3];
        return p;
    }

    /** Morceaux d'une liste de serveur (réseau : à appeler hors du fil principal). */
    static List<Track> items(Context c, Pl p) throws Exception {
        if (p.editable()) return new ArrayList<>(p.tracks);
        List<Track> t = p.kind == JELLYFIN ? Jellyfin.playlistItems(c, p.id) : Plex.playlistItems(c, p.id);
        synchronized (cache) { cache.put(p.kind + ":" + p.id, t); }
        Library.changed();
        return t;
    }

    /** Contenu déjà lu d'une liste de serveur (mémoire seulement) ; null : pas encore lu. */
    static List<Track> cached(Pl p) {
        if (p.editable()) return p.tracks;
        synchronized (cache) { return cache.get(p.kind + ":" + p.id); }
    }
}
