package com.sori.desktop;

import com.sori.plus.net.Json;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.StandardProtocolFamily;
import java.net.UnixDomainSocketAddress;
import java.nio.ByteBuffer;
import java.nio.channels.Channels;
import java.nio.channels.SocketChannel;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.concurrent.CopyOnWriteArrayList;

import javax.swing.SwingUtilities;

/**
 * The queue and playback. Audio is played by an mpv process we control over its JSON IPC socket;
 * local files go to mpv directly, YouTube songs through the offline copy or the StreamServer.
 */
final class Player {
    private static final Player INSTANCE = new Player();

    static Player get() {
        return INSTANCE;
    }

    private final List<Song> queue = new ArrayList<Song>();
    /** Play order: indexes into queue (shuffled when shuffle is on). */
    private final List<Integer> order = new ArrayList<Integer>();
    private int pos = -1; // index into order
    private volatile boolean playing;
    private volatile long positionMs, durationMs;
    private volatile String error;
    private final List<Runnable> listeners = new CopyOnWriteArrayList<Runnable>();
    private Process mpv;
    private SocketChannel ipc;
    private final Object writeLock = new Object();
    private boolean loaded; // mpv has the current song loaded
    private long pendingSeek = -1;
    private int requestId;
    private final Random random = new Random();

    private Player() {
    }

    void addListener(Runnable r) {
        listeners.add(r);
    }

    private void fire() {
        SwingUtilities.invokeLater(new Runnable() {
            public void run() {
                for (Runnable r : listeners) r.run();
            }
        });
    }

    // ------------------------------------------------------------ state

    synchronized Song current() {
        return pos >= 0 && pos < order.size() ? queue.get(order.get(pos)) : null;
    }

    synchronized List<Song> queue() {
        return new ArrayList<Song>(queue);
    }

    /** The queue in play order, and the index of the current song in it. */
    synchronized List<Song> upNext() {
        List<Song> out = new ArrayList<Song>();
        for (int i : order) out.add(queue.get(i));
        return out;
    }

    synchronized int orderPosition() {
        return pos;
    }

    boolean playing() {
        return playing;
    }

    long position() {
        return positionMs;
    }

    long duration() {
        Song s = current();
        return durationMs > 0 ? durationMs : s != null ? s.durationMs : 0;
    }

    /** For the screenshot harness: pretend to be at ms. */
    void testPosition(long ms, boolean isPlaying) {
        positionMs = ms;
        playing = isPlaying;
        fireLater();
    }

    String error() {
        return error;
    }

    // ------------------------------------------------------------ queue control

    /** Replaces the queue with list and plays list[start]. */
    void play(List<Song> list, int start) {
        play(list, start, false);
    }

    void play(List<Song> list, int start, boolean shuffleAll) {
        if (list.isEmpty()) return;
        Store st = Store.get();
        synchronized (this) {
            queue.clear();
            for (Song s : list) queue.add(s);
            if (shuffleAll) {
                synchronized (st) {
                    st.shuffle = true;
                }
                start = random.nextInt(list.size());
            }
            pos = buildOrder(start);
        }
        saveQueue();
        load(0, true);
    }

    /** Adds songs after the current one (or at the end). */
    void enqueue(List<Song> songs, boolean next) {
        synchronized (this) {
            if (queue.isEmpty()) {
                queue.addAll(songs);
                pos = buildOrder(0);
            } else {
                int at = next ? pos + 1 : order.size();
                for (Song s : songs) {
                    queue.add(s);
                    order.add(Math.min(at++, order.size()), queue.size() - 1);
                }
                fireLater();
                saveQueue();
                return;
            }
        }
        saveQueue();
        load(0, true);
    }

    /** Plays the song at index i of upNext(). */
    void jump(int i) {
        synchronized (this) {
            if (i < 0 || i >= order.size()) return;
            pos = i;
        }
        load(0, true);
    }

    void removeFromQueue(int i) {
        boolean wasCurrent;
        synchronized (this) {
            if (i < 0 || i >= order.size()) return;
            wasCurrent = i == pos;
            int qi = order.remove(i);
            queue.remove(qi);
            for (int k = 0; k < order.size(); k++) if (order.get(k) > qi) order.set(k, order.get(k) - 1);
            if (i < pos) pos--;
            if (pos >= order.size()) pos = order.size() - 1;
        }
        saveQueue();
        if (wasCurrent) {
            if (current() != null) load(0, playing);
            else stop();
        } else fireLater();
    }

    /** Rebuilds the play order around queue[start]; returns start's place in it. */
    private int buildOrder(int start) {
        order.clear();
        for (int i = 0; i < queue.size(); i++) order.add(i);
        boolean shuffle;
        synchronized (Store.get()) {
            shuffle = Store.get().shuffle;
        }
        if (!shuffle) return start; // in list order, with the songs before it reachable with Previous
        order.remove(Integer.valueOf(start));
        Collections.shuffle(order, random);
        order.add(0, start);
        return 0;
    }

    void toggleShuffle() {
        Store st = Store.get();
        synchronized (st) {
            st.shuffle = !st.shuffle;
        }
        synchronized (this) {
            if (queue.isEmpty()) return;
            pos = buildOrder(order.get(Math.max(0, pos)));
        }
        st.changed();
        saveQueue();
        fireLater();
    }

    void cycleRepeat() {
        Store st = Store.get();
        synchronized (st) {
            st.repeat = (st.repeat + 1) % 3;
        }
        st.changed();
        fireLater();
    }

    void next() {
        advance(true, false);
    }

    void previous() {
        if (positionMs > 3000) {
            seek(0);
            return;
        }
        synchronized (this) {
            if (order.isEmpty()) return;
            if (pos > 0) pos--;
            else {
                int repeat;
                synchronized (Store.get()) {
                    repeat = Store.get().repeat;
                }
                if (repeat != 1) {
                    seek(0);
                    return;
                }
                pos = order.size() - 1;
            }
        }
        load(0, true);
    }

    /** Song finished (auto = true) or Next pressed. */
    private void advance(boolean user, boolean auto) {
        int repeat;
        synchronized (Store.get()) {
            repeat = Store.get().repeat;
        }
        boolean play = true;
        synchronized (this) {
            if (order.isEmpty()) return;
            if (auto && repeat == 2) {
                // repeat one: the same song again
            } else if (pos + 1 < order.size()) {
                pos++;
            } else {
                // End of the queue: wrap around; without repeat all, stop on the first song.
                pos = 0;
                play = repeat == 1;
            }
        }
        load(0, play);
    }

    void playPause() {
        if (current() == null) {
            List<Song> lib = Store.get().library();
            if (!lib.isEmpty()) play(lib, 0, true);
            return;
        }
        if (!loaded) {
            load(positionMs, true);
            return;
        }
        playing = !playing;
        send("set_property", "pause", !playing);
        fireLater();
    }

    void seek(long ms) {
        positionMs = ms;
        if (!loaded) {
            pendingSeek = ms;
            fireLater();
            return;
        }
        send("seek", ms / 1000.0, "absolute");
        fireLater();
    }

    void setVolume(int v) {
        v = Math.max(0, Math.min(130, v));
        Store st = Store.get();
        synchronized (st) {
            st.volume = v;
        }
        st.saveSoon();
        send("set_property", "volume", v);
        fireLater();
    }

    void stop() {
        playing = false;
        loaded = false;
        send("stop");
        fireLater();
    }

    /** Restores the queue saved last time, paused at the same place. */
    void restore() {
        Store st = Store.get();
        List<Song> saved;
        int index;
        long at;
        synchronized (st) {
            saved = st.songs(st.queue);
            index = st.queueIndex;
            at = st.queuePosition;
        }
        if (saved.isEmpty()) return;
        synchronized (this) {
            queue.addAll(saved);
            pos = buildOrder(Math.max(0, Math.min(queue.size() - 1, index)));
            positionMs = at;
        }
        fireLater();
    }

    private void saveQueue() {
        Store st = Store.get();
        List<Song> q;
        int qi;
        synchronized (this) {
            q = new ArrayList<Song>(queue);
            qi = pos >= 0 && pos < order.size() ? order.get(pos) : 0;
        }
        st.setQueue(q, qi);
    }

    // ------------------------------------------------------------ mpv

    private void load(long startMs, boolean play) {
        Song s = current();
        if (s == null) return;
        error = null;
        String target;
        if (s.isYt()) {
            File off = Online.offline(s.videoId());
            try {
                target = off != null ? off.getAbsolutePath() : StreamServer.get().url(s.videoId());
            } catch (IOException e) {
                error = e.getMessage();
                fireLater();
                return;
            }
        } else {
            target = s.id;
        }
        positionMs = startMs;
        durationMs = s.durationMs;
        playing = play;
        loaded = true;
        pendingSeek = -1;
        String title = s.title + (s.artist.isEmpty() ? "" : " - " + s.artist);
        String opts = "force-media-title=" + quoteOpt(title) + ",pause=" + (play ? "no" : "yes")
                + (startMs > 0 ? ",start=" + (startMs / 1000.0) : "");
        send("loadfile", target, "replace", -1, opts);
        if (play) Store.get().recordPlay(s);
        saveQueue();
        synchronized (Store.get()) {
            Store.get().queuePosition = startMs;
        }
        fireLater();
    }

    private static String quoteOpt(String v) {
        // mpv's "%n%" length-prefixed quoting handles any character.
        return "%" + v.getBytes(StandardCharsets.UTF_8).length + "%" + v;
    }

    /** Starts mpv and connects to it. */
    void start() throws IOException {
        String runtime = System.getenv("XDG_RUNTIME_DIR");
        File dir = runtime != null ? new File(runtime) : Store.CACHE;
        dir.mkdirs();
        File sock = new File(dir, "sori-mpv-" + ProcessHandle.current().pid() + ".sock");
        sock.delete();
        int vol;
        synchronized (Store.get()) {
            vol = Store.get().volume;
        }
        List<String> cmd = new ArrayList<String>(java.util.Arrays.asList("mpv", "--idle=yes", "--no-video", "--no-terminal",
                "--no-config", "--input-ipc-server=" + sock.getAbsolutePath(), "--volume=" + vol, "--volume-max=130",
                "--audio-client-name=Sori", "--cache=yes", "--demuxer-max-bytes=64MiB", "--gapless-audio=weak"));
        String extra = System.getenv("SORI_MPV_OPTS"); // e.g. "--ao=null" or "--audio-device=..."
        if (extra != null && !extra.trim().isEmpty()) cmd.addAll(java.util.Arrays.asList(extra.trim().split("\\s+")));
        mpv = new ProcessBuilder(cmd).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
        IOException last = null;
        for (int i = 0; i < 100 && ipc == null; i++) {
            try {
                if (sock.exists()) {
                    SocketChannel ch = SocketChannel.open(StandardProtocolFamily.UNIX);
                    ch.connect(UnixDomainSocketAddress.of(sock.toPath()));
                    ipc = ch;
                    break;
                }
            } catch (IOException e) {
                last = e;
            }
            try {
                Thread.sleep(50);
            } catch (InterruptedException ignored) {
            }
            if (!mpv.isAlive()) throw new IOException("mpv exited (code " + mpv.exitValue() + ")");
        }
        if (ipc == null) throw last != null ? last : new IOException("mpv did not open its control socket");
        sock.deleteOnExit();
        final SocketChannel ch = ipc;
        Thread reader = new Thread(new Runnable() {
            public void run() {
                try {
                    BufferedReader r = new BufferedReader(new InputStreamReader(Channels.newInputStream(ch), StandardCharsets.UTF_8));
                    for (String line; (line = r.readLine()) != null; ) onMessage(line);
                } catch (IOException ignored) {
                }
            }
        }, "mpv-events");
        reader.setDaemon(true);
        reader.start();
        send("observe_property", 1, "time-pos");
        send("observe_property", 2, "duration");
        Runtime.getRuntime().addShutdownHook(new Thread(new Runnable() {
            public void run() {
                synchronized (Store.get()) {
                    Store.get().queuePosition = positionMs;
                }
                Store.get().save();
                if (mpv != null) mpv.destroy();
            }
        }));
    }

    private long lastFire;

    private void onMessage(String line) {
        Object m;
        try {
            m = Json.parse(line);
        } catch (RuntimeException e) {
            return;
        }
        String event = Json.str(m, "event");
        if (event == null) return;
        if ("property-change".equals(event)) {
            String name = Json.str(m, "name");
            Object data = Json.at(m, "data");
            if ("time-pos".equals(name) && data instanceof Number) {
                positionMs = Math.round(((Number) data).doubleValue() * 1000);
                long now = System.currentTimeMillis();
                if (now - lastFire > 200) {
                    lastFire = now;
                    fire();
                }
                Store.get().queuePosition = positionMs; // saved with the next store write
            } else if ("duration".equals(name) && data instanceof Number) {
                durationMs = Math.round(((Number) data).doubleValue() * 1000);
                fire();
            }
        } else if ("file-loaded".equals(event)) {
            if (pendingSeek >= 0) {
                send("seek", pendingSeek / 1000.0, "absolute");
                pendingSeek = -1;
            }
            fire();
        } else if ("end-file".equals(event)) {
            String reason = Json.str(m, "reason");
            if ("eof".equals(reason)) {
                advance(false, true);
            } else if ("error".equals(reason)) {
                Song s = current();
                error = "Can't play " + (s != null ? s.title : "this song") + ": " + Json.str(m, "file_error");
                System.err.println("sori: " + error);
                loaded = false;
                playing = false;
                fire();
            }
        }
    }

    private void send(Object... command) {
        SocketChannel ch = ipc;
        if (ch == null) return;
        List<Object> cmd = new ArrayList<Object>();
        for (Object o : command) cmd.add(o);
        String text = Json.write(Json.obj("command", cmd, "request_id", ++requestId)) + "\n";
        synchronized (writeLock) {
            try {
                ByteBuffer b = ByteBuffer.wrap(text.getBytes(StandardCharsets.UTF_8));
                while (b.hasRemaining()) ch.write(b);
            } catch (IOException e) {
                System.err.println("sori: mpv went away: " + e.getMessage());
            }
        }
    }

    private void fireLater() {
        fire();
    }
}
