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
            RegionCatalog.Entry en = r.entry();
            return "<html><b>" + escape(en.name) + "</b> (" + escape(en.id) + ") \u00b7 " + Texts.t("list.chunks", en.chunkCount)
                    + (en.spawns.isEmpty() ? "" : " \u00b7 " + Texts.t("list.creatures", en.spawns.size()))
                    + "<br>" + Texts.t("list.brushHint") + "</html>";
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
                    g.drawString(fit(g, name, getWidth() - 90), 46, base);
                    g.setFont(Theme.fontSmall);
                    g.setColor(Theme.TEXT_FAINT);
                    String n = String.valueOf(r.members().size());
                    g.drawString(n, getWidth() - 12 - g.getFontMetrics().stringWidth(n), base);
                } else {
                    RegionCatalog.Entry e = r.entry();
                    Color eyeC = e.visible ? Theme.TEXT : Theme.TEXT_FAINT;
                    Icons.eye(g, 27, y + 5, e.visible, eyeC);
                    Icons.swatch(g, 49, y + 7, 12, e.colour, e.kind == RegionCatalog.Kind.SUBREGION, !e.visible);
                    g.setFont(isBrush ? Theme.fontBold : Theme.font);
                    g.setColor(e.visible ? Theme.TEXT : Theme.TEXT_DIM);
                    String label = fit(g, e.name, getWidth() - 68 - EDIT_W - 34);
                    g.drawString(label, 68, base);
                    if (e.chunkCount == 0) {
                        // not painted anywhere yet: small hollow dot
                        g.setColor(Theme.TEXT_FAINT);
                        g.drawOval(68 + g.getFontMetrics().stringWidth(label) + 6, y + H / 2 - 3, 6, 6);
                    }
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
