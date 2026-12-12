package com.sori.desktop;

import com.sori.plus.net.Json;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import javax.swing.SwingUtilities;

/**
 * Everything the app remembers, in one JSON file (~/.local/share/sori/library.json): songs,
 * playlists, favourites, play counts, recently played, the queue and settings.
 * All access is synchronized on the Store; listeners are called on the Swing thread.
 */
final class Store {
    static final class Playlist {
        String name;
        String ytId;
        long modified;
        final List<String> ids = new ArrayList<String>();
    }

    static final File DATA = new File(env("XDG_DATA_HOME", System.getProperty("user.home") + "/.local/share"), "sori");
    static final File CACHE = new File(env("XDG_CACHE_HOME", System.getProperty("user.home") + "/.cache"), "sori");

    private static final Store INSTANCE = new Store();

    static Store get() {
        return INSTANCE;
    }

    private final File file = new File(DATA, "library.json");
    final Map<String, Song> songs = new LinkedHashMap<String, Song>();
    final List<Playlist> playlists = new ArrayList<Playlist>();
    final LinkedHashSet<String> favorites = new LinkedHashSet<String>();
    final Map<String, Integer> plays = new LinkedHashMap<String, Integer>();
    final List<String> recent = new ArrayList<String>();
    final List<String> musicDirs = new ArrayList<String>();
    final List<String> queue = new ArrayList<String>();
    int queueIndex;
    long queuePosition;
    boolean shuffle;
    int repeat; // 0 off, 1 all, 2 one
    int volume = 80;
    boolean warp;
    boolean lyricsShown = true;

    private final List<Runnable> listeners = new CopyOnWriteArrayList<Runnable>();
    private boolean savePending, notifyPending;

    private Store() {
        load();
    }

    // ------------------------------------------------------------ change tracking

    void addListener(Runnable r) {
        listeners.add(r);
    }

    /** Something visible changed: refresh views (coalesced) and save soon. */
    void changed() {
        synchronized (this) {
            saveSoon();
            if (notifyPending) return;
            notifyPending = true;
        }
        SwingUtilities.invokeLater(new Runnable() {
            public void run() {
                synchronized (Store.this) {
                    notifyPending = false;
                }
                for (Runnable r : listeners) r.run();
            }
        });
    }

    synchronized void saveSoon() {
        if (savePending) return;
        savePending = true;
        Thread t = new Thread(new Runnable() {
            public void run() {
                try {
                    Thread.sleep(1500);
                } catch (InterruptedException ignored) {
                }
                save();
            }
        }, "store-save");
        t.setDaemon(false);
        t.start();
    }

    // ------------------------------------------------------------ queries

    synchronized List<Song> library() {
        List<Song> out = new ArrayList<Song>();
        for (Song s : songs.values()) if (s.saved) out.add(s);
        return out;
    }

    synchronized Song song(String id) {
        return songs.get(id);
    }

    synchronized List<Song> songs(Collection<String> ids) {
        List<Song> out = new ArrayList<Song>();
        for (String id : ids) {
            Song s = songs.get(id);
            if (s != null) out.add(s);
        }
        return out;
    }

    synchronized boolean isFavorite(String id) {
        return favorites.contains(id);
    }

    synchronized int playCount(String id) {
        Integer n = plays.get(id);
        return n == null ? 0 : n;
    }

    // ------------------------------------------------------------ updates

    /** Adds or refreshes a song; returns the stored instance. */
    synchronized Song put(Song s, boolean save) {
        Song have = songs.get(s.id);
        if (have == null && save && s.isYt()) {
            // YouTube often has the same song twice (album track and a separate upload): keep one.
            Song twin = twin(s);
            if (twin != null) {
                if (s.trackNo > 0 && twin.trackNo <= 0) {
                    replaceId(twin.id, s);
                    have = s;
                } else {
                    return twin;
                }
            }
        }
        if (have == null) {
            if (s.added == 0) s.added = System.currentTimeMillis();
            songs.put(s.id, s);
            have = s;
        } else if (have != s) {
            have.merge(s);
        }
        if (save && !have.saved) {
            have.saved = true;
            have.added = System.currentTimeMillis();
        }
        changed();
        return have;
    }

    /** A saved YouTube song with the same title and album as s, or null. */
    private Song twin(Song s) {
        if (s.album.isEmpty()) return null;
        for (Song o : songs.values()) {
            if (o.saved && o.isYt() && !o.id.equals(s.id) && o.title.equalsIgnoreCase(s.title) && o.album.equalsIgnoreCase(s.album)
                    && o.primaryArtist().equalsIgnoreCase(s.primaryArtist())) return o;
        }
        return null;
    }

    /** Swaps song oldId for s everywhere (library, favourites, playlists, plays, history, queue). */
    private void replaceId(String oldId, Song s) {
        Song old = songs.remove(oldId);
        s.added = old != null ? old.added : System.currentTimeMillis();
        s.saved = true;
        songs.put(s.id, s);
        if (favorites.remove(oldId)) favorites.add(s.id);
        for (Playlist p : playlists) for (int i = 0; i < p.ids.size(); i++) if (p.ids.get(i).equals(oldId)) p.ids.set(i, s.id);
        Integer n = plays.remove(oldId);
        if (n != null) plays.put(s.id, n + playCount(s.id));
        int r = recent.indexOf(oldId);
        if (r >= 0) recent.set(r, s.id);
        for (int i = 0; i < queue.size(); i++) if (queue.get(i).equals(oldId)) queue.set(i, s.id);
    }

    synchronized void unsave(Song s) {
        Song have = songs.get(s.id);
        if (have != null) have.saved = false;
        changed();
    }

    synchronized void toggleFavorite(Song s) {
        put(s, false);
        if (!favorites.remove(s.id)) favorites.add(s.id);
        changed();
    }

    synchronized void recordPlay(Song s) {
        put(s, false);
        plays.put(s.id, playCount(s.id) + 1);
        recent.remove(s.id);
        recent.add(0, s.id);
        while (recent.size() > 100) recent.remove(recent.size() - 1);
        changed();
    }

    synchronized Playlist createPlaylist(String name) {
        Playlist p = new Playlist();
        p.name = uniqueName(name);
        p.modified = System.currentTimeMillis();
        playlists.add(p);
        changed();
        return p;
    }

    synchronized String uniqueName(String name) {
        String n = name;
        for (int i = 2; playlistNamed(n) != null; i++) n = name + " (" + i + ")";
        return n;
    }

    synchronized Playlist playlistNamed(String name) {
        for (Playlist p : playlists) if (p.name.equalsIgnoreCase(name)) return p;
        return null;
    }

    synchronized void addToPlaylist(Playlist p, List<Song> add) {
        for (Song s : add) {
            put(s, false);
            p.ids.add(s.id);
        }
        p.modified = System.currentTimeMillis();
        changed();
    }

    synchronized void deletePlaylist(Playlist p) {
        playlists.remove(p);
        changed();
    }

    synchronized void setQueue(List<Song> q, int index) {
        queue.clear();
        for (Song s : q) {
            Song have = songs.get(s.id);
            if (have == null) songs.put(s.id, s);
            queue.add(s.id);
        }
        queueIndex = index;
        saveSoon();
    }

    // ------------------------------------------------------------ persistence

    private void load() {
        if (!file.isFile()) {
            File music = new File(System.getProperty("user.home"), "Music");
            musicDirs.add(music.getPath());
            return;
        }
        try {
            Object j = Json.parse(new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8));
            for (Object o : Json.list(j, "songs")) {
                Song s = Song.fromJson(o);
                if (s.id != null) songs.put(s.id, s);
            }
            for (Object o : Json.list(j, "playlists")) {
                Playlist p = new Playlist();
                p.name = Json.str(o, "name");
                p.ytId = Json.str(o, "ytId");
                p.modified = Song.num(Json.at(o, "modified"));
                for (Object id : Json.list(o, "ids")) p.ids.add(String.valueOf(id));
                if (p.name != null) playlists.add(p);
            }
            for (Object id : Json.list(j, "favorites")) favorites.add(String.valueOf(id));
            Object pl = Json.at(j, "plays");
            if (pl instanceof Map) {
                for (Map.Entry<?, ?> e : ((Map<?, ?>) pl).entrySet()) plays.put(String.valueOf(e.getKey()), (int) Song.num(e.getValue()));
            }
            for (Object id : Json.list(j, "recent")) recent.add(String.valueOf(id));
            for (Object d : Json.list(j, "musicDirs")) musicDirs.add(String.valueOf(d));
            for (Object id : Json.list(j, "queue")) queue.add(String.valueOf(id));
            queueIndex = (int) Song.num(Json.at(j, "queueIndex"));
            queuePosition = Song.num(Json.at(j, "queuePosition"));
            shuffle = Boolean.TRUE.equals(Json.at(j, "shuffle"));
            repeat = (int) Song.num(Json.at(j, "repeat"));
            Object v = Json.at(j, "volume");
            if (v instanceof Number) volume = ((Number) v).intValue();
            warp = Boolean.TRUE.equals(Json.at(j, "warp"));
            lyricsShown = !Boolean.FALSE.equals(Json.at(j, "lyricsShown"));
        } catch (Exception e) {
            System.err.println("sori: could not read " + file + ": " + e);
            // Keep the broken file for inspection rather than overwriting it with an empty library.
            file.renameTo(new File(DATA, "library.json.broken-" + System.currentTimeMillis()));
        }
    }

    void save() {
        String text;
        synchronized (this) {
            savePending = false;
            List<Object> ss = new ArrayList<Object>();
            for (Song s : songs.values()) {
                // Forget songs that are neither saved nor referenced anywhere.
                if (s.saved || favorites.contains(s.id) || queue.contains(s.id) || recent.contains(s.id) || inPlaylist(s.id)) ss.add(s.toJson());
            }
            List<Object> ps = new ArrayList<Object>();
            for (Playlist p : playlists) ps.add(Json.obj("name", p.name, "ytId", p.ytId, "modified", p.modified, "ids", new ArrayList<Object>(p.ids)));
            Map<String, Object> pl = new LinkedHashMap<String, Object>(plays);
            text = Json.write(Json.obj("version", 1, "songs", ss, "playlists", ps, "favorites", new ArrayList<Object>(favorites),
                    "plays", pl, "recent", new ArrayList<Object>(recent), "musicDirs", new ArrayList<Object>(musicDirs),
                    "queue", new ArrayList<Object>(queue), "queueIndex", queueIndex, "queuePosition", queuePosition,
                    "shuffle", shuffle, "repeat", repeat, "volume", volume, "warp", warp, "lyricsShown", lyricsShown));
        }
        try {
            DATA.mkdirs();
            File tmp = new File(DATA, "library.json.tmp");
            Files.write(tmp.toPath(), text.getBytes(StandardCharsets.UTF_8));
            Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            System.err.println("sori: could not save library: " + e);
        }
    }

    private boolean inPlaylist(String id) {
        for (Playlist p : playlists) if (p.ids.contains(id)) return true;
        return false;
    }

    private static String env(String k, String def) {
        String v = System.getenv(k);
        return v == null || v.isEmpty() ? def : v;
    }
}
