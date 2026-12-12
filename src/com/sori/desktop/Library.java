package com.sori.desktop;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import javax.swing.JComponent;
import javax.swing.JMenu;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;

/** What the library tabs and pages list, and the song right-click menu. */
final class Library {
    private Library() {
    }

    private static final Comparator<String> TEXT = String.CASE_INSENSITIVE_ORDER;

    // ------------------------------------------------------------ tabs

    static List<SoriList.Item> playlistsTab(final MainView v) {
        Store st = Store.get();
        List<SoriList.Item> out = new ArrayList<SoriList.Item>();
        out.add(SoriList.Item.header("Default playlists", null));
        out.add(playlistRow(v, "Favorite tracks", Library::favorites, null));
        out.add(playlistRow(v, "Most played", Library::mostPlayed, null));
        out.add(playlistRow(v, "Recently played", Library::recentlyPlayed, null));
        out.add(playlistRow(v, "Recently added", Library::recentlyAdded, null));
        List<Store.Playlist> pls;
        synchronized (st) {
            pls = new ArrayList<Store.Playlist>(st.playlists);
        }
        pls.sort((a, b) -> TEXT.compare(a.name, b.name));
        out.add(SoriList.Item.header("My playlists", pls.isEmpty() ? "No playlists" : pls.size() + (pls.size() == 1 ? " playlist" : " playlists")));
        for (final Store.Playlist p : pls) out.add(playlistRow(v, p.name, () -> playlistSongs(p), p));
        SoriList.Item create = new SoriList.Item();
        create.kind = SoriList.Kind.CREATE;
        create.title = "Create playlist";
        create.click = () -> Actions.createPlaylist(v, null);
        out.add(create);
        return out;
    }

    private static SoriList.Item playlistRow(final MainView v, final String name, final Supplier<List<Song>> songs, final Store.Playlist p) {
        List<Song> list = songs.get();
        SoriList.Item it = new SoriList.Item();
        it.title = name;
        it.subtitle = countAndTime(list);
        it.art = list.isEmpty() ? null : list.get(0);
        it.click = () -> v.push(new SongsPage(v, name, songs, p));
        it.menu = e -> {
            JPopupMenu m = new JPopupMenu();
            Widgets.item(m, "Play", () -> {
                List<Song> l = songs.get();
                if (!l.isEmpty()) Player.get().play(l, 0);
            });
            Widgets.item(m, "Shuffle", () -> {
                List<Song> l = songs.get();
                if (!l.isEmpty()) Player.get().play(l, 0, true);
            });
            Widgets.item(m, "Download for offline", () -> Online.download(songs.get()));
            if (p != null) {
                m.addSeparator();
                Widgets.item(m, "Rename…", () -> Actions.renamePlaylist(v, p));
                Widgets.item(m, "Delete", () -> Actions.deletePlaylist(v, p));
            }
            m.show(e.getComponent(), e.getX(), e.getY());
        };
        return it;
    }

    static List<SoriList.Item> tracksTab(MainView v) {
        List<Song> songs = Store.get().library();
        songs.sort((a, b) -> TEXT.compare(a.title, b.title));
        List<SoriList.Item> out = new ArrayList<SoriList.Item>();
        if (songs.isEmpty()) return out;
        SoriList.Item sh = new SoriList.Item();
        sh.kind = SoriList.Kind.SHUFFLE;
        sh.title = "Shuffle " + songs.size() + (songs.size() == 1 ? " track" : " tracks");
        sh.click = () -> Player.get().play(songs, 0, true);
        out.add(sh);
        out.addAll(songItems(v, songs, null, false));
        return out;
    }

    static List<SoriList.Item> albumsTab(final MainView v) {
        Map<String, List<Song>> albums = new LinkedHashMap<String, List<Song>>();
        for (Song s : Store.get().library()) {
            if (s.isYt() && s.album.isEmpty()) continue; // music videos without an album
            albums.computeIfAbsent(s.albumKey(), k -> new ArrayList<Song>()).add(s);
        }
        List<List<Song>> list = new ArrayList<List<Song>>(albums.values());
        list.sort((a, b) -> TEXT.compare(a.get(0).albumOrUnknown(), b.get(0).albumOrUnknown()));
        List<SoriList.Item> out = new ArrayList<SoriList.Item>();
        for (final List<Song> songs : list) {
            final Song first = sortAlbum(songs).get(0);
            SoriList.Item it = new SoriList.Item();
            it.title = first.albumOrUnknown();
            it.subtitle = first.albumArtistOrArtist();
            it.art = first;
            final String key = first.albumKey();
            it.click = () -> openAlbum(v, key);
            it.menu = e -> groupMenu(e, () -> albumSongs(key));
            out.add(it);
        }
        return out;
    }

    static List<SoriList.Item> artistsTab(final MainView v) {
        Map<String, List<Song>> artists = new LinkedHashMap<String, List<Song>>();
        for (Song s : Store.get().library()) artists.computeIfAbsent(s.artistOrUnknown().toLowerCase(), k -> new ArrayList<Song>()).add(s);
        List<List<Song>> list = new ArrayList<List<Song>>(artists.values());
        list.sort((a, b) -> TEXT.compare(a.get(0).artistOrUnknown(), b.get(0).artistOrUnknown()));
        List<SoriList.Item> out = new ArrayList<SoriList.Item>();
        for (final List<Song> songs : list) {
            final String name = songs.get(0).artistOrUnknown();
            int albums = 0;
            java.util.Set<String> seen = new java.util.HashSet<String>();
            for (Song s : songs) if (!s.album.isEmpty() && seen.add(s.album.toLowerCase())) albums++;
            SoriList.Item it = new SoriList.Item();
            it.title = name;
            it.subtitle = albums + (albums == 1 ? " album / " : " albums / ") + songs.size() + (songs.size() == 1 ? " track" : " tracks");
            it.art = songs.get(0);
            it.click = () -> openArtist(v, name);
            it.menu = e -> groupMenu(e, () -> artistSongs(name));
            out.add(it);
        }
        return out;
    }

    static List<SoriList.Item> foldersTab(final MainView v) {
        Map<String, List<Song>> folders = new LinkedHashMap<String, List<Song>>();
        for (Song s : Store.get().library()) folders.computeIfAbsent(s.folder(), k -> new ArrayList<Song>()).add(s);
        List<String> keys = new ArrayList<String>(folders.keySet());
        keys.sort(TEXT);
        List<SoriList.Item> out = new ArrayList<SoriList.Item>();
        for (final String f : keys) {
            List<Song> songs = folders.get(f);
            SoriList.Item it = new SoriList.Item();
            int slash = f.lastIndexOf('/');
            it.title = slash >= 0 && slash < f.length() - 1 ? f.substring(slash + 1) : f;
            it.subtitle = (f.startsWith("/") ? f.replace(System.getProperty("user.home"), "~") + "  •  " : "") + countAndTime(songs);
            it.art = songs.get(0);
            final Supplier<List<Song>> sup = () -> folderSongs(f);
            it.click = () -> v.push(new SongsPage(v, it.title, sup, null));
            it.menu = e -> groupMenu(e, sup);
            out.add(it);
        }
        return out;
    }

    private static void groupMenu(MouseEvent e, final Supplier<List<Song>> songs) {
        JPopupMenu m = new JPopupMenu();
        Widgets.item(m, "Play", () -> Player.get().play(songs.get(), 0));
        Widgets.item(m, "Shuffle", () -> Player.get().play(songs.get(), 0, true));
        Widgets.item(m, "Play next", () -> Player.get().enqueue(songs.get(), true));
        Widgets.item(m, "Add to queue", () -> Player.get().enqueue(songs.get(), false));
        m.add(playlistSubmenu(null, songs));
        m.show(e.getComponent(), e.getX(), e.getY());
    }

    // ------------------------------------------------------------ song lists

    static List<Song> favorites() {
        Store st = Store.get();
        synchronized (st) {
            List<Song> l = st.songs(st.favorites);
            Collections.reverse(l);
            return l;
        }
    }

    static List<Song> mostPlayed() {
        Store st = Store.get();
        synchronized (st) {
            List<Song> l = st.songs(st.plays.keySet());
            l.sort((a, b) -> st.playCount(b.id) - st.playCount(a.id));
            return l.size() > 50 ? new ArrayList<Song>(l.subList(0, 50)) : l;
        }
    }

    static List<Song> recentlyPlayed() {
        Store st = Store.get();
        synchronized (st) {
            List<Song> l = st.songs(st.recent);
            return l.size() > 50 ? new ArrayList<Song>(l.subList(0, 50)) : l;
        }
    }

    /** Saved in the last two weeks, newest first. */
    static List<Song> recentlyAdded() {
        long since = System.currentTimeMillis() - 14L * 86400_000L;
        List<Song> l = new ArrayList<Song>();
        for (Song s : Store.get().library()) if (s.added >= since) l.add(s);
        l.sort((a, b) -> Long.compare(b.added, a.added));
        return l.size() > 100 ? new ArrayList<Song>(l.subList(0, 100)) : l;
    }

    static List<Song> playlistSongs(Store.Playlist p) {
        Store st = Store.get();
        synchronized (st) {
            return st.songs(p.ids);
        }
    }

    static List<Song> albumSongs(String key) {
        List<Song> l = new ArrayList<Song>();
        for (Song s : Store.get().library()) if (s.albumKey().equals(key)) l.add(s);
        return sortAlbum(l);
    }

    private static List<Song> sortAlbum(List<Song> l) {
        l.sort((a, b) -> {
            int ta = a.trackNo > 0 ? a.trackNo : 9999, tb = b.trackNo > 0 ? b.trackNo : 9999;
            return ta != tb ? ta - tb : TEXT.compare(a.title, b.title);
        });
        return l;
    }

    static List<Song> artistSongs(String name) {
        List<Song> l = new ArrayList<Song>();
        for (Song s : Store.get().library()) if (s.artistOrUnknown().equalsIgnoreCase(name)) l.add(s);
        l.sort((a, b) -> {
            int c = TEXT.compare(a.albumOrUnknown(), b.albumOrUnknown());
            if (c != 0) return c;
            int ta = a.trackNo > 0 ? a.trackNo : 9999, tb = b.trackNo > 0 ? b.trackNo : 9999;
            return ta != tb ? ta - tb : TEXT.compare(a.title, b.title);
        });
        return l;
    }

    static List<Song> folderSongs(String folder) {
        List<Song> l = new ArrayList<Song>();
        for (Song s : Store.get().library()) if (s.folder().equals(folder)) l.add(s);
        l.sort((a, b) -> TEXT.compare(a.isYt() ? a.title : a.id, b.isYt() ? b.title : b.id));
        return l;
    }

    static String countAndTime(List<Song> songs) {
        long ms = 0;
        for (Song s : songs) ms += s.durationMs;
        if (songs.isEmpty()) return "No tracks / 00:00";
        return songs.size() + (songs.size() == 1 ? " track / " : " tracks / ") + Theme.time(ms);
    }

    /** Rows for songs; clicking one plays the whole list from it. */
    static List<SoriList.Item> songItems(final MainView v, final List<Song> songs, final Store.Playlist from, boolean durations) {
        List<SoriList.Item> out = new ArrayList<SoriList.Item>();
        for (int i = 0; i < songs.size(); i++) {
            final Song s = songs.get(i);
            final int index = i;
            SoriList.Item it = new SoriList.Item();
            it.title = s.title;
            it.subtitle = s.artistOrUnknown();
            it.right = durations && s.durationMs > 0 ? Theme.time(s.durationMs) : null;
            it.art = s;
            it.songId = s.id;
            it.click = () -> Player.get().play(songs, index);
            it.menu = e -> songMenu(v, s, from, index).show(e.getComponent(), e.getX(), e.getY());
            out.add(it);
        }
        return out;
    }

    // ------------------------------------------------------------ menus

    static JPopupMenu songMenu(final MainView v, final Song s, final Store.Playlist from, final int indexInPlaylist) {
        JPopupMenu m = new JPopupMenu();
        Widgets.item(m, "Play next", () -> Player.get().enqueue(Collections.singletonList(s), true));
        Widgets.item(m, "Add to queue", () -> Player.get().enqueue(Collections.singletonList(s), false));
        m.add(playlistSubmenu(v, () -> Collections.singletonList(s)));
        boolean fav = Store.get().isFavorite(s.id);
        Widgets.item(m, fav ? "Remove from favourites" : "Add to favourites", () -> Store.get().toggleFavorite(s));
        if (s.isYt()) {
            Song have = Store.get().song(s.id);
            if (have != null && have.saved) Widgets.item(m, "Remove from library", () -> Store.get().unsave(s));
            else Widgets.item(m, "Save to library", () -> {
                Store.get().put(s, true);
                v.toast("Saved " + s.title);
            });
            if (Online.offline(s.videoId()) != null) {
                JMenuItem done = new JMenuItem("Downloaded for offline");
                done.setEnabled(false);
                m.add(done);
            } else if (Online.downloading(s.videoId())) {
                JMenuItem busy = new JMenuItem("Downloading…");
                busy.setEnabled(false);
                m.add(busy);
            } else {
                Widgets.item(m, "Download for offline", () -> Online.download(Collections.singletonList(s)));
            }
        }
        if (from != null) {
            m.addSeparator();
            Widgets.item(m, "Remove from playlist", () -> {
                Store st = Store.get();
                synchronized (st) {
                    if (indexInPlaylist < from.ids.size() && from.ids.get(indexInPlaylist).equals(s.id)) from.ids.remove(indexInPlaylist);
                    else from.ids.remove(s.id);
                    from.modified = System.currentTimeMillis();
                }
                st.changed();
            });
        }
        m.addSeparator();
        if (!s.album.isEmpty()) Widgets.item(m, "Go to album", () -> openAlbum(v, s.albumKey()));
        Widgets.item(m, "Go to artist", () -> openArtist(v, s.artistOrUnknown()));
        if (!s.isYt()) Widgets.item(m, "Show file location", () -> v.message("File", s.id));
        return m;
    }

    static JMenu playlistSubmenu(final MainView v, final Supplier<List<Song>> songs) {
        JMenu sub = new JMenu("Add to playlist");
        sub.setOpaque(true);
        sub.getPopupMenu().setBorder(javax.swing.UIManager.getBorder("PopupMenu.border"));
        JMenuItem create = new JMenuItem("Create playlist…");
        create.addActionListener(e -> Actions.createPlaylist(v, songs.get()));
        sub.add(create);
        Store st = Store.get();
        List<Store.Playlist> pls;
        synchronized (st) {
            pls = new ArrayList<Store.Playlist>(st.playlists);
        }
        pls.sort((a, b) -> TEXT.compare(a.name, b.name));
        if (!pls.isEmpty()) sub.addSeparator();
        for (final Store.Playlist p : pls) {
            JMenuItem i = new JMenuItem(p.name);
            i.addActionListener(e -> {
                List<Song> l = songs.get();
                st.addToPlaylist(p, l);
                if (v != null) v.toast(l.size() == 1 ? "Added to " + p.name : "Added " + l.size() + " songs to " + p.name);
            });
            sub.add(i);
        }
        return sub;
    }

    // ------------------------------------------------------------ pages

    static void openAlbum(MainView v, final String key) {
        List<Song> songs = albumSongs(key);
        if (songs.isEmpty()) {
            v.toast("That album isn't in your library");
            return;
        }
        Song first = songs.get(0);
        v.push(new SongsPage(v, first.albumOrUnknown(), () -> albumSongs(key), null, first));
    }

    static void openArtist(MainView v, final String name) {
        if (artistSongs(name).isEmpty()) {
            v.toast("No songs by " + name + " in your library");
            return;
        }
        v.push(new SongsPage(v, name, () -> artistSongs(name), null));
    }

    /** A list of songs (playlist, album, artist, folder), with Play/Shuffle and, for albums, a cover header. */
    static final class SongsPage extends MainView.Page {
        private final MainView v;
        private final String title;
        private final Supplier<List<Song>> songs;
        private final Store.Playlist playlist;
        private final Song albumOf;
        private final SoriList list = new SoriList();
        private final Header header;
        private final JScrollPane scroll;

        SongsPage(MainView v, String title, Supplier<List<Song>> songs, Store.Playlist playlist) {
            this(v, title, songs, playlist, null);
        }

        SongsPage(MainView v, String title, Supplier<List<Song>> songs, Store.Playlist playlist, Song albumOf) {
            this.v = v;
            this.title = title;
            this.songs = songs;
            this.playlist = playlist;
            this.albumOf = albumOf;
            header = new Header();
            scroll = Widgets.scroll(new MainView.Column(header, list), Theme.BG);
            refresh();
        }

        String title() {
            return playlist != null ? playlist.name : title;
        }

        JComponent component() {
            return scroll;
        }

        void refresh() {
            List<Song> l = songs.get();
            header.songs = l;
            header.repaint();
            list.setItems(songItems(v, l, playlist, true), "No tracks");
        }

        void menu(JPopupMenu m) {
            Widgets.item(m, "Download all for offline", () -> Online.download(songs.get()));
            if (playlist != null) {
                Widgets.item(m, "Rename playlist…", () -> Actions.renamePlaylist(v, playlist));
                Widgets.item(m, "Delete playlist", () -> {
                    if (Actions.deletePlaylist(v, playlist)) v.back();
                });
            }
        }

        /** Album: cover, title, artist • year, count; other pages: just count and the buttons. */
        private final class Header extends JPanel {
            List<Song> songs = new ArrayList<Song>();
            private final int art = albumOf != null ? Theme.dp(150) : 0;

            Header() {
                super(new FlowLayout(FlowLayout.LEFT, Theme.dp(8), 0));
                setBackground(Theme.BG);
                JPanel buttons = this;
                buttons.add(Widgets.textButton("Play", e -> play(false)));
                buttons.add(Widgets.textButton("Shuffle", e -> play(true)));
                if (albumOf != null || playlist != null) {
                    buttons.add(Widgets.textButton("Download", e -> {
                        Online.download(songs);
                        v.toast("Downloading " + songs.size() + " songs for offline");
                    }));
                }
            }

            private void play(boolean shuffle) {
                if (!songs.isEmpty()) Player.get().play(songs, 0, shuffle);
            }

            public void doLayout() {
                // Buttons sit under the text block, to the right of the cover.
                int x = albumOf != null ? art + Theme.dp(32) : Theme.dp(14);
                int y = albumOf != null ? Theme.dp(16) + art - Theme.dp(34) : Theme.dp(44);
                for (Component c : getComponents()) {
                    Dimension d = c.getPreferredSize();
                    c.setBounds(x, y, d.width, d.height);
                    x += d.width + Theme.dp(8);
                }
            }

            public Dimension getPreferredSize() {
                return new Dimension(Theme.dp(300), albumOf != null ? art + Theme.dp(32) : Theme.dp(92));
            }

            protected void paintComponent(Graphics g0) {
                super.paintComponent(g0);
                Graphics2D g = (Graphics2D) g0.create();
                Theme.smooth(g);
                long ms = 0;
                for (Song s : songs) ms += s.durationMs;
                String count = songs.size() + (songs.size() == 1 ? " song" : " songs") + "  •  " + Theme.time(ms);
                if (albumOf != null) {
                    int x = Theme.dp(16), y = Theme.dp(16);
                    Art.paint(g, songs.isEmpty() ? albumOf : songs.get(0), x, y, art, this::repaint);
                    int tx = x + art + Theme.dp(16);
                    g.setFont(Theme.bold(20f));
                    FontMetrics fm = g.getFontMetrics();
                    g.setColor(Theme.TEXT);
                    g.drawString(Widgets.ellipsize(albumOf.albumOrUnknown(), fm, getWidth() - tx - Theme.dp(16)), tx, y + fm.getAscent());
                    g.setFont(Theme.font(14f));
                    FontMetrics sm = g.getFontMetrics();
                    g.setColor(Theme.ACCENT_TEXT);
                    String by = albumOf.albumArtistOrArtist() + (albumOf.year > 0 ? "  •  " + albumOf.year : "");
                    int ly = y + fm.getAscent() + Theme.dp(8) + sm.getAscent();
                    g.drawString(Widgets.ellipsize(by, sm, getWidth() - tx - Theme.dp(16)), tx, ly);
                    g.setColor(Theme.TEXT_DIM);
                    g.drawString(count, tx, ly + Theme.dp(6) + sm.getAscent());
                } else {
                    g.setFont(Theme.font(14f));
                    FontMetrics fm = g.getFontMetrics();
                    g.setColor(Theme.TEXT_DIM);
                    g.drawString(count, Theme.dp(14), Theme.dp(14) + fm.getAscent());
                }
                g.setColor(new Color(0x4b4f57));
                g.fillRect(0, getHeight() - 1, getWidth(), 1);
                g.dispose();
            }
        }
    }
}
