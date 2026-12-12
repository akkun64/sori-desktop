package com.sori.desktop;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.geom.AffineTransform;
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.GeneralPath;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;

import javax.swing.Icon;

/** The app's glyphs, drawn as vectors on a 24x24 grid so they stay sharp at any scale. */
enum Icons {
    SEARCH, MORE, BACK, SHUFFLE, PREV, NEXT, PLAY, PAUSE, REPEAT, REPEAT_ONE, STAR, STAR_ON, QUEUE, ADD_PLAYLIST,
    VOLUME, PLUS, DOWNLOAD, DOWN, NOTE, CHECK, LYRICS, CLOSE;

    Icon icon(final int size, final Color color) {
        return new Icon() {
            public void paintIcon(Component c, Graphics g, int x, int y) {
                paint((Graphics2D) g, x, y, size, color);
            }

            public int getIconWidth() {
                return size;
            }

            public int getIconHeight() {
                return size;
            }
        };
    }

    void paint(Graphics2D g0, int x, int y, int size, Color color) {
        Graphics2D g = (Graphics2D) g0.create();
        Theme.smooth(g);
        g.translate(x, y);
        g.scale(size / 24.0, size / 24.0);
        g.setColor(color);
        BasicStroke line = new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
        g.setStroke(line);
        switch (this) {
            case SEARCH:
                g.setStroke(new BasicStroke(2.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g.draw(new Ellipse2D.Double(3.5, 3.5, 11, 11));
                g.draw(new Line2D.Double(13, 13, 20.5, 20.5));
                break;
            case MORE:
                for (int i = 0; i < 3; i++) g.fill(new Ellipse2D.Double(10.2, 3.6 + i * 6.6, 3.6, 3.6));
                break;
            case BACK:
                g.draw(new Line2D.Double(4, 12, 20, 12));
                g.draw(new Line2D.Double(4, 12, 11, 5));
                g.draw(new Line2D.Double(4, 12, 11, 19));
                break;
            case CLOSE:
                g.draw(new Line2D.Double(5, 5, 19, 19));
                g.draw(new Line2D.Double(19, 5, 5, 19));
                break;
            case DOWN:
                g.draw(new Line2D.Double(5, 9, 12, 16));
                g.draw(new Line2D.Double(12, 16, 19, 9));
                break;
            case SHUFFLE: {
                g.setStroke(new BasicStroke(1.8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                Path2D a = new Path2D.Double();
                a.moveTo(2.5, 7);
                a.lineTo(7, 7);
                a.curveTo(11, 7, 12, 17, 17, 17);
                a.lineTo(20, 17);
                g.draw(a);
                Path2D b = new Path2D.Double();
                b.moveTo(2.5, 17);
                b.lineTo(7, 17);
                b.curveTo(11, 17, 12, 7, 17, 7);
                b.lineTo(20, 7);
                g.draw(b);
                arrowHead(g, 20.5, 7);
                arrowHead(g, 20.5, 17);
                break;
            }
            case PREV:
                g.fill(new Rectangle2D.Double(5, 6, 2.2, 12));
                g.fill(triangle(19, 6, 19, 18, 8.5, 12));
                break;
            case NEXT:
                g.fill(new Rectangle2D.Double(16.8, 6, 2.2, 12));
                g.fill(triangle(5, 6, 5, 18, 15.5, 12));
                break;
            case PLAY:
                g.fill(triangle(8, 5, 8, 19, 19, 12));
                break;
            case PAUSE:
                g.fill(new RoundRectangle2D.Double(6.5, 5, 3.6, 14, 1, 1));
                g.fill(new RoundRectangle2D.Double(13.9, 5, 3.6, 14, 1, 1));
                break;
            case REPEAT:
            case REPEAT_ONE: {
                // The phone's "A→" style: a letter for one/all with an arrow underneath.
                g.setStroke(new BasicStroke(1.8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                Path2D p = new Path2D.Double();
                p.moveTo(4, 9);
                p.lineTo(4, 7);
                p.curveTo(4, 5, 5, 4, 7, 4);
                p.lineTo(18, 4);
                g.draw(p);
                arrowHead(g, 18.5, 4);
                Path2D q = new Path2D.Double();
                q.moveTo(20, 15);
                q.lineTo(20, 17);
                q.curveTo(20, 19, 19, 20, 17, 20);
                q.lineTo(6, 20);
                g.draw(q);
                AffineTransform t = g.getTransform();
                g.rotate(Math.PI, 5.5, 20);
                arrowHead(g, 5.5, 20);
                g.setTransform(t);
                if (this == REPEAT_ONE) {
                    g.setFont(new java.awt.Font(Theme.FAMILY, java.awt.Font.BOLD, 9));
                    g.drawString("1", 9.6f, 15.5f);
                }
                break;
            }
            case STAR:
            case STAR_ON: {
                Path2D s = star();
                if (this == STAR_ON) g.fill(s);
                else {
                    g.setStroke(new BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    g.draw(s);
                }
                break;
            }
            case QUEUE:
                g.draw(new Line2D.Double(3, 6, 15, 6));
                g.draw(new Line2D.Double(3, 11, 15, 11));
                g.draw(new Line2D.Double(3, 16, 10, 16));
                g.fill(new Ellipse2D.Double(13, 15, 5, 4.4));
                g.draw(new Line2D.Double(17.6, 17, 17.6, 8.5));
                g.draw(new Line2D.Double(17.6, 8.5, 21, 9.6));
                break;
            case ADD_PLAYLIST:
                g.draw(new Line2D.Double(3, 6, 19, 6));
                g.draw(new Line2D.Double(3, 11, 19, 11));
                g.draw(new Line2D.Double(11, 16, 20, 16));
                g.draw(new Line2D.Double(5.5, 13.5, 5.5, 20.5));
                g.draw(new Line2D.Double(2, 17, 9, 17));
                break;
            case PLUS:
                g.draw(new Line2D.Double(12, 4, 12, 20));
                g.draw(new Line2D.Double(4, 12, 20, 12));
                break;
            case CHECK:
                g.draw(new Line2D.Double(4.5, 12.5, 9.5, 17.5));
                g.draw(new Line2D.Double(9.5, 17.5, 19.5, 6.5));
                break;
            case DOWNLOAD:
                g.draw(new Line2D.Double(12, 3.5, 12, 15));
                g.draw(new Line2D.Double(6.5, 10, 12, 15.5));
                g.draw(new Line2D.Double(17.5, 10, 12, 15.5));
                g.draw(new Line2D.Double(4.5, 20, 19.5, 20));
                break;
            case VOLUME: {
                GeneralPath sp = new GeneralPath();
                sp.moveTo(3, 9);
                sp.lineTo(7, 9);
                sp.lineTo(12, 4.5);
                sp.lineTo(12, 19.5);
                sp.lineTo(7, 15);
                sp.lineTo(3, 15);
                sp.closePath();
                g.fill(sp);
                g.draw(new Arc2D.Double(9, 8, 7, 8, -55, 110, Arc2D.OPEN));
                g.draw(new Arc2D.Double(8, 4.5, 12, 15, -55, 110, Arc2D.OPEN));
                break;
            }
            case LYRICS:
                g.draw(new Line2D.Double(4, 6, 20, 6));
                g.draw(new Line2D.Double(4, 10.5, 20, 10.5));
                g.draw(new Line2D.Double(4, 15, 14, 15));
                g.draw(new Line2D.Double(4, 19.5, 11, 19.5));
                break;
            case NOTE:
                g.fill(new Ellipse2D.Double(4, 14.5, 7.5, 6));
                g.setStroke(new BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g.draw(new Line2D.Double(10.6, 17, 10.6, 3.5));
                Path2D flag = new Path2D.Double();
                flag.moveTo(10.6, 3.5);
                flag.curveTo(11.5, 6.5, 17.5, 7, 16.5, 12.5);
                g.draw(flag);
                break;
        }
        g.dispose();
    }

    private static Path2D triangle(double x1, double y1, double x2, double y2, double x3, double y3) {
        Path2D p = new Path2D.Double();
        p.moveTo(x1, y1);
        p.lineTo(x2, y2);
        p.lineTo(x3, y3);
        p.closePath();
        return p;
    }

    private static void arrowHead(Graphics2D g, double x, double y) {
        g.fill(triangle(x - 3.4, y - 3.2, x - 3.4, y + 3.2, x + 0.6, y));
    }

    private static Path2D star() {
        Path2D p = new Path2D.Double();
        for (int i = 0; i < 10; i++) {
            double r = i % 2 == 0 ? 9.5 : 4.1;
            double a = -Math.PI / 2 + i * Math.PI / 5;
            double px = 12 + r * Math.cos(a), py = 12.8 + r * Math.sin(a);
            if (i == 0) p.moveTo(px, py);
            else p.lineTo(px, py);
        }
        p.closePath();
        return p;
    }
}
