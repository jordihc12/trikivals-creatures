package com.jordi.trikivalscreatures.regiontool.ui;

import com.jordi.trikivalscreatures.regiontool.data.CreatureCatalog;
import com.jordi.trikivalscreatures.regiontool.data.RegionCatalog;
import com.jordi.trikivalscreatures.regiontool.data.RegionCatalog.Kind;

import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.ListCellRenderer;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Window;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Supplier;

/**
 * The top bar's Filtro control (step 4, decision 7 + multi-filter): a button showing the filter text ("Sin filtro",
 * a name, a group, "2 regiones, 1 sub-region", "3 grupos") that opens a list with a search field and check marks:
 * "Sin filtro", then Regiones and Sub-Regiones, each with its groups ("Sin Grupo", "Islas (3)") and their entries.
 * Clicking a row (or Enter) adds it to the filter or takes it out, and the list stays open; a group row adds the
 * whole group (live) or, when all of it is in, takes it out. Typing narrows the list (name or id, accents ignored; a
 * group's name shows all its entries). Esc or a click elsewhere closes.
 */
public final class FilterPicker extends JButton {

    /** A list row: section header (not pickable), "no filter", a group, or an entry. */
    private record Item(String header, Kind kind, String group, int members, RegionCatalog.Entry entry, boolean none,
                        CreatureCatalog.Creature creature) {
        boolean pickable() {
            return header == null;
        }

        boolean isGroup() {
            return header == null && entry == null && !none && creature == null;
        }
    }

    private final Supplier<RegionCatalog> catalog;
    /** The creatures of the world (Criaturas tab), may be empty. */
    private Supplier<CreatureCatalog> creatures = CreatureCatalog::empty;
    /** 0 = Regiones tab, 1 = Criaturas tab (two modes, Jordi 11:31). */
    private int tab;
    private JLabel[] tabs;
    private final MapFilter filter;
    private final Runnable onChanged;
    /** After the list closes with Esc: the window gives the keyboard back to the map. */
    private Runnable onClosed = () -> { };
    private JDialog popup;
    private Fields.HintField search;
    private JList<Item> list;
    /** When the list last closed itself (a click on this button closes it first; it mustn't reopen at once). */
    private long closedAt;

    public FilterPicker(Supplier<RegionCatalog> catalog, MapFilter filter, Runnable onChanged) {
        this.catalog = catalog;
        this.filter = filter;
        this.onChanged = onChanged;
        setFocusable(false);
        setFocusPainted(false);
        setContentAreaFilled(false);
        setBorderPainted(false);
        setRolloverEnabled(true);
        setHorizontalAlignment(LEFT);
        setIconTextGap(7);
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        setBorder(BorderFactory.createEmptyBorder(0, 9, 0, 22));
        addActionListener(e -> toggle());
        update();
    }

    public void setOnClosed(Runnable r) {
        onClosed = r;
    }

    public void setCreatures(Supplier<CreatureCatalog> c) {
        creatures = c;
    }

    /** Shows the current filter (after any change). */
    public void update() {
        boolean on = !filter.isEmpty();
        setIcon(Icons.funnel(on));
        setText(filter.text(catalog.get()));
        setForeground(on ? Theme.TEXT : Theme.TEXT_DIM);
        setToolTipText(Texts.t("filter.hint", Shortcuts.describe(Shortcuts.get(Shortcuts.Action.FILTER_PICK)),
                Shortcuts.describe(Shortcuts.get(Shortcuts.Action.FILTER_CLEAR))));
        if (list != null) list.repaint();
        repaint();
    }

    public boolean popupShowing() {
        return popup != null && popup.isShowing();
    }

    /** Opens the list (F); closes it when it's open. */
    public void toggle() {
        if (popupShowing()) {
            close();
            return;
        }
        if (System.currentTimeMillis() - closedAt < 250) return;
        if (catalog.get() == null) return;
        open();
    }

    public void close() {
        close(false);
    }

    /** {@code giveBack}: hand the keyboard back to the main window (Esc); not when another program was clicked. */
    private void close(boolean giveBack) {
        if (popup != null) {
            JDialog p = popup;
            popup = null;
            p.dispose();
            if (giveBack) onClosed.run();
        }
    }

    @Override
    protected void paintComponent(Graphics g0) {
        Graphics2D g = Icons.smooth(g0);
        boolean hover = isEnabled() && getModel().isRollover();
        boolean on = !filter.isEmpty();
        g.setColor(on ? Theme.ACCENT_DIM : hover ? Theme.HOVER : Theme.PANEL_ALT);
        g.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 7, 7);
        g.setColor(on ? Theme.ACCENT : Theme.BORDER);
        g.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 7, 7);
        // the drop-down arrow
        int ax = getWidth() - 15, ay = getHeight() / 2 - 2;
        g.setColor(isEnabled() ? Theme.TEXT_DIM : Theme.TEXT_FAINT);
        g.fillPolygon(new int[]{ax, ax + 8, ax + 4}, new int[]{ay, ay, ay + 5}, 3);
        g.dispose();
        super.paintComponent(g0);
    }

    // ---- the pop-up list ----

    private void open() {
        Window owner = SwingUtilities.getWindowAncestor(this);
        popup = new JDialog(owner);
        popup.setUndecorated(true);
        popup.setName("filter-popup");
        JPanel root = new JPanel(new BorderLayout(0, 6));
        root.setBackground(Theme.PANEL);
        root.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(Theme.BORDER),
                BorderFactory.createEmptyBorder(8, 8, 8, 8)));
        search = new Fields.HintField(Texts.t("filter.search"), 18);
        search.setName("filter-search");
        search.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(Theme.BORDER),
                BorderFactory.createEmptyBorder(4, 6, 4, 6)));
        // the two modes as tabs at the top, then the search field
        tab = filter.creature() != null ? 1 : 0;
        JPanel top = new JPanel(new BorderLayout(0, 6));
        top.setOpaque(false);
        JPanel strip = new JPanel(new java.awt.GridLayout(1, 2, 4, 0));
        strip.setOpaque(false);
        tabs = new JLabel[2];
        String[] names = {Texts.t("filter.tabRegions"), Texts.t("filter.tabCreatures")};
        for (int i = 0; i < 2; i++) {
            int index = i;
            JLabel t = new JLabel(names[i], JLabel.CENTER);
            t.setName(i == 0 ? "filter-tab-regions" : "filter-tab-creatures");
            t.setOpaque(true);
            t.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            t.setBorder(BorderFactory.createEmptyBorder(5, 8, 5, 8));
            t.addMouseListener(new MouseAdapter() {
                @Override
                public void mouseReleased(MouseEvent e) {
                    selectTab(index);
                }
            });
            tabs[i] = t;
            strip.add(t);
        }
        top.add(strip, BorderLayout.NORTH);
        top.add(search, BorderLayout.CENTER);
        root.add(top, BorderLayout.NORTH);
        list = new JList<>(new DefaultListModel<>());
        list.setName("filter-list");
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setBackground(Theme.PANEL);
        list.setFocusable(false);
        list.setCellRenderer(renderer());
        JScrollPane sp = new JScrollPane(list, JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED, JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        sp.setBorder(BorderFactory.createEmptyBorder());
        sp.getViewport().setBackground(Theme.PANEL);
        sp.getVerticalScrollBar().setPreferredSize(new Dimension(10, 0));
        root.add(sp, BorderLayout.CENTER);
        popup.setContentPane(root);

        styleTabs();
        fill("");
        search.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { fill(search.getText()); }
            @Override public void removeUpdate(DocumentEvent e) { fill(search.getText()); }
            @Override public void changedUpdate(DocumentEvent e) { fill(search.getText()); }
        });
        search.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                switch (e.getKeyCode()) {
                    case KeyEvent.VK_DOWN -> { move(1); e.consume(); }
                    case KeyEvent.VK_UP -> { move(-1); e.consume(); }
                    case KeyEvent.VK_ENTER -> { pick(list.getSelectedValue()); e.consume(); }
                    case KeyEvent.VK_ESCAPE -> { close(true); e.consume(); }
                    default -> { }
                }
            }
        });
        list.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseReleased(MouseEvent e) {
                int i = list.locationToIndex(e.getPoint());
                if (i >= 0 && list.getCellBounds(i, i).contains(e.getPoint())) pick(list.getModel().getElementAt(i));
            }
        });
        list.addMouseMotionListener(new MouseAdapter() {
            @Override
            public void mouseMoved(MouseEvent e) {
                int i = list.locationToIndex(e.getPoint());
                if (i >= 0 && list.getModel().getElementAt(i).pickable()) list.setSelectedIndex(i);
            }
        });
        popup.addWindowListener(new WindowAdapter() {
            @Override
            public void windowDeactivated(WindowEvent e) {
                if (popup != null) closedAt = System.currentTimeMillis();
                close(); // a click anywhere else closes the list, like a drop-down
            }
        });

        int rows = Math.min(16, Math.max(4, list.getModel().getSize()));
        int w = Math.max(getWidth(), Math.round(280 * Theme.scale()));
        popup.setSize(w, Math.round(rows * 26 * Theme.scale()) + 56);
        Point p = getLocationOnScreen();
        popup.setLocation(p.x, p.y + getHeight() + 2);
        popup.setVisible(true);
        search.requestFocusInWindow();
    }

    /** Switches between the Regiones and Criaturas tabs (the list only; the mode changes when a row is picked). */
    public void selectTab(int i) {
        tab = i;
        styleTabs();
        if (search != null) fill(search.getText());
        if (search != null) search.requestFocusInWindow();
    }

    public int tab() {
        return tab;
    }

    private void styleTabs() {
        if (tabs == null) return;
        for (int i = 0; i < tabs.length; i++) {
            boolean on = i == tab;
            tabs[i].setBackground(on ? Theme.ACCENT_DIM : Theme.PANEL_ALT);
            tabs[i].setForeground(on ? Theme.TEXT : Theme.TEXT_DIM);
            tabs[i].setFont(on ? Theme.fontBold : Theme.font);
        }
    }

    /** The Criaturas tab: "Sin filtro", then the creatures by Tierra / Agua (name, how many regions have a row). */
    private void fillCreatures(DefaultListModel<Item> m, String q) {
        CreatureCatalog cc = creatures.get();
        if (q.isEmpty()) m.addElement(new Item(null, null, null, 0, null, true, null));
        if (cc == null || cc.creatures.isEmpty()) {
            m.addElement(new Item(Texts.t("filter.noCreatures"), null, null, 0, null, false, null));
            return;
        }
        for (boolean water : new boolean[]{false, true}) {
            boolean header = false;
            for (CreatureCatalog.Creature c : cc.creatures) {
                boolean w = c.spawnGroup().contains("water") || c.spawnGroup().equals("axolotls");
                if (w != water) continue;
                if (!q.isEmpty() && !plain(c.name(Texts.language())).contains(q) && !plain(c.id()).contains(q)) continue;
                if (!header) {
                    m.addElement(new Item(Texts.t(water ? "spawns.water" : "spawns.land"), Kind.REGION, null, 0, null, false, null));
                    header = true;
                }
                m.addElement(new Item(null, null, null, 0, null, false, c));
            }
        }
    }

    /** How many regions and sub-regions have a row for a creature (Criaturas tab). */
    private int rowsFor(String creature) {
        RegionCatalog cat = catalog.get();
        int n = 0;
        if (cat == null) return 0;
        for (Kind k : Kind.values()) for (RegionCatalog.Entry e : cat.entries(k)) {
            for (com.jordi.trikivalscreatures.regiontool.data.SpawnRow r : e.spawns) if (r.creature().equals(creature)) n++;
        }
        return n;
    }

    /** Rebuilds the list for a search text; keeps the highlighted row when it's still there. */
    private void fill(String query) {
        DefaultListModel<Item> m = (DefaultListModel<Item>) list.getModel();
        Item keep = list.getSelectedValue();
        m.clear();
        String q = plain(query);
        if (tab == 1) {
            fillCreatures(m, q);
            int sel = -1;
            for (int i = 0; i < m.size(); i++) {
                Item it = m.get(i);
                if (!it.pickable()) continue;
                if (sel < 0) sel = i;
                if (it.creature() != null && it.creature().id().equals(filter.creature())) sel = i;
            }
            if (sel >= 0) list.setSelectedIndex(sel);
            return;
        }
        if (q.isEmpty()) m.addElement(new Item(null, null, null, 0, null, true, null));
        RegionCatalog cat = catalog.get();
        for (Kind k : Kind.values()) {
            boolean header = false;
            for (Map.Entry<String, List<RegionCatalog.Entry>> g : cat.grouped(k).entrySet()) {
                List<RegionCatalog.Entry> members = g.getValue();
                if (g.getKey() == null && members.isEmpty()) continue;
                String groupName = MapFilter.groupLabel(cat, k, g.getKey(), false);
                boolean groupMatch = !q.isEmpty() && plain(groupName).contains(q);
                List<RegionCatalog.Entry> shown = members.stream()
                        .filter(e -> q.isEmpty() || groupMatch || plain(e.name).contains(q) || plain(e.id).contains(q)).toList();
                if (shown.isEmpty() && !(q.isEmpty() || groupMatch)) continue;
                if (!header) {
                    m.addElement(new Item(Texts.t(k == Kind.REGION ? "filter.regions" : "filter.subregions"), k, null, 0, null, false, null));
                    header = true;
                }
                m.addElement(new Item(null, k, g.getKey(), members.size(), null, false, null));
                for (RegionCatalog.Entry e : shown) m.addElement(new Item(null, k, g.getKey(), 0, e, false, null));
            }
        }
        if (m.isEmpty()) m.addElement(new Item(Texts.t("filter.noMatch"), null, null, 0, null, false, null));
        int sel = -1;
        for (int i = 0; i < m.size(); i++) {
            Item it = m.get(i);
            if (!it.pickable()) continue;
            // while searching, highlight the first matching entry, not the group row above it
            if (sel < 0 && (q.isEmpty() || it.entry() != null || plain(MapFilter.groupLabel(cat, it.kind(), it.group(), false)).contains(q))) sel = i;
            if (keep != null && sameRow(keep, it)) {
                sel = i;
                break;
            }
        }
        if (sel >= 0) {
            list.setSelectedIndex(sel);
            list.ensureIndexIsVisible(sel);
        }
    }

    private static boolean sameRow(Item a, Item b) {
        if (a.creature() != null || b.creature() != null) return a.creature() == b.creature();
        if (a.none() || b.none()) return a.none() && b.none();
        if (a.entry() != null || b.entry() != null) return a.entry() == b.entry();
        return a.kind() == b.kind() && MapFilter.sameGroup(a.group(), b.group());
    }

    private void move(int dir) {
        int n = list.getModel().getSize(), i = list.getSelectedIndex();
        for (int step = 0; step < n; step++) {
            i += dir;
            if (i < 0 || i >= n) return;
            if (list.getModel().getElementAt(i).pickable()) {
                list.setSelectedIndex(i);
                list.ensureIndexIsVisible(i);
                return;
            }
        }
    }

    /** A click or Enter on a row: toggles it; "Sin filtro" clears everything and closes the list. */
    private void pick(Item it) {
        if (it == null || !it.pickable()) return;
        RegionCatalog cat = catalog.get();
        if (it.none()) {
            filter.clear();
            close(true);
            onChanged.run();
            return;
        }
        if (it.creature() != null) {
            // one creature at a time: clicking the one shown goes back to the regions
            boolean same = it.creature().id().equals(filter.creature());
            filter.setCreature(same ? null : it.creature().id(), same ? null : it.creature().name(Texts.language()));
            onChanged.run();
            list.repaint();
            return;
        }
        if (it.isGroup()) filter.toggleGroup(cat, it.kind(), it.group());
        else filter.toggle(cat, it.entry());
        onChanged.run();
        list.repaint();
    }

    /** Lower case without accents, for searching ("Oc\u00e9ano" finds "oceano"). */
    static String plain(String s) {
        if (s == null) return "";
        return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT).trim();
    }

    private ListCellRenderer<Item> renderer() {
        return (l, it, index, selected, focus) -> {
            JLabel c = new JLabel();
            c.setOpaque(true);
            c.setBackground(selected && it.pickable() ? Theme.HOVER : Theme.PANEL);
            if (it.header() != null) {
                c.setText(it.header());
                c.setFont(Theme.fontBold.deriveFont(Theme.size(11.5f)));
                c.setForeground(it.kind() == null ? Theme.TEXT_FAINT : Theme.ACCENT);
                c.setBorder(BorderFactory.createEmptyBorder(8, 6, 3, 6));
                return c;
            }
            RegionCatalog cat = catalog.get();
            c.setFont(Theme.font);
            c.setIconTextGap(7);
            if (it.none()) {
                c.setBorder(BorderFactory.createEmptyBorder(4, 6, 4, 6));
                c.setText(Texts.t("filter.none"));
                c.setForeground(filter.isEmpty() ? Theme.ACCENT : Theme.TEXT);
                return c;
            }
            if (it.creature() != null) {
                CreatureCatalog.Creature cr = it.creature();
                boolean in = cr.id().equals(filter.creature());
                c.setBorder(BorderFactory.createEmptyBorder(4, 14, 4, 6));
                c.setIcon(checkIcon(in ? MapFilter.State.ALL : MapFilter.State.NONE));
                int rows = rowsFor(cr.id());
                c.setText("<html>" + esc(cr.name(Texts.language())) + " <span style='color:" + hex(Theme.TEXT_FAINT.getRGB()) + "'>\u00b7 "
                        + Texts.t("filter.creatureRows", rows) + "</span></html>");
                c.setForeground(in ? Theme.ACCENT : Theme.TEXT);
                return c;
            }
            if (it.isGroup()) {
                MapFilter.State st = filter.groupState(cat, it.kind(), it.group());
                c.setBorder(BorderFactory.createEmptyBorder(4, 8, 4, 6));
                c.setIcon(checkIcon(st));
                c.setFont(Theme.fontBold);
                c.setText("<html>" + esc(MapFilter.groupLabel(cat, it.kind(), it.group(), false)) + " <span style='color:"
                        + hex(Theme.TEXT_FAINT.getRGB()) + "'>(" + it.members() + ")</span></html>");
                c.setForeground(st == MapFilter.State.NONE ? Theme.TEXT : Theme.ACCENT);
                return c;
            }
            RegionCatalog.Entry e = it.entry();
            boolean in = filter.contains(cat, e);
            c.setBorder(BorderFactory.createEmptyBorder(4, 28, 4, 6));
            Icon check = checkIcon(in ? MapFilter.State.ALL : MapFilter.State.NONE);
            Icon swatch = Icons.swatchIcon(e.colour, e.kind == Kind.SUBREGION, Math.max(0, e.pattern));
            c.setIcon(new Icon() {
                @Override
                public void paintIcon(Component comp, Graphics g, int x, int y) {
                    check.paintIcon(comp, g, x, y + (getIconHeight() - check.getIconHeight()) / 2);
                    swatch.paintIcon(comp, g, x + check.getIconWidth() + 6, y + (getIconHeight() - swatch.getIconHeight()) / 2);
                }

                @Override
                public int getIconWidth() {
                    return check.getIconWidth() + 6 + swatch.getIconWidth();
                }

                @Override
                public int getIconHeight() {
                    return Math.max(check.getIconHeight(), swatch.getIconHeight());
                }
            });
            c.setText("<html>" + esc(e.name) + " <span style='color:" + hex(Theme.TEXT_FAINT.getRGB()) + "'>\u00b7 "
                    + Texts.t("filter.chunks", e.chunkCount) + "</span></html>");
            c.setForeground(in ? Theme.ACCENT : Theme.TEXT);
            return c;
        };
    }

    /** A 13 x 13 check box: empty, a dash (part of a group) or a tick. */
    private static Icon checkIcon(MapFilter.State st) {
        return new Icon() {
            @Override
            public void paintIcon(Component comp, Graphics g0, int x, int y) {
                Graphics2D g = Icons.smooth(g0);
                boolean on = st != MapFilter.State.NONE;
                g.setColor(on ? Theme.ACCENT : Theme.FIELD);
                g.fillRoundRect(x, y, 12, 12, 4, 4);
                g.setColor(on ? Theme.ACCENT : Theme.BORDER);
                g.drawRoundRect(x, y, 12, 12, 4, 4);
                g.setColor(Theme.BG);
                g.setStroke(new BasicStroke(1.8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                if (st == MapFilter.State.ALL) g.drawPolyline(new int[]{x + 3, x + 5, x + 9}, new int[]{y + 6, y + 9, y + 3}, 3);
                if (st == MapFilter.State.SOME) g.drawLine(x + 3, y + 6, x + 9, y + 6);
                g.dispose();
            }

            @Override
            public int getIconWidth() {
                return 13;
            }

            @Override
            public int getIconHeight() {
                return 13;
            }
        };
    }

    private static String esc(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;");
    }

    private static String hex(int rgb) {
        return String.format(Locale.ROOT, "#%06X", rgb & 0xFFFFFF);
    }

    /** For the UI checks. */
    public JComponent searchField() {
        return search;
    }

    /** For the UI checks: the row of a creature in the Criaturas tab, or -1. */
    public int rowOfCreature(String id) {
        if (list == null) return -1;
        for (int i = 0; i < list.getModel().getSize(); i++) {
            Item it = list.getModel().getElementAt(i);
            if (it.creature() != null && it.creature().id().equals(id)) return i;
        }
        return -1;
    }

    /** For the UI checks: the list row of an entry (group null) or of a group (id null), or -1. */
    public int rowOf(Kind kind, String id, String group) {
        if (list == null) return -1;
        for (int i = 0; i < list.getModel().getSize(); i++) {
            Item it = list.getModel().getElementAt(i);
            if (!it.pickable() || it.none() || it.kind() != kind) continue;
            if (id != null && it.entry() != null && it.entry().id.equals(id)) return i;
            if (id == null && it.isGroup() && MapFilter.sameGroup(it.group(), group)) return i;
        }
        return -1;
    }

    /** For the UI checks. */
    public JList<?> listForChecks() {
        return list;
    }
}
