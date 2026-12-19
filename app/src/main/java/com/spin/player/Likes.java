package com.spin.player;

import android.content.Context;

import org.json.JSONArray;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Les morceaux aimés (cœur), gardés sur le téléphone. Pour Jellyfin et Plex, le « j'aime » est
 * aussi envoyé au serveur (favori Jellyfin, 5 étoiles Plex) quand c'est possible.
 */
final class Likes {
    private Likes() {}

    private static LinkedHashMap<String, Track> map;
    static volatile int version;

    private static File file(Context c) { return new File(c.getFilesDir(), "likes.json"); }

    private static synchronized Map<String, Track> load(Context c) {
        if (map != null) return map;
        map = new LinkedHashMap<>();
        try {
            JSONArray a = new JSONArray(new String(Files.readAllBytes(file(c).toPath()), StandardCharsets.UTF_8));
            for (int i = 0; i < a.length(); i++) {
                Track t = Track.fromJson(a.getJSONObject(i));
                map.put(t.key(), t);
            }
        } catch (Exception ignored) {}
        return map;
    }

    static synchronized boolean liked(Context c, Track t) { return t != null && load(c).containsKey(t.key()); }

    /** Bascule le cœur ; renvoie le nouvel état. */
    static synchronized boolean toggle(Context c, Track t) {
        Map<String, Track> m = load(c);
        boolean on = m.remove(t.key()) == null;
        if (on) m.put(t.key(), t);
        version++;
        JSONArray a = new JSONArray();
        for (Track x : m.values()) a.put(x.toJson());
        try { Files.write(file(c).toPath(), a.toString().getBytes(StandardCharsets.UTF_8)); } catch (Exception ignored) {}
        Context app = c.getApplicationContext();
        if (t.kind != Track.LOCAL) new Thread(() -> {
            try {
                if (t.kind == Track.JELLYFIN) Jellyfin.setFavorite(app, t.ref, on);
                else if (t.kind == Track.PLEX) Plex.setLiked(app, t.ref, on);
            } catch (Exception ignored) {} // hors ligne : le cœur reste au moins sur le téléphone
        }, "spin-like").start();
        return on;
    }

    /** Du plus récent au plus ancien. */
    static synchronized List<Track> all(Context c) {
        List<Track> l = new ArrayList<>(load(c).values());
        java.util.Collections.reverse(l);
        return l;
    }
}
