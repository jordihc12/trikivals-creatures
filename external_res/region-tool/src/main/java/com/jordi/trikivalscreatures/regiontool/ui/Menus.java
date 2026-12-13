package com.jordi.trikivalscreatures.regiontool.ui;

import javax.swing.BorderFactory;
import javax.swing.JCheckBoxMenuItem;
import javax.swing.JComponent;
import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.JMenuItem;
import javax.swing.JRadioButtonMenuItem;
import javax.swing.KeyStroke;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.event.KeyEvent;

/**
 * Menu bar pieces in the tool's flat theme. The shortcuts are painted by the items themselves (Swing would write
 * "Open Bracket" for "[") and never run from here: the main window runs every shortcut, so a single-letter one
 * doesn't fire while typing in a text field.
 */
public final class Menus {

    private static final String KEY = "tvc.shortcut";

    private Menus() {
    }

    /** The bar: flat, with a line under it; its own key handling is off (see the class comment). */
    public static JMenuBar bar() {
        JMenuBar b = new JMenuBar() {
            @Override
            protected boolean processKeyBinding(KeyStroke ks, KeyEvent e, int condition, boolean pressed) {
                return false;
            }

            @Override
            protected void paintComponent(Graphics g) {
                g.setColor(Theme.BG);
                g.fillRect(0, 0, getWidth(), getHeight());
            }
        };
        b.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.BORDER));
        b.setOpaque(true);
        return b;
    }

    public static JMenu menu() {
        JMenu m = new JMenu();
        m.setForeground(Theme.TEXT);
        m.setBorder(BorderFactory.createEmptyBorder(4, 9, 4, 9));
        m.getPopupMenu().setBorder(BorderFactory.createLineBorder(Theme.BORDER));
        return m;
    }

    /** A sub-menu inside a menu: the same padding and icon column as the items, so all texts line up. */
    public static JMenu submenu() {
        JMenu m = style(menu());
        m.getPopupMenu().setBorder(BorderFactory.createLineBorder(Theme.BORDER));
        return m;
    }

    public static JMenuItem item() {
        return style(new JMenuItem() {
            @Override
            public Dimension getPreferredSize() {
                return wider(this, super.getPreferredSize());
            }

            @Override
            protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                paintKey(this, g);
            }
        });
    }

    public static JCheckBoxMenuItem check() {
        return style(new JCheckBoxMenuItem() {
            @Override
            public Dimension getPreferredSize() {
                return wider(this, super.getPreferredSize());
            }

            @Override
            protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                paintKey(this, g);
            }
        });
    }

    public static JRadioButtonMenuItem radio() {
        return style(new JRadioButtonMenuItem() {
            @Override
            public Dimension getPreferredSize() {
                return wider(this, super.getPreferredSize());
            }

            @Override
            protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                paintKey(this, g);
            }
        });
    }

    /** Sets the shortcut text shown at the right of an item ("" or null for none). */
    public static void setShortcut(JMenuItem item, KeyStroke k) {
        item.putClientProperty(KEY, Shortcuts.describe(k));
        item.revalidate();
        item.repaint();
    }

    private static <T extends JMenuItem> T style(T item) {
        item.setBorder(BorderFactory.createEmptyBorder(5, 4, 5, 10));
        item.setIconTextGap(8);
        return item;
    }

    private static String key(JComponent c) {
        Object o = c.getClientProperty(KEY);
        return o instanceof String s && !s.isEmpty() ? s : null;
    }

    private static Dimension wider(JMenuItem item, Dimension d) {
        String k = key(item);
        if (k == null) return d;
        FontMetrics fm = item.getFontMetrics(Theme.fontSmall);
        return new Dimension(d.width + fm.stringWidth(k) + 36, Math.max(d.height, fm.getHeight() + 10));
    }

    private static void paintKey(JMenuItem item, Graphics g0) {
        String k = key(item);
        if (k == null) return;
        Graphics2D g = Icons.smooth(g0);
        g.setFont(Theme.fontSmall);
        FontMetrics fm = g.getFontMetrics();
        boolean armed = item.isArmed() && item.isEnabled();
        g.setColor(!item.isEnabled() ? Theme.TEXT_FAINT : armed ? Theme.TEXT : Theme.TEXT_DIM);
        int x = item.getWidth() - fm.stringWidth(k) - 12;
        int y = (item.getHeight() - fm.getHeight()) / 2 + fm.getAscent();
        g.drawString(k, x, y);
        g.dispose();
    }
}
