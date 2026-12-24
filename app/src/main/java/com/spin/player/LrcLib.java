package com.spin.player;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/**
 * LRCLIB (lrclib.net), service de paroles gratuit et sans compte. N'est appelé qu'après l'accord de l'utilisateur
 * (LyricsFinder) et n'envoie que le titre, l'artiste, l'album et la durée.
 */
final class LrcLib {
    private LrcLib() {}

    static final String BASE = "https://lrclib.net";
    static final int FOUND = 0, NONE = 1, LIMITED = 2, FAILED = 3;

    static final class Reply {
        final int code;
        /** Paroles (LRC de préférence, sinon texte simple), ou null. */
        String text;
        boolean instrumental;
        /** LIMITED : attente demandée. */
        long waitMs;
        Reply(int code) { this.code = code; }
    }

    static Reply get(String base, String version, String title, String artist, String album, int seconds) {
        HttpURLConnection h = null;
        try {
            StringBuilder q = new StringBuilder(base).append("/api/get?track_name=").append(enc(title)).append("&artist_name=").append(enc(artist));
            if (album != null && !album.trim().isEmpty()) q.append("&album_name=").append(enc(album));
            if (seconds >= 1 && seconds <= 3600) q.append("&duration=").append(seconds);
            h = (HttpURLConnection) new URL(q.toString()).openConnection();
            h.setConnectTimeout(8000);
            h.setReadTimeout(8000);
            h.setInstanceFollowRedirects(false);   // rien n'est envoyé à une autre adresse
            h.setRequestProperty("User-Agent", "Spin/" + version);
            h.setRequestProperty("Accept", "application/json");
            int code = h.getResponseCode();
            if (code == 404 || code == 400) return new Reply(NONE);
            if (code == 429 || code == 503) {
                Reply r = new Reply(LIMITED);
                r.waitMs = retryAfter(h.getHeaderField("Retry-After"), System.currentTimeMillis());
                return r;
            }
            if (code != 200) return new Reply(FAILED);
            JSONObject o = new JSONObject(body(h.getInputStream(), 2 * Lyrics.MAX_BYTES, 15_000));
            Reply r = new Reply(FOUND);
            r.text = string(o, "syncedLyrics");
            if (r.text == null || Lyrics.parse(r.text) == null) r.text = string(o, "plainLyrics");
            r.instrumental = o.optBoolean("instrumental") && r.text == null;
            return r.text == null && !r.instrumental ? new Reply(NONE) : r;
        } catch (Exception e) {   // réseau, réponse illisible
            return new Reply(FAILED);
        } finally { if (h != null) h.disconnect(); }
    }

    private static String string(JSONObject o, String k) {
        if (o.isNull(k)) return null;
        String s = o.optString(k, "");
        return s.trim().isEmpty() ? null : s;
    }

    private static String enc(String s) throws IOException { return URLEncoder.encode(s.trim(), "UTF-8"); }

    /** Secondes ou date HTTP ; 60 s s'il manque ou ne se lit pas, un jour au plus. */
    static long retryAfter(String v, long now) {
        long ms = 60_000;
        if (v != null) {
            v = v.trim();
            if (v.matches("\\d{1,9}")) ms = Long.parseLong(v) * 1000;
            else try {
                java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss zzz", java.util.Locale.US);
                java.util.Date d = f.parse(v);
                if (d != null) ms = d.getTime() - now;
            } catch (java.text.ParseException ignored) {}
        }
        return Math.max(1000, Math.min(ms, 24 * 3600_000L));
    }

    /** Corps d'une réponse, en taille et en durée bornées. */
    static String body(InputStream in, int max, long ms) throws IOException {
        long until = System.nanoTime() + ms * 1_000_000;
        try (InputStream i = in) {
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            int n;
            while ((n = i.read(buf)) > 0) {
                b.write(buf, 0, n);
                if (b.size() > max) throw new IOException("réponse trop longue");
                if (System.nanoTime() > until) throw new IOException("réponse trop lente");
            }
            return new String(b.toByteArray(), StandardCharsets.UTF_8);
        }
    }
}
