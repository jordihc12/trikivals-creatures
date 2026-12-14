package com.jordi.trikivalscreatures.regiontool.ui;

import com.jordi.trikivalscreatures.regiontool.data.RegionCatalog;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.Scrollable;
import javax.swing.ToolTipManager;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * One list of the left bar (regions or subregions): a title, the grouped entries in a scroll box, a separator line
 * and the Create button. Groups fold with the arrow next to their name (list only, not the map); eye buttons show or
 * hide entries on the map, per entry and per group; clicking a name picks it as the brush; Edit opens the pop-up.
 */
public final class RegionListPanel extends JPanel {

    private final RegionCatalog.Kind kind;
    private final JLabel title = new JLabel();
    private final JButton create = new JButton();
    private final Rows rows = new Rows();
    private RegionCatalog catalog;
    private RegionCatalog.Entry brush;
    private Runnable onVisibility = () -> { };
    private Consumer<RegionCatalog.Entry> onBrush = e -> { };
    private Consumer<RegionCatalog.Entry> onEdit = e -> { };
    private Runnable onCreate = () -> { };
    /** Right click: add an entry to the filter / take it out; a group; clear the whole filter (multi-filter). */
    private Consumer<RegionCatalog.Entry> onFilterToggle = e -> { };
    private Consumer<String> onFilterGroup = g -> { };
    private Runnable onFilterClear = () -> { };
    private MapFilter filter = new MapFilter();
    /** Chunks per id in the dimension shown (null = not known): entries with none get the "otra dim." tag. */
    private Map<String, Integer> here;
    /** "Nether (12 chunks)" for the "otra dim." tooltip. */
    private java.util.function.Function<RegionCatalog.Entry, String> usageText = e -> "";

    public RegionListPanel(RegionCatalog.Kind kind) {
        super(new BorderLayout());
        this.kind = kind;
        setBackground(Theme.PANEL);
        title.setFont(Theme.fontTitle);
        title.setForeground(Theme.TEXT);
        title.setBorder(BorderFactory.createEmptyBorder(10, 12, 6, 12));
        add(title, BorderLayout.NORTH);
        JScrollPane scroll = new JScrollPane(rows, JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED, JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.getViewport().setBackground(Theme.PANEL);
        scroll.getVerticalScrollBar().setUnitIncrement(16);
        scroll.getVerticalScrollBar().setPreferredSize(new Dimension(10, 0));
        add(scroll, BorderLayout.CENTER);
        JPanel bottom = new JPanel(new BorderLayout());
        bottom.setBackground(Theme.PANEL);
        bottom.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, Theme.BORDER),
                BorderFactory.createEmptyBorder(8, 12, 10, 12)));
        create.setEnabled(false);
        create.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        create.addActionListener(e -> onCreate.run());
        bottom.add(create, BorderLayout.CENTER);
        add(bottom, BorderLayout.SOUTH);
        applyTexts();
    }

    public void setOnVisibility(Runnable r) { onVisibility = r; }
    public void setOnBrush(Consumer<RegionCatalog.Entry> c) { onBrush = c; }
    public void setOnEdit(Consumer<RegionCatalog.Entry> c) { onEdit = c; }
    public void setOnCreate(Runnable r) { onCreate = r; }
    public void setOnFilterToggle(Consumer<RegionCatalog.Entry> c) { onFilterToggle = c; }
    public void setOnFilterGroup(Consumer<String> c) { onFilterGroup = c; }
    public void setOnFilterClear(Runnable r) { onFilterClear = r; }
    public void setUsageText(java.util.function.Function<RegionCatalog.Entry, String> f) { usageText = f; }

    /** The chunk counts of the dimension shown (after painting and when the dimension changes). */
    public void setDimensionCounts(Map<String, Integer> counts) {
        here = counts;
        rows.repaint();
    }

    /** Usage tag of an entry: 0 none, 1 "sin usar" (no chunk anywhere), 2 "otra dim." (used, but not here). */
    public int tag(RegionCatalog.Entry e) {
        if (e.chunkCount == 0) return 1;
        return here != null && here.getOrDefault(e.id, 0) == 0 ? 2 : 0;
    }

    /** The map filter (entries in it get a funnel, and so do groups in it). */
    public void setFilter(MapFilter f) {
        filter = f;
        rows.repaint();
    }

    private boolean filtered(RegionCatalog.Entry e) {
        return catalog != null && filter.contains(catalog, e);
    }

    public void setCatalog(RegionCatalog c) {
        catalog = c;
        create.setEnabled(c != null);
        rows.rebuild();
    }

    /** The current brush (highlighted when it belongs to this list). */
    public void setBrush(RegionCatalog.Entry e) {
        brush = e;
        rows.repaint();
    }

    public void refresh() {
        rows.rebuild();
    }

    public void applyTexts() {
        title.setText(Texts.t(kind == RegionCatalog.Kind.REGION ? "list.regions" : "list.subregions"));
        create.setText(Texts.t(kind == RegionCatalog.Kind.REGION ? "list.createRegionButton" : "list.createSubregionButton"));
        create.setToolTipText(Texts.t(kind == RegionCatalog.Kind.REGION ? "list.createRegion" : "list.createSubregion"));
        rows.rebuild();
    }

    /** One painted row: a group header or an entry. */
    private record Row(String group, RegionCatalog.Entry entry, List<RegionCatalog.Entry> members) {
        boolean isGroup() {
            return entry == null;
        }
    }

    private final class Rows extends JComponent implements Scrollable {
        static final int H = 26, EDIT_W = 52;
        final List<Row> list = new ArrayList<>();
        int hover = -1;

        Rows() {
            setOpaque(true);
            ToolTipManager.sharedInstance().registerComponent(this);
            MouseAdapter m = new MouseAdapter() {
                @Override
                public void mouseMoved(MouseEvent e) {
                    int h = e.getY() / H;
                    if (h != hover) { hover = h; repaint(); }
                    setCursor(Cursor.getPredefinedCursor(h < list.size() ? Cursor.HAND_CURSOR : Cursor.DEFAULT_CURSOR));
                }

                @Override
                public void mouseExited(MouseEvent e) {
                    hover = -1;
                    repaint();
                }

                @Override
                public void mouseClicked(MouseEvent e) {
                    if (javax.swing.SwingUtilities.isRightMouseButton(e)) {
                        menu(e.getX(), e.getY());
                        return;
                    }
                    if (!javax.swing.SwingUtilities.isLeftMouseButton(e)) return;
                    click(e.getX(), e.getY() / H);
                }
            };
            addMouseListener(m);
            addMouseMotionListener(m);
        }

        void rebuild() {
            list.clear();
            if (catalog != null) {
                for (Map.Entry<String, List<RegionCatalog.Entry>> g : catalog.grouped(kind).entrySet()) {
                    if (g.getKey() == null && g.getValue().isEmpty()) continue;
                    list.add(new Row(g.getKey(), null, g.getValue()));
                    if (!catalog.isFolded(kind, g.getKey())) for (RegionCatalog.Entry e : g.getValue()) list.add(new Row(g.getKey(), e, null));
                }
            }
            revalidate();
            repaint();
        }

        /** Group eye: open while at least one member is shown (Jordi's rule: closed only when all are hidden). */
        boolean groupVisible(Row r) {
            return r.members().stream().anyMatch(e -> e.visible);
        }

        /** Right click: add an entry or a group to the filter, take it out, or clear the filter (step 4). */
        void menu(int x, int y) {
            int i = y / H;
            if (i < 0 || i >= list.size()) return;
            Row row = list.get(i);
            javax.swing.JPopupMenu m = new javax.swing.JPopupMenu();
            m.setBorder(BorderFactory.createLineBorder(Theme.BORDER));
            javax.swing.JMenuItem by = Menus.item();
            by.setIcon(Icons.funnel(false));
            by.setName("filter-by");
            if (row.isGroup()) {
                boolean in = filter.hasGroup(kind, row.group());
                by.setText(Texts.t(in ? "list.filterGroupRemove" : "list.filterGroup"));
                by.addActionListener(a -> onFilterGroup.accept(row.group()));
            } else {
                RegionCatalog.Entry en = row.entry();
                by.setText(Texts.t(filtered(en) ? "list.filterRemove" : "list.filterAdd"));
                by.addActionListener(a -> onFilterToggle.accept(en));
            }
            m.add(by);
            javax.swing.JMenuItem clear = Menus.item();
            clear.setText(Texts.t("list.filterClear"));
            clear.setIcon(Icons.menuMark(0));
            clear.setName("filter-clear");
            clear.setEnabled(!filter.isEmpty());
            clear.addActionListener(a -> onFilterClear.run());
            m.add(clear);
            m.show(this, x, y);
        }

        boolean onEdit(int x) {
            return x >= getWidth() - EDIT_W - 8 && x < getWidth() - 8;
        }

        void click(int x, int i) {
            if (i < 0 || i >= list.size()) return;
            Row r = list.get(i);
            if (r.isGroup()) {
                if (x >= 22 && x < 40) {
                    boolean show = !groupVisible(r);
                    r.members().forEach(e -> e.visible = show);
                    catalog.save();
                    onVisibility.run();
                } else {
                    catalog.setFolded(kind, r.group(), !catalog.isFolded(kind, r.group()));
                    rebuild();
                    return;
                }
            } else if (x >= 26 && x < 44) {
                r.entry().visible = !r.entry().visible;
                catalog.save();
                onVisibility.run();
            } else if (onEdit(x)) {
                onEdit.accept(r.entry());
            } else {
                onBrush.accept(r.entry());
            }
            repaint();
        }

        @Override
        public String getToolTipText(MouseEvent e) {
            int i = e.getY() / H;
            if (i < 0 || i >= list.size()) return null;
            Row r = list.get(i);
            int x = e.getX();
            if (r.isGroup()) {
                if (x >= 22 && x < 40) return Texts.t(groupVisible(r) ? "list.eyeHide" : "list.eyeShow");
                return Texts.t(catalog.isFolded(kind, r.group()) ? "list.unfold" : "list.fold");
            }
            if (x >= 26 && x < 44) return Texts.t(r.entry().visible ? "list.eyeHide" : "list.eyeShow");
            if (onEdit(x)) return Texts.t("list.editHint");
            int tg = tag(r.entry());
            String usage = tg == 1 ? "<br><i>" + Texts.t("list.unusedHint") + "</i>"
                    : tg == 2 ? "<br><i>" + Texts.t("list.otherDimHint", escape(usageText.apply(r.entry()))) + "</i>" : "";
            if (filtered(r.entry())) return "<html><b>" + escape(r.entry().name) + "</b> \u00b7 " + Texts.t("list.filteredHint") + usage + "</html>";
            RegionCatalog.Entry en = r.entry();
            return "<html><b>" + escape(en.name) + "</b> (" + escape(en.id) + ") \u00b7 " + Texts.t("list.chunks", en.chunkCount)
                    + (en.spawns.isEmpty() ? "" : " \u00b7 " + Texts.t("list.creatures", en.spawns.size()))
                    + usage + "<br>" + Texts.t("list.brushHint") + "</html>";
        }

        private String escape(String s) {
            return s.replace("&", "&amp;").replace("<", "&lt;");
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(200, Math.max(H, list.size() * H + 4));
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = Icons.smooth(g0);
            g.setColor(Theme.PANEL);
            g.fillRect(0, 0, getWidth(), getHeight());
            FontMetrics fm = g.getFontMetrics(Theme.font);
            if (list.isEmpty()) {
                g.setFont(Theme.font);
                g.setColor(Theme.TEXT_FAINT);
                g.drawString(Texts.t("list.empty"), 14, 18);
            }
            for (int i = 0; i < list.size(); i++) {
                Row r = list.get(i);
                int y = i * H;
                boolean isBrush = !r.isGroup() && r.entry() == brush;
                if (isBrush) {
                    g.setColor(Theme.ACCENT_DIM);
                    g.fillRect(0, y, getWidth(), H);
                    g.setColor(Theme.ACCENT);
                    g.fillRect(0, y, 3, H);
                } else if (i == hover) {
                    g.setColor(Theme.HOVER);
                    g.fillRect(0, y, getWidth(), H);
                }
                int base = y + (H + fm.getAscent() - fm.getDescent()) / 2;
                if (r.isGroup()) {
                    Icons.arrow(g, 7, y + 7, !catalog.isFolded(kind, r.group()), Theme.TEXT_DIM);
                    Icons.eye(g, 23, y + 5, groupVisible(r), Theme.TEXT_DIM);
                    g.setFont(Theme.fontBold);
                    g.setColor(Theme.TEXT);
                    String name = r.group() == null ? Texts.t("list.ungrouped") : r.group();
                    String shownName = fit(g, name, getWidth() - 90);
                    g.drawString(shownName, 46, base);
                    if (filter.hasGroup(kind, r.group())) Icons.funnel(g, 46 + g.getFontMetrics().stringWidth(shownName) + 6, y + 7, Theme.ACCENT);
                    g.setFont(Theme.fontSmall);
                    g.setColor(Theme.TEXT_FAINT);
                    String n = String.valueOf(r.members().size());
                    g.drawString(n, getWidth() - 12 - g.getFontMetrics().stringWidth(n), base);
                } else {
                    RegionCatalog.Entry e = r.entry();
                    Color eyeC = e.visible ? Theme.TEXT : Theme.TEXT_FAINT;
                    Icons.eye(g, 27, y + 5, e.visible, eyeC);
                    Icons.swatch(g, 49, y + 7, 12, e.colour, e.kind == RegionCatalog.Kind.SUBREGION, Math.max(0, e.pattern), !e.visible);
                    int bx0 = getWidth() - EDIT_W - 8;
                    // usage tag before Editar: "sin usar" (nowhere) or, fainter, "otra dim." (not in this dimension)
                    int tag = tag(e), tagW = 0;
                    if (tag != 0) {
                        g.setFont(Theme.fontSmall);
                        FontMetrics tf = g.getFontMetrics();
                        String tt = Texts.t(tag == 1 ? "list.tagUnused" : "list.tagOtherDim");
                        tagW = tf.stringWidth(tt) + 12;
                        int tx = bx0 - 6 - tagW, th = H - 11;
                        g.setColor(tag == 1 ? Theme.TEXT_FAINT : Theme.BORDER);
                        g.drawRoundRect(tx, y + 5, tagW, th, th, th);
                        // two greys (Jordi): "sin usar" in the dim text grey; "otra dim." halfway to the faint grey, so it
                        // stays easy to read but quieter
                        g.setColor(tag == 1 ? Theme.TEXT_DIM : mix(Theme.TEXT_DIM, Theme.TEXT_FAINT));
                        g.drawString(tt, tx + 6, y + 5 + (th + tf.getAscent() - tf.getDescent()) / 2);
                        tagW += 6;
                    }
                    java.awt.Font nameFont = isBrush ? Theme.fontBold : Theme.font;
                    g.setFont(tag == 1 ? nameFont.deriveFont(java.awt.Font.ITALIC) : nameFont);
                    g.setColor(e.visible ? Theme.TEXT : Theme.TEXT_DIM);
                    // the name gets all the room up to the tag (or Editar), minus the funnel when filtered
                    String label = fit(g, e.name, bx0 - 8 - tagW - 68 - (filtered(e) ? 18 : 0));
                    g.drawString(label, 68, base);
                    int after = 68 + g.getFontMetrics().stringWidth(label) + 6;
                    if (filtered(e)) Icons.funnel(g, after, y + 7, Theme.ACCENT); // in the map filter
                    int bx = getWidth() - EDIT_W - 8;
                    boolean editHover = i == hover;
                    g.setColor(editHover ? Theme.TEXT_DIM : Theme.BORDER);
                    g.drawRoundRect(bx, y + 4, EDIT_W, H - 9, 6, 6);
                    g.setFont(Theme.fontSmall);
                    g.setColor(editHover ? Theme.TEXT : Theme.TEXT_DIM);
                    String ed = Texts.t("list.edit");
                    FontMetrics sm = g.getFontMetrics();
                    g.drawString(ed, bx + (EDIT_W - sm.stringWidth(ed)) / 2, y + 4 + (H - 9 + sm.getAscent() - sm.getDescent()) / 2);
                }
            }
            g.dispose();
        }

        private static Color mix(Color a, Color b) {
            return new Color((a.getRed() + b.getRed()) / 2, (a.getGreen() + b.getGreen()) / 2, (a.getBlue() + b.getBlue()) / 2);
        }

        private String fit(Graphics2D g, String s, int max) {
            FontMetrics fm = g.getFontMetrics();
            if (fm.stringWidth(s) <= max) return s;
            while (s.length() > 1 && fm.stringWidth(s + "\u2026") > max) s = s.substring(0, s.length() - 1);
            return s + "\u2026";
        }

        @Override public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
        @Override public int getScrollableUnitIncrement(Rectangle r, int o, int d) { return H; }
        @Override public int getScrollableBlockIncrement(Rectangle r, int o, int d) { return r.height - H; }
        @Override public boolean getScrollableTracksViewportWidth() { return true; }
        @Override public boolean getScrollableTracksViewportHeight() { return false; }
    }
}
