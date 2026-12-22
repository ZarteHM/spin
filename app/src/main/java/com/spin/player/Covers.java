package com.spin.player;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaMetadataRetriever;
import android.net.Uri;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;

/** Lecture des pochettes par clé (« loc:… », « jf:… », « px:… »), pour la bibliothèque et pour la voiture. */
final class Covers {
    private Covers() {}

    static String key(Track t) {
        if (t.kind == Track.JELLYFIN) return "jf:" + (t.albumRef != null ? t.albumRef : t.ref);
        if (t.kind == Track.PLEX) return t.albumRef != null ? "px:" + t.albumRef : null;
        return "loc:" + t.ref;
    }

    /** Pochette enregistrée avec les téléchargements (sans réseau, même serveur déconnecté), ou null. */
    static File downloaded(Context c, String key) {
        return key.startsWith("jf:") ? Downloads.albumCover(c, Track.JELLYFIN, key.substring(3))
                : key.startsWith("px:") ? Downloads.albumCover(c, Track.PLEX, key.substring(3)) : null;
    }

    /** Image d'origine ; null si le fichier n'en a pas. Hors du fil principal. */
    static byte[] bytes(Context c, String key, int size) throws IOException {
        File off = downloaded(c, key);
        if (off != null) return Files.readAllBytes(off.toPath());
        if (key.startsWith("jf:")) return Jellyfin.fetch(c, Jellyfin.imageUrl(c, key.substring(3), size));
        if (key.startsWith("px:")) return Plex.fetch(c, Plex.imageUrl(c, key.substring(3), size));
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try { r.setDataSource(c, Uri.parse(key.substring(4))); return r.getEmbeddedPicture(); }
        finally { try { r.release(); } catch (Exception ignored) {} }
    }

    /** Décodée réduite, au moins à size si l'image est plus grande. */
    static Bitmap decode(byte[] data, int size) {
        if (data == null) return null;
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(data, 0, data.length, o);
        int s = 1;
        while (Math.max(o.outWidth, o.outHeight) / (s * 2) >= size) s *= 2;
        o = new BitmapFactory.Options();
        o.inSampleSize = s;
        return BitmapFactory.decodeByteArray(data, 0, data.length, o);
    }

    /** Réponse d'un serveur (« 404 »…) : l'image n'existe vraiment pas ; sinon réseau coupé, on réessaiera. */
    static boolean absent(IOException e) { return e.getMessage() != null && e.getMessage().matches("\\d{3}"); }
}
