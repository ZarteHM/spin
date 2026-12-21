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
        final List<Track> tracks = new ArrayList<>();
        boolean editable() { return kind == LOCAL; }
    }

    private static List<Pl> local;
    /** Listes des serveurs, gardées en mémoire après la première lecture. */
    private static volatile List<Pl> remote = new ArrayList<>();
    static volatile boolean loadingRemote;
    static volatile String remoteError;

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

    /** Après la déconnexion d'un serveur : ses listes ne sont plus montrées. */
    static void forget(int kind) {
        List<Pl> l = new ArrayList<>();
        for (Pl p : remote) if (p.kind != kind) l.add(p);
        remote = l;
    }

    /** Relit les listes des serveurs connectés, en arrière-plan. */
    static void refreshRemote(Context c, Runnable done) {
        if (loadingRemote) return;
        loadingRemote = true;
        Context app = c.getApplicationContext();
        new Thread(() -> {
            List<Pl> out = new ArrayList<>();
            StringBuilder err = new StringBuilder();
            if (Jellyfin.connected(app)) {
                try {
                    for (String[] r : Jellyfin.playlists(app)) out.add(make(JELLYFIN, r));
                } catch (Exception e) { err.append("Jellyfin : ").append(e.getMessage()); }
            }
            if (Plex.connected(app)) {
                try {
                    for (String[] r : Plex.playlists(app)) out.add(make(PLEX, r));
                } catch (Exception e) { if (err.length() > 0) err.append(" · "); err.append("Plex : ").append(e.getMessage()); }
            }
            remote = out;
            remoteError = err.length() > 0 ? err.toString() : null;
            loadingRemote = false;
            if (done != null) new android.os.Handler(android.os.Looper.getMainLooper()).post(done);
        }, "spin-playlists").start();
    }

    private static Pl make(int kind, String[] r) {
        Pl p = new Pl();
        p.kind = kind;
        p.id = r[0];
        p.name = r[1];
        try { p.count = Integer.parseInt(r[2]); } catch (Exception ignored) {}
        return p;
    }

    /** Morceaux d'une liste de serveur (réseau : à appeler hors du fil principal). */
    static List<Track> items(Context c, Pl p) throws Exception {
        if (p.kind == JELLYFIN) return Jellyfin.playlistItems(c, p.id);
        if (p.kind == PLEX) return Plex.playlistItems(c, p.id);
        return new ArrayList<>(p.tracks);
    }
}
