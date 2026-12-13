package com.jordi.trikivalscreatures.regiontool.ui;

import javax.swing.Icon;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.QuadCurve2D;

/** Small icons drawn with Java2D, so they look the same everywhere (no image files). */
public final class Icons {

    private Icons() {
    }

    public static Graphics2D smooth(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        return g2;
    }

    /** Eye icon, 16 x 16 at (x, y): open (pupil) or closed (lid line with lashes). */
    public static void eye(Graphics2D g, int x, int y, boolean open, Color c) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.translate(x, y);
        g2.setColor(c);
        g2.setStroke(new BasicStroke(1.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        if (open) {
            Path2D p = new Path2D.Double();
            p.moveTo(1.5, 8);
            p.quadTo(8, 1, 14.5, 8);
            p.quadTo(8, 15, 1.5, 8);
            g2.draw(p);
            g2.fill(new Ellipse2D.Double(5.5, 5.5, 5, 5));
        } else {
            g2.draw(new QuadCurve2D.Double(1.5, 7, 8, 12.5, 14.5, 7));
            g2.drawLine(4, 9, 3, 11);
            g2.drawLine(8, 10, 8, 12);
            g2.drawLine(12, 9, 13, 11);
        }
        g2.dispose();
    }

    /** Fold arrow, 12 x 12 at (x, y): pointing down when unfolded, right when folded. */
    public static void arrow(Graphics2D g, int x, int y, boolean unfolded, Color c) {
        Path2D p = new Path2D.Double();
        if (unfolded) {
            p.moveTo(x + 2, y + 4);
            p.lineTo(x + 10, y + 4);
            p.lineTo(x + 6, y + 9);
        } else {
            p.moveTo(x + 4, y + 2);
            p.lineTo(x + 9, y + 6);
            p.lineTo(x + 4, y + 10);
        }
        p.closePath();
        g.setColor(c);
        g.fill(p);
    }

    /**
     * Colour sample like the map draws it: a region is a solid square, a subregion a hatched square with a
     * dashed edge, so the two never look alike in the lists.
     */
    public static void swatch(Graphics2D g, int x, int y, int size, int rgb, boolean subregion, boolean dim) {
        Graphics2D g2 = (Graphics2D) g.create();
        Color c = dim ? Theme.withAlpha(rgb, 80) : Theme.rgb(rgb);
        if (!subregion) {
            g2.setColor(c);
            g2.fillRoundRect(x, y, size, size, 3, 3);
            g2.setColor(new Color(0, 0, 0, 90));
            g2.drawRoundRect(x, y, size - 1, size - 1, 3, 3);
        } else {
            g2.setColor(Theme.FIELD);
            g2.fillRect(x, y, size, size);
            g2.clipRect(x, y, size, size);
            g2.setColor(c);
            g2.setStroke(new BasicStroke(1.5f));
            for (int d = -size; d < size; d += 4) g2.drawLine(x + d, y + size, x + d + size, y);
            g2.setClip(null);
            g2.setStroke(new BasicStroke(1f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 1f, new float[]{2f, 2f}, 0f));
            g2.drawRect(x, y, size - 1, size - 1);
        }
        g2.dispose();
    }

    /** {@link #swatch} as an Icon (12 x 12 sample, for labels). */
    public static Icon swatchIcon(int rgb, boolean subregion) {
        return new Icon() {
            @Override
            public void paintIcon(Component comp, Graphics g, int x, int y) {
                Graphics2D g2 = smooth(g);
                swatch(g2, x, y + 1, 12, rgb, subregion, false);
                g2.dispose();
            }

            @Override
            public int getIconWidth() {
                return 12;
            }

            @Override
            public int getIconHeight() {
                return 14;
            }
        };
    }

    /** Sidebar toggle icon: a frame with the left or right column filled. */
    public static Icon sidebar(boolean left) {
        return new Icon() {
            @Override
            public void paintIcon(Component comp, Graphics g, int x, int y) {
                Graphics2D g2 = smooth(g);
                Color c = comp.isEnabled() ? Theme.TEXT : Theme.TEXT_FAINT;
                g2.setColor(c);
                g2.setStroke(new BasicStroke(1.3f));
                g2.drawRoundRect(x + 1, y + 2, 14, 12, 3, 3);
                g2.fillRect(left ? x + 2 : x + 11, y + 3, 4, 11);
                g2.dispose();
            }

            @Override
            public int getIconWidth() {
                return 16;
            }

            @Override
            public int getIconHeight() {
                return 16;
            }
        };
    }

    /** Folder icon for "Open world". */
    public static Icon folder() {
        return new Icon() {
            @Override
            public void paintIcon(Component comp, Graphics g, int x, int y) {
                Graphics2D g2 = smooth(g);
                g2.setColor(Theme.ACCENT);
                Path2D p = new Path2D.Double();
                p.moveTo(x + 1, y + 3);
                p.lineTo(x + 6, y + 3);
                p.lineTo(x + 8, y + 5);
                p.lineTo(x + 15, y + 5);
                p.lineTo(x + 15, y + 14);
                p.lineTo(x + 1, y + 14);
                p.closePath();
                g2.fill(p);
                g2.dispose();
            }

            @Override
            public int getIconWidth() {
                return 16;
            }

            @Override
            public int getIconHeight() {
                return 16;
            }
        };
    }
}
