package com.sori.desktop;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;

import javax.imageio.ImageIO;

/**
 * The phone app's own images (buttons, icons, placeholders, nine-patches), from desktop/res
 * (copied out of app/res, hdpi), packed into the jar by build.sh. Missing images return null and
 * callers fall back to drawn icons.
 */
final class Res {
    /** The images are hdpi: 1.5 px per dp. */
    private static final float DENSITY = 1.5f;
    private static final Map<String, BufferedImage> images = new HashMap<String, BufferedImage>();
    private static final Map<String, BufferedImage> scaled = new HashMap<String, BufferedImage>();
    private static final Map<String, int[][]> patches = new HashMap<String, int[][]>();
    private static final BufferedImage MISSING = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);

    private Res() {
    }

    static synchronized BufferedImage get(String name) {
        BufferedImage img = images.get(name);
        if (img == null) {
            img = MISSING;
            try (InputStream in = Res.class.getResourceAsStream("res/" + name + ".png")) {
                if (in != null) {
                    BufferedImage raw = ImageIO.read(in);
                    if (raw != null) {
                        img = new BufferedImage(raw.getWidth(), raw.getHeight(), BufferedImage.TYPE_INT_ARGB);
                        Graphics2D g = img.createGraphics();
                        g.drawImage(raw, 0, 0, null);
                        g.dispose();
                    }
                }
            } catch (Exception ignored) {
            }
            images.put(name, img);
        }
        return img == MISSING ? null : img;
    }

    static boolean has(String name) {
        return name != null && get(name) != null;
    }

    /** The image's size on screen at the current UI scale, in pixels. */
    static int width(String name) {
        BufferedImage i = get(name);
        return i == null ? 0 : Math.round(i.getWidth() / DENSITY * Theme.SCALE);
    }

    static int height(String name) {
        BufferedImage i = get(name);
        return i == null ? 0 : Math.round(i.getHeight() / DENSITY * Theme.SCALE);
    }

    /** Draws the image at its natural size, centred on (cx, cy). Returns false if it's missing. */
    static boolean drawCentered(Graphics2D g, String name, int cx, int cy) {
        int w = width(name), h = height(name);
        return draw(g, name, cx - w / 2, cy - h / 2, w, h);
    }

    /** Draws the image fitted (keeping its shape) into a box, centred. */
    static boolean drawFit(Graphics2D g, String name, int x, int y, int w, int h) {
        BufferedImage i = get(name);
        if (i == null) return false;
        double f = Math.min(w / (double) i.getWidth(), h / (double) i.getHeight());
        int dw = (int) Math.round(i.getWidth() * f), dh = (int) Math.round(i.getHeight() * f);
        return draw(g, name, x + (w - dw) / 2, y + (h - dh) / 2, dw, dh);
    }

    /** Draws the image stretched to w x h (smoothly scaled, cached). */
    static boolean draw(Graphics2D g, String name, int x, int y, int w, int h) {
        BufferedImage i = get(name);
        if (i == null || w <= 0 || h <= 0) return i != null;
        BufferedImage s;
        String key = name + "@" + w + "x" + h;
        synchronized (Res.class) {
            s = scaled.get(key);
            if (s == null) {
                s = scale(i, w, h);
                if (scaled.size() > 500) scaled.clear();
                scaled.put(key, s);
            }
        }
        g.drawImage(s, x, y, null);
        return true;
    }

    private static BufferedImage scale(BufferedImage src, int w, int h) {
        BufferedImage cur = src;
        int cw = src.getWidth(), ch = src.getHeight();
        // Halve step by step when shrinking a lot, so edges stay smooth.
        while (cw / 2 >= w && ch / 2 >= h) {
            cw /= 2;
            ch /= 2;
            cur = resize(cur, cw, ch);
        }
        return resize(cur, w, h);
    }

    private static BufferedImage resize(BufferedImage src, int w, int h) {
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.drawImage(src, 0, 0, w, h, null);
        g.dispose();
        return out;
    }

    // ------------------------------------------------------------ nine-patches

    /**
     * Draws an Android nine-patch ("name.9") stretched to the rectangle: corners keep their size
     * (scaled to the UI), the marked middle stretches. Returns false if the image is missing.
     */
    static boolean drawNine(Graphics2D g, String name, int x, int y, int w, int h) {
        BufferedImage img = get(name);
        if (img == null) return false;
        int[][] p = patch(name, img);
        int iw = img.getWidth() - 2, ih = img.getHeight() - 2;
        int[] sx = {0, p[0][0], p[0][1], iw}, sy = {0, p[1][0], p[1][1], ih};
        float f = Theme.SCALE / DENSITY;
        int left = Math.round(sx[1] * f), right = Math.round((iw - sx[2]) * f);
        int top = Math.round(sy[1] * f), bottom = Math.round((ih - sy[2]) * f);
        if (left + right > w) {
            left = w * left / Math.max(1, left + right);
            right = w - left;
        }
        if (top + bottom > h) {
            top = h * top / Math.max(1, top + bottom);
            bottom = h - top;
        }
        int[] dx = {x, x + left, x + w - right, x + w}, dy = {y, y + top, y + h - bottom, y + h};
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        for (int r = 0; r < 3; r++) {
            for (int c = 0; c < 3; c++) {
                if (dx[c + 1] <= dx[c] || dy[r + 1] <= dy[r] || sx[c + 1] <= sx[c] || sy[r + 1] <= sy[r]) continue;
                g2.drawImage(img, dx[c], dy[r], dx[c + 1], dy[r + 1],
                        sx[c] + 1, sy[r] + 1, sx[c + 1] + 1, sy[r + 1] + 1, null);
            }
        }
        g2.dispose();
        return true;
    }

    /** The stretchable span on each axis, read from the black guide pixels on the top and left edges. */
    private static synchronized int[][] patch(String name, BufferedImage img) {
        int[][] p = patches.get(name);
        if (p != null) return p;
        int w = img.getWidth(), h = img.getHeight();
        int x0 = -1, x1 = -1, y0 = -1, y1 = -1;
        for (int x = 1; x < w - 1; x++) {
            if (isGuide(img.getRGB(x, 0))) {
                if (x0 < 0) x0 = x - 1;
                x1 = x;
            }
        }
        for (int y = 1; y < h - 1; y++) {
            if (isGuide(img.getRGB(0, y))) {
                if (y0 < 0) y0 = y - 1;
                y1 = y;
            }
        }
        if (x0 < 0) {
            x0 = 0;
            x1 = w - 2;
        }
        if (y0 < 0) {
            y0 = 0;
            y1 = h - 2;
        }
        p = new int[][] {{x0, x1}, {y0, y1}};
        patches.put(name, p);
        return p;
    }

    private static boolean isGuide(int argb) {
        return (argb >>> 24) > 200 && (argb & 0xffffff) == 0;
    }
}
