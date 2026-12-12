package com.sori.desktop;

import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.KeyboardFocusManager;
import java.awt.Toolkit;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.List;

import javax.imageio.ImageIO;
import javax.swing.JFrame;
import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import javax.swing.text.JTextComponent;

public final class Main {
    private Main() {
    }

    public static void main(String[] args) throws Exception {
        System.setProperty("awt.useSystemAAFontSettings", "lcd");
        System.setProperty("swing.aatext", "true");
        if (args.length == 3 && args[0].equals("--write-icon")) {
            writeIcon(new File(args[1]), Integer.parseInt(args[2]));
            return;
        }
        if (args.length >= 2 && args[0].equals("--shots")) {
            Shots.run(new File(args[1]), args.length > 2 ? args[2] : "all");
            return;
        }
        Online.applyWarp();
        try {
            Player.get().start();
        } catch (Exception e) {
            JOptionPane.showMessageDialog(null, "Sori needs mpv to play music, and couldn't start it:\n" + e.getMessage(),
                    "Sori", JOptionPane.ERROR_MESSAGE);
            System.exit(1);
        }
        Player.get().restore();
        SwingUtilities.invokeLater(Main::open);
        Scanner.scanAsync();
    }

    private static void open() {
        Widgets.installDefaults();
        final JFrame f = new JFrame("Sori");
        try {
            // So the desktop's dock/taskbar matches the window to sori.desktop.
            java.lang.reflect.Field awtAppClassName = Toolkit.getDefaultToolkit().getClass().getDeclaredField("awtAppClassName");
            awtAppClassName.setAccessible(true);
            awtAppClassName.set(null, "sori");
        } catch (Throwable ignored) {
        }
        f.setIconImages(appIcons());
        final MainView view = new MainView();
        f.setContentPane(view);
        f.setMinimumSize(new Dimension(Theme.dp(420), Theme.dp(520)));
        f.setSize(Theme.dp(1100), Theme.dp(760));
        f.setLocationByPlatform(true);
        f.setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
        f.addWindowListener(new WindowAdapter() {
            public void windowClosed(WindowEvent e) {
                System.exit(0);
            }
        });
        KeyboardFocusManager.getCurrentKeyboardFocusManager().addKeyEventDispatcher(e -> keys(view, e));
        f.setVisible(true);
        final String snap = System.getenv("SORI_SNAPSHOT"); // debugging: save a picture of the window
        if (snap != null) {
            javax.swing.Timer t = new javax.swing.Timer(4000, e -> {
                BufferedImage img = new BufferedImage(view.getWidth(), view.getHeight(), BufferedImage.TYPE_INT_RGB);
                Graphics2D g = img.createGraphics();
                view.paint(g);
                g.dispose();
                try {
                    ImageIO.write(img, "png", new File(snap));
                    System.err.println("sori: window " + f.getWidth() + "x" + f.getHeight() + ", scale " + Theme.SCALE + ", saved " + snap);
                } catch (Exception ex) {
                    System.err.println("sori: snapshot failed: " + ex);
                }
            });
            t.setRepeats(false);
            t.start();
        }
    }

    /** Global shortcuts; plain keys are left alone while typing in a text field. */
    private static boolean keys(MainView v, KeyEvent e) {
        if (e.getID() != KeyEvent.KEY_PRESSED) return false;
        boolean ctrl = e.isControlDown();
        boolean typing = e.getComponent() instanceof JTextComponent;
        Player p = Player.get();
        int k = e.getKeyCode();
        if (ctrl) {
            switch (k) {
                case KeyEvent.VK_F:
                    v.openSearch();
                    return true;
                case KeyEvent.VK_P:
                    if (p.current() != null || v.playerShown()) v.showPlayer(!v.playerShown());
                    return true;
                case KeyEvent.VK_Q:
                    System.exit(0);
                    return true;
                case KeyEvent.VK_RIGHT:
                    if (typing) return false;
                    p.next();
                    return true;
                case KeyEvent.VK_LEFT:
                    if (typing) return false;
                    p.previous();
                    return true;
                default:
                    return false;
            }
        }
        if (k == KeyEvent.VK_ESCAPE) {
            v.back();
            return true;
        }
        if (typing) return false;
        int vol;
        synchronized (Store.get()) {
            vol = Store.get().volume;
        }
        switch (k) {
            case KeyEvent.VK_SPACE:
                p.playPause();
                return true;
            case KeyEvent.VK_RIGHT:
                p.seek(Math.min(p.duration(), p.position() + 5000));
                return true;
            case KeyEvent.VK_LEFT:
                p.seek(Math.max(0, p.position() - 5000));
                return true;
            case KeyEvent.VK_UP:
                p.setVolume(vol + 5);
                return true;
            case KeyEvent.VK_DOWN:
                p.setVolume(vol - 5);
                return true;
            default:
                return false;
        }
    }

    /** The launcher icon, drawn: the phone app's blue tile with a white note. */
    static List<BufferedImage> appIcons() {
        List<BufferedImage> out = new ArrayList<BufferedImage>();
        for (int s : new int[] {16, 32, 48, 64, 128, 256}) out.add(icon(s));
        return out;
    }

    static BufferedImage icon(int s) {
        BufferedImage img = new BufferedImage(s, s, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        Theme.smooth(g);
        g.setPaint(new java.awt.GradientPaint(0, 0, new java.awt.Color(0x00a9ff), 0, s, new java.awt.Color(0x0360a4)));
        g.fill(new java.awt.geom.RoundRectangle2D.Double(s * 0.04, s * 0.04, s * 0.92, s * 0.92, s * 0.24, s * 0.24));
        Icons.NOTE.paint(g, (int) (s * 0.18), (int) (s * 0.18), (int) (s * 0.64), java.awt.Color.WHITE);
        g.dispose();
        return img;
    }

    static void writeIcon(File f, int s) throws Exception {
        ImageIO.write(icon(s), "png", f);
    }
}
