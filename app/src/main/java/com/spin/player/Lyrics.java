package com.spin.player;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Paroles d'un morceau (sans Android) : synchronisées (format LRC) ou texte simple. Toutes les sources rendent du texte ;
 * il est analysé ici. Ce texte vient de l'extérieur : tout est borné, rien n'est supposé bien formé.
 */
final class Lyrics {
    /** Taille lue au plus, et lignes gardées au plus. */
    static final int MAX_BYTES = 512 * 1024, MAX_LINES = 1000;
    /** Silence à partir duquel on montre « • • • ». */
    private static final long GAP = 5000;
    static final String DOTS = "• • •";

    /** Un groupe de lignes au même temps (la première, puis sa traduction). */
    static final class Line {
        /** Temps dans le morceau ; -1 : pas synchronisé. */
        final long ms;
        /** Lignes séparées par des retours ; head : longueur de la première. */
        String text;
        int head;
        boolean dots;
        Line(long ms, String text) { this.ms = ms; this.text = text; head = text.length(); }
    }

    final List<Line> lines;
    final boolean synced;
    /** « LRCLIB », « fichier », « Jellyfin », « Plex » : posé par la recherche. */
    String source = "";

    private Lyrics(List<Line> l, boolean synced) { lines = l; this.synced = synced; }

    // [mm:ss], [mm:ss.xx], [mm:ss:xx], [mm:ss.xxx]
    private static final Pattern TIME = Pattern.compile("\\[(\\d{1,3}):(\\d{1,2})(?:[.:](\\d{1,3}))?\\]");
    /** Temps par mot : « <00:12.34> », ou entre crochets au milieu d'une ligne. */
    private static final Pattern WORD = Pattern.compile("<\\d{1,3}:\\d{1,2}(?:[.:]\\d{1,3})?>|\\[\\d{1,3}:\\d{1,2}(?:[.:]\\d{1,3})?\\]");
    private static final Pattern OFFSET = Pattern.compile("\\[offset:\\s*([+-]?\\d{1,7})\\s*\\]", Pattern.CASE_INSENSITIVE);
    /** En-têtes du format, jamais montrés. */
    private static final Pattern HEAD = Pattern.compile("\\[(?:ar|ti|al|au|by|re|ve|la|id|tool|length|offset|#)\\s*:.*\\]", Pattern.CASE_INSENSITIVE);

    /** Analyse un texte ; null s'il n'y a rien à montrer. */
    static Lyrics parse(String raw) {
        if (raw == null) return null;
        if (raw.length() > MAX_BYTES) raw = raw.substring(0, MAX_BYTES);
        String[] rows = raw.split("\r\n|\r|\n", 20_000);
        long offset = 0;
        List<Line> timed = new ArrayList<>(), plain = new ArrayList<>();
        for (String row : rows) {
            row = clean(row);
            Matcher m = TIME.matcher(row);
            int at = 0;
            List<Long> times = null;
            while (true) {
                int k = at;
                while (k < row.length() && row.charAt(k) == ' ') k++;
                if (!m.find(k) || m.start() != k) break;
                if (times == null) times = new ArrayList<>(2);
                times.add(Long.parseLong(m.group(1)) * 60_000 + Long.parseLong(m.group(2)) * 1000 + fraction(m.group(3)));
                at = m.end();
            }
            if (times == null) {
                Matcher o = OFFSET.matcher(row);
                if (o.matches()) { offset = Long.parseLong(o.group(1)); continue; }
                if (HEAD.matcher(row).matches()) continue;
                if (plain.size() < MAX_LINES) plain.add(new Line(-1, row));
                continue;
            }
            String text = WORD.matcher(row.substring(at)).replaceAll("").trim();
            for (long t : times) if (timed.size() < MAX_LINES) timed.add(new Line(t, text));
        }
        Lyrics l = timed(timed, offset);
        if (l != null) return l;
        // sans temps utilisables : le texte seul
        List<Line> out = new ArrayList<>();
        for (Line x : timed.isEmpty() ? plain : timed)
            if (!x.text.isEmpty() || !out.isEmpty() && !out.get(out.size() - 1).text.isEmpty()) out.add(new Line(-1, x.text));
        while (!out.isEmpty() && out.get(out.size() - 1).text.isEmpty()) out.remove(out.size() - 1);
        return out.isEmpty() ? null : new Lyrics(out, false);
    }

    private static long fraction(String f) {
        if (f == null) return 0;
        int v = Integer.parseInt(f);
        return f.length() == 1 ? v * 100 : f.length() == 2 ? v * 10 : v;
    }

    /** Sans caractères de contrôle ni espaces autour. */
    private static String clean(String s) {
        StringBuilder b = null;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            boolean bad = c < ' ' || c == 0x7F || c == '\uFEFF' || c == '\u2028' || c == '\u2029' || c == '\u00A0';
            if (bad && b == null) b = new StringBuilder(s.substring(0, i));
            if (b != null) { if (!bad) b.append(c); else if (c == '\t' || c == '\u00A0') b.append(' '); }
        }
        return (b != null ? b.toString() : s).trim();
    }

    /** Lignes dans l'ordre, groupées par temps, silences remplacés par « • • • » ; null si rien d'utilisable. */
    private static Lyrics timed(List<Line> in, long offset) {
        if (in.isEmpty()) return null;
        Collections.sort(in, (a, b) -> Long.compare(a.ms, b.ms));   // tri stable : l'ordre du fichier reste
        List<Line> l = new ArrayList<>();
        int words = 0;
        for (Line x : in) {
            long t = Math.max(0, x.ms - offset);   // décalage positif : les paroles arrivent plus tôt
            Line last = l.isEmpty() ? null : l.get(l.size() - 1);
            if (last == null || last.ms != t) { l.add(new Line(t, x.text)); if (!x.text.isEmpty()) words++; continue; }
            if (x.text.isEmpty() || x.text.equals(last.text)) continue;
            if (last.text.isEmpty()) { last.text = x.text; last.head = x.text.length(); words++; }
            else last.text += "\n" + x.text;
        }
        // tout au même temps : ce n'est pas une synchronisation
        if (words == 0 || l.size() == 1 && in.size() > 1) return null;
        List<Line> out = new ArrayList<>(l.size() + 1);
        int first = 0;
        while (l.get(first).text.isEmpty()) first++;
        if (l.get(first).ms > GAP) out.add(dots(0));
        for (int i = first; i < l.size(); i++) {
            Line x = l.get(i);
            if (!x.text.isEmpty()) { out.add(x); continue; }
            int n = i;
            while (n < l.size() && l.get(n).text.isEmpty()) n++;
            if (n < l.size() && l.get(n).ms - x.ms >= GAP) out.add(dots(x.ms));
            i = n - 1;   // silence court ou fin du morceau : la ligne d'avant reste active
        }
        return new Lyrics(out, true);
    }

    private static Line dots(long ms) { Line l = new Line(ms, DOTS); l.dots = true; return l; }

    /** Ligne active à cette position : la dernière dont le temps est passé, -1 avant la première. */
    int at(double ms) {
        int lo = 0, hi = lines.size() - 1, r = -1;
        while (lo <= hi) {
            int m = (lo + hi) >>> 1;
            if (lines.get(m).ms <= ms) { r = m; lo = m + 1; } else hi = m - 1;
        }
        return r;
    }

    /** Ligne au format LRC, pour les sources qui donnent des temps à part. */
    static void stamp(StringBuilder b, long ms, String text) {
        ms = Math.max(0, Math.min(ms, 999 * 60_000L + 59_999));
        b.append(String.format(java.util.Locale.ROOT, "[%02d:%02d.%03d]", ms / 60_000, ms / 1000 % 60, ms % 1000))
                .append(text.replaceAll("[\\r\\n]+", " ")).append('\n');
    }

    /** Texte d'un fichier : marque d'ordre des octets, sinon UTF-8, sinon Windows-1252. */
    static String decode(byte[] b) {
        if (b == null) return null;
        int n = b.length;
        if (n >= 3 && (b[0] & 0xFF) == 0xEF && (b[1] & 0xFF) == 0xBB && (b[2] & 0xFF) == 0xBF) return new String(b, 3, n - 3, StandardCharsets.UTF_8);
        if (n >= 2 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xFE) return new String(b, 2, n - 2, StandardCharsets.UTF_16LE);
        if (n >= 2 && (b[0] & 0xFF) == 0xFE && (b[1] & 0xFF) == 0xFF) return new String(b, 2, n - 2, StandardCharsets.UTF_16BE);
        try { return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(b)).toString(); }
        catch (CharacterCodingException e) { return new String(b, Charset.forName("windows-1252")); }
    }

    /** Choix entre les sources, dans leur ordre : la première version synchronisée, sinon le premier texte simple. */
    static final class Best {
        Lyrics lyrics;

        /** @return vrai si l'on a changé de version */
        boolean offer(Lyrics l, String source) {
            if (l == null || lyrics != null && (lyrics.synced || !l.synced)) return false;
            l.source = source;
            lyrics = l;
            return true;
        }

        boolean settled() { return lyrics != null && lyrics.synced; }
    }
}
