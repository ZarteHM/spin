package com.spin.player;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;

/**
 * Moteur « bande » de Spin : lit la Tape du morceau en cours à vitesse variable,
 * suit la bobine quand on la fait tourner, et enchaîne sans blanc sur la Tape suivante
 * préparée à l'avance.
 */
public class AudioEngine {
    public static final int SR = 44100;
    public static final int IDLE = 0, PLAY = 1;

    public interface Listener {
        /** La bande est passée d'elle-même au morceau suivant préparé (thread audio). */
        void onAdvanced(Tape now);
        /** Fin du morceau sans suite prête (thread audio). */
        void onEnded();
    }

    public static AudioEngine shared;

    private volatile Tape tape, next;
    public volatile int mode = IDLE;
    public volatile double pos = 0;
    public volatile float speed = 1f;
    public volatile boolean reverse = false;
    public volatile boolean scrubbing = false;
    public volatile double scrubTarget = 0;
    public volatile float level = 0;
    /** La tête attend que le décodage la rattrape (flux lent). */
    public volatile boolean starving = false;
    /** La lecture à l'envers est arrivée au début (lu puis remis à false par le lecteur : fin de la file). */
    public volatile boolean hitStart = false;
    public volatile float volume = 1f;
    // ---- couleur du son (0..1) et bruits de mécanique ----
    public volatile float fxWow = 0, fxFlutter = 0, fxSat = 0, fxHiss = 0, fxLofi = 0, fxMotor = 0.05f, fxCrackle = 0;
    public volatile float meca = 0.25f;
    /** Famille de son, posée par le préréglage : Vinyl.TAPE (bande), LP33 ou SP78 (disque). */
    public volatile int fxDisc = Vinyl.LP33;

    private volatile double seekReq = Double.NaN;
    private volatile boolean running = false;
    private Thread outThread;
    private final Listener listener;

    public AudioEngine(Listener l) { listener = l; }

    Tape tape() { return tape; }
    boolean hasTape() { return tape != null && tape.decoded > 0; }

    /** Pose une nouvelle bande, tête au début (ou à start, en trames). */
    void load(Tape t, double start) {
        tape = t;
        next = null;
        seek(start);
    }

    /** Bande suivante, enchaînée sans blanc à la fin de celle-ci. */
    void setNext(Tape t) { next = t; }
    Tape next() { return next; }

    public int length() { Tape t = tape; return t == null ? 0 : t.length(); }

    public void play() {
        if (tape == null) return;
        Tape t = tape;
        if (t.done && !reverse && pos >= t.decoded - 10) seek(0);
        // à l'envers et arrivé au début : on repart de la fin du morceau (ou de la partie chargée)
        else if (reverse && pos <= 10 && t.decoded > 10) seek(t.decoded);
        startOutput();
        mode = PLAY;
    }

    public void seek(double p) {
        p = Math.max(0, p);
        want = -1;   // tout autre placement annule la position retenue
        seekReq = p;
        pos = p;
    }

    /**
     * Position demandée au-delà de la partie chargée d'un flux (trames), -1 si aucune : la tête attend à la limite
     * et s'y place toute seule dès que les données arrivent. Annulée par un autre placement, un autre morceau ou une pause.
     */
    public volatile double want = -1;
    private volatile Tape wantTape;

    /** Se placer en target ; au-delà de la partie chargée d'un flux, va à la limite et retient target. */
    void seekToward(double target) {
        Tape t = tape;
        if (t != null && !t.done && target > t.decoded - SR) {
            seek(Math.max(0, t.decoded - SR));
            remember(t, target);
        } else seek(target);
    }

    private void remember(Tape t, double target) {
        // juste derrière la limite : pas la peine d'attendre
        if (target <= t.decoded + 2 * SR) return;
        wantTape = t;
        want = Math.min(target, t.length());
    }

    /** Annule la position retenue (pause). */
    void forgetWant() { want = -1; }

    public void beginScrub() { want = -1; scrubTarget = scrubWant = pos; scrubbing = true; }
    /** Position visée au disque sans la limite de chargement (pour « Pas encore chargé » et la position retenue). */
    public volatile double scrubWant = 0;
    public void scrubBy(double samples) {
        Tape t = tape;
        int lim = t == null ? 0 : t.decoded;
        // en revenant en arrière, on repart de la limite : pas d'excédent à « dérouler »
        double base = samples < 0 ? Math.min(scrubWant, lim) : scrubWant;
        scrubWant = Math.max(0, Math.min(base + samples, t == null ? 0 : t.length()));
        scrubTarget = Math.min(scrubWant, lim);
    }
    public void endScrub() {
        scrubbing = false;
        Tape t = tape;
        if (t != null && !t.done && scrubWant > scrubTarget) remember(t, scrubWant);
    }

    public synchronized void startOutput() {
        if (running) return;
        running = true;
        outThread = new Thread(this::outLoop, "spin-out");
        outThread.setPriority(Thread.MAX_PRIORITY);
        outThread.start();
    }

    public synchronized void shutdown() {
        mode = IDLE;
        running = false;
        if (outThread != null) {
            try { outThread.join(500); } catch (InterruptedException ignored) {}
            outThread = null;
        }
    }

    private final FxChain.Params fp = new FxChain.Params();
    private boolean fpReady;

    /**
     * Réglages d'effets (fil audio) : recalculés seulement quand une molette bouge, sans rien allouer.
     * Sur un disque, pleurage, saturation et craquements sont l'affaire de Vinyl.
     */
    private FxChain.Params fxParams(boolean disc) {
        float wow = disc ? 0 : fxWow, flutter = fxFlutter, sat = disc ? 0 : fxSat, hiss = fxHiss, lofi = fxLofi, crackle = disc ? 0 : fxCrackle;
        if (fpReady && fp.wow == wow && fp.flutter == flutter && fp.sat == sat && fp.hiss == hiss && fp.lofi == lofi && fp.crackle == crackle) return fp;
        fp.wow = wow; fp.flutter = flutter; fp.sat = sat; fp.hiss = hiss; fp.lofi = lofi; fp.crackle = crackle;
        fp.prepare();
        fpReady = true;
        return fp;
    }

    private void outLoop() {
        int minBuf = AudioTrack.getMinBufferSize(SR, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT);
        AudioTrack at = new AudioTrack.Builder()
                .setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                .setAudioFormat(new AudioFormat.Builder()
                        .setSampleRate(SR)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build())
                .setBufferSizeInBytes(Math.max(minBuf, 8192))
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build();
        at.play();
        final int N = 256;
        short[] buf = new short[N * 2];
        float[] fr = new float[2];
        FxChain fx = new FxChain();
        Vinyl vinyl = new Vinyl();
        Tape onDisc = null;
        Mechanics mech = new Mechanics();
        double rate = 0;
        int silentBlocks = 0;
        while (running) {
            // à l'arrêt et en silence depuis un moment : on met la sortie en pause et le fil dort
            if (silentBlocks > SR / 3 / N) {
                at.pause();
                while (running && mode != PLAY && !scrubbing) {
                    try { Thread.sleep(12); } catch (InterruptedException ignored) {}
                }
                at.flush();
                at.play();
                silentBlocks = 0;
                rate = 0;
                if (!running) break;
            }
            // position retenue : les données sont arrivées, on y va (autre morceau : oubliée)
            double wt = want;
            if (wt >= 0) {
                Tape w = wantTape;
                if (w != tape) want = -1;
                else if (w.done || w.decoded >= wt + SR) seek(wt);
            }
            int m = mode;
            double p = pos;
            double sr = seekReq;
            if (!Double.isNaN(sr)) { p = sr; seekReq = Double.NaN; }
            boolean scrub = scrubbing;
            Tape t = tape;
            int avail = t == null ? 0 : t.decoded;
            boolean done = t != null && t.done;
            float peak = 0;
            int family = fxDisc;
            boolean disc = family != Vinyl.TAPE;
            FxChain.Params fp = fxParams(disc);
            vinyl.set(family, fxCrackle, fxWow, fxSat);
            if (t != onDisc) { onDisc = t; if (t != null) vinyl.track(t.seed); }
            // avancement du morceau, au milieu si sa durée est inconnue
            vinyl.progress(t != null && (done || t.expected > 0) ? Math.max(0, Math.min(1, p / Math.max(1, t.length()))) : 0.5);
            float motor = fxMotor, vol = volume, mc = meca;
            double aStart = 1 - Math.exp(-1 / ((0.004 + motor * 0.25) * SR));
            double aStop = 1 - Math.exp(-1 / ((0.006 + motor * 0.9) * SR));
            vinyl.needle(m == PLAY, scrub, rate, avail > 0 && (done || reverse || p + 2 < avail), mc, N);
            // diamant relevé : le plateau finit de s'arrêter en silence
            if (vinyl.lifted()) aStop = 0.003;
            boolean starve = false;
            for (int k = 0; k < N; k++) {
                fr[0] = 0; fr[1] = 0;
                double target, smooth;
                if (scrub) {
                    double gap = scrubTarget - p;
                    target = Math.max(-16, Math.min(16, gap / (SR * 0.035)));
                    smooth = 0.01;
                } else if (m == PLAY) {
                    target = reverse ? -speed : speed;
                    smooth = Math.abs(rate) < Math.abs(target) ? aStart : 0.003;
                } else {
                    target = 0;
                    smooth = aStop;
                }
                rate += (target - rate) * smooth;
                double mod = fx.rateMod(fp);
                if (disc) mod += vinyl.warp();
                double step = 0;        // avance réelle de la tête
                float moving = (float) Math.min(1.0, Math.abs(rate) * 3.0);
                if (t != null && Math.abs(rate) > 1e-5) {
                    if (!done && rate > 0 && p + 2 >= avail) {
                        starve = true;                  // le flux n'a pas encore livré la suite
                    } else {
                        // geste très rapide : la musique baisse au lieu de siffler
                        float gain = Math.abs(rate) > 8 ? (float) (vol * moving * 8 / Math.abs(rate)) : vol * moving;
                        t.mixInto(p, gain, gain, fr);
                        step = scrub ? rate : rate * mod;
                        p += step;
                        if (p < 0) {
                            p = 0;
                            step = 0;
                            if (!scrub) rate = 0;
                            // lecture à l'envers arrivée au début : pause propre (bouton et notification à jour)
                            if (m == PLAY && !scrub && reverse) { mode = m = IDLE; hitStart = true; }
                        }
                        if (done && p >= avail) {
                            if (m == PLAY && !scrub && !reverse) {
                                Tape n = next;
                                if (n != null && n.decoded > SR / 2 && n.error == null) {
                                    // enchaînement sans blanc sur le morceau suivant
                                    p -= avail;
                                    vinyl.follow(avail);    // le sillon continue
                                    tape = t = onDisc = n;
                                    next = null;
                                    avail = n.decoded;
                                    done = n.done;
                                    if (listener != null) listener.onAdvanced(n);
                                } else {
                                    p = avail;
                                    step = 0;
                                    mode = m = IDLE;
                                    rate = 0;
                                    if (listener != null) listener.onEnded();
                                }
                            } else {
                                p = avail;
                                step = 0;
                                if (!scrub) rate = 0;
                            }
                        }
                    }
                }
                if (disc) vinyl.shape(fr);
                fx.process(fr, moving, fp);
                float a0 = Math.max(Math.abs(fr[0]), Math.abs(fr[1]));
                if (a0 > peak) peak = a0;
                // après le lo-fi (sinon ils sonnent bande) et après la mesure du niveau (le fond ne sursaute pas aux tics)
                if (disc) vinyl.add(p, step, vol, fr);
                float extra = mech.next(mc, scrub ? step : 0);
                for (int c = 0; c < 2; c++) {
                    float s = fr[c] + extra;
                    if (s > 1f) s = 1f; else if (s < -1f) s = -1f;
                    buf[2 * k + c] = (short) (s * 32767);
                }
            }
            boolean quiet = m != PLAY && !scrub && Math.abs(rate) < 1e-6;
            if (quiet) for (short sv : buf) if (sv > 2 || sv < -2) { quiet = false; break; }
            // le relevé du diamant vient encore : on ne s'endort pas avant
            silentBlocks = quiet && !vinyl.waiting() ? silentBlocks + 1 : 0;
            starving = starve;
            if (Double.isNaN(seekReq)) pos = p;
            level = Math.max(peak, level * 0.85f);
            at.write(buf, 0, buf.length);
        }
        at.stop();
        at.release();
    }
}
