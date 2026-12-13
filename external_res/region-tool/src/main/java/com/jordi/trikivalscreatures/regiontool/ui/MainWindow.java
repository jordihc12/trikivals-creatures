package com.jordi.trikivalscreatures.regiontool.ui;

import com.jordi.trikivalscreatures.regiontool.data.DatapackRegions;
import com.jordi.trikivalscreatures.regiontool.data.RegionCatalog;
import com.jordi.trikivalscreatures.regiontool.data.Settings;
import com.jordi.trikivalscreatures.regiontool.world.ChunkTags;
import com.jordi.trikivalscreatures.regiontool.world.Dimension;
import com.jordi.trikivalscreatures.regiontool.world.DimensionIndex;
import com.jordi.trikivalscreatures.regiontool.world.WorldSave;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JSplitPane;
import javax.swing.JToggleButton;
import javax.swing.SwingWorker;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The main window (design: claude/region-tool.md, "UI"): top bar, region lists on the left, map in
 * the centre, selected chunk on the right, status bar at the bottom. Step 1: read-only viewer.
 */
public final class MainWindow extends JFrame {

    private final Settings settings;
    private final MapPanel map = new MapPanel();
    private final RegionListPanel regionList = new RegionListPanel(RegionCatalog.Kind.REGION);
    private final RegionListPanel subregionList = new RegionListPanel(RegionCatalog.Kind.SUBREGION);
    private final SelectedChunkPanel chunkPanel = new SelectedChunkPanel();
    private final JSplitPane leftBar;

    private final JToggleButton toggleLeft = new JToggleButton(Icons.sidebar(true));
    private final JToggleButton toggleRight = new JToggleButton(Icons.sidebar(false));
    private final JButton openButton = new JButton(Icons.folder());
    private final JLabel worldLabel = new JLabel();
    private final JLabel dimensionLabel = new JLabel();
    private final JComboBox<Dimension> dimensionBox = new JComboBox<>();
    private final JLabel languageLabel = new JLabel();
    private final JComboBox<String> languageBox = new JComboBox<>(Texts.LANGUAGES);
    private final JLabel status = new JLabel();
    private final JLabel zoomLabel = new JLabel();

    private WorldSave world;
    private final Map<String, DimensionIndex> indexes = new LinkedHashMap<>();
    private RegionCatalog catalog;
    private String statusKey = "status.ready";
    private Object[] statusArgs = {};
    private boolean switching;

    public MainWindow(Settings settings) {
        this.settings = settings;
        setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
        getContentPane().setBackground(Theme.BG);
        setLayout(new BorderLayout());

        add(toolbar(), BorderLayout.NORTH);

        leftBar = new JSplitPane(JSplitPane.VERTICAL_SPLIT, regionList, subregionList);
        leftBar.setUI(new javax.swing.plaf.basic.BasicSplitPaneUI() {
            @Override
            public javax.swing.plaf.basic.BasicSplitPaneDivider createDefaultDivider() {
                return new javax.swing.plaf.basic.BasicSplitPaneDivider(this) {
                    @Override
                    public void paint(java.awt.Graphics g) {
                        g.setColor(Theme.BORDER);
                        g.fillRect(0, 0, getWidth(), getHeight());
                    }
                };
            }
        });
        leftBar.setResizeWeight(0.5);
        leftBar.setDividerSize(5);
        leftBar.setBorder(BorderFactory.createMatteBorder(0, 0, 0, 1, Theme.BORDER));
        leftBar.setPreferredSize(new java.awt.Dimension(270, 100));
        leftBar.setContinuousLayout(true);

        JPanel centre = new JPanel(new BorderLayout());
        centre.add(leftBar, BorderLayout.WEST);
        centre.add(map, BorderLayout.CENTER);
        centre.add(chunkPanel, BorderLayout.EAST);
        add(centre, BorderLayout.CENTER);

        JPanel statusBar = new JPanel(new BorderLayout());
        statusBar.setBackground(Theme.BG);
        statusBar.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, Theme.BORDER),
                BorderFactory.createEmptyBorder(4, 10, 4, 10)));
        status.setForeground(Theme.TEXT_DIM);
        status.setFont(Theme.fontSmall);
        zoomLabel.setForeground(Theme.TEXT_DIM);
        zoomLabel.setFont(Theme.fontSmall);
        statusBar.add(status, BorderLayout.CENTER);
        statusBar.add(zoomLabel, BorderLayout.EAST);
        add(statusBar, BorderLayout.SOUTH);

        map.setOnSelection(chunkPanel::show);
        map.setOnHover(this::hover);
        map.setOnZoom(() -> zoomLabel.setText(Texts.t("status.zoom", map.zoomLabel())));
        regionList.setOnVisibility(map::refreshOverlay);
        subregionList.setOnVisibility(map::refreshOverlay);

        toggleLeft.setSelected(settings.leftBarVisible);
        toggleRight.setSelected(settings.rightBarVisible);
        leftBar.setVisible(settings.leftBarVisible);
        chunkPanel.setVisible(settings.rightBarVisible);

        applyTexts();
        setSize(1400, 860);
        setLocationRelativeTo(null);
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosed(WindowEvent e) {
                settings.save();
                System.exit(0);
            }
        });
    }

    private JPanel toolbar() {
        JPanel bar = new JPanel();
        bar.setLayout(new javax.swing.BoxLayout(bar, javax.swing.BoxLayout.X_AXIS));
        bar.setBackground(Theme.BG);
        bar.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.BORDER),
                BorderFactory.createEmptyBorder(6, 8, 6, 8)));
        toggleLeft.addActionListener(e -> {
            settings.leftBarVisible = toggleLeft.isSelected();
            leftBar.setVisible(settings.leftBarVisible);
            revalidate();
        });
        toggleRight.addActionListener(e -> {
            settings.rightBarVisible = toggleRight.isSelected();
            chunkPanel.setVisible(settings.rightBarVisible);
            revalidate();
        });
        openButton.addActionListener(e -> chooseWorld());
        worldLabel.setForeground(Theme.TEXT);
        worldLabel.setFont(Theme.fontBold);
        dimensionLabel.setForeground(Theme.TEXT_DIM);
        languageLabel.setForeground(Theme.TEXT_DIM);
        dimensionBox.setRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> list, Object value, int index, boolean sel, boolean focus) {
                super.getListCellRendererComponent(list, value, index, sel, focus);
                if (value instanceof Dimension d) {
                    String key = d.textKey();
                    DimensionIndex di = indexes.get(d.id());
                    setText((key != null ? Texts.t(key) : d.id()) + (di != null ? "  \u00b7  " + di.chunks.size() : ""));
                }
                return this;
            }
        });
        dimensionBox.addActionListener(e -> {
            if (!switching && dimensionBox.getSelectedItem() instanceof Dimension d) showDimension(d, false);
        });
        dimensionBox.setPreferredSize(new java.awt.Dimension(210, 28));
        dimensionBox.setMaximumSize(new java.awt.Dimension(210, 28));
        languageBox.setRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> list, Object value, int index, boolean sel, boolean focus) {
                super.getListCellRendererComponent(list, value, index, sel, focus);
                setText("es".equals(value) ? "Espa\u00f1ol" : "English");
                return this;
            }
        });
        languageBox.setSelectedItem(Texts.language());
        languageBox.addActionListener(e -> {
            String lang = (String) languageBox.getSelectedItem();
            if (lang == null || lang.equals(Texts.language())) return;
            settings.language = lang;
            settings.save();
            Texts.load(lang);
            applyTexts();
        });
        languageBox.setPreferredSize(new java.awt.Dimension(110, 28));
        languageBox.setMaximumSize(new java.awt.Dimension(110, 28));

        bar.add(toggleLeft);
        bar.add(Box.createHorizontalStrut(10));
        bar.add(openButton);
        bar.add(Box.createHorizontalStrut(10));
        bar.add(worldLabel);
        bar.add(Box.createHorizontalStrut(18));
        bar.add(dimensionLabel);
        bar.add(Box.createHorizontalStrut(6));
        bar.add(dimensionBox);
        bar.add(Box.createHorizontalGlue());
        bar.add(languageLabel);
        bar.add(Box.createHorizontalStrut(6));
        bar.add(languageBox);
        bar.add(Box.createHorizontalStrut(10));
        bar.add(toggleRight);
        for (Component c : new Component[]{toggleLeft, toggleRight}) ((JToggleButton) c).setBorder(BorderFactory.createEmptyBorder(4, 6, 4, 6));
        return bar;
    }

    private void applyTexts() {
        setTitle(Texts.t("app.title") + (world != null ? " \u2014 " + world.name : ""));
        openButton.setText(Texts.t("toolbar.open"));
        worldLabel.setText(world != null ? world.name : Texts.t("toolbar.noWorld"));
        dimensionLabel.setText(Texts.t("toolbar.dimension"));
        languageLabel.setText(Texts.t("toolbar.language"));
        toggleLeft.setToolTipText(Texts.t("toolbar.toggleLeft"));
        toggleRight.setToolTipText(Texts.t("toolbar.toggleRight"));
        regionList.applyTexts();
        subregionList.applyTexts();
        chunkPanel.applyTexts();
        dimensionBox.repaint();
        zoomLabel.setText(world == null ? "" : Texts.t("status.zoom", map.zoomLabel()));
        setStatus(statusKey, statusArgs);
    }

    private void setStatus(String key, Object... args) {
        statusKey = key;
        statusArgs = args;
        status.setText(Texts.t(key, args));
    }

    private void hover(long[] block) {
        if (block == null || world == null) {
            setStatus(statusKey, statusArgs);
            return;
        }
        int cx = (int) Math.floorDiv(block[0], 16), cz = (int) Math.floorDiv(block[1], 16);
        Dimension d = (Dimension) dimensionBox.getSelectedItem();
        DimensionIndex idx = d == null ? null : indexes.get(d.id());
        String where;
        if (idx == null || idx.chunk(cx, cz) == null) {
            where = Texts.t("status.noChunk");
        } else {
            ChunkTags t = idx.tagsAt(cx, cz);
            StringBuilder b = new StringBuilder("r." + Math.floorDiv(cx, 32) + "." + Math.floorDiv(cz, 32) + ".mca");
            if (t.region() != null) b.append(" \u00b7 ").append(name(RegionCatalog.Kind.REGION, t.region()));
            for (String s : t.subregions()) b.append(" \u00b7 ").append(name(RegionCatalog.Kind.SUBREGION, s));
            where = b.toString();
        }
        status.setText(Texts.t("status.cursor", String.valueOf(block[0]), String.valueOf(block[1]), String.valueOf(cx), String.valueOf(cz), where));
    }

    private String name(RegionCatalog.Kind k, String id) {
        RegionCatalog.Entry e = catalog == null ? null : catalog.get(k, id);
        return e == null ? id : e.name;
    }

    private void chooseWorld() {
        JFileChooser fc = new JFileChooser();
        fc.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        fc.setDialogTitle(Texts.t("open.title"));
        File start = null;
        if (!settings.recentWorlds.isEmpty()) start = new File(settings.recentWorlds.get(0)).getParentFile();
        if (start == null || !start.isDirectory()) {
            String appData = System.getenv("APPDATA");
            File saves = new File(appData != null ? appData : System.getProperty("user.home"), ".minecraft/saves");
            if (saves.isDirectory()) start = saves;
        }
        if (start != null) fc.setCurrentDirectory(start);
        if (fc.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) openWorld(fc.getSelectedFile().toPath());
    }

    /** Opens a save: scans every dimension in the background, then shows the Overworld (or the first one). */
    public void openWorld(Path folder) {
        if (!WorldSave.isSave(folder)) {
            JOptionPane.showMessageDialog(this, Texts.t("error.notWorld"), Texts.t("error.title"), JOptionPane.ERROR_MESSAGE);
            return;
        }
        openButton.setEnabled(false);
        new SwingWorker<Map<String, DimensionIndex>, Object[]>() {
            WorldSave save;
            DatapackRegions names;

            @Override
            protected Map<String, DimensionIndex> doInBackground() throws Exception {
                save = WorldSave.open(folder);
                names = DatapackRegions.read(folder);
                Map<String, DimensionIndex> out = new LinkedHashMap<>();
                for (Dimension d : save.dimensions) {
                    int total = DimensionIndex.listRegionFiles(d).size();
                    String label = d.textKey() != null ? Texts.t(d.textKey()) : d.id();
                    publish(new Object[]{label, 0, total});
                    out.put(d.id(), DimensionIndex.scan(d, done -> publish(new Object[]{label, done, total})));
                }
                return out;
            }

            @Override
            protected void process(List<Object[]> chunks) {
                Object[] last = chunks.get(chunks.size() - 1);
                setStatus("status.scanning", last);
            }

            @Override
            protected void done() {
                openButton.setEnabled(true);
                try {
                    Map<String, DimensionIndex> result = get();
                    world = save;
                    indexes.clear();
                    indexes.putAll(result);
                    catalog = RegionCatalog.fromWorld(indexes.values(), names);
                    regionList.setCatalog(catalog);
                    subregionList.setCatalog(catalog);
                    settings.addRecent(folder);
                    settings.save();
                    switching = true;
                    dimensionBox.removeAllItems();
                    for (Dimension d : world.dimensions) dimensionBox.addItem(d);
                    switching = false;
                    int chunks = 0, tagged = 0;
                    for (DimensionIndex di : indexes.values()) {
                        chunks += di.chunks.size();
                        for (DimensionIndex.ChunkInfo c : di.chunks.values()) if (!c.tags().isEmpty()) tagged++;
                    }
                    setStatus("status.loaded", world.name, chunks, indexes.size(), tagged);
                    applyTexts();
                    if (dimensionBox.getItemCount() > 0) {
                        dimensionBox.setSelectedIndex(0);
                        showDimension((Dimension) dimensionBox.getSelectedItem(), false);
                    }
                    for (String w : names.warnings) System.err.println("[datapack] " + w);
                } catch (Exception e) {
                    Throwable c = e.getCause() != null ? e.getCause() : e;
                    JOptionPane.showMessageDialog(MainWindow.this, Texts.t("error.open", c.getMessage()), Texts.t("error.title"), JOptionPane.ERROR_MESSAGE);
                }
            }
        }.execute();
    }

    private void showDimension(Dimension d, boolean keepView) {
        DimensionIndex idx = d == null ? null : indexes.get(d.id());
        chunkPanel.setWorld(idx, catalog);
        map.show(idx, catalog, keepView);
        zoomLabel.setText(Texts.t("status.zoom", map.zoomLabel()));
    }

    /** For checks: the current selection on the map. */
    public Set<Long> selection() {
        return map.selection();
    }

    public MapPanel map() {
        return map;
    }

    public static void setIcon(JFrame f) {
        try {
            java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(32, 32, java.awt.image.BufferedImage.TYPE_INT_ARGB);
            var g = Icons.smooth(img.getGraphics());
            g.setColor(Theme.ACCENT);
            g.fillRoundRect(2, 2, 28, 28, 8, 8);
            g.setColor(Theme.BG);
            for (int i = 0; i < 3; i++) for (int j = 0; j < 3; j++) if ((i + j) % 2 == 0) g.fillRect(7 + i * 6, 7 + j * 6, 6, 6);
            g.dispose();
            f.setIconImage(img);
        } catch (Exception ignored) {
            // no icon
        }
    }

    /** True if {@code p} still exists as a save (for reopening the last world at start). */
    public static boolean stillThere(String p) {
        return p != null && Files.isRegularFile(Path.of(p).resolve("level.dat"));
    }
}
