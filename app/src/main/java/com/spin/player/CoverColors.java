package com.spin.player;

import android.content.Context;
import android.graphics.Bitmap;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * Couleur des pochettes, pour le tri « Par couleur » : classement de chacune (Art.sortCode), gardé dans
 * filesDir/colors.json, et la lecture en fond de celles qu'on ne connaît pas encore. Un fil pour les
 * fichiers, deux requêtes de serveur au plus, en priorité basse, à part des fils des pochettes affichées.
 */
final class CoverColors {
    /** Version du classement : la changer fait tout réanalyser. */
    private static final int VERSION = 1;
    /** Échecs de réseau de suite après lesquels on n'insiste plus auprès d'un serveur. */
    private static final int GIVE_UP = 5;

    /** Classement d'une pochette, et date d'ajout du morceau dont elle vient (différente : à relire). */
    static final class Entry {
        final int code;
        final long added;
        Entry(int code, long added) { this.code = code; this.added = added; }
    }

    /** Pochette à lire. */
    static final class Job {
        final String key;
        final long added;
        Job(String key, long added) { this.key = key; this.added = added; }
    }

    // ---------- cache ----------
    private static Map<String, Entry> cache;
    private static int revision, unsaved;
    private static final Object WRITING = new Object();

    private static File file(Context c) { return new File(c.getFilesDir(), "colors.json"); }

    private static synchronized Map<String, Entry> load(Context c) {
        if (cache != null) return cache;
        cache = new HashMap<>();
        try {
            JSONObject o = new JSONObject(new String(Files.readAllBytes(file(c).toPath()), StandardCharsets.UTF_8));
            if (o.optInt("v") == VERSION) {
                JSONObject all = o.getJSONObject("c");
                for (java.util.Iterator<String> it = all.keys(); it.hasNext(); ) {
                    String k = it.next();
                    JSONArray a = all.getJSONArray(k);
                    cache.put(k, new Entry(a.getInt(0), a.getLong(1)));
                }
            }
        } catch (Exception ignored) {}   // pas encore de cache, ou illisible : on relira les pochettes
        return cache;
    }

    /** Lit le cache en avance, hors du fil principal. */
    static void preload(Context c) {
        Context app = c.getApplicationContext();
        new Thread(() -> load(app), "spin-colors-load").start();
    }

    /** Instantané des couleurs connues : la page se range d'après lui. */
    static synchronized Map<String, Entry> snapshot(Context c) { return new HashMap<>(load(c)); }

    /** Change à chaque pochette lue. */
    static synchronized int revision() { return revision; }

    static int code(Map<String, Entry> colors, String key, long added) {
        if (key == null) return Art.NO_COVER;
        Entry e = colors.get(key);
        return e != null && e.added == added ? e.code : Art.NOT_READ;
    }

    private static synchronized boolean known(Context c, Job j) {
        Entry e = load(c).get(j.key);
        return e != null && e.added == j.added;
    }

    private static synchronized boolean put(Context c, Job j, int code) {
        load(c).put(j.key, new Entry(code, j.added));
        revision++;
        return ++unsaved >= 50;
    }

    private static void save(Context c) {
        synchronized (WRITING) {
            Map<String, Entry> copy;
            synchronized (CoverColors.class) {
                if (unsaved == 0) return;
                unsaved = 0;
                copy = new HashMap<>(load(c));
            }
            try {
                JSONObject all = new JSONObject();
                for (Map.Entry<String, Entry> e : copy.entrySet())
                    all.put(e.getKey(), new JSONArray().put(e.getValue().code).put(e.getValue().added));
                File tmp = new File(c.getFilesDir(), "colors.tmp");
                Files.write(tmp.toPath(), new JSONObject().put("v", VERSION).put("c", all).toString().getBytes(StandardCharsets.UTF_8));
                Files.move(tmp.toPath(), file(c).toPath(), StandardCopyOption.REPLACE_EXISTING);
            } catch (Exception ignored) {}
        }
    }

    // ---------- lecture en fond ----------
    private ThreadPoolExecutor files, net;
    private final Set<String> queued = new HashSet<>();
    private final Map<String, Integer> misses = new HashMap<>();
    /** Numéro de la lecture en cours : un arrêt le change, les tâches d'avant ne font plus rien. */
    private int run;
    private int left, failed;
    private long startedAt;
    private Runnable end;
    /** Pochettes que l'affichage n'avait pas pu lire : une lecture réussie les retire. */
    private Set<String> unshown;
    private boolean recovered;

    synchronized boolean running() { return left > 0; }
    /** Pochettes restant à lire. */
    synchronized int left() { return left; }
    /** Pochettes non lues faute de serveur. */
    synchronized int failed() { return failed; }
    synchronized long startedAt() { return startedAt; }
    /** Vrai une fois après qu'une pochette restée grise est redevenue lisible. */
    synchronized boolean takeRecovered() {
        boolean r = recovered;
        recovered = false;
        return r;
    }

    /** Ajoute les pochettes inconnues à la lecture (en la démarrant au besoin). onEnd : appelé hors du fil principal. */
    synchronized void read(Context c, List<Job> jobs, Set<String> unshown, Runnable onEnd) {
        this.unshown = unshown;
        Context app = c.getApplicationContext();
        if (left == 0) {
            shutdown();
            queued.clear();
            misses.clear();
            failed = 0;
            startedAt = android.os.SystemClock.uptimeMillis();
        }
        end = onEnd;
        for (Job j : jobs) {
            if (known(app, j) || !queued.add(j.key)) continue;
            left++;
            final int mine = run;
            boolean local = j.key.startsWith("loc:");
            if (local && files == null) files = pool(1);
            if (!local && net == null) net = pool(2);
            (local ? files : net).execute(() -> one(app, j, mine));
        }
    }

    /** Arrête la lecture ; ce qui est lu est gardé. */
    void stop(Context c) {
        synchronized (this) {
            run++;
            shutdown();
            queued.clear();
            left = 0;
            failed = 0;
        }
        Context app = c.getApplicationContext();
        new Thread(() -> save(app), "spin-colors-save").start();
    }

    private void shutdown() {
        // la file est vidée sans interrompre la tâche en cours : une lecture coupée passerait pour une erreur
        for (ThreadPoolExecutor p : new ThreadPoolExecutor[]{files, net}) {
            if (p == null) continue;
            p.getQueue().clear();
            p.shutdown();
        }
        files = net = null;
    }

    private static ThreadPoolExecutor pool(int n) {
        return new ThreadPoolExecutor(n, n, 0, TimeUnit.MILLISECONDS, new LinkedBlockingQueue<>(), r -> new Thread(() -> {
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
            r.run();
        }, "spin-colors"));
    }

    private synchronized boolean current(int mine) { return mine == run; }

    private synchronized boolean givenUp(String server) {
        Integer n = misses.get(server);
        return n != null && n >= GIVE_UP;
    }

    private void one(Context c, Job j, int mine) {
        if (!current(mine)) return;
        String server = j.key.startsWith("loc:") ? null : j.key.substring(0, 3);
        int code = -1;   // -1 : rien à garder, on réessaiera
        if (server == null || !givenUp(server) || Covers.downloaded(c, j.key) != null) {
            try {
                Bitmap b = Covers.decode(Covers.bytes(c, j.key, 64), 64);
                code = b == null ? Art.NO_COVER : Art.sortCode(b);
            } catch (IOException e) {
                // fichier illisible ou « 404 » : sans pochette ; réseau coupé, serveur injoignable : rien
                if (server == null || "404".equals(e.getMessage())) code = Art.NO_COVER;
            } catch (Exception e) {
                if (server == null) code = Art.NO_COVER;
            } catch (OutOfMemoryError ignored) {}
        }
        boolean write = false, last;
        Runnable done;
        synchronized (this) {
            if (mine != run) return;
            if (code >= 0) {
                write = put(c, j, code);
                if (server != null) {
                    misses.remove(server);
                    if (unshown.remove(j.key)) recovered = true;
                }
            } else {
                failed++;
                if (server != null) {
                    Integer n = misses.get(server);
                    misses.put(server, n == null ? 1 : n + 1);
                }
            }
            last = --left == 0;
            done = end;
        }
        if (write || last) save(c);
        if (last && done != null) done.run();
    }
}
