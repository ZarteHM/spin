package com.spin.player;

import android.content.Context;

import java.io.IOException;

/**
 * Version Play Store : les mises à jour passent par le Play Store, jamais par l'app elle-même.
 * Même interface que la version GitHub, mais rien n'est téléchargé ni installé.
 */
public class Updater {
    public static final String ACTION_INSTALL_STATUS = "com.spin.player.INSTALL_STATUS";

    public static class Release {
        public String version;
        public String notes;
        public String apkUrl;
        public long apkSize;
    }

    public interface Progress { void on(float fraction); }

    public static Release fetchLatest() { return null; }

    public static boolean isNewer(String remote, String local) { return false; }

    public static void downloadAndInstall(Context ctx, Release r, Progress progress) throws IOException {
        throw new IOException("Mises à jour par le Play Store");
    }
}
