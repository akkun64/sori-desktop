package com.sori.desktop;

import com.sori.plus.net.Warp;
import com.sori.plus.yt.Yt;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import javax.swing.SwingUtilities;

/** YouTube Music: the shared Yt client, the optional WARP tunnel, offline downloads and imports. */
final class Online {
    private static final Yt YT = new Yt(null);
    private static Warp warp;
    private static boolean warpStarting;
    static final File OFFLINE = new File(Store.DATA, "offline");
    private static final File COOKIE = new File(Store.DATA, "yt_cookie");

    private Online() {
    }

    static {
        String c = cookie();
        if (c != null) YT.setCookie(c);
    }

    static Yt yt() {
        return YT;
    }

    // ------------------------------------------------------------ WARP

    /** Applies the WARP setting: starts the tunnel in the background or goes back to direct. */
    static synchronized void applyWarp() {
        boolean want;
        synchronized (Store.get()) {
            want = Store.get().warp;
        }
        if (!want) {
            YT.setAudioProxy(null);
            return;
        }
        if (warp != null) {
            YT.setAudioProxy(warp.proxy());
            return;
        }
        if (warpStarting) return;
        warpStarting = true;
        Thread t = new Thread(new Runnable() {
            public void run() {
                Warp w = null;
                File dir = new File(Store.DATA, "warp");
                for (int attempt = 0; attempt < 2 && w == null; attempt++) {
                    try {
                        w = Warp.start(dir);
                        System.err.println("sori: WARP up");
                    } catch (IOException e) {
                        System.err.println("sori: WARP failed: " + e.getMessage());
                        // Cloudflare now and then hands out a registration that never answers: get a new one.
                        if (attempt == 0) Warp.forget(dir);
                    }
                }
                synchronized (Online.class) {
                    warp = w;
                    warpStarting = false;
                    boolean still;
                    synchronized (Store.get()) {
                        still = Store.get().warp;
                    }
                    if (w != null && still) YT.setAudioProxy(w.proxy());
                }
            }
        }, "warp-start");
        t.setDaemon(true);
        t.start();
    }

    static synchronized String warpStatus() {
        if (warp != null) return "connected";
        return warpStarting ? "connecting…" : "off";
    }

    // ------------------------------------------------------------ sign-in

    static String cookie() {
        try {
            return COOKIE.isFile() ? new String(Files.readAllBytes(COOKIE.toPath()), StandardCharsets.UTF_8).trim() : null;
        } catch (IOException e) {
            return null;
        }
    }

    static void setCookie(String c) throws IOException {
        if (c == null) {
            COOKIE.delete();
            YT.setCookie(null);
            return;
        }
        Store.DATA.mkdirs();
        Files.write(COOKIE.toPath(), c.trim().getBytes(StandardCharsets.UTF_8));
        try {
            Files.setPosixFilePermissions(COOKIE.toPath(), PosixFilePermissions.fromString("rw-------"));
        } catch (Exception ignored) {
        }
        YT.setCookie(c.trim());
    }

    // ------------------------------------------------------------ imports

    interface Progress {
        void update(String text);
    }

    /** Saves a YouTube playlist's songs and creates (or refreshes) a playlist with them. */
    static int importPlaylist(String idOrUrl, Progress p) throws IOException {
        p.update("Reading playlist…");
        Yt.Playlist pl = YT.playlist(idOrUrl);
        Store st = Store.get();
        List<Song> songs = new ArrayList<Song>();
        for (Yt.Track t : pl.tracks) songs.add(st.put(Song.of(t), true));
        synchronized (st) {
            Store.Playlist target = null;
            for (Store.Playlist x : st.playlists) if (pl.id != null && pl.id.equals(x.ytId)) target = x;
            if (target == null) {
                target = st.createPlaylist(pl.title == null ? "YouTube playlist" : pl.title);
                target.ytId = pl.id;
            }
            target.ids.clear();
            st.addToPlaylist(target, songs);
        }
        return songs.size();
    }

    // ------------------------------------------------------------ offline downloads

    private static final ExecutorService DL = Executors.newSingleThreadExecutor(new java.util.concurrent.ThreadFactory() {
        public Thread newThread(Runnable r) {
            Thread t = new Thread(r, "downloads");
            t.setDaemon(true);
            return t;
        }
    });
    private static final Map<String, Integer> progress = new LinkedHashMap<String, Integer>();
    private static final List<Runnable> dlListeners = new CopyOnWriteArrayList<Runnable>();

    static void addDownloadListener(Runnable r) {
        dlListeners.add(r);
    }

    /** The downloaded file of a YouTube song, or null. */
    static File offline(String videoId) {
        for (String ext : new String[] {".m4a", ".webm"}) {
            File f = new File(OFFLINE, videoId + ext);
            if (f.isFile()) return f;
        }
        return null;
    }

    static synchronized String downloadStatus() {
        if (progress.isEmpty()) return null;
        Map.Entry<String, Integer> first = progress.entrySet().iterator().next();
        Song s = Store.get().song("yt:" + first.getKey());
        return "Downloading " + (s != null ? s.title : first.getKey()) + " " + Math.max(0, first.getValue()) + "%"
                + (progress.size() > 1 ? " (" + (progress.size() - 1) + " more)" : "");
    }

    static synchronized boolean downloading(String videoId) {
        return progress.containsKey(videoId);
    }

    static void download(List<Song> songs) {
        for (final Song s : songs) {
            if (!s.isYt() || offline(s.videoId()) != null) continue;
            synchronized (Online.class) {
                if (progress.containsKey(s.videoId())) continue;
                progress.put(s.videoId(), -1);
            }
            Store.get().put(s, true);
            DL.execute(new Runnable() {
                public void run() {
                    try {
                        fetch(s.videoId());
                    } catch (Exception e) {
                        System.err.println("sori: download " + s.videoId() + " failed: " + e.getMessage());
                    } finally {
                        synchronized (Online.class) {
                            progress.remove(s.videoId());
                        }
                        fire();
                    }
                }
            });
        }
        fire();
    }

    private static void fetch(String videoId) throws IOException {
        Yt.Stream s = YT.stream(videoId);
        String ext = s.mime != null && s.mime.contains("webm") ? ".webm" : ".m4a";
        OFFLINE.mkdirs();
        File part = new File(OFFLINE, videoId + ext + ".part");
        long chunk = 2L << 20, got = 0;
        byte[] buf = new byte[64 * 1024];
        int lastPct = -1;
        FileOutputStream out = new FileOutputStream(part);
        try {
            while (got < s.size) {
                long end = Math.min(s.size, got + chunk) - 1;
                HttpURLConnection c = null;
                InputStream in = null;
                for (int attempt = 0; in == null; attempt++) {
                    try {
                        c = YT.openStream(s, got, end);
                        int code = c.getResponseCode();
                        if (code != 206 && code != 200) throw new IOException("upstream HTTP " + code);
                        in = c.getInputStream();
                    } catch (IOException e) {
                        if (c != null) c.disconnect();
                        if (attempt >= 3) throw e;
                        Yt.Stream fresh = YT.restream(videoId, s);
                        if (fresh.size != s.size) throw new IOException("YouTube switched to a different stream");
                        s = fresh;
                    }
                }
                try {
                    for (int r; (r = in.read(buf)) > 0; ) {
                        out.write(buf, 0, r);
                        got += r;
                    }
                } finally {
                    in.close();
                    c.disconnect();
                }
                int pct = (int) (got * 100 / s.size);
                if (pct != lastPct) {
                    lastPct = pct;
                    synchronized (Online.class) {
                        progress.put(videoId, pct);
                    }
                    fire();
                }
            }
        } finally {
            out.close();
        }
        if (got != s.size || !part.renameTo(new File(OFFLINE, videoId + ext))) {
            part.delete();
            throw new IOException("incomplete download");
        }
    }

    static int deleteDownloads() {
        int n = 0;
        File[] fs = OFFLINE.listFiles();
        if (fs != null) for (File f : fs) if (f.delete()) n++;
        fire();
        return n;
    }

    static long offlineBytes() {
        long n = 0;
        File[] fs = OFFLINE.listFiles();
        if (fs != null) for (File f : fs) n += f.length();
        return n;
    }

    private static void fire() {
        SwingUtilities.invokeLater(new Runnable() {
            public void run() {
                for (Runnable r : dlListeners) r.run();
            }
        });
    }
}
