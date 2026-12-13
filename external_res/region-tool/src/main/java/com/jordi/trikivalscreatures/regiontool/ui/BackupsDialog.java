package com.jordi.trikivalscreatures.regiontool.ui;

import com.jordi.trikivalscreatures.regiontool.save.Backups;

import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.KeyStroke;
import javax.swing.ListCellRenderer;
import javax.swing.ListSelectionModel;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.awt.event.KeyEvent;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * File > Backups (claude/region-tool.md, step 3, answer D): this world's backups (newest first) with Restore,
 * Open Folder (the backups folder in the tool's data folder), Clear World Backups and Clear All Backups.
 */
public final class BackupsDialog extends JDialog {

    private final Path world;
    private final Consumer<Backups.Info> onRestore;
    private final DefaultListModel<Backups.Info> items = new DefaultListModel<>();
    private final JList<Backups.Info> list = new JList<>(items);
    private final JButton restore = Fields.button(Texts.t("backups.restore"), "primary");
    private final JButton clearWorld = Fields.button(Texts.t("backups.clearWorld"), "plain");
    private final JLabel empty = Fields.label(" ", Theme.TEXT_DIM);

    /** {@code world} may be null (no world open): then only the folder and Clear All work. */
    public BackupsDialog(JFrame owner, Path world, String worldName, Consumer<Backups.Info> onRestore) {
        super(owner, Texts.t("backups.title"), true);
        this.world = world;
        this.onRestore = onRestore;
        JPanel root = new JPanel(new BorderLayout(0, 10));
        root.setBackground(Theme.PANEL);
        root.setBorder(BorderFactory.createEmptyBorder(14, 16, 14, 16));

        JPanel head = new JPanel(new BorderLayout(0, 4));
        head.setOpaque(false);
        JLabel title = new JLabel(world == null ? Texts.t("backups.noWorld") : Texts.t("backups.of", worldName));
        title.setFont(Theme.fontBold);
        title.setForeground(Theme.TEXT);
        head.add(title, BorderLayout.NORTH);
        JLabel where = Fields.label(Texts.t("backups.where", Backups.KEEP, Backups.root().toString()), Theme.TEXT_FAINT);
        where.setFont(Theme.fontSmall);
        head.add(where, BorderLayout.SOUTH);
        root.add(head, BorderLayout.NORTH);

        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setBackground(Theme.FIELD);
        list.setCellRenderer(new Row());
        list.addListSelectionListener(e -> restore.setEnabled(list.getSelectedValue() != null));
        JScrollPane sp = new JScrollPane(list);
        sp.setBorder(BorderFactory.createLineBorder(Theme.BORDER));
        sp.setPreferredSize(new Dimension(Math.round(560 * Theme.scale()), Math.round(300 * Theme.scale())));
        JPanel centre = new JPanel(new BorderLayout(0, 6));
        centre.setOpaque(false);
        centre.add(sp, BorderLayout.CENTER);
        empty.setFont(Theme.fontSmall);
        centre.add(empty, BorderLayout.SOUTH);
        root.add(centre, BorderLayout.CENTER);

        JPanel buttons = new JPanel(new BorderLayout());
        buttons.setOpaque(false);
        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        left.setOpaque(false);
        JButton folder = Fields.button(Texts.t("backups.openFolder"), "plain");
        folder.addActionListener(e -> openFolder());
        JButton clearAll = Fields.button(Texts.t("backups.clearAll"), "danger");
        clearWorld.addActionListener(e -> clearWorld());
        clearAll.addActionListener(e -> clearAll());
        left.add(folder);
        left.add(clearWorld);
        left.add(clearAll);
        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        right.setOpaque(false);
        JButton close = Fields.button(Texts.t("dialog.close"), "plain");
        close.addActionListener(e -> dispose());
        restore.addActionListener(e -> {
            Backups.Info b = list.getSelectedValue();
            if (b == null) return;
            dispose();
            onRestore.accept(b);
        });
        right.add(close);
        right.add(restore);
        buttons.add(left, BorderLayout.WEST);
        buttons.add(right, BorderLayout.EAST);
        root.add(buttons, BorderLayout.SOUTH);
        setContentPane(root);
        getRootPane().registerKeyboardAction(e -> dispose(), KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);
        fill();
        pack();
        setLocationRelativeTo(owner);
    }

    private void fill() {
        items.clear();
        if (world != null) for (Backups.Info b : Backups.list(world)) items.addElement(b);
        restore.setEnabled(false);
        clearWorld.setEnabled(world != null && !items.isEmpty());
        empty.setText(world == null ? " " : items.isEmpty() ? Texts.t("backups.none") : Texts.t("backups.total", size(Backups.size(Backups.worldFolder(world)))));
    }

    private void openFolder() {
        Path dir = world != null ? Backups.worldFolder(world) : Backups.root();
        try {
            if (!Files.isDirectory(dir)) dir = Backups.root();
            Files.createDirectories(dir);
            java.awt.Desktop.getDesktop().open(dir.toFile());
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, Texts.t("backups.folderError", dir.toString()), Texts.t("backups.title"), JOptionPane.INFORMATION_MESSAGE);
        }
    }

    private void clearWorld() {
        long bytes = Backups.size(Backups.worldFolder(world));
        if (!ask(Texts.t("backups.clearWorldAsk", items.size(), size(bytes)))) return;
        Backups.clearWorld(world);
        fill();
    }

    private void clearAll() {
        long bytes = Backups.size(Backups.root());
        if (!ask(Texts.t("backups.clearAllAsk", size(bytes)))) return;
        Backups.clearAll();
        fill();
    }

    private boolean ask(String msg) {
        Object[] options = {Texts.t("backups.clear"), Texts.t("dialog.cancel")};
        return JOptionPane.showOptionDialog(this, msg, Texts.t("backups.title"), JOptionPane.YES_NO_OPTION,
                JOptionPane.WARNING_MESSAGE, null, options, options[1]) == 0;
    }

    /** "12,3 MB" in the UI language. */
    public static String size(long bytes) {
        if (bytes < 1024 * 1024) return String.format(Locale.getDefault(), "%.0f KB", Math.max(1, bytes) / 1024.0);
        return String.format(Locale.getDefault(), "%.1f MB", bytes / (1024.0 * 1024.0));
    }

    /** One backup: date and time, why it was made, how many files and how big. */
    private static final class Row extends JPanel implements ListCellRenderer<Backups.Info> {
        private final JLabel when = new JLabel(), what = new JLabel();
        private boolean selected;

        Row() {
            super(new BorderLayout(0, 2));
            setBorder(BorderFactory.createEmptyBorder(6, 10, 6, 10));
            when.setFont(Theme.fontBold);
            what.setFont(Theme.fontSmall);
            add(when, BorderLayout.NORTH);
            add(what, BorderLayout.SOUTH);
        }

        @Override
        public Component getListCellRendererComponent(JList<? extends Backups.Info> l, Backups.Info b, int index, boolean sel, boolean focus) {
            selected = sel;
            when.setText(DateTimeFormatter.ofPattern("dd/MM/yyyy  HH:mm:ss").format(b.created()));
            when.setForeground(Theme.TEXT);
            String reason = Texts.t("restore".equals(b.reason()) ? "backups.reason.restore" : "backups.reason.save");
            what.setText(reason + "  \u00b7  " + Texts.t("backups.files", b.files().size()) + "  \u00b7  " + BackupsDialog.size(b.bytes()));
            what.setForeground(Theme.TEXT_DIM);
            return this;
        }

        @Override
        protected void paintComponent(Graphics g) {
            g.setColor(selected ? Theme.ACCENT_DIM : Theme.FIELD);
            g.fillRect(0, 0, getWidth(), getHeight());
            g.setColor(Theme.BORDER);
            g.fillRect(0, getHeight() - 1, getWidth(), 1);
        }
    }
}
