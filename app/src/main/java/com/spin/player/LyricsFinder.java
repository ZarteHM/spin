package com.spin.player;

import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.provider.DocumentsContract;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Cherche les paroles du morceau en cours (paroles.md §5) : .lrc voisin, balises du fichier, serveur, puis LRCLIB
 * si l'utilisateur l'a accepté. Tout se passe hors du fil principal ; l'état se lit et se change sur le fil principal.
 * Une réponse qui arrive après un changement de morceau est ignorée.
 */
final class LyricsFinder {
    static final int IDLE = 0, SEARCHING = 1, FOUND = 2, NONE = 3, INSTRUMENTAL = 4, ERROR = 5;

    /** Résultat pour {@link #track} ; lyrics peut déjà être un texte simple pendant SEARCHING. */
    int state = IDLE;
    Lyrics lyrics;
    Track track;
    /** Début de la recherche (SystemClock.uptimeMillis). */
    long startedAt;

    private static final long KEEP_NONE = 7 * 24 * 3600_000L;
    private final Context c;
    private final Handler h = new Handler(Looper.getMainLooper());
    // un fil par recherche : un serveur lent ne retarde pas le morceau suivant ; les fils inutiles s'arrêtent seuls
    private final ExecutorService pool = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "spin-lyrics");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        return t;
    });
    private volatile int gen;

    LyricsFinder(Context c) { this.c = c.getApplicationContext(); }

    /** Oublie le résultat ; une recherche en cours s'arrête à l'étape suivante. */
    void drop() {
        gen++;
        state = IDLE;
        lyrics = null;
        track = null;
    }

    void start(Track t) {
        drop();
        track = t;
        state = SEARCHING;
        startedAt = SystemClock.uptimeMillis();
        int g = gen;
        pool.execute(() -> run(t, g));
    }

    private void publish(int g, int s, Lyrics l) {
        h.post(() -> { if (g == gen) { state = s; lyrics = l; } });
    }

    private void run(Track t, int g) {
        Lyrics.Best best = new Lyrics.Best();
        int end;
        try { end = search(t, g, best); }
        catch (RuntimeException e) { end = ERROR; }   // une source imprévue ne doit jamais arrêter le lecteur
        publish(g, best.lyrics != null ? FOUND : end, best.lyrics);
    }

    private void offer(int g, Lyrics.Best best, Lyrics l, String source) {
        if (best.offer(l, source) && !best.settled()) publish(g, SEARCHING, best.lyrics);   // texte simple : tout de suite
    }

    private int search(Track t, int g, Lyrics.Best best) {
        if (t.kind == Track.LOCAL) offer(g, best, Lyrics.parse(sidecar(t)), "fichier");
        if (g != gen || best.settled()) return FOUND;
        offer(g, best, tags(t), "fichier");
        if (g != gen || best.settled()) return FOUND;
        boolean failed = false;
        if (t.kind != Track.LOCAL) {
            JSONObject k = load(t, "s");
            if (k == null) try {
                String s = t.kind == Track.JELLYFIN ? Jellyfin.lyrics(c, t.ref) : Plex.lyrics(c, t.ref);
                k = keep(t, "s", s, false);
            } catch (Exception e) { failed = true; }   // au mieux : un échec vaut « rien » pour cette fois
            if (k != null) offer(g, best, Lyrics.parse(text(k)), t.kind == Track.JELLYFIN ? "Jellyfin" : "Plex");
            if (g != gen || best.settled()) return FOUND;
        }
        if (blank(t.title) || blank(t.artist)) return failed ? ERROR : NONE;
        // celles déjà gardées s'affichent, même hors ligne ou recherche coupée
        JSONObject k = load(t, "o");
        if (k == null && online(c)) {
            if (System.currentTimeMillis() < waitUntil()) failed = true;
            else {
                if (g != gen) return FOUND;
                LrcLib.Reply r = LrcLib.get(base(), BuildConfig.VERSION_NAME, t.title, t.artist, t.album, (int) Math.min(100_000, Math.round(t.durationMs / 1000.0)));
                if (r.code == LrcLib.LIMITED) sp(c).edit().putLong("lyWait", System.currentTimeMillis() + r.waitMs).apply();
                if (r.code == LrcLib.FOUND || r.code == LrcLib.NONE) k = keep(t, "o", r.text, r.instrumental);
                else failed = true;
            }
        }
        if (k != null) {
            offer(g, best, Lyrics.parse(text(k)), "LRCLIB");
            if (k.optBoolean("i")) return INSTRUMENTAL;
        }
        return failed ? ERROR : NONE;
    }

    private String base() {
        // essais : autre adresse, seulement dans une version de développement
        return BuildConfig.DEBUG ? sp(c).getString("lyBase", LrcLib.BASE) : LrcLib.BASE;
    }

    private static boolean blank(String s) { return s == null || s.trim().isEmpty(); }

    // ---------- réglages ----------
    static SharedPreferences sp(Context c) { return Jellyfin.sp(c); }
    /** Accord jamais donné ni refusé. */
    static boolean unasked(Context c) { return !sp(c).contains("lyOnline"); }
    static boolean online(Context c) { return sp(c).getBoolean("lyOnline", false); }
    /** L'accord a été donné au moins une fois : la recherche se rallume sans le redemander. */
    static boolean agreed(Context c) { return sp(c).getBoolean("lyAgreed", false); }
    static void setOnline(Context c, boolean on) {
        SharedPreferences.Editor e = sp(c).edit().putBoolean("lyOnline", on);
        if (on) e.putBoolean("lyAgreed", true);
        e.apply();
    }

    /** « Masquer pour ce morceau ». */
    private static SharedPreferences hiddenPrefs(Context c) { return c.getSharedPreferences("lyrics_hidden", Context.MODE_PRIVATE); }
    static boolean hidden(Context c, Track t) { return t != null && hiddenPrefs(c).contains(t.key()); }
    static void setHidden(Context c, Track t, boolean on) {
        if (on) hiddenPrefs(c).edit().putBoolean(t.key(), true).apply();
        else hiddenPrefs(c).edit().remove(t.key()).apply();
    }

    /** Fin de l'attente demandée par LRCLIB ; bornée, au cas où l'horloge du téléphone a changé. */
    private long waitUntil() {
        long w = sp(c).getLong("lyWait", 0);
        return w > System.currentTimeMillis() + 24 * 3600_000L ? 0 : w;
    }

    // ---------- gardées sur le téléphone ----------
    /** Hors des sauvegardes d'Android : les paroles restent sur l'appareil. */
    private File file(Track t, String kind) {
        String k = kind + "|" + t.key() + (kind.equals("o") ? "|" + t.title + "|" + t.artist + "|" + t.album : "");
        StringBuilder b = new StringBuilder();
        try { for (byte x : MessageDigest.getInstance("SHA-1").digest(k.getBytes(StandardCharsets.UTF_8))) b.append(String.format("%02x", x)); }
        catch (java.security.NoSuchAlgorithmException e) { b.append(Integer.toHexString(k.hashCode())); }
        return new File(new File(c.getNoBackupFilesDir(), "lyrics"), b + ".json");
    }

    private JSONObject load(Track t, String kind) {
        File f = file(t, kind);
        try {
            if (!f.exists()) return null;
            JSONObject o = new JSONObject(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8));
            boolean none = text(o) == null && !o.optBoolean("i");
            long age = System.currentTimeMillis() - o.optLong("at");
            return none && (age < 0 || age > KEEP_NONE) ? null : o;
        } catch (Exception e) { return null; }
    }

    private static String text(JSONObject o) { return o.isNull("t") ? null : o.optString("t", null); }

    private JSONObject keep(Track t, String kind, String text, boolean instrumental) {
        JSONObject o = new JSONObject();
        try {
            if (text != null) o.put("t", text);
            if (instrumental) o.put("i", true);
            o.put("at", System.currentTimeMillis());
            File f = file(t, kind);
            Files.createDirectories(f.getParentFile().toPath());
            File tmp = File.createTempFile("lyrics", null, f.getParentFile());
            Files.write(tmp.toPath(), o.toString().getBytes(StandardCharsets.UTF_8));
            Files.move(tmp.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING);
        } catch (Exception ignored) {}   // mémoire pleine : on les affiche quand même
        return o;
    }

    /** « Chercher à nouveau » : oublie « introuvable » pour ce morceau, puis recommence. */
    void again(Track t) {
        drop();
        track = t;
        state = SEARCHING;
        startedAt = SystemClock.uptimeMillis();
        int g = gen;
        pool.execute(() -> {
            for (String kind : new String[]{"s", "o"}) {
                JSONObject o = load(t, kind);
                //noinspection ResultOfMethodCallIgnored
                if (o != null && text(o) == null) file(t, kind).delete();
            }
            run(t, g);
        });
    }

    // ---------- fichiers ----------
    /**
     * Texte du .lrc de même nom, dans le même dossier. Cherché au moment de l'afficher : ni l'analyse de la
     * bibliothèque ni son format ne changent, et un .lrc ajouté après coup est vu sans nouvelle analyse.
     */
    private String sidecar(Track t) {
        try {
            Uri uri = Uri.parse(t.ref);
            if (!DocumentsContract.isTreeUri(uri)) return null;   // ouvert depuis une autre app : pas d'accès au dossier
            List<String> path = DocumentsContract.findDocumentPath(c.getContentResolver(), uri).getPath();
            if (path.size() < 2) return null;
            Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(uri, path.get(path.size() - 2));
            String self = path.get(path.size() - 1), base = null, found = null;
            java.util.Map<String, String> lrc = new java.util.HashMap<>();
            try (Cursor q = c.getContentResolver().query(children, new String[]{
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME}, null, null, null)) {
                while (q != null && q.moveToNext()) {
                    String id = q.getString(0), name = q.getString(1);
                    int dot = name == null ? -1 : name.lastIndexOf('.');
                    if (id == null || dot < 0) continue;
                    if (id.equals(self)) base = name.substring(0, dot);
                    else if (name.substring(dot).equalsIgnoreCase(".lrc")) lrc.put(name.substring(0, dot).toLowerCase(java.util.Locale.ROOT), id);
                }
            }
            if (base != null) found = lrc.get(base.toLowerCase(java.util.Locale.ROOT));
            if (found == null) return null;
            try (InputStream in = c.getContentResolver().openInputStream(DocumentsContract.buildDocumentUriUsingTree(uri, found))) {
                return in == null ? null : Lyrics.decode(head(in));
            }
        } catch (Exception e) { return null; }   // carte retirée, accès perdu, fournisseur sans chemins
    }

    /** Début du fichier, sans jamais dépasser la taille lue au plus. */
    private static byte[] head(InputStream in) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while (b.size() < Lyrics.MAX_BYTES && (n = in.read(buf, 0, Math.min(buf.length, Lyrics.MAX_BYTES - b.size()))) > 0) b.write(buf, 0, n);
        return b.toByteArray();
    }

    /** Balises du fichier : celui du téléphone, ou la copie téléchargée d'un morceau de serveur. */
    private Lyrics tags(Track t) {
        try {
            if (t.kind != Track.LOCAL) {
                File f = Downloads.file(c, t);
                if (f == null || !f.exists()) return null;
                try (FileInputStream in = new FileInputStream(f)) { return LyricTags.read(in.getChannel()); }
            }
            try (ParcelFileDescriptor fd = c.getContentResolver().openFileDescriptor(Uri.parse(t.ref), "r")) {
                if (fd == null) return null;
                try (FileInputStream in = new FileInputStream(fd.getFileDescriptor())) { return LyricTags.read(in.getChannel()); }
            }
        } catch (Exception e) { return null; }
    }
}
