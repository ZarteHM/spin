package com.spin.player;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Client Jellyfin minimal : connexion par nom d'utilisateur et mot de passe, puis albums,
 * artistes et morceaux de la bibliothèque musicale. Le mot de passe n'est jamais gardé :
 * seul le jeton de session renvoyé par le serveur est enregistré.
 */
final class Jellyfin {
    private Jellyfin() {}

    /** Élément de la bibliothèque : album, artiste ou morceau. */
    static final class Item {
        String id, name, sub;
        /** Plex : chemin de l'image. */
        String thumb;
        boolean hasImage;
        Track track; // non nul pour un morceau
    }

    static SharedPreferences sp(Context c) { return c.getSharedPreferences("spin", Context.MODE_PRIVATE); }

    static boolean connected(Context c) { return sp(c).getString("jfToken", null) != null; }
    static String server(Context c) { return sp(c).getString("jfUrl", ""); }
    static String serverName(Context c) { return sp(c).getString("jfName", "Jellyfin"); }
    static String userName(Context c) { return sp(c).getString("jfUser", ""); }

    private static String deviceId(Context c) {
        String id = sp(c).getString("jfDevice", null);
        if (id == null) { id = UUID.randomUUID().toString(); sp(c).edit().putString("jfDevice", id).apply(); }
        return id;
    }

    private static String auth(Context c, String token) {
        String a = "MediaBrowser Client=\"Spin\", Device=\"Android\", DeviceId=\"" + deviceId(c) + "\", Version=\"1.0\"";
        return token == null ? a : a + ", Token=\"" + token + "\"";
    }

    static String normalize(String url) {
        url = url.trim();
        if (!url.startsWith("http://") && !url.startsWith("https://")) url = "http://" + url;
        while (url.endsWith("/")) url = url.substring(0, url.length() - 1);
        return url;
    }

    /** Se connecte et enregistre la session. Lève une IOException lisible en cas d'échec. */
    static void login(Context c, String url, String user, String pass) throws IOException {
        String u = url.trim();
        if (u.startsWith("http://") || u.startsWith("https://")) { login1(c, normalize(u), user, pass); return; }
        // sans préfixe : https d'abord, puis http (serveur local)
        try { login1(c, normalize("https://" + u), user, pass); }
        catch (IOException e) {
            if (e.getMessage() != null && e.getMessage().contains("mot de passe")) throw e;
            login1(c, normalize("http://" + u), user, pass);
        }
    }

    private static void login1(Context c, String base, String user, String pass) throws IOException {
        JSONObject body = new JSONObject();
        try { body.put("Username", user).put("Pw", pass); } catch (JSONException ignored) {}
        HttpURLConnection h = open(base + "/Users/AuthenticateByName", auth(c, null));
        h.setRequestMethod("POST");
        h.setDoOutput(true);
        h.setRequestProperty("Content-Type", "application/json");
        try (OutputStream o = h.getOutputStream()) { o.write(body.toString().getBytes(StandardCharsets.UTF_8)); }
        int code = h.getResponseCode();
        if (code == 401) throw new IOException("nom d'utilisateur ou mot de passe incorrect");
        if (code != 200) throw new IOException("le serveur a répondu " + code);
        try {
            JSONObject r = new JSONObject(read(h));
            String token = r.getString("AccessToken");
            String uid = r.getJSONObject("User").getString("Id");
            String name = "Jellyfin";
            try {
                JSONObject info = new JSONObject(read(open(base + "/System/Info/Public", null)));
                name = info.optString("ServerName", name);
            } catch (Exception ignored) {}
            sp(c).edit().putString("jfUrl", base).putString("jfToken", token).putString("jfUid", uid)
                    .putString("jfUser", user).putString("jfName", name).apply();
            Library.changed();
        } catch (JSONException e) {
            throw new IOException("réponse du serveur illisible");
        }
    }

    static void logout(Context c) {
        sp(c).edit().remove("jfToken").remove("jfUid").apply();
        Library.changed();
    }

    private static JSONObject get(Context c, String path) throws IOException {
        String token = sp(c).getString("jfToken", null);
        if (token == null) throw new IOException("pas connecté");
        HttpURLConnection h = open(server(c) + path, auth(c, token));
        int code = h.getResponseCode();
        if (code == 401) { logout(c); throw new IOException("session expirée, reconnectez-vous"); }
        if (code != 200) throw new IOException("le serveur a répondu " + code);
        try { return new JSONObject(read(h)); }
        catch (JSONException e) { throw new IOException("réponse du serveur illisible"); }
    }

    private static String uid(Context c) { return sp(c).getString("jfUid", ""); }

    /** Favori Jellyfin (cœur) : ajouté ou retiré. */
    static void setFavorite(Context c, String itemId, boolean on) throws IOException {
        String token = sp(c).getString("jfToken", null);
        if (token == null) return;
        HttpURLConnection h = open(server(c) + "/Users/" + uid(c) + "/FavoriteItems/" + itemId, auth(c, token));
        h.setRequestMethod(on ? "POST" : "DELETE");
        int code = h.getResponseCode();
        if (code >= 300) throw new IOException("le serveur a répondu " + code);
    }

    private static String enc(String s) {
        try { return URLEncoder.encode(s, "UTF-8"); } catch (Exception e) { return s; }
    }

    static List<Item> albums(Context c, String artistId) throws IOException {
        String q = "/Users/" + uid(c) + "/Items?IncludeItemTypes=MusicAlbum&Recursive=true&SortBy=SortName"
                + "&Fields=AlbumArtist,ChildCount" + (artistId != null ? "&ArtistIds=" + enc(artistId) : "");
        List<Item> out = new ArrayList<>();
        try {
            JSONArray a = get(c, q).getJSONArray("Items");
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Item it = new Item();
                it.id = o.getString("Id");
                it.name = o.optString("Name", "?");
                String artist = o.optString("AlbumArtist", "");
                int n = o.optInt("ChildCount", 0);
                it.sub = artist + (n > 0 ? (artist.isEmpty() ? "" : " · ") + Library.count(n) : "");
                it.hasImage = o.optJSONObject("ImageTags") != null && o.getJSONObject("ImageTags").has("Primary");
                out.add(it);
            }
        } catch (JSONException e) { throw new IOException("réponse du serveur illisible"); }
        return out;
    }

    static List<Item> artists(Context c) throws IOException {
        List<Item> out = new ArrayList<>();
        try {
            JSONArray a = get(c, "/Artists/AlbumArtists?UserId=" + uid(c) + "&SortBy=SortName").getJSONArray("Items");
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Item it = new Item();
                it.id = o.getString("Id");
                it.name = o.optString("Name", "?");
                it.sub = "";
                out.add(it);
            }
        } catch (JSONException e) { throw new IOException("réponse du serveur illisible"); }
        return out;
    }

    /** Morceaux d'un album (parentId) ou de toute la bibliothèque (parentId nul), triés. */
    static List<Track> tracks(Context c, String parentId) throws IOException {
        String q = "/Users/" + uid(c) + "/Items?IncludeItemTypes=Audio&Recursive=true"
                + (parentId != null ? "&ParentId=" + enc(parentId) + "&SortBy=ParentIndexNumber,IndexNumber,SortName"
                : "&SortBy=Album,ParentIndexNumber,IndexNumber");
        List<Track> out = new ArrayList<>();
        try {
            JSONArray a = get(c, q).getJSONArray("Items");
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Track t = new Track(Track.JELLYFIN, o.getString("Id"));
                t.title = o.optString("Name", "?");
                JSONArray ar = o.optJSONArray("Artists");
                t.artist = ar != null && ar.length() > 0 ? ar.optString(0) : o.optString("AlbumArtist", null);
                t.album = o.optString("Album", null);
                t.durationMs = o.optLong("RunTimeTicks", 0) / 10_000;
                t.number = o.optInt("IndexNumber", 0);
                t.albumRef = o.optString("AlbumId", null);
                out.add(t);
            }
        } catch (JSONException e) { throw new IOException("réponse du serveur illisible"); }
        return out;
    }

    interface Progress { void on(int n); }

    /** Toute la musique du serveur, par pages, avec les genres. Pour l'index de la bibliothèque. */
    static List<Track> allTracks(Context c, Progress prog) throws IOException {
        final int page = 1000;
        List<Track> out = new ArrayList<>();
        try {
            for (int start = 0; ; start += page) {
                JSONObject r = get(c, "/Users/" + uid(c) + "/Items?IncludeItemTypes=Audio&Recursive=true"
                        + "&SortBy=Album,ParentIndexNumber,IndexNumber&Fields=Genres,AlbumArtist,DateCreated&StartIndex=" + start + "&Limit=" + page);
                JSONArray a = r.getJSONArray("Items");
                for (int i = 0; i < a.length(); i++) {
                    JSONObject o = a.getJSONObject(i);
                    Track t = parse(o);
                    JSONArray g = o.optJSONArray("Genres");
                    if (g != null && g.length() > 0) {
                        StringBuilder b = new StringBuilder();
                        for (int k = 0; k < g.length(); k++) { if (b.length() > 0) b.append("; "); b.append(g.optString(k)); }
                        t.genre = b.toString();
                    }
                    out.add(t);
                }
                if (prog != null) prog.on(out.size());
                if (a.length() < page || out.size() >= r.optInt("TotalRecordCount", Integer.MAX_VALUE)) break;
            }
        } catch (JSONException e) { throw new IOException("réponse du serveur illisible"); }
        return out;
    }

    /** Listes de lecture du serveur : {id, nom, nombre, id de l'image ("" : aucune)}. */
    static List<String[]> playlists(Context c) throws IOException {
        List<String[]> out = new java.util.ArrayList<>();
        try {
            JSONArray it = get(c, "/Users/" + uid(c) + "/Items?IncludeItemTypes=Playlist&Recursive=true&SortBy=SortName&Fields=ChildCount")
                    .optJSONArray("Items");
            if (it != null) for (int i = 0; i < it.length(); i++) {
                JSONObject o = it.getJSONObject(i);
                if (!"Audio".equalsIgnoreCase(o.optString("MediaType", "Audio"))) continue;
                JSONObject tags = o.optJSONObject("ImageTags");
                String img = tags != null && tags.has("Primary") ? o.getString("Id") : "";
                out.add(new String[]{o.getString("Id"), o.optString("Name", "?"), String.valueOf(o.optInt("ChildCount", -1)), img});
            }
        } catch (JSONException e) { throw new IOException(e.getMessage()); }
        return out;
    }

    static List<Track> playlistItems(Context c, String id) throws IOException {
        List<Track> out = new java.util.ArrayList<>();
        try {
            JSONArray it = get(c, "/Playlists/" + id + "/Items?UserId=" + uid(c) + "&Fields=Genres,AlbumArtist,DateCreated").optJSONArray("Items");
            if (it != null) for (int i = 0; i < it.length(); i++) {
                JSONObject o = it.getJSONObject(i);
                if ("Audio".equals(o.optString("Type"))) out.add(parse(o));
            }
        } catch (JSONException e) { throw new IOException(e.getMessage()); }
        return out;
    }

    private static Track parse(JSONObject o) throws JSONException {
        Track t = new Track(Track.JELLYFIN, o.getString("Id"));
        t.title = o.optString("Name", "?");
        JSONArray ar = o.optJSONArray("Artists");
        t.artist = ar != null && ar.length() > 0 ? ar.optString(0) : o.optString("AlbumArtist", null);
        t.album = o.optString("Album", null);
        t.durationMs = o.optLong("RunTimeTicks", 0) / 10_000;
        t.number = o.optInt("IndexNumber", 0);
        t.albumRef = o.optString("AlbumId", null);
        String dc = o.optString("DateCreated", "");
        if (dc.length() >= 19) {
            try {
                java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.ROOT);
                f.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
                t.added = f.parse(dc.substring(0, 19)).getTime();
            } catch (Exception ignored) {}
        }
        return t;
    }

    /** Paroles d'un morceau (texte LRC ou simple), null si le serveur n'en a pas ; exception s'il ne répond pas. */
    static String lyrics(Context c, String itemId) throws IOException, JSONException {
        String token = sp(c).getString("jfToken", null);
        if (token == null) throw new IOException("pas connecté");
        HttpURLConnection h = open(server(c) + "/Audio/" + enc(itemId) + "/Lyrics", auth(c, token));
        h.setInstanceFollowRedirects(false);   // le jeton ne va qu'au serveur choisi
        try {
            int code = h.getResponseCode();
            // 404 : pas de paroles, ou serveur trop ancien pour cette route
            if (code == 404 || code == 400 || code == 405 || code == 501) return null;
            if (code != 200) throw new IOException("le serveur a répondu " + code);
            return lyricsText(new JSONObject(LrcLib.body(h.getInputStream(), 4 * Lyrics.MAX_BYTES, 20_000)));
        } finally { h.disconnect(); }
    }

    /** Lignes {Text, Start} ; Start en ticks de 100 ns, absent pour un texte simple. */
    static String lyricsText(JSONObject o) {
        JSONArray a = o.optJSONArray(o.has("Lyrics") ? "Lyrics" : "lyrics");
        if (a == null) return null;
        StringBuilder timed = new StringBuilder(), plain = new StringBuilder();
        for (int i = 0; i < a.length(); i++) {
            JSONObject l = a.optJSONObject(i);
            if (l == null) continue;
            String kt = l.has("Text") ? "Text" : "text", ks = l.has("Start") ? "Start" : "start";
            String s = l.isNull(kt) ? "" : l.optString(kt, "");
            plain.append(s).append('\n');
            if (!l.isNull(ks)) Lyrics.stamp(timed, l.optLong(ks) / 10_000, s);
        }
        return Lyrics.parse(timed.toString()) != null ? timed.toString() : plain.toString().trim().isEmpty() ? null : plain.toString();
    }

    static String streamUrl(Context c, Track t) {
        return server(c) + "/Audio/" + t.ref + "/stream?static=true&ApiKey=" + sp(c).getString("jfToken", "");
    }

    static Map<String, String> headers(Context c) {
        Map<String, String> h = new HashMap<>();
        h.put("Authorization", auth(c, sp(c).getString("jfToken", null)));
        return h;
    }

    static String imageUrl(Context c, String itemId, int size) {
        return server(c) + "/Items/" + itemId + "/Images/Primary?maxWidth=" + size + "&maxHeight=" + size;
    }

    static byte[] fetch(Context c, String url) throws IOException {
        HttpURLConnection h = open(url, auth(c, sp(c).getString("jfToken", null)));
        if (h.getResponseCode() != 200) throw new IOException("" + h.getResponseCode());
        try (InputStream in = h.getInputStream()) {
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
            return b.toByteArray();
        } finally { h.disconnect(); }
    }

    private static HttpURLConnection open(String url, String auth) throws IOException {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setConnectTimeout(10_000);
        h.setReadTimeout(20_000);
        if (auth != null) h.setRequestProperty("Authorization", auth);
        h.setRequestProperty("Accept", "application/json");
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
}
