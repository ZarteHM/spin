package com.spin.player;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Historique d'écoute, gardé sur le téléphone uniquement : combien de fois et quand chaque
 * morceau a été lancé. Sert à l'accueil (« Récemment écoutés ») et aux DJ.
 */
final class History {
    private History() {}

    static final class Entry { Track track; int count; long last; }

    private static final int MAX = 3000;
    private static LinkedHashMap<String, Entry> map;
    static volatile int version;

    private static File file(Context c) { return new File(c.getFilesDir(), "history.json"); }

    private static synchronized Map<String, Entry> load(Context c) {
        if (map != null) return map;
        map = new LinkedHashMap<>();
        try {
            JSONArray a = new JSONArray(new String(Files.readAllBytes(file(c).toPath()), StandardCharsets.UTF_8));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Entry e = new Entry();
                e.track = Track.fromJson(o.getJSONObject("t"));
                e.count = o.optInt("n");
                e.last = o.optLong("l");
                map.put(e.track.key(), e);
            }
        } catch (Exception ignored) {}
        return map;
    }

    /** Un morceau vient de démarrer. */
    static synchronized void record(Context c, Track t) {
        Map<String, Entry> m = load(c);
        Entry e = m.remove(t.key());
        if (e == null) { e = new Entry(); e.track = t; }
        e.count++;
        e.last = System.currentTimeMillis();
        m.put(t.key(), e); // le plus récent en dernier
        version++;
        while (m.size() > MAX) m.remove(m.keySet().iterator().next());
        save(c);
    }

    private static void save(Context c) {
        JSONArray a = new JSONArray();
        try {
            for (Entry e : map.values()) a.put(new JSONObject().put("t", e.track.toJson()).put("n", e.count).put("l", e.last));
            Files.write(file(c).toPath(), a.toString().getBytes(StandardCharsets.UTF_8));
        } catch (Exception ignored) {}
    }

    static synchronized Map<String, Entry> stats(Context c) { return new HashMap<>(load(c)); }

    /** Les morceaux les plus récemment lancés, du plus récent au plus ancien. */
    static synchronized List<Track> recent(Context c, int n) {
        List<Entry> l = new ArrayList<>(load(c).values());
        List<Track> out = new ArrayList<>();
        for (int i = l.size() - 1; i >= 0 && out.size() < n; i--) out.add(l.get(i).track);
        return out;
    }
}
