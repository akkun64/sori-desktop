package com.sori.desktop;

import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.SwingUtilities;
import javax.swing.Timer;

/**
 * The full player. Wide windows get the two-pane landscape layout (art left, controls right);
 * narrow ones the phone's portrait layout. Clicking the art shows synced lyrics over it.
 */
final class FullPlayer extends JPanel {
    private final MainView v;
    private final Widgets.IconButton close, volume, more, shuffle, star, repeat, queueBtn, prev, play, next, addTo;
    private final Widgets.SeekBar seek;
    private final ArtPane artPane = new ArtPane();
    private final SoriList queueList = new SoriList();
    private final JScrollPane queueScroll = Widgets.scroll(queueList, Theme.PLAYER_BG);
    private boolean queueShown;
    private Rectangle infoBox = new Rectangle(), timesBox = new Rectangle();
    private boolean landscape;

    // lyrics of the current song
    private String lyricsFor;
    private Lyrics.Text lyrics;
    private boolean lyricsLoading;

    FullPlayer(MainView v) {
        super(null);
        this.v = v;
        setBackground(Theme.PLAYER_BG);
        Player p = Player.get();
        close = new Widgets.IconButton(Icons.DOWN, Theme.dp(44), Theme.dp(26), Widgets.Look.PLAIN, () -> v.showPlayer(false));
        close.setToolTipText("Back to the library (Esc)");
        volume = new Widgets.IconButton(Icons.VOLUME, Theme.dp(44), Theme.dp(24), Widgets.Look.PLAIN, null);
        volume.addMouseListener(new MouseAdapter() {
            public void mouseReleased(MouseEvent e) {
                showVolume();
            }
        });
        volume.addMouseWheelListener(e -> {
            int vol;
            synchronized (Store.get()) {
                vol = Store.get().volume;
            }
            Player.get().setVolume(vol - e.getWheelRotation() * 5);
        });
        more = new Widgets.IconButton(Icons.MORE, Theme.dp(40), Theme.dp(24), Widgets.Look.PLAIN, null);
        more.addMouseListener(new MouseAdapter() {
            public void mouseReleased(MouseEvent e) {
                Song s = Player.get().current();
                if (s == null) return;
                JPopupMenu m = Library.songMenu(v, s, null, -1);
                m.addSeparator();
                Widgets.item(m, Store.get().lyricsShown ? "Hide lyrics" : "Show lyrics", FullPlayer.this::toggleLyrics);
                m.show(more, 0, more.getHeight());
            }
        });
        shuffle = new Widgets.IconButton(Icons.SHUFFLE, Theme.dp(44), Theme.dp(26), Widgets.Look.PLAIN, p::toggleShuffle);
        star = new Widgets.IconButton(Icons.STAR, Theme.dp(44), Theme.dp(24), Widgets.Look.PLAIN, () -> {
            Song s = Player.get().current();
            if (s != null) Store.get().toggleFavorite(s);
        });
        repeat = new Widgets.IconButton(Icons.REPEAT, Theme.dp(44), Theme.dp(26), Widgets.Look.PLAIN, p::cycleRepeat);
        queueBtn = new Widgets.IconButton(Icons.QUEUE, Theme.dp(48), Theme.dp(28), Widgets.Look.PLAIN, this::toggleQueue);
        queueBtn.setToolTipText("Queue");
        prev = new Widgets.IconButton(Icons.PREV, Theme.dp(60), Theme.dp(22), Widgets.Look.RING, p::previous);
        play = new Widgets.IconButton(Icons.PLAY, Theme.dp(74), Theme.dp(30), Widgets.Look.DISC, p::playPause);
        next = new Widgets.IconButton(Icons.NEXT, Theme.dp(60), Theme.dp(22), Widgets.Look.RING, p::next);
        addTo = new Widgets.IconButton(Icons.ADD_PLAYLIST, Theme.dp(48), Theme.dp(28), Widgets.Look.PLAIN, null);
        addTo.setToolTipText("Add to playlist");
        addTo.addMouseListener(new MouseAdapter() {
            public void mouseReleased(MouseEvent e) {
                final Song s = Player.get().current();
                if (s == null) return;
                JPopupMenu m = new JPopupMenu();
                javax.swing.JMenu sub = Library.playlistSubmenu(v, () -> Collections.singletonList(s));
                for (java.awt.Component c : sub.getMenuComponents()) m.add(c);
                m.show(addTo, 0, -m.getPreferredSize().height);
            }
        });
        seek = new Widgets.SeekBar(Theme.dp(28), (f, done) -> {
            if (done) Player.get().seek(Math.round(f * Player.get().duration()));
            repaint(timesBox);
        });
        seek.thickness = Theme.dp(3);
        seek.appTrack = true;
        seek.thumbImage = "music_player_progressive_ing";
        for (JComponent c : new JComponent[] {close, volume, more, artPane, queueScroll, shuffle, star, repeat, seek, queueBtn, prev, play, next, addTo}) add(c);
        queueScroll.setVisible(false);
        artPane.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        new Timer(200, e -> {
            if (isShowing() && Player.get().playing()) artPane.tick();
        }).start();
    }

    void shown() {
        update();
        requestFocusInWindow();
    }

    void hidden() {
        if (queueShown) toggleQueue();
    }

    private void toggleLyrics() {
        Store st = Store.get();
        synchronized (st) {
            st.lyricsShown = !st.lyricsShown;
        }
        st.saveSoon();
        artPane.repaint();
    }

    private void toggleQueue() {
        queueShown = !queueShown;
        queueScroll.setVisible(queueShown);
        artPane.setVisible(!queueShown);
        queueBtn.set(Icons.QUEUE, queueShown ? new Color(0x3ea6ff) : Theme.TEXT);
        update();
        if (queueShown) {
            fillQueue();
            SwingUtilities.invokeLater(() -> {
                int at = Player.get().orderPosition();
                queueList.scrollRectToVisible(new Rectangle(0, Math.max(0, at - 2) * Theme.dp(58), 10, queueScroll.getHeight()));
            });
        }
    }

    private void fillQueue() {
        List<Song> up = Player.get().upNext();
        List<SoriList.Item> items = new ArrayList<SoriList.Item>();
        for (int i = 0; i < up.size(); i++) {
            final Song s = up.get(i);
            final int index = i;
            SoriList.Item it = new SoriList.Item();
            it.title = s.title;
            it.subtitle = s.artistOrUnknown();
            it.right = s.durationMs > 0 ? Theme.time(s.durationMs) : null;
            it.art = s;
            it.songId = s.id;
            it.click = () -> Player.get().jump(index);
            it.menu = e -> {
                JPopupMenu m = Library.songMenu(v, s, null, -1);
                m.insert(new JPopupMenu.Separator(), 0);
                javax.swing.JMenuItem rm = new javax.swing.JMenuItem("Remove from queue");
                rm.addActionListener(x -> Player.get().removeFromQueue(index));
                m.insert(rm, 0);
                m.show(e.getComponent(), e.getX(), e.getY());
            };
            items.add(it);
        }
        queueList.setItems(items, "The queue is empty");
    }

    private void showVolume() {
        JPopupMenu m = new JPopupMenu();
        int vol;
        synchronized (Store.get()) {
            vol = Store.get().volume;
        }
        Widgets.SeekBar bar = new Widgets.SeekBar(Theme.dp(36), (f, done) -> Player.get().setVolume((int) Math.round(f * 130)));
        bar.setValue(vol / 130.0);
        bar.setPreferredSize(new Dimension(Theme.dp(220), Theme.dp(40)));
        m.add(bar);
        m.show(volume, volume.getWidth() - Theme.dp(220), volume.getHeight());
    }

    // ------------------------------------------------------------ layout

    public void doLayout() {
        int w = getWidth(), h = getHeight();
        landscape = w > h * 1.15;
        int top = Theme.dp(64);
        close.setBounds(Theme.dp(6), (top - Theme.dp(44)) / 2, Theme.dp(44), Theme.dp(44));
        more.setBounds(w - Theme.dp(46), (top - Theme.dp(40)) / 2, Theme.dp(40), Theme.dp(40));
        volume.setBounds(w - Theme.dp(92), (top - Theme.dp(44)) / 2, Theme.dp(44), Theme.dp(44));
        infoBox = new Rectangle(Theme.dp(56), 0, w - Theme.dp(56) - Theme.dp(100), top);
        int controlsH = Theme.dp(96), optionH = Theme.dp(44), seekH = Theme.dp(28), timesH = Theme.dp(22);
        if (landscape) {
            int margin = Theme.dp(24);
            int art = Math.min(h - top - margin, (int) (w * 0.52));
            art = Math.max(art, Theme.dp(120));
            int y0 = top + Math.max(0, (h - top - margin - art) / 2);
            Rectangle left = new Rectangle(margin, y0, art, art);
            artPane.setBounds(left);
            queueScroll.setBounds(left);
            int rx = margin + art + Theme.dp(32), rw = w - rx - margin;
            // Right pane: title block at the top, controls at the bottom (as in the phone's landscape player).
            infoBox = new Rectangle(Theme.dp(56), 0, w - Theme.dp(56) - Theme.dp(100), top);
            int bottom = y0 + art;
            int cy = bottom - controlsH / 2;
            layoutControls(rx, rw, cy);
            int ty = bottom - controlsH - timesH;
            timesBox = new Rectangle(rx, ty, rw, timesH);
            seek.setBounds(rx - Theme.dp(8), ty - seekH, rw + Theme.dp(16), seekH);
            layoutOptions(rx, rw, ty - seekH - optionH / 2 - Theme.dp(4));
        } else {
            int bottomH = optionH + seekH + timesH + controlsH + Theme.dp(12);
            int avail = h - top - bottomH;
            int art = Math.max(Theme.dp(120), Math.min(w, avail));
            Rectangle a = new Rectangle((w - art) / 2, top + (avail - art) / 2, art, art);
            artPane.setBounds(a);
            queueScroll.setBounds(0, top, w, avail);
            int y = h - bottomH;
            int m = Theme.dp(20);
            layoutOptions(m, w - 2 * m, y + optionH / 2);
            seek.setBounds(m - Theme.dp(8), y + optionH, w - 2 * m + Theme.dp(16), seekH);
            timesBox = new Rectangle(m, y + optionH + seekH, w - 2 * m, timesH);
            layoutControls(m, w - 2 * m, h - controlsH / 2 - Theme.dp(6));
        }
    }

    private void layoutOptions(int x, int w, int cy) {
        center(shuffle, x + Theme.dp(22), cy);
        center(star, x + w / 2, cy);
        center(repeat, x + w - Theme.dp(22), cy);
    }

    private void layoutControls(int x, int w, int cy) {
        int cx = x + w / 2;
        center(play, cx, cy);
        int gap = Math.min(Theme.dp(92), w / 4);
        center(prev, cx - gap, cy);
        center(next, cx + gap, cy);
        center(queueBtn, x + Theme.dp(24), cy);
        center(addTo, x + w - Theme.dp(24), cy);
    }

    private static void center(JComponent c, int cx, int cy) {
        Dimension d = c.getPreferredSize();
        c.setBounds(cx - d.width / 2, cy - d.height / 2, d.width, d.height);
    }

    // ------------------------------------------------------------ state

    void update() {
        Player p = Player.get();
        Store st = Store.get();
        Song s = p.current();
        boolean sh, fav;
        int rep;
        synchronized (st) {
            sh = st.shuffle;
            rep = st.repeat;
            fav = s != null && st.isFavorite(s.id);
        }
        play.set(p.playing() ? Icons.PAUSE : Icons.PLAY, Theme.TEXT);
        shuffle.set(Icons.SHUFFLE, sh ? new Color(0x3ea6ff) : Theme.TEXT);
        repeat.set(rep == 2 ? Icons.REPEAT_ONE : Icons.REPEAT, rep == 0 ? Theme.TEXT : new Color(0x3ea6ff));
        star.set(fav ? Icons.STAR_ON : Icons.STAR, fav ? new Color(0xffc21a) : new Color(0x8a8f98));
        MiniPlayer.appImages(play, prev, next, shuffle, repeat, p.playing(), sh, rep);
        star.image(fav ? "music_play_menu_favorite_on" : "music_play_menu_favorite_off");
        queueBtn.image(queueShown && Res.has("music_play_menu_list_focus") ? "music_play_menu_list_focus" : "music_play_menu_list");
        addTo.image("music_play_menu_addplaylist");
        more.image("music_play_menu_more");
        int vol;
        synchronized (st) {
            vol = st.volume;
        }
        volume.image(vol == 0 ? "music_volume_controller_mute" : "music_volume_controller_launch");
        long d = p.duration();
        seek.setValue(d > 0 ? p.position() / (double) d : 0);
        if (s != null && !s.id.equals(lyricsFor)) loadLyrics(s);
        if (queueShown) fillQueue();
        artPane.tick();
        repaint();
    }

    private void loadLyrics(final Song s) {
        lyricsFor = s.id;
        lyrics = null;
        lyricsLoading = true;
        artPane.resetScroll();
        Thread t = new Thread(() -> {
            final Lyrics.Text text = Lyrics.load(s);
            SwingUtilities.invokeLater(() -> {
                if (!s.id.equals(lyricsFor)) return;
                lyrics = text;
                lyricsLoading = false;
                artPane.resetScroll();
                artPane.repaint();
            });
        }, "lyrics");
        t.setDaemon(true);
        t.start();
    }

    /** Waits (for the screenshot harness) until the current song's lyrics are loaded. */
    void awaitLyrics() throws InterruptedException {
        for (int i = 0; i < 100 && lyricsLoading; i++) Thread.sleep(100);
        final Object done = new Object();
        SwingUtilities.invokeLater(() -> {
            synchronized (done) {
                done.notifyAll();
            }
        });
        Thread.sleep(200);
    }

    protected void paintComponent(Graphics g0) {
        super.paintComponent(g0);
        Graphics2D g = (Graphics2D) g0.create();
        Theme.smooth(g);
        Player p = Player.get();
        Song s = p.current();
        // Header: title, artist, album (left of the volume/menu buttons).
        int x = infoBox.x, y = Theme.dp(8);
        int w = infoBox.width;
        g.setFont(Theme.font(17f));
        FontMetrics fm = g.getFontMetrics();
        g.setColor(Theme.TEXT);
        g.drawString(Widgets.ellipsize(s == null ? "Nothing playing" : s.title, fm, w), x, y + fm.getAscent());
        g.setFont(Theme.font(13f));
        FontMetrics sm = g.getFontMetrics();
        g.setColor(new Color(0xb9bec6));
        if (s != null) {
            String line2 = s.artistOrUnknown() + (s.album.isEmpty() ? "" : "  •  " + s.album);
            g.drawString(Widgets.ellipsize(line2, sm, w), x, y + fm.getAscent() + Theme.dp(4) + sm.getAscent());
        }
        if (landscape && s != null) {
            // Big title in the right pane, like the phone's landscape player.
            Rectangle a = artPane.getBounds();
            int rx = a.x + a.width + Theme.dp(32), rw = getWidth() - rx - Theme.dp(24);
            g.setFont(Theme.bold(26f));
            FontMetrics bf = g.getFontMetrics();
            g.setColor(Theme.TEXT);
            int ty = a.y + Theme.dp(20) + bf.getAscent();
            for (String line : wrap(s.title, bf, rw, 2)) {
                g.drawString(line, rx, ty);
                ty += bf.getHeight();
            }
            g.setFont(Theme.font(17f));
            FontMetrics af = g.getFontMetrics();
            g.setColor(Theme.ACCENT_TEXT);
            g.drawString(Widgets.ellipsize(s.artistOrUnknown(), af, rw), rx, ty + Theme.dp(4));
            if (!s.album.isEmpty()) {
                g.setColor(Theme.TEXT_DIM);
                g.drawString(Widgets.ellipsize(s.album + (s.year > 0 ? "  •  " + s.year : ""), af, rw), rx, ty + Theme.dp(10) + af.getAscent());
            }
            String src = s.isYt() ? (Online.offline(s.videoId()) != null ? "YouTube Music  •  downloaded" : "YouTube Music") : "On this computer";
            g.setFont(Theme.font(12.5f));
            g.setColor(new Color(0x6c727c));
            g.drawString(src, rx, ty + Theme.dp(16) + af.getAscent() + g.getFontMetrics().getAscent());
        }
        // Times under the seek bar.
        g.setFont(Theme.font(13f));
        FontMetrics tm = g.getFontMetrics();
        g.setColor(Theme.TEXT);
        long d = p.duration();
        long pos = seek.dragging ? Math.round(seek.value * d) : p.position();
        int ty = timesBox.y + tm.getAscent();
        g.drawString(Theme.time(pos), timesBox.x, ty);
        String ds = Theme.time(d);
        g.drawString(ds, timesBox.x + timesBox.width - tm.stringWidth(ds), ty);
        g.dispose();
    }

    private static List<String> wrap(String text, FontMetrics fm, int width, int maxLines) {
        List<String> out = new ArrayList<String>();
        String rest = text;
        while (!rest.isEmpty() && out.size() < maxLines) {
            if (fm.stringWidth(rest) <= width || out.size() == maxLines - 1) {
                out.add(Widgets.ellipsize(rest, fm, width));
                break;
            }
            int cut = rest.length();
            while (cut > 0 && fm.stringWidth(rest.substring(0, cut)) > width) cut = rest.lastIndexOf(' ', cut - 1);
            if (cut <= 0) cut = Math.max(1, rest.length() / 2);
            out.add(rest.substring(0, cut).trim());
            rest = rest.substring(cut).trim();
        }
        return out;
    }

    // ------------------------------------------------------------ art + lyrics

    private final class ArtPane extends JComponent {
        private double scroll = -1;      // current scroll offset of the lyrics (px)
        private long userScrolledAt;

        ArtPane() {
            addMouseListener(new MouseAdapter() {
                public void mouseClicked(MouseEvent e) {
                    if (e.getButton() == MouseEvent.BUTTON1) toggleLyrics();
                }
            });
            addMouseWheelListener((MouseWheelEvent e) -> {
                if (lyrics == null || !Store.get().lyricsShown) return;
                scroll += e.getWheelRotation() * Theme.dp(40);
                userScrolledAt = System.currentTimeMillis();
                repaint();
            });
        }

        void resetScroll() {
            scroll = -1;
            userScrolledAt = 0;
        }

        void tick() {
            if (lyrics != null && lyrics.synced && Store.get().lyricsShown) repaint();
        }

        protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create();
            Theme.smooth(g);
            int size = Math.min(getWidth(), getHeight());
            Song s = Player.get().current();
            if (s == null) Art.placeholder(g, 0, 0, size);
            else Art.paint(g, s, 0, 0, size, this::repaint);
            if (lyrics != null && Store.get().lyricsShown) paintLyrics(g, size);
            g.dispose();
        }

        private void paintLyrics(Graphics2D g, int size) {
            g.setComposite(AlphaComposite.SrcOver.derive(0.62f));
            g.setColor(Color.BLACK);
            g.fillRect(0, 0, size, size);
            g.setComposite(AlphaComposite.SrcOver);
            Font base = Theme.font(17f), now = Theme.bold(18.5f);
            FontMetrics fm = g.getFontMetrics(base);
            int lineH = fm.getHeight() + Theme.dp(6);
            int pad = Theme.dp(20);
            int cur = lyrics.at(Player.get().position());
            List<String[]> wrapped = new ArrayList<String[]>();
            List<Integer> starts = new ArrayList<Integer>();
            int total = 0;
            for (Lyrics.Line l : lyrics.lines) {
                List<String> parts = wrap(l.text.isEmpty() ? " " : l.text, g.getFontMetrics(now), size - 2 * pad, 4);
                wrapped.add(parts.toArray(new String[0]));
                starts.add(total);
                total += parts.size() * lineH;
            }
            // Keep the current line a third of the way down, unless the user scrolled recently.
            boolean auto = System.currentTimeMillis() - userScrolledAt > 4000;
            if (lyrics.synced && cur >= 0 && auto) {
                double target = starts.get(cur) - size / 3.0;
                scroll = scroll < 0 ? target : scroll + (target - scroll) * 0.35;
            } else if (scroll < 0) {
                scroll = lyrics.synced ? -size / 3.0 : -pad;
            }
            scroll = Math.max(-size / 2.0, Math.min(scroll, Math.max(0, total - size / 2.0)));
            g.setClip(0, 0, size, size);
            for (int i = 0; i < wrapped.size(); i++) {
                int y0 = (int) (starts.get(i) - scroll);
                String[] parts = wrapped.get(i);
                if (y0 + parts.length * lineH < 0 || y0 > size) continue;
                boolean isNow = i == cur;
                g.setFont(isNow ? now : base);
                FontMetrics m = g.getFontMetrics();
                g.setColor(isNow ? Theme.LYRIC_NOW : lyrics.synced ? new Color(255, 255, 255, 150) : new Color(255, 255, 255, 220));
                for (int k = 0; k < parts.length; k++) {
                    int y = y0 + k * lineH + m.getAscent();
                    g.drawString(parts[k], (size - m.stringWidth(parts[k])) / 2, y);
                }
            }
        }
    }
}
