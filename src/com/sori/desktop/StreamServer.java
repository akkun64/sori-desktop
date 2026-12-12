package com.sori.desktop;

import com.sori.plus.yt.Yt;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * Local HTTP server mpv plays YouTube songs from (http://127.0.0.1:PORT/yt/ID). It fetches the
 * audio in 1 MiB ranges (direct or through WARP) and, when YouTube refuses a link, resolves a new
 * one and carries on, so playback survives expired links and temporary 403s.
 */
final class StreamServer {
    private static final long CHUNK = 1L << 20;
    private static StreamServer instance;

    private final ServerSocket server;
    private final Map<String, Yt.Stream> cache = new HashMap<String, Yt.Stream>();

    static synchronized StreamServer get() throws IOException {
        if (instance == null) instance = new StreamServer();
        return instance;
    }

    private StreamServer() throws IOException {
        server = new ServerSocket(0, 50, InetAddress.getLoopbackAddress());
        Thread t = new Thread(new Runnable() {
            public void run() {
                while (true) {
                    try {
                        final Socket s = server.accept();
                        Thread h = new Thread(new Runnable() {
                            public void run() {
                                handle(s);
                            }
                        }, "stream-conn");
                        h.setDaemon(true);
                        h.start();
                    } catch (IOException e) {
                        return;
                    }
                }
            }
        }, "stream-server");
        t.setDaemon(true);
        t.start();
    }

    String url(String videoId) {
        return "http://127.0.0.1:" + server.getLocalPort() + "/yt/" + videoId;
    }

    private Yt.Stream stream(String id) throws IOException {
        synchronized (cache) {
            Yt.Stream s = cache.get(id);
            if (s != null && s.expiresAt - System.currentTimeMillis() > 60_000) return s;
        }
        Yt.Stream s = Online.yt().stream(id);
        log("stream " + id + ": itag " + s.itag + ", " + s.size + " bytes, " + (s.viaWarp ? "through WARP" : "direct"));
        synchronized (cache) {
            cache.put(id, s);
        }
        return s;
    }

    private void handle(Socket sock) {
        try {
            sock.setSoTimeout(60_000);
            InputStream in = sock.getInputStream();
            OutputStream out = sock.getOutputStream();
            String[] lines = readHead(in).split("\r\n");
            String[] first = lines[0].split(" ");
            if (first.length < 2 || !first[1].startsWith("/yt/")) {
                reply(out, "404 Not Found");
                return;
            }
            boolean headOnly = "HEAD".equals(first[0]);
            String id = first[1].substring(4);
            long from = 0, to = -1;
            boolean ranged = false;
            for (String l : lines) {
                int c = l.indexOf(':');
                if (c > 0 && l.substring(0, c).trim().equalsIgnoreCase("range")) {
                    String v = l.substring(c + 1).trim();
                    if (v.startsWith("bytes=")) {
                        String[] r = v.substring(6).split("-", -1);
                        try {
                            from = Long.parseLong(r[0].trim());
                            if (r.length > 1 && !r[1].trim().isEmpty()) to = Long.parseLong(r[1].trim());
                            ranged = true;
                        } catch (NumberFormatException ignored) {
                        }
                    }
                }
            }
            Yt.Stream st;
            try {
                st = stream(id);
            } catch (IOException e) {
                log("resolve " + id + ": " + e.getMessage());
                reply(out, "502 Bad Gateway");
                return;
            }
            long total = st.size;
            if (to < 0 || to >= total) to = total - 1;
            if (from > to) {
                out.write(("HTTP/1.1 416 Range Not Satisfiable\r\nContent-Range: bytes */" + total
                        + "\r\nContent-Length: 0\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
                return;
            }
            StringBuilder h = new StringBuilder(ranged ? "HTTP/1.1 206 Partial Content\r\n" : "HTTP/1.1 200 OK\r\n");
            h.append("Content-Type: ").append(st.mime.split(";")[0].trim()).append("\r\n");
            h.append("Accept-Ranges: bytes\r\n");
            h.append("Content-Length: ").append(to - from + 1).append("\r\n");
            if (ranged) h.append("Content-Range: bytes ").append(from).append('-').append(to).append('/').append(total).append("\r\n");
            h.append("Connection: close\r\n\r\n");
            out.write(h.toString().getBytes(StandardCharsets.US_ASCII));
            out.flush();
            if (headOnly) return;
            byte[] buf = new byte[32768];
            long pos = from;
            int failures = 0;
            while (pos <= to) {
                long end = Math.min(to, pos + CHUNK - 1);
                HttpURLConnection c = null;
                try {
                    c = Online.yt().openStream(st, pos, end);
                    int code = c.getResponseCode();
                    if (code != 206 && code != 200) throw new IOException("upstream HTTP " + code);
                    InputStream up = c.getInputStream();
                    int n;
                    while (pos <= end && (n = up.read(buf, 0, (int) Math.min(buf.length, end - pos + 1))) > 0) {
                        out.write(buf, 0, n);
                        pos += n;
                    }
                    failures = 0;
                } catch (IOException e) {
                    if (e instanceof java.net.SocketException && clientGone(e)) return; // mpv seeked or skipped
                    if (++failures > 3) throw e;
                    log("chunk at " + pos + " of " + id + " failed (" + e.getMessage() + "), resolving again");
                    Yt.Stream fresh = Online.yt().restream(id, st);
                    if (fresh.size != total) throw new IOException("YouTube switched to a different stream");
                    st = fresh;
                    synchronized (cache) {
                        cache.put(id, fresh);
                    }
                } finally {
                    if (c != null) c.disconnect();
                }
            }
            out.flush();
        } catch (IOException e) {
            if (!clientGone(e)) log("stream: " + e.getMessage());
        } finally {
            try {
                sock.close();
            } catch (IOException ignored) {
            }
        }
    }

    private static boolean clientGone(IOException e) {
        String m = String.valueOf(e.getMessage());
        return m.contains("Broken pipe") || m.contains("reset") || m.contains("EPIPE") || m.contains("Socket closed");
    }

    private static String readHead(InputStream in) throws IOException {
        StringBuilder b = new StringBuilder();
        int c;
        while ((c = in.read()) >= 0) {
            b.append((char) c);
            if (b.length() > 16384) throw new IOException("header too long");
            int n = b.length();
            if (n >= 4 && b.charAt(n - 1) == '\n' && b.charAt(n - 2) == '\r' && b.charAt(n - 3) == '\n' && b.charAt(n - 4) == '\r') break;
        }
        return b.toString();
    }

    private static void reply(OutputStream out, String status) throws IOException {
        out.write(("HTTP/1.1 " + status + "\r\nContent-Length: 0\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
    }

    static void log(String s) {
        if (System.getenv("SORI_DEBUG") != null) System.err.println("sori: " + s);
    }
}
