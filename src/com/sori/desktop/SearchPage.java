package com.sori.desktop;

import com.sori.plus.yt.Yt;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;

/** YouTube Music search: songs (play with radio) and albums (open the album page). */
final class SearchPage extends MainView.Page {
    private final MainView v;
    private final JPanel root = new JPanel(new BorderLayout());
    private final JTextField field = new JTextField();
    private final Chips chips = new Chips();
    private final SoriList list = new SoriList();
    private String status = "Search for songs or albums, or paste a playlist link to import it.";
    private boolean albums;
    private String lastQuery;
    private int generation;
    private List<Yt.Track> songResults = new ArrayList<Yt.Track>();
    private List<Yt.Album> albumResults = new ArrayList<Yt.Album>();

    SearchPage(MainView v) {
        this.v = v;
        root.setBackground(Theme.BG);
        JPanel top = new JPanel(new BorderLayout());
        top.setBackground(Theme.BAR);
        top.setBorder(BorderFactory.createEmptyBorder(Theme.dp(4), Theme.dp(14), 0, Theme.dp(14)));
        field.setFont(Theme.font(17f));
        field.setBackground(Theme.BAR);
        field.setForeground(Theme.TEXT);
        field.setCaretColor(Theme.TEXT);
        field.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(0, 0, Theme.dp(2), 0, Theme.TEXT),
                BorderFactory.createEmptyBorder(Theme.dp(6), 0, Theme.dp(6), 0)));
        field.addActionListener(e -> search(field.getText().trim()));
        top.add(field, BorderLayout.NORTH);
        top.add(chips, BorderLayout.SOUTH);
        root.add(top, BorderLayout.NORTH);
        JScrollPane sp = Widgets.scroll(new MainView.Column(new StatusLine(), list), Theme.BG);
        root.add(sp, BorderLayout.CENTER);
        list.setItems(new ArrayList<SoriList.Item>(), "Search YouTube Music");
    }

    String title() {
        return "YouTube Music";
    }

    JComponent component() {
        return root;
    }

    boolean showsSearch() {
        return false;
    }

    void shown() {
        focus();
    }

    void focus() {
        SwingUtilities.invokeLater(() -> {
            field.requestFocusInWindow();
            field.selectAll();
        });
    }

    void refresh() {
        show();
    }

    void menu(JPopupMenu m) {
        if (!songResults.isEmpty() && !albums) {
            Widgets.item(m, "Save all results to library", () -> {
                for (Yt.Track t : songResults) Store.get().put(Song.of(t), true);
                v.toast("Saved " + songResults.size() + " songs");
            });
            Widgets.item(m, "Download all results", () -> {
                List<Song> l = new ArrayList<Song>();
                for (Yt.Track t : songResults) l.add(Song.of(t));
                Online.download(l);
            });
        }
    }

    /** Text a test harness can type in. */
    void type(String q) {
        field.setText(q);
    }

    void search(String q) {
        if (q.isEmpty()) return;
        if (Actions.isPlaylistLink(q)) {
            Actions.importLink(v, q);
            return;
        }
        lastQuery = q;
        final int gen = ++generation;
        final boolean forAlbums = albums;
        setStatus("Searching…");
        Thread t = new Thread(() -> {
            try {
                final List<Yt.Track> songs = forAlbums ? null : Online.yt().search(q);
                final List<Yt.Album> found = forAlbums ? Online.yt().searchAlbums(q) : null;
                SwingUtilities.invokeLater(() -> {
                    if (gen != generation) return;
                    if (songs != null) songResults = songs;
                    if (found != null) albumResults = found;
                    int n = forAlbums ? found.size() : songs.size();
                    setStatus(n == 0 ? "Nothing found" : forAlbums ? "Click an album to open it. Right-click for more."
                            : "Click a song to play it and its radio. Right-click for more.");
                    show();
                });
            } catch (Exception e) {
                SwingUtilities.invokeLater(() -> {
                    if (gen == generation) setStatus("Search failed: " + e.getMessage());
                });
            }
        }, "search");
        t.setDaemon(true);
        t.start();
    }

    /** Runs the search synchronously (for the screenshot harness). */
    void searchNow(String q, boolean forAlbums) throws Exception {
        albums = forAlbums;
        lastQuery = q;
        field.setText(q);
        if (forAlbums) albumResults = Online.yt().searchAlbums(q);
        else songResults = Online.yt().search(q);
        setStatus(forAlbums ? "Click an album to open it. Right-click for more." : "Click a song to play it and its radio. Right-click for more.");
        show();
    }

    private void setStatus(String s) {
        status = s;
        root.repaint();
    }

    private void show() {
        List<SoriList.Item> items = new ArrayList<SoriList.Item>();
        if (albums) {
            for (final Yt.Album a : albumResults) {
                SoriList.Item it = new SoriList.Item();
                it.kind = SoriList.Kind.SEARCH_ROW;
                it.title = a.title;
                it.subtitle = a.artist + (a.year > 0 ? " • " + a.year : "");
                Song art = new Song();
                art.id = "yt:album-" + a.browseId;
                art.thumb = a.thumb;
                it.art = art;
                it.click = () -> openAlbum(a);
                it.menu = e -> {
                    JPopupMenu m = new JPopupMenu();
                    Widgets.item(m, "Open", () -> openAlbum(a));
                    Widgets.item(m, "Play", () -> loadAlbum(a, al -> Player.get().play(songs(al), 0)));
                    Widgets.item(m, "Save album to library", () -> loadAlbum(a, al -> saveAlbum(al)));
                    m.show(e.getComponent(), e.getX(), e.getY());
                };
                items.add(it);
            }
        } else {
            for (final Yt.Track t : songResults) {
                final Song s = Song.of(t);
                SoriList.Item it = new SoriList.Item();
                it.kind = SoriList.Kind.SEARCH_ROW;
                it.title = s.title;
                it.subtitle = s.artist + (s.album.isEmpty() ? "" : " • " + s.album);
                it.right = s.durationMs > 0 ? Theme.time(s.durationMs) : null;
                it.art = s;
                it.songId = s.id;
                it.click = () -> playWithRadio(s);
                it.menu = e -> {
                    JPopupMenu m = Library.songMenu(v, s, null, -1);
                    m.insert(new javax.swing.JPopupMenu.Separator(), 0);
                    javax.swing.JMenuItem play = new javax.swing.JMenuItem("Play with radio");
                    play.addActionListener(x -> playWithRadio(s));
                    m.insert(play, 0);
                    m.show(e.getComponent(), e.getX(), e.getY());
                };
                items.add(it);
            }
        }
        list.setItems(items, lastQuery == null ? "Search YouTube Music" : "Nothing found");
    }

    private void playWithRadio(final Song s) {
        Player.get().play(Collections.singletonList(s), 0);
        setStatus("Playing " + s.title + "…");
        Thread t = new Thread(() -> {
            try {
                List<Yt.Track> radio = Online.yt().radio(s.videoId());
                final List<Song> more = new ArrayList<Song>();
                for (Yt.Track r : radio) if (!r.videoId.equals(s.videoId())) more.add(Song.of(r));
                SwingUtilities.invokeLater(() -> {
                    Song cur = Player.get().current();
                    if (cur == null || !cur.id.equals(s.id) || Player.get().queue().size() != 1) return;
                    Player.get().enqueue(more, false);
                    setStatus("Playing " + s.title + " + " + more.size() + " radio songs");
                });
            } catch (Exception e) {
                SwingUtilities.invokeLater(() -> setStatus("Playing " + s.title + " (no radio: " + e.getMessage() + ")"));
            }
        }, "radio");
        t.setDaemon(true);
        t.start();
    }

    // ------------------------------------------------------------ albums

    interface AlbumUse {
        void use(Yt.Album a);
    }

    private void loadAlbum(final Yt.Album a, final AlbumUse use) {
        if (!a.tracks.isEmpty()) {
            use.use(a);
            return;
        }
        setStatus("Opening " + a.title + "…");
        Thread t = new Thread(() -> {
            try {
                final Yt.Album full = Online.yt().album(a.browseId);
                if (full.thumb == null) full.thumb = a.thumb;
                SwingUtilities.invokeLater(() -> {
                    a.tracks = full.tracks;
                    if (a.year == 0) a.year = full.year;
                    setStatus("Click an album to open it. Right-click for more.");
                    use.use(full);
                });
            } catch (Exception e) {
                SwingUtilities.invokeLater(() -> setStatus("Could not open the album: " + e.getMessage()));
            }
        }, "album");
        t.setDaemon(true);
        t.start();
    }

    private void openAlbum(Yt.Album a) {
        loadAlbum(a, full -> v.push(new AlbumPage(v, full)));
    }

    static List<Song> songs(Yt.Album a) {
        List<Song> l = new ArrayList<Song>();
        for (Yt.Track t : a.tracks) l.add(Song.of(t));
        return l;
    }

    static void saveAlbum(Yt.Album a) {
        for (Song s : songs(a)) Store.get().put(s, true);
    }

    /** A YouTube Music album: cover, title, artist • year and its songs. */
    static final class AlbumPage extends MainView.Page {
        private final MainView v;
        private final Yt.Album album;
        private final List<Song> songs;
        private final JScrollPane scroll;
        private final SoriList list = new SoriList();

        AlbumPage(MainView v, Yt.Album album) {
            this.v = v;
            this.album = album;
            this.songs = songs(album);
            scroll = Widgets.scroll(new MainView.Column(new Header(), list), Theme.BG);
            refresh();
        }

        String title() {
            return album.title;
        }

        JComponent component() {
            return scroll;
        }

        void refresh() {
            List<SoriList.Item> items = new ArrayList<SoriList.Item>();
            for (int i = 0; i < songs.size(); i++) {
                final Song s = songs.get(i);
                final int index = i;
                SoriList.Item it = new SoriList.Item();
                it.title = (s.trackNo > 0 ? s.trackNo + ".  " : "") + s.title;
                it.subtitle = s.artist;
                it.right = s.durationMs > 0 ? Theme.time(s.durationMs) : null;
                it.noArt = true;
                it.songId = s.id;
                it.click = () -> Player.get().play(songs, index);
                it.menu = e -> Library.songMenu(v, s, null, -1).show(e.getComponent(), e.getX(), e.getY());
                items.add(it);
            }
            list.setItems(items, "No songs");
        }

        void menu(JPopupMenu m) {
            Widgets.item(m, "Save album to library", this::save);
            Widgets.item(m, "Download album for offline", () -> Online.download(songs));
        }

        private void save() {
            saveAlbum(album);
            v.toast("Saved " + album.title + " to your library");
        }

        private final class Header extends JPanel {
            private final int art = Theme.dp(150);

            Header() {
                super(null);
                setBackground(Theme.BG);
                add(Widgets.textButton("Play", e -> Player.get().play(songs, 0)));
                add(Widgets.textButton("Shuffle", e -> Player.get().play(songs, 0, true)));
                add(Widgets.textButton("Save", e -> save()));
                add(Widgets.textButton("Download", e -> {
                    Online.download(songs);
                    v.toast("Downloading " + songs.size() + " songs for offline");
                }));
            }

            public void doLayout() {
                int x = art + Theme.dp(32), y = Theme.dp(16) + art - Theme.dp(34);
                for (Component c : getComponents()) {
                    Dimension d = c.getPreferredSize();
                    c.setBounds(x, y, d.width, d.height);
                    x += d.width + Theme.dp(8);
                }
            }

            public Dimension getPreferredSize() {
                return new Dimension(Theme.dp(300), art + Theme.dp(32));
            }

            protected void paintComponent(Graphics g0) {
                super.paintComponent(g0);
                Graphics2D g = (Graphics2D) g0.create();
                Theme.smooth(g);
                int x = Theme.dp(16), y = Theme.dp(16);
                Song cover = songs.isEmpty() ? null : songs.get(0);
                if (album.thumb != null) {
                    cover = new Song();
                    cover.id = "yt:album-" + album.browseId;
                    cover.thumb = album.thumb;
                }
                Art.paint(g, cover, x, y, art, this::repaint);
                int tx = x + art + Theme.dp(16), tw = getWidth() - tx - Theme.dp(16);
                g.setFont(Theme.bold(20f));
                FontMetrics fm = g.getFontMetrics();
                g.setColor(Theme.TEXT);
                g.drawString(Widgets.ellipsize(album.title, fm, tw), tx, y + fm.getAscent());
                g.setFont(Theme.font(14f));
                FontMetrics sm = g.getFontMetrics();
                g.setColor(Theme.ACCENT_TEXT);
                int ly = y + fm.getAscent() + Theme.dp(8) + sm.getAscent();
                g.drawString(Widgets.ellipsize(album.artist + (album.year > 0 ? "  •  " + album.year : ""), sm, tw), tx, ly);
                long ms = 0;
                for (Song s : songs) ms += s.durationMs;
                g.setColor(Theme.TEXT_DIM);
                g.drawString(songs.size() + (songs.size() == 1 ? " song" : " songs") + "  •  " + (ms / 60000) + " min", tx, ly + Theme.dp(6) + sm.getAscent());
                g.setColor(new Color(0x4b4f57));
                g.fillRect(0, getHeight() - 1, getWidth(), 1);
                g.dispose();
            }
        }
    }

    // ------------------------------------------------------------ chips and status

    private final class Chips extends JComponent {
        Chips() {
            setPreferredSize(new Dimension(Theme.dp(300), Theme.dp(44)));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addMouseListener(new MouseAdapter() {
                public void mousePressed(MouseEvent e) {
                    boolean a = e.getX() > Theme.dp(90);
                    if (e.getX() > Theme.dp(190)) return;
                    if (a != albums) {
                        albums = a;
                        repaint();
                        show();
                        if (lastQuery != null) search(lastQuery);
                    }
                }
            });
        }

        protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create();
            Theme.smooth(g);
            g.setFont(Theme.font(15f));
            FontMetrics fm = g.getFontMetrics();
            int y = (getHeight() + fm.getAscent() - fm.getDescent()) / 2;
            String[] names = {"Songs", "Albums"};
            for (int i = 0; i < 2; i++) {
                boolean on = (i == 1) == albums;
                int x = Theme.dp(10) + i * Theme.dp(90);
                g.setColor(on ? new Color(0x1e9be9) : Theme.TEXT_DIM);
                g.drawString(names[i], x, y);
                if (on) g.fillRect(x, getHeight() - Theme.dp(3), fm.stringWidth(names[i]), Theme.dp(3));
            }
            g.dispose();
        }
    }

    private final class StatusLine extends JComponent {
        StatusLine() {
            setPreferredSize(new Dimension(Theme.dp(300), Theme.dp(40)));
        }

        protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create();
            Theme.smooth(g);
            g.setColor(Theme.BG);
            g.fillRect(0, 0, getWidth(), getHeight());
            g.setFont(Theme.font(13.5f));
            FontMetrics fm = g.getFontMetrics();
            g.setColor(Theme.TEXT_DIM);
            g.drawString(Widgets.ellipsize(status, fm, getWidth() - Theme.dp(28)), Theme.dp(14), (getHeight() + fm.getAscent() - fm.getDescent()) / 2);
            g.dispose();
        }
    }
}
