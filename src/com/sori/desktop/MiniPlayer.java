package com.sori.desktop;

import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;

import javax.swing.JComponent;
import javax.swing.JPanel;

/** The bar at the bottom of the library: art, title, seek bar, times and the controls. */
final class MiniPlayer extends JPanel {
    private final MainView v;
    private final Widgets.IconButton shuffle, prev, play, next, repeat;
    private final Widgets.SeekBar seek;
    private final JComponent art;

    MiniPlayer(MainView v) {
        super(null);
        this.v = v;
        setBackground(Theme.MINI_BG);
        setPreferredSize(new Dimension(Theme.dp(400), Theme.dp(98)));
        Player p = Player.get();
        shuffle = new Widgets.IconButton(Icons.SHUFFLE, Theme.dp(34), Theme.dp(22), Widgets.Look.PLAIN, p::toggleShuffle);
        prev = new Widgets.IconButton(Icons.PREV, Theme.dp(36), Theme.dp(16), Widgets.Look.RING, p::previous);
        play = new Widgets.IconButton(Icons.PLAY, Theme.dp(42), Theme.dp(20), Widgets.Look.DISC, p::playPause);
        next = new Widgets.IconButton(Icons.NEXT, Theme.dp(36), Theme.dp(16), Widgets.Look.RING, p::next);
        repeat = new Widgets.IconButton(Icons.REPEAT, Theme.dp(34), Theme.dp(22), Widgets.Look.PLAIN, p::cycleRepeat);
        seek = new Widgets.SeekBar(Theme.dp(16), (f, done) -> {
            if (done) Player.get().seek(Math.round(f * Player.get().duration()));
        });
        seek.thickness = Theme.dp(2);
        seek.track = new Color(0x2f4a6a);
        seek.thumb = new Color(0x1b9ff0);
        seek.thumbImage = "music_miniplayer_progressive_ing";
        art = new JComponent() {
            protected void paintComponent(Graphics g0) {
                Graphics2D g = (Graphics2D) g0.create();
                Song s = Player.get().current();
                if (s == null) Art.placeholder(g, 0, 0, getWidth());
                else Art.paint(g, s, 0, 0, getWidth(), this::repaint);
                g.dispose();
            }
        };
        art.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        art.setToolTipText("Open the player");
        MouseAdapter open = new MouseAdapter() {
            public void mouseClicked(MouseEvent e) {
                if (Player.get().current() != null) v.showPlayer(true);
            }
        };
        art.addMouseListener(open);
        addMouseListener(new MouseAdapter() {
            public void mouseClicked(MouseEvent e) {
                // The title line opens the player too.
                if (e.getY() < Theme.dp(26) && Player.get().current() != null) v.showPlayer(true);
            }
        });
        for (JComponent c : new JComponent[] {art, seek, shuffle, prev, play, next, repeat}) add(c);
        update();
    }

    public void doLayout() {
        int h = getHeight(), w = getWidth();
        int a = h - Theme.dp(8);
        art.setBounds(Theme.dp(4), Theme.dp(4), a, a);
        int x0 = a + Theme.dp(12), right = w - Theme.dp(8);
        seek.setBounds(x0 - Theme.dp(8), Theme.dp(24), right - x0 + Theme.dp(16), Theme.dp(16));
        int cy = h - Theme.dp(25);
        int cx = x0 + (right - x0) / 2;
        place(play, cx, cy);
        place(prev, cx - Theme.dp(50), cy);
        place(next, cx + Theme.dp(50), cy);
        place(shuffle, x0 + Theme.dp(16), cy);
        place(repeat, right - Theme.dp(16), cy);
    }

    private static void place(JComponent c, int cx, int cy) {
        Dimension d = c.getPreferredSize();
        c.setBounds(cx - d.width / 2, cy - d.height / 2, d.width, d.height);
    }

    void update() {
        Player p = Player.get();
        Store st = Store.get();
        boolean sh;
        int rep;
        synchronized (st) {
            sh = st.shuffle;
            rep = st.repeat;
        }
        play.set(p.playing() ? Icons.PAUSE : Icons.PLAY, Theme.TEXT);
        shuffle.set(Icons.SHUFFLE, sh ? new Color(0x3ea6ff) : Theme.TEXT);
        repeat.set(rep == 2 ? Icons.REPEAT_ONE : Icons.REPEAT, rep == 0 ? Theme.TEXT : new Color(0x3ea6ff));
        appImages(play, prev, next, shuffle, repeat, p.playing(), sh, rep);
        long d = p.duration();
        seek.setValue(d > 0 ? p.position() / (double) d : 0);
        repaint();
    }

    /** The phone app's button images for the current state (drawn icons if they're missing). */
    static void appImages(Widgets.IconButton play, Widgets.IconButton prev, Widgets.IconButton next,
            Widgets.IconButton shuffle, Widgets.IconButton repeat, boolean playing, boolean sh, int rep) {
        play.image(playing ? "music_play_control_pause" : "music_play_control_play");
        prev.image("music_play_control_rew");
        next.image("music_play_control_ff");
        shuffle.image(sh ? "music_play_menu_on_shuffle" : "music_play_menu_off_shuffle");
        repeat.image(rep == 0 ? "music_play_menu_rep_off" : rep == 1 ? "music_play_menu_rep_all" : "music_play_menu_rep_1");
    }


    protected void paintComponent(Graphics g0) {
        super.paintComponent(g0);
        Graphics2D g = (Graphics2D) g0.create();
        Res.drawNine(g, "music_miniplayer_controller_bg.9", 0, 0, getWidth(), getHeight());
        Theme.smooth(g);
        Player p = Player.get();
        Song s = p.current();
        int x0 = getHeight() - Theme.dp(8) + Theme.dp(12), right = getWidth() - Theme.dp(8);
        g.setFont(Theme.font(14f));
        FontMetrics fm = g.getFontMetrics();
        g.setColor(Theme.TEXT);
        String title = s == null ? "Nothing playing" : s.title + (s.artist.isEmpty() ? "" : "  —  " + s.artist);
        g.drawString(Widgets.ellipsize(title, fm, right - x0), x0, Theme.dp(6) + fm.getAscent());
        g.setFont(Theme.font(11.5f));
        FontMetrics tm = g.getFontMetrics();
        g.setColor(new Color(0xd6dde6));
        int ty = Theme.dp(40) + tm.getAscent();
        g.drawString(Theme.time(p.position()), x0, ty);
        String d = Theme.time(p.duration());
        g.drawString(d, right - tm.stringWidth(d), ty);
        g.dispose();
    }
}
