package com.sori.desktop;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import javax.imageio.ImageIO;
import javax.swing.SwingUtilities;

/**
 * Album art: YouTube thumbnails, embedded pictures (extracted with ffmpeg) or a cover file in the
 * song's folder. Loaded in the background, kept on disk (~/.cache/sori/art) and scaled in memory.
 */
final class Art {
    private static final File DIR = new File(Store.CACHE, "art");
    private static final BufferedImage NONE = new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB);
    private static final Map<String, BufferedImage> scaled = new LinkedHashMap<String, BufferedImage>(256, 0.75f, true) {
        protected boolean removeEldestEntry(Map.Entry<String, BufferedImage> e) {
            return size() > 600;
        }
    };
    private static final Map<String, BufferedImage> full = new LinkedHashMap<String, BufferedImage>(64, 0.75f, true) {
        protected boolean removeEldestEntry(Map.Entry<String, BufferedImage> e) {
            return size() > 60;
        }
    };
    private static final Set<String> loading = new HashSet<String>();
    private static final ExecutorService POOL = Executors.newFixedThreadPool(4, new java.util.concurrent.ThreadFactory() {
        public Thread newThread(Runnable r) {
            Thread t = new Thread(r, "art");
            t.setDaemon(true);
            return t;
        }
    });

    private Art() {
    }

    /**
     * The song's art scaled to size x size, or null while it loads / if there is none.
     * repaint runs (on the Swing thread) once it has loaded.
     */
    static BufferedImage get(final Song s, int size, final Runnable repaint) {
        if (s == null) return null;
        final String key = key(s);
        String sk = key + "@" + size;
        synchronized (Art.class) {
            BufferedImage img = scaled.get(sk);
            if (img != null) return img == NONE ? null : img;
            BufferedImage f = full.get(key);
            if (f == NONE) return null;
            if (f != null) {
                img = scale(f, size);
                scaled.put(sk, img);
                return img;
            }
            if (!loading.add(key)) return null;
        }
        POOL.execute(new Runnable() {
            public void run() {
                BufferedImage img = null;
                try {
                    img = load(s, key);
                } catch (Throwable t) {
                    System.err.println("sori: art for " + s.title + ": " + t);
                }
                synchronized (Art.class) {
                    full.put(key, img == null ? NONE : img);
                    loading.remove(key);
                }
                if (repaint != null) SwingUtilities.invokeLater(repaint);
            }
        });
        return null;
    }

    private static String key(Song s) {
        if (s.isYt()) return s.thumb != null ? "u:" + s.thumb : "yt:" + s.videoId();
        return "f:" + s.id;
    }

    private static BufferedImage load(Song s, String key) throws Exception {
        DIR.mkdirs();
        File cached = new File(DIR, sha1(key) + ".img");
        File miss = new File(DIR, sha1(key) + ".none");
        if (cached.isFile()) return decode(Files.readAllBytes(cached.toPath()));
        if (miss.isFile() && System.currentTimeMillis() - miss.lastModified() < 86400_000L) return null;
        byte[] data = null;
        if (s.isYt()) {
            String url = s.thumb != null ? big(s.thumb) : "https://i.ytimg.com/vi/" + s.videoId() + "/hqdefault.jpg";
            data = fetch(url);
            if (data == null && s.thumb != null) data = fetch(s.thumb);
        } else {
            data = embedded(new File(s.id));
            if (data == null) data = folderCover(new File(s.id).getParentFile());
        }
        BufferedImage img = data == null ? null : decode(data);
        if (img == null) {
            miss.createNewFile();
            miss.setLastModified(System.currentTimeMillis());
            return null;
        }
        Files.write(cached.toPath(), data);
        return img;
    }

    /** Asks for a 544px version of Google-hosted thumbnails (they come as 60-120px). */
    private static String big(String url) {
        if (url.contains("googleusercontent.com") || url.contains("ggpht.com")) {
            return url.replaceAll("=w\\d+-h\\d+", "=w544-h544").replaceAll("=s\\d+", "=s544");
        }
        return url;
    }

    private static byte[] fetch(String url) {
        try {
            HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(10000);
            c.setReadTimeout(15000);
            c.setRequestProperty("User-Agent", "Mozilla/5.0");
            if (c.getResponseCode() != 200) return null;
            InputStream in = c.getInputStream();
            byte[] b = in.readAllBytes();
            in.close();
            return b;
        } catch (Exception e) {
            return null;
        }
    }

    private static byte[] embedded(File f) {
        try {
            File out = File.createTempFile("sori-art", ".jpg");
            try {
                Process p = new ProcessBuilder("ffmpeg", "-v", "quiet", "-y", "-i", f.getAbsolutePath(), "-an", "-map", "0:v:0?",
                        "-frames:v", "1", "-vf", "scale='min(800,iw)':-1", out.getAbsolutePath())
                        .redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
                if (!p.waitFor(20, TimeUnit.SECONDS)) p.destroyForcibly();
                return out.length() > 0 ? Files.readAllBytes(out.toPath()) : null;
            } finally {
                out.delete();
            }
        } catch (Exception e) {
            return null;
        }
    }

    private static byte[] folderCover(File dir) {
        if (dir == null) return null;
        File[] fs = dir.listFiles();
        if (fs == null) return null;
        for (String want : new String[] {"cover", "folder", "front", "album"}) {
            for (File f : fs) {
                String n = f.getName().toLowerCase();
                if ((n.equals(want + ".jpg") || n.equals(want + ".jpeg") || n.equals(want + ".png")) && f.length() < 20 << 20) {
                    try {
                        return Files.readAllBytes(f.toPath());
                    } catch (Exception ignored) {
                    }
                }
            }
        }
        return null;
    }

    private static BufferedImage decode(byte[] data) throws Exception {
        BufferedImage img = ImageIO.read(new ByteArrayInputStream(data));
        if (img == null) img = viaFfmpeg(data); // e.g. WebP
        if (img == null) return null;
        // Video thumbnails are 16:9 with bars: keep the centre square, like the phone does.
        int w = img.getWidth(), h = img.getHeight();
        if (w > h * 1.2) img = img.getSubimage((w - h) / 2, 0, h, h);
        return img;
    }

    private static BufferedImage viaFfmpeg(byte[] data) throws Exception {
        File in = File.createTempFile("sori-in", ".img"), out = File.createTempFile("sori-out", ".png");
        try {
            Files.write(in.toPath(), data);
            Process p = new ProcessBuilder("ffmpeg", "-v", "quiet", "-y", "-i", in.getAbsolutePath(), out.getAbsolutePath())
                    .redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
            if (!p.waitFor(20, TimeUnit.SECONDS)) p.destroyForcibly();
            return out.length() > 0 ? ImageIO.read(out) : null;
        } finally {
            in.delete();
            out.delete();
        }
    }

    static BufferedImage scale(BufferedImage src, int size) {
        // Step down by halves for quality, then a final bilinear pass.
        BufferedImage cur = src;
        int w = src.getWidth();
        while (w / 2 >= size) {
            w /= 2;
            cur = draw(cur, w);
        }
        return draw(cur, size);
    }

    private static BufferedImage draw(BufferedImage src, int size) {
        BufferedImage out = new BufferedImage(size, size, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.drawImage(src, 0, 0, size, size, null);
        g.dispose();
        return out;
    }

    /** The phone's "no art" tile: a pale blue square with a CD. */
    static void placeholder(Graphics2D g0, int x, int y, int size) {
        if (Res.draw(g0, size > Theme.dp(110) ? "music_library_default_large" : "music_library_default_medium", x, y, size, size)) return;
        Graphics2D g = (Graphics2D) g0.create();
        Theme.smooth(g);
        g.setColor(Theme.ART_PLACEHOLDER);
        g.fillRect(x, y, size, size);
        double d = size * 0.78, cx = x + size / 2.0, cy = y + size / 2.0;
        g.setColor(new Color(0xc9e1ee));
        g.fill(new Ellipse2D.Double(cx - d / 2, cy - d / 2, d, d));
        g.setColor(new Color(0xb3d4e6));
        double r2 = d * 0.36;
        g.fill(new Ellipse2D.Double(cx - r2 / 2, cy - r2 / 2, r2, r2));
        g.setColor(new Color(0x5f9cc4));
        double r3 = d * 0.2;
        g.fill(new Ellipse2D.Double(cx - r3 / 2, cy - r3 / 2, r3, r3));
        g.dispose();
    }

    /** Art if loaded, else the placeholder. */
    static void paint(Graphics2D g, Song s, int x, int y, int size, Runnable repaint) {
        BufferedImage img = get(s, size, repaint);
        if (img != null) g.drawImage(img, x, y, null);
        else placeholder(g, x, y, size);
    }

    private static String sha1(String s) throws Exception {
        byte[] d = MessageDigest.getInstance("SHA-1").digest(s.getBytes("UTF-8"));
        StringBuilder b = new StringBuilder();
        for (byte x : d) b.append(String.format("%02x", x));
        return b.toString();
    }
}
