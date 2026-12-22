package com.spin.player;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Index de la musique des serveurs (Jellyfin, Plex) : la liste de tous leurs morceaux est
 * gardée sur le téléphone, pour qu'ils apparaissent dans Albums, Artistes, Morceaux et Genres
 * comme les fichiers locaux. Elle est remise à jour en arrière-plan.
 */
final class Servers {
    private Servers() {}

    private static final long STALE_MS = 30 * 60_000L;

    static final class Source {
        final String id;
        List<Track> tracks = Collections.emptyList();
        long at;
        String owner, error;
        volatile int progress = -1;
        Source(String id) { this.id = id; }
    }

    static final Source JF = new Source("jf"), PX = new Source("px");
    private static boolean loaded;
    private static volatile boolean running;
    private static final Handler h = new Handler(Looper.getMainLooper());

    private static File file(Context c) { return new File(c.getFilesDir(), "servers.json"); }

    /** Le serveur auquel l'index correspond : s'il change, l'ancien index n'est plus montré. */
    private static String owner(Context c, Source s) {
        return s == JF ? Jellyfin.server(c) + "|" + Jellyfin.userName(c) : Plex.serverName(c);
    }

    private static boolean connected(Context c, Source s) { return s == JF ? Jellyfin.connected(c) : Plex.connected(c); }

    private static synchronized void load(Context c) {
        if (loaded) return;
        loaded = true;
        try {
            JSONObject o = new JSONObject(new String(Files.readAllBytes(file(c).toPath()), StandardCharsets.UTF_8));
            for (Source s : new Source[]{JF, PX}) {
                JSONObject so = o.optJSONObject(s.id);
                if (so == null) continue;
                s.at = so.optLong("at");
                s.owner = so.optString("owner", null);
                JSONArray a = so.optJSONArray("t");
                List<Track> l = new ArrayList<>();
                if (a != null) for (int i = 0; i < a.length(); i++) l.add(Track.fromJson(a.getJSONObject(i)));
                s.tracks = l;
            }
        } catch (Exception ignored) {}
    }

    private static synchronized void save(Context c) {
        try {
            JSONObject o = new JSONObject();
            for (Source s : new Source[]{JF, PX}) {
                JSONArray a = new JSONArray();
                for (Track t : s.tracks) a.put(t.toJson());
                o.put(s.id, new JSONObject().put("at", s.at).put("owner", s.owner).put("t", a));
            }
            Files.write(file(c).toPath(), o.toString().getBytes(StandardCharsets.UTF_8));
        } catch (Exception ignored) {}
    }

    /** Morceaux des serveurs connectés. */
    static synchronized List<Track> tracks(Context c) {
        load(c);
        List<Track> l = new ArrayList<>();
        for (Source s : new Source[]{JF, PX})
            if (connected(c, s) && owner(c, s).equals(s.owner)) l.addAll(s.tracks);
        return l;
    }

    static synchronized int count(Context c, boolean plex) {
        load(c);
        Source s = plex ? PX : JF;
        return connected(c, s) && owner(c, s).equals(s.owner) ? s.tracks.size() : 0;
    }

    static boolean running() { return running; }

    /** Texte d'état pour l'écran Sources. */
    static String status(Context c, boolean plex) {
        Source s = plex ? PX : JF;
        if (s.progress >= 0) return "Lecture du serveur… " + Library.count(s.progress);
        int n = count(c, plex);
        String base = n > 0 ? Library.count(n) + " dans la bibliothèque" : "Bibliothèque pas encore lue";
        return s.error != null ? base + " · erreur : " + s.error : base;
    }

    /** Remet l'index à jour s'il a plus de 30 min (ou toujours si force) ; done est appelé s'il a changé. */
    static void refresh(Context c, boolean force, Runnable done) {
        Context app = c.getApplicationContext();
        load(app);
        if (running) return;
        List<Source> todo = new ArrayList<>();
        long now = System.currentTimeMillis();
        for (Source s : new Source[]{JF, PX}) {
            if (!connected(app, s)) continue;
            if (force || !owner(app, s).equals(s.owner) || now - s.at > STALE_MS) todo.add(s);
        }
        if (todo.isEmpty()) return;
        running = true;
        new Thread(() -> {
            boolean changed = false;
            for (Source s : todo) {
                s.progress = 0;
                h.post(done);
                try {
                    List<Track> l = s == JF ? Jellyfin.allTracks(app, n -> s.progress = n)
                            : Plex.allTracks(app, n -> s.progress = n);
                    synchronized (Servers.class) {
                        s.tracks = l;
                        s.at = System.currentTimeMillis();
                        s.owner = owner(app, s);
                        s.error = null;
                    }
                    changed = true;
                    Library.changed();
                } catch (Exception e) {
                    s.error = e.getMessage() != null ? e.getMessage() : "serveur injoignable";
                }
                s.progress = -1;
            }
            if (changed) save(app);
            running = false;
            h.post(done);
        }, "spin-index").start();
    }
}
