package com.spin.player;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Le lecteur : file d'attente, aléatoire, répétition, chargement des morceaux et préparation
 * du suivant pour un enchaînement sans blanc. Il vit tant que l'app tourne, écran ouvert
 * ou non (le service de lecture le garde en vie en arrière-plan).
 */
final class Player implements AudioEngine.Listener {
    static final int REPEAT_OFF = 0, REPEAT_ALL = 1, REPEAT_ONE = 2;
    private static Player inst;

    static synchronized Player init(Context c) {
        if (inst == null) inst = new Player(c.getApplicationContext());
        return inst;
    }

    /** Toujours appelé après init (l'activité ou le service l'initialisent). */
    static Player get() { return inst; }

    final Context app;
    final AudioEngine engine;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final List<Track> queue = new ArrayList<>();
    private List<Track> original;          // ordre d'origine quand l'aléatoire est actif
    private int index = -1;
    boolean shuffle;
    int repeat = REPEAT_OFF;
    private Tape cur, nxt;
    private int nxtIndex = -1;
    private Decoder curDec, nxtDec;
    private static int serial = 0;
    private int failures = 0;
    /** Position demandée au chargement (trames) : gardée pour réessayer si rien n'est arrivé. */
    private double startAt;

    /** Pochette du morceau en cours (ou null). */
    volatile Bitmap cover;
    /** Pochette floutée pour le fond, et couleur d'accent qu'on en tire (0 = aucune). */
    volatile Bitmap backdrop;
    volatile int coverAccent;
    /** Les trois couleurs de la pochette (principale, secondaire, tertiaire), ou null. */
    volatile int[] palette;
    /** Incrémenté à chaque changement de morceau ou de file : l'interface se redessine. */
    volatile int version;
    /** Dernier message d'erreur à afficher, puis remis à null par l'interface. */
    volatile String message;
    /** Tâche longue en cours (scan, mise à jour), affichée sur l'écran ; null sinon. */
    volatile String busy;
    /** DJ en cours (DJ.LIGNEE…), -1 si aucun : la file s'allonge toute seule. */
    volatile int dj = -1;
    private Track djSeed;
    /** La file est finie (dernier morceau joué sans répétition, ou début atteint à l'envers) : le lecteur est en pause. */
    volatile boolean ended;
    /** Compte les morceaux sautés d'eux-mêmes après une erreur : l'interface le signale brièvement. */
    volatile int skipped;
    /** Cause (Tape.FAIL_…) du dernier morceau sauté de lui-même. */
    volatile int skippedFail;
    /** Bande dont le flux n'arrivait plus : le service a mis en pause (voiture reliée) ; null sinon. */
    volatile Tape slow;

    private Player(Context c) {
        app = c;
        File[] old = c.getCacheDir().listFiles((dir, name) -> name.startsWith("tape"));
        if (old != null) for (File f : old) //noinspection ResultOfMethodCallIgnored
            f.delete();
        engine = new AudioEngine(this);
        AudioEngine.shared = engine;
        loadSettings();
        restore();
    }

    // ---------- accès ----------
    synchronized List<Track> queue() { return new ArrayList<>(queue); }
    synchronized int index() { return index; }
    synchronized Track current() { return index >= 0 && index < queue.size() ? queue.get(index) : null; }
    boolean playing() { return engine.mode == AudioEngine.PLAY; }

    /** Morceau qui suivra dans l'ordre réel (aléatoire et DJ compris) ; null en fin de file ou en « Répéter ce morceau ». */
    synchronized Track upNext() {
        if (ended || index < 0 || index >= queue.size() || repeat == REPEAT_ONE) return null;
        int n = index + 1;
        if (n < queue.size()) return queue.get(n);
        return repeat == REPEAT_ALL ? queue.get(0) : null;
    }

    // ---------- DJ ----------
    /** Lance un DJ : à partir de seed (null = au hasard), puis la file se prolonge toute seule. */
    synchronized void startDj(int mode, Track seed) {
        List<Track> first = new ArrayList<>();
        // Faces B et Nouveautés : le premier morceau vient aussi de leur groupe
        boolean filtered = mode == DJ.FACES_B || mode == DJ.NOUVEAUTES;
        if (seed == null && !filtered) {
            List<Track> all = Library.everything(app);
            if (!all.isEmpty()) seed = all.get((int) (Math.random() * all.size()));
        }
        if (seed != null) first.add(seed);
        first.addAll(DJ.pick(app, mode, seed, first, 6 - first.size()));
        if (first.isEmpty()) { message = "La bibliothèque est vide"; return; }
        queue.clear();
        queue.addAll(first);
        original = null;
        shuffle = false;
        djSeed = first.get(0);
        dj = mode;
        load(0, true, 0);
    }

    synchronized void stopDj() { dj = -1; version++; save(); }

    /** Garde toujours quelques morceaux d'avance quand un DJ joue. */
    private void djExtend() {
        if (dj < 0 || queue.isEmpty() || queue.size() - index > 3) return;
        List<Track> recent = new ArrayList<>(queue.subList(Math.max(0, queue.size() - 30), queue.size()));
        Track ref = dj == DJ.PLONGEE && djSeed != null ? djSeed : queue.get(queue.size() - 1);
        List<Track> more = DJ.pick(app, dj, ref, recent, 5);
        if (more.isEmpty()) return;
        queue.addAll(more);
        // le DJ ne garde qu'un historique raisonnable derrière lui
        while (index > 40) { queue.remove(0); index--; }
    }

    // ---------- commandes ----------
    /** Remplace la file et lance la lecture à start (aléatoire : mélange tout). */
    synchronized void playList(List<Track> list, int start, boolean shuffleAll) {
        if (list.isEmpty()) return;
        dj = -1; // un album choisi à la main arrête le DJ
        queue.clear();
        queue.addAll(list);
        original = null;
        shuffle = false;
        if (shuffleAll) {
            Track first = list.get(start >= 0 ? start : (int) (Math.random() * list.size()));
            setShuffleLocked(true, first);
            load(0, true, 0);
        } else {
            load(Math.max(0, start), true, 0);
        }
    }

    /** Lit ce morceau tout de suite, juste après celui en cours dans la file. */
    synchronized void playNow(Track t) {
        if (queue.isEmpty()) { queue.add(t); load(0, true, 0); return; }
        queue.add(index + 1, t);
        if (original != null) original.add(t);
        load(index + 1, true, 0);
    }

    synchronized void playNext(Track t) {
        queue.add(Math.min(queue.size(), index + 1), t);
        if (original != null) original.add(t);
        if (queue.size() == 1) load(0, false, 0);
        changed();
    }

    /** Plusieurs morceaux juste après celui en cours, dans leur ordre (album, artiste, liste). */
    synchronized void playNext(List<Track> l) {
        if (l.isEmpty()) return;
        boolean was = queue.isEmpty();
        queue.addAll(Math.min(queue.size(), index + 1), l);
        if (original != null) original.addAll(l);
        if (was) load(0, false, 0);
        changed();
    }

    synchronized void enqueue(Track t) {
        queue.add(t);
        if (original != null) original.add(t);
        if (queue.size() == 1) load(0, false, 0);
        changed();
    }

    synchronized void removeAt(int i) {
        if (i < 0 || i >= queue.size()) return;
        Track t = queue.remove(i);
        if (original != null) original.remove(t);
        if (i < index) index--;
        else if (i == index) {
            if (queue.isEmpty()) { stopAll(); index = -1; engine.load(null, 0); if (cur != null) cur.discard(); cur = null; cover = null; backdrop = null; coverKey = null; version++; save(); return; }
            load(Math.min(index, queue.size() - 1), playing(), 0);
            return;
        }
        changed();
    }

    synchronized void clearQueue() {
        stopAll();
        queue.clear();
        original = null;
        index = -1;
        engine.load(null, 0);
        if (cur != null) cur.discard();
        cur = null;
        cover = null;
        backdrop = null;
        coverKey = null;
        version++;
        save();
    }

    synchronized void jump(int i) { if (i >= 0 && i < queue.size()) load(i, true, 0); }

    void toggle() {
        if (playing()) { engine.mode = AudioEngine.IDLE; engine.forgetWant(); save(); }
        else play();
    }

    /** Fin de la file : la relire depuis son premier morceau (aléatoire et répétition gardés). */
    synchronized void replay() {
        if (queue.isEmpty()) return;
        failures = 0;
        load(0, true, 0);
    }

    /** Après une erreur : relance le même morceau, à la même position. */
    synchronized void retry() {
        if (current() == null) return;
        failures = 0;
        autoSkipping = false;
        load(index, true, cur != null && cur.error != null && startAt > cur.decoded ? startAt : engine.pos);
    }

    /** Mis en pause faute de données, et rien n'est arrivé depuis (ou le flux a fini par échouer) : à redemander. */
    synchronized boolean stuck() {
        return cur != null && cur == slow && (cur.error != null || !cur.done && cur.decoded <= engine.pos + AudioEngine.SR);
    }

    /** Charge le morceau retrouvé au démarrage, en pause à sa position, si ce n'est pas déjà fait. */
    synchronized void ready() { if (cur == null && current() != null) load(index, false, engine.pos); }

    synchronized void play() {
        ended = false;
        ready();
        if (cur == null) { if (!queue.isEmpty()) load(Math.max(0, index), true, 0); return; }
        if (stuck()) { retry(); return; }
        if (cur.error != null) { load(index, true, 0); return; }
        engine.play();
    }

    synchronized void next() {
        if (queue.isEmpty()) return;
        int n = index + 1;
        if (n >= queue.size()) { if (repeat == REPEAT_OFF) { engine.mode = AudioEngine.IDLE; ended = true; version++; return; } n = 0; }
        load(n, true, 0);
    }

    /** Au-delà de 3 s, revient au début du morceau ; sinon morceau précédent. */
    synchronized void prev() {
        if (queue.isEmpty()) return;
        if (engine.pos > 3 * AudioEngine.SR || index == 0 && repeat == REPEAT_OFF) { engine.seek(0); return; }
        int p = index - 1;
        if (p < 0) p = queue.size() - 1;
        load(p, true, 0);
    }

    synchronized void setShuffle(boolean on) {
        Track c = current();
        setShuffleLocked(on, c);
        index = c == null ? (queue.isEmpty() ? -1 : 0) : queue.indexOf(c);
        invalidateNext();
        changed();
    }

    private void setShuffleLocked(boolean on, Track first) {
        if (on == shuffle) return;
        shuffle = on;
        if (on) {
            original = new ArrayList<>(queue);
            List<Track> rest = new ArrayList<>(queue);
            if (first != null) rest.remove(first);
            Collections.shuffle(rest);
            queue.clear();
            if (first != null) queue.add(first);
            queue.addAll(rest);
        } else if (original != null) {
            queue.clear();
            queue.addAll(original);
            original = null;
        }
    }

    synchronized void cycleRepeat() {
        repeat = (repeat + 1) % 3;
        invalidateNext();
        changed();
    }

    private void stopAll() {
        engine.mode = AudioEngine.IDLE;
        if (curDec != null) curDec.cancel();
        if (nxtDec != null) nxtDec.cancel();
        curDec = nxtDec = null;
        if (nxt != null) nxt.discard();
        nxt = null;
        nxtIndex = -1;
        engine.setNext(null);
    }

    // ---------- chargement ----------
    /** Un fichier neuf par morceau : jamais tronqué pendant qu'un fil s'en sert encore. */
    private File newFile() { return new File(app.getCacheDir(), "tape" + (++serial) + ".pcm"); }

    private void load(int i, boolean autoplay, double startFrames) {
        stopAll();
        if (i < 0 || i >= queue.size()) return;
        index = i;
        ended = false;
        slow = null;
        startAt = startFrames;
        Track t = queue.get(i);
        Tape old = cur;
        try {
            cur = new Tape(t, newFile(), (int) (t.durationMs * AudioEngine.SR / 1000));
        } catch (IOException e) {
            message = "Mémoire de stockage pleine ?";
            return;
        }
        engine.load(cur, startFrames);
        if (old != null) old.discard();
        String u = url(t);
        cur.offline = t.kind != Track.LOCAL && u != null && u.startsWith("file:");
        curDec = new Decoder(app, cur, u, headers(t), () -> h.post(this::afterDecode));
        curDec.start();
        if (autoplay) engine.play();
        else engine.mode = AudioEngine.IDLE;
        loadCover(t);
        if (autoplay) History.record(app, t);
        djExtend();
        version++;
        save();
    }

    private String url(Track t) {
        java.io.File off = t.kind != Track.LOCAL ? Downloads.file(app, t) : null;
        if (off != null && off.exists()) return Uri.fromFile(off).toString(); // téléchargé : sans réseau
        if (t.kind == Track.JELLYFIN) return Jellyfin.streamUrl(app, t);
        if (t.kind == Track.PLEX) return Plex.streamUrl(app, t);
        return t.ref;
    }

    private Map<String, String> headers(Track t) {
        if (t.kind == Track.JELLYFIN) return Jellyfin.headers(app);
        if (t.kind != Track.LOCAL && Downloads.has(app, t)) return null;
        if (t.kind == Track.PLEX) return Plex.headers(app);
        return null;
    }

    /** Fin d'un décodage : erreur → morceau suivant ; sinon préparer le suivant. */
    private synchronized void afterDecode() {
        Tape c = cur;
        if (c == null) return;
        if (c.error != null && c.done) {
            // pas de toast : le lecteur affiche un bandeau d'erreur clair (le détail technique est au journal)
            boolean wasPlaying = engine.mode == AudioEngine.PLAY || autoSkipping;
            // réseau, serveur ou session en cause : les morceaux suivants échoueraient pareil, on s'arrête sur le bandeau
            boolean sourceDown = c.fail == Tape.FAIL_OFFLINE || c.fail == Tape.FAIL_UNREACHABLE || c.fail == Tape.FAIL_EXPIRED;
            if (!sourceDown && ++failures < Math.max(3, queue.size()) && wasPlaying && index + 1 < queue.size()) {
                autoSkipping = true;
                skippedFail = c.fail;
                skipped++;
                load(index + 1, true, 0);
            } else {
                engine.mode = AudioEngine.IDLE;
                autoSkipping = false;
            }
            return;
        }
        if (c.done) { failures = 0; autoSkipping = false; }
        prefetch();
    }

    private boolean autoSkipping;

    private int nextIndex() {
        if (repeat == REPEAT_ONE) return index;
        int n = index + 1;
        if (n < queue.size()) return n;
        return repeat == REPEAT_ALL && !queue.isEmpty() ? 0 : -1;
    }

    private void prefetch() {
        if (cur == null || !cur.done || cur.error != null || nxt != null) return;
        int n = nextIndex();
        if (n < 0) return;
        Track t = queue.get(n);
        try {
            nxt = new Tape(t, newFile(), (int) (t.durationMs * AudioEngine.SR / 1000));
        } catch (IOException e) {
            nxt = null;
            return;
        }
        nxtIndex = n;
        final Tape mine = nxt;
        String u = url(t);
        nxt.offline = t.kind != Track.LOCAL && u != null && u.startsWith("file:");
        nxtDec = new Decoder(app, nxt, u, headers(t), () -> h.post(() -> {
            synchronized (Player.this) { if (nxt == mine && mine.error == null) engine.setNext(mine); }
        }));
        nxtDec.start();
        // prêt dès qu'une demi-seconde est décodée : le moteur l'accepte à ce moment-là
        engine.setNext(nxt);
    }

    private void invalidateNext() {
        if (nxtDec != null) nxtDec.cancel();
        nxtDec = null;
        engine.setNext(null);
        if (nxt != null) nxt.discard();
        nxt = null;
        nxtIndex = -1;
        prefetch();
    }

    // ---------- rappels du moteur (thread audio) ----------
    @Override
    public void onAdvanced(Tape now) {
        h.post(() -> {
            synchronized (Player.this) {
                if (now != nxt) return;
                Tape old = cur;
                cur = now;
                curDec = nxtDec;
                nxtDec = null;
                nxt = null;
                if (old != null && old != now) old.discard();
                index = nxtIndex >= 0 ? nxtIndex : index;
                nxtIndex = -1;
                loadCover(now.track);
                History.record(app, now.track);
                djExtend();
                version++;
                save();
                prefetch(); // si déjà décodé ; sinon afterDecode s'en chargera
            }
        });
    }

    @Override
    public void onEnded() {
        final Tape was = engine.tape();
        h.post(() -> {
            synchronized (Player.this) {
                if (was != cur) return; // un autre morceau a été lancé entre-temps
                if (was != null && was.error != null) {
                    // pas une vraie fin mais un échec : même traitement (saut ou arrêt), que le moteur ou le décodeur parle en premier
                    autoSkipping = true;
                    afterDecode();
                    return;
                }
                int n = nextIndex();
                if (n >= 0 && n != index || repeat == REPEAT_ONE) load(n, true, 0);
                else { engine.seek(0); ended = n < 0; version++; save(); }
            }
        });
    }

    private synchronized void changed() {
        version++;
        save();
    }

    // ---------- pochette ----------
    private String coverKey;

    private static String albumKey(Track t) {
        return t.kind + ":" + (t.albumRef != null ? t.albumRef : "") + ":" + (t.album != null ? t.album : t.ref);
    }

    private void loadCover(Track t) {
        String key = albumKey(t);
        // même album que le morceau précédent : on garde la pochette, pas de clignotement
        if (key.equals(coverKey) && cover != null) { version++; return; }
        coverKey = key;
        // l'ancienne pochette reste jusqu'à l'arrivée de la nouvelle : pas de clignotement
        ++version;
        new Thread(() -> {
            Bitmap b = null;
            try {
                java.io.File offCover = t.kind != Track.LOCAL ? Downloads.cover(app, t) : null;
                if (offCover != null && offCover.exists()) b = decode(java.nio.file.Files.readAllBytes(offCover.toPath()));
                else if (t.kind == Track.JELLYFIN) {
                    byte[] d = null;
                    try { d = Jellyfin.fetch(app, Jellyfin.imageUrl(app, t.albumRef != null ? t.albumRef : t.ref, 600)); }
                    catch (IOException e) { d = Jellyfin.fetch(app, Jellyfin.imageUrl(app, t.ref, 600)); }
                    b = decode(d);
                } else if (t.kind == Track.PLEX) {
                    if (t.albumRef != null) b = decode(Plex.fetch(app, Plex.imageUrl(app, t.albumRef, 600)));
                } else {
                    MediaMetadataRetriever r = new MediaMetadataRetriever();
                    try { r.setDataSource(app, Uri.parse(t.ref)); b = decode(r.getEmbeddedPicture()); }
                    finally { try { r.release(); } catch (Exception ignored) {} }
                }
            } catch (Exception ignored) {}
            final Bitmap fb = b;
            final Bitmap blur = b != null ? Art.blurred(b) : null;
            final int[] pal = b != null ? Art.palette(b) : null;
            final int acc = pal != null ? pal[0] : 0;
            h.post(() -> {
                if (current() == t && key.equals(coverKey)) { cover = fb; backdrop = blur; coverAccent = acc; palette = pal; Style.coverPalette = pal; version++; }
            });
        }, "spin-cover").start();
    }

    private static Bitmap decode(byte[] d) {
        if (d == null) return null;
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(d, 0, d.length, o);
        int s = 1;
        while (Math.max(o.outWidth, o.outHeight) / (s * 2) >= 512) s *= 2;
        o = new BitmapFactory.Options();
        o.inSampleSize = s;
        return BitmapFactory.decodeByteArray(d, 0, d.length, o);
    }

    // ---------- sauvegarde ----------
    private SharedPreferences sp() { return app.getSharedPreferences("spin", Context.MODE_PRIVATE); }

    synchronized void save() {
        JSONArray a = new JSONArray();
        for (int i = 0; i < queue.size() && i < 5000; i++) a.put(queue.get(i).toJson());
        sp().edit().putString("queue", a.toString()).putInt("index", index)
                .putLong("pos", (long) engine.pos).putBoolean("shuffle", shuffle).putInt("repeat", repeat).putInt("dj", dj).apply();
    }

    /** Retrouve la file, le morceau et sa position, sans rien charger : voir ready(). */
    private void restore() {
        SharedPreferences p = sp();
        try {
            JSONArray a = new JSONArray(p.getString("queue", "[]"));
            for (int i = 0; i < a.length(); i++) queue.add(Track.fromJson(a.getJSONObject(i)));
        } catch (Exception ignored) {}
        shuffle = p.getBoolean("shuffle", false);
        repeat = p.getInt("repeat", REPEAT_OFF);
        dj = p.getInt("dj", -1);
        int i = p.getInt("index", -1);
        if (i >= 0 && i < queue.size()) { index = i; engine.seek(p.getLong("pos", 0)); }
    }

    void loadSettings() {
        SharedPreferences p = sp();
        engine.fxWow = p.getFloat("fxWow", 0);
        engine.fxFlutter = p.getFloat("fxFlutter", 0);
        engine.fxSat = p.getFloat("fxSat", 0);
        engine.fxHiss = p.getFloat("fxHiss", 0);
        engine.fxLofi = p.getFloat("fxLofi", 0);
        engine.fxCrackle = p.getFloat("fxCrackle", 0);
        engine.fxMotor = p.getFloat("fxMotor", 0.05f);
        engine.meca = p.getFloat("meca", 0.25f);
        if (p.contains("fxDisc")) { engine.fxDisc = p.getInt("fxDisc", Vinyl.LP33); return; }
        // une seule fois : réglages d'avant le son de disque
        float[] v = {engine.fxWow, engine.fxFlutter, engine.fxSat, engine.fxHiss, engine.fxLofi, engine.fxMotor, engine.fxCrackle};
        engine.fxDisc = Presets.migrate(v);
        engine.fxWow = v[0]; engine.fxFlutter = v[1]; engine.fxSat = v[2]; engine.fxHiss = v[3];
        engine.fxLofi = v[4]; engine.fxMotor = v[5]; engine.fxCrackle = v[6];
        saveSettings();
    }

    void saveSettings() {
        sp().edit().putFloat("fxWow", engine.fxWow).putFloat("fxFlutter", engine.fxFlutter)
                .putFloat("fxSat", engine.fxSat).putFloat("fxHiss", engine.fxHiss).putFloat("fxLofi", engine.fxLofi).putFloat("fxCrackle", engine.fxCrackle)
                .putFloat("fxMotor", engine.fxMotor).putFloat("meca", engine.meca)
                .putInt("fxDisc", engine.fxDisc).apply();
    }
}
