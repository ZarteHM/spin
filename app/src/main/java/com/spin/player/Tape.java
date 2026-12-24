package com.spin.player;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteOrder;
import java.nio.MappedByteBuffer;
import java.nio.ShortBuffer;
import java.nio.channels.FileChannel;

/**
 * Une « bande » : le morceau décodé en PCM stéréo 16 bits à 44,1 kHz, dans un fichier
 * du cache projeté en mémoire. Le décodeur la remplit pendant que la lecture avance ;
 * un morceau d'une heure ne pèse donc rien dans la mémoire de l'app.
 */
final class Tape {
    static final int SR = AudioEngine.SR;
    static final int PEAKS = 480;

    final Track track;
    /** Graine des bruits gravés dans le sillon : la même à chaque écoute du morceau. */
    final int seed;
    private final File file;
    private RandomAccessFile raf;
    private volatile ShortBuffer buf;
    private volatile int capacity;          // en trames
    /** Trames déjà décodées (lisibles). */
    volatile int decoded = 0;
    /** Longueur prévue d'après les métadonnées (trames), 0 si inconnue. */
    volatile int expected;
    volatile boolean done = false;
    volatile String error;
    /** Cause de l'erreur, classée par le décodeur (pour un message clair à l'écran). */
    static final int FAIL_OTHER = 0, FAIL_OFFLINE = 1, FAIL_UNREACHABLE = 2, FAIL_EXPIRED = 3, FAIL_MISSING = 4, FAIL_FORMAT = 5;
    volatile int fail = FAIL_OTHER;
    /** Le serveur ne répond pas à son adresse : on en cherche une autre (ce temps ne compte pas comme un chargement lent). */
    volatile boolean searching;
    /** Morceau de serveur lu depuis son téléchargement (sans réseau). */
    volatile boolean offline;
    /** Qualité du fichier source (avant conversion pour la sortie) : codec, fréquence, bits, débit, canaux. */
    volatile String codec;
    volatile int srcRate, srcBits, srcKbps, srcChannels;
    volatile boolean lossless;
    /** Crêtes (0..1) pour la forme d'onde de tout le morceau, remplies au fil du décodage. */
    final float[] peaks = new float[PEAKS];

    Tape(Track t, File f, int expectedFrames) throws IOException {
        track = t;
        seed = t.key().hashCode();
        file = f;
        expected = Math.max(0, expectedFrames);
        raf = new RandomAccessFile(f, "rw");
        raf.setLength(0);
        map(expected > 0 ? (int) Math.min(Integer.MAX_VALUE / 4L, expected + expected / 20L + SR * 5L) : SR * 600);
    }

    private void map(int frames) throws IOException {
        long bytes = frames * 4L;
        raf.setLength(bytes);
        MappedByteBuffer m = raf.getChannel().map(FileChannel.MapMode.READ_WRITE, 0, bytes);
        m.order(ByteOrder.nativeOrder());
        buf = m.asShortBuffer();
        capacity = frames;
    }

    /** Appelé par le décodeur seulement. */
    void write(int frame, short l, short r) throws IOException {
        if (frame >= capacity) {
            if (capacity >= Integer.MAX_VALUE / 4 - SR) throw new IOException("Morceau trop long");
            map((int) Math.min(Integer.MAX_VALUE / 4L, capacity * 3L / 2 + SR * 60L));
        }
        ShortBuffer b = buf;
        b.put(frame * 2, l);
        b.put(frame * 2 + 1, r);
        int len = expected > 0 ? expected : SR * 300;
        int pi = (int) Math.min(PEAKS - 1, (long) frame * PEAKS / Math.max(1, len));
        float a = Math.max(Math.abs(l), Math.abs(r)) / 32768f;
        if (a > peaks[pi]) peaks[pi] = a;
    }

    /** Ajoute la trame (interpolée) à la position p dans out[0..1]. */
    void mixInto(double p, float gl, float gr, float[] out) {
        int l = decoded;
        int i = (int) Math.floor(p);
        if (i < 0 || i >= l) return;
        int j = i + 1 < l ? i + 1 : i;
        float f = (float) (p - i);
        ShortBuffer b = buf;
        float L = b.get(2 * i) * (1 - f) + b.get(2 * j) * f;
        float R = b.get(2 * i + 1) * (1 - f) + b.get(2 * j + 1) * f;
        out[0] += L / 32768f * gl;
        out[1] += R / 32768f * gr;
    }

    /**
     * Comme mixInto, mais moyenne les trames sur la largeur w (1 à 7 trames, 8 lectures au plus) autour de p :
     * un geste rapide saute des trames, les ignorer ferait siffler les aigus. À w = 1, c'est l'interpolation de mixInto.
     */
    void mixWide(double p, double w, float gl, float gr, float[] out) {
        int l = decoded;
        if (p < 0 || p >= l) return;
        w = Math.max(1, Math.min(7, w));
        double a = p - w / 2 + 0.5, b = a + w;
        ShortBuffer s = buf;
        double L = 0, R = 0;
        for (int i = (int) Math.floor(a); i < b; i++) {
            double part = Math.min(i + 1, b) - Math.max(i, a);
            int j = Math.max(0, Math.min(l - 1, i));
            L += s.get(2 * j) * part;
            R += s.get(2 * j + 1) * part;
        }
        out[0] += (float) (L / w / 32768) * gl;
        out[1] += (float) (R / w / 32768) * gr;
    }

    /** Longueur à afficher : réelle une fois décodé, sinon la longueur prévue. */
    int length() {
        int d = decoded;
        return done ? d : Math.max(d, expected);
    }

    /** Libère la bande : le fichier est effacé tout de suite ; la mémoire projetée reste lisible
     *  jusqu'à ce que plus personne ne s'en serve (effacer un fichier projeté est sans danger). */
    void discard() {
        close();
        //noinspection ResultOfMethodCallIgnored
        file.delete();
    }

    void close() {
        try { if (raf != null) raf.close(); } catch (IOException ignored) {}
        raf = null;
    }
}
