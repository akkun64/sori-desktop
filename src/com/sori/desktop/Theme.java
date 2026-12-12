package com.sori.desktop;

import java.awt.Color;
import java.awt.Font;
import java.awt.GraphicsEnvironment;
import java.awt.RenderingHints;
import java.awt.Graphics2D;
import java.util.Arrays;

/** Colours and sizes taken from the phone app (sori-plus dark theme). */
final class Theme {
    private Theme() {
    }

    static final float SCALE = parseScale(System.getenv("SORI_SCALE"));

    static final Color BAR = new Color(0x1e1f25);          // action bar and list background
    static final Color BG = new Color(0x1e1f25);
    static final Color TAB = new Color(0x0360a4);
    static final Color TAB_SELECTED = new Color(0x00a9ff);
    static final Color CATEGORY_BG = new Color(0x121212);
    static final Color ACCENT_TEXT = new Color(0x6fa8dc);  // subtitles, category headers
    static final Color DIVIDER = new Color(0xc1c9d1);
    static final Color ROW_HOVER = new Color(0x2a2c34);
    static final Color ROW_PLAYING = new Color(0x23314a);
    static final Color TEXT = new Color(0xf2f2f2);
    static final Color TEXT_DIM = new Color(0x9aa0a8);
    static final Color MINI_BG = new Color(0x172940);
    static final Color PLAYER_BG = new Color(0x010101);
    static final Color PLAYER_PANEL = new Color(0x121212);
    static final Color SEEK = new Color(0x1b9ff0);
    static final Color SEEK_TRACK = new Color(0x3a3f47);
    static final Color ART_PLACEHOLDER = new Color(0xa3cce2);
    static final Color LYRIC_NOW = new Color(0x3ea6ff);

    static final String FAMILY = pickFamily();

    static Font font(float pt) {
        return new Font(FAMILY, Font.PLAIN, 1).deriveFont(pt * SCALE);
    }

    static Font bold(float pt) {
        return new Font(FAMILY, Font.BOLD, 1).deriveFont(pt * SCALE);
    }

    static int dp(float v) {
        return Math.round(v * SCALE);
    }

    static void smooth(Graphics2D g) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_LCD_HRGB);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
    }

    static String time(long ms) {
        if (ms < 0) ms = 0;
        long s = ms / 1000;
        return s >= 3600 ? String.format("%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60) : String.format("%02d:%02d", s / 60, s % 60);
    }

    private static String pickFamily() {
        String[] have = GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames();
        for (String want : new String[] {"Roboto", "Noto Sans", "DejaVu Sans"}) {
            if (Arrays.asList(have).contains(want)) return want;
        }
        return Font.SANS_SERIF;
    }

    private static float parseScale(String s) {
        try {
            float f = s == null ? 1f : Float.parseFloat(s);
            return f >= 0.5f && f <= 4f ? f : 1f;
        } catch (NumberFormatException e) {
            return 1f;
        }
    }
}
