package com.spin.player;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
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
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

/**
 * Service de lecture : tourne dès que la musique joue, écran ouvert ou non.
 * Notification avec précédent / lecture-pause / suivant, écran verrouillé, boutons des
 * écouteurs, pause quand on débranche le casque ou qu'une autre app prend le son.
 */
public class PlaybackService extends Service {
    static final String ACTION_START = "com.spin.player.START";
    static final String ACTION_TOGGLE = "com.spin.player.TOGGLE";
    static final String ACTION_NEXT = "com.spin.player.NEXT";
    static final String ACTION_PREV = "com.spin.player.PREV";
    static final String ACTION_STOP = "com.spin.player.STOP";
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

    static void start(Context c) {
        Intent i = new Intent(c, PlaybackService.class).setAction(ACTION_START);
        try {
            if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i);
            else c.startService(i);
        } catch (Exception ignored) {
            // démarrage refusé en arrière-plan : l'app relance au prochain appui sur ▶
        }
    }

    private final Runnable watch = new Runnable() {
        @Override public void run() {
            AudioEngine e = player.engine;
            // position annoncée à l'écran verrouillé : on la recale après un saut ou la bobine
            long expect = lastPosMs + (e.mode == AudioEngine.PLAY ? (long) ((System.currentTimeMillis() - lastPosAt) * e.speed * (e.reverse ? -1 : 1)) : 0);
            long actual = (long) (e.pos * 1000 / AudioEngine.SR);
            if (e.mode != lastMode || player.version != lastVersion || Math.abs(actual - expect) > 1500) refresh();
            if (e.mode == AudioEngine.PLAY) idleSince = 0;
            else if (idleSince == 0) idleSince = System.currentTimeMillis();
            // en pause depuis 10 min, app fermée : on rend la main au système
            if (idleSince != 0 && !MainActivity.visible && System.currentTimeMillis() - idleSince > 10 * 60_000L) {
                stopAll();
                return;
            }
            h.postDelayed(this, 500);
        }
    };

    private final BroadcastReceiver noisy = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { pause(); }
    };

    private final AudioManager.OnAudioFocusChangeListener focusListener = change -> {
        if (change == AudioManager.AUDIOFOCUS_LOSS) { pausedByFocus = false; pause(); }
        else if (change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
            if (player.playing()) { pausedByFocus = true; pause(); }
        } else if (change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK) {
            player.engine.volume = 0.3f;
        } else if (change == AudioManager.AUDIOFOCUS_GAIN) {
            player.engine.volume = 1f;
            if (pausedByFocus) { pausedByFocus = false; player.play(); refresh(); }
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        running = true;
        player = Player.init(this);
        am = (AudioManager) getSystemService(AUDIO_SERVICE);
        NotificationManager nm = getSystemService(NotificationManager.class);
        NotificationChannel ch = new NotificationChannel(CHANNEL, "Lecture", NotificationManager.IMPORTANCE_LOW);
        ch.setShowBadge(false);
        nm.createNotificationChannel(ch);

        session = new MediaSession(this, "Spin");
        session.setCallback(new MediaSession.Callback() {
            @Override public void onPlay() { play(); }
            @Override public void onPause() { pause(); }
            @Override public void onSkipToNext() { player.next(); refresh(); }
            @Override public void onSkipToPrevious() { player.prev(); refresh(); }
            @Override public void onStop() { stopAll(); }
            @Override public void onSeekTo(long ms) { player.engine.seek(ms * AudioEngine.SR / 1000.0); refresh(); }
        });
        session.setActive(true);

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
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        goForeground(); // exigé juste après startForegroundService
        String a = intent != null ? intent.getAction() : null;
        if (ACTION_TOGGLE.equals(a)) { if (player.playing()) pause(); else play(); }
        else if (ACTION_NEXT.equals(a)) player.next();
        else if (ACTION_PREV.equals(a)) player.prev();
        else if (ACTION_STOP.equals(a)) { stopAll(); return START_NOT_STICKY; }
        else if (player.playing()) am.requestAudioFocus(focus);
        h.removeCallbacks(watch);
        h.post(watch);
        refresh();
        return START_NOT_STICKY;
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
        if (!MainActivity.visible) player.engine.shutdown();
        h.removeCallbacks(watch);
        stopForeground(STOP_FOREGROUND_REMOVE);
        foreground = false;
        stopSelf();
    }

    private void goForeground() {
        Notification n = build();
        if (Build.VERSION.SDK_INT >= 29) startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
        else startForeground(NOTIF_ID, n);
        foreground = true;
    }

    private void refresh() {
        AudioEngine e = player.engine;
        boolean playing = e.mode == AudioEngine.PLAY;
        lastMode = e.mode;
        int v = player.version;
        if (v != lastVersion) {
            lastVersion = v;
            Track t = player.current();
            MediaMetadata.Builder m = new MediaMetadata.Builder();
            if (t != null) {
                m.putString(MediaMetadata.METADATA_KEY_TITLE, t.title)
                        .putString(MediaMetadata.METADATA_KEY_ARTIST, t.artist)
                        .putString(MediaMetadata.METADATA_KEY_ALBUM, t.album)
                        .putLong(MediaMetadata.METADATA_KEY_DURATION, e.length() * 1000L / AudioEngine.SR);
                if (player.cover != null) m.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, player.cover);
            }
            session.setMetadata(m.build());
        }
        lastPosMs = (long) (e.pos * 1000 / AudioEngine.SR);
        lastPosAt = System.currentTimeMillis();
        session.setPlaybackState(new PlaybackState.Builder()
                .setActions(PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_PLAY_PAUSE
                        | PlaybackState.ACTION_SKIP_TO_NEXT | PlaybackState.ACTION_SKIP_TO_PREVIOUS
                        | PlaybackState.ACTION_STOP | PlaybackState.ACTION_SEEK_TO)
                .setState(playing ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED,
                        (long) (e.pos * 1000 / AudioEngine.SR), playing ? e.speed * (e.reverse ? -1 : 1) : 0f)
                .build());
        Notification n = build();
        if (playing && !foreground) goForeground();
        else getSystemService(NotificationManager.class).notify(NOTIF_ID, n);
        if (!playing && foreground) {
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
        return PendingIntent.getService(this, code, new Intent(this, PlaybackService.class).setAction(action),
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
        running = false;
        h.removeCallbacks(watch);
        if (noisyRegistered) unregisterReceiver(noisy);
        am.abandonAudioFocusRequest(focus);
        session.release();
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent i) { return null; }
}
