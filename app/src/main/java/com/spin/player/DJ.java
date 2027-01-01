package com.spin.player;

import android.content.Context;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * Les DJ de Spin : ils prolongent la file tout seuls, morceau après morceau, à partir de la
 * bibliothèque (toutes sources confondues), des genres, des artistes et de l'historique d'écoute.
 * Rien ne quitte le téléphone : tout est calculé ici.
 */
final class DJ {
    private DJ() {}

    static final int LIGNEE = 0, DECOUVERTE = 1, SOUVENIRS = 2, PLONGEE = 3, MELANGE = 4, FACES_B = 5, NOUVEAUTES = 6;
    static final String[] NAMES = {"Dans la lignée", "Découverte", "Souvenirs", "Plongée", "Grand mélange", "Faces B", "Nouveautés"};
    static final String[] DESCS = {
            "Des morceaux proches : mêmes genres, artistes voisins",
            "Ce que vous écoutez peu, ou jamais",
            "Vos morceaux préférés, pas entendus depuis longtemps",
            "Tout un artiste, puis ceux qui lui ressemblent",
            "N'importe quoi, sans jamais répéter un artiste",
            "Les oubliés de vos artistes préférés",
            "Les derniers arrivés chez vous",
    };
    static final int[] ICONS = {R.drawable.ic_tag, R.drawable.ic_search, R.drawable.ic_refresh, R.drawable.ic_person, R.drawable.ic_shuffle,
            R.drawable.ic_album, R.drawable.ic_add};

    private static final Random rnd = new Random();
    private static final long DAY = 86400000L;
    /** Noms d'artiste qui ne désignent personne en particulier (déjà sans casse). */
    private static final Set<String> NOBODY = new HashSet<>(Arrays.asList("", "<unknown>", "unknown", "unknown artist",
            "artiste inconnu", "various", "various artists", "artistes variés"));

    private static String norm(String s) { return s == null ? "" : s.trim().toLowerCase(Locale.ROOT); }

    private static Set<String> genreSet(Track t) {
        Set<String> s = new HashSet<>();
        for (String g : t.genres()) s.add(norm(g));
        return s;
    }

    /** Les artistes aimés : au moins un J'aime, ou 5 lancements en tout. */
    private static Set<String> loved(Context c, List<Track> all, Map<String, History.Entry> hist) {
        Set<String> out = new HashSet<>();
        Map<String, Integer> plays = new HashMap<>();
        for (Track t : all) {
            String a = norm(t.artist);
            if (NOBODY.contains(a)) continue;
            if (Likes.liked(c, t)) out.add(a);
            History.Entry h = hist.get(t.key());
            if (h == null) continue;
            Integer before = plays.get(a);
            int sum = h.count + (before == null ? 0 : before);
            plays.put(a, sum);
            if (sum >= 5) out.add(a);
        }
        return out;
    }

    /** Date d'ajout exploitable : connue, et pas plus d'un jour dans le futur. */
    private static boolean dated(Track t, long now) { return t.added > 0 && t.added <= now + DAY; }

    /** Les arrivages : ajoutés depuis 60 jours, au moins les 30 plus récents, au plus les 300. */
    private static List<Track> arrivals(List<Track> all, long now) {
        List<Track> l = new ArrayList<>();
        for (Track t : all) if (dated(t, now)) l.add(t);
        Collections.sort(l, (a, b) -> Long.compare(b.added, a.added));
        int fresh = 0;
        while (fresh < l.size() && l.get(fresh).added >= now - 60 * DAY) fresh++;
        return l.subList(0, Math.min(l.size(), Math.max(30, Math.min(300, fresh))));
    }

    /** Message à afficher au lancement quand le DJ doit se replier sur une autre règle ; null sinon. */
    static String notice(Context c, int mode) {
        if (mode != FACES_B && mode != NOUVEAUTES) return null;
        List<Track> all = Library.everything(c);
        if (all.isEmpty()) return null;
        if (mode == FACES_B) return loved(c, all, History.stats(c)).isEmpty()
                ? "Pas encore d'artiste préféré : le DJ pioche dans ce que vous écoutez peu" : null;
        long now = System.currentTimeMillis();
        List<Track> l = arrivals(all, now);
        if (l.isEmpty()) return "Dates d'ajout inconnues : le DJ mélange tout";
        return l.get(0).added < now - 60 * DAY ? "Rien de neuf depuis 2 mois : voici les derniers arrivés" : null;
    }

    /** Les clés des n derniers morceaux de la file. */
    private static Set<String> lastKeys(List<String> keys, int n) {
        return new HashSet<>(keys.subList(Math.max(0, keys.size() - n), keys.size()));
    }

    private static <T> T any(List<T> l) { return l.get(rnd.nextInt(l.size())); }

    /**
     * Faces B : un artiste au hasard (à chances égales), puis un de ses morceaux sans J'aime. fresh : seulement
     * les faces B (jamais lancées d'abord) ; sinon, les moins lancés. null si rien hors de banned.
     */
    private static Track faceB(List<Track> unliked, Map<String, History.Entry> hist, Set<String> banned,
                               List<String> lastArtists, boolean fresh, long now) {
        Map<String, List<Track>> byArtist = new HashMap<>();
        Map<String, Integer> lowest = new HashMap<>();
        for (Track t : unliked) {
            if (banned.contains(t.key())) continue;
            History.Entry h = hist.get(t.key());
            int plays = h == null ? 0 : h.count;
            if (fresh && !(plays == 0 || plays == 1 && now - h.last > 30 * DAY)) continue;
            String a = norm(t.artist);
            List<Track> l = byArtist.get(a);
            Integer low = lowest.get(a);
            if (l == null) byArtist.put(a, l = new ArrayList<>());
            if (low == null || plays < low) { l.clear(); lowest.put(a, plays); }
            else if (plays > low) continue;
            l.add(t);
        }
        if (byArtist.isEmpty()) return null;
        // les moins lancés de tous les artistes, quand il ne reste plus de face B
        if (!fresh) {
            int min = Collections.min(lowest.values());
            for (Map.Entry<String, Integer> e : lowest.entrySet()) if (e.getValue() > min) byArtist.remove(e.getKey());
        }
        List<String> artists = new ArrayList<>(byArtist.keySet());
        List<String> others = new ArrayList<>(artists);
        others.removeAll(lastArtists.subList(Math.max(0, lastArtists.size() - 2), lastArtists.size()));
        return any(byArtist.get(any(others.isEmpty() ? artists : others)));
    }

    /** Nouveautés : au hasard dans les arrivages, les jamais lancés trois fois plus souvent. */
    private static Track arrival(List<Track> group, Map<String, History.Entry> hist, Set<String> banned,
                                 List<String> lastArtists) {
        List<Track> free = new ArrayList<>(), others = new ArrayList<>();
        for (Track t : group) {
            if (banned.contains(t.key())) continue;
            free.add(t);
            if (!lastArtists.contains(norm(t.artist))) others.add(t);
        }
        List<Track> from = others.isEmpty() ? free : others, weighted = new ArrayList<>();
        for (Track t : from) {
            weighted.add(t);
            if (!hist.containsKey(t.key())) { weighted.add(t); weighted.add(t); }
        }
        return weighted.isEmpty() ? null : any(weighted);
    }

    /**
     * Les n morceaux suivants. seed : le morceau de départ (ou le dernier de la file) ;
     * recent : ce qui vient de passer, pour ne pas répéter.
     */
    static List<Track> pick(Context c, int mode, Track seed, List<Track> recent, int n) {
        List<Track> all = Library.everything(c);
        List<Track> out = new ArrayList<>();
        if (all.isEmpty()) return out;
        Map<String, History.Entry> hist = History.stats(c);
        Set<String> used = new HashSet<>();
        List<String> lastArtists = new ArrayList<>();
        for (Track t : recent) used.add(t.key());
        for (int i = Math.max(0, recent.size() - 4); i < recent.size(); i++) lastArtists.add(norm(recent.get(i).artist));

        // genres « voisins » de chaque artiste, pour la lignée et la plongée
        Map<String, Set<String>> artistGenres = new HashMap<>();
        for (Track t : all) {
            Set<String> s = artistGenres.get(norm(t.artist));
            if (s == null) artistGenres.put(norm(t.artist), s = new HashSet<>());
            s.addAll(genreSet(t));
        }
        long now = System.currentTimeMillis();
        Track ref = seed;
        // Faces B et Nouveautés tirent dans un groupe filtré, pas dans l'échantillon
        List<Track> group = new ArrayList<>();
        boolean noLoved = false;
        if (mode == FACES_B) {
            Set<String> loved = loved(c, all, hist);
            noLoved = loved.isEmpty();
            for (Track t : all) if (loved.contains(norm(t.artist)) && !Likes.liked(c, t)) group.add(t);
        } else if (mode == NOUVEAUTES) group = arrivals(all, now);
        List<String> queued = new ArrayList<>(); // les clés de la file, dans l'ordre
        for (Track t : recent) queued.add(t.key());
        for (int k = 0; k < n; k++) {
            Track best = null;
            double bestScore = -1e9;
            int rule = mode;
            if (mode == FACES_B) {
                // 30 derniers exclus ; groupe entièrement passé : seulement les 10 derniers
                for (int ban = 30; best == null && ban >= 10; ban -= 20) {
                    Set<String> banned = lastKeys(queued, ban);
                    best = faceB(group, hist, banned, lastArtists, true, now);
                    if (best == null) best = faceB(group, hist, banned, lastArtists, false, now);
                }
                rule = noLoved || group.isEmpty() ? DECOUVERTE : MELANGE;
            } else if (mode == NOUVEAUTES) {
                best = arrival(group, hist, lastKeys(queued, 30), lastArtists);
                if (best == null) best = arrival(group, hist, lastKeys(queued, 10), lastArtists);
                rule = MELANGE;
            }
            Set<String> refG = ref != null ? genreSet(ref) : new HashSet<>();
            String refA = ref != null ? norm(ref.artist) : "";
            Set<String> refAG = artistGenres.get(refA);
            if (refAG == null) refAG = refG;
            // on tire au hasard un échantillon puis on garde le meilleur : variété sans tout parcourir
            int tries = Math.min(all.size(), 220);
            for (int i = 0; best == null && i < tries; i++) {
                Track t = all.get(rnd.nextInt(all.size()));
                if (used.contains(t.key())) continue;
                String a = norm(t.artist);
                History.Entry h = hist.get(t.key());
                int plays = h == null ? 0 : h.count;
                double days = h == null ? 9999 : (now - h.last) / 86400000.0;
                double s = rnd.nextDouble() * 0.8;
                boolean recentArtist = lastArtists.contains(a);
                boolean liked = Likes.liked(c, t);
                switch (rule) {
                    case LIGNEE: {
                        int common = 0;
                        for (String g : genreSet(t)) if (refG.contains(g) || refAG.contains(g)) common++;
                        s += common * 2.0;
                        if (a.equals(refA)) s += 1.2;
                        if (recentArtist) s -= 1.6;
                        if (days < 1) s -= 1.5;
                        if (liked) s += 0.8;
                        break;
                    }
                    case DECOUVERTE:
                        s += plays == 0 ? 3 : 2.0 / (1 + plays);
                        if (recentArtist) s -= 2;
                        break;
                    case SOUVENIRS:
                        if (plays == 0 && !liked) { s -= 3; break; }
                        s += Math.min(4, Math.log(1 + plays) * 1.4) + Math.min(3, days / 10.0);
                        if (days < 2) s -= 4;
                        if (liked) s += 2;
                        if (recentArtist) s -= 1;
                        break;
                    case PLONGEE: {
                        String root = seed != null ? norm(seed.artist) : refA;
                        if (a.equals(root)) s += 5;
                        else {
                            Set<String> rg = artistGenres.get(root);
                            int common = 0;
                            if (rg != null) for (String g : genreSet(t)) if (rg.contains(g)) common++;
                            s += common * 1.3;
                        }
                        break;
                    }
                    default: // MELANGE
                        if (recentArtist) s -= 10;
                        break;
                }
                if (s > bestScore) { bestScore = s; best = t; }
            }
            // ces deux DJ ne s'arrêtent jamais faute de candidats, même sur une toute petite bibliothèque
            if (best == null && (mode == FACES_B || mode == NOUVEAUTES)) {
                List<Track> free = new ArrayList<>();
                for (Track t : all) if (!used.contains(t.key())) free.add(t);
                if (free.isEmpty()) {
                    Set<String> last = lastKeys(queued, 1);
                    for (Track t : all) if (!last.contains(t.key())) free.add(t);
                }
                best = any(free.isEmpty() ? all : free);
            }
            if (best == null) break;
            out.add(best);
            used.add(best.key());
            queued.add(best.key());
            lastArtists.add(norm(best.artist));
            if (lastArtists.size() > 4) lastArtists.remove(0);
            // la lignée glisse doucement : chaque morceau devient la référence du suivant
            if (mode == LIGNEE) ref = best;
        }
        return out;
    }
}
