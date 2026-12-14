package com.jordi.trikivalscreatures.regiontool.ui;

import com.jordi.trikivalscreatures.regiontool.data.Json;
import com.jordi.trikivalscreatures.regiontool.data.Settings;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.ButtonGroup;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JColorChooser;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JRadioButton;
import javax.swing.JScrollPane;
import javax.swing.JSlider;
import javax.swing.JToggleButton;
import javax.swing.KeyStroke;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.event.InputEvent;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * File > Settings (claude/region-tool.md, "Part 2: Settings pop-up"): General, Shortcuts and Theme tabs with
 * Cancel / Apply / OK. Theme colours and the region opacity show in the whole app while editing; everything else
 * changes on Apply / OK. Cancel (or closing the pop-up) puts back what was there when it opened or was last applied.
 */
public final class SettingsDialog extends JDialog {

    /** Theme choice: one of the presets or the custom one. */
    private static final String CUSTOM = "custom";
    private static final String[] THEMES = {"dark", "light", "high-contrast", CUSTOM};
    private static final int[] TEXT_SIZES = {90, 100, 110, 120, 130};

    private final Settings settings;
    private final Runnable onApplied;

    // what to go back to on Cancel (the state when opened or last applied)
    private String savedTheme;
    private Map<Theme.Role, Integer> savedCustom;
    private int savedOpacity;

    // what's being edited
    private String language;
    private boolean chunkGrid, regionGrid;
    private int opacity, textSize, labelsZoom;
    private String theme;
    private Map<Theme.Role, Integer> custom;
    private final Map<Shortcuts.Action, KeyStroke> keys;

    private String tab = "general";
    private Shortcuts.Action capturing;
    private final JLabel shortcutError = new JLabel(" ");
    private JPanel shortcutRows;

    public SettingsDialog(JFrame owner, Settings settings, Runnable onApplied) {
        super(owner, true);
        this.settings = settings;
        this.onApplied = onApplied;
        keys = Shortcuts.all();
        load();
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                cancel();
            }
        });
        getRootPane().registerKeyboardAction(e -> {
            if (capturing == null) cancel();
        }, KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);
        build();
        setSize(Math.round(680 * Theme.scale()), Math.round(640 * Theme.scale()));
        setLocationRelativeTo(owner);
    }

    /** Reads the current settings into the edit state (also the Cancel point). */
    private void load() {
        language = settings.language;
        chunkGrid = settings.chunkGrid;
        regionGrid = settings.regionGrid;
        opacity = settings.regionOpacity;
        textSize = settings.textSize;
        labelsZoom = settings.labelsFromZoom;
        theme = Theme.Preset.of(settings.theme) != null ? settings.theme : CUSTOM;
        custom = settings.customColours.isEmpty() ? Theme.colours(Theme.Preset.DARK) : Theme.fromNames(settings.customColours);
        savedTheme = theme;
        savedCustom = new EnumMap<>(custom);
        savedOpacity = opacity;
    }

    // ---- layout ----

    private void build() {
        setTitle(Texts.t("settings.title"));
        JPanel root = new JPanel(new BorderLayout(0, 12));
        root.setBackground(Theme.PANEL);
        root.setBorder(BorderFactory.createEmptyBorder(14, 16, 14, 16));

        // tab strip
        JPanel tabs = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        tabs.setOpaque(false);
        CardLayout cards = new CardLayout();
        JPanel pages = new JPanel(cards);
        pages.setOpaque(false);
        pages.add(general(), "general");
        pages.add(shortcuts(), "shortcuts");
        pages.add(themePage(), "theme");
        ButtonGroup group = new ButtonGroup();
        for (String t : new String[]{"general", "shortcuts", "theme"}) {
            JToggleButton b = tabButton(Texts.t("settings.tab." + t));
            b.setName("tab-" + t);
            b.setSelected(t.equals(tab));
            b.addActionListener(e -> {
                tab = t;
                stopCapture();
                cards.show(pages, t);
            });
            group.add(b);
            tabs.add(b);
        }
        cards.show(pages, tab);
        root.add(tabs, BorderLayout.NORTH);
        root.add(pages, BorderLayout.CENTER);

        // buttons
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        buttons.setOpaque(false);
        JButton cancel = Fields.button(Texts.t("dialog.cancel"), "plain");
        cancel.addActionListener(e -> cancel());
        JButton apply = Fields.button(Texts.t("settings.apply"), "plain");
        apply.addActionListener(e -> apply());
        JButton ok = Fields.button(Texts.t("dialog.ok"), "primary");
        ok.addActionListener(e -> {
            apply();
            dispose();
        });
        buttons.add(cancel);
        buttons.add(apply);
        buttons.add(ok);
        root.add(buttons, BorderLayout.SOUTH);
        setContentPane(root);
        getRootPane().setDefaultButton(ok);
        revalidate();
        repaint();
    }

    private static JToggleButton tabButton(String text) {
        JToggleButton b = new JToggleButton(text) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = Icons.smooth(g);
                g2.setColor(isSelected() ? Theme.PANEL : Theme.BG);
                g2.fillRect(0, 0, getWidth(), getHeight());
                g2.setColor(Theme.BORDER);
                g2.drawLine(0, getHeight() - 1, getWidth(), getHeight() - 1);
                if (isSelected()) {
                    g2.setColor(Theme.ACCENT);
                    g2.fillRect(0, getHeight() - 3, getWidth(), 3);
                }
                g2.dispose();
                super.paintComponent(g);
            }
        };
        b.setContentAreaFilled(false);
        b.setBorder(BorderFactory.createEmptyBorder(7, 16, 9, 16));
        b.setForeground(Theme.TEXT);
        b.setFont(Theme.fontBold);
        b.setFocusPainted(false);
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return b;
    }

    /** A vertical form: label column + control column. */
    private static final class Form {
        final JPanel panel = new JPanel(new GridBagLayout());
        final GridBagConstraints c = new GridBagConstraints();

        Form() {
            panel.setOpaque(false);
            c.gridy = 0;
            c.anchor = GridBagConstraints.WEST;
        }

        void header(String text) {
            c.gridx = 0;
            c.gridwidth = 2;
            c.weightx = 1;
            c.fill = GridBagConstraints.HORIZONTAL;
            c.insets = new Insets(c.gridy == 0 ? 4 : 16, 0, 6, 0);
            panel.add(Fields.header(text), c);
            c.gridy++;
            c.gridwidth = 1;
        }

        void row(String label, Component control) {
            c.gridx = 0;
            c.weightx = 0;
            c.fill = GridBagConstraints.NONE;
            c.insets = new Insets(4, 4, 4, 16);
            if (label != null) panel.add(Fields.label(label, Theme.TEXT_DIM), c);
            c.gridx = label == null ? 0 : 1;
            c.gridwidth = label == null ? 2 : 1;
            c.weightx = 1;
            c.insets = new Insets(4, label == null ? 4 : 0, 4, 0);
            panel.add(control, c);
            c.gridwidth = 1;
            c.gridy++;
        }

        JComponent done() {
            c.gridx = 0;
            c.weighty = 1;
            panel.add(Box.createGlue(), c);
            return panel;
        }
    }

    // ---- General ----

    private JComponent general() {
        Form f = new Form();
        f.header(Texts.t("settings.general.language"));
        JComboBox<String> lang = new JComboBox<>(Texts.LANGUAGES);
        lang.setName("language");
        lang.setRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> list, Object value, int index, boolean sel, boolean focus) {
                super.getListCellRendererComponent(list, value, index, sel, focus);
                setText("es".equals(value) ? "Espa\u00f1ol" : "English");
                return this;
            }
        });
        lang.setSelectedItem(language);
        lang.addActionListener(e -> language = (String) lang.getSelectedItem());
        fixed(lang, 160);
        f.row(Texts.t("toolbar.language"), lang);

        f.header(Texts.t("settings.general.map"));
        JCheckBox cg = Fields.check(Texts.t("menu.view.chunkGrid"));
        cg.setSelected(chunkGrid);
        cg.addActionListener(e -> chunkGrid = cg.isSelected());
        f.row(null, cg);
        JCheckBox rg = Fields.check(Texts.t("menu.view.regionGrid"));
        rg.setSelected(regionGrid);
        rg.addActionListener(e -> regionGrid = rg.isSelected());
        f.row(null, rg);
        JSlider slider = new JSlider(20, 80, opacity);
        slider.setName("opacity");
        slider.setUI(new FlatSliderUI(slider));
        slider.setOpaque(false);
        slider.setPreferredSize(new Dimension(220, 26));
        JLabel value = Fields.label(opacity + " %", Theme.TEXT);
        slider.addChangeListener(e -> {
            opacity = slider.getValue();
            value.setText(opacity + " %");
            Theme.regionOpacity = opacity / 100f; // live on the map
            repaintOwner();
        });
        JPanel op = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        op.setOpaque(false);
        op.add(slider);
        op.add(Box.createHorizontalStrut(10));
        op.add(value);
        f.row(Texts.t("settings.general.opacity"), op);

        f.header(Texts.t("settings.general.text"));
        JComboBox<Integer> size = new JComboBox<>();
        size.setName("textSize");
        for (int t : TEXT_SIZES) size.addItem(t);
        size.setRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> list, Object v, int index, boolean sel, boolean focus) {
                super.getListCellRendererComponent(list, v, index, sel, focus);
                setText(v + " %");
                return this;
            }
        });
        size.setSelectedItem(textSize);
        size.addActionListener(e -> textSize = (Integer) size.getSelectedItem());
        fixed(size, 100);
        f.row(Texts.t("settings.general.textSize"), size);

        // region names on the map: one zoom for every name (step 4)
        JComboBox<Integer> lz = new JComboBox<>();
        lz.setName("labelsZoom");
        for (int z : com.jordi.trikivalscreatures.regiontool.data.Settings.LABEL_ZOOMS) lz.addItem(z);
        lz.setRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> list, Object v, int index, boolean sel, boolean focus) {
                super.getListCellRendererComponent(list, v, index, sel, focus);
                setText(v + " %");
                return this;
            }
        });
        lz.setSelectedItem(labelsZoom);
        lz.addActionListener(e -> labelsZoom = (Integer) lz.getSelectedItem());
        fixed(lz, 100);
        f.row(Texts.t("settings.general.labelsZoom"), lz);
        return f.done();
    }

    private static void fixed(JComponent c, int width) {
        c.setPreferredSize(new Dimension(Math.round(width * Theme.scale()), Math.round(28 * Theme.scale())));
    }

    /** Flat slider: a thin track filled with the accent up to the knob. */
    private static final class FlatSliderUI extends javax.swing.plaf.basic.BasicSliderUI {
        FlatSliderUI(JSlider s) {
            super(s);
        }

        @Override
        public void paintTrack(Graphics g) {
            Graphics2D g2 = Icons.smooth(g);
            int y = trackRect.y + trackRect.height / 2 - 2;
            g2.setColor(Theme.BORDER);
            g2.fillRoundRect(trackRect.x, y, trackRect.width, 4, 4, 4);
            g2.setColor(Theme.ACCENT);
            g2.fillRoundRect(trackRect.x, y, thumbRect.x + thumbRect.width / 2 - trackRect.x, 4, 4, 4);
            g2.dispose();
        }

        @Override
        public void paintThumb(Graphics g) {
            Graphics2D g2 = Icons.smooth(g);
            int d = Math.min(thumbRect.width, thumbRect.height) - 2;
            int x = thumbRect.x + (thumbRect.width - d) / 2, y = thumbRect.y + (thumbRect.height - d) / 2;
            g2.setColor(Theme.ACCENT);
            g2.fillOval(x, y, d, d);
            g2.setColor(Theme.BG);
            g2.drawOval(x, y, d, d);
            g2.dispose();
        }

        @Override
        public void paintFocus(Graphics g) {
        }

        @Override
        protected Dimension getThumbSize() {
            return new Dimension(16, 16);
        }
    }

    // ---- Shortcuts ----

    private JComponent shortcuts() {
        JPanel page = new JPanel(new BorderLayout(0, 8));
        page.setOpaque(false);
        shortcutRows = new Dialogs.TrackingPanel(new GridBagLayout());
        shortcutRows.setBackground(Theme.PANEL);
        fillShortcuts();
        JScrollPane sp = new JScrollPane(shortcutRows);
        sp.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        sp.setBorder(BorderFactory.createLineBorder(Theme.BORDER));
        sp.getVerticalScrollBar().setUnitIncrement(16);
        page.add(sp, BorderLayout.CENTER);
        JPanel bottom = new JPanel(new BorderLayout(8, 4));
        bottom.setOpaque(false);
        shortcutError.setForeground(Theme.ERROR);
        shortcutError.setFont(Theme.fontSmall);
        bottom.add(shortcutError, BorderLayout.NORTH);
        JLabel help = Fields.label("<html>" + Texts.t("settings.shortcuts.help") + "</html>", Theme.TEXT_FAINT);
        help.setFont(Theme.fontSmall);
        bottom.add(help, BorderLayout.CENTER);
        JButton restore = Fields.button(Texts.t("settings.shortcuts.restore"), "plain");
        restore.addActionListener(e -> {
            stopCapture();
            for (Shortcuts.Action a : Shortcuts.Action.values()) keys.put(a, a.defaultKey);
            fillShortcuts();
        });
        bottom.add(restore, BorderLayout.EAST);
        page.add(bottom, BorderLayout.SOUTH);
        return page;
    }

    private void fillShortcuts() {
        JPanel p = shortcutRows;
        p.removeAll();
        GridBagConstraints c = new GridBagConstraints();
        c.gridy = 0;
        c.anchor = GridBagConstraints.WEST;
        for (Shortcuts.Menu menu : Shortcuts.Menu.values()) {
            sectionTitle(p, c, Texts.t("menu." + menu.name().toLowerCase(Locale.ROOT)));
            for (Shortcuts.Action a : Shortcuts.Action.values()) {
                if (a.menu != menu) continue;
                JLabel what = Fields.label(Texts.t(a.textKey).replace("\u2026", ""), Theme.TEXT);
                c.gridx = 0;
                c.weightx = 1;
                c.fill = GridBagConstraints.HORIZONTAL;
                c.insets = new Insets(2, 18, 2, 8);
                p.add(what, c);
                JButton key = keyButton(a);
                c.gridx = 1;
                c.weightx = 0;
                c.fill = GridBagConstraints.NONE;
                c.insets = new Insets(2, 0, 2, 4);
                p.add(key, c);
                Fields.IconButton reset = Fields.iconButton(Icons.tool(Icons.Tool.UNDO), false);
                reset.setToolTipText(Texts.t("settings.shortcuts.resetOne", Shortcuts.describe(a.defaultKey).isEmpty()
                        ? "\u2014" : Shortcuts.describe(a.defaultKey)));
                reset.setVisible(!Objects.equals(keys.get(a), a.defaultKey));
                reset.setName("reset-" + a.name());
                reset.addActionListener(e -> {
                    stopCapture();
                    Shortcuts.Action other = a.defaultKey == null ? null : Shortcuts.user(keys, a.defaultKey, a);
                    if (other != null && !askSwap(a, a.defaultKey, other)) return;
                    if (other != null) keys.put(other, keys.get(a));
                    keys.put(a, a.defaultKey);
                    fillShortcuts();
                });
                JPanel holder = new JPanel(new BorderLayout());
                holder.setOpaque(false);
                holder.setPreferredSize(new Dimension(30, 28));
                holder.add(reset, BorderLayout.CENTER);
                c.gridx = 2;
                c.insets = new Insets(2, 0, 2, 10);
                p.add(holder, c);
                c.gridy++;
            }
        }
        sectionTitle(p, c, Texts.t("shortcuts.mouse"));
        for (String k : new String[]{"left", "right", "middle", "wheel", "shiftClick", "ctrlClick"}) {
            c.gridx = 0;
            c.weightx = 1;
            c.fill = GridBagConstraints.HORIZONTAL;
            c.insets = new Insets(3, 18, 3, 8);
            p.add(Fields.label(Texts.t("shortcuts.mouse." + k), Theme.TEXT_FAINT), c);
            c.gridx = 1;
            c.gridwidth = 2;
            c.weightx = 0;
            c.fill = GridBagConstraints.NONE;
            c.anchor = GridBagConstraints.EAST;
            c.insets = new Insets(3, 0, 3, 14);
            p.add(Fields.label(Texts.t("shortcuts.mouse." + k + ".key"), Theme.TEXT_FAINT), c);
            c.anchor = GridBagConstraints.WEST;
            c.gridwidth = 1;
            c.gridy++;
        }
        c.gridx = 0;
        c.weighty = 1;
        p.add(Box.createGlue(), c);
        p.revalidate();
        p.repaint();
    }

    private static void sectionTitle(JPanel p, GridBagConstraints c, String title) {
        JLabel l = new JLabel(title);
        l.setFont(Theme.fontBold);
        l.setForeground(Theme.ACCENT);
        c.gridx = 0;
        c.gridwidth = 3;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.weightx = 1;
        c.insets = new Insets(c.gridy == 0 ? 10 : 14, 10, 4, 10);
        p.add(l, c);
        c.gridy++;
        c.gridwidth = 1;
    }

    /** The key of an action; click it, then press the new key. */
    private JButton keyButton(Shortcuts.Action a) {
        boolean waiting = capturing == a;
        String text = waiting ? Texts.t("settings.shortcuts.press") : keys.get(a) == null ? Texts.t("settings.shortcuts.none")
                : Shortcuts.describe(keys.get(a));
        JButton b = Fields.button(text, waiting ? "primary" : "plain");
        b.setName("key-" + a.name());
        b.setPreferredSize(new Dimension(Math.round(150 * Theme.scale()), Math.round(26 * Theme.scale())));
        if (keys.get(a) == null && !waiting) b.setForeground(Theme.TEXT_FAINT);
        b.setFocusTraversalKeysEnabled(false); // Tab must reach the key listener while waiting
        b.addActionListener(e -> {
            if (capturing == a) return;
            stopCapture();
            capturing = a;
            shortcutError.setText(" ");
            // shown in place (rebuilding the rows would take the keyboard away from this button)
            JButton now = findKey(a);
            if (now != null) {
                now.setText(Texts.t("settings.shortcuts.press"));
                now.setBackground(Theme.ACCENT);
                now.setForeground(Theme.BG);
                now.requestFocusInWindow();
            }
        });
        b.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                if (capturing != a) return;
                e.consume();
                captured(a, e);
            }
        });
        b.addFocusListener(new java.awt.event.FocusAdapter() {
            @Override
            public void focusLost(java.awt.event.FocusEvent e) {
                if (capturing == a && !e.isTemporary()) {
                    javax.swing.SwingUtilities.invokeLater(() -> {
                        if (capturing == a && !isOwnKeyFocused(a)) stopCapture();
                    });
                }
            }
        });
        return b;
    }

    private boolean isOwnKeyFocused(Shortcuts.Action a) {
        Component f = java.awt.KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
        return f != null && ("key-" + a.name()).equals(f.getName());
    }

    private JButton findKey(Shortcuts.Action a) {
        for (Component k : shortcutRows.getComponents()) {
            if (k instanceof JButton b && ("key-" + a.name()).equals(k.getName())) return b;
        }
        return null;
    }

    private void stopCapture() {
        if (capturing == null) return;
        capturing = null;
        if (shortcutRows != null) fillShortcuts();
    }

    /** A key pressed while an action waits for its new shortcut. */
    private void captured(Shortcuts.Action a, KeyEvent e) {
        int code = e.getKeyCode();
        if (code == KeyEvent.VK_SHIFT || code == KeyEvent.VK_CONTROL || code == KeyEvent.VK_ALT || code == KeyEvent.VK_META
                || code == KeyEvent.VK_ALT_GRAPH) return; // wait for the real key
        int mods = e.getModifiersEx() & (InputEvent.SHIFT_DOWN_MASK | InputEvent.CTRL_DOWN_MASK | InputEvent.ALT_DOWN_MASK
                | InputEvent.META_DOWN_MASK);
        if (mods == 0 && code == KeyEvent.VK_ESCAPE) {
            stopCapture();
            return;
        }
        if (mods == 0 && code == KeyEvent.VK_BACK_SPACE) {
            keys.put(a, null);
            stopCapture();
            return;
        }
        KeyStroke k = KeyStroke.getKeyStroke(code, mods);
        if (!Shortcuts.allowed(k)) {
            shortcutError.setText(Texts.t("settings.shortcuts.notAllowed", Shortcuts.describe(k)));
            stopCapture();
            return;
        }
        Shortcuts.Action other = Shortcuts.user(keys, k, a);
        capturing = null;
        if (other != null) {
            if (askSwap(a, k, other)) {
                keys.put(other, keys.get(a));
                keys.put(a, k);
            }
        } else {
            keys.put(a, k);
        }
        shortcutError.setText(" ");
        fillShortcuts();
    }

    /** The clash pop-up: "Ctrl+G is used by Go To" with Swap / Cancel. True = swap. */
    private boolean askSwap(Shortcuts.Action a, KeyStroke k, Shortcuts.Action other) {
        KeyStroke old = keys.get(a);
        String otherName = Texts.t(other.textKey).replace("\u2026", "");
        String msg = Texts.t("settings.shortcuts.clash", Shortcuts.describe(k), otherName)
                + "\n" + (old == null ? Texts.t("settings.shortcuts.clashNone", otherName)
                : Texts.t("settings.shortcuts.clashSwap", otherName, Shortcuts.describe(old)));
        Object[] options = {Texts.t("settings.shortcuts.swap"), Texts.t("dialog.cancel")};
        int r = JOptionPane.showOptionDialog(this, msg, Texts.t("settings.shortcuts.clashTitle"), JOptionPane.YES_NO_OPTION,
                JOptionPane.WARNING_MESSAGE, null, options, options[0]);
        return r == 0;
    }

    // ---- Theme ----

    private JComponent themePage() {
        Form f = new Form();
        f.header(Texts.t("settings.theme.theme"));
        JPanel choices = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        choices.setOpaque(false);
        ButtonGroup g = new ButtonGroup();
        for (String t : THEMES) {
            JRadioButton r = Fields.radio(Texts.t("settings.theme." + t));
            r.setName("theme-" + t);
            r.setSelected(t.equals(theme));
            r.addActionListener(e -> {
                theme = t;
                showTheme();
            });
            g.add(r);
            choices.add(r);
            choices.add(Box.createHorizontalStrut(14));
        }
        f.row(null, choices);

        f.header(Texts.t("settings.theme.custom"));
        JPanel tools = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        tools.setOpaque(false);
        tools.add(Fields.label(Texts.t("settings.theme.copyFrom"), Theme.TEXT_DIM));
        tools.add(Box.createHorizontalStrut(8));
        JComboBox<String> from = new JComboBox<>(new String[]{"dark", "light", "high-contrast"});
        from.setRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> list, Object v, int index, boolean sel, boolean focus) {
                super.getListCellRendererComponent(list, v, index, sel, focus);
                setText(Texts.t("settings.theme." + v));
                return this;
            }
        });
        fixed(from, 150);
        tools.add(from);
        tools.add(Box.createHorizontalStrut(6));
        JButton copy = Fields.button(Texts.t("settings.theme.copy"), "plain");
        copy.addActionListener(e -> {
            custom = Theme.colours(Theme.Preset.of((String) from.getSelectedItem()));
            useCustom();
        });
        tools.add(copy);
        tools.add(Box.createHorizontalStrut(18));
        JButton export = Fields.button(Texts.t("settings.theme.export"), "plain");
        export.addActionListener(e -> exportTheme());
        tools.add(export);
        tools.add(Box.createHorizontalStrut(6));
        JButton imp = Fields.button(Texts.t("settings.theme.import"), "plain");
        imp.addActionListener(e -> importTheme());
        tools.add(imp);
        f.row(null, tools);

        JPanel grid = new JPanel(new GridBagLayout());
        grid.setOpaque(false);
        GridBagConstraints c = new GridBagConstraints();
        c.anchor = GridBagConstraints.WEST;
        int i = 0;
        for (Theme.Role r : Theme.Role.values()) {
            c.gridx = (i % 2) * 2;
            c.gridy = i / 2;
            c.insets = new Insets(3, 0, 3, 8);
            grid.add(swatch(r), c);
            c.gridx++;
            c.insets = new Insets(3, 0, 3, 24);
            grid.add(Fields.label(Texts.t(r.textKey()), Theme.TEXT), c);
            i++;
        }
        f.row(null, grid);
        JLabel note = Fields.label(Texts.t("settings.theme.note"), Theme.TEXT_FAINT);
        note.setFont(Theme.fontSmall);
        f.row(null, note);
        return f.done();
    }

    /** A colour square showing the role's current colour; click to pick another one. */
    private JButton swatch(Theme.Role r) {
        JButton b = new JButton() {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = Icons.smooth(g);
                g2.setColor(new Color(r.colour.getRGB() | 0xFF000000));
                g2.fillRoundRect(1, 1, getWidth() - 2, getHeight() - 2, 6, 6);
                g2.setColor(Theme.TEXT_DIM);
                g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 6, 6);
                g2.dispose();
            }
        };
        b.setName("swatch-" + r.name());
        b.setPreferredSize(new Dimension(34, 22));
        b.setContentAreaFilled(false);
        b.setBorder(BorderFactory.createEmptyBorder());
        b.setFocusPainted(false);
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        b.setToolTipText(Settings.colourText(r.colour.getRGB()));
        b.addActionListener(e -> {
            Color picked = JColorChooser.showDialog(this, Texts.t(r.textKey()), new Color(r.colour.getRGB() & 0xFFFFFF));
            if (picked != null) setColour(r, picked.getRGB() & 0xFFFFFF);
        });
        return b;
    }

    /** Changes one colour of the custom theme (switching to Custom, from what's showing now) and shows it everywhere. */
    public void setColour(Theme.Role r, int rgb) {
        if (!CUSTOM.equals(theme)) custom = Theme.current();
        custom.put(r, rgb);
        useCustom();
    }

    private void useCustom() {
        theme = CUSTOM;
        showTheme();
        build(); // the radio buttons and swatch tooltips
    }

    /** Shows the chosen theme in the whole app right away. */
    private void showTheme() {
        Theme.Preset p = Theme.Preset.of(theme);
        Theme.setColours(p != null ? Theme.colours(p) : custom);
    }

    private void exportTheme() {
        JFileChooser fc = new JFileChooser();
        fc.setDialogTitle(Texts.t("settings.theme.export"));
        fc.setSelectedFile(new File("trikivals-theme.json"));
        if (fc.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return;
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("format", 1);
        root.put("type", "trikivals-region-tool-theme");
        Map<String, Object> colours = new LinkedHashMap<>();
        for (Map.Entry<String, Integer> e : Theme.toNames(Theme.current()).entrySet()) colours.put(e.getKey(), Settings.colourText(e.getValue()));
        root.put("colours", colours);
        File file = fc.getSelectedFile();
        if (!file.getName().toLowerCase(Locale.ROOT).endsWith(".json")) file = new File(file.getParentFile(), file.getName() + ".json");
        try {
            Files.writeString(file.toPath(), Json.write(root), StandardCharsets.UTF_8);
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, Texts.t("settings.theme.exportError", ex.getMessage()), Texts.t("error.title"), JOptionPane.ERROR_MESSAGE);
        }
    }

    private void importTheme() {
        JFileChooser fc = new JFileChooser();
        fc.setDialogTitle(Texts.t("settings.theme.import"));
        if (fc.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) return;
        Map<Theme.Role, Integer> read = readTheme(fc.getSelectedFile());
        if (read == null) {
            JOptionPane.showMessageDialog(this, Texts.t("settings.theme.importError"), Texts.t("error.title"), JOptionPane.ERROR_MESSAGE);
            return;
        }
        custom = read;
        useCustom();
    }

    /** Reads a theme file (Export's format); null if it isn't one. Missing colours come from Dark. */
    public static Map<Theme.Role, Integer> readTheme(File f) {
        try {
            Map<String, Object> root = Json.obj(Json.parse(Files.readString(f.toPath(), StandardCharsets.UTF_8)));
            Map<String, Object> colours = root == null ? null : Json.obj(root.get("colours"));
            if (colours == null) return null;
            Map<String, Integer> named = new LinkedHashMap<>();
            for (Map.Entry<String, Object> e : colours.entrySet()) {
                Integer rgb = Settings.parseColour(Json.str(e.getValue()));
                if (rgb != null) named.put(e.getKey(), rgb);
            }
            return named.isEmpty() ? null : Theme.fromNames(named);
        } catch (Exception e) {
            return null;
        }
    }

    // ---- Cancel / Apply ----

    private void repaintOwner() {
        if (getOwner() != null) getOwner().repaint();
    }

    private void cancel() {
        stopCapture();
        Theme.Preset p = Theme.Preset.of(savedTheme);
        Theme.setColours(p != null ? Theme.colours(p) : savedCustom);
        Theme.regionOpacity = savedOpacity / 100f;
        repaintOwner();
        dispose();
    }

    /** Saves everything and updates the main window; this becomes the new Cancel point. */
    public void apply() {
        stopCapture();
        boolean newLanguage = !language.equals(settings.language);
        settings.language = language;
        settings.chunkGrid = chunkGrid;
        settings.regionGrid = regionGrid;
        settings.regionOpacity = opacity;
        settings.labelsFromZoom = labelsZoom;
        settings.theme = theme;
        settings.customColours.clear();
        settings.customColours.putAll(Theme.toNames(custom));
        Shortcuts.setAll(keys);
        settings.shortcuts.clear();
        settings.shortcuts.putAll(Shortcuts.changes());
        boolean newSize = settings.textSize != textSize;
        settings.textSize = textSize;
        settings.save();
        if (newLanguage) Texts.load(language);
        if (newSize) Theme.setScale(textSize / 100f);
        Theme.regionOpacity = opacity / 100f;
        savedTheme = theme;
        savedCustom = new EnumMap<>(custom);
        savedOpacity = opacity;
        onApplied.run();
        if (newLanguage || newSize) {
            build();
            if (newSize) setSize(Math.round(680 * Theme.scale()), Math.round(640 * Theme.scale()));
        }
    }
}
