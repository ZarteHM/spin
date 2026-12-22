package com.spin.player;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.regex.Pattern;

/**
 * La logique de la voiture sans rien d'Android, vérifiable sur l'ordinateur :
 * tri, initiales et tranches, fenêtre de la file, recherche vocale, textes d'erreur.
 */
final class CarLogic {
    private CarLogic() {}

    /** Éléments au plus par page, et morceaux au plus dans la file envoyée. */
    static final int PAGE = 100;
    private static final int BEFORE = 20;

    // ---------- noms ----------
    private static final Pattern MARKS = Pattern.compile("\\p{M}+"), SIGNS = Pattern.compile("[^\\p{L}\\p{N}]+");

    /** Sans casse ni accents. */
    static String fold(String s) {
        if (s == null) return "";
        boolean ascii = true;
        for (int i = 0; ascii && i < s.length(); i++) ascii = s.charAt(i) < 128;
        if (ascii) return s.toLowerCase(Locale.ROOT).trim();
        s = MARKS.matcher(Normalizer.normalize(s, Normalizer.Form.NFD)).replaceAll("").toLowerCase(Locale.ROOT);
        return s.replace("œ", "oe").replace("æ", "ae").replace("ø", "o").replace("ß", "ss").replace("ł", "l").trim();
    }

    /** Pour comparer ce qui est dit à ce qui est écrit : sans ponctuation non plus. */
    static String plain(String s) {
        String f = fold(s), p = SIGNS.matcher(f).replaceAll(" ").trim();
        return p.isEmpty() ? f : p; // un nom fait seulement de signes reste tel quel
    }

    /** « A » … « Z », ou « # » pour le reste. */
    static String initial(String name) {
        String f = fold(name);
        char c = f.isEmpty() ? '#' : f.charAt(0);
        return c >= 'a' && c <= 'z' ? String.valueOf((char) (c - 32)) : "#";
    }

    /** Par nom ; ce qui ne commence pas par une lettre va à la fin, comme « # ». */
    static <T> List<T> sorted(List<T> l, Function<T, String> name) {
        List<Object[]> k = new ArrayList<>();
        for (T t : l) k.add(new Object[]{fold(name.apply(t)), "#".equals(initial(name.apply(t))), t});
        Collections.sort(k, Comparator.<Object[], Boolean>comparing(a -> (Boolean) a[1]).thenComparing(a -> (String) a[0]));
        List<T> out = new ArrayList<>();
        for (Object[] a : k) {
            @SuppressWarnings("unchecked") T t = (T) a[2];
            out.add(t);
        }
        return out;
    }

    // ---------- tranches ----------
    /** Une ligne à ouvrir : une initiale (path « S ») ou une tranche (path « S/2 »). */
    static final class Slice<T> {
        final String path, title; final List<T> items;
        Slice(String p, String t, List<T> l) { path = p; title = t; items = l; }
    }

    /** Contenu d'une page : des éléments, ou des lignes à ouvrir (l'autre liste est vide). */
    static final class Level<T> {
        final List<T> items = new ArrayList<>();
        final List<Slice<T>> slices = new ArrayList<>();
        /** Vrai si les lignes sont des tranches (« De X à Y »), faux si ce sont des initiales. */
        boolean ranges;
    }

    /** Page de l'adresse path (« » : l'onglet) dans une liste déjà triée. */
    static <T> Level<T> level(List<T> sorted, Function<T, String> name, String path) {
        Level<T> v = new Level<>();
        if (path.isEmpty()) {
            if (sorted.size() <= PAGE) { v.items.addAll(sorted); return v; }
            for (T t : sorted) {
                String i = initial(name.apply(t));
                Slice<T> last = v.slices.isEmpty() ? null : v.slices.get(v.slices.size() - 1);
                if (last == null || !last.path.equals(i)) v.slices.add(last = new Slice<>(i, i, new ArrayList<>()));
                last.items.add(t);
            }
            return v;
        }
        int slash = path.indexOf('/');
        String letter = slash < 0 ? path : path.substring(0, slash);
        List<T> of = new ArrayList<>();
        for (T t : sorted) if (initial(name.apply(t)).equals(letter)) of.add(t);
        if (slash < 0 && of.size() > PAGE) {
            v.ranges = true;
            for (int i = 0, n = 1; i < of.size(); i += PAGE, n++)
                v.slices.add(new Slice<>(letter + "/" + n, letter + " · " + n, of.subList(i, Math.min(of.size(), i + PAGE))));
            return v;
        }
        int from = 0;
        if (slash >= 0) {
            try { from = (Integer.parseInt(path.substring(slash + 1)) - 1) * PAGE; }
            catch (NumberFormatException e) { return v; }
            if (from < 0) return v;
        }
        for (int i = from; i < Math.min(of.size(), from + PAGE); i++) v.items.add(of.get(i));
        return v;
    }

    // ---------- file ----------
    /** {début, fin} de la partie de la file montrée en voiture : 20 morceaux avant celui en cours, le reste après. */
    static int[] window(int index, int size) {
        int from = Math.max(0, Math.min(index - BEFORE, size));
        return new int[]{from, Math.min(size, from + PAGE)};
    }

    /** Place actuelle du morceau qui était à la place « was » : la file a pu bouger depuis ; -1 s'il n'y est plus. */
    static <T> int locate(List<T> queue, T item, int was) {
        int best = -1;
        for (int i = 0; i < queue.size(); i++)
            if (queue.get(i) == item && (best < 0 || Math.abs(i - was) < Math.abs(best - was))) best = i;
        return best;
    }

    // ---------- recherche vocale ----------
    static final int DJ = 0, LIST = 1, ARTIST = 2, ALBUM = 3, TITLE = 4, GENRE = 5, ANY = -1;

    /** Ce qu'on peut demander : les noms de chaque type, dans l'ordre de la bibliothèque. */
    static final class Index {
        @SuppressWarnings("unchecked") final List<String>[] names = new List[6];
        /** Artiste de chaque album et de chaque titre (mêmes indices que names), pour départager les homonymes. */
        List<String> albumArtists = new ArrayList<>(), titleArtists = new ArrayList<>();
        /** Album de chaque titre. */
        List<String> titleAlbums = new ArrayList<>();
        /** Noms déjà simplifiés : les mêmes reviennent souvent (artistes, albums) et à chaque passage. */
        private final Map<String, String> plain = new HashMap<>();
        String plain(String s) { return plain.computeIfAbsent(s, CarLogic::plain); }
        Index() { for (int i = 0; i < 6; i++) names[i] = new ArrayList<>(); }
    }

    /**
     * Cherche ce qui est dit. type, name, artist : ce que l'assistant a précisé (ANY et null sinon) ; on y cherche
     * d'abord. Renvoie {type, indice}, ou null.
     */
    static int[] find(Index x, String query, int type, String name, String artist) {
        if (type != ANY && name != null && !name.trim().isEmpty()) {
            for (boolean prefix : new boolean[]{false, true}) {
                int i = match(x, type, plain(name), artist, prefix);
                if (i >= 0) return new int[]{type, i};
            }
        }
        String q = plain(query);
        if (q.isEmpty()) return null;
        for (int t = DJ; t <= GENRE; t++) {
            int i = match(x, t, q, null, false);
            if (i >= 0) return new int[]{t, i};
        }
        for (int t = LIST; t <= GENRE; t++) {
            int i = match(x, t, q, null, true);
            if (i >= 0) return new int[]{t, i};
        }
        // tous les mots, dans n'importe quel ordre : « Halo Beyoncé »
        String[] words = q.split(" ");
        for (int i = 0; i < x.names[TITLE].size(); i++) {
            String all = " " + x.plain(x.names[TITLE].get(i)) + " " + x.plain(x.titleArtists.get(i)) + " " + x.plain(x.titleAlbums.get(i));
            boolean ok = true;
            for (String w : words) if (!all.contains(" " + w)) { ok = false; break; }
            if (ok) return new int[]{TITLE, i};
        }
        return null;
    }

    private static int match(Index x, int type, String q, String artist, boolean prefix) {
        List<String> by = type == ALBUM ? x.albumArtists : type == TITLE ? x.titleArtists : null;
        String a = by == null || artist == null ? "" : plain(artist);
        List<String> l = x.names[type];
        for (int i = 0; i < l.size(); i++) {
            String n = x.plain(l.get(i));
            if (!(prefix ? n.startsWith(q) : n.equals(q))) continue;
            if (a.isEmpty() || x.plain(by.get(i)).contains(a)) return i;
        }
        return -1;
    }

    // ---------- textes ----------
    static final String EMPTY_LIBRARY = "Votre bibliothèque est vide. À l'arrêt, ajoutez de la musique dans Spin sur le téléphone.";
    static final String SLOW = "Chargement trop long. Le réseau est lent ou le serveur ne répond pas.";
    static final String BAD_LIST = "Liste illisible. Réessayez.";
    static final String EMPTY_LIST = "Liste vide.";
    static final String GONE = "Introuvable dans la bibliothèque.";
    static final String END = "Fin de la file";
    static final String REFUSED = "Lecture bloquée par Android. À l'arrêt, ouvrez Spin sur le téléphone.";

    static String notFound(String query) { return "Rien trouvé pour « " + query.trim() + " »"; }

    /** Message d'un échec (Tape.FAIL_…) ; kind : la source du morceau ou de la liste. */
    static String failure(int fail, int kind) {
        String src = kind == Track.JELLYFIN ? "Jellyfin" : "Plex";
        switch (fail) {
            case Tape.FAIL_OFFLINE: return "Pas de connexion. Ce morceau n'est pas téléchargé.";
            case Tape.FAIL_UNREACHABLE: return "Serveur " + src + " injoignable.";
            case Tape.FAIL_EXPIRED: return "Session " + src + " expirée. À l'arrêt, reconnectez-vous dans Spin sur le téléphone.";
            case Tape.FAIL_MISSING: return "Fichier introuvable.";
            case Tape.FAIL_FORMAT: return "Format non pris en charge.";
            default: return "Lecture impossible. Réessayez, ou passez au morceau suivant.";
        }
    }

    /** Cause d'une liste de serveur illisible, d'après l'erreur de lecture (Tape.FAIL_…). */
    static int cause(Exception e) {
        String m = String.valueOf(e.getMessage());
        if (m.contains("reconnectez-vous") || m.contains("pas connecté")) return Tape.FAIL_EXPIRED;
        if (e instanceof java.net.UnknownHostException || m.contains("ENETUNREACH") || m.contains("Network is unreachable")) return Tape.FAIL_OFFLINE;
        if (e instanceof java.net.SocketException || e instanceof java.net.SocketTimeoutException || m.contains("ne répond pas"))
            return Tape.FAIL_UNREACHABLE;
        return Tape.FAIL_OTHER;
    }
}
