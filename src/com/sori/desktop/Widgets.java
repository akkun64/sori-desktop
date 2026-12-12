package com.sori.desktop;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.Rectangle;
import java.awt.event.ActionListener;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.geom.Ellipse2D;
import java.awt.geom.RoundRectangle2D;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JMenuItem;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.UIManager;
import javax.swing.plaf.ColorUIResource;
import javax.swing.plaf.FontUIResource;
import javax.swing.plaf.basic.BasicScrollBarUI;

final class Widgets {
    private Widgets() {
    }

    /** Dark defaults for the stock Swing parts we use (menus, dialogs, text fields). */
    static void installDefaults() {
        ColorUIResource bg = new ColorUIResource(new Color(0x2a2c33)), fg = new ColorUIResource(Theme.TEXT);
        ColorUIResource sel = new ColorUIResource(new Color(0x0360a4));
        FontUIResource f = new FontUIResource(Theme.font(13.5f));
        for (String k : new String[] {"PopupMenu", "MenuItem", "CheckBoxMenuItem", "Menu"}) {
            UIManager.put(k + ".background", bg);
            UIManager.put(k + ".foreground", fg);
            UIManager.put(k + ".selectionBackground", sel);
            UIManager.put(k + ".selectionForeground", fg);
            UIManager.put(k + ".font", f);
            UIManager.put(k + ".acceleratorForeground", new ColorUIResource(Theme.TEXT_DIM));
        }
        UIManager.put("PopupMenu.border", BorderFactory.createLineBorder(new Color(0x3c3f48)));
        UIManager.put("MenuItem.border", BorderFactory.createEmptyBorder(Theme.dp(6), Theme.dp(6), Theme.dp(6), Theme.dp(14)));
        UIManager.put("CheckBoxMenuItem.border", BorderFactory.createEmptyBorder(Theme.dp(6), Theme.dp(6), Theme.dp(6), Theme.dp(14)));
        UIManager.put("Separator.foreground", new ColorUIResource(new Color(0x3c3f48)));
        UIManager.put("Separator.background", bg);
        for (String k : new String[] {"OptionPane", "Panel"}) {
            UIManager.put(k + ".background", bg);
            UIManager.put(k + ".foreground", fg);
        }
        UIManager.put("OptionPane.messageForeground", fg);
        UIManager.put("OptionPane.messageFont", f);
        UIManager.put("OptionPane.buttonFont", f);
        UIManager.put("Label.foreground", fg);
        UIManager.put("Label.font", f);
        UIManager.put("Button.background", new ColorUIResource(new Color(0x3a3d46)));
        UIManager.put("Button.foreground", fg);
        UIManager.put("Button.font", f);
        UIManager.put("Button.select", sel);
        UIManager.put("Button.focus", new ColorUIResource(new Color(0x00a9ff)));
        for (String k : new String[] {"TextField", "TextArea", "List", "CheckBox"}) {
            UIManager.put(k + ".background", new ColorUIResource(new Color(0x1e1f25)));
            UIManager.put(k + ".foreground", fg);
            UIManager.put(k + ".caretForeground", fg);
            UIManager.put(k + ".selectionBackground", sel);
            UIManager.put(k + ".selectionForeground", fg);
            UIManager.put(k + ".font", f);
        }
        UIManager.put("CheckBox.background", bg);
        UIManager.put("TextField.border", BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 2, 0, Theme.TAB_SELECTED), BorderFactory.createEmptyBorder(4, 4, 4, 4)));
        UIManager.put("ToolTip.background", bg);
        UIManager.put("ToolTip.foreground", fg);
        UIManager.put("ToolTip.font", f);
    }

    // ------------------------------------------------------------ text

    static String ellipsize(String s, FontMetrics fm, int width) {
        if (s == null) return "";
        if (fm.stringWidth(s) <= width) return s;
        String dots = "…";
        int w = width - fm.stringWidth(dots);
        if (w <= 0) return dots;
        int lo = 0, hi = s.length();
        while (lo < hi) {
            int mid = (lo + hi + 1) / 2;
            if (fm.stringWidth(s.substring(0, mid)) <= w) lo = mid;
            else hi = mid - 1;
        }
        return s.substring(0, lo).trim() + dots;
    }

    // ------------------------------------------------------------ buttons

    /** Style of an icon button: plain, a dark ring (prev/next) or a light disc (play). */
    enum Look {
        PLAIN, RING, DISC
    }

    static final class IconButton extends JComponent {
        Icons icon;
        Color color = Theme.TEXT;
        final Look look;
        final int iconSize;
        boolean hover, active, pressed;
        /** The phone app's image for this button (with _press/_focus variants); null = drawn icon. */
        String image;
        private final Runnable action;

        IconButton(Icons icon, int box, int iconSize, Look look, Runnable action) {
            this.icon = icon;
            this.iconSize = iconSize;
            this.look = look;
            this.action = action;
            setPreferredSize(new Dimension(box, box));
            setMinimumSize(getPreferredSize());
            setMaximumSize(getPreferredSize());
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addMouseListener(new MouseAdapter() {
                public void mouseEntered(MouseEvent e) {
                    hover = true;
                    repaint();
                }

                public void mouseExited(MouseEvent e) {
                    hover = false;
                    repaint();
                }

                public void mousePressed(MouseEvent e) {
                    pressed = true;
                    repaint();
                }

                public void mouseReleased(MouseEvent e) {
                    pressed = false;
                    repaint();
                    if (e.getButton() == MouseEvent.BUTTON1 && contains(e.getPoint()) && IconButton.this.action != null) {
                        IconButton.this.action.run();
                    }
                }
            });
        }

        void set(Icons i, Color c) {
            if (i != icon || !c.equals(color)) {
                icon = i;
                color = c;
                repaint();
            }
        }

        /** Shows the app image name (and its _press/_focus variants) instead of the drawn icon. */
        IconButton image(String name) {
            if (name != null && !name.equals(image)) {
                image = name;
                repaint();
            }
            return this;
        }

        protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create();
            Theme.smooth(g);
            int w = getWidth(), h = getHeight();
            if (image != null && Res.has(image)) {
                String name = image;
                if (pressed && Res.has(image + "_press")) name = image + "_press";
                else if (hover && Res.has(image + "_focus")) name = image + "_focus";
                // Natural size, shrunk to fit the button if needed.
                int iw = Math.min(Res.width(name), w), ih = Math.min(Res.height(name), h);
                Res.drawFit(g, name, (w - iw) / 2, (h - ih) / 2, iw, ih);
                g.dispose();
                return;
            }
            int d = Math.min(w, h) - 2;
            double x = (w - d) / 2.0, y = (h - d) / 2.0;
            Color ic = color;
            if (look == Look.DISC) {
                g.setColor(hover ? Color.WHITE : new Color(0xe6e6e6));
                g.fill(new Ellipse2D.Double(x, y, d, d));
                ic = new Color(0x111111);
            } else if (look == Look.RING) {
                g.setColor(new Color(0x0b1420));
                g.fill(new Ellipse2D.Double(x, y, d, d));
                g.setColor(hover ? new Color(0xd8dde3) : new Color(0x9aa3ad));
                g.setStroke(new BasicStroke(Math.max(1.2f, Theme.SCALE * 1.4f)));
                g.draw(new Ellipse2D.Double(x + 0.7, y + 0.7, d - 1.4, d - 1.4));
            } else if (hover) {
                g.setColor(new Color(255, 255, 255, 28));
                g.fill(new Ellipse2D.Double(x, y, d, d));
            }
            icon.paint(g, (w - iconSize) / 2, (h - iconSize) / 2, iconSize, ic);
            g.dispose();
        }
    }

    /** A flat text button in the phone's blue. */
    static JButton textButton(String text, ActionListener a) {
        JButton b = new JButton(text) {
            protected void paintComponent(Graphics g0) {
                Graphics2D g = (Graphics2D) g0.create();
                Theme.smooth(g);
                boolean over = getModel().isRollover();
                g.setColor(over ? new Color(0x0d76c4) : new Color(0x0360a4));
                g.fill(new RoundRectangle2D.Double(0, 0, getWidth() - 1, getHeight() - 1, Theme.dp(6), Theme.dp(6)));
                g.setColor(Color.WHITE);
                g.setFont(getFont());
                FontMetrics fm = g.getFontMetrics();
                g.drawString(getText(), (getWidth() - fm.stringWidth(getText())) / 2, (getHeight() + fm.getAscent() - fm.getDescent()) / 2);
                g.dispose();
            }
        };
        b.setFont(Theme.bold(13f));
        b.setRolloverEnabled(true);
        b.setFocusable(false);
        b.setBorder(BorderFactory.createEmptyBorder());
        b.setContentAreaFilled(false);
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        FontMetrics fm = b.getFontMetrics(b.getFont());
        b.setPreferredSize(new Dimension(fm.stringWidth(text) + Theme.dp(32), Theme.dp(34)));
        b.addActionListener(a);
        return b;
    }

    // ------------------------------------------------------------ seek bar

    interface SeekListener {
        /** fraction 0..1; done = mouse released. */
        void seek(double fraction, boolean done);
    }

    static final class SeekBar extends JComponent {
        double value;
        boolean dragging;
        Color fill = Theme.SEEK, track = Theme.SEEK_TRACK, thumb = Theme.SEEK;
        int thickness = Theme.dp(3);
        /** App images: thumb (with _press variant); the track uses the full player's nine-patches. */
        String thumbImage;
        boolean appTrack;
        private final SeekListener listener;

        SeekBar(int height, SeekListener l) {
            listener = l;
            setPreferredSize(new Dimension(Theme.dp(100), height));
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            MouseAdapter m = new MouseAdapter() {
                public void mousePressed(MouseEvent e) {
                    dragging = true;
                    update(e, false);
                }

                public void mouseDragged(MouseEvent e) {
                    update(e, false);
                }

                public void mouseReleased(MouseEvent e) {
                    update(e, true);
                    dragging = false;
                }

                public void mouseWheelMoved(MouseWheelEvent e) {
                    if (listener == null) return;
                    value = Math.max(0, Math.min(1, value - e.getWheelRotation() * 0.02));
                    repaint();
                    listener.seek(value, true);
                }
            };
            addMouseListener(m);
            addMouseMotionListener(m);
            addMouseWheelListener(m);
        }

        private int pad() {
            return Theme.dp(8);
        }

        private void update(MouseEvent e, boolean done) {
            int p = pad();
            value = Math.max(0, Math.min(1, (e.getX() - p) / (double) Math.max(1, getWidth() - 2 * p)));
            repaint();
            if (listener != null) listener.seek(value, done);
        }

        void setValue(double v) {
            if (dragging) return;
            v = Double.isNaN(v) ? 0 : Math.max(0, Math.min(1, v));
            if (Math.abs(v - value) > 0.0005) {
                value = v;
                repaint();
            }
        }

        protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create();
            Theme.smooth(g);
            int p = pad(), w = getWidth() - 2 * p, cy = getHeight() / 2;
            int fw = (int) Math.round(w * value);
            if (appTrack && Res.has("music_fullplayer_progress_bg.9")) {
                // The full player's track: grey bar, blue fill (both nine-patches), at their own height.
                int th = Math.max(Theme.dp(3), Res.height("music_fullplayer_progress_bg.9") - Theme.dp(1.3f));
                Res.drawNine(g, "music_fullplayer_progress_bg.9", p, cy - th / 2, w, th);
                if (fw > 0) {
                    Graphics2D c = (Graphics2D) g.create();
                    c.clipRect(p, cy - th, fw, th * 2);
                    Res.drawNine(c, "music_fullplayer_progress_primary.9", p, cy - th / 2, w, th);
                    c.dispose();
                }
            } else {
                g.setColor(track);
                g.fill(new RoundRectangle2D.Double(p, cy - thickness / 2.0, w, thickness, thickness, thickness));
                g.setColor(fill);
                g.fill(new RoundRectangle2D.Double(p, cy - thickness / 2.0, fw, thickness, thickness, thickness));
            }
            String ti = thumbImage;
            if (ti != null && dragging && Res.has(ti.replace("_ing", "_press"))) ti = ti.replace("_ing", "_press");
            if (ti == null || !Res.drawCentered(g, ti, p + fw, cy)) {
                double r = Theme.dp(dragging ? 8 : 6.5f);
                g.setColor(thumb);
                g.fill(new Ellipse2D.Double(p + fw - r, cy - r, 2 * r, 2 * r));
            }
            g.dispose();
        }
    }

    // ------------------------------------------------------------ scrolling

    static JScrollPane scroll(JComponent view, Color bg) {
        JScrollPane sp = new JScrollPane(view, JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED, JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        sp.setBorder(BorderFactory.createEmptyBorder());
        sp.getViewport().setBackground(bg);
        sp.setBackground(bg);
        sp.getVerticalScrollBar().setUI(new DarkScrollBar());
        sp.getVerticalScrollBar().setPreferredSize(new Dimension(Theme.dp(10), 0));
        sp.getVerticalScrollBar().setUnitIncrement(Theme.dp(40));
        sp.getVerticalScrollBar().setOpaque(false);
        return sp;
    }

    static final class DarkScrollBar extends BasicScrollBarUI {
        protected void configureScrollBarColors() {
            thumbColor = new Color(0x5a5f69);
            trackColor = new Color(0, 0, 0, 0);
        }

        protected JButton createDecreaseButton(int o) {
            return zero();
        }

        protected JButton createIncreaseButton(int o) {
            return zero();
        }

        private static JButton zero() {
            JButton b = new JButton();
            b.setPreferredSize(new Dimension(0, 0));
            return b;
        }

        protected void paintTrack(Graphics g, JComponent c, Rectangle r) {
        }

        protected void paintThumb(Graphics g0, JComponent c, Rectangle r) {
            if (r.isEmpty()) return;
            Graphics2D g = (Graphics2D) g0.create();
            Theme.smooth(g);
            g.setColor(isThumbRollover() || isDragging ? new Color(0x8a909a) : thumbColor);
            int w = Theme.dp(6);
            g.fill(new RoundRectangle2D.Double(r.x + (r.width - w) / 2.0, r.y + 2, w, r.height - 4, w, w));
            g.dispose();
        }
    }

    // ------------------------------------------------------------ menus

    static JMenuItem item(JPopupMenu m, String text, final Runnable r) {
        JMenuItem i = new JMenuItem(text);
        i.addActionListener(e -> r.run());
        m.add(i);
        return i;
    }

    static Insets insets(float t, float l, float b, float r) {
        return new Insets(Theme.dp(t), Theme.dp(l), Theme.dp(b), Theme.dp(r));
    }

    static Font fontFor(Component c, Font f) {
        c.setFont(f);
        return f;
    }
}
