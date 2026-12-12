package com.sori.desktop;

import com.sori.plus.net.Json;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/** Finds audio files in the music folders and reads their tags with ffprobe. */
final class Scanner {
    private static final Set<String> EXT = new HashSet<String>(java.util.Arrays.asList(
            "mp3", "m4a", "aac", "flac", "ogg", "oga", "opus", "wav", "wma", "alac", "ape", "mka", "webm", "aiff", "aif"));
    private static volatile boolean running;

    private Scanner() {
    }

    /** Scans in the background; songs appear as they are read. */
    static void scanAsync() {
        if (running) return;
        running = true;
        Thread t = new Thread(new Runnable() {
            public void run() {
                try {
                    scan();
                } finally {
                    running = false;
                }
            }
        }, "scanner");
        t.setDaemon(true);
        t.start();
    }

    /** Scans in the calling thread (for the screenshot harness). */
    static void scanNow() {
        scan();
    }

    static boolean running() {
        return running;
    }

    private static void scan() {
        final Store st = Store.get();
        List<File> roots = new ArrayList<File>();
        synchronized (st) {
            for (String d : st.musicDirs) roots.add(new File(d));
        }
        List<File> found = new ArrayList<File>();
        for (File r : roots) walk(r, found, 0);
        final Set<String> present = new HashSet<String>();
        ExecutorService pool = Executors.newFixedThreadPool(4);
        for (final File f : found) {
            present.add(f.getAbsolutePath());
            final Song have = st.song(f.getAbsolutePath());
            // ffprobe again only if the file changed since we read it (added = file time for local songs).
            if (have != null && have.saved && have.added == f.lastModified()) continue;
            pool.execute(new Runnable() {
                public void run() {
                    Song s = probe(f);
                    if (s == null) return;
                    synchronized (st) {
                        Song cur = st.songs.get(s.id);
                        if (cur != null) {
                            cur.title = s.title;
                            cur.artist = s.artist;
                            cur.album = s.album;
                            cur.albumArtist = s.albumArtist;
                            cur.durationMs = s.durationMs;
                            cur.trackNo = s.trackNo;
                            cur.year = s.year;
                            cur.added = s.added;
                            cur.saved = true;
                            st.changed();
                        } else {
                            s.saved = true;
                            st.songs.put(s.id, s);
                            st.changed();
                        }
                    }
                }
            });
        }
        pool.shutdown();
        try {
            pool.awaitTermination(1, TimeUnit.HOURS);
        } catch (InterruptedException ignored) {
        }
        // Local songs that were not found this time (deleted, or their folder was removed) leave the library.
        synchronized (st) {
            for (Song s : st.songs.values()) {
                if (!s.isYt() && s.saved && !present.contains(s.id)) s.saved = false;
            }
            st.changed();
        }
    }

    private static void walk(File dir, List<File> out, int depth) {
        File[] list = dir.listFiles();
        if (list == null || depth > 20) return;
        for (File f : list) {
            if (f.getName().startsWith(".")) continue;
            if (f.isDirectory()) walk(f, out, depth + 1);
            else {
                String n = f.getName();
                int dot = n.lastIndexOf('.');
                if (dot > 0 && EXT.contains(n.substring(dot + 1).toLowerCase(Locale.ROOT))) out.add(f);
            }
        }
    }

    static Song probe(File f) {
        try {
            Process p = new ProcessBuilder("ffprobe", "-v", "quiet", "-print_format", "json", "-show_format", f.getAbsolutePath())
                    .redirectErrorStream(true).start();
            String out = readAll(p.getInputStream());
            p.waitFor(30, TimeUnit.SECONDS);
            Object j = Json.parse(out);
            Object tags = Json.at(j, "format", "tags");
            Song s = new Song();
            s.id = f.getAbsolutePath();
            String title = tag(tags, "title");
            String name = f.getName();
            s.title = title != null && !title.trim().isEmpty() ? title.trim() : name.substring(0, name.lastIndexOf('.'));
            s.artist = nz(tag(tags, "artist"));
            s.album = nz(tag(tags, "album"));
            s.albumArtist = nz(tag(tags, "album_artist"));
            String d = Json.str(j, "format", "duration");
            if (d != null) s.durationMs = Math.round(Double.parseDouble(d) * 1000);
            s.trackNo = leadingInt(tag(tags, "track"));
            s.year = leadingInt(tag(tags, "date"));
            if (s.year < 1000) s.year = 0;
            s.added = f.lastModified();
            if (s.durationMs <= 0) return null; // not something ffprobe can play
            return s;
        } catch (Exception e) {
            System.err.println("sori: could not read tags of " + f + ": " + e);
            return null;
        }
    }

    private static String tag(Object tags, String key) {
        if (!(tags instanceof Map)) return null;
        for (Map.Entry<?, ?> e : ((Map<?, ?>) tags).entrySet()) {
            if (String.valueOf(e.getKey()).equalsIgnoreCase(key)) return String.valueOf(e.getValue());
        }
        return null;
    }

    private static int leadingInt(String s) {
        if (s == null) return 0;
        int n = 0, i = 0;
        s = s.trim();
        while (i < s.length() && Character.isDigit(s.charAt(i)) && i < 9) n = n * 10 + (s.charAt(i++) - '0');
        return n;
    }

    private static String nz(String s) {
        return s == null ? "" : s.trim();
    }

    static String readAll(InputStream in) throws java.io.IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        for (int n; (n = in.read(buf)) > 0; ) b.write(buf, 0, n);
        in.close();
        return new String(b.toByteArray(), StandardCharsets.UTF_8);
    }
}
