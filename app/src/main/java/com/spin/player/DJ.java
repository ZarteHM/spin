package com.spin.player;

import android.content.Context;

import java.util.ArrayList;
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

    static final int LIGNEE = 0, DECOUVERTE = 1, SOUVENIRS = 2, PLONGEE = 3, MELANGE = 4;
    static final String[] NAMES = {"Dans la lignée", "Découverte", "Souvenirs", "Plongée", "Grand mélange"};
    static final String[] DESCS = {
            "Des morceaux proches : mêmes genres, artistes voisins",
            "Ce que vous écoutez peu, ou jamais",
            "Vos morceaux préférés, pas entendus depuis longtemps",
            "Tout un artiste, puis ceux qui lui ressemblent",
            "N'importe quoi, sans jamais répéter un artiste",
    };
    static final int[] ICONS = {R.drawable.ic_tag, R.drawable.ic_search, R.drawable.ic_refresh, R.drawable.ic_person, R.drawable.ic_shuffle};

    private static final Random rnd = new Random();

    private static String norm(String s) { return s == null ? "" : s.trim().toLowerCase(Locale.ROOT); }

    private static Set<String> genreSet(Track t) {
        Set<String> s = new HashSet<>();
        for (String g : t.genres()) s.add(norm(g));
        return s;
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
        for (int k = 0; k < n; k++) {
            Track best = null;
            double bestScore = -1e9;
            Set<String> refG = ref != null ? genreSet(ref) : new HashSet<>();
            String refA = ref != null ? norm(ref.artist) : "";
            Set<String> refAG = artistGenres.get(refA);
            if (refAG == null) refAG = refG;
            // on tire au hasard un échantillon puis on garde le meilleur : variété sans tout parcourir
            int tries = Math.min(all.size(), 220);
            for (int i = 0; i < tries; i++) {
                Track t = all.get(rnd.nextInt(all.size()));
                if (used.contains(t.key())) continue;
                String a = norm(t.artist);
                History.Entry h = hist.get(t.key());
                int plays = h == null ? 0 : h.count;
                double days = h == null ? 9999 : (now - h.last) / 86400000.0;
                double s = rnd.nextDouble() * 0.8;
                boolean recentArtist = lastArtists.contains(a);
                boolean liked = Likes.liked(c, t);
                switch (mode) {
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
            if (best == null) break;
            out.add(best);
            used.add(best.key());
            lastArtists.add(norm(best.artist));
            if (lastArtists.size() > 4) lastArtists.remove(0);
            // la lignée glisse doucement : chaque morceau devient la référence du suivant
            if (mode == LIGNEE) ref = best;
        }
        return out;
    }
}
