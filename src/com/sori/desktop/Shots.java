package com.sori.desktop;

import com.sori.plus.yt.Yt;

import java.awt.Component;
import java.awt.Container;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.List;

import javax.imageio.ImageIO;
import javax.swing.RepaintManager;
import javax.swing.SwingUtilities;

/**
 * Development aid: renders the app's screens to PNG files without opening a window
 * (java -Djava.awt.headless=true ... --shots DIR). Uses real YouTube Music results.
 */
final class Shots {
    private Shots() {
    }

    private static MainView view;

    static void run(File dir, String which) throws Exception {
        dir.mkdirs();
        SwingUtilities.invokeAndWait(() -> {
            Widgets.installDefaults();
            view = new MainView();
            RepaintManager.currentManager(view).setDoubleBufferingEnabled(false);
        });
        int w = Theme.dp(1100), h = Theme.dp(760);
        // Library with some YouTube songs saved, as after a few days of use.
        if (Store.get().library().size() < 5) {
            Yt yt = Online.yt();
            for (Yt.Track t : yt.search("daft punk get lucky")) Store.get().put(Song.of(t), true);
            List<Yt.Album> al = yt.searchAlbums("random access memories");
            if (!al.isEmpty()) SearchPage.saveAlbum(yt.album(al.get(0).browseId));
        }
        Scanner.scanNow();
        Thread.sleep(300);
        on(() -> view.refresh());
        on(() -> view.selectTab(0));
        shot(dir, "1-playlists", w, h);
        on(() -> view.selectTab(1));
        shot(dir, "2-tracks", w, h);
        on(() -> view.selectTab(2));
        shot(dir, "3-albums", w, h);
        on(() -> view.selectTab(3));
        shot(dir, "4-artists", w, h);
        // Album page from the library.
        on(() -> {
            for (Song s : Store.get().library()) {
                if (s.album.equals("Random Access Memories")) {
                    Library.openAlbum(view, s.albumKey());
                    break;
                }
            }
        });
        shot(dir, "5-album-page", w, h);
        on(() -> view.home());
        // Search.
        final SearchPage[] sp = new SearchPage[1];
        on(() -> {
            view.openSearch();
            sp[0] = (SearchPage) view.top();
        });
        sp[0].searchNow("get lucky", false);
        shot(dir, "6-search-songs", w, h);
        sp[0].searchNow("discovery daft punk", true);
        shot(dir, "7-search-albums", w, h);
        on(() -> view.home());
        // Playing: queue the album, pretend we're 1:10 into Get Lucky.
        on(() -> {
            List<Song> lib = Library.albumSongs(findAlbumKey("Random Access Memories"));
            int gl = 0;
            for (int i = 0; i < lib.size(); i++) if (lib.get(i).title.startsWith("Get Lucky")) gl = i;
            Player.get().play(lib, gl);
            Player.get().testPosition(70_000, true);
            view.selectTab(1);
        });
        shot(dir, "8-tracks-playing", w, h);
        on(() -> view.showPlayer(true));
        Thread.sleep(500);
        view.full.awaitLyrics();
        on(() -> view.full.update());
        shot(dir, "9-player", w, h);
        on(() -> {
            synchronized (Store.get()) {
                Store.get().lyricsShown = false;
            }
            view.full.update();
        });
        shot(dir, "10-player-art", w, h);
        on(() -> {
            synchronized (Store.get()) {
                Store.get().lyricsShown = true;
            }
            view.full.update();
        });
        shot(dir, "11-player-narrow", Theme.dp(520), Theme.dp(900));
        System.exit(0);
    }

    private static String findAlbumKey(String album) {
        for (Song s : Store.get().library()) if (s.album.equals(album)) return s.albumKey();
        return "";
    }

    private static void on(Runnable r) throws Exception {
        SwingUtilities.invokeAndWait(r);
    }

    private static void shot(File dir, String name, int w, int h) throws Exception {
        render(w, h); // first pass starts art loading
        Thread.sleep(2500);
        BufferedImage img = render(w, h);
        ImageIO.write(img, "png", new File(dir, name + ".png"));
        System.out.println("wrote " + name);
    }

    private static BufferedImage render(final int w, final int h) throws Exception {
        final BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        on(() -> {
            view.setSize(w, h);
            layout(view);
            layout(view); // scroll panes settle on the second pass
            Graphics2D g = img.createGraphics();
            view.paint(g);
            g.dispose();
        });
        return img;
    }

    private static void layout(Component c) {
        if (c instanceof Container) {
            ((Container) c).doLayout();
            for (Component k : ((Container) c).getComponents()) layout(k);
        }
    }
}
