package com.spin.player;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.graphics.drawable.Icon;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.MediaDescription;
import android.media.browse.MediaBrowser;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.MediaStore;
import android.service.media.MediaBrowserService;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Supplier;

/**
 * Service de lecture : tourne dès que la musique joue, écran ouvert ou non.
 * Notification avec précédent / lecture-pause / suivant, écran verrouillé, boutons des
 * écouteurs, pause quand on débranche le casque ou qu'une autre app prend le son.
 * C'est aussi lui qu'Android Auto vient voir : il lui donne la bibliothèque (CarCatalog) et
 * obéit à ses commandes, même si l'écran de Spin n'a jamais été ouvert.
 */
public class PlaybackService extends MediaBrowserService {
    static final String ACTION_START = "com.spin.player.START";
    static final String ACTION_TOGGLE = "com.spin.player.TOGGLE";
    static final String ACTION_NEXT = "com.spin.player.NEXT";
    static final String ACTION_PREV = "com.spin.player.PREV";
    static final String ACTION_STOP = "com.spin.player.STOP";
    /** « Mets X sur Spin » reçu par l'écran du téléphone. */
    static final String ACTION_SEARCH = "com.spin.player.SEARCH";
    /** Preuve qu'une commande vient de Spin : le service est ouvert aux autres apps, ses commandes non. */
    private static final String EXTRA_KEY = "key";
    private static final String EXTRA_QUERY = "query", EXTRA_DETAILS = "details";
    /** Démarré pour de bon (lecture ou pause récente) ; faux si la voiture est seulement liée au service. */
    static volatile boolean running;
    private static final String CHANNEL = "playback";
    private static final int NOTIF_ID = 1;

    private final Handler h = new Handler(Looper.getMainLooper());
    private Player player;
    private MediaSession session;
    private AudioManager am;
    private AudioFocusRequest focus;
    private boolean noisyRegistered, foreground, pausedByFocus;
    private int lastMode = -1, lastVersion = -1;
    private long idleSince, lastPosMs, lastPosAt;
    // voiture
    private final ExecutorService bg = Executors.newSingleThreadExecutor(r -> new Thread(r, "spin-car"));
    private CarLink link;
    /** car : une voiture est vraiment reliée ; bound : une app (Android Auto, Bluetooth…) est liée au service. */
    private boolean car, bound;
    /**
     * Message pour l'écran de la voiture, effacé à l'action suivante, au changement de morceau ou après 10 s de
     * lecture ; bloquant : remplace l'état de lecture.
     */
    private String carMessage;
    private boolean carBlocking;
    /** Bande en place quand le message a été dit, et depuis quand la musique joue avec lui. */
    private Tape messageTape;
    private long messageSince;
    /** Numéro de la dernière commande : une préparation plus ancienne est abandonnée. */
    private int request;
    private static final String LIKE = "like", SHUFFLE = "shuffle", REPEAT = "repeat";
    private static final long SLOW_MS = 15_000, MESSAGE_MS = 10_000;
    /** Seulement sur le fil bg. */
    private CarCatalog catalog;
    /** Pages déjà envoyées et leur empreinte (fil bg seulement). */
    private final Map<String, Integer> served = new HashMap<>();
    /** État de la bibliothèque à la dernière comparaison de ces pages. */
    private int seenLibrary, seenHistory, seenLikes, lastLikes;
    private long seenAt;
    private boolean looking;
    /** Liste de serveur qu'on attend (null : aucune), et s'il faut reprendre l'ancien morceau si rien d'autre n'est lancé. */
    private Playlists.Pl waiting;
    private boolean wasPlaying;
    /** Bande dont l'échec a déjà été dit. */
    private Tape toldTape;
    /** Chargement en cours : bande, trames reçues, et depuis quand rien n'arrive. */
    private Tape loadingTape;
    private int loadingFrames;
    private long loadingSince;
    private boolean lastLoading, lastEnded;
    /** Partie de la file montrée en voiture : morceaux, numéros stables, et place du premier dans la file. */
    private List<Track> shown = new ArrayList<>();
    private long[] shownIds = new long[0];
    private int shownFrom;
    private long nextId = 1;

    /** Faux si Android refuse le démarrage. */
    static boolean start(Context c) {
        Intent i = command(c, ACTION_START);
        try {
            if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i);
            else c.startService(i);
            return true;
        } catch (Exception ignored) {
            // démarrage refusé en arrière-plan : l'app relance au prochain appui sur ▶
            return false;
        }
    }

    private static Intent command(Context c, String action) {
        return new Intent(c, PlaybackService.class).setAction(action).putExtra(EXTRA_KEY, key(c));
    }

    /** Demande à la voix reçue par l'écran ; seuls les textes utiles des précisions sont repris. */
    static void search(Context c, String query, Bundle details) {
        Bundle d = new Bundle();
        for (String k : new String[]{MediaStore.EXTRA_MEDIA_FOCUS, MediaStore.EXTRA_MEDIA_ARTIST, MediaStore.EXTRA_MEDIA_ALBUM,
                MediaStore.EXTRA_MEDIA_TITLE, MediaStore.EXTRA_MEDIA_GENRE, MediaStore.EXTRA_MEDIA_PLAYLIST})
            if (details != null) d.putString(k, details.getString(k));
        try {
            c.startForegroundService(command(c, ACTION_SEARCH).putExtra(EXTRA_QUERY, query).putExtra(EXTRA_DETAILS, d));
        } catch (IllegalStateException ignored) {} // démarrage refusé en arrière-plan
    }

    /** Clé tirée au hasard une fois et gardée : une notification survit à l'app, ses boutons doivent marcher encore. */
    private static synchronized String key(Context c) {
        String k = Jellyfin.sp(c).getString("serviceKey", null);
        if (k == null) Jellyfin.sp(c).edit().putString("serviceKey", k = UUID.randomUUID().toString()).apply();
        return k;
    }

    private boolean fromSpin(Intent i) {
        try { return i != null && key(this).equals(i.getStringExtra(EXTRA_KEY)); }
        catch (RuntimeException e) { return false; } // contenu illisible envoyé par une autre app
    }

    private final Runnable watch = new Runnable() {
        @Override public void run() {
            AudioEngine e = player.engine;
            // position annoncée à l'écran verrouillé : on la recale après un saut ou la bobine
            long expect = lastPosMs + (e.mode == AudioEngine.PLAY && !lastLoading ? (long) ((System.currentTimeMillis() - lastPosAt) * e.speed * (e.reverse ? -1 : 1)) : 0);
            long actual = (long) (e.pos * 1000 / AudioEngine.SR);
            if (car) watchCar();
            if (e.mode != lastMode || player.version != lastVersion || Math.abs(actual - expect) > 1500) refresh();
            if (e.mode == AudioEngine.PLAY) idleSince = 0;
            else if (idleSince == 0) idleSince = System.currentTimeMillis();
            // en pause depuis 10 min, app fermée : on rend la main au système
            if (running && idleSince != 0 && !MainActivity.visible && System.currentTimeMillis() - idleSince > 10 * 60_000L) {
                stopAll(); // relance lui-même la surveillance si une app reste liée
                return;
            }
            // une app liée sans voiture ni lecture n'a pas besoin de mieux
            h.postDelayed(this, running || car ? 500 : 2000);
        }
    };

    private final BroadcastReceiver noisy = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { silence(); }
    };

    private final AudioManager.OnAudioFocusChangeListener focusListener = change -> {
        if (change == AudioManager.AUDIOFOCUS_LOSS) silence();
        else if (change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
            // l'ancien morceau, coupé le temps d'une attente, repartira lui aussi au retour du son
            if (player.playing() || wasPlaying) { pausedByFocus = true; wasPlaying = false; pause(); }
        } else if (change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK) {
            player.engine.volume = 0.3f;
        } else if (change == AudioManager.AUDIOFOCUS_GAIN) {
            player.engine.volume = 1f;
            if (pausedByFocus) {
                pausedByFocus = false;
                if (waiting != null) wasPlaying = true; // la liste attendue passe d'abord
                else player.play();
                refresh();
            }
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        player = Player.init(this);
        am = (AudioManager) getSystemService(AUDIO_SERVICE);
        NotificationManager nm = getSystemService(NotificationManager.class);
        NotificationChannel ch = new NotificationChannel(CHANNEL, "Lecture", NotificationManager.IMPORTANCE_LOW);
        ch.setShowBadge(false);
        nm.createNotificationChannel(ch);

        session = new MediaSession(this, "Spin");
        session.setCallback(new MediaSession.Callback() {
            @Override public boolean onMediaButtonEvent(Intent i) {
                // seulement lié, sans voiture : les écouteurs ne relancent pas Spin (comme quand le service est arrêté)
                return !running && !car || super.onMediaButtonEvent(i);
            }
            @Override public void onPlay() { begin(); if (car) resume(); else play(); }
            @Override public void onPause() { begin(); silence(); }
            @Override public void onSkipToNext() { begin(); player.next(); refresh(); }
            @Override public void onSkipToPrevious() { begin(); player.prev(); refresh(); }
            @Override public void onStop() { begin(); stopAll(); }
            @Override public void onSeekTo(long ms) {
                choose();
                player.engine.seek(ms * AudioEngine.SR / 1000.0);
                if (wasPlaying) play(); else refresh();
            }
            @Override public void onPlayFromMediaId(String id, Bundle extras) {
                choose();
                prepare(() -> catalog.choice(id), () -> catalog.gone(id), false);
            }
            @Override public void onPlayFromSearch(String query, Bundle extras) {
                choose();
                search(query, extras, false);
            }
            @Override public void onSkipToQueueItem(long id) {
                choose();
                for (int i = 0; i < shownIds.length; i++) {
                    if (shownIds[i] != id) continue;
                    int at = CarLogic.locate(player.queue(), shown.get(i), shownFrom + i);
                    if (at < 0) break;
                    wasPlaying = false;
                    am.requestAudioFocus(focus);
                    player.jump(at);
                    refresh();
                    return;
                }
                giveUp(CarLogic.GONE, false);
            }
            @Override public void onCustomAction(String action, Bundle extras) {
                carMessage = null; // pas begin() : une liste en attente reste attendue
                Track t = player.current();
                if (SHUFFLE.equals(action)) player.setShuffle(!player.shuffle);
                else if (REPEAT.equals(action)) player.cycleRepeat();
                else if (LIKE.equals(action) && t != null) Likes.toggle(PlaybackService.this, t);
                refresh();
            }
        });
        // rendue active une fois démarré ou en voiture, pas sur une simple liaison
        setSessionToken(session.getSessionToken());

        focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                .setOnAudioFocusChangeListener(focusListener)
                .setWillPauseWhenDucked(false)
                .build();
        IntentFilter f = new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(noisy, f, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(noisy, f);
        noisyRegistered = true;
        catalog = new CarCatalog(this);
        link = new CarLink(this, this::onCar);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        boolean ours = fromSpin(intent);
        boolean fresh = !running;
        if (ours) { running = true; session.setActive(true); }
        goForeground(); // exigé juste après startForegroundService
        if (!ours) { ignoreStart(startId); return START_NOT_STICKY; }
        String a = intent != null ? intent.getAction() : null;
        if (ACTION_SEARCH.equals(a)) choose();
        else if (!ACTION_START.equals(a)) begin();
        if (ACTION_TOGGLE.equals(a)) { if (player.playing()) pause(); else play(); }
        else if (ACTION_NEXT.equals(a)) player.next();
        else if (ACTION_PREV.equals(a)) player.prev();
        else if (ACTION_STOP.equals(a)) { stopAll(); return START_NOT_STICKY; }
        else if (ACTION_SEARCH.equals(a)) search(intent.getStringExtra(EXTRA_QUERY), intent.getBundleExtra(EXTRA_DETAILS), fresh);
        else if (player.playing()) am.requestAudioFocus(focus);
        h.removeCallbacks(watch);
        h.post(watch);
        refresh();
        return START_NOT_STICKY;
    }

    /** Démarrage demandé par une autre app : on remet tout comme avant, sans rien exécuter. */
    private void ignoreStart(int startId) {
        if (player.playing()) return;
        stopForeground(running ? STOP_FOREGROUND_DETACH : STOP_FOREGROUND_REMOVE);
        foreground = false;
        if (!running) stopSelf(startId);
    }

    /** Nouvelle commande : le message affiché en voiture disparaît, une préparation en cours est abandonnée. */
    private void begin() {
        choose();
        wasPlaying = false;
    }

    /** Comme begin(), pour un choix qui peut ne rien donner : l'ancien morceau reprendra alors s'il jouait. */
    private void choose() {
        request++;
        carMessage = null;
        if (waiting != null) { waiting = null; lastVersion = -1; }
    }

    /** Le choix n'a rien donné : l'ancien morceau reprend si une attente l'avait coupé, avec le message. */
    private void giveUp(String message, boolean blocking) {
        if (wasPlaying) {
            play();
            // reprise refusée par Android : ce message-là explique le silence, on le garde
            if (CarLogic.REFUSED.equals(carMessage)) return;
        }
        tell(message, blocking);
    }

    /** Pause voulue, casque débranché ou son pris pour de bon par une autre app : rien ne repart tout seul. */
    private void silence() {
        if (waiting != null) begin();
        wasPlaying = false;
        pausedByFocus = false;
        pause();
    }

    private void play() {
        am.requestAudioFocus(focus);
        player.play();
        refresh();
    }

    private void pause() {
        if (player.playing()) player.toggle();
        refresh();
    }

    private void stopAll() {
        if (player.playing()) player.toggle();
        player.save();
        if (!MainActivity.visible) player.engine.shutdown(); // le moteur repart tout seul au prochain play()
        h.removeCallbacks(watch);
        stopForeground(STOP_FOREGROUND_REMOVE);
        foreground = false;
        running = false;
        idleSince = 0;
        am.abandonAudioFocusRequest(focus);
        pausedByFocus = false;
        wasPlaying = false;
        player.engine.volume = 1f;
        stopSelf();
        if (bound) {
            // une app liée garde le service en vie : la session reste juste, prête à relancer la musique
            session.setActive(car);
            refresh();
            h.postDelayed(watch, 500);
        }
    }

    // ---------- voiture ----------
    /** ▶ sans choix : reprend, rejoue la file finie, ou lance un DJ s'il n'y a rien à reprendre. */
    private void resume() {
        if (player.queue().isEmpty()) { prepare(() -> CarCatalog.dj(DJ.MELANGE), () -> null, false); return; }
        am.requestAudioFocus(focus);
        Tape t = player.engine.tape();
        if (player.ended) player.replay();
        // après un échec : on redemande le morceau, à la même position
        else if (t != null && t.error != null) player.retry();
        else player.play(); // redemande aussi un flux qui n'arrivait plus
        refresh();
    }

    private void search(String query, Bundle details, boolean fresh) {
        if (query == null || query.trim().isEmpty()) { resume(); return; }
        prepare(() -> {
            try { return catalog.search(query, details); }
            catch (android.os.BadParcelableException e) { return catalog.search(query, null); }
        }, () -> CarLogic.notFound(query), fresh);
    }

    /**
     * Cherche ce qu'il faut lancer hors du fil principal (Spin n'a peut-être pas été ouvert), puis le lance ; none :
     * message si on ne trouve rien. fresh : service démarré pour cette seule demande, à arrêter si elle échoue.
     */
    private void prepare(Supplier<CarCatalog.Choice> what, Supplier<String> none, boolean fresh) {
        final int mine = request;
        bg.execute(() -> {
            boolean empty = catalog.empty();
            CarCatalog.Choice c = what.get();
            if (c != null && c.dj >= 0 && !empty) { History.stats(this); Likes.all(this); }
            String missing = c == null ? none.get() : null;
            h.post(() -> {
                if (mine != request) return; // autre commande entre-temps
                if (c == null || c.dj >= 0 && empty) {
                    giveUp(empty ? CarLogic.EMPTY_LIBRARY : missing, empty);
                    if (fresh && !player.playing()) {
                        stopAll();
                        getSystemService(NotificationManager.class).cancel(NOTIF_ID);
                    }
                } else launch(c);
            });
        });
    }

    private void launch(CarCatalog.Choice c) {
        if (c.remote != null) { waitFor(c.remote); return; }
        if (c.dj < 0 && c.tracks.isEmpty()) { giveUp(CarLogic.EMPTY_LIST, false); return; }
        wasPlaying = false;
        am.requestAudioFocus(focus);
        if (c.dj >= 0) player.startDj(c.dj, c.dj == DJ.LIGNEE || c.dj == DJ.PLONGEE ? player.current() : null);
        else player.playList(c.tracks, c.start, c.shuffle);
        refresh();
    }

    /** Liste de serveur pas encore lue : la musique se tait, « chargement » avec son nom, puis elle se lance. */
    private void waitFor(Playlists.Pl pl) {
        final int mine = request;
        // deuxième attente de suite : l'ancien morceau est déjà coupé, on s'en souvient
        if (player.playing()) { wasPlaying = true; player.toggle(); }
        waiting = pl;
        lastVersion = -1;
        refresh();
        new Thread(() -> {
            List<Track> l = null;
            String error = null;
            try { l = Playlists.items(this, pl); }
            catch (Exception e) {
                int cause = CarLogic.cause(e);
                if (cause == Tape.FAIL_UNREACHABLE && offline()) cause = Tape.FAIL_OFFLINE;
                error = cause == Tape.FAIL_OTHER ? CarLogic.BAD_LIST : CarLogic.failure(cause, pl.kind);
            }
            if (error == null && l.isEmpty()) error = CarLogic.EMPTY_LIST;
            final List<Track> fl = l;
            final String fe = error;
            h.post(() -> {
                if (mine != request) return; // un autre choix a été fait : lui seul compte
                waiting = null;
                lastVersion = -1; // le titre affiché redevient celui du morceau
                if (fe == null) {
                    wasPlaying = false;
                    am.requestAudioFocus(focus);
                    player.playList(fl, 0, false);
                    refresh();
                    return;
                }
                giveUp(fe, false);
            });
        }, "spin-car-list").start();
    }

    /** Pas de réseau du tout ? Plex dit seulement que son serveur ne répond pas. */
    private static boolean offline() {
        try { return java.net.InetAddress.getByName("plex.tv") == null; }
        catch (Exception e) { return true; }
    }

    /** En voiture, dans l'état de lecture ; sinon un mot à l'écran du téléphone, s'il est ouvert. */
    private void tell(String message, boolean blocking) {
        if (car) show(message, blocking);
        else if (MainActivity.visible) player.message = message;
        refresh();
    }

    private void show(String message, boolean blocking) {
        carMessage = message;
        carBlocking = blocking;
        messageTape = player.engine.tape();
        messageSince = SystemClock.uptimeMillis();
    }

    private void tellEmpty() { tell(CarLogic.EMPTY_LIBRARY, true); }

    /** Le son attend le décodage : rien de lu encore, ou la lecture a rattrapé le flux. */
    private boolean loading() {
        Tape t = player.engine.tape();
        return player.playing() && t != null && t.error == null && (t.decoded == 0 || player.engine.starving);
    }

    /** Ce que l'écran du lecteur surveille d'habitude : échecs, lenteur, fin de file, bibliothèque modifiée. */
    private void watchCar() {
        Tape t = player.engine.tape();
        long now = SystemClock.uptimeMillis();
        if (carMessage != null) {
            // en pause ou en chargement, il reste : c'est peut-être lui qui explique le silence
            if (!player.playing() || loading()) messageSince = now;
            if (!carBlocking && t != messageTape || now - messageSince >= MESSAGE_MS) { carMessage = null; refresh(); }
        }
        if (waiting != null) {
            if (player.playing()) { begin(); refresh(); } // relancé depuis le téléphone
        } else if (loading()) {
            // seul un flux qui n'avance plus compte ; chercher une autre adresse de Plex non plus
            if (t != loadingTape || t.decoded != loadingFrames || t.searching) {
                loadingTape = t;
                loadingFrames = t.decoded;
                loadingSince = now;
            } else if (now - loadingSince >= SLOW_MS) {
                loadingTape = null;
                player.toggle();
                player.slow = t; // le téléphone propose « Réessayer », et ▶ redemande le flux
                tell(CarLogic.SLOW, false);
            }
        } else {
            loadingTape = null;
            if (t != null && t.error != null && t.done && !player.playing() && t != toldTape) {
                toldTape = t;
                tell(CarLogic.failure(t.fail, t.track.kind), false);
            }
        }
        boolean ended = player.ended && !player.playing();
        if (ended != lastEnded) { lastEnded = ended; if (ended) tell(CarLogic.END, false); }
        if (loading() != lastLoading || Likes.version != lastLikes) refresh();

        if (!looking && now - seenAt > 2000 && (Library.changes() != seenLibrary || History.version != seenHistory || Likes.version != seenLikes)) {
            looking = true;
            seenAt = now;
            seenLibrary = Library.changes();
            seenHistory = History.version;
            seenLikes = Likes.version;
            bg.execute(this::compare);
        }
    }

    /** Refait les pages déjà envoyées ; la voiture n'est prévenue que pour celles qui ont changé (sinon, boucle). */
    private void compare() {
        List<String> changed = new ArrayList<>();
        for (Map.Entry<String, Integer> e : served.entrySet()) {
            int now = CarCatalog.hash(catalog.children(e.getKey()));
            if (now != e.getValue()) { e.setValue(now); changed.add(e.getKey()); }
        }
        boolean empty = catalog.empty();
        h.post(() -> {
            looking = false;
            for (String id : changed) notifyChildrenChanged(id);
            // de la musique vient d'arriver : le message « bibliothèque vide » n'a plus lieu d'être
            if (!empty && CarLogic.EMPTY_LIBRARY.equals(carMessage)) { carMessage = null; refresh(); }
        });
    }

    /** Listes des serveurs relues en fond si elles datent ; watchCar voit ensuite si elles ont changé. */
    private void refreshLists() {
        if ((Jellyfin.connected(this) || Plex.connected(this)) && (Playlists.stale() || Playlists.failedAWhileAgo()))
            Playlists.refreshRemote(this, null);
    }

    /** File montrée en voiture : 100 morceaux au plus autour de celui en cours. Rien sans voiture. */
    private void publishQueue() {
        List<Track> q = car ? player.queue() : new ArrayList<>();
        int[] w = CarLogic.window(Math.max(0, player.index()), q.size());
        List<Track> part = new ArrayList<>(q.subList(w[0], w[1]));
        shownFrom = w[0];
        boolean same = part.size() == shown.size();
        for (int i = 0; same && i < part.size(); i++) same = part.get(i) == shown.get(i);
        if (same) return;
        // un morceau déjà montré garde son numéro : un toucher sur l'ancienne file lance toujours le bon
        Map<Track, ArrayDeque<Long>> old = new IdentityHashMap<>();
        for (int i = 0; i < shownIds.length; i++) old.computeIfAbsent(shown.get(i), k -> new ArrayDeque<>()).add(shownIds[i]);
        long[] ids = new long[part.size()];
        List<MediaSession.QueueItem> items = new ArrayList<>();
        for (int i = 0; i < ids.length; i++) {
            Track t = part.get(i);
            ArrayDeque<Long> d = old.get(t);
            ids[i] = d != null && !d.isEmpty() ? d.poll() : nextId++;
            items.add(new MediaSession.QueueItem(new MediaDescription.Builder().setTitle(t.title).setSubtitle(t.artist).build(), ids[i]));
        }
        shown = part;
        shownIds = ids;
        session.setQueue(items.isEmpty() ? null : items);
    }

    /** J'aime, Aléatoire, Répéter : l'icône dit l'état, le libellé ce que fera le toucher. */
    private void addCarActions(PlaybackState.Builder st) {
        Track t = player.current();
        if (t != null) {
            boolean on = Likes.liked(this, t);
            st.addCustomAction(LIKE, on ? "Je n'aime plus" : "J'aime", on ? R.drawable.ic_heart : R.drawable.ic_heart_outline);
        }
        st.addCustomAction(SHUFFLE, player.shuffle ? "Dans l'ordre" : "Aléatoire", player.shuffle ? R.drawable.ic_shuffle_on : R.drawable.ic_shuffle);
        int r = player.repeat;
        st.addCustomAction(REPEAT, r == Player.REPEAT_OFF ? "Répéter la file" : r == Player.REPEAT_ALL ? "Répéter ce morceau" : "Sans répétition",
                r == Player.REPEAT_OFF ? R.drawable.ic_repeat : r == Player.REPEAT_ALL ? R.drawable.ic_repeat_on : R.drawable.ic_repeat_one);
    }

    /** Voiture reliée ou débranchée. */
    private void onCar(boolean linked) {
        car = linked;
        begin();
        if (linked) {
            player.ready(); // une simple liaison ne charge rien : le morceau attend la voiture ou ▶
            // rien ne permet de les corriger en voiture
            player.engine.speed = 1f;
            player.engine.reverse = false;
            lastEnded = player.ended;
            refreshLists();
        } else {
            pausedByFocus = false; // rien ne doit repartir sur le haut-parleur
            if (player.playing()) player.toggle();
        }
        session.setActive(running || car);
        lastVersion = -1; // file et actions : seulement en voiture
        refresh();
    }

    @Override
    public BrowserRoot onGetRoot(String pkg, int uid, Bundle hints) {
        if (!CarLink.allowed(this, pkg, uid)) return null;
        try {
            // reprise proposée par Android après un redémarrage : refusée, sinon un lecteur s'ajoute aux réglages rapides
            if (hints != null && hints.getBoolean(BrowserRoot.EXTRA_RECENT)) return null;
        } catch (RuntimeException e) { return null; }
        link.check();
        return new BrowserRoot(CarCatalog.ROOT, null);
    }

    @Override
    public void onLoadChildren(String id, Result<List<MediaBrowser.MediaItem>> result) {
        result.detach();
        if (CarCatalog.LISTS.equals(id)) refreshLists();
        bg.execute(() -> {
            List<MediaBrowser.MediaItem> l = catalog.children(id);
            if (l != null) served.put(id, CarCatalog.hash(l));
            boolean empty = catalog.empty();
            h.post(() -> {
                result.sendResult(l);
                if (empty && car && player.queue().isEmpty()) tellEmpty();
            });
        });
    }

    @Override
    public IBinder onBind(Intent i) {
        IBinder b = super.onBind(i);
        if (b != null) attach();
        return b;
    }

    @Override public void onRebind(Intent i) { attach(); }

    private void attach() {
        bound = true;
        h.removeCallbacks(watch);
        h.post(watch);
    }

    @Override
    public boolean onUnbind(Intent i) {
        bound = false;
        if (!running) h.removeCallbacks(watch);
        bg.execute(served::clear);
        link.check();
        return true; // pour être prévenu par onRebind
    }

    /** Faux si Android refuse le premier plan. */
    private boolean goForeground() {
        Notification n = build();
        try {
            if (Build.VERSION.SDK_INT >= 29) startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
            else startForeground(NOTIF_ID, n);
            foreground = true;
        } catch (IllegalStateException e) {
            foreground = false; // Android 12+ : premier plan refusé en arrière-plan
        }
        return foreground;
    }

    /** Service ou premier plan refusé : pause plutôt qu'une musique sans notification pour l'arrêter. */
    private void refused() {
        begin();
        pausedByFocus = false;
        if (player.playing()) player.toggle();
        am.abandonAudioFocusRequest(focus);
        show(CarLogic.REFUSED, true); // même sans voiture : l'app qui a demandé la lecture le voit
        refresh();
    }

    private void refresh() {
        AudioEngine e = player.engine;
        boolean playing = e.mode == AudioEngine.PLAY;
        if (playing && lastMode != AudioEngine.PLAY) carMessage = null; // relancé, ici ou depuis le téléphone
        if (playing) wasPlaying = pausedByFocus = false; // la musique joue : plus rien à reprendre
        lastMode = e.mode;
        int v = player.version;
        if (v != lastVersion) {
            lastVersion = v;
            Track t = player.current();
            MediaMetadata.Builder m = new MediaMetadata.Builder();
            if (waiting != null) m.putString(MediaMetadata.METADATA_KEY_TITLE, waiting.name);
            else if (t != null) {
                m.putString(MediaMetadata.METADATA_KEY_TITLE, t.title)
                        .putString(MediaMetadata.METADATA_KEY_ARTIST, t.artist)
                        .putString(MediaMetadata.METADATA_KEY_ALBUM, t.album)
                        .putLong(MediaMetadata.METADATA_KEY_DURATION, e.tape() == null ? t.durationMs : e.length() * 1000L / AudioEngine.SR);
                if (player.cover != null) m.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, player.cover);
            }
            session.setMetadata(m.build());
            publishQueue();
        }
        lastPosMs = (long) (e.pos * 1000 / AudioEngine.SR);
        lastPosAt = System.currentTimeMillis();
        boolean error = carMessage != null && carBlocking;
        lastLikes = Likes.version;
        lastLoading = car && loading();
        boolean buffering = waiting != null || lastLoading;
        PlaybackState.Builder st = new PlaybackState.Builder()
                .setActions(PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_PLAY_PAUSE
                        | PlaybackState.ACTION_SKIP_TO_NEXT | PlaybackState.ACTION_SKIP_TO_PREVIOUS
                        | PlaybackState.ACTION_STOP | PlaybackState.ACTION_SEEK_TO
                        | PlaybackState.ACTION_PLAY_FROM_MEDIA_ID | PlaybackState.ACTION_PLAY_FROM_SEARCH
                        | (car ? PlaybackState.ACTION_SKIP_TO_QUEUE_ITEM : 0))
                .setState(error ? PlaybackState.STATE_ERROR : buffering ? PlaybackState.STATE_BUFFERING : playing ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED,
                        (long) (e.pos * 1000 / AudioEngine.SR), playing && !buffering ? e.speed * (e.reverse ? -1 : 1) : 0f);
        if (car) {
            addCarActions(st);
            int i = player.index() - shownFrom;
            if (i >= 0 && i < shownIds.length) st.setActiveQueueItemId(shownIds[i]);
        }
        if (carMessage != null) st.setErrorMessage(carMessage);
        session.setPlaybackState(st.build());
        // une liste en attente garde le premier plan : au-delà de 10 s, Android refuserait de le reprendre
        boolean active = playing || waiting != null;
        if (!running) {
            if (!active) return; // seulement lié : ni notification ni premier plan
            // lecture lancée depuis la voiture : démarré pour de bon, sinon il mourrait à la déliaison
            am.requestAudioFocus(focus);
            if (!start(this)) { refused(); return; }
        }
        Notification n = build();
        if (active && !foreground) { if (!goForeground()) { refused(); return; } }
        else getSystemService(NotificationManager.class).notify(NOTIF_ID, n);
        // coupé un instant (appel, attente) : le premier plan est gardé, Android refuserait de le rendre à la reprise
        if (!active && !pausedByFocus && !wasPlaying && foreground) {
            // en pause : la notification reste, mais peut être balayée
            stopForeground(STOP_FOREGROUND_DETACH);
            foreground = false;
            getSystemService(NotificationManager.class).notify(NOTIF_ID, n);
        }
    }

    private Notification build() {
        boolean playing = player.playing();
        Track t = player.current();
        int fl = PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT;
        PendingIntent open = PendingIntent.getActivity(this, 0,
                new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), fl);
        Notification.Builder b = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_note)
                .setContentTitle(t != null ? t.title : "Spin")
                .setContentText(t != null ? t.subtitle() : "")
                .setContentIntent(open)
                .setDeleteIntent(svc(ACTION_STOP, 4))
                .setOngoing(playing)
                .setShowWhen(false)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .addAction(act(android.R.drawable.ic_media_previous, "Précédent", svc(ACTION_PREV, 1)))
                .addAction(act(playing ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play,
                        playing ? "Pause" : "Lecture", svc(ACTION_TOGGLE, 2)))
                .addAction(act(android.R.drawable.ic_media_next, "Suivant", svc(ACTION_NEXT, 3)))
                .setStyle(new Notification.MediaStyle()
                        .setMediaSession(session.getSessionToken())
                        .setShowActionsInCompactView(0, 1, 2));
        if (player.cover != null) b.setLargeIcon(player.cover);
        return b.build();
    }

    private PendingIntent svc(String action, int code) {
        return PendingIntent.getService(this, code, command(this, action),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private Notification.Action act(int icon, String label, PendingIntent pi) {
        return new Notification.Action.Builder(Icon.createWithResource(this, icon), label, pi).build();
    }

    @Override
    public void onTaskRemoved(Intent rootIntent) {
        if (!player.playing()) stopAll();
    }

    @Override
    public void onDestroy() {
        boolean stopped = running; // stopAll remet running à faux : ici, c'est une autre app qui a arrêté le service
        running = false;
        request++;
        bg.shutdown();
        link.close();
        h.removeCallbacks(watch);
        if (noisyRegistered) unregisterReceiver(noisy);
        am.abandonAudioFocusRequest(focus);
        session.release();
        super.onDestroy();
        if (!player.playing()) return;
        // jamais de musique sans service pour l'arrêter
        if (!(stopped && start(getApplicationContext())) && !MainActivity.visible) player.toggle();
    }
}
