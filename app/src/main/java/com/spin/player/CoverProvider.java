package com.spin.player;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * Les pochettes montrées par la voiture, en lecture seule : content://…covers/icône/empreinte.
 * L'empreinte (avec un sel propre au téléphone) ne dit rien de l'image, et seules les pochettes de la
 * bibliothèque sont servies : ni chemin, ni jeton, ni adresse de serveur. Sans pochette : l'icône demandée.
 */
public class CoverProvider extends ContentProvider {
    private static final int SIZE = 320, MAX_FILES = 400;
    private static final long NONE_MS = 24 * 3600_000L, DOWN_MS = 30_000L;
    private static final String[] ICONS = {"album", "person", "playlist"};
    private static final int[] ICON_RES = {R.drawable.ic_album, R.drawable.ic_person, R.drawable.ic_playlist};
    static final int ALBUM = 0, PERSON = 1, PLAYLIST = 2;

    /** Empreinte → clé des pochettes déjà annoncées. */
    private static final Map<String, String> known = new ConcurrentHashMap<>();
    private static String salt;
    /** Serveur muet (« jf », « px ») → heure jusqu'à laquelle on ne le sollicite plus. */
    private static final Map<String, Long> down = new ConcurrentHashMap<>();
    // le réseau attend ici, pas sur les fils Binder du service : ils portent aussi les commandes de la voiture
    private static final ThreadPoolExecutor pool = new ThreadPoolExecutor(3, 3, 20, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(200), r -> new Thread(r, "spin-car-cover"));
    static { pool.allowCoreThreadTimeOut(true); }

    /** Adresse à donner à la voiture pour cette pochette ; icon : ce qu'on montre si elle n'existe pas. */
    static Uri uri(Context c, String key, int icon) {
        String id = id(c, key);
        known.put(id, key);
        return new Uri.Builder().scheme("content").authority(c.getPackageName() + ".covers")
                .appendPath(ICONS[icon]).appendPath(id).build();
    }

    private static String id(Context c, String key) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest((salt(c) + key).getBytes(StandardCharsets.UTF_8));
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < 16; i++) b.append(Character.forDigit((d[i] >> 4) & 15, 16)).append(Character.forDigit(d[i] & 15, 16));
            return b.toString();
        } catch (java.security.NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }

    private static synchronized String salt(Context c) {
        if (salt == null) salt = Jellyfin.sp(c).getString("coverSalt", null);
        if (salt == null) Jellyfin.sp(c).edit().putString("coverSalt", salt = UUID.randomUUID().toString()).apply();
        return salt;
    }

    @Override public boolean onCreate() { return true; }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        List<String> p = uri.getPathSegments();
        int icon = p.size() == 2 ? Arrays.asList(ICONS).indexOf(p.get(0)) : -1;
        if (!"r".equals(mode) || icon < 0 || !p.get(1).matches("[0-9a-f]{32}")) throw new FileNotFoundException();
        String id = p.get(1);
        Context c = getContext();
        File f = new File(dir(c), id);
        if (f.length() > 0) {
            //noinspection ResultOfMethodCallIgnored
            f.setLastModified(System.currentTimeMillis());
            return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY);
        }
        try {
            ParcelFileDescriptor[] pipe = ParcelFileDescriptor.createPipe();
            try {
                pool.execute(() -> {
                    try (OutputStream o = new ParcelFileDescriptor.AutoCloseOutputStream(pipe[1])) {
                        byte[] img = load(c, id);
                        o.write(img != null ? img : icon(c, icon));
                    } catch (IOException ignored) {} // la voiture n'en veut plus
                });
            } catch (RejectedExecutionException e) {
                pipe[0].close();
                pipe[1].close();
                throw new FileNotFoundException();
            }
            return pipe[0];
        } catch (FileNotFoundException e) { throw e; }
        catch (IOException e) { throw new FileNotFoundException(); }
    }

    private static File dir(Context c) {
        File d = new File(c.getCacheDir(), "covers");
        //noinspection ResultOfMethodCallIgnored
        d.mkdirs();
        return d;
    }

    /** Image prête à envoyer, gardée dans le cache ; null s'il n'y en a pas. */
    private static byte[] load(Context c, String id) {
        File f = new File(dir(c), id);
        try {
            if (f.length() > 0) return Files.readAllBytes(f.toPath()); // demandée deux fois de suite
            // fichier vide : on sait depuis peu qu'elle n'existe pas
            if (f.exists() && System.currentTimeMillis() - f.lastModified() < NONE_MS) return null;
            String key = known.get(id);
            if (key == null) { learn(c); key = known.get(id); }
            if (key == null) return null;
            String src = key.substring(0, 2);
            boolean net = !key.startsWith("loc:") && Covers.downloaded(c, key) == null;
            Long until = down.get(src);
            if (net && until != null && System.currentTimeMillis() < until) return null;
            byte[] out = new byte[0];
            try {
                Bitmap b = Covers.decode(Covers.bytes(c, key, SIZE), SIZE);
                if (b != null) out = jpeg(b);
            } catch (IOException e) {
                if (net && !Covers.absent(e)) { down.put(src, System.currentTimeMillis() + DOWN_MS); return null; }
            } catch (RuntimeException ignored) {} // fichier illisible : pas de pochette
            keep(f, out);
            return out.length > 0 ? out : null;
        } catch (IOException e) { return null; }
    }

    /** Après un redémarrage de Spin, la voiture redemande d'anciennes adresses : on refait la liste des pochettes connues. */
    private static synchronized void learn(Context c) {
        Set<String> keys = new HashSet<>();
        add(keys, Library.everything(c));
        add(keys, Likes.all(c));
        List<Playlists.Pl> pls = new ArrayList<>(Playlists.localCopy(c));
        pls.addAll(Playlists.remote());
        for (Playlists.Pl p : pls) {
            if (p.art != null) keys.add(p.art);
            List<Track> t = Playlists.cached(p);
            if (t != null && !t.isEmpty()) add(keys, Collections.singletonList(t.get(0)));
        }
        for (String k : keys) known.put(id(c, k), k);
    }

    private static void add(Set<String> keys, Collection<Track> l) {
        for (Track t : l) { String k = Covers.key(t); if (k != null) keys.add(k); }
    }

    private static byte[] jpeg(Bitmap b) {
        float s = Math.min(1f, SIZE / (float) Math.max(b.getWidth(), b.getHeight()));
        if (s < 1) b = Bitmap.createScaledBitmap(b, Math.max(1, Math.round(b.getWidth() * s)), Math.max(1, Math.round(b.getHeight() * s)), true);
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        b.compress(Bitmap.CompressFormat.JPEG, 85, o);
        return o.toByteArray();
    }

    /** Écrit d'un bloc, puis retire les plus anciennes au-delà de MAX_FILES. */
    private static void keep(File f, byte[] data) {
        try {
            File tmp = File.createTempFile("new", null, f.getParentFile());
            Files.write(tmp.toPath(), data);
            Files.move(tmp.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException ignored) {}
        synchronized (known) {
            File[] all = f.getParentFile().listFiles();
            if (all == null || all.length <= MAX_FILES) return;
            long[] at = new long[all.length];
            Integer[] order = new Integer[all.length];
            for (int i = 0; i < all.length; i++) { at[i] = all[i].lastModified(); order[i] = i; }
            Arrays.sort(order, (x, y) -> Long.compare(at[x], at[y]));
            for (int i = 0; i < all.length - MAX_FILES * 3 / 4; i++) //noinspection ResultOfMethodCallIgnored
                all[order[i]].delete();
        }
    }

    /** L'icône sur une tuile, comme un album sans pochette dans la bibliothèque. */
    private static byte[] icon(Context c, int icon) {
        Bitmap b = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        cv.drawColor(Style.SURFACE2);
        Drawable d = c.getDrawable(ICON_RES[icon]).mutate();
        d.setTint(Style.TEXT3);
        int m = Math.round(SIZE * 0.3f);
        d.setBounds(m, m, SIZE - m, SIZE - m);
        d.draw(cv);
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        b.compress(Bitmap.CompressFormat.PNG, 100, o);
        return o.toByteArray();
    }

    @Override public String getType(Uri u) { return "image/*"; }
    @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) { return null; }
    @Override public Uri insert(Uri u, ContentValues v) { throw new UnsupportedOperationException(); }
    @Override public int delete(Uri u, String s, String[] a) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { throw new UnsupportedOperationException(); }
}
