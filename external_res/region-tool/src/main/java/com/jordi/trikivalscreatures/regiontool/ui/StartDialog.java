package com.jordi.trikivalscreatures.regiontool.ui;

import com.jordi.trikivalscreatures.regiontool.data.Settings;
import com.jordi.trikivalscreatures.regiontool.world.WorldSave;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.KeyStroke;
import javax.swing.SwingConstants;
import javax.swing.TransferHandler;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.datatransfer.DataFlavor;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.File;
import java.nio.file.Path;
import java.util.List;

/**
 * "Abre un mundo": the tool is only used with a world open, so this pop-up is shown at start and after
 * File > Close World, and closing it (Salir, the window's X, Esc) quits the tool (claude/region-tool.md,
 * 2026-12-13 22:57). The 5 recent worlds (click one), a drop zone for a world folder or its level.dat,
 * Examinar... (the Windows folder picker) and the language.
 */
public final class StartDialog extends JDialog {

    /** What was chosen: a world (recent or dropped), Browse, or quit. */
    public record Choice(Path world, boolean browse, boolean quit) {
    }

    private final List<String> recent;
    private final Settings settings;
    private final Runnable onLanguage;
    private Choice choice = new Choice(null, false, true);
    private JLabel dropMessage;

    private StartDialog(JFrame owner, List<String> recent, Settings settings, Runnable onLanguage) {
        super(owner, true);
        this.recent = recent;
        this.settings = settings;
        this.onLanguage = onLanguage;
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                choice = new Choice(null, false, true);
            }
        });
        getRootPane().registerKeyboardAction(e -> dispose(), KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);
        build();
        setLocationRelativeTo(owner);
    }

    /** Shows the pop-up and returns the choice (never null). */
    public static Choice show(JFrame owner, List<String> recent, Settings settings, Runnable onLanguage) {
        StartDialog d = new StartDialog(owner, recent, settings, onLanguage);
        d.setVisible(true);
        return d.choice;
    }

    /** Builds the content (again after a language change). */
    private void build() {
        setTitle(Texts.t("start.title"));
        JPanel root = new JPanel(new BorderLayout(0, 12));
        root.setBackground(Theme.PANEL);
        root.setBorder(BorderFactory.createEmptyBorder(16, 18, 14, 18));

        // head: title + language
        JPanel head = new JPanel(new BorderLayout(12, 0));
        head.setOpaque(false);
        JLabel title = new JLabel(Texts.t("start.head"));
        title.setFont(Theme.fontTitle);
        title.setForeground(Theme.TEXT);
        head.add(title, BorderLayout.WEST);
        JPanel lang = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        lang.setOpaque(false);
        lang.add(Fields.label(Texts.t("toolbar.language"), Theme.TEXT_DIM));
        JComboBox<String> box = new JComboBox<>(Texts.LANGUAGES);
        box.setName("language");
        box.setRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> list, Object value, int index, boolean sel, boolean focus) {
                super.getListCellRendererComponent(list, value, index, sel, focus);
                setText("es".equals(value) ? "Espa\u00f1ol" : "English");
                return this;
            }
        });
        box.setSelectedItem(Texts.language());
        box.setFocusable(false);
        box.setPreferredSize(new Dimension(Math.round(110 * Theme.scale()), Math.round(28 * Theme.scale())));
        box.addActionListener(e -> {
            String l = (String) box.getSelectedItem();
            if (l == null || l.equals(Texts.language())) return;
            settings.language = l;
            settings.save();
            Texts.load(l);
            box.hidePopup();
            // after the open list has closed: rebuilding while it's still showing breaks Swing (Jordi, 23:09)
            javax.swing.SwingUtilities.invokeLater(() -> {
                onLanguage.run();
                build();
            });
        });
        lang.add(box);
        head.add(lang, BorderLayout.EAST);
        root.add(head, BorderLayout.NORTH);

        // recent worlds + drop zone
        JPanel centre = new JPanel();
        centre.setOpaque(false);
        centre.setLayout(new BoxLayout(centre, BoxLayout.Y_AXIS));
        JLabel recentTitle = Fields.label(Texts.t("start.recent"), Theme.ACCENT);
        recentTitle.setFont(Theme.fontBold);
        recentTitle.setAlignmentX(0);
        centre.add(recentTitle);
        centre.add(Box.createVerticalStrut(6));
        int shown = 0;
        for (String w : recent) {
            if (shown++ == 5) break;
            centre.add(row(Path.of(w)));
        }
        if (shown == 0) {
            JLabel none = Fields.label(Texts.t("start.noRecent"), Theme.TEXT_DIM);
            none.setBorder(BorderFactory.createEmptyBorder(6, 2, 6, 2));
            none.setAlignmentX(0);
            centre.add(none);
        }
        centre.add(Box.createVerticalStrut(12));
        centre.add(dropZone());
        root.add(centre, BorderLayout.CENTER);

        // buttons: Salir (quits) and Examinar...
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        buttons.setOpaque(false);
        JButton quit = Fields.button(Texts.t("start.quit"), "plain");
        quit.setName("quit");
        quit.addActionListener(e -> {
            choice = new Choice(null, false, true);
            dispose();
        });
        JButton browse = Fields.button(Texts.t("start.browse"), "primary");
        browse.setName("browse");
        browse.addActionListener(e -> {
            choice = new Choice(null, true, false);
            dispose();
        });
        buttons.add(quit);
        buttons.add(browse);
        root.add(buttons, BorderLayout.SOUTH);
        setContentPane(root);
        getRootPane().setDefaultButton(browse);
        pack();
        setSize(Math.max(getWidth(), Math.round(560 * Theme.scale())), getHeight());
        revalidate();
        repaint();
    }

    /** The dashed area to drop a world folder (or its level.dat, or anything inside the world) on. */
    private JComponent dropZone() {
        JPanel zone = new JPanel(new BorderLayout(0, 4)) {
            boolean over;

            {
                setTransferHandler(new TransferHandler() {
                    @Override
                    public boolean canImport(TransferSupport s) {
                        boolean ok = s.isDataFlavorSupported(DataFlavor.javaFileListFlavor);
                        if (over != ok) {
                            over = ok;
                            repaint();
                        }
                        return ok;
                    }

                    @Override
                    public boolean importData(TransferSupport s) {
                        over = false;
                        repaint();
                        try {
                            @SuppressWarnings("unchecked")
                            List<File> files = (List<File>) s.getTransferable().getTransferData(DataFlavor.javaFileListFlavor);
                            if (files.isEmpty()) return false;
                            Path world = MainWindow.worldOf(files.get(0).toPath());
                            if (!WorldSave.isSave(world)) {
                                dropMessage.setText(Texts.t("start.notWorld"));
                                dropMessage.setForeground(Theme.ERROR);
                                return false;
                            }
                            choice = new Choice(world, false, false);
                            javax.swing.SwingUtilities.invokeLater(StartDialog.this::dispose);
                            return true;
                        } catch (Exception e) {
                            return false;
                        }
                    }
                });
                addMouseListener(new MouseAdapter() {
                    @Override
                    public void mouseExited(MouseEvent e) {
                        over = false;
                        repaint();
                    }
                });
            }

            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = Icons.smooth(g);
                g2.setColor(over ? Theme.ACCENT_DIM : Theme.FIELD);
                g2.fillRoundRect(1, 1, getWidth() - 3, getHeight() - 3, 10, 10);
                g2.setColor(over ? Theme.ACCENT : Theme.BORDER);
                g2.setStroke(new BasicStroke(1.5f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND, 1f, new float[]{6f, 4f}, 0f));
                g2.drawRoundRect(1, 1, getWidth() - 3, getHeight() - 3, 10, 10);
                g2.dispose();
            }
        };
        zone.setName("drop-zone");
        zone.setOpaque(false);
        zone.setBorder(BorderFactory.createEmptyBorder(18, 12, 18, 12));
        JLabel text = new JLabel(Texts.t("start.drop"), SwingConstants.CENTER);
        text.setForeground(Theme.TEXT_DIM);
        dropMessage = new JLabel(Texts.t("start.dropHint"), SwingConstants.CENTER);
        dropMessage.setFont(Theme.fontSmall);
        dropMessage.setForeground(Theme.TEXT_FAINT);
        zone.add(text, BorderLayout.CENTER);
        zone.add(dropMessage, BorderLayout.SOUTH);
        zone.setAlignmentX(0);
        zone.setMaximumSize(new Dimension(Integer.MAX_VALUE, zone.getPreferredSize().height));
        return zone;
    }

    /** One recent world: name in bold, path below; greyed out when it's gone. */
    private JComponent row(Path world) {
        boolean there = MainWindow.stillThere(world.toString());
        JPanel r = new JPanel(new BorderLayout(0, 2)) {
            boolean hover;

            {
                addMouseListener(new MouseAdapter() {
                    @Override
                    public void mouseEntered(MouseEvent e) {
                        hover = there;
                        repaint();
                    }

                    @Override
                    public void mouseExited(MouseEvent e) {
                        hover = false;
                        repaint();
                    }

                    @Override
                    public void mouseClicked(MouseEvent e) {
                        if (!there) return;
                        choice = new Choice(world, false, false);
                        dispose();
                    }
                });
            }

            @Override
            protected void paintComponent(Graphics g) {
                g.setColor(hover ? Theme.HOVER : Theme.FIELD);
                g.fillRect(0, 0, getWidth(), getHeight());
                g.setColor(Theme.BORDER);
                g.fillRect(0, getHeight() - 1, getWidth(), 1);
            }
        };
        r.setName("recent-" + (world.getFileName() == null ? world : world.getFileName()));
        r.setBorder(BorderFactory.createEmptyBorder(7, 10, 7, 10));
        r.setCursor(Cursor.getPredefinedCursor(there ? Cursor.HAND_CURSOR : Cursor.DEFAULT_CURSOR));
        JLabel name = new JLabel(world.getFileName() == null ? world.toString() : world.getFileName().toString());
        name.setFont(Theme.fontBold);
        name.setForeground(there ? Theme.TEXT : Theme.TEXT_FAINT);
        JLabel path = new JLabel(there ? world.toString() : Texts.t("start.missing", world.toString()));
        path.setFont(Theme.fontSmall);
        path.setForeground(Theme.TEXT_FAINT);
        r.add(name, BorderLayout.NORTH);
        r.add(path, BorderLayout.SOUTH);
        r.setMaximumSize(new Dimension(Integer.MAX_VALUE, r.getPreferredSize().height));
        r.setAlignmentX(0);
        return r;
    }
}
