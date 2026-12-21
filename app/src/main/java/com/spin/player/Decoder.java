package com.spin.player;

import android.content.Context;
import android.media.AudioFormat;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.ShortBuffer;
import java.util.Map;

/**
 * Décode un morceau (fichier local ou flux HTTP) vers une Tape, en continu :
 * la lecture peut commencer dès les premières secondes.
 * Tout ce qu'Android sait lire passe : MP3, AAC/M4A, FLAC, OGG/Opus, WAV…
 */
final class Decoder implements Runnable {
    private final Context ctx;
    private final Tape tape;
    private final String url;
    private final Map<String, String> headers;
    private volatile boolean cancelled;
    private Thread thread;
    private final Runnable onDone;

    Decoder(Context ctx, Tape tape, String url, Map<String, String> headers, Runnable onDone) {
        this.ctx = ctx.getApplicationContext();
        this.tape = tape;
        this.url = url;
        this.headers = headers;
        this.onDone = onDone;
    }

    void start() {
        thread = new Thread(this, "spin-decode");
        thread.setPriority(Thread.NORM_PRIORITY + 1);
        thread.start();
    }

    void cancel() {
        cancelled = true;
        if (thread != null) thread.interrupt();
    }

    boolean isCancelled() { return cancelled; }

    /**
     * Le conteneur d'origine quand la piste arrive déjà décodée (audio/raw : l'extracteur FLAC d'Android fait ainsi).
     * D'abord ce que dit l'extracteur, puis les premiers octets d'un fichier local, puis l'adresse.
     */
    private String rawContainer(MediaExtractor ex) {
        StringBuilder b = new StringBuilder();
        try {
            android.os.PersistableBundle m = ex.getMetrics();
            if (m != null) {
                b.append(m.getString(MediaExtractor.MetricsConstants.FORMAT, "")).append(' ')
                        .append(m.getString(MediaExtractor.MetricsConstants.MIME_TYPE, "")).append(' ');
            }
        } catch (Exception ignored) {}
        String k = b.toString().toLowerCase(java.util.Locale.ROOT);
        if (k.contains("flac")) return "FLAC";
        if (k.contains("aif")) return "AIFF";
        if (k.contains("wav")) return "WAV";
        if (!url.startsWith("http")) {
            byte[] h = new byte[12];
            try (java.io.InputStream in = ctx.getContentResolver().openInputStream(Uri.parse(url))) {
                int n = 0, r;
                while (in != null && n < h.length && (r = in.read(h, n, h.length - n)) > 0) n += r;
                String sig = new String(h, 0, n, java.nio.charset.StandardCharsets.ISO_8859_1);
                if (sig.startsWith("fLaC")) return "FLAC";
                if (sig.startsWith("FORM") && n >= 12 && sig.startsWith("AIF", 8)) return "AIFF";
                if (sig.startsWith("RIFF") && n >= 12 && sig.startsWith("WAVE", 8)) return "WAV";
            } catch (Exception ignored) {}
        }
        String u = (url + " " + (tape.track.path != null ? tape.track.path : "")).toLowerCase(java.util.Locale.ROOT);
        if (u.contains(".flac") || u.contains("%2eflac")) return "FLAC";
        if (u.contains(".aif") || u.contains("%2eaif")) return "AIFF";
        return "WAV";
    }

    private void readQuality(MediaFormat f, MediaExtractor ex) {
        String mime = f.getString(MediaFormat.KEY_MIME);
        String m = mime == null ? "" : mime.toLowerCase(java.util.Locale.ROOT);
        String c;
        boolean ll = false;
        if (m.contains("flac")) { c = "FLAC"; ll = true; }
        else if (m.contains("alac")) { c = "ALAC"; ll = true; }
        else if (m.contains("raw")) { c = rawContainer(ex); ll = true; }
        else if (m.contains("wav") || m.contains("pcm")) { c = "WAV"; ll = true; }
        else if (m.contains("mpeg")) c = "MP3";
        else if (m.contains("mp4a") || m.contains("aac")) c = "AAC";
        else if (m.contains("opus")) c = "Opus";
        else if (m.contains("vorbis")) c = "Vorbis";
        else if (m.contains("ac3")) c = "AC-3";
        else if (m.contains("wma")) c = "WMA";
        else c = m.startsWith("audio/") ? m.substring(6).toUpperCase(java.util.Locale.ROOT) : "?";
        tape.codec = c;
        tape.lossless = ll;
        if (f.containsKey(MediaFormat.KEY_SAMPLE_RATE)) tape.srcRate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE);
        if (f.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) tape.srcChannels = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
        try { if (f.containsKey("bits-per-sample")) tape.srcBits = f.getInteger("bits-per-sample"); } catch (Exception ignored) {}
        try {
            if (f.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                int e = f.getInteger(MediaFormat.KEY_PCM_ENCODING);
                tape.srcBits = e == AudioFormat.ENCODING_PCM_8BIT ? 8 : e == AudioFormat.ENCODING_PCM_FLOAT ? 32
                        : e == 21 /* PCM_24BIT_PACKED */ ? 24 : e == 22 /* PCM_32BIT */ ? 32 : 16;
            }
        } catch (Exception ignored) {}
        try { if (f.containsKey(MediaFormat.KEY_BIT_RATE)) tape.srcKbps = f.getInteger(MediaFormat.KEY_BIT_RATE) / 1000; } catch (Exception ignored) {}
        if (tape.srcKbps <= 0 && tape.track.kbps > 0) tape.srcKbps = tape.track.kbps;
        // fichier local : débit moyen = taille / durée
        if (tape.srcKbps <= 0 && !url.startsWith("http") && f.containsKey(MediaFormat.KEY_DURATION)) {
            long us = f.getLong(MediaFormat.KEY_DURATION);
            try (android.database.Cursor cur = ctx.getContentResolver().query(Uri.parse(url),
                    new String[]{android.provider.OpenableColumns.SIZE}, null, null, null)) {
                if (cur != null && cur.moveToFirst() && !cur.isNull(0) && us > 0)
                    tape.srcKbps = (int) (cur.getLong(0) * 8L * 1000 / us);
            } catch (Exception ignored) {}
        }
    }

    @Override
    public void run() {
        MediaExtractor ex = new MediaExtractor();
        MediaCodec dec = null;
        try {
            if (url.startsWith("http")) {
                if (noNetwork() && !cancelled) {
                    // sans réseau, l'extracteur réessaie longtemps : on le dit tout de suite
                    tape.fail = Tape.FAIL_OFFLINE;
                    tape.error = "pas de réseau";
                    tape.done = true;
                    return;
                }
                ex.setDataSource(url, headers);
            }
            else ex.setDataSource(ctx, Uri.parse(url), null);
            int ti = -1;
            MediaFormat fmt = null;
            for (int i = 0; i < ex.getTrackCount(); i++) {
                MediaFormat f = ex.getTrackFormat(i);
                String mime = f.getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("audio/")) { ti = i; fmt = f; break; }
            }
            if (ti < 0) throw new IOException("aucune piste audio");
            ex.selectTrack(ti);
            if (fmt.containsKey(MediaFormat.KEY_DURATION)) {
                long us = fmt.getLong(MediaFormat.KEY_DURATION);
                if (us > 0) tape.expected = (int) Math.min(Integer.MAX_VALUE / 4L, us * Tape.SR / 1_000_000L);
            }
            readQuality(fmt, ex);
            dec = MediaCodec.createDecoderByType(fmt.getString(MediaFormat.KEY_MIME));
            dec.configure(fmt, null, null, 0);
            dec.start();

            int inRate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE);
            int ch = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
            int enc = AudioFormat.ENCODING_PCM_16BIT;
            double step = inRate / (double) Tape.SR;
            double nextPos = 0;
            long g = 0;
            float prevL = 0, prevR = 0;
            int frames = 0;
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            boolean inEos = false, outEos = false;
            while (!outEos && !cancelled) {
                if (!inEos) {
                    int ii = dec.dequeueInputBuffer(10_000);
                    if (ii >= 0) {
                        ByteBuffer b = dec.getInputBuffer(ii);
                        int n = ex.readSampleData(b, 0);
                        if (n < 0) {
                            dec.queueInputBuffer(ii, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            inEos = true;
                        } else {
                            dec.queueInputBuffer(ii, 0, n, ex.getSampleTime(), 0);
                            ex.advance();
                        }
                    }
                }
                int oi = dec.dequeueOutputBuffer(info, 10_000);
                if (oi == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    MediaFormat of = dec.getOutputFormat();
                    if (of.containsKey(MediaFormat.KEY_SAMPLE_RATE)) inRate = of.getInteger(MediaFormat.KEY_SAMPLE_RATE);
                    if (of.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) ch = of.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                    if (of.containsKey(MediaFormat.KEY_PCM_ENCODING)) enc = of.getInteger(MediaFormat.KEY_PCM_ENCODING);
                    // un FLAC/ALAC décodé en flottant est plus fin que 16 bits
                    if (tape.lossless && tape.srcBits == 0 && enc == AudioFormat.ENCODING_PCM_FLOAT) tape.srcBits = 24;
                    else if (tape.lossless && tape.srcBits == 0) tape.srcBits = 16;
                    step = inRate / (double) Tape.SR;
                } else if (oi >= 0) {
                    ByteBuffer ob = dec.getOutputBuffer(oi);
                    if (ob != null && info.size > 0) {
                        ob.position(info.offset);
                        ob.limit(info.offset + info.size);
                        ByteBuffer bb = ob.slice().order(ByteOrder.nativeOrder());
                        boolean isFloat = enc == AudioFormat.ENCODING_PCM_FLOAT;
                        FloatBuffer fb = isFloat ? bb.asFloatBuffer() : null;
                        ShortBuffer sb = isFloat ? null : bb.asShortBuffer();
                        int total = isFloat ? fb.remaining() : sb.remaining();
                        int cc = Math.max(1, ch);
                        int inFrames = total / cc;
                        // rééchantillonnage linéaire vers 44,1 kHz
                        for (int k = 0; k < inFrames; k++) {
                            float L, R;
                            if (isFloat) {
                                L = fb.get(k * cc);
                                R = cc > 1 ? fb.get(k * cc + 1) : L;
                            } else {
                                L = sb.get(k * cc) / 32768f;
                                R = cc > 1 ? sb.get(k * cc + 1) / 32768f : L;
                            }
                            if (g == 0) { prevL = L; prevR = R; }
                            while (nextPos <= g) {
                                float f = g == 0 ? 1f : (float) (nextPos - (g - 1));
                                tape.write(frames, clamp(prevL + (L - prevL) * f), clamp(prevR + (R - prevR) * f));
                                frames++;
                                nextPos += step;
                            }
                            prevL = L; prevR = R;
                            g++;
                        }
                        tape.decoded = frames;
                    }
                    dec.releaseOutputBuffer(oi, false);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outEos = true;
                }
            }
            if (!cancelled) {
                tape.decoded = frames;
                if (frames == 0) {
                    tape.fail = classify(null, 0);
                    tape.error = "morceau vide";
                }
                tape.done = true;
            }
        } catch (Exception e) {
            if (!cancelled) {
                // le message brut ne va qu'au journal ; l'écran affiche la cause classée
                android.util.Log.w("Spin", "Lecture impossible : " + tape.track.title, e);
                tape.fail = classify(e, tape.decoded);
                tape.error = e.getMessage() != null ? e.getMessage() : "lecture impossible";
                tape.done = true;
            }
        } finally {
            if (dec != null) {
                try { dec.stop(); } catch (Exception ignored) {}
                dec.release();
            }
            ex.release();
            if (!cancelled && onDone != null) onDone.run();
        }
    }

    /**
     * Le téléphone n'a-t-il pas de réseau du tout ? Une résolution du nom et une connexion brève au serveur
     * (sans permission d'état du réseau) : en mode avion, elles échouent aussitôt. Un serveur lent ou éteint
     * n'est pas tranché ici : l'extracteur et classify s'en chargent.
     */
    private boolean noNetwork() {
        try {
            java.net.URL u = new java.net.URL(url);
            int port = u.getPort() > 0 ? u.getPort() : u.getDefaultPort();
            java.net.InetAddress a = java.net.InetAddress.getByName(u.getHost());
            try (java.net.Socket so = new java.net.Socket()) {
                so.connect(new java.net.InetSocketAddress(a, port), 3000);
            }
            return false;
        } catch (java.net.UnknownHostException x) {
            return true;
        } catch (IOException x) {
            String m = String.valueOf(x.getMessage());
            return m.contains("ENETUNREACH") || m.contains("Network is unreachable");
        } catch (Exception x) {
            return false;
        }
    }

    /**
     * Range l'échec dans une catégorie (Tape.FAIL_…). Fichier : existe-t-il encore ? Flux : une petite requête
     * dit si le réseau, le serveur ou la session est en cause (sur ce fil, jamais sur celui de l'écran).
     */
    private int classify(Exception e, int frames) {
        Track t = tape.track;
        if (url == null || !url.startsWith("http")) {
            // morceau de serveur sans adresse de flux ni téléchargement : le serveur n'est plus connecté
            if (t.kind != Track.LOCAL && (url == null || !url.startsWith("file:"))) return Tape.FAIL_EXPIRED;
            try (android.os.ParcelFileDescriptor fd = ctx.getContentResolver().openFileDescriptor(Uri.parse(url), "r")) {
                if (fd == null) return Tape.FAIL_MISSING;
            } catch (Exception x) {
                return Tape.FAIL_MISSING;
            }
            return frames > 0 ? Tape.FAIL_OTHER : Tape.FAIL_FORMAT;
        }
        java.net.HttpURLConnection c = null;
        try {
            c = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
            c.setConnectTimeout(5000);
            c.setReadTimeout(5000);
            if (headers != null) for (Map.Entry<String, String> h : headers.entrySet()) c.setRequestProperty(h.getKey(), h.getValue());
            c.setRequestProperty("Range", "bytes=0-0");
            int code = c.getResponseCode();
            if (code == 401 || code == 403) return Tape.FAIL_EXPIRED;
            if (code == 404 || code == 410) return Tape.FAIL_MISSING;
            if (code >= 400) return Tape.FAIL_OTHER;
            // le serveur répond et livre le fichier : c'est le format, ou une coupure en cours de route
            return frames > 0 ? Tape.FAIL_OTHER : Tape.FAIL_FORMAT;
        } catch (java.net.UnknownHostException x) {
            return Tape.FAIL_OFFLINE;
        } catch (IOException x) {
            String m = String.valueOf(x.getMessage());
            if (m.contains("ENETUNREACH") || m.contains("Network is unreachable")) return Tape.FAIL_OFFLINE;
            return Tape.FAIL_UNREACHABLE;
        } catch (Exception x) {
            return Tape.FAIL_OTHER;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private static short clamp(float v) {
        int s = Math.round(v * 32767f);
        return (short) Math.max(-32768, Math.min(32767, s));
    }
}
