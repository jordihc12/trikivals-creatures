package com.jordi.trikivalscreatures.regiontool.ui;

import com.jordi.trikivalscreatures.regiontool.data.RegionCatalog;
import com.jordi.trikivalscreatures.regiontool.data.SpawnResolver;
import com.jordi.trikivalscreatures.regiontool.world.ChunkDetails;
import com.jordi.trikivalscreatures.regiontool.world.ChunkTags;
import com.jordi.trikivalscreatures.regiontool.world.DimensionIndex;

import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.Scrollable;
import javax.swing.SwingWorker;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * The right bar. Empty with no selection. One chunk: its extended data (position, block range,
 * region file, status, times, data version, surface block and biome) + region + subregions.
 * Several chunks: per chunk its position + region + subregions, separated by lines.
 * Step 4: "Aparece aqui" (decision 22): the creatures that spawn in the chunk, resolved like the mod does
 * ({@link SpawnResolver}), from the lists (unsaved edits included). Several chunks: one short line per chunk.
 */
public final class SelectedChunkPanel extends JPanel {

    private static final int MAX_LISTED = 200;

    private final Content content = new Content();
    private com.jordi.trikivalscreatures.regiontool.edit.WorldModel model;
    private String dim;
    private DimensionIndex index;
    private RegionCatalog catalog;
    private Set<Long> selection = Set.of();
    private SwingWorker<ChunkDetails, Void> detailsJob;

    public SelectedChunkPanel() {
        super(new BorderLayout());
        setBackground(Theme.PANEL);
        setBorder(BorderFactory.createMatteBorder(0, 1, 0, 0, Theme.BORDER));
        JScrollPane sp = new JScrollPane(content, JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED, JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        sp.getViewport().setBackground(Theme.PANEL);
        sp.getVerticalScrollBar().setUnitIncrement(16);
        sp.getVerticalScrollBar().setPreferredSize(new Dimension(10, 0));
        add(sp, BorderLayout.CENTER);
        setPreferredSize(new Dimension(310, 100));
    }

    public void setWorld(com.jordi.trikivalscreatures.regiontool.edit.WorldModel m, String dimension) {
        model = m;
        dim = dimension;
        index = m == null || dimension == null ? null : m.indexes.get(dimension);
        catalog = m == null ? null : m.catalog;
        show(Set.of());
    }

    /** Shows the current selection again (after the region data changed). */
    public void refresh() {
        show(selection);
    }

    public void applyTexts() {
        show(selection);
    }

    public void show(Set<Long> sel) {
        selection = sel;
        if (detailsJob != null) detailsJob.cancel(true);
        content.removeAll();
        if (index != null && !sel.isEmpty()) {
            if (sel.size() == 1) single(sel.iterator().next());
            else many(sel);
        }
        content.revalidate();
        content.repaint();
    }

    private void single(long key) {
        int x = DimensionIndex.keyX(key), z = DimensionIndex.keyZ(key);
        DimensionIndex.ChunkInfo info = index.chunks.get(key);
        content.add(title(Texts.t("chunk.title", String.valueOf(x), String.valueOf(z))));
        int dx = info != null ? info.dataX() : x, dz = info != null ? info.dataZ() : z;
        content.add(field(Texts.t("chunk.position"), Texts.t("chunk.positionValue", String.valueOf(dx), String.valueOf(dz))));
        String dimKey = index.dimension.textKey();
        content.add(field(Texts.t("chunk.dimension"), dimKey != null ? Texts.t(dimKey) : index.dimension.id()));
        if (info != null) {
            content.add(field(Texts.t("chunk.status"), info.status() == null ? Texts.t("chunk.none") : stripNs(info.status())));
            content.add(field(Texts.t("chunk.inhabited"), Texts.t("time.ticks", info.inhabitedTime(), duration(info.inhabitedTime()))));
            content.add(field(Texts.t("chunk.lastUpdate"), String.valueOf(info.lastUpdate())));
            content.add(field(Texts.t("chunk.dataVersion"), String.valueOf(info.dataVersion())));
        }
        String broken = index.unreadable.get(key);
        if (broken != null) content.add(field("", Texts.t("chunk.unreadable", broken), Theme.ERROR));
        JLabel surface = new JLabel(" ");
        JLabel biome = new JLabel(" ");
        content.add(field(Texts.t("chunk.surface"), surface));
        content.add(field(Texts.t("chunk.biome"), biome));
        sections(model.tags(dim, key));
        spawns(model.tags(dim, key));
        detailsJob = new SwingWorker<>() {
            @Override
            protected ChunkDetails doInBackground() throws Exception {
                return ChunkDetails.read(index, x, z);
            }

            @Override
            protected void done() {
                if (isCancelled()) return;
                try {
                    ChunkDetails d = get();
                    surface.setText(d == null || d.surfaceBlock() == null ? Texts.t("chunk.none") : stripNs(d.surfaceBlock()) + " (y " + d.surfaceY() + ")");
                    biome.setText(d == null || d.biome() == null ? Texts.t("chunk.none") : stripNs(d.biome()));
                } catch (Exception e) {
                    surface.setText(Texts.t("chunk.none"));
                    biome.setText(Texts.t("chunk.none"));
                }
            }
        };
        detailsJob.execute();
    }

    private void many(Set<Long> sel) {
        content.add(title(Texts.t("chunk.many", sel.size())));
        List<Long> keys = new ArrayList<>(sel);
        // x first, then z: 0,0 / 0,1 / 0,2 / ... / 1,0 / 1,1 (Jordi, 2026-12-13)
        keys.sort((a, b) -> {
            int xa = DimensionIndex.keyX(a), xb = DimensionIndex.keyX(b);
            return xa != xb ? Integer.compare(xa, xb) : Integer.compare(DimensionIndex.keyZ(a), DimensionIndex.keyZ(b));
        });
        int n = 0;
        for (long k : keys) {
            if (n++ >= MAX_LISTED) {
                content.add(separator());
                content.add(field("", Texts.t("chunk.more", keys.size() - MAX_LISTED), Theme.TEXT_DIM));
                break;
            }
            content.add(separator());
            JLabel pos = new JLabel(Texts.t("chunk.title", String.valueOf(DimensionIndex.keyX(k)), String.valueOf(DimensionIndex.keyZ(k))));
            pos.setFont(Theme.fontBold);
            pos.setForeground(Theme.TEXT);
            pos.setBorder(BorderFactory.createEmptyBorder(6, 14, 2, 14));
            content.add(left(pos));
            compactTags(model.tags(dim, k));
            compactSpawns(model.tags(dim, k));
        }
    }

    /** "Aparece aqui": each creature with a matching entry, land first, then water. */
    private void spawns(ChunkTags t) {
        content.add(sectionHeader(Texts.t("spawns.title")));
        List<SpawnResolver.Result> all = SpawnResolver.resolve(catalog, model.creatures, t);
        if (all.isEmpty()) {
            JLabel none = new JLabel(Texts.t(t.isEmpty() ? "spawns.noRegion" : "spawns.none"));
            none.setForeground(Theme.TEXT_FAINT);
            content.add(entry(none));
        }
        for (boolean water : new boolean[]{false, true}) {
            List<SpawnResolver.Result> part = all.stream().filter(r -> r.water() == water).toList();
            if (part.isEmpty()) continue;
            JLabel g = new JLabel(Texts.t(water ? "spawns.water" : "spawns.land"));
            g.setFont(Theme.fontSmall);
            g.setForeground(Theme.TEXT_DIM);
            g.setBorder(BorderFactory.createEmptyBorder(4, 24, 1, 14));
            content.add(left(g));
            for (SpawnResolver.Result r : part) creature(r);
        }
        if (!model.creatures.present) {
            content.add(note(Texts.t("spawns.noFile")));
        }
        content.add(note(Texts.t("spawns.note")));
    }

    /** One creature: name + weight, then group and variants, the entry that counts and the ones that lose. */
    private void creature(SpawnResolver.Result r) {
        String name = creatureName(r);
        JLabel head = new JLabel(r.spawns() ? Texts.t("spawns.weight", name, r.weight()) : Texts.t("spawns.blocked", name));
        head.setFont(Theme.fontBold);
        head.setForeground(r.spawns() ? Theme.TEXT : Theme.TEXT_DIM);
        head.setName("spawn-" + r.creature());
        head.setBorder(BorderFactory.createEmptyBorder(4, 34, 1, 14));
        content.add(left(head));
        if (r.spawns()) {
            String group = r.minGroup() == r.maxGroup() ? String.valueOf(r.minGroup()) : r.minGroup() + "\u2013" + r.maxGroup();
            String g = Texts.t(r.defaultGroup() ? "spawns.groupDefault" : "spawns.group", group);
            String v = r.variants().isEmpty() ? Texts.t("spawns.biomeRule") : String.join(", ", r.variants());
            content.add(detail(g + "  \u00b7  " + Texts.t("spawns.variants", v), Theme.TEXT));
        }
        content.add(detail(Texts.t("spawns.by", matchText(r.winner())), Theme.TEXT_DIM));
        for (SpawnResolver.Match m : r.others()) {
            content.add(detail(Texts.t("spawns.loses", matchText(m), m.row().weight()), Theme.TEXT_FAINT));
        }
    }

    /** "sub-region Nido de Pejelagartos" / "region Mallorca". */
    private static String matchText(SpawnResolver.Match m) {
        return Texts.t(m.entry().kind == RegionCatalog.Kind.REGION ? "spawns.region" : "spawns.subregion", m.entry().name);
    }

    private String creatureName(SpawnResolver.Result r) {
        if (r.info() != null) return r.info().name(Texts.language());
        String id = r.creature();
        return id.contains(":") ? id.substring(id.indexOf(':') + 1) : id;
    }

    /** Several chunks: "Aparece: Pejelagarto 50 \u00b7 DracoPez 6" (0 = blocked), or the empty mark. */
    private void compactSpawns(ChunkTags t) {
        List<SpawnResolver.Result> all = SpawnResolver.resolve(catalog, model.creatures, t);
        if (all.isEmpty()) {
            content.add(field(Texts.t("spawns.short"), (JLabel) null));
            return;
        }
        StringBuilder b = new StringBuilder();
        for (SpawnResolver.Result r : all) {
            if (b.length() > 0) b.append("  \u00b7  ");
            b.append(creatureName(r)).append(' ').append(r.weight());
        }
        JLabel v = new JLabel(b.toString());
        v.setForeground(Theme.TEXT);
        content.add(field(Texts.t("spawns.short"), v));
    }

    private static Component detail(String text, Color colour) {
        JLabel l = new JLabel(text);
        l.setFont(Theme.fontSmall);
        l.setForeground(colour);
        l.setBorder(BorderFactory.createEmptyBorder(1, 34, 1, 14));
        return left(l);
    }

    /** A small wrapped note under a section. */
    private static Component note(String text) {
        JLabel l = new JLabel("<html><div style='width:" + Math.round(215 * Theme.scale()) + "px'>" + text + "</div></html>");
        l.setFont(Theme.fontSmall);
        l.setForeground(Theme.TEXT_FAINT);
        l.setBorder(BorderFactory.createEmptyBorder(8, 24, 4, 14));
        return left(l);
    }

    /** One chunk: a "Region" section and a "Subregions" section, each with its own header line. */
    private void sections(ChunkTags t) {
        content.add(sectionHeader(Texts.t("chunk.region")));
        content.add(entry(t.region() == null ? null : label(RegionCatalog.Kind.REGION, t.region())));
        content.add(sectionHeader(t.subregions().isEmpty() ? Texts.t("chunk.subregions")
                : Texts.t("chunk.subregionsCount", t.subregions().size())));
        if (t.subregions().isEmpty()) content.add(entry(null));
        for (String s : t.subregions()) content.add(entry(label(RegionCatalog.Kind.SUBREGION, s)));
    }

    /** Several chunks: name/value rows; region and subregions told apart by their sample icons and a gap. */
    private void compactTags(ChunkTags t) {
        content.add(field(Texts.t("chunk.region"), t.region() == null ? null : label(RegionCatalog.Kind.REGION, t.region())));
        content.add(javax.swing.Box.createVerticalStrut(3));
        if (t.subregions().isEmpty()) {
            content.add(field(Texts.t("chunk.subregions"), (JLabel) null));
        } else {
            boolean first = true;
            for (String s : t.subregions()) {
                content.add(field(first ? Texts.t("chunk.subregions") : "", label(RegionCatalog.Kind.SUBREGION, s)));
                first = false;
            }
        }
    }

    private JLabel label(RegionCatalog.Kind kind, String id) {
        RegionCatalog.Entry e = catalog == null ? null : catalog.get(kind, id);
        String text = e == null || e.name.equals(id) ? id : e.name + "  (" + id + ")";
        JLabel l = new JLabel(text);
        if (e != null) l.setIcon(Icons.swatchIcon(e.colour, kind == RegionCatalog.Kind.SUBREGION, Math.max(0, e.pattern)));
        l.setIconTextGap(8);
        l.setForeground(Theme.TEXT);
        return l;
    }

    /** Small section title with a line running to the right edge. */
    private static Component sectionHeader(String text) {
        JPanel p = new JPanel(new BorderLayout(8, 0));
        p.setOpaque(false);
        p.setBorder(BorderFactory.createEmptyBorder(12, 14, 4, 14));
        JLabel l = new JLabel(text);
        l.setFont(Theme.fontBold.deriveFont(Theme.size(11.5f)));
        l.setForeground(Theme.ACCENT);
        p.add(l, BorderLayout.WEST);
        JPanel line = new JPanel() {
            @Override
            protected void paintComponent(java.awt.Graphics g) {
                g.setColor(Theme.BORDER);
                g.fillRect(0, getHeight() / 2, getWidth(), 1);
            }
        };
        line.setOpaque(false);
        p.add(line, BorderLayout.CENTER);
        p.setAlignmentX(LEFT_ALIGNMENT);
        p.setMaximumSize(new Dimension(Integer.MAX_VALUE, p.getPreferredSize().height));
        return p;
    }

    /** An indented entry under a section header; null shows the empty mark. */
    private static Component entry(JLabel value) {
        if (value == null) {
            value = new JLabel(Texts.t("chunk.none"));
            value.setForeground(Theme.TEXT_FAINT);
        }
        value.setBorder(BorderFactory.createEmptyBorder(3, 24, 3, 14));
        return left(value);
    }

    private static String stripNs(String id) {
        return id.startsWith("minecraft:") ? id.substring(10) : id;
    }

    private static String duration(long ticks) {
        long s = ticks / 20, h = s / 3600, m = (s % 3600) / 60;
        return h > 0 ? h + " h " + m + " min" : m + " min " + (s % 60) + " s";
    }

    private static Component title(String text) {
        JLabel l = new JLabel(text);
        l.setFont(Theme.fontTitle);
        l.setForeground(Theme.TEXT);
        l.setBorder(BorderFactory.createEmptyBorder(12, 14, 8, 14));
        return left(l);
    }

    private static Component field(String name, String value) {
        return field(name, value, Theme.TEXT);
    }

    private static Component field(String name, String value, Color colour) {
        JLabel v = new JLabel(value);
        v.setForeground(colour);
        return field(name, v);
    }

    /** A "name: value" row; a null value shows the empty mark. */
    private static Component field(String name, JLabel value) {
        JPanel row = new JPanel(new BorderLayout(8, 0));
        row.setOpaque(false);
        row.setBorder(BorderFactory.createEmptyBorder(2, 14, 2, 14));
        JLabel n = new JLabel(name);
        n.setForeground(Theme.TEXT_DIM);
        n.setFont(Theme.fontSmall);
        n.setPreferredSize(new Dimension(118, n.getPreferredSize().height));
        n.setVerticalAlignment(JLabel.TOP);
        row.add(n, BorderLayout.WEST);
        if (value == null) {
            value = new JLabel(Texts.t("chunk.none"));
            value.setForeground(Theme.TEXT_FAINT);
        } else if (value.getForeground() == null || value.getForeground() instanceof javax.swing.plaf.UIResource) {
            value.setForeground(Theme.TEXT);
        }
        row.add(value, BorderLayout.CENTER);
        row.setAlignmentX(LEFT_ALIGNMENT);
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, row.getPreferredSize().height));
        return row;
    }

    /**
     * A 1-pixel line between chunks. Painted by hand (not JSeparator), so it never disappears with Windows
     * display scaling (125 %, 150 %), which dropped every other line.
     */
    private static Component separator() {
        JPanel p = new JPanel() {
            @Override
            protected void paintComponent(java.awt.Graphics g) {
                g.setColor(Theme.BORDER);
                g.fillRect(10, getHeight() / 2, getWidth() - 20, 1);
            }
        };
        p.setOpaque(false);
        p.setPreferredSize(new Dimension(10, 11));
        p.setAlignmentX(LEFT_ALIGNMENT);
        p.setMaximumSize(new Dimension(Integer.MAX_VALUE, 11));
        return p;
    }

    private static Component left(JComponent c) {
        c.setAlignmentX(LEFT_ALIGNMENT);
        c.setMaximumSize(new Dimension(Integer.MAX_VALUE, c.getPreferredSize().height));
        return c;
    }

    /** Vertical list that follows the scroll box's width. */
    private static final class Content extends JPanel implements Scrollable {
        Content() {
            setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
            setBackground(Theme.PANEL);
        }

        @Override public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
        @Override public int getScrollableUnitIncrement(Rectangle r, int o, int d) { return 16; }
        @Override public int getScrollableBlockIncrement(Rectangle r, int o, int d) { return r.height - 16; }
        @Override public boolean getScrollableTracksViewportWidth() { return true; }
        @Override public boolean getScrollableTracksViewportHeight() { return false; }
    }
}
