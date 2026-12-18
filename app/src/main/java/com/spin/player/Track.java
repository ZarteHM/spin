package com.spin.player;

import org.json.JSONException;
import org.json.JSONObject;

/** Un morceau : fichier du téléphone (content://) ou morceau d'un serveur Jellyfin ou Plex. */
final class Track {
    static final int LOCAL = 0, JELLYFIN = 1, PLEX = 2;

    final int kind;
    /** LOCAL : URI du document. JELLYFIN : identifiant de l'élément. */
    final String ref;
    String title, artist, album;
    long durationMs;
    int number;
    /** JELLYFIN : identifiant de l'album (pour la pochette). PLEX : chemin de la pochette. LOCAL : dossier parent lisible. */
    String albumRef;
    /** PLEX : chemin du fichier sur le serveur (/library/parts/…). */
    String path;

    Track(int kind, String ref) { this.kind = kind; this.ref = ref; }

    String subtitle() {
        StringBuilder b = new StringBuilder();
        if (artist != null && !artist.isEmpty()) b.append(artist);
        if (album != null && !album.isEmpty()) { if (b.length() > 0) b.append(" · "); b.append(album); }
        return b.toString();
    }

    String key() { return kind + ":" + ref; }

    JSONObject toJson() {
        try {
            return new JSONObject().put("k", kind).put("r", ref).put("t", title).put("a", artist)
                    .put("al", album).put("d", durationMs).put("n", number).put("ar", albumRef).put("p", path);
        } catch (JSONException e) {
            return new JSONObject();
        }
    }

    static Track fromJson(JSONObject o) {
        Track t = new Track(o.optInt("k"), o.optString("r"));
        t.title = o.optString("t", null);
        t.artist = o.optString("a", null);
        t.album = o.optString("al", null);
        t.durationMs = o.optLong("d");
        t.number = o.optInt("n");
        t.albumRef = o.optString("ar", null);
        t.path = o.optString("p", null);
        return t;
    }

    static String clock(long ms) {
        long s = Math.max(0, ms / 1000);
        return s >= 3600 ? String.format(java.util.Locale.ROOT, "%d:%02d:%02d", s / 3600, (s / 60) % 60, s % 60)
                : String.format(java.util.Locale.ROOT, "%d:%02d", s / 60, s % 60);
    }
}
