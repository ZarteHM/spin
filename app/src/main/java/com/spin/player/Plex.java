package com.spin.player;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Client Plex. Connexion par code PIN sur plex.tv : l'utilisateur se connecte dans son
 * navigateur, Spin ne voit jamais son mot de passe et ne garde que le jeton. Ensuite :
 * choix du serveur, puis albums, artistes et morceaux de ses bibliothèques musicales.
 */
final class Plex {
    private Plex() {}

    static SharedPreferences sp(Context c) { return c.getSharedPreferences("spin", Context.MODE_PRIVATE); }

    static boolean signedIn(Context c) { return sp(c).getString("pxUserToken", null) != null; }
    static boolean connected(Context c) { return signedIn(c) && sp(c).getString("pxUrl", null) != null; }
    static String serverName(Context c) { return sp(c).getString("pxName", "Plex"); }
    static String server(Context c) { return sp(c).getString("pxUrl", ""); }
    private static String token(Context c) { return sp(c).getString("pxToken", ""); }

    static String clientId(Context c) {
        String id = sp(c).getString("pxClient", null);
        if (id == null) { id = UUID.randomUUID().toString(); sp(c).edit().putString("pxClient", id).apply(); }
        return id;
    }

    private static HttpURLConnection open(Context c, String url, String tok, int timeoutMs) throws IOException {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setConnectTimeout(timeoutMs);
        h.setReadTimeout(Math.max(timeoutMs, 20_000));
        h.setRequestProperty("Accept", "application/json");
        h.setRequestProperty("X-Plex-Product", "Spin");
        h.setRequestProperty("X-Plex-Version", "1.1");
        h.setRequestProperty("X-Plex-Platform", "Android");
        h.setRequestProperty("X-Plex-Device-Name", "Spin (" + android.os.Build.MODEL + ")");
        h.setRequestProperty("X-Plex-Client-Identifier", clientId(c));
        if (tok != null) h.setRequestProperty("X-Plex-Token", tok);
        return h;
    }

    private static String read(HttpURLConnection h) throws IOException {
        try (InputStream in = h.getInputStream()) {
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
            return b.toString("UTF-8");
        } finally { h.disconnect(); }
    }

    // ---------- connexion par PIN ----------
    static final class Pin { long id; String code; }

    static Pin newPin(Context c) throws IOException {
        HttpURLConnection h = open(c, "https://plex.tv/api/v2/pins?strong=true", null, 10_000);
        h.setRequestMethod("POST");
        int code = h.getResponseCode();
        if (code != 200 && code != 201) throw new IOException("plex.tv a répondu " + code);
        try {
            JSONObject o = new JSONObject(read(h));
            Pin p = new Pin();
            p.id = o.getLong("id");
            p.code = o.getString("code");
            return p;
        } catch (JSONException e) { throw new IOException("réponse de plex.tv illisible"); }
    }

    /** Page de connexion à ouvrir dans le navigateur. */
    static String authUrl(Context c, Pin p) {
        return "https://app.plex.tv/auth#?clientID=" + Uri.encode(clientId(c)) + "&code=" + Uri.encode(p.code)
                + "&context%5Bdevice%5D%5Bproduct%5D=Spin";
    }

    /** Jeton si l'utilisateur a validé la connexion, null s'il ne l'a pas encore fait. */
    static String checkPin(Context c, Pin p) throws IOException {
        HttpURLConnection h = open(c, "https://plex.tv/api/v2/pins/" + p.id, null, 10_000);
        int code = h.getResponseCode();
        if (code == 404) throw new IOException("code expiré, recommencez");
        if (code != 200) throw new IOException("plex.tv a répondu " + code);
        try {
            String t = new JSONObject(read(h)).optString("authToken", "");
            if (t.isEmpty() || "null".equals(t)) return null;
            sp(c).edit().putString("pxUserToken", t).apply();
            return t;
        } catch (JSONException e) { throw new IOException("réponse de plex.tv illisible"); }
    }

    static void logout(Context c) {
        sp(c).edit().remove("pxUserToken").remove("pxToken").remove("pxUrl").remove("pxName").remove("pxId").apply();
        Library.changed();
    }

    // ---------- serveurs ----------
    static final class Server {
        String name, id, token;
        final List<String[]> conns = new ArrayList<>(); // {uri, "local"|"remote"|"relay"}

        void add(String uri, boolean local, boolean relay) {
            if (uri == null || uri.isEmpty()) return;
            for (String[] c : conns) if (c[0].equals(uri)) return;
            conns.add(new String[]{uri, relay ? "relay" : local ? "local" : "remote"});
        }

        /** Réseau local d'abord, puis internet, puis relais. */
        void sort() {
            List<String[]> l = new ArrayList<>(conns);
            conns.clear();
            for (String kind : new String[]{"local", "remote", "relay"})
                for (String[] c : l) if (c[1].equals(kind)) conns.add(c);
        }
    }

    /** Ce que plex.tv a répondu à la dernière recherche de serveurs (affiché si aucun n'est trouvé). */
    static volatile String lastInfo = "";

    static List<Server> servers(Context c) throws IOException {
        String userTok = sp(c).getString("pxUserToken", null);
        StringBuilder info = new StringBuilder();
        List<Server> out = new ArrayList<>();
        IOException first = null;
        try { out = serversJson(c, userTok, info); }
        catch (IOException e) { first = e; info.append("v2 : ").append(e.getMessage()).append(". "); }
        if (out.isEmpty()) {
            // repli sur l'ancienne liste XML, toujours servie par plex.tv
            try { out = serversXml(c, userTok, info); }
            catch (IOException e) {
                info.append("v1 : ").append(e.getMessage()).append(". ");
                if (first != null) { lastInfo = info.toString(); throw first; }
            }
        }
        lastInfo = info.toString().trim();
        return out;
    }

    private static List<Server> serversJson(Context c, String userTok, StringBuilder info) throws IOException {
        HttpURLConnection h = open(c, "https://plex.tv/api/v2/resources?includeHttps=1&includeRelay=1&includeIPv6=1", userTok, 10_000);
        int code = h.getResponseCode();
        if (code == 401) { logout(c); throw new IOException("session Plex expirée, reconnectez-vous"); }
        if (code != 200) throw new IOException("plex.tv a répondu " + code);
        List<Server> out = new ArrayList<>();
        String body = read(h);
        try {
            JSONArray a = new JSONArray(body);
            info.append("v2 : ").append(a.length()).append(" appareil(s)");
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                String prov = o.optString("provides", "");
                info.append(i == 0 ? " [" : ", ").append(o.optString("product", "?")).append(":").append(prov);
                if (i == a.length() - 1) info.append("]");
                if (!prov.contains("server")) continue;
                Server s = new Server();
                s.name = o.optString("name", "Plex");
                s.id = o.optString("clientIdentifier", "");
                String at = o.isNull("accessToken") ? "" : o.optString("accessToken", "");
                s.token = at.isEmpty() ? userTok : at;
                JSONArray cs = o.optJSONArray("connections");
                if (cs != null) for (int k = 0; k < cs.length(); k++) {
                    JSONObject cn = cs.getJSONObject(k);
                    s.add(cn.optString("uri", ""), cn.optBoolean("local"), cn.optBoolean("relay"));
                }
                s.sort();
                out.add(s);
            }
            info.append(". ");
        } catch (JSONException e) {
            throw new IOException("réponse illisible (" + body.substring(0, Math.min(60, body.length())) + ")");
        }
        return out;
    }

    private static List<Server> serversXml(Context c, String userTok, StringBuilder info) throws IOException {
        HttpURLConnection h = open(c, "https://plex.tv/api/resources?includeHttps=1&includeRelay=1", userTok, 10_000);
        h.setRequestProperty("Accept", "application/xml");
        int code = h.getResponseCode();
        if (code != 200) throw new IOException("plex.tv a répondu " + code);
        List<Server> out = new ArrayList<>();
        int devices = 0;
        try (InputStream in = h.getInputStream()) {
            org.xmlpull.v1.XmlPullParser x = android.util.Xml.newPullParser();
            x.setInput(in, "UTF-8");
            Server cur = null;
            for (int ev = x.getEventType(); ev != org.xmlpull.v1.XmlPullParser.END_DOCUMENT; ev = x.next()) {
                if (ev == org.xmlpull.v1.XmlPullParser.START_TAG) {
                    if ("Device".equals(x.getName())) {
                        devices++;
                        String prov = x.getAttributeValue(null, "provides");
                        if (prov != null && prov.contains("server")) {
                            cur = new Server();
                            cur.name = x.getAttributeValue(null, "name");
                            cur.id = x.getAttributeValue(null, "clientIdentifier");
                            String at = x.getAttributeValue(null, "accessToken");
                            cur.token = at == null || at.isEmpty() ? userTok : at;
                            if (cur.name == null) cur.name = "Plex";
                            if (cur.id == null) cur.id = "";
                        } else cur = null;
                    } else if ("Connection".equals(x.getName()) && cur != null) {
                        String uri = x.getAttributeValue(null, "uri");
                        cur.add(uri == null ? "" : uri, "1".equals(x.getAttributeValue(null, "local")),
                                "1".equals(x.getAttributeValue(null, "relay")));
                    }
                } else if (ev == org.xmlpull.v1.XmlPullParser.END_TAG && "Device".equals(x.getName()) && cur != null) {
                    cur.sort();
                    out.add(cur);
                    cur = null;
                }
            }
        } catch (org.xmlpull.v1.XmlPullParserException e) {
            throw new IOException("liste XML illisible");
        } finally { h.disconnect(); }
        info.append("v1 : ").append(devices).append(" appareil(s), ").append(out.size()).append(" serveur(s). ");
        return out;
    }

    /** Essaie les adresses du serveur (réseau local, puis internet, puis relais) et retient la première qui répond. */
    static void choose(Context c, Server s) throws IOException {
        for (String[] cn : s.conns) {
            try {
                HttpURLConnection h = open(c, cn[0] + "/identity", s.token, cn[1].equals("relay") ? 8000 : 3500);
                int code = h.getResponseCode();
                h.disconnect();
                if (code == 200) {
                    sp(c).edit().putString("pxUrl", cn[0]).putString("pxToken", s.token)
                            .putString("pxName", s.name).putString("pxId", s.id).apply();
                    Library.changed();
                    return;
                }
            } catch (IOException ignored) {}
        }
        throw new IOException("« " + s.name + " » ne répond pas (serveur éteint ou injoignable)");
    }

    /** Le compte Plex que le jeton représente : « nom (e-mail) », pour vérifier que c'est le bon. */
    static String account(Context c) throws IOException {
        HttpURLConnection h = open(c, "https://plex.tv/api/v2/user", sp(c).getString("pxUserToken", null), 10_000);
        int code = h.getResponseCode();
        if (code != 200) throw new IOException("plex.tv a répondu " + code);
        try {
            JSONObject o = new JSONObject(read(h));
            String name = o.optString("username", "");
            if (name.isEmpty()) name = o.optString("title", "?");
            String mail = o.optString("email", "");
            boolean home = o.optBoolean("home", false), admin = o.optBoolean("homeAdmin", false);
            return name + (mail.isEmpty() ? "" : " (" + mail + ")") + (home && !admin ? " · membre d'un Plex Home" : "");
        } catch (JSONException e) { throw new IOException("réponse de plex.tv illisible"); }
    }

    /** Serveur donné à la main (adresse locale ou distante), avec le jeton du compte. */
    static void manual(Context c, String url) throws IOException {
        String u = url.trim();
        if (!u.startsWith("http://") && !u.startsWith("https://")) u = "http://" + u;
        while (u.endsWith("/")) u = u.substring(0, u.length() - 1);
        if (!u.matches("https?://[^/]+:\\d+.*") && !u.matches("https?://[^/]*plex\\.direct.*")) u = u + ":32400";
        String tok = sp(c).getString("pxUserToken", "");
        HttpURLConnection h;
        int code;
        try {
            h = open(c, u + "/", tok, 5000);
            code = h.getResponseCode();
        } catch (IOException e) {
            throw new IOException("aucune réponse de " + u + " (" + e.getClass().getSimpleName() + ")");
        }
        if (code == 401) throw new IOException("le serveur refuse ce compte Plex : connectez Spin avec le compte propriétaire du serveur");
        if (code != 200) throw new IOException("le serveur a répondu " + code);
        String name = "Plex";
        try { name = new JSONObject(read(h)).getJSONObject("MediaContainer").optString("friendlyName", name); }
        catch (Exception ignored) {}
        sp(c).edit().putString("pxUrl", u).putString("pxToken", tok).putString("pxName", name).remove("pxId").apply();
    }

    /** Le serveur ne répond plus à l'adresse retenue (changement de réseau) : on en cherche une autre. */
    static boolean reconnect(Context c) {
        String id = sp(c).getString("pxId", null);
        if (id == null) return false;
        try {
            for (Server s : servers(c)) if (s.id.equals(id)) { choose(c, s); return true; }
        } catch (IOException ignored) {}
        return false;
    }

    // ---------- bibliothèque ----------
    /** Note Plex : 5 étoiles pour un « j'aime », aucune note sinon. */
    static void setLiked(Context c, String ratingKey, boolean on) throws IOException {
        HttpURLConnection h = open(c, server(c) + "/:/rate?key=" + ratingKey + "&identifier=com.plexapp.plugins.library&rating="
                + (on ? 10 : -1), token(c), 8000);
        h.setRequestMethod("PUT");
        int code = h.getResponseCode();
        if (code >= 300) throw new IOException("le serveur a répondu " + code);
    }

    private static JSONObject get(Context c, String path) throws IOException {
        for (int attempt = 0; attempt < 2; attempt++) {
            try {
                HttpURLConnection h = open(c, server(c) + path, token(c), 8000);
                int code = h.getResponseCode();
                if (code == 401) throw new IOException("accès refusé par le serveur, reconnectez-vous");
                if (code != 200) {
                    String where = path.length() > 60 ? path.substring(0, 60) + "…" : path;
                    throw new IOException("le serveur a répondu " + code + " (" + where + ")");
                }
                return new JSONObject(read(h)).getJSONObject("MediaContainer");
            } catch (JSONException e) {
                throw new IOException("réponse du serveur illisible");
            } catch (java.net.SocketTimeoutException | java.net.ConnectException | java.net.UnknownHostException e) {
                if (attempt == 0 && reconnect(c)) continue;
                throw new IOException("le serveur ne répond pas");
            }
        }
        throw new IOException("le serveur ne répond pas");
    }

    private static List<String> musicSections(Context c) throws IOException {
        List<String> keys = new ArrayList<>();
        JSONArray d = get(c, "/library/sections").optJSONArray("Directory");
        if (d != null) for (int i = 0; i < d.length(); i++) {
            JSONObject o = d.optJSONObject(i);
            if (o != null && "artist".equals(o.optString("type"))) keys.add(o.optString("key"));
        }
        return keys;
    }

    private static List<JSONObject> metadata(JSONObject mc) {
        List<JSONObject> l = new ArrayList<>();
        JSONArray a = mc.optJSONArray("Metadata");
        if (a != null) for (int i = 0; i < a.length(); i++) if (a.optJSONObject(i) != null) l.add(a.optJSONObject(i));
        return l;
    }

    /** Albums de toutes les bibliothèques musicales, ou d'un artiste. */
    static List<Jellyfin.Item> albums(Context c, String artistKey) throws IOException {
        List<JSONObject> md = new ArrayList<>();
        if (artistKey != null) md.addAll(metadata(get(c, "/library/metadata/" + artistKey + "/children")));
        else for (String k : musicSections(c)) md.addAll(metadata(get(c, "/library/sections/" + k + "/all?type=9&sort=titleSort")));
        List<Jellyfin.Item> out = new ArrayList<>();
        for (JSONObject o : md) {
            Jellyfin.Item it = new Jellyfin.Item();
            it.id = o.optString("ratingKey");
            it.name = o.optString("title", "?");
            String artist = o.optString("parentTitle", "");
            int n = o.optInt("leafCount", 0);
            it.sub = artist + (n > 0 ? (artist.isEmpty() ? "" : " · ") + Library.count(n) : "");
            it.thumb = o.optString("thumb", null);
            out.add(it);
        }
        return out;
    }

    static List<Jellyfin.Item> artists(Context c) throws IOException {
        List<Jellyfin.Item> out = new ArrayList<>();
        for (String k : musicSections(c))
            for (JSONObject o : metadata(get(c, "/library/sections/" + k + "/all?type=8&sort=titleSort"))) {
                Jellyfin.Item it = new Jellyfin.Item();
                it.id = o.optString("ratingKey");
                it.name = o.optString("title", "?");
                it.sub = "";
                it.thumb = o.optString("thumb", null);
                out.add(it);
            }
        return out;
    }

    /** Morceaux d'un album (albumKey), ou de toutes les bibliothèques (null). */
    static List<Track> tracks(Context c, String albumKey) throws IOException {
        List<JSONObject> md = new ArrayList<>();
        if (albumKey != null) md.addAll(metadata(get(c, "/library/metadata/" + albumKey + "/children")));
        else for (String k : musicSections(c))
            md.addAll(metadata(get(c, "/library/sections/" + k + "/all?type=10")));
        List<Track> out = new ArrayList<>();
        for (JSONObject o : md) {
            Track t = parseTrack(o);
            if (t != null) out.add(t);
        }
        return out;
    }

    interface Progress { void on(int n); }

    /** Toute la musique du serveur, par pages, avec les genres des albums. Pour l'index de la bibliothèque. */
    static List<Track> allTracks(Context c, Progress prog) throws IOException {
        try {
            return allTracks(c, prog, 500);
        } catch (IOException e) {
            // certains serveurs (petite machine, NAS) échouent sur les grosses pages : on réessaie plus petit
            if (e.getMessage() == null || !e.getMessage().contains("répondu 5")) throw e;
            return allTracks(c, prog, 100);
        }
    }

    private static List<Track> allTracks(Context c, Progress prog, int page) throws IOException {
        List<Track> out = new ArrayList<>();
        for (String k : musicSections(c)) {
            java.util.Map<String, String> genres = new java.util.HashMap<>();
            for (int start = 0; ; start += page) {
                List<JSONObject> md = metadata(get(c, "/library/sections/" + k + "/all?type=9&X-Plex-Container-Start=" + start + "&X-Plex-Container-Size=" + page));
                for (JSONObject o : md) {
                    JSONArray g = o.optJSONArray("Genre");
                    if (g == null || g.length() == 0) continue;
                    StringBuilder b = new StringBuilder();
                    for (int i = 0; i < g.length(); i++) {
                        JSONObject go = g.optJSONObject(i);
                        if (go == null) continue;
                        if (b.length() > 0) b.append("; ");
                        b.append(go.optString("tag"));
                    }
                    genres.put(o.optString("ratingKey"), b.toString());
                }
                if (md.size() < page) break;
            }
            for (int start = 0; ; start += page) {
                List<JSONObject> md = metadata(get(c, "/library/sections/" + k + "/all?type=10&X-Plex-Container-Start=" + start + "&X-Plex-Container-Size=" + page));
                for (JSONObject o : md) {
                    Track t = parseTrack(o);
                    if (t == null) continue;
                    t.genre = genres.get(o.optString("parentRatingKey"));
                    out.add(t);
                }
                if (prog != null) prog.on(out.size());
                if (md.size() < page) break;
            }
        }
        return out;
    }

    /** Listes de lecture audio du serveur : {ratingKey, titre, nombre, image (composite ou thumb, "" : aucune)}. */
    static List<String[]> playlists(Context c) throws IOException {
        List<String[]> out = new java.util.ArrayList<>();
        for (JSONObject o : metadata(get(c, "/playlists?playlistType=audio"))) {
            String img = o.optString("composite", "");
            if (img.isEmpty()) img = o.optString("thumb", "");
            out.add(new String[]{o.optString("ratingKey"), o.optString("title", "?"), String.valueOf(o.optInt("leafCount", -1)), img});
        }
        return out;
    }

    static List<Track> playlistItems(Context c, String id) throws IOException {
        List<Track> out = new java.util.ArrayList<>();
        for (JSONObject o : metadata(get(c, "/playlists/" + id + "/items"))) {
            Track t = parseTrack(o);
            if (t != null) out.add(t);
        }
        return out;
    }

    private static Track parseTrack(JSONObject o) {
        {
            String part = null;
            JSONArray media = o.optJSONArray("Media");
            if (media != null && media.length() > 0) {
                JSONArray parts = media.optJSONObject(0) != null ? media.optJSONObject(0).optJSONArray("Part") : null;
                if (parts != null && parts.length() > 0 && parts.optJSONObject(0) != null)
                    part = parts.optJSONObject(0).optString("key", null);
            }
            if (part == null) return null;
            Track t = new Track(Track.PLEX, o.optString("ratingKey"));
            if (media != null && media.optJSONObject(0) != null) t.kbps = media.optJSONObject(0).optInt("bitrate");
            t.added = o.optLong("addedAt") * 1000;
            t.title = o.optString("title", "?");
            String oa = o.optString("originalTitle", "");
            t.artist = !oa.isEmpty() ? oa : o.optString("grandparentTitle", null);
            t.album = o.optString("parentTitle", null);
            t.durationMs = o.optLong("duration", 0);
            t.number = o.optInt("index", 0);
            t.path = part;
            String th = o.optString("parentThumb", "");
            t.albumRef = !th.isEmpty() ? th : o.optString("thumb", null);
            if (t.albumRef == null || t.albumRef.isEmpty()) t.albumRef = "/library/metadata/" + o.optString("parentRatingKey");
            return t;
        }
    }

    /**
     * Paroles d'un morceau : flux de type 4 de sa fiche, puis le contenu de sa clé. Cette route n'est pas décrite par
     * Plex : au mieux. null si le serveur n'en a pas ; exception s'il ne répond pas.
     */
    static String lyrics(Context c, String ratingKey) throws IOException, JSONException {
        String key = lyricsKey(new JSONObject(small(c, "/library/metadata/" + Uri.encode(ratingKey))));
        if (key == null) return null;
        return lyricsText(small(c, key));
    }

    private static String small(Context c, String path) throws IOException {
        if (!connected(c)) throw new IOException("pas connecté");
        HttpURLConnection h = open(c, server(c) + path, token(c), 8000);
        h.setInstanceFollowRedirects(false);   // le jeton ne va qu'au serveur choisi
        try {
            int code = h.getResponseCode();
            if (code != 200) throw new IOException("le serveur a répondu " + code);
            return LrcLib.body(h.getInputStream(), 4 * Lyrics.MAX_BYTES, 20_000);
        } finally { h.disconnect(); }
    }

    /** Clé du flux de paroles, de préférence synchronisé ; seulement un chemin du serveur, jamais une autre adresse. */
    static String lyricsKey(JSONObject o) {
        JSONObject mc = o.optJSONObject("MediaContainer");
        String found = null;
        if (mc != null) for (JSONObject m : metadata(mc)) {
            JSONArray media = m.optJSONArray("Media");
            for (int i = 0; media != null && i < media.length(); i++) {
                JSONObject md = media.optJSONObject(i);
                JSONArray parts = md == null ? null : md.optJSONArray("Part");
                for (int j = 0; parts != null && j < parts.length(); j++) {
                    JSONObject part = parts.optJSONObject(j);
                    JSONArray st = part == null ? null : part.optJSONArray("Stream");
                    for (int k = 0; st != null && k < st.length(); k++) {
                        JSONObject s = st.optJSONObject(k);
                        if (s == null || s.optInt("streamType") != 4) continue;
                        String key = s.optString("key", "");
                        if (!key.startsWith("/") || key.startsWith("//")) continue;
                        if (s.optBoolean("timed") || "lrc".equalsIgnoreCase(s.optString("format"))) return key;
                        if (found == null) found = key;
                    }
                }
            }
        }
        return found;
    }

    /** Fichier .lrc ou .txt tel quel, ou lignes en JSON (Lyrics › Line › Span). */
    static String lyricsText(String body) {
        String b = body.trim();
        if (b.isEmpty() || b.startsWith("<")) return null;
        if (!b.startsWith("{")) return body;
        try {
            JSONObject mc = new JSONObject(b).optJSONObject("MediaContainer");
            JSONArray ly = mc == null ? null : mc.optJSONArray("Lyrics");
            JSONArray lines = ly == null || ly.optJSONObject(0) == null ? null : ly.optJSONObject(0).optJSONArray("Line");
            if (lines == null) return null;
            StringBuilder timed = new StringBuilder(), plain = new StringBuilder();
            for (int i = 0; i < lines.length(); i++) {
                JSONObject l = lines.optJSONObject(i);
                if (l == null) continue;
                StringBuilder s = new StringBuilder();
                JSONArray sp = l.optJSONArray("Span");
                for (int k = 0; sp != null && k < sp.length(); k++) if (sp.optJSONObject(k) != null) s.append(sp.optJSONObject(k).optString("text"));
                plain.append(s).append('\n');
                if (l.has("startOffset")) Lyrics.stamp(timed, l.optLong("startOffset"), s.toString());
            }
            return Lyrics.parse(timed.toString()) != null ? timed.toString() : plain.toString().trim().isEmpty() ? null : plain.toString();
        } catch (JSONException e) { return null; }
    }

    static String streamUrl(Context c, Track t) {
        return server(c) + t.path + (t.path.contains("?") ? "&" : "?") + "X-Plex-Token=" + Uri.encode(token(c));
    }

    static Map<String, String> headers(Context c) {
        Map<String, String> h = new HashMap<>();
        h.put("X-Plex-Token", token(c));
        h.put("X-Plex-Client-Identifier", clientId(c));
        h.put("X-Plex-Product", "Spin");
        return h;
    }

    /** Image redimensionnée par le serveur (pochette d'album, photo d'artiste). */
    static String imageUrl(Context c, String thumb, int size) {
        return server(c) + "/photo/:/transcode?width=" + size + "&height=" + size + "&minSize=1&upscale=1&url="
                + Uri.encode(thumb) + "&X-Plex-Token=" + Uri.encode(token(c));
    }

    static byte[] fetch(Context c, String url) throws IOException {
        HttpURLConnection h = open(c, url, token(c), 8000);
        h.setRequestProperty("Accept", "image/*");
        if (h.getResponseCode() != 200) throw new IOException("" + h.getResponseCode());
        try (InputStream in = h.getInputStream()) {
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
            return b.toByteArray();
        } finally { h.disconnect(); }
    }
}
