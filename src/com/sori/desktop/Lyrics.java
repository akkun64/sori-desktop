package com.sori.desktop;

import com.sori.plus.net.Json;

import java.io.File;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Lyrics: a .lrc file next to a local song, else LRCLIB (lrclib.net), cached in ~/.cache/sori/lyrics. */
final class Lyrics {
    static final class Line {
        final long ms;
        final String text;

        Line(long ms, String text) {
            this.ms = ms;
            this.text = text;
        }
    }

    /** Parsed lyrics: synced lines have times; plain lyrics have ms = -1. */
    static final class Text {
        final List<Line> lines = new ArrayList<Line>();
        boolean synced;

        /** Index of the line being sung at ms, or -1. */
        int at(long ms) {
            if (!synced) return -1;
            int found = -1;
            for (int i = 0; i < lines.size(); i++) {
                if (lines.get(i).ms <= ms) found = i;
                else break;
            }
            return found;
        }
    }

    private static final File DIR = new File(Store.CACHE, "lyrics");
    private static final Pattern STAMP = Pattern.compile("\\[(\\d+):(\\d+)(?:[.:](\\d+))?\\]");

    private Lyrics() {
    }

    /** Loads (blocking) the lyrics of a song, or null if there are none. */
    static Text load(Song s) {
        try {
            String raw = null;
            if (!s.isYt()) {
                String p = s.id;
                File lrc = new File(p.substring(0, p.lastIndexOf('.')) + ".lrc");
                if (lrc.isFile()) raw = new String(Files.readAllBytes(lrc.toPath()), StandardCharsets.UTF_8);
            }
            if (raw == null) raw = cached(s);
            return raw == null ? null : parse(raw);
        } catch (Exception e) {
            System.err.println("sori: lyrics for " + s.title + ": " + e);
            return null;
        }
    }

    private static String cached(Song s) throws Exception {
        String name = s.isYt() ? s.videoId() : sha1(s.id);
        File f = new File(DIR, name + ".lrc"), none = new File(DIR, name + ".none");
        if (f.isFile()) return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
        // A miss is remembered for a day, so songs without lyrics don't hit the network each time.
        if (none.isFile() && System.currentTimeMillis() - none.lastModified() < 86400000L) return null;
        String lyric = fetch(s.title, s.artist, s.album, s.durationMs);
        DIR.mkdirs();
        if (lyric == null) {
            none.createNewFile();
            none.setLastModified(System.currentTimeMillis());
            return null;
        }
        Files.write(f.toPath(), lyric.getBytes(StandardCharsets.UTF_8));
        return lyric;
    }

    /** The best LRCLIB match: synced lyrics if there are any, else plain. */
    static String fetch(String title, String artist, String album, long durationMs) throws Exception {
        if (title == null || title.isEmpty()) return null;
        String primaryArtist = artist == null ? "" : artist.split(",| & | feat\\.| ft\\.")[0].trim();
        String cleanTitle = title.replaceAll("\\s*[(\\[](feat\\.|ft\\.|with |Official|Remaster)[^)\\]]*[)\\]]", "").trim();
        StringBuilder q = new StringBuilder("https://lrclib.net/api/get?track_name=").append(enc(cleanTitle))
                .append("&artist_name=").append(enc(primaryArtist));
        if (album != null && !album.isEmpty()) q.append("&album_name=").append(enc(album));
        if (durationMs > 0) q.append("&duration=").append(Math.round(durationMs / 1000.0));
        String best = pick(get(q.toString()));
        if (best != null) return best;
        // Fuzzy search; prefer synced results whose length is within 5 s of the song.
        Object list = get("https://lrclib.net/api/search?track_name=" + enc(cleanTitle) + "&artist_name=" + enc(primaryArtist));
        String plain = null;
        if (list instanceof List) {
            for (Object o : (List<?>) list) {
                Object d = Json.at(o, "duration");
                boolean close = durationMs <= 0 || !(d instanceof Number) || Math.abs(((Number) d).doubleValue() - durationMs / 1000.0) <= 5;
                if (!close) continue;
                String synced = Json.str(o, "syncedLyrics");
                if (synced != null && !synced.isEmpty()) return synced;
                if (plain == null) plain = Json.str(o, "plainLyrics");
            }
        }
        return plain != null && !plain.isEmpty() ? plain : null;
    }

    private static String pick(Object o) {
        if (o == null) return null;
        String s = Json.str(o, "syncedLyrics");
        if (s != null && !s.isEmpty()) return s;
        s = Json.str(o, "plainLyrics");
        return s != null && !s.isEmpty() ? s : null;
    }

    private static Object get(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(10000);
        c.setReadTimeout(15000);
        c.setRequestProperty("User-Agent", "sori-desktop/1.0");
        int code = c.getResponseCode();
        if (code == 404) return null;
        if (code != 200) throw new java.io.IOException("lrclib HTTP " + code);
        InputStream in = c.getInputStream();
        try {
            return Json.parse(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        } finally {
            in.close();
        }
    }

    static Text parse(String raw) {
        Text t = new Text();
        List<Line> timed = new ArrayList<Line>();
        for (String l : raw.split("\r?\n")) {
            Matcher m = STAMP.matcher(l);
            List<Long> times = new ArrayList<Long>();
            int end = 0;
            while (m.find() && m.start() == end) {
                long ms = Long.parseLong(m.group(1)) * 60000 + Long.parseLong(m.group(2)) * 1000;
                if (m.group(3) != null) {
                    String f = m.group(3);
                    ms += f.length() == 1 ? Long.parseLong(f) * 100 : f.length() == 2 ? Long.parseLong(f) * 10 : Long.parseLong(f.substring(0, 3));
                }
                times.add(ms);
                end = m.end();
            }
            String text = l.substring(end).trim();
            if (!times.isEmpty()) {
                for (long ms : times) timed.add(new Line(ms, text));
            } else if (!l.matches("\\s*\\[[a-zA-Z]+:.*\\]\\s*")) {
                t.lines.add(new Line(-1, l.trim()));
            }
        }
        if (!timed.isEmpty()) {
            timed.sort((a, b) -> Long.compare(a.ms, b.ms));
            t.lines.clear();
            t.lines.addAll(timed);
            t.synced = true;
        }
        while (!t.lines.isEmpty() && t.lines.get(t.lines.size() - 1).text.isEmpty()) t.lines.remove(t.lines.size() - 1);
        return t.lines.isEmpty() ? null : t;
    }

    private static String enc(String s) throws Exception {
        return URLEncoder.encode(s, "UTF-8");
    }

    private static String sha1(String s) throws Exception {
        byte[] d = MessageDigest.getInstance("SHA-1").digest(s.getBytes(StandardCharsets.UTF_8));
        StringBuilder b = new StringBuilder();
        for (byte x : d) b.append(String.format("%02x", x));
        return b.toString();
    }
}
