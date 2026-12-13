package com.jordi.trikivalscreatures.regiontool.ui;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.KeyStroke;
import javax.swing.SwingConstants;
import java.awt.BorderLayout;
import java.awt.Cursor;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.font.TextAttribute;
import java.io.InputStream;
import java.net.URI;
import java.util.Map;
import java.util.Properties;
import java.util.regex.Pattern;

/** The small pop-ups of the menu bar: Go To, Keyboard Shortcuts and About (claude/region-tool.md). */
public final class Dialogs {

    public static final String GITHUB = "https://github.com/jordihc12/trikivals-creatures";
    private static final Pattern NUMBER = Pattern.compile("-?\\d+(?:[.,]\\d+)?");

    private Dialogs() {
    }

    // ---- Go To ----

    /** Asks for a block position. Returns {x, z} or null if cancelled. */
    public static long[] goTo(JFrame owner, String last) {
        JDialog d = dialog(owner, Texts.t("goto.title"));
        Fields.HintField field = new Fields.HintField(Texts.t("goto.hint"), 22);
        if (last != null) field.setText(last);
        JLabel error = new JLabel(" ");
        error.setForeground(Theme.ERROR);
        error.setFont(Theme.fontSmall);
        long[][] result = {null};

        JPanel form = new JPanel();
        form.setOpaque(false);
        form.setLayout(new BoxLayout(form, BoxLayout.Y_AXIS));
        JLabel label = Fields.label(Texts.t("goto.label"), Theme.TEXT_DIM);
        label.setAlignmentX(0);
        field.setAlignmentX(0);
        field.setMaximumSize(new java.awt.Dimension(Integer.MAX_VALUE, field.getPreferredSize().height));
        error.setAlignmentX(0);
        JLabel help = Fields.label(Texts.t("goto.help"), Theme.TEXT_FAINT);
        help.setFont(Theme.fontSmall);
        help.setAlignmentX(0);
        form.add(label);
        form.add(Box.createVerticalStrut(6));
        form.add(field);
        form.add(Box.createVerticalStrut(4));
        form.add(help);
        form.add(Box.createVerticalStrut(4));
        form.add(error);

        JButton ok = Fields.button(Texts.t("dialog.ok"), "primary");
        ok.addActionListener(e -> {
            long[] p = parsePosition(field.getText());
            if (p == null) {
                error.setText(Texts.t("goto.error"));
                return;
            }
            result[0] = p;
            d.dispose();
        });
        finish(d, form, ok, Texts.t("dialog.cancel"));
        field.selectAll();
        d.setVisible(true);
        return result[0];
    }

    /**
     * Reads "x, z", "x z" or "x y z" (as the F3 screen shows it: the middle number is the height and is ignored).
     * Decimals are rounded down to the block. Null if it isn't two or three numbers.
     */
    public static long[] parsePosition(String text) {
        if (text == null) return null;
        String t = text.trim().replaceAll(",\\s+", " ").replace(';', ' ');
        String[] parts = t.isEmpty() ? new String[0] : t.split("\\s+");
        if (parts.length == 1 && parts[0].chars().filter(ch -> ch == ',').count() == 1) parts = parts[0].split(",");
        if (parts.length != 2 && parts.length != 3) return null;
        double[] n = new double[parts.length];
        for (int i = 0; i < parts.length; i++) {
            if (!NUMBER.matcher(parts[i]).matches()) return null;
            n[i] = Double.parseDouble(parts[i].replace(',', '.'));
        }
        return new long[]{(long) Math.floor(n[0]), (long) Math.floor(n[parts.length - 1])};
    }

    // ---- Keyboard Shortcuts ----

    public static void shortcuts(JFrame owner) {
        JDialog d = dialog(owner, Texts.t("shortcuts.title"));
        JPanel list = new TrackingPanel(new GridBagLayout());
        list.setBackground(Theme.PANEL);
        GridBagConstraints c = new GridBagConstraints();
        c.gridy = 0;
        c.anchor = GridBagConstraints.WEST;
        for (Shortcuts.Menu menu : Shortcuts.Menu.values()) {
            section(list, c, Texts.t("menu." + menu.name().toLowerCase(java.util.Locale.ROOT)));
            for (Shortcuts.Action a : Shortcuts.Action.values()) {
                if (a.menu != menu) continue;
                KeyStroke k = Shortcuts.get(a);
                String key = Shortcuts.describe(k);
                if (a == Shortcuts.Action.REDO) key += "  \u00b7  " + Shortcuts.describe(KeyStroke.getKeyStroke(KeyEvent.VK_Z,
                        Shortcuts.MENU_MASK | java.awt.event.InputEvent.SHIFT_DOWN_MASK));
                row(list, c, Texts.t(a.textKey).replace("\u2026", ""), key.isEmpty() ? "\u2014" : key);
            }
        }
        section(list, c, Texts.t("shortcuts.mouse"));
        for (String k : new String[]{"left", "right", "middle", "wheel", "shiftClick", "ctrlClick"}) {
            row(list, c, Texts.t("shortcuts.mouse." + k), Texts.t("shortcuts.mouse." + k + ".key"));
        }
        row(list, c, Texts.t("shortcuts.zoomKeys"), "+  \u00b7  \u2212");
        c.weighty = 1;
        list.add(Box.createGlue(), c);
        JScrollPane sp = new JScrollPane(list);
        sp.setBorder(BorderFactory.createLineBorder(Theme.BORDER));
        sp.getVerticalScrollBar().setUnitIncrement(16);
        sp.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        sp.setPreferredSize(new java.awt.Dimension(560, 520));
        JPanel body = new JPanel(new BorderLayout(0, 8));
        body.setOpaque(false);
        body.add(sp, BorderLayout.CENTER);
        JLabel note = Fields.label(Texts.t("shortcuts.note"), Theme.TEXT_FAINT);
        note.setFont(Theme.fontSmall);
        body.add(note, BorderLayout.SOUTH);
        finish(d, body, null, Texts.t("dialog.close"));
        d.setVisible(true);
    }

    /** A panel as wide as its scroll pane (only scrolls up and down). */
    static final class TrackingPanel extends JPanel implements javax.swing.Scrollable {
        TrackingPanel(java.awt.LayoutManager l) {
            super(l);
        }

        @Override
        public java.awt.Dimension getPreferredScrollableViewportSize() {
            return getPreferredSize();
        }

        @Override
        public int getScrollableUnitIncrement(java.awt.Rectangle r, int o, int d) {
            return 16;
        }

        @Override
        public int getScrollableBlockIncrement(java.awt.Rectangle r, int o, int d) {
            return r.height - 32;
        }

        @Override
        public boolean getScrollableTracksViewportWidth() {
            return true;
        }

        @Override
        public boolean getScrollableTracksViewportHeight() {
            return false;
        }
    }

    private static void section(JPanel p, GridBagConstraints c, String title) {
        JLabel l = new JLabel(title);
        l.setFont(Theme.fontBold);
        l.setForeground(Theme.ACCENT);
        c.gridx = 0;
        c.gridwidth = 2;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.weightx = 1;
        c.insets = new Insets(c.gridy == 0 ? 10 : 16, 12, 4, 12);
        p.add(l, c);
        c.gridy++;
        c.gridwidth = 1;
    }

    private static void row(JPanel p, GridBagConstraints c, String what, String key) {
        JLabel w = new JLabel(what);
        w.setForeground(Theme.TEXT);
        JLabel k = new JLabel(key, SwingConstants.RIGHT);
        k.setForeground(Theme.TEXT_DIM);
        c.gridx = 0;
        c.weightx = 1;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.insets = new Insets(3, 20, 3, 8);
        p.add(w, c);
        c.gridx = 1;
        c.weightx = 0;
        c.fill = GridBagConstraints.NONE;
        c.anchor = GridBagConstraints.EAST;
        c.insets = new Insets(3, 8, 3, 12);
        p.add(k, c);
        c.anchor = GridBagConstraints.WEST;
        c.gridy++;
    }

    // ---- About ----

    public static void about(JFrame owner, String worldModVersion) {
        JDialog d = dialog(owner, Texts.t("about.title"));
        JPanel body = new JPanel();
        body.setOpaque(false);
        body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));
        JLabel name = new JLabel(Texts.t("app.title"));
        name.setFont(Theme.fontTitle.deriveFont(Theme.size(18f)));
        name.setForeground(Theme.TEXT);
        JLabel icon = new JLabel(new javax.swing.ImageIcon(MainWindow.appIcon(48)));
        JPanel head = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        head.setOpaque(false);
        head.add(icon);
        head.add(Box.createHorizontalStrut(12));
        JPanel names = new JPanel();
        names.setOpaque(false);
        names.setLayout(new BoxLayout(names, BoxLayout.Y_AXIS));
        names.add(name);
        names.add(Box.createVerticalStrut(2));
        names.add(Fields.label(Texts.t("about.version", version()), Theme.TEXT_DIM));
        head.add(names);
        head.setAlignmentX(0);
        body.add(head);
        body.add(Box.createVerticalStrut(14));
        for (String line : new String[]{
                Texts.t("about.what"),
                Texts.t("about.by"),
                worldModVersion != null ? Texts.t("about.modVersion", worldModVersion) : Texts.t("about.noModVersion"),
                Texts.t("about.format", 1)}) {
            JLabel l = Fields.label(line, Theme.TEXT);
            l.setAlignmentX(0);
            body.add(l);
            body.add(Box.createVerticalStrut(6));
        }
        body.add(Box.createVerticalStrut(6));
        JLabel link = link(GITHUB);
        link.setAlignmentX(0);
        body.add(link);
        body.setBorder(BorderFactory.createEmptyBorder(0, 0, 6, 30));
        finish(d, body, null, Texts.t("dialog.close"));
        d.setVisible(true);
    }

    /** The tool's version (from version.properties, filled in by the build). */
    public static String version() {
        try (InputStream in = Dialogs.class.getResourceAsStream("/version.properties")) {
            Properties p = new Properties();
            if (in != null) p.load(in);
            String v = p.getProperty("version");
            if (v != null && !v.contains("$")) return v;
        } catch (Exception ignored) {
            // fall through
        }
        String v = Dialogs.class.getPackage().getImplementationVersion();
        return v != null ? v : "dev";
    }

    private static JLabel link(String url) {
        JLabel l = new JLabel(url);
        l.setForeground(Theme.ACCENT);
        Map<TextAttribute, Object> attrs = new java.util.HashMap<>();
        attrs.put(TextAttribute.UNDERLINE, TextAttribute.UNDERLINE_ON);
        l.setFont(Theme.font.deriveFont(attrs));
        l.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        l.setToolTipText(Texts.t("about.linkHint"));
        l.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                try {
                    java.awt.Desktop.getDesktop().browse(URI.create(url));
                } catch (Exception ex) {
                    java.awt.Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new java.awt.datatransfer.StringSelection(url), null);
                    l.setToolTipText(Texts.t("about.copied"));
                }
            }
        });
        return l;
    }

    // ---- shared ----

    private static JDialog dialog(JFrame owner, String title) {
        JDialog d = new JDialog(owner, title, true);
        d.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
        d.getRootPane().registerKeyboardAction(e -> d.dispose(), KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);
        return d;
    }

    /** Puts the body and the buttons (cancel/close on the left of the main one) in the dialog and shows it centred. */
    private static void finish(JDialog d, JComponent body, JButton main, String closeText) {
        JPanel root = new JPanel(new BorderLayout(0, 14));
        root.setBackground(Theme.PANEL);
        root.setBorder(BorderFactory.createEmptyBorder(16, 18, 14, 18));
        root.add(body, BorderLayout.CENTER);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        buttons.setOpaque(false);
        JButton close = Fields.button(closeText, main == null ? "primary" : "plain");
        close.addActionListener(e -> d.dispose());
        buttons.add(close);
        if (main != null) buttons.add(main);
        root.add(buttons, BorderLayout.SOUTH);
        d.setContentPane(root);
        d.getRootPane().setDefaultButton(main != null ? main : close);
        d.pack();
        d.setMinimumSize(d.getSize());
        d.setLocationRelativeTo(d.getOwner());
    }
}
