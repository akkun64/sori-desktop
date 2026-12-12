package com.sori.desktop;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Ellipse2D;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import javax.swing.JComponent;
import javax.swing.Scrollable;
import javax.swing.SwingConstants;

/** The phone's list: category headers and rows with art, title and a blue subtitle. */
final class SoriList extends JComponent implements Scrollable {
    enum Kind {
        HEADER, ROW, SEARCH_ROW, CREATE, SHUFFLE
    }

    static final class Item {
        Kind kind = Kind.ROW;
        String title, subtitle, right;
        Song art;            // whose art to show (null = placeholder)
        boolean noArt;       // text-only row (artists, folders)
        String songId;       // highlights the row while this song plays
        Runnable click;
        Consumer<MouseEvent> menu;

        static Item header(String left, String right) {
            Item i = new Item();
            i.kind = Kind.HEADER;
            i.title = left;
            i.right = right;
            return i;
        }
    }

    private List<Item> items = new ArrayList<Item>();
    private int hover = -1;
    private String emptyText = "No tracks";
    private final int rowH = Theme.dp(58), searchRowH = Theme.dp(60), headerH = Theme.dp(32);
    private final Runnable repaint = this::repaint;

    SoriList() {
        setOpaque(true);
        setBackground(Theme.BG);
        MouseAdapter m = new MouseAdapter() {
            public void mouseMoved(MouseEvent e) {
                setHover(indexAt(e.getY()));
            }

            public void mouseExited(MouseEvent e) {
                setHover(-1);
            }

            public void mouseClicked(MouseEvent e) {
                int i = indexAt(e.getY());
                if (i < 0) return;
                Item it = items.get(i);
                if (e.getButton() == MouseEvent.BUTTON3 || e.isPopupTrigger()) {
                    if (it.menu != null) it.menu.accept(e);
                } else if (e.getButton() == MouseEvent.BUTTON1 && e.getClickCount() == 1 && it.click != null) {
                    it.click.run();
                }
            }
        };
        addMouseListener(m);
        addMouseMotionListener(m);
    }

    void setItems(List<Item> list, String empty) {
        items = list;
        emptyText = empty;
        hover = -1;
        revalidate();
        repaint();
    }

    List<Item> items() {
        return items;
    }

    private void setHover(int i) {
        if (i != hover) {
            hover = i;
            Item it = i >= 0 ? items.get(i) : null;
            setCursor(it != null && it.click != null ? Cursor.getPredefinedCursor(Cursor.HAND_CURSOR) : Cursor.getDefaultCursor());
            repaint();
        }
    }

    private int height(Item it) {
        return it.kind == Kind.HEADER ? headerH : it.kind == Kind.SEARCH_ROW ? searchRowH : rowH;
    }

    private int indexAt(int y) {
        int top = 0;
        for (int i = 0; i < items.size(); i++) {
            int h = height(items.get(i));
            if (y >= top && y < top + h) return i;
            top += h;
        }
        return -1;
    }

    public Dimension getPreferredSize() {
        int h = 0;
        for (Item it : items) h += height(it);
        return new Dimension(Theme.dp(300), Math.max(h, Theme.dp(200)));
    }

    protected void paintComponent(Graphics g0) {
        Graphics2D g = (Graphics2D) g0.create();
        Theme.smooth(g);
        Rectangle clip = g.getClipBounds();
        if (clip == null) clip = new Rectangle(0, 0, getWidth(), getHeight());
        g.setColor(Theme.BG);
        g.fillRect(clip.x, clip.y, clip.width, clip.height);
        if (items.isEmpty()) {
            paintEmpty(g);
            g.dispose();
            return;
        }
        Song now = Player.get().current();
        String nowId = now == null ? null : now.id;
        int top = 0, w = getWidth();
        for (int i = 0; i < items.size(); i++) {
            Item it = items.get(i);
            int h = height(it);
            if (top + h >= clip.y && top <= clip.y + clip.height) paintItem(g, it, top, w, h, i == hover, nowId);
            top += h;
        }
        g.dispose();
    }

    private void paintItem(Graphics2D g, Item it, int y, int w, int h, boolean hovered, String nowId) {
        if (it.kind == Kind.HEADER) {
            g.setColor(Theme.CATEGORY_BG);
            g.fillRect(0, y, w, h);
            g.setFont(Theme.font(12.5f));
            FontMetrics fm = g.getFontMetrics();
            int by = y + h - Theme.dp(7);
            g.setColor(Theme.ACCENT_TEXT);
            g.drawString(it.title.toUpperCase(), Theme.dp(12), by);
            if (it.right != null) g.drawString(it.right.toUpperCase(), w - Theme.dp(12) - fm.stringWidth(it.right.toUpperCase()), by);
            return;
        }
        boolean playing = nowId != null && nowId.equals(it.songId);
        g.setColor(playing ? Theme.ROW_PLAYING : hovered && it.click != null ? Theme.ROW_HOVER : Theme.BG);
        g.fillRect(0, y, w, h);
        int textX;
        if (it.kind == Kind.SHUFFLE) {
            g.setFont(Theme.font(16f));
            FontMetrics fm = g.getFontMetrics();
            g.setColor(new Color(0x1e9be9));
            int ty = y + (h + fm.getAscent() - fm.getDescent()) / 2;
            g.drawString(it.title, Theme.dp(14), ty);
            int iw = Theme.dp(22), ix = Theme.dp(14) + fm.stringWidth(it.title) + Theme.dp(8);
            if (!Res.drawFit(g, "music_library_tracks_shuffle", ix, y + (h - iw) / 2, iw, iw)) {
                Icons.SHUFFLE.paint(g, ix, y + (h - iw) / 2, iw, new Color(0x1e9be9));
            }
            divider(g, y + h - 1, w);
            return;
        }
        if (it.kind == Kind.SEARCH_ROW) {
            int a = Theme.dp(46), m = (h - a) / 2;
            if (it.art != null) Art.paint(g, it.art, Theme.dp(10), y + m, a, repaint);
            else Art.placeholder(g, Theme.dp(10), y + m, a);
            textX = Theme.dp(10) + a + Theme.dp(12);
        } else if (it.kind == Kind.CREATE) {
            if (!Res.draw(g, "music_library_add_playlist", 0, y, h - 1, h - 1)) {
                g.setColor(Theme.ART_PLACEHOLDER);
                g.fillRect(0, y, h - 1, h - 1);
                Icons.PLUS.paint(g, (h - Theme.dp(28)) / 2, y + (h - Theme.dp(28)) / 2, Theme.dp(28), new Color(0x6f8fa3));
            }
            textX = h + Theme.dp(10);
        } else if (it.noArt) {
            textX = Theme.dp(14);
        } else {
            if (it.art != null) Art.paint(g, it.art, 0, y, h - 1, repaint);
            else Art.placeholder(g, 0, y, h - 1);
            textX = h + Theme.dp(10);
        }
        int rightW = 0;
        if (it.right != null) {
            g.setFont(Theme.font(12.5f));
            FontMetrics fm = g.getFontMetrics();
            rightW = fm.stringWidth(it.right) + Theme.dp(16);
            g.setColor(Theme.TEXT_DIM);
            g.drawString(it.right, w - rightW + Theme.dp(4), y + (h + fm.getAscent() - fm.getDescent()) / 2);
        }
        int avail = w - textX - rightW - Theme.dp(12);
        if (playing) {
            int s = Theme.dp(14);
            paintEq(g, w - rightW - s - Theme.dp(10), y + (h - s) / 2, s);
            avail -= s + Theme.dp(10);
        }
        g.setFont(Theme.font(16f));
        FontMetrics tf = g.getFontMetrics();
        g.setFont(Theme.font(12.5f));
        FontMetrics sf = g.getFontMetrics();
        boolean two = it.subtitle != null && !it.subtitle.isEmpty();
        int block = tf.getAscent() + (two ? Theme.dp(3) + sf.getAscent() : 0);
        int ty = y + (h - block) / 2 + tf.getAscent() - Theme.dp(1);
        g.setFont(Theme.font(16f));
        g.setColor(playing ? new Color(0x3ea6ff) : Theme.TEXT);
        g.drawString(Widgets.ellipsize(it.title, tf, avail), textX, ty);
        if (two) {
            g.setFont(Theme.font(12.5f));
            g.setColor(Theme.ACCENT_TEXT);
            g.drawString(Widgets.ellipsize(it.subtitle, sf, avail), textX, ty + Theme.dp(4) + sf.getAscent());
        }
        if (it.kind != Kind.SEARCH_ROW) divider(g, y + h - 1, w);
    }

    /** Three little bars marking the row that is playing. */
    private void paintEq(Graphics2D g, int x, int y, int s) {
        boolean on = Player.get().playing();
        // The app's three-frame "now playing" animation.
        String frame = "music_library_tracks_now_playing_0" + (on ? 1 + (int) (System.currentTimeMillis() / 300 % 3) : 1);
        int big = Math.round(s * 1.8f);
        if (Res.drawFit(g, frame, x - (big - s) / 2, y - (big - s) / 2, big, big)) return;
        g.setColor(new Color(0x3ea6ff));
        long t = System.currentTimeMillis() / 180;
        double[] hs = {0.6, 1.0, 0.4};
        for (int i = 0; i < 3; i++) {
            double f = on ? 0.35 + 0.65 * Math.abs(Math.sin((t + i * 2) * 0.9)) : hs[i];
            int bh = (int) (s * f), bw = s / 4;
            g.fillRect(x + i * (bw + bw / 2), y + s - bh, bw, bh);
        }
    }

    private void divider(Graphics2D g, int y, int w) {
        g.setColor(new Color(0x4b4f57));
        g.fillRect(0, y, w, 1);
    }

    /** The phone's empty state: a disc with a green note and "No tracks". */
    private void paintEmpty(Graphics2D g) {
        int d = Theme.dp(86), cx = getWidth() / 2;
        Rectangle vis = getVisibleRect();
        int cy = vis.y + Math.min(vis.height, Theme.dp(500)) * 2 / 5;
        if (Res.has("music_noitem")) {
            int iw = Res.width("music_noitem") * 3 / 4, ih = Res.height("music_noitem") * 3 / 4;
            Res.draw(g, "music_noitem", cx - iw / 2, cy - ih / 2, iw, ih);
            g.setFont(Theme.font(16f));
            FontMetrics fm = g.getFontMetrics();
            g.setColor(new Color(0xc8ccd2));
            g.drawString(emptyText, cx - fm.stringWidth(emptyText) / 2, cy + ih / 2 + Theme.dp(30));
            return;
        }
        g.setColor(new Color(0x0f5c9a));
        g.fill(new Ellipse2D.Double(cx - d / 2.0, cy - d / 2.0, d, d));
        g.setColor(new Color(0x2a85c9));
        g.setStroke(new BasicStroke(Theme.dp(2)));
        g.draw(new Ellipse2D.Double(cx - d / 2.0 + 2, cy - d / 2.0 + 2, d - 4, d - 4));
        int inner = d - Theme.dp(18);
        g.setColor(new Color(0xb8bcc2));
        g.fill(new Ellipse2D.Double(cx - inner / 2.0, cy - inner / 2.0, inner, inner));
        int ns = Theme.dp(46);
        Icons.NOTE.paint(g, cx - ns / 2, cy - ns / 2, ns, new Color(0x7cb518));
        g.setFont(Theme.font(16f));
        FontMetrics fm = g.getFontMetrics();
        g.setColor(new Color(0xc8ccd2));
        g.drawString(emptyText, cx - fm.stringWidth(emptyText) / 2, cy + d / 2 + Theme.dp(30));
    }

    // Scrollable: fill the viewport's width, scroll by rows.
    public Dimension getPreferredScrollableViewportSize() {
        return getPreferredSize();
    }

    public int getScrollableUnitIncrement(Rectangle r, int o, int d) {
        return rowH;
    }

    public int getScrollableBlockIncrement(Rectangle r, int o, int d) {
        return Math.max(rowH, r.height - rowH);
    }

    public boolean getScrollableTracksViewportWidth() {
        return true;
    }

    public boolean getScrollableTracksViewportHeight() {
        return getParent() != null && getParent().getHeight() > getPreferredSize().height;
    }

    static boolean isMenu(MouseEvent e) {
        return e.getButton() == MouseEvent.BUTTON3;
    }

    static final int ALIGN = SwingConstants.LEFT;
}
