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
    }

    // ---------- serveurs ----------
    static final class Server {
        String name, id, token;
        final List<String[]> conns = new ArrayList<>(); // {uri, "local"|"remote"|"relay"}
    }

    static List<Server> servers(Context c) throws IOException {
        HttpURLConnection h = open(c, "https://plex.tv/api/v2/resources?includeHttps=1&includeRelay=1",
                sp(c).getString("pxUserToken", null), 10_000);
        int code = h.getResponseCode();
        if (code == 401) { logout(c); throw new IOException("session Plex expirée, reconnectez-vous"); }
        if (code != 200) throw new IOException("plex.tv a répondu " + code);
        List<Server> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(read(h));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                if (!o.optString("provides", "").contains("server")) continue;
                Server s = new Server();
                s.name = o.optString("name", "Plex");
                s.id = o.optString("clientIdentifier", "");
                s.token = o.optString("accessToken", sp(c).getString("pxUserToken", ""));
                JSONArray cs = o.optJSONArray("connections");
                List<String[]> local = new ArrayList<>(), remote = new ArrayList<>(), relay = new ArrayList<>();
                if (cs != null) for (int k = 0; k < cs.length(); k++) {
                    JSONObject cn = cs.getJSONObject(k);
                    String uri = cn.optString("uri", "");
                    if (uri.isEmpty()) continue;
                    if (cn.optBoolean("relay")) relay.add(new String[]{uri, "relay"});
                    else if (cn.optBoolean("local")) local.add(new String[]{uri, "local"});
                    else remote.add(new String[]{uri, "remote"});
                }
                s.conns.addAll(local);
                s.conns.addAll(remote);
                s.conns.addAll(relay);
                out.add(s);
            }
        } catch (JSONException e) { throw new IOException("réponse de plex.tv illisible"); }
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
                    return;
                }
            } catch (IOException ignored) {}
        }
        throw new IOException("« " + s.name + " » ne répond pas (serveur éteint ou injoignable)");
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
    private static JSONObject get(Context c, String path) throws IOException {
        for (int attempt = 0; attempt < 2; attempt++) {
            try {
                HttpURLConnection h = open(c, server(c) + path, token(c), 8000);
                int code = h.getResponseCode();
                if (code == 401) throw new IOException("accès refusé par le serveur, reconnectez-vous");
                if (code != 200) throw new IOException("le serveur a répondu " + code);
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
            md.addAll(metadata(get(c, "/library/sections/" + k + "/all?type=10&sort=artist,album,index")));
        List<Track> out = new ArrayList<>();
        for (JSONObject o : md) {
            String part = null;
            JSONArray media = o.optJSONArray("Media");
            if (media != null && media.length() > 0) {
                JSONArray parts = media.optJSONObject(0) != null ? media.optJSONObject(0).optJSONArray("Part") : null;
                if (parts != null && parts.length() > 0 && parts.optJSONObject(0) != null)
                    part = parts.optJSONObject(0).optString("key", null);
            }
            if (part == null) continue;
            Track t = new Track(Track.PLEX, o.optString("ratingKey"));
            t.title = o.optString("title", "?");
            String oa = o.optString("originalTitle", "");
            t.artist = !oa.isEmpty() ? oa : o.optString("grandparentTitle", null);
            t.album = o.optString("parentTitle", null);
            t.durationMs = o.optLong("duration", 0);
            t.number = o.optInt("index", 0);
            t.path = part;
            String th = o.optString("parentThumb", "");
            t.albumRef = !th.isEmpty() ? th : o.optString("thumb", null);
            out.add(t);
        }
        return out;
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
