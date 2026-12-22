package com.spin.player;

import android.content.Context;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Morceaux Jellyfin et Plex téléchargés pour l'écoute hors ligne, avec leur pochette.
 * Gardés dans le dossier de l'app (supprimés avec elle) ; le fichier d'origine, sans conversion.
 */
final class Downloads {
    private Downloads() {}

    private static final class Entry { Track track; String file, cover; }

    private static LinkedHashMap<String, Entry> map;
    private static final ExecutorService worker = Executors.newSingleThreadExecutor();
    private static final Handler h = new Handler(Looper.getMainLooper());
    private static int queued, done, failed;
    /** Clés des morceaux déjà en file : un second « Télécharger » ne les ajoute pas une deuxième fois. */
    private static final java.util.HashSet<String> pending = new java.util.HashSet<>();

    private static File dir(Context c) {
        File base = c.getExternalFilesDir(Environment.DIRECTORY_MUSIC);
        if (base == null) base = new File(c.getFilesDir(), "music");
        File d = new File(base, "Spin");
        //noinspection ResultOfMethodCallIgnored
        d.mkdirs();
        return d;
    }

    private static File index(Context c) { return new File(c.getFilesDir(), "downloads.json"); }

    private static synchronized Map<String, Entry> load(Context c) {
        if (map != null) return map;
        map = new LinkedHashMap<>();
        try {
            JSONObject o = new JSONObject(new String(Files.readAllBytes(index(c).toPath()), StandardCharsets.UTF_8));
            for (java.util.Iterator<String> it = o.keys(); it.hasNext(); ) {
                String k = it.next();
                JSONObject e = o.getJSONObject(k);
                Entry en = new Entry();
                en.track = Track.fromJson(e.getJSONObject("t"));
                en.file = e.getString("f");
                en.cover = e.optString("c", null);
                if (new File(en.file).exists()) map.put(k, en);
            }
        } catch (Exception ignored) {}
        return map;
    }

    private static synchronized void save(Context c) {
        JSONObject o = new JSONObject();
        try {
            for (Map.Entry<String, Entry> e : map.entrySet())
                o.put(e.getKey(), new JSONObject().put("t", e.getValue().track.toJson()).put("f", e.getValue().file).put("c", e.getValue().cover));
            Files.write(index(c).toPath(), o.toString().getBytes(StandardCharsets.UTF_8));
        } catch (Exception ignored) {}
    }

    static synchronized boolean has(Context c, Track t) { return t != null && load(c).containsKey(t.key()); }

    /** Fichier local du morceau, ou null. */
    static synchronized File file(Context c, Track t) {
        Entry e = t == null ? null : load(c).get(t.key());
        return e == null ? null : new File(e.file);
    }

    /** Pochette enregistrée avec le morceau, ou null. */
    static synchronized File cover(Context c, Track t) {
        Entry e = t == null ? null : load(c).get(t.key());
        return e == null || e.cover == null ? null : new File(e.cover);
    }

    /** Pochette d'album enregistrée avec ses morceaux (kind, puis id de l'album), ou null. */
    static File albumCover(Context c, int kind, String albumId) {
        File f = new File(dir(c), "cover_" + kind + "_" + safe(albumId) + ".jpg");
        return f.exists() ? f : null;
    }

    static synchronized List<Track> all(Context c) {
        List<Track> l = new ArrayList<>();
        for (Entry e : load(c).values()) l.add(e.track);
        Library.sort(l);
        return l;
    }

    /** Taille occupée par les morceaux téléchargés parmi tracks (« 42 Mo »). */
    static synchronized String size(Context c, List<Track> tracks) {
        long b = 0;
        for (Track t : tracks) { File f = file(c, t); if (f != null) b += f.length(); }
        return b >= 1L << 30 ? String.format(java.util.Locale.FRANCE, "%.1f Go", b / (double) (1L << 30))
                : Math.max(1, b >> 20) + " Mo";
    }

    static synchronized void remove(Context c, List<Track> tracks) {
        Map<String, Entry> m = load(c);
        for (Track t : tracks) {
            Entry e = m.remove(t.key());
            if (e == null) continue;
            //noinspection ResultOfMethodCallIgnored
            new File(e.file).delete();
            // la pochette est partagée par l'album : on la garde si un autre morceau s'en sert
            boolean shared = false;
            for (Entry o : m.values()) if (e.cover != null && e.cover.equals(o.cover)) { shared = true; break; }
            if (!shared && e.cover != null) //noinspection ResultOfMethodCallIgnored
                new File(e.cover).delete();
        }
        save(c);
        Library.changed();
    }

    /** Télécharge les morceaux de serveur pas encore présents, un par un, en arrière-plan.
     *  Renvoie le nombre de morceaux ajoutés à la file (0 : tout est déjà là ou en cours). */
    static int download(Context c, List<Track> tracks) {
        Context app = c.getApplicationContext();
        List<Track> todo = new ArrayList<>();
        synchronized (Downloads.class) {
            for (Track t : tracks)
                if (t.kind != Track.LOCAL && !has(app, t) && pending.add(t.key())) todo.add(t);
            if (todo.isEmpty()) return 0;   // tout est déjà téléchargé ou en cours
            queued += todo.size();
        }
        status();
        for (Track t : todo) worker.execute(() -> {
            boolean ok = false;
            try { ok = fetch(app, t); } catch (Exception ignored) {}
            synchronized (Downloads.class) { done++; if (!ok) failed++; pending.remove(t.key()); }
            status();
        });
        return todo.size();
    }

    private static void status() {
        h.post(() -> {
            Player p = Player.get();
            if (p == null) return;
            int q, d, f;
            synchronized (Downloads.class) { q = queued; d = done; f = failed; }
            if (d < q) p.busy = "Téléchargement · " + (d + 1) + " / " + q;
            else if (q > 0) {
                p.busy = null;
                p.message = f == 0 ? (q > 1 ? q + " morceaux téléchargés" : "Morceau téléchargé") + " : écoutables sans réseau"
                        : (q - f) + " téléchargés, " + f + " impossibles (réseau ?)";
                synchronized (Downloads.class) { queued = done = failed = 0; }
            }
            p.version++;
        });
    }

    private static String safe(String s) { return s.replaceAll("[^A-Za-z0-9_-]", "_"); }

    private static boolean fetch(Context c, Track t) throws Exception {
        String url = t.kind == Track.JELLYFIN ? Jellyfin.streamUrl(c, t) : Plex.streamUrl(c, t);
        Map<String, String> hd = t.kind == Track.JELLYFIN ? Jellyfin.headers(c) : Plex.headers(c);
        File out = new File(dir(c), t.kind + "_" + safe(t.ref) + ext(t));
        File tmp = new File(out.getPath() + ".part");
        HttpURLConnection con = (HttpURLConnection) new URL(url).openConnection();
        con.setConnectTimeout(15_000);
        con.setReadTimeout(30_000);
        if (hd != null) for (Map.Entry<String, String> e : hd.entrySet()) con.setRequestProperty(e.getKey(), e.getValue());
        if (con.getResponseCode() != 200) return false;
        try (InputStream in = con.getInputStream(); OutputStream os = new FileOutputStream(tmp)) {
            byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
        }
        if (!tmp.renameTo(out)) return false;
        // la pochette de l'album, une fois
        String cover = null;
        try {
            String albumId = t.albumRef != null ? t.albumRef : t.ref;
            File cf = new File(dir(c), "cover_" + t.kind + "_" + safe(albumId) + ".jpg");
            if (!cf.exists()) {
                byte[] img = t.kind == Track.JELLYFIN ? Jellyfin.fetch(c, Jellyfin.imageUrl(c, albumId, 600))
                        : t.albumRef != null ? Plex.fetch(c, Plex.imageUrl(c, t.albumRef, 600)) : null;
                if (img != null) Files.write(cf.toPath(), img);
            }
            if (cf.exists()) cover = cf.getPath();
        } catch (Exception ignored) {}
        synchronized (Downloads.class) {
            Entry e = new Entry();
            e.track = t;
            e.file = out.getPath();
            e.cover = cover;
            load(c).put(t.key(), e);
            save(c);
            Library.changed();
        }
        return true;
    }

    private static String ext(Track t) {
        String p = t.path != null ? t.path.toLowerCase(java.util.Locale.ROOT) : "";
        for (String e : new String[]{".flac", ".mp3", ".m4a", ".ogg", ".opus", ".wav", ".aac"})
            if (p.contains(e)) return e;
        return ".audio"; // le décodeur reconnaît le format au contenu
    }
}
