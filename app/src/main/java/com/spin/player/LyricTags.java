package com.spin.player;

import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.zip.Inflater;

/**
 * Paroles rangées dans le fichier du morceau (sans Android) : ID3 (USLT, SYLT, TXXX), Vorbis (FLAC, Ogg, Opus) et MP4.
 * Android ne les donne pas. Le fichier n'est pas digne de confiance : tailles vérifiées, pochettes sautées sans être
 * lues, textes de 512 Ko au plus, et nombre de blocs borné ; au moindre doute, on rend ce qu'on a.
 */
final class LyricTags {
    private static final int MAX = Lyrics.MAX_BYTES, MAX_ITEMS = 20_000;

    /** Paroles du fichier : la version synchronisée d'abord, sinon le premier texte ; null si aucune. */
    static Lyrics read(FileChannel ch) {
        LyricTags t = new LyricTags();
        try { t.scan(ch); }
        catch (IOException | RuntimeException ignored) {}   // fichier tronqué ou mal formé : ce qui a été lu reste
        return t.best.lyrics;
    }

    private final Lyrics.Best best = new Lyrics.Best();

    private void offer(String s) { if (s != null && !best.settled()) best.offer(Lyrics.parse(s), "fichier"); }

    // ---------- lecture bornée ----------
    /** Suite d'octets lue dans l'ordre ; skip ne lit pas quand c'est possible. */
    private abstract static class In {
        /** Lit au plus n octets ; -1 à la fin. */
        abstract int some(byte[] b, int off, int n) throws IOException;
        abstract void skip(long n) throws IOException;

        void full(byte[] b, int off, int n) throws IOException {
            while (n > 0) {
                int r = some(b, off, n);
                if (r <= 0) throw new EOFException();
                off += r;
                n -= r;
            }
        }
        byte[] bytes(int n) throws IOException {
            if (n < 0 || n > MAX + 4096) throw new IOException("taille");
            byte[] b = new byte[n];
            full(b, 0, n);
            return b;
        }
        int u8() throws IOException { return bytes(1)[0] & 0xFF; }
        long be32() throws IOException { return be(bytes(4), 0, 4); }
        long le32() throws IOException {
            byte[] b = bytes(4);
            return (b[0] & 0xFFL) | (b[1] & 0xFFL) << 8 | (b[2] & 0xFFL) << 16 | (b[3] & 0xFFL) << 24;
        }
    }

    private static long be(byte[] b, int off, int n) {
        long v = 0;
        for (int i = 0; i < n; i++) v = v << 8 | (b[off + i] & 0xFF);
        return v;
    }

    /** Morceau d'un fichier, avec un petit tampon. */
    private static final class Part extends In {
        final FileChannel ch;
        long pos;
        final long end;
        private final byte[] buf = new byte[4096];
        private int at, len;

        Part(FileChannel ch, long from, long to) throws IOException {
            this.ch = ch;
            pos = Math.max(0, from);
            end = Math.min(to, ch.size());
        }

        /** Position du prochain octet rendu. */
        long here() { return pos - (len - at); }

        @Override int some(byte[] b, int off, int n) throws IOException {
            if (at == len) {
                long room = Math.min(buf.length, end - pos);
                if (room <= 0) return -1;
                int r = ch.read(ByteBuffer.wrap(buf, 0, (int) room), pos);
                if (r <= 0) return -1;
                pos += r;
                at = 0;
                len = r;
            }
            int r = Math.min(n, len - at);
            System.arraycopy(buf, at, b, off, r);
            at += r;
            return r;
        }

        @Override void skip(long n) throws IOException {
            if (n < 0 || n > end - here()) throw new EOFException();
            long to = here() + n;
            if (n <= len - at) { at += (int) n; return; }
            at = len = 0;
            pos = to;
        }
    }

    // ---------- formats ----------
    private void scan(FileChannel ch) throws IOException {
        long size = ch.size(), start = 0;
        byte[] h = new Part(ch, 0, size).bytes(12);
        if (tag(h, 0, "ID3")) {
            start = id3(ch, 0);
            if (best.settled() || start + 12 > size) return;
            h = new Part(ch, start, size).bytes(12);   // un FLAC peut porter une étiquette ID3 devant
        }
        if (tag(h, 0, "fLaC")) flac(new Part(ch, start + 4, size));
        else if (tag(h, 0, "OggS")) ogg(new Part(ch, start, size));
        else if (tag(h, 4, "ftyp")) mp4(ch, start, size, 0, new int[1]);
        else if (tag(h, 0, "RIFF") && tag(h, 8, "WAVE")) wav(ch, start + 12, size);
    }

    private static boolean tag(byte[] b, int off, String s) {
        if (off + s.length() > b.length) return false;
        for (int i = 0; i < s.length(); i++) if (b[off + i] != s.charAt(i)) return false;
        return true;
    }

    private void wav(FileChannel ch, long at, long size) throws IOException {
        for (int k = 0; k < 1000 && at + 8 <= size; k++) {
            byte[] h = new Part(ch, at, size).bytes(8);
            long n = (h[4] & 0xFFL) | (h[5] & 0xFFL) << 8 | (h[6] & 0xFFL) << 16 | (h[7] & 0xFFL) << 24;
            if (tag(h, 0, "id3 ") || tag(h, 0, "ID3 ")) { id3(ch, at + 8); return; }
            at += 8 + n + (n & 1);
        }
    }

    // ---------- ID3 ----------
    private static long syncsafe(byte[] b, int off) {
        return (b[off] & 0x7FL) << 21 | (b[off + 1] & 0x7FL) << 14 | (b[off + 2] & 0x7FL) << 7 | (b[off + 3] & 0x7FL);
    }

    /** Étiquette ID3v2 à partir de at ; rend la position juste après elle. */
    private long id3(FileChannel ch, long at) throws IOException {
        byte[] h = new Part(ch, at, ch.size()).bytes(10);
        if (!tag(h, 0, "ID3")) return at;
        int ver = h[3], flags = h[5];
        long after = at + 10 + syncsafe(h, 6) + (ver == 4 && (flags & 0x10) != 0 ? 10 : 0);
        try { frames(new Part(ch, at + 10, at + 10 + syncsafe(h, 6)), ver, flags); }
        catch (IOException | RuntimeException ignored) {}
        return after;
    }

    private void frames(Part file, int ver, int flags) throws IOException {
        if (ver < 2 || ver > 4 || ver == 2 && (flags & 0x40) != 0) return;
        // avant la 2.4, la désynchronisation porte sur toute l'étiquette, tailles comprises ; en 2.4, sur chaque cadre
        In in = ver < 4 && (flags & 0x80) != 0 ? new Unsync(file) : file;
        if (ver >= 3 && (flags & 0x40) != 0) {
            byte[] x = in.bytes(4);
            in.skip(ver == 4 ? Math.max(0, syncsafe(x, 0) - 4) : be(x, 0, 4));
        }
        int head = ver == 2 ? 6 : 10;
        for (int k = 0; k < MAX_ITEMS && !best.settled(); k++) {
            byte[] f = in.bytes(head);
            if (f[0] == 0) return;   // bourrage
            String id = new String(f, 0, ver == 2 ? 3 : 4, StandardCharsets.ISO_8859_1);
            long n = ver == 2 ? be(f, 3, 3) : ver == 3 ? be(f, 4, 4) : size4(file, f);
            int fl = ver == 2 ? 0 : f[9];
            boolean want = id.equals("USLT") || id.equals("ULT") || id.equals("SYLT") || id.equals("SLT") || id.equals("TXXX") || id.equals("TXX");
            if (!want || n > MAX) { in.skip(n); continue; }
            byte[] d = in.bytes((int) n);
            try { frame(id, body(d, ver, fl, (flags & 0x80) != 0)); }
            catch (IOException | RuntimeException ignored) {}   // cadre abîmé : on passe au suivant
        }
    }

    /** Taille d'un cadre 2.4 ; certains logiciels l'écrivent comme en 2.3 : on regarde laquelle mène à un vrai cadre. */
    private static long size4(Part in, byte[] f) throws IOException {
        long plain = be(f, 4, 4), safe = syncsafe(f, 4);
        if (plain == safe) return safe;
        if (((f[4] | f[5] | f[6] | f[7]) & 0x80) != 0) return plain;
        return !next(in, safe) && next(in, plain) ? plain : safe;
    }

    private static boolean next(Part in, long n) throws IOException {
        long at = in.here() + n;
        if (at == in.end) return true;
        if (at + 4 > in.end) return false;
        byte[] b = new Part(in.ch, at, in.end).bytes(4);
        if (b[0] == 0) return true;
        for (byte c : b) if (!(c >= 'A' && c <= 'Z' || c >= '0' && c <= '9')) return false;
        return true;
    }

    /** Contenu d'un cadre : groupe, longueur, désynchronisation et compression retirés ; null s'il est chiffré. */
    private static byte[] body(byte[] d, int ver, int fl, boolean unsync) throws IOException {
        int off = 0;
        boolean zip = false;
        if (ver == 3) {
            zip = (fl & 0x80) != 0;
            if ((fl & 0x40) != 0) return null;
            if (zip) off += 4;
            if ((fl & 0x20) != 0) off++;
        } else if (ver == 4) {
            zip = (fl & 0x08) != 0;
            if ((fl & 0x04) != 0) return null;
            if ((fl & 0x40) != 0) off++;
            if ((fl & 0x01) != 0) off += 4;
            if ((fl & 0x02) != 0 || unsync) {
                ByteArrayOutputStream b = new ByteArrayOutputStream(d.length);
                for (int i = off; i < d.length; i++) {
                    b.write(d[i]);
                    if ((d[i] & 0xFF) == 0xFF && i + 1 < d.length && d[i + 1] == 0) i++;
                }
                d = b.toByteArray();
                off = 0;
            }
        }
        if (off > d.length) return null;
        if (zip) return inflate(d, off);
        return off == 0 ? d : java.util.Arrays.copyOfRange(d, off, d.length);
    }

    private static byte[] inflate(byte[] d, int off) throws IOException {
        Inflater z = new Inflater();
        try {
            z.setInput(d, off, d.length - off);
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            byte[] t = new byte[8192];
            while (!z.finished() && b.size() < MAX) {
                int n = z.inflate(t);
                if (n == 0) break;
                b.write(t, 0, n);
            }
            return b.toByteArray();
        } catch (java.util.zip.DataFormatException e) { throw new IOException(e); }
        finally { z.end(); }
    }

    private void frame(String id, byte[] d) throws IOException {
        if (d == null || d.length < 2) return;
        int enc = d[0];
        if (id.startsWith("TX")) {
            int s = end(d, 1, enc);
            String name = text(d, 1, s, enc).toUpperCase(Locale.ROOT);
            if (name.contains("LYRICS")) offer(text(d, s + wide(enc), d.length, enc));
        } else if (id.startsWith("U")) {
            int s = end(d, 4, enc);
            offer(text(d, s + wide(enc), d.length, enc));
        } else sylt(d, enc);
    }

    /** Paroles synchronisées ID3 : temps en millisecondes seulement ; syllabes recollées en lignes. */
    private void sylt(byte[] d, int enc) {
        if (d.length < 7 || d[4] != 2 || d[5] > 2) return;
        int at = end(d, 6, enc) + wide(enc);
        java.util.List<Object[]> l = new java.util.ArrayList<>();
        boolean parts = false;
        while (at < d.length && l.size() < MAX_ITEMS) {
            int s = end(d, at, enc), t = s + wide(enc);
            if (t + 4 > d.length) break;
            String x = text(d, at, s, enc);
            // un retour à la ligne en tête : ce sont des syllabes, une nouvelle ligne commence
            if (!l.isEmpty() && (x.startsWith("\n") || x.startsWith("\r"))) parts = true;
            l.add(new Object[]{be(d, t, 4), x});
            at = t + 4;
        }
        StringBuilder b = new StringBuilder(), line = new StringBuilder();
        long ms = 0;
        for (Object[] o : l) {
            String x = (String) o[1];
            if (!parts || x.startsWith("\n") || x.startsWith("\r") || line.length() == 0) {
                if (line.length() > 0) Lyrics.stamp(b, ms, line.toString().trim());
                line.setLength(0);
                ms = (Long) o[0];
                if (x.trim().isEmpty()) { Lyrics.stamp(b, ms, ""); continue; }
            }
            line.append(x);
        }
        if (line.length() > 0) Lyrics.stamp(b, ms, line.toString().trim());
        offer(b.toString());
    }

    private static int wide(int enc) { return enc == 1 || enc == 2 ? 2 : 1; }

    /** Fin du texte commencé en from (position du zéro final, ou fin des données). */
    private static int end(byte[] d, int from, int enc) {
        int w = wide(enc);
        for (int i = from; i + w <= d.length; i += w) if (d[i] == 0 && (w == 1 || d[i + 1] == 0)) return i;
        return d.length;
    }

    private static String text(byte[] d, int from, int to, int enc) {
        to = Math.min(to, d.length);
        if (from >= to) return "";
        if (enc == 3) return new String(d, from, to - from, StandardCharsets.UTF_8);
        if (enc == 2) return new String(d, from, to - from, StandardCharsets.UTF_16BE);
        if (enc == 1) {
            boolean big = to - from >= 2 && (d[from] & 0xFF) == 0xFE && (d[from + 1] & 0xFF) == 0xFF;
            boolean bom = big || to - from >= 2 && (d[from] & 0xFF) == 0xFF && (d[from + 1] & 0xFF) == 0xFE;
            int o = from + (bom ? 2 : 0);
            return new String(d, o, to - o, big ? StandardCharsets.UTF_16BE : StandardCharsets.UTF_16LE);
        }
        return new String(d, from, to - from, Charset.forName("windows-1252"));   // annoncé Latin-1, souvent Windows
    }

    /** Étiquette désynchronisée : le zéro ajouté après chaque 0xFF est retiré. */
    private static final class Unsync extends In {
        private final Part in;
        private boolean ff;
        private final byte[] one = new byte[1];
        Unsync(Part in) { this.in = in; }

        @Override int some(byte[] b, int off, int n) throws IOException {
            int k = 0;
            while (k < n) {
                if (in.some(one, 0, 1) <= 0) break;
                if (ff && one[0] == 0) { ff = false; continue; }
                ff = (one[0] & 0xFF) == 0xFF;
                b[off + k++] = one[0];
            }
            return k == 0 ? -1 : k;
        }

        @Override void skip(long n) throws IOException {
            byte[] t = new byte[4096];
            while (n > 0) { int k = (int) Math.min(n, t.length); full(t, 0, k); n -= k; }
        }
    }

    // ---------- commentaires Vorbis ----------
    private void flac(Part in) throws IOException {
        for (int k = 0; k < 1000; k++) {
            byte[] h = in.bytes(4);
            long n = be(h, 1, 3);
            if ((h[0] & 0x7F) == 4) { comments(in); return; }
            if ((h[0] & 0x80) != 0) return;
            in.skip(n);
        }
    }

    private void comments(In in) throws IOException {
        in.skip(in.le32());
        long count = in.le32();
        for (long i = 0; i < count && i < MAX_ITEMS && !best.settled(); i++) {
            long n = in.le32();
            // seul le début dit le nom : une pochette de plusieurs Mo n'est jamais chargée
            int head = (int) Math.min(n, 24);
            byte[] h = in.bytes(head);
            int eq = 0;
            while (eq < head && h[eq] != '=') eq++;
            String name = new String(h, 0, eq, StandardCharsets.ISO_8859_1).toUpperCase(Locale.ROOT);
            boolean want = eq < head && (name.equals("LYRICS") || name.equals("SYNCEDLYRICS") || name.equals("UNSYNCEDLYRICS") || name.equals("UNSYNCED LYRICS"));
            if (!want || n > MAX) { in.skip(n - head); continue; }
            byte[] all = java.util.Arrays.copyOf(h, (int) n);
            in.full(all, head, (int) n - head);
            offer(new String(all, eq + 1, all.length - eq - 1, StandardCharsets.UTF_8));
        }
    }

    /** Deuxième paquet du premier flux Ogg : les commentaires (Vorbis, Opus, FLAC). */
    private void ogg(Part file) throws IOException {
        Pages in = new Pages(file);
        byte[] h = in.bytes(8);
        in.nextPacket();
        if (tag(h, 0, "OpusHead")) in.skip(8);          // « OpusTags »
        else if (tag(h, 1, "vorbis")) in.skip(7);       // 3 « vorbis »
        else if (tag(h, 1, "FLAC")) in.skip(4);         // en-tête de bloc
        else return;
        comments(in);
    }

    /** Paquets Ogg, recollés à travers les pages. */
    private static final class Pages extends In {
        private final Part f;
        private final int[] seg = new int[255];
        private int segs, cur, left;
        private long serial = -1;
        private boolean packetEnd;
        private int pages;

        Pages(Part f) { this.f = f; }

        /** Segment suivant du paquet ; faux à la fin du paquet. */
        private boolean segment() throws IOException {
            if (packetEnd) return false;
            while (cur == segs) page();
            left = seg[cur++];
            packetEnd = left < 255;
            return true;
        }

        private void page() throws IOException {
            while (true) {
                if (++pages > MAX_ITEMS) throw new IOException("pages");
                byte[] h = f.bytes(27);
                if (!tag(h, 0, "OggS")) throw new IOException("page");
                long s = be(h, 14, 4);
                int n = h[26] & 0xFF, sum = 0;
                byte[] t = f.bytes(n);
                for (int i = 0; i < n; i++) { seg[i] = t[i] & 0xFF; sum += seg[i]; }
                if (serial < 0) serial = s;
                if (s != serial) { f.skip(sum); continue; }   // un autre flux entrelacé
                segs = n;
                cur = 0;
                return;
            }
        }

        @Override int some(byte[] b, int off, int n) throws IOException {
            while (left == 0) if (!segment()) return -1;
            int r = f.some(b, off, Math.min(n, left));
            if (r > 0) left -= r;
            return r;
        }

        @Override void skip(long n) throws IOException {
            while (n > 0) {
                while (left == 0) if (!segment()) throw new EOFException();
                int k = (int) Math.min(n, left);
                f.skip(k);
                left -= k;
                n -= k;
            }
        }

        void nextPacket() throws IOException {
            do { f.skip(left); left = 0; } while (segment());
            packetEnd = false;
        }
    }

    // ---------- MP4 ----------
    /** Atomes moov › udta › meta › ilst › ©lyr (ou « ---- » nommé LYRICS) › data. */
    private void mp4(FileChannel ch, long at, long end, int depth, int[] seen) throws IOException {
        while (at + 8 <= end && !best.settled()) {
            if (++seen[0] > MAX_ITEMS) return;
            byte[] h = new Part(ch, at, end).bytes(8);
            long n = be(h, 0, 4), head = 8;
            if (n == 1) { n = be(new Part(ch, at + 8, end).bytes(8), 0, 8); head = 16; }
            else if (n == 0) n = end - at;
            if (n < head || n > end - at) return;
            long in = at + head, stop = at + n;
            if (tag(h, 4, "moov") && depth == 0 || tag(h, 4, "udta") && depth == 1 || tag(h, 4, "ilst")) mp4(ch, in, stop, depth + 1, seen);
            else if (tag(h, 4, "meta") && depth <= 2) {
                // 4 octets de version, absents chez QuickTime
                boolean bare = stop - in >= 8 && tag(new Part(ch, in, stop).bytes(8), 4, "hdlr");
                mp4(ch, bare ? in : in + 4, stop, depth + 1, seen);
            } else if ((h[4] & 0xFF) == 0xA9 && tag(h, 5, "lyr")) item(ch, in, stop, false);
            else if (tag(h, 4, "----")) item(ch, in, stop, true);
            at = stop;
        }
    }

    private void item(FileChannel ch, long at, long end, boolean named) throws IOException {
        boolean ok = !named;
        for (int k = 0; k < 16 && at + 8 <= end; k++) {
            Part p = new Part(ch, at, end);
            byte[] h = p.bytes(8);
            long n = be(h, 0, 4);
            if (n < 8 || n > end - at) return;
            if (tag(h, 4, "name") && n > 12 && n < 200) {
                p.skip(4);
                ok = new String(p.bytes((int) n - 12), StandardCharsets.UTF_8).toUpperCase(Locale.ROOT).contains("LYRICS");
            } else if (tag(h, 4, "data") && ok && n > 16 && n <= MAX) {
                int type = (int) p.be32() & 0xFFFFFF;
                p.skip(4);
                offer(new String(p.bytes((int) n - 16), type == 2 ? StandardCharsets.UTF_16BE : StandardCharsets.UTF_8));
            }
            at += n;
        }
    }
}
