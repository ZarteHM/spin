package com.spin.player;

import android.Manifest;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import java.util.Arrays;

/**
 * Le lien avec la voiture : dit si le téléphone est vraiment relié (Android Auto peut se lier à Spin
 * sans aucune voiture) et quelles apps ont le droit de parcourir la bibliothèque.
 */
final class CarLink {
    /** État publié par Android Auto : 0 = pas de voiture, sinon relié. */
    private static final Uri STATE = Uri.parse("content://androidx.car.app.connection");
    private static final String COLUMN = "CarConnectionState";
    private static final String UPDATED = "androidx.car.app.connection.action.CAR_CONNECTION_UPDATED";
    /** Clients de test, acceptés seulement par les versions debug. */
    private static final String[] TEST_CLIENTS = {"com.example.android.mediacontroller", "com.spin.player.cartest"};

    interface Listener { void onCar(boolean linked); }

    private final Context app;
    private final Listener listener;
    private final Handler h = new Handler(Looper.getMainLooper());
    // fil principal seulement
    private boolean linked, reading, again, closed;

    private final BroadcastReceiver updated = new BroadcastReceiver() {
        // n'importe qui peut envoyer cette diffusion : elle ne fait que relire l'état
        @Override public void onReceive(Context c, Intent i) { check(); }
    };

    CarLink(Context c, Listener l) {
        app = c.getApplicationContext();
        listener = l;
        IntentFilter f = new IntentFilter(UPDATED);
        if (Build.VERSION.SDK_INT >= 33) app.registerReceiver(updated, f, Context.RECEIVER_EXPORTED);
        else app.registerReceiver(updated, f);
        check();
    }

    void close() {
        closed = true;
        app.unregisterReceiver(updated);
    }

    /** Relit l'état en arrière-plan ; le listener n'est appelé (fil principal) que s'il a changé. */
    void check() {
        if (reading) { again = true; return; }
        reading = true;
        new Thread(() -> {
            int s = read();
            if (s < 0) {
                // Android Auto absent ou en train de redémarrer : un second essai avant de conclure
                try { Thread.sleep(1000); } catch (InterruptedException ignored) {}
                s = read();
            }
            final boolean now = s > 0;
            h.post(() -> {
                reading = false;
                if (closed) return;
                if (again) { again = false; check(); return; }
                if (now == linked) return;
                linked = now;
                listener.onCar(now);
            });
        }, "spin-car-link").start();
    }

    /** Type de liaison, -1 si illisible. */
    private int read() {
        try (Cursor c = app.getContentResolver().query(STATE, new String[]{COLUMN}, null, null, null)) {
            if (c == null || !c.moveToFirst()) return -1;
            int i = c.getColumnIndex(COLUMN);
            return i < 0 ? -1 : c.getInt(i);
        } catch (Exception e) {
            return -1;
        }
    }

    /** Spin, apps du système (Android Auto, assistant, Bluetooth) ou signées par lui ; personne d'autre. */
    static boolean allowed(Context c, String pkg, int uid) {
        PackageManager pm = c.getPackageManager();
        String[] owned = pm.getPackagesForUid(uid);
        // le nom annoncé doit appartenir à l'app qui appelle
        if (pkg == null || owned == null || !Arrays.asList(owned).contains(pkg)) return false;
        if (pkg.equals(c.getPackageName())) return true;
        try {
            if ((pm.getApplicationInfo(pkg, 0).flags & ApplicationInfo.FLAG_SYSTEM) != 0) return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
        if (pm.checkSignatures("android", pkg) == PackageManager.SIGNATURE_MATCH) return true;
        if (pm.checkPermission(Manifest.permission.MEDIA_CONTENT_CONTROL, pkg) == PackageManager.PERMISSION_GRANTED) return true;
        return BuildConfig.DEBUG && Arrays.asList(TEST_CLIENTS).contains(pkg);
    }
}
