package com.sori.desktop;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

import javax.swing.JFileChooser;
import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;

/** Menu actions that need a dialog or a background job. */
final class Actions {
    private Actions() {
    }

    interface Job<T> {
        T run(Online.Progress p) throws Exception;
    }

    interface Done<T> {
        void done(T result);
    }

    /** Runs job off the Swing thread, showing progress in the status strip. */
    static <T> void background(final MainView v, final String failure, final Job<T> job, final Done<T> done) {
        Thread t = new Thread(() -> {
            try {
                final T r = job.run(text -> SwingUtilities.invokeLater(() -> v.progress(text)));
                SwingUtilities.invokeLater(() -> done.done(r));
            } catch (Exception e) {
                SwingUtilities.invokeLater(() -> v.toast(failure + ": " + e.getMessage()));
            }
        }, "job");
        t.setDaemon(true);
        t.start();
    }

    // ------------------------------------------------------------ playlists

    static void createPlaylist(MainView v, List<Song> add) {
        String name = v.ask("Create playlist", "Playlist name:", Store.get().uniqueName("My playlist"));
        if (name == null || name.isEmpty()) return;
        Store.Playlist p = Store.get().createPlaylist(name);
        if (add != null && !add.isEmpty()) {
            Store.get().addToPlaylist(p, add);
            v.toast(add.size() == 1 ? "Added to " + p.name : "Added " + add.size() + " songs to " + p.name);
        } else {
            v.toast("Created " + p.name + ". Right-click songs to add them.");
        }
    }

    static void renamePlaylist(MainView v, Store.Playlist p) {
        String name = v.ask("Rename playlist", "New name:", p.name);
        if (name == null || name.isEmpty() || name.equals(p.name)) return;
        Store st = Store.get();
        synchronized (st) {
            p.name = name.equalsIgnoreCase(p.name) ? name : st.uniqueName(name);
        }
        st.changed();
    }

    static boolean deletePlaylist(MainView v, Store.Playlist p) {
        if (!v.confirm("Delete playlist", "Delete the playlist \"" + p.name + "\"? Its songs stay in your library.")) return false;
        Store.get().deletePlaylist(p);
        return true;
    }

    // ------------------------------------------------------------ YouTube

    static boolean isPlaylistLink(String s) {
        return s != null && (s.contains("list=") || s.matches("(PL|OLAK5uy_|RD|VL)[\\w-]{10,}"));
    }

    static void importLink(final MainView v, String link) {
        if (link == null) link = v.ask("Import playlist", "YouTube or YouTube Music playlist link:", "");
        if (link == null || link.isEmpty()) return;
        final String l = link;
        background(v, "Import failed", p -> Online.importPlaylist(l, p), n -> {
            v.toast("Imported " + n + " songs into a playlist");
            v.home();
            v.selectTab(0);
        });
    }

    static void importLibrary(final MainView v) {
        background(v, "Import failed", p -> {
            p.update("Reading your YouTube library…");
            List<String[]> lists = Online.yt().libraryPlaylists();
            int songs = 0, n = 0;
            for (String[] pl : lists) {
                n++;
                final int k = n;
                songs += Online.importPlaylist(pl[0], t -> p.update("Playlist " + k + " of " + lists.size() + ": " + t));
            }
            return new int[] {lists.size(), songs};
        }, r -> v.toast("Imported " + r[0] + " playlists, " + r[1] + " songs"));
    }

    static void signIn(MainView v) {
        String c = v.ask("Sign in to YouTube",
                "<html>To import your own playlists, paste the <b>Cookie</b> header of a signed-in<br>"
                        + "music.youtube.com request (browser developer tools → Network → any request).<br>"
                        + "It is stored only in ~/.local/share/sori/yt_cookie.</html>", "");
        if (c == null || c.isEmpty()) return;
        if (c.toLowerCase().startsWith("cookie:")) c = c.substring(7).trim();
        if (!c.contains("SAPISID=") && !c.contains("__Secure-3PAPISID=")) {
            v.toast("That cookie has no SAPISID: copy the whole Cookie header of a signed-in request");
            return;
        }
        try {
            Online.setCookie(c);
            v.toast("Signed in. Use ⋮ → Import my YouTube library.");
        } catch (Exception e) {
            v.toast("Could not save the cookie: " + e.getMessage());
        }
    }

    static void signOut(MainView v) {
        try {
            Online.setCookie(null);
            v.toast("Signed out of YouTube");
        } catch (Exception e) {
            v.toast(e.getMessage());
        }
    }

    static void downloadAll(MainView v) {
        List<Song> todo = new ArrayList<Song>();
        for (Song s : Store.get().library()) if (s.isYt() && Online.offline(s.videoId()) == null) todo.add(s);
        if (todo.isEmpty()) {
            v.toast("All saved YouTube songs are already downloaded");
            return;
        }
        Online.download(todo);
        v.toast("Downloading " + todo.size() + " songs for offline");
    }

    static void deleteDownloads(MainView v) {
        if (!v.confirm("Delete downloads", "Delete all songs downloaded for offline? They stay in your library and stream again.")) return;
        int n = Online.deleteDownloads();
        v.toast("Deleted " + n + " downloads");
    }

    static void setWarp(MainView v, boolean on) {
        Store st = Store.get();
        synchronized (st) {
            st.warp = on;
        }
        st.saveSoon();
        Online.applyWarp();
        v.toast(on ? "Streaming through Cloudflare WARP (connecting…)" : "Streaming directly");
    }

    // ------------------------------------------------------------ music folders

    static void musicFolders(MainView v) {
        Store st = Store.get();
        List<String> dirs;
        synchronized (st) {
            dirs = new ArrayList<String>(st.musicDirs);
        }
        String[] options = {"Add folder…", "Remove a folder", "Close"};
        String text = dirs.isEmpty() ? "No music folders." : "Sori shows the music in:\n  " + String.join("\n  ", dirs);
        int r = JOptionPane.showOptionDialog(SwingUtilities.getWindowAncestor(v), text, "Music folders", JOptionPane.DEFAULT_OPTION,
                JOptionPane.PLAIN_MESSAGE, null, options, options[0]);
        if (r == 0) {
            JFileChooser fc = new JFileChooser(System.getProperty("user.home"));
            fc.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
            fc.setDialogTitle("Add a music folder");
            if (fc.showOpenDialog(SwingUtilities.getWindowAncestor(v)) == JFileChooser.APPROVE_OPTION) {
                File f = fc.getSelectedFile();
                synchronized (st) {
                    if (!st.musicDirs.contains(f.getAbsolutePath())) st.musicDirs.add(f.getAbsolutePath());
                }
                st.saveSoon();
                Scanner.scanAsync();
                v.toast("Scanning " + f.getName() + "…");
            }
        } else if (r == 1 && !dirs.isEmpty()) {
            Object pick = JOptionPane.showInputDialog(SwingUtilities.getWindowAncestor(v), "Stop showing music from:", "Remove a folder",
                    JOptionPane.PLAIN_MESSAGE, null, dirs.toArray(), dirs.get(0));
            if (pick != null) {
                synchronized (st) {
                    st.musicDirs.remove(pick.toString());
                }
                st.saveSoon();
                Scanner.scanAsync();
            }
        }
    }
}
