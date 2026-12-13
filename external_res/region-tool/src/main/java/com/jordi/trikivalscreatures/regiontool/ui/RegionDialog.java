package com.jordi.trikivalscreatures.regiontool.ui;

import com.jordi.trikivalscreatures.regiontool.data.CreatureCatalog;
import com.jordi.trikivalscreatures.regiontool.data.RegionCatalog;
import com.jordi.trikivalscreatures.regiontool.data.RegionCatalog.Entry;
import com.jordi.trikivalscreatures.regiontool.data.RegionCatalog.Kind;
import com.jordi.trikivalscreatures.regiontool.data.SpawnRow;
import com.jordi.trikivalscreatures.regiontool.edit.Kebab;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.KeyStroke;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.List;

/**
 * The Create / Edit pop-up (design: claude/region-tool.md, "Create / Edit pop-up" and "Creature spawn data").
 * Name, id (filled from the name with Jordi's rules), group, type, and the Creatures section. Validates on
 * Create/Save with the agreed red messages. The caller applies the result ({@link #result()}).
 */
public final class RegionDialog extends JDialog {

    /** What the user chose: an edited copy to save, a delete, or nothing (cancel). */
    public record Result(Entry entry, boolean delete) {
    }

    private final RegionCatalog catalog;
    private final CreatureCatalog creatures;
    private final Entry original; // null when creating
    private final boolean locked; // id and type can't change: used in chunks

    private final JLabel title = new JLabel();
    private final JComboBox<Kind> type = new JComboBox<>(Kind.values());
    private final Fields.HintField name = new Fields.HintField("", 24);
    private final Fields.HintField id = new Fields.HintField("", 24);
    private final JComboBox<String> group = new JComboBox<>();
    private final JPanel rows = new JPanel();
    private final JButton addCreature = Fields.button("", "plain");
    private final JLabel error = new JLabel(" ");
    private final List<CreatureRow> creatureRows = new ArrayList<>();

    private boolean idFollowsName;
    private boolean settingId;
    private Result result;

    public static Result show(JFrame owner, RegionCatalog catalog, CreatureCatalog creatures, Kind kind, Entry editing) {
        RegionDialog d = new RegionDialog(owner, catalog, creatures, kind, editing);
        d.setVisible(true);
        return d.result;
    }

    private RegionDialog(JFrame owner, RegionCatalog catalog, CreatureCatalog creatures, Kind kind, Entry editing) {
        super(owner, true);
        this.catalog = catalog;
        this.creatures = creatures;
        this.original = editing;
        this.locked = editing != null && editing.chunkCount > 0;
        setTitle(Texts.t("app.title"));
        JPanel root = new JPanel(new BorderLayout(0, 12));
        root.setBackground(Theme.PANEL);
        root.setBorder(BorderFactory.createEmptyBorder(16, 18, 14, 18));
        setContentPane(root);

        // header: title + type
        JPanel head = new JPanel(new BorderLayout());
        head.setOpaque(false);
        title.setFont(Theme.fontTitle.deriveFont(Theme.size(16f)));
        title.setForeground(Theme.TEXT);
        head.add(title, BorderLayout.WEST);
        type.setSelectedItem(editing != null ? editing.kind : kind);
        type.setRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> l, Object v, int i, boolean s, boolean f) {
                super.getListCellRendererComponent(l, v, i, s, f);
                setText(Texts.t(v == Kind.REGION ? "dialog.type.region" : "dialog.type.subregion"));
                return this;
            }
        });
        type.setPreferredSize(new Dimension(140, 28));
        type.setEnabled(!locked);
        type.addActionListener(e -> updateTitle());
        head.add(type, BorderLayout.EAST);
        root.add(head, BorderLayout.NORTH);

        // form
        JPanel form = new JPanel(new GridBagLayout());
        form.setOpaque(false);
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(4, 0, 4, 10);
        c.anchor = GridBagConstraints.WEST;
        c.gridx = 0;
        c.gridy = 0;
        form.add(Fields.label(Texts.t("dialog.name"), Theme.TEXT_DIM), c);
        c.gridx = 1;
        c.weightx = 1;
        c.fill = GridBagConstraints.HORIZONTAL;
        form.add(name, c);

        c.gridy = 1;
        c.gridx = 0;
        c.weightx = 0;
        c.fill = GridBagConstraints.NONE;
        c.insets = new Insets(0, 18, 4, 10);
        JLabel idLabel = Fields.label(Texts.t("dialog.id"), Theme.TEXT_FAINT);
        idLabel.setFont(Theme.fontSmall);
        form.add(idLabel, c);
        c.gridx = 1;
        c.weightx = 1;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.insets = new Insets(0, 18, 4, 10);
        id.setFont(Theme.font.deriveFont(Theme.size(12f)));
        form.add(id, c);
        int y = 2;
        if (locked) {
            c.gridy = y++;
            c.gridx = 1;
            JLabel note = Fields.label(Texts.t("dialog.locked", editing.chunkCount), Theme.TEXT_DIM);
            note.setFont(Theme.fontSmall);
            form.add(note, c);
        }

        c.gridy = y++;
        c.gridx = 0;
        c.weightx = 0;
        c.fill = GridBagConstraints.NONE;
        c.insets = new Insets(8, 0, 4, 10);
        form.add(Fields.label(Texts.t("dialog.group"), Theme.TEXT_DIM), c);
        c.gridx = 1;
        c.weightx = 1;
        c.fill = GridBagConstraints.HORIZONTAL;
        group.setEditable(true);
        group.addItem("");
        for (String g : catalog.groups()) group.addItem(g);
        group.setSelectedItem(editing != null && editing.group != null ? editing.group : "");
        group.setToolTipText(Texts.t("dialog.groupHint"));
        form.add(group, c);

        // creatures
        c.gridy = y++;
        c.gridx = 0;
        c.gridwidth = 2;
        c.insets = new Insets(16, 0, 6, 0);
        form.add(Fields.header(Texts.t("dialog.creatures")), c);
        c.gridy = y++;
        c.insets = new Insets(0, 0, 0, 0);
        c.fill = GridBagConstraints.BOTH;
        c.weighty = 1;
        rows.setLayout(new BoxLayout(rows, BoxLayout.Y_AXIS));
        rows.setOpaque(false);
        JScrollPane sp = new JScrollPane(rows, JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED, JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        sp.setOpaque(false);
        sp.getViewport().setOpaque(false);
        sp.setBorder(BorderFactory.createEmptyBorder());
        sp.setPreferredSize(new Dimension(560, 220));
        sp.getVerticalScrollBar().setUnitIncrement(16);
        form.add(sp, c);
        c.gridy = y++;
        c.weighty = 0;
        c.fill = GridBagConstraints.NONE;
        c.insets = new Insets(6, 0, 0, 0);
        if (creatures.present) {
            addCreature.setText(Texts.t("dialog.addCreature"));
            addCreature.addActionListener(e -> showAddMenu());
            form.add(addCreature, c);
        } else {
            JLabel none = Fields.label(Texts.t(creatures.problem != null ? "dialog.creatureFileBroken" : "dialog.noCreatureFile"), Theme.TEXT_DIM);
            none.setFont(Theme.fontSmall);
            form.add(none, c);
        }
        root.add(form, BorderLayout.CENTER);

        // bottom: error + buttons
        JPanel bottom = new JPanel(new BorderLayout(0, 8));
        bottom.setOpaque(false);
        error.setForeground(Theme.ERROR);
        bottom.add(error, BorderLayout.NORTH);
        JPanel buttons = new JPanel(new BorderLayout());
        buttons.setOpaque(false);
        if (editing != null) {
            JButton delete = Fields.button(Texts.t("dialog.delete"), "danger");
            delete.addActionListener(e -> delete());
            buttons.add(delete, BorderLayout.WEST);
        }
        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        right.setOpaque(false);
        JButton cancel = Fields.button(Texts.t("dialog.cancel"), "plain");
        cancel.addActionListener(e -> dispose());
        JButton ok = Fields.button(Texts.t(editing != null ? "dialog.save" : "dialog.create"), "primary");
        ok.addActionListener(e -> confirm());
        right.add(cancel);
        right.add(ok);
        buttons.add(right, BorderLayout.EAST);
        bottom.add(buttons, BorderLayout.SOUTH);
        root.add(bottom, BorderLayout.SOUTH);
        getRootPane().setDefaultButton(ok);
        getRootPane().registerKeyboardAction(e -> dispose(), KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);

        // values and id rules
        if (editing != null) {
            name.setText(editing.name);
            setId(editing.id);
            for (SpawnRow r : editing.spawns) addRow(r);
        }
        idFollowsName = id.getText().isEmpty() || id.getText().equals(Kebab.of(name.getText()));
        id.setEnabled(!locked);
        Fields.filter(id, s -> {
            StringBuilder b = new StringBuilder();
            for (char ch : s.toCharArray()) b.append(Kebab.idChar(ch));
            return b.toString();
        }, 64);
        name.getDocument().addDocumentListener(listener(() -> {
            if (idFollowsName && !locked) setId(Kebab.of(name.getText()));
            clearError();
        }));
        id.getDocument().addDocumentListener(listener(() -> {
            if (!settingId) idFollowsName = id.getText().isEmpty() || id.getText().equals(Kebab.of(name.getText()));
            clearError();
        }));
        updateTitle();
        refreshAddButton();
        addWindowListener(new java.awt.event.WindowAdapter() {
            @Override
            public void windowOpened(java.awt.event.WindowEvent e) {
                name.requestFocusInWindow();
            }
        });
        pack();
        setMinimumSize(new Dimension(600, getHeight()));
        setLocationRelativeTo(owner);
    }

    public Result result() {
        return result;
    }

    private Kind kind() {
        return (Kind) type.getSelectedItem();
    }

    private String what() {
        return Texts.t(kind() == Kind.REGION ? "dialog.what.region" : "dialog.what.subregion");
    }

    private void updateTitle() {
        String key = original == null
                ? (kind() == Kind.REGION ? "dialog.title.createRegion" : "dialog.title.createSubregion")
                : (kind() == Kind.REGION ? "dialog.title.editRegion" : "dialog.title.editSubregion");
        title.setText(Texts.t(key));
        name.setHint(Texts.t(kind() == Kind.REGION ? "dialog.nameHint.region" : "dialog.nameHint.subregion"));
        id.setHint(Texts.t(kind() == Kind.REGION ? "dialog.idHint.region" : "dialog.idHint.subregion"));
    }

    private void setId(String text) {
        settingId = true;
        id.setText(text);
        settingId = false;
    }

    private void clearError() {
        error.setText(" ");
    }

    private static DocumentListener listener(Runnable r) {
        return new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { r.run(); }
            @Override public void removeUpdate(DocumentEvent e) { r.run(); }
            @Override public void changedUpdate(DocumentEvent e) { r.run(); }
        };
    }

    // ---- creature rows ----

    private void showAddMenu() {
        JPopupMenu menu = new JPopupMenu();
        for (CreatureCatalog.Creature cr : creatures.creatures) {
            if (creatureRows.stream().anyMatch(r -> r.creatureId.equals(cr.id()))) continue;
            JMenuItem item = new JMenuItem(cr.name(Texts.language()));
            item.addActionListener(e -> {
                addRow(new SpawnRow(cr.id(), 10, 0, 0, List.of()));
                creatureRows.get(creatureRows.size() - 1).weight.requestFocusInWindow();
                creatureRows.get(creatureRows.size() - 1).weight.selectAll();
            });
            menu.add(item);
        }
        menu.show(addCreature, 0, addCreature.getHeight());
    }

    private void refreshAddButton() {
        if (!creatures.present) return;
        long left = creatures.creatures.stream().filter(cr -> creatureRows.stream().noneMatch(r -> r.creatureId.equals(cr.id()))).count();
        addCreature.setEnabled(left > 0);
    }

    private void addRow(SpawnRow r) {
        CreatureRow row = new CreatureRow(r);
        creatureRows.add(row);
        rows.add(row);
        rows.revalidate();
        rows.repaint();
        refreshAddButton();
        clearError();
    }

    private void removeRow(CreatureRow row) {
        creatureRows.remove(row);
        rows.remove(row);
        rows.revalidate();
        rows.repaint();
        refreshAddButton();
    }

    /** One creature: weight, group min-max (empty = default) and variant check boxes. */
    private final class CreatureRow extends JPanel {
        final String creatureId;
        final String label;
        final Fields.HintField weight = Fields.number("", 4);
        final Fields.HintField min;
        final Fields.HintField max;
        final List<JCheckBox> variants = new ArrayList<>();

        CreatureRow(SpawnRow r) {
            creatureId = r.creature();
            CreatureCatalog.Creature info = creatures.byId(creatureId);
            label = info != null ? info.name(Texts.language()) : creatureId;
            setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
            setOpaque(true);
            setBackground(Theme.PANEL_ALT);
            setBorder(BorderFactory.createCompoundBorder(BorderFactory.createEmptyBorder(0, 0, 6, 0),
                    BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(Theme.BORDER), BorderFactory.createEmptyBorder(6, 10, 6, 6))));
            setAlignmentX(LEFT_ALIGNMENT);

            JPanel line = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
            line.setOpaque(false);
            JLabel n = new JLabel(label + (info == null ? "  (" + Texts.t("dialog.unknownCreature") + ")" : ""));
            n.setFont(Theme.fontBold);
            n.setForeground(info == null ? Theme.ERROR : Theme.TEXT);
            n.setPreferredSize(new Dimension(150, 24));
            line.add(n);
            line.add(Fields.label(Texts.t("dialog.weight"), Theme.TEXT_DIM));
            weight.setText(String.valueOf(r.weight()));
            weight.setPreferredSize(new Dimension(54, 26));
            weight.setToolTipText(Texts.t("dialog.weightHint"));
            line.add(weight);
            line.add(Box.createHorizontalStrut(8));
            line.add(Fields.label(Texts.t("dialog.groupSize"), Theme.TEXT_DIM));
            String dMin = info != null ? String.valueOf(info.defaultMin()) : "", dMax = info != null ? String.valueOf(info.defaultMax()) : "";
            min = Fields.number(dMin, 3);
            max = Fields.number(dMax, 3);
            if (r.hasGroup()) {
                min.setText(String.valueOf(r.minGroup()));
                max.setText(String.valueOf(r.maxGroup()));
            }
            min.setPreferredSize(new Dimension(40, 26));
            max.setPreferredSize(new Dimension(40, 26));
            min.setToolTipText(Texts.t("dialog.groupSizeHint"));
            max.setToolTipText(Texts.t("dialog.groupSizeHint"));
            line.add(min);
            line.add(Fields.label("\u2013", Theme.TEXT_DIM));
            line.add(max);
            JPanel row1 = new JPanel(new BorderLayout());
            row1.setOpaque(false);
            row1.add(line, BorderLayout.CENTER);
            JButton remove = Fields.cross(Texts.t("dialog.removeCreature"));
            remove.addActionListener(e -> removeRow(this));
            row1.add(remove, BorderLayout.EAST);
            row1.setAlignmentX(LEFT_ALIGNMENT);
            add(row1);

            if (info != null && !info.variants().isEmpty()) {
                JPanel v = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 2));
                v.setOpaque(false);
                JLabel vl = Fields.label(Texts.t("dialog.variants"), Theme.TEXT_DIM);
                vl.setToolTipText(Texts.t("dialog.variantsHint"));
                vl.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 4));
                v.add(vl);
                for (String name : info.variants()) {
                    JCheckBox cb = Fields.check(name);
                    cb.setSelected(r.variants().contains(name));
                    cb.setToolTipText(Texts.t("dialog.variantsHint"));
                    variants.add(cb);
                    v.add(cb);
                }
                v.setAlignmentX(LEFT_ALIGNMENT);
                add(v);
            }
            setMaximumSize(new Dimension(Integer.MAX_VALUE, getPreferredSize().height));
        }
    }

    // ---- confirm / delete ----

    private void fail(String key, Object... args) {
        error.setText(Texts.t(key, args));
    }

    private void confirm() {
        Kind k = kind();
        String n = name.getText().trim();
        String i = Kebab.of(id.getText());
        if (n.isEmpty()) {
            fail("dialog.error.noName", what());
            name.requestFocusInWindow();
            return;
        }
        Entry sameKindOriginal = original != null && original.kind == k ? original : null;
        if (catalog.nameTaken(k, n, sameKindOriginal)) {
            fail("dialog.error.nameTaken");
            name.requestFocusInWindow();
            return;
        }
        if (i.isEmpty()) {
            fail("dialog.error.noId", what());
            id.requestFocusInWindow();
            return;
        }
        if (catalog.idTaken(i, original)) {
            fail("dialog.error.idTaken");
            id.requestFocusInWindow();
            return;
        }
        List<SpawnRow> spawns = new ArrayList<>();
        for (CreatureRow r : creatureRows) {
            if (r.weight.getText().isEmpty()) {
                fail("dialog.error.weight", r.label);
                r.weight.requestFocusInWindow();
                return;
            }
            int w = Integer.parseInt(r.weight.getText());
            int a = 0, b = 0;
            boolean hasMin = !r.min.getText().isEmpty(), hasMax = !r.max.getText().isEmpty();
            if (hasMin != hasMax) {
                fail("dialog.error.groupBoth", r.label);
                (hasMin ? r.max : r.min).requestFocusInWindow();
                return;
            }
            if (hasMin) {
                a = Integer.parseInt(r.min.getText());
                b = Integer.parseInt(r.max.getText());
                if (a < 1) {
                    fail("dialog.error.groupMin", r.label);
                    r.min.requestFocusInWindow();
                    return;
                }
                if (a > b) {
                    fail("dialog.error.groupOrder", r.label);
                    r.min.requestFocusInWindow();
                    return;
                }
            }
            List<String> vs = new ArrayList<>();
            for (JCheckBox cb : r.variants) if (cb.isSelected()) vs.add(cb.getText());
            spawns.add(new SpawnRow(r.creatureId, w, a, b, vs));
        }
        Entry e = new Entry(k, i);
        e.name = n;
        Object g = group.getEditor().getItem();
        e.group = g == null || g.toString().isBlank() ? null : g.toString().trim();
        e.spawns = spawns;
        if (original != null) {
            e.visible = original.visible;
            e.chunkCount = original.chunkCount;
        }
        result = new Result(e, false);
        dispose();
    }

    private void delete() {
        String msg = original.chunkCount > 0
                ? Texts.t("dialog.deleteUsed", what(), original.name, original.chunkCount)
                : Texts.t("dialog.deleteUnused", what(), original.name);
        int answer = JOptionPane.showConfirmDialog(this, msg, Texts.t("dialog.delete"), JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
        if (answer == JOptionPane.YES_OPTION) {
            result = new Result(original, true);
            dispose();
        }
    }
}
