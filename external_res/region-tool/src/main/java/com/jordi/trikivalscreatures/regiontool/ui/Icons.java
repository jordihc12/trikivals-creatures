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
        swatch(g, x, y, size, rgb, subregion, 0, dim);
    }

    /** Same, with the sub-region's pattern (0 diagonal, 1 cross, 2 dots, 3 vertical). */
    public static void swatch(Graphics2D g, int x, int y, int size, int rgb, boolean subregion, int pattern, boolean dim) {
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
            switch (pattern) {
                case 1 -> {
                    g2.setStroke(new BasicStroke(1.2f));
                    for (int d = -size; d < size; d += 5) {
                        g2.drawLine(x + d, y + size, x + d + size, y);
                        g2.drawLine(x + d, y, x + d + size, y + size);
                    }
                }
                case 2 -> {
                    for (int yy = 1; yy < size; yy += 4) for (int xx = 1 + (yy / 4 % 2) * 2; xx < size; xx += 4) g2.fillOval(x + xx, y + yy, 2, 2);
                }
                case 3 -> {
                    for (int d = 2; d < size; d += 3) g2.drawLine(x + d, y, x + d, y + size);
                }
                default -> {
                    for (int d = -size; d < size; d += 4) g2.drawLine(x + d, y + size, x + d + size, y);
                }
            }
            g2.setClip(null);
            g2.setStroke(new BasicStroke(1f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 1f, new float[]{2f, 2f}, 0f));
            g2.drawRect(x, y, size - 1, size - 1);
        }
        g2.dispose();
    }

    /** {@link #swatch} as an Icon (12 x 12 sample, for labels). */
    public static Icon swatchIcon(int rgb, boolean subregion) {
        return swatchIcon(rgb, subregion, 0);
    }

    /** {@link #swatch} with a pattern as an Icon. */
    public static Icon swatchIcon(int rgb, boolean subregion, int pattern) {
        return new Icon() {
            @Override
            public void paintIcon(Component comp, Graphics g, int x, int y) {
                Graphics2D g2 = smooth(g);
                swatch(g2, x, y + 1, 12, rgb, subregion, pattern, false);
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

    /** Toolbar icon kinds for {@link #tool}. */
    public enum Tool { SELECT, BRUSH, AREA, UNDO, REDO }

    /** 18 x 18 toolbar icons: arrow pointer (Select), paintbrush (Brush), filled dashed rectangle (Area), curved arrows (Undo / Redo). */
    public static Icon tool(Tool kind) {
        return new Icon() {
            @Override
            public void paintIcon(Component comp, Graphics g, int x, int y) {
                Graphics2D g2 = smooth(g);
                g2.translate(x, y);
                Color c = !comp.isEnabled() ? Theme.TEXT_FAINT
                        : Theme.TEXT;
                g2.setColor(c);
                g2.setStroke(new BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                switch (kind) {
                    case SELECT -> {
                        Path2D p = new Path2D.Double();
                        p.moveTo(4, 2);
                        p.lineTo(4, 15);
                        p.lineTo(7.5, 11.5);
                        p.lineTo(10, 16.5);
                        p.lineTo(12, 15.5);
                        p.lineTo(9.6, 10.6);
                        p.lineTo(14.5, 10.6);
                        p.closePath();
                        g2.fill(p);
                    }
                    case BRUSH -> {
                        g2.setStroke(new BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                        g2.drawLine(15, 3, 8, 10);
                        Path2D tip = new Path2D.Double();
                        tip.moveTo(8.8, 9.2);
                        tip.lineTo(10.8, 11.2);
                        tip.curveTo(10, 14.5, 6.5, 16.5, 2.5, 16);
                        tip.curveTo(4.5, 14.5, 4.5, 11.5, 8.8, 9.2);
                        tip.closePath();
                        g2.fill(tip);
                    }
                    case AREA -> {
                        g2.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue(), 90));
                        g2.fillRect(3, 4, 12, 10);
                        g2.setColor(c);
                        g2.setStroke(new BasicStroke(1.5f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 1f, new float[]{2.5f, 2f}, 0f));
                        g2.drawRect(2, 3, 14, 12);
                    }
                    case UNDO, REDO -> {
                        boolean undo = kind == Tool.UNDO;
                        Graphics2D g3 = (Graphics2D) g2.create();
                        if (!undo) {
                            g3.translate(18, 0);
                            g3.scale(-1, 1);
                        }
                        Path2D p = new Path2D.Double();
                        p.moveTo(4, 7);
                        p.lineTo(11, 7);
                        p.curveTo(14.5, 7, 16, 9.5, 16, 11.5);
                        p.curveTo(16, 13.5, 14.5, 15.5, 11, 15.5);
                        p.lineTo(7, 15.5);
                        g3.draw(p);
                        Path2D head = new Path2D.Double();
                        head.moveTo(7.5, 3);
                        head.lineTo(3, 7);
                        head.lineTo(7.5, 11);
                        g3.draw(head);
                        g3.dispose();
                    }
                }
                g2.dispose();
            }

            @Override
            public int getIconWidth() {
                return 18;
            }

            @Override
            public int getIconHeight() {
                return 18;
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

    /**
     * Menu item mark: a check (check items) or a dot (radio items) when selected, nothing otherwise. Plain items and
     * submenus get the empty one so every text starts in the same column.
     */
    public static javax.swing.Icon menuMark(int kind) {
        return new javax.swing.Icon() {
            @Override
            public void paintIcon(java.awt.Component c, Graphics g, int x, int y) {
                if (kind == 0 || !(c instanceof javax.swing.AbstractButton b) || !b.isSelected()) return;
                Graphics2D g2 = smooth(g);
                g2.setColor(b.isEnabled() ? Theme.TEXT : Theme.TEXT_FAINT);
                if (kind == 1) {
                    g2.setStroke(new java.awt.BasicStroke(1.8f, java.awt.BasicStroke.CAP_ROUND, java.awt.BasicStroke.JOIN_ROUND));
                    g2.drawPolyline(new int[]{x + 2, x + 5, x + 11}, new int[]{y + 7, y + 10, y + 3}, 3);
                } else {
                    g2.fillOval(x + 4, y + 4, 6, 6);
                }
                g2.dispose();
            }

            @Override
            public int getIconWidth() {
                return 14;
            }

            @Override
            public int getIconHeight() {
                return 14;
            }
        };
    }
    /** A small funnel (the filter), about 12 x 12 at (x, y). */
    public static void funnel(Graphics2D g, int x, int y, Color c) {
        java.awt.geom.Path2D p = new java.awt.geom.Path2D.Double();
        p.moveTo(x + 0.5, y + 1.5);
        p.lineTo(x + 11.5, y + 1.5);
        p.lineTo(x + 7.2, y + 6.8);
        p.lineTo(x + 7.2, y + 11);
        p.lineTo(x + 4.8, y + 9.6);
        p.lineTo(x + 4.8, y + 6.8);
        p.closePath();
        g.setColor(c);
        g.setStroke(new java.awt.BasicStroke(1.3f, java.awt.BasicStroke.CAP_ROUND, java.awt.BasicStroke.JOIN_ROUND));
        g.draw(p);
    }

    /** The funnel as a 14 x 14 icon (top-bar filter button, menu). {@code active}: filled with the accent colour. */
    public static Icon funnel(boolean active) {
        return new Icon() {
            @Override
            public void paintIcon(java.awt.Component comp, Graphics g, int x, int y) {
                Graphics2D g2 = smooth(g);
                Color c = active ? Theme.ACCENT : comp != null && !comp.isEnabled() ? Theme.TEXT_FAINT : Theme.TEXT;
                funnel(g2, x + 1, y + 1, c);
                if (active) {
                    java.awt.geom.Path2D p = new java.awt.geom.Path2D.Double();
                    p.moveTo(x + 2.5, y + 3);
                    p.lineTo(x + 11.5, y + 3);
                    p.lineTo(x + 7.6, y + 7.6);
                    p.lineTo(x + 6.4, y + 7.6);
                    p.closePath();
                    g2.fill(p);
                }
                g2.dispose();
            }

            @Override
            public int getIconWidth() {
                return 14;
            }

            @Override
            public int getIconHeight() {
                return 14;
            }
        };
    }
}
