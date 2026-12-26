package com.jordi.trikivalscreatures.regiontool.ui;

import com.jordi.trikivalscreatures.regiontool.data.CreatureCatalog;
import com.jordi.trikivalscreatures.regiontool.data.DatapackMap;
import com.jordi.trikivalscreatures.regiontool.data.DatapackRegions;
import com.jordi.trikivalscreatures.regiontool.data.DatapackSpawns;
import com.jordi.trikivalscreatures.regiontool.data.RegionCatalog;
import com.jordi.trikivalscreatures.regiontool.data.Settings;
import com.jordi.trikivalscreatures.regiontool.edit.WorldModel;
import com.jordi.trikivalscreatures.regiontool.save.Backups;
import com.jordi.trikivalscreatures.regiontool.save.DatapackWriter;
import com.jordi.trikivalscreatures.regiontool.save.WorldSaver;
import com.jordi.trikivalscreatures.regiontool.world.ChunkTags;
import com.jordi.trikivalscreatures.regiontool.world.Dimension;
import com.jordi.trikivalscreatures.regiontool.world.DimensionIndex;
import com.jordi.trikivalscreatures.regiontool.world.WorldSave;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.ButtonGroup;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.JMenuItem;
import javax.swing.JRadioButtonMenuItem;
import javax.swing.JCheckBoxMenuItem;
import javax.swing.MenuSelectionManager;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JSplitPane;
import javax.swing.KeyStroke;
import javax.swing.SwingWorker;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Toolkit;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The main window (design: claude/region-tool.md, "UI"): top bar, region lists on the left, map in the centre,
 * selected chunk on the right, status bar at the bottom. Step 2: editing (brush, pop-up, undo/redo), changes kept
 * in memory until saving exists (step 3). Menu bar: File, Edit, View, Selection, Help ("Menu bar + Settings").
 */
public final class MainWindow extends JFrame {

    private final Settings settings;
    private final MapPanel map = new MapPanel();
    private final RegionListPanel regionList = new RegionListPanel(RegionCatalog.Kind.REGION);
    private final RegionListPanel subregionList = new RegionListPanel(RegionCatalog.Kind.SUBREGION);
    private final SelectedChunkPanel chunkPanel = new SelectedChunkPanel();
    private final JSplitPane leftBar;

    private final Fields.IconButton toggleLeft = Fields.iconButton(Icons.sidebar(true), true);
    private final Fields.IconButton toggleRight = Fields.iconButton(Icons.sidebar(false), true);
    private final JButton openButton = new JButton(Icons.folder());
    private final JLabel worldLabel = new JLabel();
    private final JLabel dimensionLabel = new JLabel();
    private final JComboBox<Dimension> dimensionBox = new JComboBox<>();
    private final Fields.IconButton selectTool = Fields.iconButton(Icons.tool(Icons.Tool.SELECT), true);
    private final Fields.IconButton brushTool = Fields.iconButton(Icons.tool(Icons.Tool.BRUSH), true);
    private final Fields.IconButton areaTool = Fields.iconButton(Icons.tool(Icons.Tool.AREA), true);
    private final JLabel brushLabel = new JLabel();
    private final JLabel sizeLabel = new JLabel();
    private final JComboBox<Integer> sizeBox = new JComboBox<>(new Integer[]{1, 2, 3, 4, 5, 6, 7, 8});
    private final Fields.IconButton undoButton = Fields.iconButton(Icons.tool(Icons.Tool.UNDO), false);
    private final Fields.IconButton redoButton = Fields.iconButton(Icons.tool(Icons.Tool.REDO), false);
    private final JLabel pendingLabel = new JLabel();
    private final JButton saveButton = Fields.button("", "plain");
    private final JLabel languageLabel = new JLabel();
    private final JComboBox<String> languageBox = new JComboBox<>(Texts.LANGUAGES);
    private final JLabel status = new JLabel();
    private final JLabel zoomLabel = new JLabel();

    private WorldModel model;
    private RegionCatalog.Entry brush;
    private String statusKey = "status.ready";
    private Object[] statusArgs = {};
    private boolean switching;

    // menu bar
    private final JMenuBar menuBar = Menus.bar();
    private final JMenu fileMenu = Menus.menu(), editMenu = Menus.menu(), viewMenu = Menus.menu(),
            selectionMenu = Menus.menu(), helpMenu = Menus.menu();
    private final JMenu recentMenu = Menus.submenu(), dimensionMenu = Menus.submenu(), sizeMenu = Menus.submenu();
    private final Map<Shortcuts.Action, JMenuItem> items = new EnumMap<>(Shortcuts.Action.class);
    private final JMenu filterMenu = Menus.submenu();
    /** Step 4: the top bar's filter (decision 7) and what it filters by (kind + id, so undo/redo can't leave it stale). */
    private final MapFilter mapFilter = new MapFilter();
    private final FilterPicker filterPicker = new FilterPicker(() -> model == null ? null : model.catalog, mapFilter, this::filterChanged);
    /** Status bar, right: "Filtro: Mallorca \u00b7 312 chunks" (and the brush warning). */
    private final JLabel filterStatus = new JLabel();
    private final JRadioButtonMenuItem[] sizeItems = new JRadioButtonMenuItem[8];
    private String lastGoTo;

    public MainWindow(Settings settings) {
        this.settings = settings;
        setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        getContentPane().setBackground(Theme.BG);
        setLayout(new BorderLayout());

        add(toolbar(), BorderLayout.NORTH);
        setJMenuBar(menuBar());
        map.setGrids(settings.chunkGrid, settings.regionGrid);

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
        filterStatus.setFont(Theme.fontSmall);
        filterStatus.setName("filter-status");
        JPanel east = new JPanel(new BorderLayout(14, 0));
        east.setOpaque(false);
        east.add(filterStatus, BorderLayout.CENTER);
        east.add(zoomLabel, BorderLayout.EAST);
        statusBar.add(east, BorderLayout.EAST);
        add(statusBar, BorderLayout.SOUTH);

        map.setOnSelection(chunkPanel::show);
        map.setOnHover(this::hover);
        map.setOnZoom(() -> zoomLabel.setText(Texts.t("status.zoom", map.zoomLabel())));
        map.setOnAreaTooBig(() -> setStatus("status.areaTooBig"));
        map.setOnNoBrush(() -> setStatus("status.noBrush"));
        for (RegionListPanel l : new RegionListPanel[]{regionList, subregionList}) {
            l.setOnVisibility(map::refreshOverlay);
            l.setOnBrush(this::pickBrush);
            l.setOnEdit(this::editEntry);
            l.setFilter(mapFilter);
            l.setOnFilterToggle(e -> {
                mapFilter.toggle(model.catalog, e);
                filterChanged();
            });
            l.setOnFilterClear(() -> {
                mapFilter.clear();
                filterChanged();
            });
        }
        regionList.setOnFilterGroup(g -> {
            mapFilter.toggleGroup(model.catalog, RegionCatalog.Kind.REGION, g);
            filterChanged();
        });
        subregionList.setOnFilterGroup(g -> {
            mapFilter.toggleGroup(model.catalog, RegionCatalog.Kind.SUBREGION, g);
            filterChanged();
        });
        filterPicker.setOnClosed(this::takeFocusBack);
        filterPicker.setCreatures(() -> model == null ? com.jordi.trikivalscreatures.regiontool.data.CreatureCatalog.empty() : model.creatures);
        for (RegionListPanel l : new RegionListPanel[]{regionList, subregionList}) l.setUsageText(this::usageText);
        map.setTooltipOn(settings.mapTooltip);
        map.setLabelsOn(settings.mapLabels);
        map.setLabelsFromZoom(settings.labelsFromZoom);
        map.setTooltipSource(this::tooltip);
        regionList.setOnCreate(() -> createEntry(RegionCatalog.Kind.REGION));
        subregionList.setOnCreate(() -> createEntry(RegionCatalog.Kind.SUBREGION));

        toggleLeft.setSelected(settings.leftBarVisible);
        toggleRight.setSelected(settings.rightBarVisible);
        leftBar.setVisible(settings.leftBarVisible);
        chunkPanel.setVisible(settings.rightBarVisible);

        keys();
        applyTexts();
        updateEditState();
        updateToolOptions();
        setSize(1440, 880);
        setLocationRelativeTo(null);
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                quit();
            }
        });
    }

    private JPanel toolbar() {
        JPanel bar = new JPanel();
        bar.setLayout(new BoxLayout(bar, BoxLayout.X_AXIS));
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
        for (JLabel l : new JLabel[]{dimensionLabel, languageLabel, sizeLabel}) l.setForeground(Theme.TEXT_DIM);
        dimensionBox.setRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> list, Object value, int index, boolean sel, boolean focus) {
                super.getListCellRendererComponent(list, value, index, sel, focus);
                if (value instanceof Dimension d) {
                    String key = d.textKey();
                    DimensionIndex di = model == null ? null : model.indexes.get(d.id());
                    setText((key != null ? Texts.t(key) : d.id()) + (di != null ? "  \u00b7  " + di.chunks.size() : ""));
                }
                return this;
            }
        });
        dimensionBox.addActionListener(e -> {
            if (!switching && dimensionBox.getSelectedItem() instanceof Dimension d) showDimension(d, false);
            map.requestFocusInWindow();
        });
        fixed(dimensionBox, 190);

        ButtonGroup tools = new ButtonGroup();
        tools.add(selectTool);
        tools.add(brushTool);
        tools.add(areaTool);
        selectTool.setSelected(true);
        selectTool.addActionListener(e -> setTool(MapPanel.Tool.SELECT));
        brushTool.addActionListener(e -> setTool(MapPanel.Tool.BRUSH));
        areaTool.addActionListener(e -> setTool(MapPanel.Tool.AREA));
        brushLabel.setForeground(Theme.TEXT);
        brushLabel.setIconTextGap(6);
        sizeBox.addActionListener(e -> {
            map.setBrushSize((Integer) sizeBox.getSelectedItem());
            if (sizeItems[0] != null) sizeItems[sizeBox.getSelectedIndex()].setSelected(true);
            map.requestFocusInWindow();
        });
        fixed(sizeBox, 56);
        undoButton.addActionListener(e -> undo());
        saveButton.addActionListener(e -> save(null));
        saveButton.setFocusable(false);
        redoButton.addActionListener(e -> redo());
        pendingLabel.setForeground(Theme.ACCENT);
        pendingLabel.setFont(Theme.fontSmall);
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
            map.requestFocusInWindow();
        });
        fixed(languageBox, 104);

        // Top-bar controls never take the keyboard focus: it stays on the map (shortcuts, Ctrl+Z), and nothing gets
        // a focus highlight after a choice or when Redo turns itself off.
        for (JComponent c : new JComponent[]{openButton, dimensionBox, sizeBox, languageBox}) c.setFocusable(false);

        bar.add(toggleLeft);
        bar.add(Box.createHorizontalStrut(8));
        bar.add(openButton);
        bar.add(Box.createHorizontalStrut(10));
        bar.add(worldLabel);
        bar.add(Box.createHorizontalStrut(14));
        bar.add(dimensionLabel);
        bar.add(Box.createHorizontalStrut(6));
        bar.add(dimensionBox);
        bar.add(Box.createHorizontalStrut(18));
        bar.add(selectTool);
        bar.add(Box.createHorizontalStrut(4));
        bar.add(brushTool);
        bar.add(Box.createHorizontalStrut(4));
        bar.add(areaTool);
        bar.add(Box.createHorizontalStrut(10));
        bar.add(brushLabel);
        bar.add(Box.createHorizontalStrut(12));
        bar.add(sizeLabel);
        bar.add(Box.createHorizontalStrut(6));
        bar.add(sizeBox);
        bar.add(Box.createHorizontalStrut(18));
        filterPicker.setName("filter-picker");
        fixed(filterPicker, 168);
        bar.add(filterPicker);
        bar.add(Box.createHorizontalStrut(18));
        bar.add(undoButton);
        bar.add(Box.createHorizontalStrut(4));
        bar.add(redoButton);
        bar.add(Box.createHorizontalStrut(12));
        bar.add(saveButton);
        bar.add(Box.createHorizontalStrut(10));
        bar.add(pendingLabel);
        // the unsaved text gives way (ends in "...") when the bar is full, and never touches the language
        pendingLabel.setMinimumSize(new java.awt.Dimension(30, 16));
        bar.add(Box.createHorizontalGlue());
        bar.add(Box.createHorizontalStrut(12));
        bar.add(languageLabel);
        bar.add(Box.createHorizontalStrut(6));
        bar.add(languageBox);
        bar.add(Box.createHorizontalStrut(8));
        bar.add(toggleRight);
        return bar;
    }

    private static void fixed(JComponent c, int width) {
        c.setPreferredSize(new java.awt.Dimension(width, 28));
        c.setMaximumSize(new java.awt.Dimension(width, 28));
    }

    /**
     * Every shortcut (Shortcuts) runs from here, before any focused control gets the key: a drop-down would otherwise
     * take a letter. Single keys are skipped while typing in a text field, and so are the keys a text field uses itself
     * (Ctrl+A, Ctrl+C...). Nothing runs while a menu is open or a pop-up has the keyboard.
     */
    private void keys() {
        java.awt.KeyboardFocusManager.getCurrentKeyboardFocusManager().addKeyEventDispatcher(e -> {
            if (e.getID() != KeyEvent.KEY_PRESSED || !isActive()) return false;
            if (e.getKeyCode() == KeyEvent.VK_ESCAPE && e.getModifiersEx() == 0 && closeDropDowns()) {
                e.consume();
                return true;
            }
            // an open menu gets the keys (arrows, Enter, Esc); an open drop-down list counts as a menu for Swing
            if (MenuSelectionManager.defaultManager().getSelectedPath().length > 0 && !dropDownOpen()) return false;
            boolean text = e.getComponent() instanceof javax.swing.text.JTextComponent;
            KeyStroke ks = KeyStroke.getKeyStroke(e.getKeyCode(), e.getModifiersEx());
            KeyStroke fieldUses = text && ((JComponent) e.getComponent()).getInputMap(JComponent.WHEN_FOCUSED).get(ks) != null ? ks : null;
            Shortcuts.Action a = Shortcuts.find(e, text, fieldUses);
            if (a == null) return false;
            if (enabled(a)) run(a);
            e.consume();
            return true;
        });
    }

    /** Esc first closes an open drop-down of the top bar (they never have the keyboard, so they can't do it). */
    private boolean closeDropDowns() {
        boolean closed = false;
        for (JComboBox<?> c : new JComboBox<?>[]{dimensionBox, sizeBox, languageBox}) {
            if (c.isPopupVisible()) {
                c.hidePopup();
                closed = true;
            }
        }
        return closed;
    }

    private boolean dropDownOpen() {
        return dimensionBox.isPopupVisible() || sizeBox.isPopupVisible() || languageBox.isPopupVisible();
    }

    // ---- menu bar ----

    private JMenuBar menuBar() {
        // File
        fileMenu.add(item(Shortcuts.Action.OPEN));
        recentMenu.addMenuListener(new javax.swing.event.MenuListener() {
            @Override
            public void menuSelected(javax.swing.event.MenuEvent e) {
                fillRecent();
            }

            @Override
            public void menuDeselected(javax.swing.event.MenuEvent e) {
            }

            @Override
            public void menuCanceled(javax.swing.event.MenuEvent e) {
            }
        });
        fileMenu.add(recentMenu);
        fileMenu.add(item(Shortcuts.Action.CLOSE));
        fileMenu.add(dimensionMenu);
        fileMenu.addSeparator();
        fileMenu.add(item(Shortcuts.Action.SAVE));
        fileMenu.add(item(Shortcuts.Action.BACKUPS));
        fileMenu.addSeparator();
        fileMenu.add(item(Shortcuts.Action.SETTINGS));
        fileMenu.addSeparator();
        fileMenu.add(item(Shortcuts.Action.QUIT));

        // Edit (Edit and Tools together)
        editMenu.add(item(Shortcuts.Action.UNDO));
        editMenu.add(item(Shortcuts.Action.REDO));
        editMenu.addSeparator();
        ButtonGroup tools = new ButtonGroup();
        for (Shortcuts.Action a : new Shortcuts.Action[]{Shortcuts.Action.TOOL_SELECT, Shortcuts.Action.TOOL_BRUSH, Shortcuts.Action.TOOL_AREA}) {
            JRadioButtonMenuItem r = Menus.radio();
            tools.add(r);
            editMenu.add(item(a, r));
        }
        sizeMenu.add(item(Shortcuts.Action.SIZE_DOWN));
        sizeMenu.add(item(Shortcuts.Action.SIZE_UP));
        sizeMenu.addSeparator();
        ButtonGroup sizes = new ButtonGroup();
        for (int i = 0; i < 8; i++) {
            int index = i;
            sizeItems[i] = Menus.radio();
            sizeItems[i].setText(String.valueOf(i + 1));
            sizeItems[i].addActionListener(e -> sizeBox.setSelectedIndex(index));
            sizes.add(sizeItems[i]);
            sizeMenu.add(sizeItems[i]);
        }
        sizeItems[sizeBox.getSelectedIndex()].setSelected(true);
        editMenu.add(sizeMenu);
        editMenu.addSeparator();
        filterMenu.add(item(Shortcuts.Action.FILTER_PICK));
        filterMenu.add(item(Shortcuts.Action.FILTER_CLEAR));
        editMenu.add(filterMenu);

        // View
        viewMenu.add(item(Shortcuts.Action.RELOAD));
        viewMenu.addSeparator();
        viewMenu.add(item(Shortcuts.Action.CHUNK_GRID, Menus.check()));
        viewMenu.add(item(Shortcuts.Action.REGION_GRID, Menus.check()));
        viewMenu.add(item(Shortcuts.Action.TOOLTIP, Menus.check()));
        viewMenu.add(item(Shortcuts.Action.LABELS, Menus.check()));
        viewMenu.addSeparator();
        viewMenu.add(item(Shortcuts.Action.GO_TO));
        viewMenu.add(item(Shortcuts.Action.RESET_ZOOM));

        // Selection
        selectionMenu.add(item(Shortcuts.Action.SELECT_ALL));
        selectionMenu.add(item(Shortcuts.Action.CLEAR_SELECTION));
        selectionMenu.add(item(Shortcuts.Action.INVERT_SELECTION));

        // Help
        helpMenu.add(item(Shortcuts.Action.SHORTCUTS));
        helpMenu.addSeparator();
        helpMenu.add(item(Shortcuts.Action.ABOUT));

        for (JMenu m : new JMenu[]{fileMenu, editMenu, viewMenu, selectionMenu, helpMenu}) menuBar.add(m);
        fillDimensions();
        return menuBar;
    }

    private JMenuItem item(Shortcuts.Action a) {
        return item(a, Menus.item());
    }

    private JMenuItem item(Shortcuts.Action a, JMenuItem it) {
        // check and radio items change themselves on click: the action sets them back to the real state
        it.addActionListener(e -> {
            if (enabled(a)) run(a);
            refreshMenus();
        });
        items.put(a, it);
        return it;
    }

    /** Menu texts and shortcuts (after a language change, and later after editing the shortcuts). */
    private void menuTexts() {
        fileMenu.setText(Texts.t("menu.file"));
        editMenu.setText(Texts.t("menu.edit"));
        viewMenu.setText(Texts.t("menu.view"));
        selectionMenu.setText(Texts.t("menu.selection"));
        helpMenu.setText(Texts.t("menu.help"));
        recentMenu.setText(Texts.t("menu.file.recent"));
        dimensionMenu.setText(Texts.t("menu.file.dimension"));
        sizeMenu.setText(Texts.t("menu.edit.size"));
        filterMenu.setText(Texts.t("menu.edit.filter"));
        for (Map.Entry<Shortcuts.Action, JMenuItem> e : items.entrySet()) {
            if (e.getKey().name().startsWith("DIMENSION_")) continue;
            e.getValue().setText(Texts.t(e.getKey().textKey));
            Menus.setShortcut(e.getValue(), Shortcuts.get(e.getKey()));
        }
        fillDimensions();
    }

    /** File > Dimension: one radio item per dimension of the world; the first three have Ctrl+1/2/3. */
    private void fillDimensions() {
        dimensionMenu.removeAll();
        for (Shortcuts.Action a : new Shortcuts.Action[]{Shortcuts.Action.DIMENSION_1, Shortcuts.Action.DIMENSION_2, Shortcuts.Action.DIMENSION_3}) items.remove(a);
        ButtonGroup group = new ButtonGroup();
        Shortcuts.Action[] keys = {Shortcuts.Action.DIMENSION_1, Shortcuts.Action.DIMENSION_2, Shortcuts.Action.DIMENSION_3};
        for (int i = 0; i < dimensionBox.getItemCount(); i++) {
            Dimension d = dimensionBox.getItemAt(i);
            JRadioButtonMenuItem r = Menus.radio();
            r.setText(d.textKey() != null ? Texts.t(d.textKey()) : d.id());
            r.setSelected(d == dimensionBox.getSelectedItem());
            group.add(r);
            if (i < keys.length) {
                item(keys[i], r);
                Menus.setShortcut(r, Shortcuts.get(keys[i]));
            } else {
                int index = i;
                r.addActionListener(e -> selectDimension(index));
            }
            dimensionMenu.add(r);
        }
        dimensionMenu.setEnabled(dimensionBox.getItemCount() > 0);
    }

    /** File > Open Recent: the last worlds (Settings.MAX_RECENT), then Clear List. */
    private void fillRecent() {
        recentMenu.removeAll();
        for (String w : settings.recentWorlds) {
            JMenuItem it = Menus.item();
            Path p = Path.of(w);
            it.setText(p.getFileName() != null ? p.getFileName().toString() : w);
            it.setToolTipText(w);
            it.setEnabled(stillThere(w));
            it.addActionListener(e -> {
                whenSaved(() -> openWorld(p));
            });
            recentMenu.add(it);
        }
        if (settings.recentWorlds.isEmpty()) {
            JMenuItem none = Menus.item();
            none.setText(Texts.t("menu.file.recentEmpty"));
            none.setEnabled(false);
            recentMenu.add(none);
        }
        recentMenu.addSeparator();
        JMenuItem clear = Menus.item();
        clear.setText(Texts.t("menu.file.recentClear"));
        clear.setEnabled(!settings.recentWorlds.isEmpty());
        clear.addActionListener(e -> {
            settings.recentWorlds.clear();
            settings.save();
        });
        recentMenu.add(clear);
    }

    /** Whether an action can run now (also greys out its menu item). */
    private boolean enabled(Shortcuts.Action a) {
        boolean open = model != null;
        return switch (a) {
            case OPEN, QUIT, SHORTCUTS, ABOUT, BACKUPS -> true;
            case DIMENSION_1 -> dimensionBox.getItemCount() > 0;
            case DIMENSION_2 -> dimensionBox.getItemCount() > 1;
            case DIMENSION_3 -> dimensionBox.getItemCount() > 2;
            case UNDO -> open && model.history.canUndo();
            case REDO -> open && model.history.canRedo();
            case SIZE_DOWN -> open && map.tool() == MapPanel.Tool.BRUSH && sizeBox.getSelectedIndex() > 0;
            case SIZE_UP -> open && map.tool() == MapPanel.Tool.BRUSH && sizeBox.getSelectedIndex() < 7;
            case CHUNK_GRID, REGION_GRID, TOOLTIP, LABELS -> true;
            case FILTER_CLEAR -> open && !mapFilter.isEmpty();
            default -> open;
        };
    }

    private void refreshMenus() {
        for (Map.Entry<Shortcuts.Action, JMenuItem> e : items.entrySet()) e.getValue().setEnabled(enabled(e.getKey()));
        items.get(Shortcuts.Action.TOOL_SELECT).setSelected(map.tool() == MapPanel.Tool.SELECT);
        items.get(Shortcuts.Action.TOOL_BRUSH).setSelected(map.tool() == MapPanel.Tool.BRUSH);
        items.get(Shortcuts.Action.TOOL_AREA).setSelected(map.tool() == MapPanel.Tool.AREA);
        items.get(Shortcuts.Action.CHUNK_GRID).setSelected(settings.chunkGrid);
        items.get(Shortcuts.Action.REGION_GRID).setSelected(settings.regionGrid);
        items.get(Shortcuts.Action.TOOLTIP).setSelected(settings.mapTooltip);
        items.get(Shortcuts.Action.LABELS).setSelected(settings.mapLabels);
        sizeMenu.setEnabled(model != null);
        filterMenu.setEnabled(model != null);
        for (int i = 0; i < dimensionMenu.getItemCount(); i++) {
            JMenuItem it = dimensionMenu.getItem(i);
            if (it != null) it.setSelected(i == dimensionBox.getSelectedIndex());
        }
    }

    /** Runs a menu action or shortcut. */
    private void run(Shortcuts.Action a) {
        switch (a) {
            case OPEN -> chooseWorld();
            case SAVE -> save(null);
            case CLOSE -> closeWorld();
            case BACKUPS -> openBackups();
            case DIMENSION_1 -> selectDimension(0);
            case DIMENSION_2 -> selectDimension(1);
            case DIMENSION_3 -> selectDimension(2);
            case SETTINGS -> openSettings();
            case QUIT -> quit();
            case UNDO -> undo();
            case REDO -> redo();
            case TOOL_SELECT -> setTool(MapPanel.Tool.SELECT);
            case TOOL_BRUSH -> setTool(MapPanel.Tool.BRUSH);
            case TOOL_AREA -> setTool(MapPanel.Tool.AREA);
            case SIZE_DOWN -> sizeBox.setSelectedIndex(Math.max(0, sizeBox.getSelectedIndex() - 1));
            case SIZE_UP -> sizeBox.setSelectedIndex(Math.min(7, sizeBox.getSelectedIndex() + 1));
            case RELOAD -> reload();
            case CHUNK_GRID -> {
                settings.chunkGrid = !settings.chunkGrid;
                map.setGrids(settings.chunkGrid, settings.regionGrid);
                settings.save();
                setStatus(settings.chunkGrid ? "status.chunkGridOn" : "status.chunkGridOff");
            }
            case REGION_GRID -> {
                settings.regionGrid = !settings.regionGrid;
                map.setGrids(settings.chunkGrid, settings.regionGrid);
                settings.save();
                setStatus(settings.regionGrid ? "status.regionGridOn" : "status.regionGridOff");
            }
            case FILTER_PICK -> filterPicker.toggle();
            case FILTER_CLEAR -> {
                mapFilter.clear();
                filterChanged();
                takeFocusBack();
            }
            case TOOLTIP -> {
                settings.mapTooltip = !settings.mapTooltip;
                settings.save();
                map.setTooltipOn(settings.mapTooltip);
                setStatus(settings.mapTooltip ? "status.tooltipOn" : "status.tooltipOff");
            }
            case LABELS -> {
                settings.mapLabels = !settings.mapLabels;
                settings.save();
                map.setLabelsOn(settings.mapLabels);
                setStatus(settings.mapLabels ? "status.labelsOn" : "status.labelsOff");
            }
            case GO_TO -> goTo();
            case RESET_ZOOM -> map.resetZoom();
            case SELECT_ALL -> map.selectAll();
            case CLEAR_SELECTION -> map.clearSelection();
            case INVERT_SELECTION -> map.invertSelection();
            case SHORTCUTS -> {
                Dialogs.shortcuts(this);
                takeFocusBack();
            }
            case ABOUT -> {
                Dialogs.about(this, model == null ? null : model.creatures.modVersion);
                takeFocusBack();
            }
        }
        refreshMenus();
    }

    /** File > Settings. */
    private void openSettings() {
        new SettingsDialog(this, settings, this::settingsApplied).setVisible(true);
        takeFocusBack();
    }

    /** After Settings > Apply / OK: language, grids, shortcuts (menu texts), sizes. */
    private void settingsApplied() {
        if (!Texts.language().equals(languageBox.getSelectedItem())) languageBox.setSelectedItem(Texts.language());
        map.setGrids(settings.chunkGrid, settings.regionGrid);
        map.setLabelsFromZoom(settings.labelsFromZoom);
        applyTexts();
        refreshMenus();
        setStatus("status.settingsSaved");
        revalidate();
        repaint();
    }

    private void selectDimension(int index) {
        if (index < dimensionBox.getItemCount()) dimensionBox.setSelectedIndex(index);
    }

    /** View > Go To: block position, the map centres there. */
    private void goTo() {
        long[] p = Dialogs.goTo(this, lastGoTo);
        takeFocusBack();
        if (p == null) return;
        lastGoTo = p[0] + ", " + p[1];
        map.goTo(p[0], p[1]);
        setStatus("status.goTo", String.valueOf(p[0]), String.valueOf(p[1]),
                String.valueOf(Math.floorDiv(p[0], 16)), String.valueOf(Math.floorDiv(p[1], 16)));
    }

    /** View > Reload World: reads the world from disk again, keeping the dimension and the view. */
    private void reload() {
        if (model == null) return;
        whenSaved(this::reloadNow);
    }

    private void reloadNow() {
        Dimension d = (Dimension) dimensionBox.getSelectedItem();
        openWorld(model.save.folder, d == null ? null : d.id(), map.view());
    }

    /** File > Quit and the window's close button. */
    private void quit() {
        whenSaved(() -> {
            settings.save();
            dispose();
            System.exit(0);
        });
    }

    private void applyTexts() {
        updateTitle();
        menuTexts();
        openButton.setText(Texts.t("toolbar.open"));
        worldLabel.setText(model != null ? model.save.name : Texts.t("toolbar.noWorld"));
        dimensionLabel.setText(Texts.t("toolbar.dimension"));
        languageLabel.setText(Texts.t("toolbar.language"));
        selectTool.setToolTipText(Texts.t("toolbar.selectHint"));
        brushTool.setToolTipText(Texts.t("toolbar.brushHint"));
        areaTool.setToolTipText(Texts.t("toolbar.areaHint"));
        sizeLabel.setText(Texts.t("toolbar.size"));
        sizeBox.setToolTipText(Texts.t("toolbar.sizeHint"));
        undoButton.setToolTipText(Texts.t("toolbar.undoHint"));
        redoButton.setToolTipText(Texts.t("toolbar.redoHint"));
        toggleLeft.setToolTipText(Texts.t("toolbar.toggleLeft"));
        toggleRight.setToolTipText(Texts.t("toolbar.toggleRight"));
        regionList.applyTexts();
        subregionList.applyTexts();
        chunkPanel.applyTexts();
        filterPicker.update();
        updateFilterStatus();
        dimensionBox.repaint();
        updateBrushLabel();
        updateEditState();
        zoomLabel.setText(model == null ? "" : Texts.t("status.zoom", map.zoomLabel()));
        setStatus(statusKey, statusArgs);
    }

    private void updateTitle() {
        String pending = anythingPending() ? "* " : "";
        setTitle(pending + Texts.t("app.title") + (model != null ? " \u2014 " + model.save.name : ""));
    }

    private void updateEditState() {
        boolean open = model != null;
        undoButton.setEnabled(open && model.history.canUndo());
        redoButton.setEnabled(open && model.history.canRedo());
        selectTool.setEnabled(open);
        brushTool.setEnabled(open);
        areaTool.setEnabled(open);
        sizeBox.setEnabled(open);
        filterPicker.setEnabled(open);
        String pending = pendingText();
        pendingLabel.setText(pending != null ? Texts.t("toolbar.pending", pending) : "");
        pendingLabel.setToolTipText(pending != null ? Texts.t("toolbar.pendingHint") : null);
        saveButton.setText(Texts.t("toolbar.save"));
        saveButton.setEnabled(open);
        boolean primary = pending != null;
        saveButton.setBackground(primary ? Theme.ACCENT : Theme.PANEL_ALT);
        saveButton.setForeground(primary ? Theme.BG : Theme.TEXT);
        saveButton.setToolTipText(Texts.t("toolbar.saveHint", Shortcuts.describe(Shortcuts.get(Shortcuts.Action.SAVE))));
        updateTitle();
        refreshMenus();
    }

    private void updateBrushLabel() {
        if (brush == null) {
            brushLabel.setIcon(null);
            brushLabel.setText(Texts.t("toolbar.noBrush"));
            brushLabel.setForeground(Theme.TEXT_FAINT);
        } else {
            brushLabel.setIcon(Icons.swatchIcon(brush.colour, brush.kind == RegionCatalog.Kind.SUBREGION, Math.max(0, brush.pattern)));
            brushLabel.setText(brush.name);
            brushLabel.setForeground(Theme.TEXT);
        }
        brushLabel.setToolTipText(Texts.t("toolbar.brushLabelHint"));
    }

    private void setStatus(String key, Object... args) {
        statusKey = key;
        statusArgs = args;
        status.setText(Texts.t(key, args));
    }

    // ---- tools and brush ----

    /** The paint tool (Brush or Area) used last; picking a region or sub-region switches back to it. */
    private MapPanel.Tool lastPaintTool = MapPanel.Tool.BRUSH;

    private void setTool(MapPanel.Tool t) {
        if (t != MapPanel.Tool.SELECT) lastPaintTool = t;
        if (model == null) return;
        map.setTool(t);
        (t == MapPanel.Tool.BRUSH ? brushTool : t == MapPanel.Tool.AREA ? areaTool : selectTool).setSelected(true);
        updateToolOptions();
        refreshMenus();
        updateFilterStatus();
        if (t != MapPanel.Tool.SELECT && brush == null) setStatus("status.noBrush");
        else setStatus(t == MapPanel.Tool.BRUSH ? "status.brushHelp" : t == MapPanel.Tool.AREA ? "status.areaHelp" : "status.selectHelp");
    }

    /** Only show what the current tool uses: the brush (Brush and Area) and the size (Brush). */
    private void updateToolOptions() {
        MapPanel.Tool t = map.tool();
        boolean paints = model != null && t != MapPanel.Tool.SELECT;
        brushLabel.setVisible(paints);
        sizeLabel.setVisible(paints && t == MapPanel.Tool.BRUSH);
        sizeBox.setVisible(paints && t == MapPanel.Tool.BRUSH);
        revalidate();
    }

    private void pickBrush(RegionCatalog.Entry e) {
        brush = e;
        map.setBrush(e);
        regionList.setBrush(e);
        subregionList.setBrush(e);
        updateBrushLabel();
        setTool(lastPaintTool);
    }

    /** After undo/redo/delete the brush may no longer exist. */
    private void checkBrush() {
        if (brush != null && model.catalog.get(brush.kind, brush.id) != brush) {
            brush = null;
            map.setBrush(null);
            regionList.setBrush(null);
            subregionList.setBrush(null);
        }
        updateBrushLabel();
    }

    private void undo() {
        if (model == null || !model.history.canUndo()) return;
        model.undo();
    }

    private void redo() {
        if (model == null || !model.history.canRedo()) return;
        model.redo();
    }

    // ---- create / edit ----

    private void createEntry(RegionCatalog.Kind kind) {
        if (model == null) return;
        RegionDialog.Result r = RegionDialog.show(this, model.catalog, model.creatures, kind, null);
        takeFocusBack();
        if (r == null || r.entry() == null) return;
        model.create(r.entry());
        pickBrush(model.catalog.get(r.entry().kind, r.entry().id));
        takeFocusBack();
    }

    private void editEntry(RegionCatalog.Entry e) {
        if (model == null) return;
        RegionDialog.Result r = RegionDialog.show(this, model.catalog, model.creatures, e.kind, e);
        takeFocusBack();
        if (r == null) return;
        if (r.delete()) {
            model.delete(e);
        } else if (r.entry().kind != e.kind) {
            model.changeKind(e, r.entry());
        } else {
            model.edit(e, r.entry());
        }
        checkBrush();
    }

    /** After a pop-up: make sure the main window and the map have the keyboard again (shortcuts, Ctrl+Z). */
    private void takeFocusBack() {
        toFront();
        map.requestFocus();
    }

    /** Called by the model after every change. */
    private void modelChanged() {
        applyFilter();
        updateUsageTags();
        regionList.refresh();
        subregionList.refresh();
        map.refreshOverlay();
        chunkPanel.refresh();
        checkBrush();
        updateEditState();
        updateFilterStatus();
    }

    // ---- filter and tooltip (step 4) ----

    /**
     * After any change of the multi-filter (filter list, right click in the lists, Shift+F): the map gets the regions
     * and sub-regions in it now (groups expanded, live), the lists and the button follow, the status bar updates.
     */
    private void filterChanged() {
        applyFilter();
        refreshMenus();
        if (model != null) setStatus(mapFilter.isEmpty() ? "status.filterOff" : "status.filterOn", mapFilter.text(model.catalog));
    }

    /** Pushes the filter to the map, lists, button and status bar (also after every model change: groups are live). */
    private void applyFilter() {
        RegionCatalog cat = model == null ? null : model.catalog;
        if (cat != null) mapFilter.retain(cat);
        if (mapFilter.creature() != null && (model == null || model.creatures.byId(mapFilter.creature()) == null)) mapFilter.setCreature(null, null);
        map.setCreature(mapFilter.creature());
        map.setFilter(!mapFilter.isEmpty(), mapFilter.ids(cat, RegionCatalog.Kind.REGION), mapFilter.ids(cat, RegionCatalog.Kind.SUBREGION));
        regionList.setFilter(mapFilter);
        subregionList.setFilter(mapFilter);
        filterPicker.update();
        updateFilterStatus();
    }

    /** Average terrain colour under an entry's chunks in the dimension shown (for its colour), or null. */
    private Integer terrainUnder(RegionCatalog.Entry e) {
        String dim = currentDimension();
        if (model == null || dim == null) return null;
        List<Long> keys = new java.util.ArrayList<>();
        for (long k : model.tagged(dim)) {
            ChunkTags t = model.tags(dim, k);
            if (e.kind == RegionCatalog.Kind.REGION ? e.id.equals(t.region()) : t.subregions().contains(e.id)) keys.add(k);
        }
        return map.averageTerrain(keys);
    }

    private static String tipMatch(com.jordi.trikivalscreatures.regiontool.data.SpawnResolver.Match m) {
        return Texts.t(m.entry().kind == RegionCatalog.Kind.REGION ? "spawns.region" : "spawns.subregion", m.entry().name);
    }

    /** The lists' "otra dim." tags follow the dimension shown and every change. */
    private void updateUsageTags() {
        String dim = currentDimension();
        regionList.setDimensionCounts(model == null || dim == null ? null : model.countsIn(dim, RegionCatalog.Kind.REGION));
        subregionList.setDimensionCounts(model == null || dim == null ? null : model.countsIn(dim, RegionCatalog.Kind.SUBREGION));
    }

    /** "Nether (12 chunks), End (3 chunks)": where an entry is painted (the "otra dim." tooltip). */
    private String usageText(RegionCatalog.Entry e) {
        if (model == null) return "";
        StringBuilder b = new StringBuilder();
        for (Map.Entry<String, Integer> u : model.usage(e.kind, e.id).entrySet()) {
            if (b.length() > 0) b.append(", ");
            Dimension d = null;
            for (Dimension x : model.save.dimensions) if (x.id().equals(u.getKey())) d = x;
            String name = d != null && d.textKey() != null ? Texts.t(d.textKey()) : u.getKey();
            b.append(Texts.t("list.usageIn", name, u.getValue()));
        }
        return b.toString();
    }

    /** The map filter (UI checks). */
    public MapFilter filter() {
        return mapFilter;
    }

    /** The filter text shown on the button and in the status bar (UI checks). */
    public String filterText() {
        return mapFilter.text(model == null ? null : model.catalog);
    }

    /** Status bar, right: "Filtro: <text> \u00b7 N chunks aqui"; warns when the brush isn't in the filter. */
    private void updateFilterStatus() {
        String dim = currentDimension();
        if (mapFilter.isEmpty() || dim == null || model == null) {
            filterStatus.setText("");
            filterStatus.setToolTipText(null);
            return;
        }
        int n = 0;
        if (mapFilter.creature() != null) {
            for (int w : map.creatureWeights(dim).values()) if (w > 0) n++; // chunks where it spawns here
        } else {
            for (long k : model.tagged(dim)) if (map.matchesFilter(model.tags(dim, k))) n++;
        }
        boolean warn = mapFilter.creature() == null && map.tool() != MapPanel.Tool.SELECT && brush != null && !mapFilter.contains(model.catalog, brush);
        String hex = String.format(java.util.Locale.ROOT, "#%06X", Theme.ERROR.getRGB() & 0xFFFFFF);
        String text = mapFilter.text(model.catalog).replace("&", "&amp;").replace("<", "&lt;");
        filterStatus.setText("<html>" + Texts.t(mapFilter.creature() != null ? "filter.statusCreature" : "filter.status", text, n)
                + (warn ? " &nbsp;<span style='color:" + hex + "'>" + Texts.t("filter.brushWarning") + "</span>" : "") + "</html>");
        filterStatus.setForeground(Theme.ACCENT);
        StringBuilder tip = new StringBuilder("<html>");
        for (RegionCatalog.Entry e : mapFilter.entries(model.catalog)) {
            tip.append(e.name.replace("&", "&amp;").replace("<", "&lt;")).append("<br>");
        }
        if (warn) tip.append("<br>").append(Texts.t("filter.brushWarningHint"));
        filterStatus.setToolTipText(tip.append("</html>").toString());
    }

    /** True when the brush warning is shown (UI checks). */
    public boolean filterBrushWarning() {
        return filterStatus.getText().contains(Texts.t("filter.brushWarning"));
    }

    /** The map tooltip for a chunk: position, region, sub-regions (with their samples), half-generated note. */
    private List<MapPanel.TipLine> tooltip(long key) {
        String dim = currentDimension();
        if (model == null || dim == null) return List.of();
        DimensionIndex idx = model.indexes.get(dim);
        DimensionIndex.ChunkInfo info = idx == null ? null : idx.chunks.get(key);
        if (info == null) return List.of();
        List<MapPanel.TipLine> out = new java.util.ArrayList<>();
        out.add(new MapPanel.TipLine(Texts.t("chunk.title", String.valueOf(DimensionIndex.keyX(key)), String.valueOf(DimensionIndex.keyZ(key))), 0, -1, false, 0));
        if (!WorldModel.FULL.equals(info.status())) out.add(new MapPanel.TipLine(Texts.t("status.partial"), 2, -1, false, 0));
        ChunkTags t = model.tags(dim, key);
        if (t.region() == null) {
            out.add(new MapPanel.TipLine(Texts.t("tooltip.noRegion"), 2, -1, false, 0));
        } else {
            RegionCatalog.Entry e = model.catalog.get(RegionCatalog.Kind.REGION, t.region());
            out.add(new MapPanel.TipLine(e == null ? t.region() : e.name, 1, e == null ? 0x9E9E9E : e.colour, false, 0));
        }
        if (t.subregions().isEmpty()) {
            out.add(new MapPanel.TipLine(Texts.t("tooltip.noSubregions"), 2, -1, false, 0));
        } else {
            for (String s : t.subregions()) {
                RegionCatalog.Entry e = model.catalog.get(RegionCatalog.Kind.SUBREGION, s);
                out.add(new MapPanel.TipLine(e == null ? s : e.name, 1, e == null ? 0x9E9E9E : e.colour, true, e == null ? 0 : e.pattern));
            }
        }
        if (mapFilter.creature() != null) {
            // creature mode: what the creature gets here (weight, group, variants, the entry that counts)
            com.jordi.trikivalscreatures.regiontool.data.SpawnResolver.Result r =
                    com.jordi.trikivalscreatures.regiontool.data.SpawnResolver.resolve(model.catalog, model.creatures, t, mapFilter.creature());
            String name = mapFilter.text(model.catalog);
            if (r == null) {
                out.add(new MapPanel.TipLine(Texts.t("tooltip.creatureNo", name), 2, -1, false, 0));
            } else if (!r.spawns()) {
                out.add(new MapPanel.TipLine(Texts.t("spawns.blocked", name), 1, -1, false, 0));
                out.add(new MapPanel.TipLine(Texts.t("spawns.by", tipMatch(r.winner())), 2, -1, false, 0));
            } else {
                out.add(new MapPanel.TipLine(Texts.t("spawns.weight", name, r.weight()), 1, MapPanel.heat(1), false, 0));
                String group = r.minGroup() == r.maxGroup() ? String.valueOf(r.minGroup()) : r.minGroup() + "\u2013" + r.maxGroup();
                String v = r.variants().isEmpty() ? Texts.t("spawns.biomeRule") : String.join(", ", r.variants());
                out.add(new MapPanel.TipLine(Texts.t(r.defaultGroup() ? "spawns.groupDefault" : "spawns.group", group) + "  \u00b7  "
                        + Texts.t("spawns.variants", v), 2, -1, false, 0));
                out.add(new MapPanel.TipLine(Texts.t("spawns.by", tipMatch(r.winner())), 2, -1, false, 0));
            }
        }
        return out;
    }

    // ---- world ----

    private void hover(long[] block) {
        if (block == null || model == null) {
            setStatus(statusKey, statusArgs);
            return;
        }
        int cx = (int) Math.floorDiv(block[0], 16), cz = (int) Math.floorDiv(block[1], 16);
        Dimension d = (Dimension) dimensionBox.getSelectedItem();
        DimensionIndex idx = d == null ? null : model.indexes.get(d.id());
        String where;
        if (idx == null || idx.chunk(cx, cz) == null) {
            where = Texts.t("status.noChunk");
        } else {
            ChunkTags t = model.tags(d.id(), cx, cz);
            StringBuilder b = new StringBuilder("r." + Math.floorDiv(cx, 32) + "." + Math.floorDiv(cz, 32) + ".mca");
            if (!WorldModel.FULL.equals(idx.chunk(cx, cz).status())) b.append(" \u00b7 ").append(Texts.t("status.partial"));
            if (t.region() != null) b.append(" \u00b7 ").append(name(RegionCatalog.Kind.REGION, t.region()));
            for (String s : t.subregions()) b.append(" \u00b7 ").append(name(RegionCatalog.Kind.SUBREGION, s));
            where = b.toString();
        }
        status.setText(Texts.t("status.cursor", String.valueOf(block[0]), String.valueOf(block[1]), String.valueOf(cx), String.valueOf(cz), where));
    }

    private String name(RegionCatalog.Kind k, String id) {
        RegionCatalog.Entry e = model == null ? null : model.catalog.get(k, id);
        return e == null ? id : e.name;
    }

    /**
     * True when the datapack built from the lists differs from the one read or saved in names or creature rows (the
     * region map is counted as chunks).
     */
    private boolean datapackDirty() {
        return model != null && !DatapackWriter.withoutMap(DatapackWriter.build(model)).equals(DatapackWriter.withoutMap(model.datapackBaseline));
    }

    private boolean anythingPending() {
        return model != null && (model.pendingChunks() > 0 || datapackDirty());
    }

    /** What's unsaved, in words ("12 chunks y datos de criaturas"); null when nothing. */
    private String pendingText() {
        if (model == null) return null;
        int n = model.pendingChunks();
        boolean d = datapackDirty();
        if (n == 0 && !d) return null;
        return n > 0 && d ? Texts.t("pending.both", n) : n > 0 ? Texts.t("pending.chunks", n) : Texts.t("pending.data");
    }

    /**
     * Runs {@code action} after making sure nothing unsaved is lost: with unsaved changes it asks
     * Guardar / No guardar / Cancelar (step 3). Guardar saves first and runs the action only if the save worked.
     */
    private void whenSaved(Runnable action) {
        String what = pendingText();
        if (what == null) {
            action.run();
            return;
        }
        Object[] options = {Texts.t("unsaved.save"), Texts.t("unsaved.discard"), Texts.t("dialog.cancel")};
        int a = JOptionPane.showOptionDialog(this, Texts.t("unsaved.ask", what), Texts.t("confirm.discardTitle"),
                JOptionPane.YES_NO_CANCEL_OPTION, JOptionPane.WARNING_MESSAGE, null, options, options[0]);
        takeFocusBack();
        if (a == 0) save(action);
        else if (a == 1) action.run();
    }

    // ---- saving (step 3) ----

    /**
     * File > Save: shows the summary, backs up and writes tvc-regions.zip in the background, then says where the zip
     * is and how to put it on a server; then {@code then}. The world may be open in Minecraft: no chunk is written.
     */
    private void save(Runnable then) {
        if (model == null) return;
        WorldSaver.Plan plan = WorldSaver.plan(model);
        Object[] options = {Texts.t("save.button"), Texts.t("dialog.cancel")};
        int a = JOptionPane.showOptionDialog(this, summary(plan), Texts.t("save.title"), JOptionPane.YES_NO_OPTION,
                plan.foreign().isEmpty() && model.creatures.present ? JOptionPane.QUESTION_MESSAGE : JOptionPane.WARNING_MESSAGE,
                null, options, options[0]);
        takeFocusBack();
        if (a != 0) return;

        JDialog progress = new JDialog(this, Texts.t("save.title"), true);
        JLabel line = Fields.label(Texts.t("save.progress.backup"), Theme.TEXT);
        JPanel box = new JPanel(new BorderLayout());
        box.setBackground(Theme.PANEL);
        box.setBorder(BorderFactory.createEmptyBorder(18, 24, 18, 24));
        box.add(line, BorderLayout.CENTER);
        progress.setContentPane(box);
        progress.setDefaultCloseOperation(JDialog.DO_NOTHING_ON_CLOSE);
        progress.setSize(Math.round(380 * Theme.scale()), Math.round(110 * Theme.scale()));
        progress.setLocationRelativeTo(this);
        Path world = model.save.folder;
        new SwingWorker<Backups.Info, String>() {
            @Override
            protected Backups.Info doInBackground() throws Exception {
                return WorldSaver.save(world, plan, this::publish);
            }

            @Override
            protected void process(List<String> steps) {
                String s = steps.get(steps.size() - 1);
                line.setText(Texts.t("save.progress." + s));
            }

            @Override
            protected void done() {
                progress.dispose();
                try {
                    get();
                    model.markSaved(plan.datapack());
                    setStatus("status.saved", plan.chunkCount(), plan.spawnFiles());
                    if (then == null) showSaved(plan);
                    takeFocusBack();
                    if (then != null) then.run();
                } catch (Exception e) {
                    Throwable c = e.getCause() != null ? e.getCause() : e;
                    c.printStackTrace();
                    String msg = c instanceof WorldSaver.SaveException se && se.restored ? Texts.t("save.failedRestored", c.getMessage())
                            : Texts.t("save.failed", String.valueOf(c.getMessage()));
                    JOptionPane.showMessageDialog(MainWindow.this, msg, Texts.t("save.title"), JOptionPane.ERROR_MESSAGE);
                    takeFocusBack();
                }
            }
        }.execute();
        progress.setVisible(true);
    }

    /** The text of the save summary pop-up. */
    private String summary(WorldSaver.Plan p) {
        StringBuilder b = new StringBuilder(Texts.t("save.summary.head", model.save.name, DatapackWriter.ZIP)).append("\n");
        if (!p.taggedPerDimension().isEmpty()) {
            StringBuilder dims = new StringBuilder();
            int total = 0;
            for (Map.Entry<String, Integer> d : p.taggedPerDimension().entrySet()) {
                if (dims.length() > 0) dims.append(", ");
                dims.append(dimensionName(d.getKey())).append(' ').append(d.getValue());
                total += d.getValue();
            }
            b.append("\u2022 ").append(Texts.t("save.summary.map", total, dims, p.chunkCount())).append("\n");
        } else {
            b.append("\u2022 ").append(Texts.t("save.summary.noMap")).append("\n");
        }
        long regions = 0, subregions = 0;
        for (RegionCatalog.Entry e : model.catalog.entries(RegionCatalog.Kind.REGION)) if (e.chunkCount > 0) regions++;
        for (RegionCatalog.Entry e : model.catalog.entries(RegionCatalog.Kind.SUBREGION)) if (e.chunkCount > 0) subregions++;
        b.append("\u2022 ").append(Texts.t("save.summary.list", regions, subregions)).append("\n");
        b.append("\u2022 ").append(Texts.t("save.summary.spawns", p.spawnFiles())).append("\n");
        if (p.oldFolder()) b.append("\n").append(Texts.t("save.summary.oldFolder")).append("\n");
        if (!p.foreign().isEmpty()) {
            b.append("\n").append(Texts.t("save.summary.foreign")).append("\n");
            for (DatapackWriter.Foreign f : p.foreign()) b.append("   ").append(f.label()).append("\n");
        }
        if (!model.creatures.present) b.append("\n").append(Texts.t("save.summary.noCreatureFile")).append("\n");
        else if (!model.creatures.spawnsListed && !DatapackWriter.exists(model.save.folder)) {
            b.append("\n").append(Texts.t("save.summary.noModSpawns")).append("\n");
        }
        b.append("\n").append(Texts.t("save.summary.backup", Backups.KEEP));
        return b.toString();
    }

    /** A dimension's name as the dimension list shows it ("Overworld"), or its id. */
    private String dimensionName(String id) {
        for (int i = 0; i < dimensionBox.getItemCount(); i++) {
            Dimension d = dimensionBox.getItemAt(i);
            if (d.id().equals(id)) return d.textKey() != null ? Texts.t(d.textKey()) : id;
        }
        return id;
    }

    /**
     * After a save from File > Save: where tvc-regions.zip is and how to put it on a server (upload it into the
     * world's datapacks folder, then /reload), with a button that opens the folder.
     */
    private void showSaved(WorldSaver.Plan p) {
        Object[] options = {Texts.t("saved.openFolder"), Texts.t("dialog.ok")};
        int a = JOptionPane.showOptionDialog(this, Texts.t("saved.text", p.zip().toAbsolutePath()), Texts.t("saved.title"),
                JOptionPane.YES_NO_OPTION, JOptionPane.INFORMATION_MESSAGE, null, options, options[1]);
        if (a == 0) openFolder(p.zip().getParent());
    }

    /** Opens a folder in the system's file browser (Explorer on Windows). */
    private void openFolder(Path folder) {
        try {
            if (java.awt.Desktop.isDesktopSupported()) java.awt.Desktop.getDesktop().open(folder.toFile());
        } catch (Exception e) {
            JOptionPane.showMessageDialog(this, folder.toAbsolutePath().toString(), Texts.t("saved.title"), JOptionPane.INFORMATION_MESSAGE);
        }
    }

    /** File > Backups. */
    private void openBackups() {
        new BackupsDialog(this, model == null ? null : model.save.folder, model == null ? null : model.save.name, this::restoreBackup).setVisible(true);
        takeFocusBack();
    }

    /** Restores a backup (asks first), then reads the world again. */
    private void restoreBackup(Backups.Info b) {
        if (model == null) return;
        String what = pendingText();
        String when = java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss").format(b.created());
        String msg = Texts.t("restore.ask", when, b.files().size() + b.absent().size()) + (what == null ? "" : "\n\n" + Texts.t("restore.discards", what));
        Object[] options = {Texts.t("backups.restore"), Texts.t("dialog.cancel")};
        int a = JOptionPane.showOptionDialog(this, msg, Texts.t("backups.title"), JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE,
                null, options, options[1]);
        takeFocusBack();
        if (a != 0) return;
        try {
            WorldSaver.restore(model.save.folder, b);
        } catch (Exception e) {
            e.printStackTrace();
            JOptionPane.showMessageDialog(this, Texts.t("restore.failed", String.valueOf(e.getMessage())), Texts.t("backups.title"), JOptionPane.ERROR_MESSAGE);
            return;
        }
        reloadNow();
        setStatus("status.restored", when);
    }

    private void chooseWorld() {
        whenSaved(this::chooseWorldNow);
    }

    private void chooseWorldNow() {
        Path picked = FolderPicker.choose(this, Texts.t("open.title"), startFolder());
        takeFocusBack();
        if (picked != null) openWorld(worldOf(picked));
    }

    /** Where the folder picker starts: next to the last world, or .minecraft\saves. */
    private File startFolder() {
        File start = null;
        if (!settings.recentWorlds.isEmpty()) start = new File(settings.recentWorlds.get(0)).getParentFile();
        if (start == null || !start.isDirectory()) {
            String appData = System.getenv("APPDATA");
            File saves = new File(appData != null ? appData : System.getProperty("user.home"), ".minecraft/saves");
            if (saves.isDirectory()) start = saves;
        }
        return start;
    }

    /** The save folder for a picked or dropped path: the folder itself, or the save it's in (level.dat, region...). */
    static Path worldOf(Path p) {
        Path cur = p.toAbsolutePath().normalize();
        for (int i = 0; i < 4 && cur != null; i++, cur = cur.getParent()) {
            if (WorldSave.isSave(cur)) return cur;
        }
        return p;
    }

    // ---- no world open (2026-12-13 22:25) ----

    /**
     * The "Abre un mundo" pop-up. The tool is only used with a world open (Jordi, 22:57): closing the pop-up quits,
     * and cancelling the folder picker comes back to it.
     */
    public void showStart() {
        while (true) {
            StartDialog.Choice c = StartDialog.show(this, settings.recentWorlds, settings, this::languageChanged);
            if (c.quit()) {
                settings.save();
                dispose();
                System.exit(0);
                return;
            }
            Path world = c.world();
            if (c.browse()) {
                Path picked = FolderPicker.choose(this, Texts.t("open.title"), startFolder());
                if (picked == null) continue;
                world = worldOf(picked);
            }
            if (!WorldSave.isSave(world)) {
                JOptionPane.showMessageDialog(this, Texts.t("error.notWorld"), Texts.t("error.title"), JOptionPane.ERROR_MESSAGE);
                continue;
            }
            takeFocusBack();
            openWorld(world);
            return;
        }
    }

    /** After the language was changed in the start pop-up. */
    private void languageChanged() {
        if (!Texts.language().equals(languageBox.getSelectedItem())) {
            switching = true;
            languageBox.setSelectedItem(Texts.language());
            switching = false;
        }
        applyTexts();
    }

    /** File > Close World: asks about unsaved changes, then back to the empty map and the start pop-up. */
    private void closeWorld() {
        if (model == null) return;
        whenSaved(() -> {
            model = null;
            mapFilter.clear();
            filterPicker.close();
            applyFilter();
            brush = null;
            map.setBrush(null);
            map.setTool(MapPanel.Tool.SELECT);
            map.show(null, null, false);
            regionList.setBrush(null);
            subregionList.setBrush(null);
            regionList.setCatalog(null);
            subregionList.setCatalog(null);
            chunkPanel.setWorld(null, null);
            switching = true;
            dimensionBox.removeAllItems();
            switching = false;
            selectTool.setSelected(true);
            fillDimensions();
            updateToolOptions();
            applyTexts();
            setStatus("status.closed");
            zoomLabel.setText("");
            showStart();
        });
    }


    /** Chunks with old chunk-stored tags imported by the last world opened (shown in the status bar). */
    private volatile int importedChunks;

    /** Opens a save: scans every dimension in the background, then shows the first one (Overworld). */
    public void openWorld(Path folder) {
        openWorld(folder, null, null);
    }

    /** Opens a save; after View > Reload World, goes back to {@code dimension} and {@code view} (centre and zoom). */
    private void openWorld(Path folder, String keepDimension, double[] keepView) {
        if (!WorldSave.isSave(folder)) {
            JOptionPane.showMessageDialog(this, Texts.t("error.notWorld"), Texts.t("error.title"), JOptionPane.ERROR_MESSAGE);
            if (model == null) javax.swing.SwingUtilities.invokeLater(this::showStart);
            return;
        }
        openButton.setEnabled(false);
        new SwingWorker<WorldModel, Object[]>() {
            @Override
            protected WorldModel doInBackground() throws Exception {
                WorldSave save = WorldSave.open(folder);
                Map<String, DimensionIndex> out = new LinkedHashMap<>();
                for (Dimension d : save.dimensions) {
                    int total = DimensionIndex.listRegionFiles(d).size();
                    String label = d.textKey() != null ? Texts.t(d.textKey()) : d.id();
                    publish(new Object[]{label, 0, total});
                    out.put(d.id(), DimensionIndex.scan(d, done -> publish(new Object[]{label, done, total})));
                }
                DatapackRegions names = DatapackRegions.read(folder);
                CreatureCatalog creatures = CreatureCatalog.read(folder);
                DatapackSpawns spawns = DatapackSpawns.forWorld(folder, creatures);
                DatapackMap regionMap = DatapackMap.read(folder);
                for (String w : names.warnings) System.err.println("[datapack] " + w);
                for (String w : spawns.warnings) System.err.println("[datapack] " + w);
                for (String w : regionMap.warnings) System.err.println("[datapack] " + w);
                // worlds tagged before the region map (chunk data): imported as unsaved changes
                Map<String, Map<Long, com.jordi.trikivalscreatures.regiontool.world.ChunkTags>> old =
                        regionMap.found ? Map.of() : WorldModel.chunkTags(out);
                List<Map<Long, com.jordi.trikivalscreatures.regiontool.world.ChunkTags>> all = new java.util.ArrayList<>(regionMap.dimensions.values());
                all.addAll(old.values());
                RegionCatalog catalog = RegionCatalog.build(WorldModel.worldIds(all), WorldModel.worldCounts(regionMap.dimensions.values()),
                        names, spawns, creatures, Settings.dataFolder().resolve("library.json"));
                catalog.save();
                WorldModel m = new WorldModel(save, out, regionMap.dimensions, catalog, creatures);
                importedChunks = m.importChanges(old);
                return m;
            }

            @Override
            protected void process(List<Object[]> chunks) {
                setStatus("status.scanning", chunks.get(chunks.size() - 1));
            }

            @Override
            protected void done() {
                openButton.setEnabled(true);
                try {
                    model = get();
                    model.datapackBaseline = DatapackWriter.build(model);
                    model.terrain = MainWindow.this::terrainUnder;
                    // colours that already clash in this world (neighbours with the same colour) are fixed once
                    if (!com.jordi.trikivalscreatures.regiontool.edit.Colours.fixAll(model, null).isEmpty()) model.catalog.save();
                    if (keepDimension == null) mapFilter.clear(); // another world starts without a filter; Reload keeps it
                    applyFilter();
                    model.addListener(MainWindow.this::modelChanged);
                    brush = null;
                    map.setBrush(null);
                    regionList.setBrush(null);
                    subregionList.setBrush(null);
                    regionList.setCatalog(model.catalog);
                    subregionList.setCatalog(model.catalog);
                    settings.addRecent(folder);
                    settings.save();
                    switching = true;
                    dimensionBox.removeAllItems();
                    for (Dimension d : model.save.dimensions) dimensionBox.addItem(d);
                    switching = false;
                    int chunks = 0, tagged = 0;
                    for (Map.Entry<String, DimensionIndex> di : model.indexes.entrySet()) {
                        chunks += di.getValue().chunks.size();
                        tagged += model.tagged(di.getKey()).size();
                    }
                    if (importedChunks > 0) setStatus("status.loadedOldTags", model.save.name, importedChunks);
                    else if (model.creatures.present) setStatus("status.loaded", model.save.name, chunks, model.indexes.size(), tagged);
                    else setStatus("status.loadedNoCreatures", model.save.name, chunks, model.indexes.size(), tagged);
                    map.setTool(MapPanel.Tool.SELECT);
                    selectTool.setSelected(true);
                    updateToolOptions();
                    applyTexts();
                    if (dimensionBox.getItemCount() > 0) {
                        int index = 0;
                        for (int i = 0; i < dimensionBox.getItemCount(); i++) {
                            if (dimensionBox.getItemAt(i).id().equals(keepDimension)) index = i;
                        }
                        switching = true;
                        dimensionBox.setSelectedIndex(index);
                        switching = false;
                        showDimension((Dimension) dimensionBox.getSelectedItem(), keepView != null);
                        if (keepView != null) {
                            map.setView(keepView);
                            setStatus("status.reloaded", model.save.name);
                        }
                    }
                    fillDimensions();
                    refreshMenus();
                } catch (Exception e) {
                    Throwable c = e.getCause() != null ? e.getCause() : e;
                    c.printStackTrace();
                    JOptionPane.showMessageDialog(MainWindow.this, Texts.t("error.open", c.getMessage()), Texts.t("error.title"), JOptionPane.ERROR_MESSAGE);
                    if (model == null) showStart();
                }
            }
        }.execute();
    }

    private void showDimension(Dimension d, boolean keepView) {
        String id = d == null ? null : d.id();
        refreshMenus();
        chunkPanel.setWorld(model, id);
        map.show(model, id, keepView);
        zoomLabel.setText(Texts.t("status.zoom", map.zoomLabel()));
        updateFilterStatus();
        updateUsageTags();
    }

    // ---- for checks ----

    public Set<Long> selection() {
        return map.selection();
    }

    /** Id of the dimension shown, or null. */
    public String currentDimension() {
        return dimensionBox.getSelectedItem() instanceof Dimension d ? d.id() : null;
    }

    public MapPanel map() {
        return map;
    }

    public WorldModel model() {
        return model;
    }

    public Settings settingsForChecks() {
        return settings;
    }

    public static void setIcon(JFrame f) {
        try {
            f.setIconImage(appIcon(32));
        } catch (Exception ignored) {
            // no icon
        }
    }

    /** The tool's icon (a chunk grid on the accent colour), {@code size} pixels. */
    public static java.awt.image.BufferedImage appIcon(int size) {
        java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(size, size, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        var g = Icons.smooth(img.getGraphics());
        g.scale(size / 32.0, size / 32.0);
        g.setColor(Theme.ACCENT);
        g.fillRoundRect(2, 2, 28, 28, 8, 8);
        g.setColor(Theme.BG);
        for (int i = 0; i < 3; i++) for (int j = 0; j < 3; j++) if ((i + j) % 2 == 0) g.fillRect(7 + i * 6, 7 + j * 6, 6, 6);
        g.dispose();
        return img;
    }

    /** True if {@code p} still exists as a save (for reopening the last world at start). */
    public static boolean stillThere(String p) {
        return p != null && Files.isRegularFile(Path.of(p).resolve("level.dat"));
    }
}
