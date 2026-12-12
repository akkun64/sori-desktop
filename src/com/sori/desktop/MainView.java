package com.sori.desktop;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.JCheckBoxMenuItem;
import javax.swing.JComponent;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.Scrollable;
import javax.swing.SwingUtilities;
import javax.swing.Timer;

/** The app's main screen: action bar, tabs, pages (album, artist, playlist, search), mini player. */
final class MainView extends JPanel {
    static final String[] TABS = {"Playlists", "Tracks", "Albums", "Artists", "Folders"};

    /** A screen pushed over the tabs, with a back arrow (album, artist, playlist, search...). */
    abstract static class Page {
        abstract String title();

        abstract JComponent component();

        void refresh() {
        }

        /** Items for the action bar's ⋮ menu while this page is open. */
        void menu(JPopupMenu m) {
        }

        boolean showsSearch() {
            return true;
        }

        void shown() {
        }
    }

    private final List<Page> pages = new ArrayList<Page>();
    private final CardLayout rootCards = new CardLayout();
    private final JPanel main = new JPanel(new BorderLayout());
    private final ActionBar bar = new ActionBar();
    private final TabBar tabBar = new TabBar();
    private final CardLayout bodyCards = new CardLayout();
    private final JPanel body = new JPanel(bodyCards);
    private final CardLayout tabCards = new CardLayout();
    private final JPanel tabs = new JPanel(tabCards);
    private final SoriList[] tabLists = new SoriList[TABS.length];
    private final JScrollPane[] tabScrolls = new JScrollPane[TABS.length];
    private final StatusStrip status = new StatusStrip();
    final MiniPlayer mini;
    final FullPlayer full;
    private int tab = 1;
    private boolean playerShown;

    MainView() {
        super();
        setLayout(rootCards);
        setBackground(Theme.BG);
        for (int i = 0; i < TABS.length; i++) {
            tabLists[i] = new SoriList();
            tabScrolls[i] = Widgets.scroll(tabLists[i], Theme.BG);
            tabs.add(tabScrolls[i], TABS[i]);
        }
        body.add(tabs, "tabs");
        body.setBackground(Theme.BG);
        JPanel north = new JPanel(new BorderLayout());
        north.add(bar, BorderLayout.NORTH);
        north.add(tabBar, BorderLayout.SOUTH);
        JPanel south = new JPanel(new BorderLayout());
        south.add(status, BorderLayout.NORTH);
        mini = new MiniPlayer(this);
        south.add(mini, BorderLayout.SOUTH);
        main.add(north, BorderLayout.NORTH);
        main.add(body, BorderLayout.CENTER);
        main.add(south, BorderLayout.SOUTH);
        full = new FullPlayer(this);
        add(main, "main");
        add(full, "player");
        selectTab(1);
        Store.get().addListener(this::refresh);
        Player.get().addListener(() -> {
            mini.update();
            full.update();
            repaintLists();
            String err = Player.get().error();
            if (err != null) status.show(err, 6000);
        });
        Online.addDownloadListener(() -> {
            String s = Online.downloadStatus();
            if (s != null) status.show(s, 0);
            else status.hideIf("Downloading");
            repaintLists();
        });
        refresh();
        // Keep the little "now playing" bars moving.
        new Timer(180, e -> {
            if (Player.get().playing() && !playerShown) repaintLists();
        }).start();
    }

    // ------------------------------------------------------------ navigation

    void selectTab(int i) {
        tab = i;
        tabCards.show(tabs, TABS[i]);
        tabBar.repaint();
    }

    void push(Page p) {
        pages.add(p);
        body.add(p.component(), "page" + pages.size());
        bodyCards.show(body, "page" + pages.size());
        updateChrome();
        p.shown();
    }

    void back() {
        if (playerShown) {
            showPlayer(false);
            return;
        }
        if (pages.isEmpty()) return;
        Page p = pages.remove(pages.size() - 1);
        body.remove(p.component());
        bodyCards.show(body, pages.isEmpty() ? "tabs" : "page" + pages.size());
        updateChrome();
        if (!pages.isEmpty()) top().refresh();
    }

    void home() {
        while (!pages.isEmpty()) back();
    }

    Page top() {
        return pages.isEmpty() ? null : pages.get(pages.size() - 1);
    }

    private void updateChrome() {
        tabBar.setVisible(pages.isEmpty());
        bar.update();
        revalidate();
        repaint();
    }

    void showPlayer(boolean show) {
        playerShown = show;
        rootCards.show(this, show ? "player" : "main");
        if (show) full.shown();
        else full.hidden();
    }

    boolean playerShown() {
        return playerShown;
    }

    void openSearch() {
        Page t = top();
        if (t instanceof SearchPage) {
            ((SearchPage) t).focus();
            return;
        }
        if (playerShown) showPlayer(false);
        push(new SearchPage(this));
    }

    void toast(String text) {
        status.show(text, 5000);
    }

    void progress(String text) {
        status.show(text, 0);
    }

    // ------------------------------------------------------------ content

    void refresh() {
        tabLists[0].setItems(Library.playlistsTab(this), "No playlists");
        tabLists[1].setItems(Library.tracksTab(this), "No tracks");
        tabLists[2].setItems(Library.albumsTab(this), "No albums");
        tabLists[3].setItems(Library.artistsTab(this), "No artists");
        tabLists[4].setItems(Library.foldersTab(this), "No folders");
        Page p = top();
        if (p != null) p.refresh();
        full.update();
        bar.update();
    }

    private void repaintLists() {
        Component c = pages.isEmpty() ? tabLists[tab] : top().component();
        c.repaint();
    }

    // ------------------------------------------------------------ menus

    void showMainMenu(Component at, int x, int y) {
        JPopupMenu m = new JPopupMenu();
        Page p = top();
        if (p != null) {
            int before = m.getComponentCount();
            p.menu(m);
            if (m.getComponentCount() > before) m.addSeparator();
        }
        Widgets.item(m, "Search YouTube Music", this::openSearch);
        Widgets.item(m, "Import YouTube playlist link…", () -> Actions.importLink(this, null));
        if (Online.yt().signedIn()) {
            Widgets.item(m, "Import my YouTube library", () -> Actions.importLibrary(this));
            Widgets.item(m, "Sign out of YouTube", () -> Actions.signOut(this));
        } else {
            Widgets.item(m, "Sign in to YouTube…", () -> Actions.signIn(this));
        }
        m.addSeparator();
        Widgets.item(m, "Download all saved songs", () -> Actions.downloadAll(this));
        long bytes = Online.offlineBytes();
        if (bytes > 0) Widgets.item(m, "Delete downloads (" + (bytes >> 20) + " MB)", () -> Actions.deleteDownloads(this));
        m.addSeparator();
        JCheckBoxMenuItem warp = new JCheckBoxMenuItem("Use Cloudflare WARP for streaming");
        synchronized (Store.get()) {
            warp.setSelected(Store.get().warp);
        }
        warp.addActionListener(e -> Actions.setWarp(this, warp.isSelected()));
        m.add(warp);
        Widgets.item(m, "Music folders…", () -> Actions.musicFolders(this));
        Widgets.item(m, "Rescan music folders", () -> {
            Scanner.scanAsync();
            toast("Scanning your music folders…");
        });
        m.addSeparator();
        Widgets.item(m, "Keyboard shortcuts", () -> message("Keyboard shortcuts",
                "Space\tPlay / pause\nCtrl+→ / Ctrl+←\tNext / previous\n→ / ←\tSeek 5 seconds\n↑ / ↓\tVolume\n"
                        + "Ctrl+F\tSearch YouTube Music\nCtrl+P\tShow / hide the player\nEsc\tBack\nCtrl+Q\tQuit"));
        Widgets.item(m, "About Sori", () -> message("About Sori",
                "Sori for desktop\nThe Sori music player, for Linux.\n\nLocal music from your music folders, YouTube Music streaming,\n"
                        + "synced lyrics from LRCLIB and offline downloads.\nAudio is played by mpv."));
        m.show(at, x, y);
    }

    // ------------------------------------------------------------ dialogs

    String ask(String title, String prompt, String initial) {
        Object r = JOptionPane.showInputDialog(SwingUtilities.getWindowAncestor(this), prompt, title, JOptionPane.PLAIN_MESSAGE, null, null, initial);
        return r == null ? null : r.toString().trim();
    }

    boolean confirm(String title, String text) {
        return JOptionPane.showConfirmDialog(SwingUtilities.getWindowAncestor(this), text, title, JOptionPane.OK_CANCEL_OPTION,
                JOptionPane.PLAIN_MESSAGE) == JOptionPane.OK_OPTION;
    }

    void message(String title, String text) {
        JTextArea a = new JTextArea(text);
        a.setEditable(false);
        a.setOpaque(false);
        a.setTabSize(18);
        a.setFont(Theme.font(13.5f));
        a.setForeground(Theme.TEXT);
        JOptionPane.showMessageDialog(SwingUtilities.getWindowAncestor(this), a, title, JOptionPane.PLAIN_MESSAGE);
    }

    // ------------------------------------------------------------ action bar

    private final class ActionBar extends JPanel {
        private final Widgets.IconButton backBtn = new Widgets.IconButton(Icons.BACK, Theme.dp(48), Theme.dp(22), Widgets.Look.PLAIN, MainView.this::back);
        private final Widgets.IconButton searchBtn = new Widgets.IconButton(Icons.SEARCH, Theme.dp(46), Theme.dp(24), Widgets.Look.PLAIN, MainView.this::openSearch);
        private Widgets.IconButton moreBtn;
        private final JComponent titleView = new JComponent() {
            protected void paintComponent(Graphics g0) {
                Graphics2D g = (Graphics2D) g0.create();
                Theme.smooth(g);
                g.setFont(Theme.font(19f));
                FontMetrics fm = g.getFontMetrics();
                g.setColor(Theme.TEXT);
                Page p = top();
                String t = p == null ? "Sori" : p.title();
                int x = p == null ? Theme.dp(14) : 0;
                g.drawString(Widgets.ellipsize(t, fm, getWidth() - x), x, (getHeight() + fm.getAscent() - fm.getDescent()) / 2);
                g.dispose();
            }
        };

        ActionBar() {
            super(new BorderLayout());
            setBackground(Theme.BAR);
            setPreferredSize(new Dimension(Theme.dp(400), Theme.dp(52)));
            moreBtn = new Widgets.IconButton(Icons.MORE, Theme.dp(42), Theme.dp(24), Widgets.Look.PLAIN, null).image("music_play_menu_more");
            searchBtn.image("tw_actionbar_btn_search_normal");
            moreBtn.addMouseListener(new MouseAdapter() {
                public void mouseReleased(MouseEvent e) {
                    showMainMenu(moreBtn, 0, moreBtn.getHeight());
                }
            });
            JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, (Theme.dp(52) - Theme.dp(46)) / 2));
            right.setOpaque(false);
            right.add(searchBtn);
            right.add(moreBtn);
            JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, Theme.dp(2), (Theme.dp(52) - Theme.dp(48)) / 2));
            left.setOpaque(false);
            left.add(backBtn);
            add(left, BorderLayout.WEST);
            add(titleView, BorderLayout.CENTER);
            add(right, BorderLayout.EAST);
            update();
        }

        void update() {
            Page p = top();
            backBtn.getParent().setVisible(p != null);
            searchBtn.setVisible(p == null || p.showsSearch());
            titleView.repaint();
        }
    }

    // ------------------------------------------------------------ tabs

    private final class TabBar extends JComponent {
        TabBar() {
            setPreferredSize(new Dimension(Theme.dp(400), Theme.dp(50)));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addMouseListener(new MouseAdapter() {
                public void mousePressed(MouseEvent e) {
                    int i = e.getX() / tabWidth();
                    if (i >= 0 && i < TABS.length) selectTab(i);
                }
            });
        }

        int tabWidth() {
            return Math.max(Theme.dp(110), Math.min(Theme.dp(170), getWidth() / TABS.length));
        }

        protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create();
            Theme.smooth(g);
            g.setColor(Theme.TAB);
            g.fillRect(0, 0, getWidth(), getHeight());
            Res.drawNine(g, "tw_action_bar_sub_tab_bg_holo.9", 0, 0, getWidth(), getHeight());
            int tw = tabWidth();
            g.setFont(Theme.font(16f));
            FontMetrics fm = g.getFontMetrics();
            for (int i = 0; i < TABS.length; i++) {
                Rectangle r = new Rectangle(i * tw, 0, tw, getHeight());
                if (i == tab && !Res.drawNine(g, "tw_action_bar_tab_selected_bg_holo.9", r.x, r.y, r.width, r.height)) {
                    g.setColor(Theme.TAB_SELECTED);
                    g.fillRect(r.x, r.y, r.width, r.height);
                }
                g.setColor(Color.WHITE);
                g.drawString(TABS[i], r.x + (tw - fm.stringWidth(TABS[i])) / 2, (getHeight() + fm.getAscent() - fm.getDescent()) / 2);
            }
            g.dispose();
        }
    }

    // ------------------------------------------------------------ status strip

    private static final class StatusStrip extends JComponent {
        private String text;
        private Timer hide;

        StatusStrip() {
            setPreferredSize(new Dimension(10, 0));
            setBorder(BorderFactory.createEmptyBorder());
        }

        void show(String t, int ms) {
            text = t;
            setPreferredSize(new Dimension(10, Theme.dp(30)));
            revalidate();
            repaint();
            if (hide != null) hide.stop();
            if (ms > 0) {
                hide = new Timer(ms, e -> clear());
                hide.setRepeats(false);
                hide.start();
            }
        }

        void hideIf(String prefix) {
            if (text != null && text.startsWith(prefix)) clear();
        }

        void clear() {
            text = null;
            setPreferredSize(new Dimension(10, 0));
            revalidate();
            repaint();
        }

        protected void paintComponent(Graphics g0) {
            if (text == null) return;
            Graphics2D g = (Graphics2D) g0.create();
            Theme.smooth(g);
            g.setColor(new Color(0x0f1d2e));
            g.fillRect(0, 0, getWidth(), getHeight());
            g.setFont(Theme.font(13f));
            FontMetrics fm = g.getFontMetrics();
            g.setColor(new Color(0xc9d6e3));
            g.drawString(Widgets.ellipsize(text, fm, getWidth() - Theme.dp(24)), Theme.dp(12), (getHeight() + fm.getAscent() - fm.getDescent()) / 2);
            g.dispose();
        }
    }

    /** A vertical stack (header + list) that scrolls as one and fills the viewport's width. */
    static final class Column extends JPanel implements Scrollable {
        Column(JComponent header, JComponent list) {
            super(new BorderLayout());
            setBackground(Theme.BG);
            if (header != null) add(header, BorderLayout.NORTH);
            add(list, BorderLayout.CENTER);
        }

        public Dimension getPreferredScrollableViewportSize() {
            return getPreferredSize();
        }

        public int getScrollableUnitIncrement(Rectangle r, int o, int d) {
            return Theme.dp(58);
        }

        public int getScrollableBlockIncrement(Rectangle r, int o, int d) {
            return r.height - Theme.dp(58);
        }

        public boolean getScrollableTracksViewportWidth() {
            return true;
        }

        public boolean getScrollableTracksViewportHeight() {
            return getParent() != null && getParent().getHeight() > getPreferredSize().height;
        }
    }
}
