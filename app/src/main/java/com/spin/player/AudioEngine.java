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
        // disque retenu au doigt : il reste retenu, au nouvel endroit (aim() après seekReq : le fil audio les lit dans l'autre sens)
        scrubTarget = scrubWant = p;
        aim(p, clock() - AIM_EARLY);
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

    public void beginScrub() {
        scrubTarget = scrubWant = pos;
        aimFrom = aimCount;
        aim(scrubTarget, clock() - AIM_EARLY);
        scrubbing = true;
    }

    // Dernières positions visées et leur heure, lues sans verrou par le fil audio (une seule main écrit).
    private static final int AIMS = 32;
    /** Point de départ un peu antidaté : le premier mouvement, déjà vieux de quelques ms à son arrivée, reste une rampe et non un saut. */
    private static final long AIM_EARLY = 20_000_000L;
    private final double[] aimPos = new double[AIMS];
    private final long[] aimNs = new long[AIMS];
    private volatile int aimCount, aimFrom;

    private void aim(double p, long ns) {
        int n = aimCount;
        aimPos[n % AIMS] = p;
        aimNs[n % AIMS] = n > 0 ? Math.max(ns, aimNs[(n - 1) % AIMS] + 1) : ns;
        aimCount = n + 1;
    }

    /** Heure du système (ns), celle des évènements tactiles ; séparée pour les essais hors téléphone. */
    long clock() { return System.nanoTime(); }

    /** Position visée au disque sans la limite de chargement (pour « Pas encore chargé » et la position retenue). */
    public volatile double scrubWant = 0;
    /** Fait avancer la position visée de samples trames ; ns : heure du mouvement. */
    public void scrubBy(double samples, long ns) {
        if (samples == 0) return;
        want = -1;   // placé sur l'onde pendant que le disque est retenu, puis tourné : la main décide
        Tape t = tape;
        int lim = t == null ? 0 : t.decoded;
        // en revenant en arrière, on repart de la limite : pas d'excédent à « dérouler »
        double base = samples < 0 ? Math.min(scrubWant, lim) : scrubWant;
        scrubWant = Math.max(0, Math.min(base + samples, t == null ? 0 : t.length()));
        scrubTarget = Math.min(scrubWant, lim);
        aim(scrubTarget, ns);
    }
    /** Le morceau jouait quand le disque a été lâché : le plateau tournait dessous, la reprise est franche. */
    private volatile boolean releasedInPlay;
    public void endScrub() {
        releasedInPlay = mode == PLAY;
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

    // ---- suivi du doigt (fil audio) ----
    /** Rappel vers la position visée et lissage de la vitesse : ensemble, un arrêt en 15 ms sans clic. */
    private static final double FOLLOW = 1 / (0.006 * SR), FOLLOW_S = 1 - Math.exp(-1 / (0.0015 * SR));
    private static final float GATE = (float) (1 - Math.exp(-1 / (0.001 * SR)));
    /** Distance parcourue pendant cet arrêt, en trames à ×1. */
    private static final double STOP = 0.003 * SR;
    /** Reprise au lâcher : 98 % de la vitesse en 60 ms, quelle que soit la molette Moteur. */
    private static final double RESUME = 1 - Math.exp(-1 / (0.0153 * SR));
    /** Mouvements plus espacés que ça : le doigt s'était arrêté. */
    private static final double AIM_GAP = 25e6;
    /** Retard de lecture du geste (ns) : juste assez pour relier deux positions du doigt ; ajusté à la cadence de l'écran. */
    private double aimLag = 24e6;
    /** Tampon de sortie pendant un geste (trames) ; il grandit si l'appareil ne suit pas. */
    private int scrubBuf = 1024;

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
        final int fullBuf = at.getBufferSizeInFrames();
        boolean held = false, quick = false;
        int quickMode = IDLE, heldBlocks = 0, dry = 0;
        // geste : position visée (aim) relue dans l'historique du doigt, à une heure lissée (now) car les blocs partent par rafales
        int from = 0, seen = 0;
        double aim = 0, aimStep = 0, off = 0, now = 0, late = 0;
        final double blockNs = 1e9 * N / SR;
        float gate = 0;
        double grip = 0;      // 0 : lecture normale, exactement ; 1 : disque en main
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
            boolean scrub = scrubbing;      // avant aimCount, lui-même avant seekReq
            int aims = aimCount;
            double sr = seekReq;
            boolean jump = !Double.isNaN(sr);
            if (jump) { p = sr; seekReq = Double.NaN; }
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
            // butée : la dernière trame lisible (un placement au-delà attend ses données sur place)
            double lim = Math.max(0, avail - 3);
            double ahead = clock() - now;
            if (ahead > 20e6 || ahead < -60e6) now += ahead; else now += ahead * 0.03;
            now += blockNs;     // heure de la fin de ce bloc
            if (scrub) {
                if (!held || jump) {
                    from = jump ? aims : aimFrom;
                    aim = jump ? sr : aimPos[from % AIMS];
                    // le disque s'arrête un peu après l'endroit où le doigt l'a pris, sans revenir en arrière
                    off = jump ? 0 : Math.max(-SR * 0.05, Math.min(SR * 0.05, p + rate * STOP - aim));
                    seen = aims;
                }
                int last = aims - 1;
                if (aims != seen) {
                    // retard qu'il aurait fallu pour ne pas attendre ce mouvement
                    int b = seen - 1;
                    if (b >= from && aims - b < AIMS && aimNs[(b + 1) % AIMS] - aimNs[b % AIMS] < AIM_GAP)
                        aimLag = Math.min(45e6, late + 1e6 > aimLag ? aimLag + (late + 1e6 - aimLag) * 0.5 : Math.max(4e6, aimLag - 2e4));
                    seen = aims;
                }
                if (last >= from) late = now - aimNs[last % AIMS];
                // position du doigt à cette heure, entre les deux mouvements qui l'encadrent
                double when = now - aimLag, to = aim;
                int i = last;
                while (i >= from && last - i < AIMS - 4 && aimNs[i % AIMS] > when) i--;
                if (i >= from) {
                    to = aimPos[i % AIMS];
                    if (i < last) {
                        long t1 = aimNs[(i + 1) % AIMS];
                        double t0 = Math.max(aimNs[i % AIMS], t1 - AIM_GAP);
                        if (when > t0) to += (aimPos[(i + 1) % AIMS] - to) * (when - t0) / (t1 - t0);
                    }
                }
                if (to > avail) lim = to; else if (to > lim) to = lim;
                aimStep = (to - aim) / N;
                if (!held) { at.setBufferSizeInFrames(Math.min(scrubBuf, fullBuf)); heldBlocks = 0; }
                else if (scrubBuf < fullBuf && (++heldBlocks & 7) == 0) {
                    // la sortie manque de son pendant le geste : tampon plus grand (les premiers blocs ne comptent pas)
                    int u = at.getUnderrunCount();
                    if (heldBlocks > 16 && u > dry) { scrubBuf = Math.min(fullBuf, scrubBuf + 512); at.setBufferSizeInFrames(scrubBuf); }
                    dry = u;
                }
            } else if (held) {
                at.setBufferSizeInFrames(fullBuf);
                quick = releasedInPlay == (m == PLAY);
                quickMode = m;
            }
            held = scrub;
            if (quick && (scrub || m != quickMode || Math.abs(rate - (m == PLAY ? reverse ? -speed : speed : 0)) < 0.001)) quick = false;
            for (int k = 0; k < N; k++) {
                fr[0] = 0; fr[1] = 0;
                double target, smooth;
                if (scrub) {
                    double v = aimStep;
                    aim += v;
                    off -= off * Math.abs(rate) * (4.0 / SR);     // l'écart de l'arrêt se résorbe en tournant
                    double goal = aim + off;
                    if (goal < 0) { goal = 0; v = 0; } else if (goal > lim) { goal = lim; v = 0; }
                    target = Math.max(-16, Math.min(16, v + (goal - p) * FOLLOW));
                    // le disque ralentit juste avant la butée au lieu de la heurter (pas de clic)
                    target = Math.max(-p * FOLLOW, Math.min((lim - p) * FOLLOW, target));
                    smooth = FOLLOW_S;
                    if (grip < 1) grip = Math.min(1, grip + 1 / (0.002 * SR));
                } else if (m == PLAY) {
                    target = reverse ? -speed : speed;
                    smooth = quick ? RESUME : Math.abs(rate) < Math.abs(target) ? aStart : 0.003;
                } else {
                    target = 0;
                    smooth = quick ? FOLLOW_S : aStop;
                }
                if (!scrub && grip > 0) grip = Math.max(0, grip - 1 / (0.04 * SR));
                rate += (target - rate) * smooth;
                double mod = fx.rateMod(fp);
                if (disc) mod += vinyl.warp();
                double step = 0;        // avance réelle de la tête
                float moving = (float) Math.min(1.0, Math.abs(rate) * (3.0 + 5.0 * grip));   // au doigt, on entend plus lent
                if (grip > 0) moving = gate += (moving - gate) * GATE; else gate = moving;   // départ brusque : pas de clic
                // au doigt, la vitesse passe par zéro à chaque changement de sens alors que le son n'est pas éteint : pas de trou
                if (t != null && (Math.abs(rate) > 1e-5 || grip > 0 && moving > 1e-5f)) {
                    if (!done && rate > 0 && p + 2 >= avail) {
                        starve = true;                  // le flux n'a pas encore livré la suite
                    } else {
                        // geste très rapide : la musique baisse au lieu de siffler
                        float gain = Math.abs(rate) > 8 ? (float) (vol * moving * 8 / Math.abs(rate)) : vol * moving;
                        if (grip > 0 && Math.abs(rate) > 1) t.mixWide(p, 1 + (Math.abs(rate) - 1) * grip, gain, gain, fr);
                        else t.mixInto(p, gain, gain, fr);
                        step = scrub ? rate : rate * mod;
                        p += step;
                        if (p < 0) {
                            p = 0;
                            step = 0;
                            if (!scrub) rate = 0;
                            // lecture à l'envers arrivée au début : pause propre (bouton et notification à jour)
                            if (m == PLAY && !scrub && reverse) { mode = m = IDLE; hitStart = true; }
                        }
                        if (scrub && p > lim) { p = lim; step = 0; }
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
