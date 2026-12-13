package com.jordi.trikivalscreatures.regiontool.ui;

import javax.swing.BorderFactory;
import javax.swing.UIManager;
import javax.swing.border.Border;
import javax.swing.plaf.ColorUIResource;
import javax.swing.plaf.FontUIResource;
import javax.swing.plaf.metal.MetalLookAndFeel;
import java.awt.Color;
import java.awt.Font;
import java.awt.GraphicsEnvironment;
import java.util.Arrays;

/** The tool's colour palette and fonts. Every window and pop-up uses these (design decision 10). */
public final class Theme {

    public static final Color BG = new Color(0x1E2227);
    public static final Color PANEL = new Color(0x262B31);
    public static final Color PANEL_ALT = new Color(0x2D333A);
    public static final Color FIELD = new Color(0x1A1D21);
    public static final Color BORDER = new Color(0x3A414A);
    public static final Color TEXT = new Color(0xE3E6EA);
    public static final Color TEXT_DIM = new Color(0x9AA3AD);
    public static final Color TEXT_FAINT = new Color(0x6B747E);
    public static final Color ACCENT = new Color(0x4FB3A9);
    public static final Color ACCENT_DIM = new Color(0x2F6E68);
    public static final Color HOVER = new Color(0x343B43);
    public static final Color ERROR = new Color(0xE5645C);
    public static final Color MAP_BG = new Color(0x15181C);

    public static Font font;
    public static Font fontSmall;
    public static Font fontBold;
    public static Font fontTitle;

    private Theme() {
    }

    public static void install() {
        try {
            UIManager.setLookAndFeel(new MetalLookAndFeel());
        } catch (Exception ignored) {
            // Metal is always there
        }
        String[] available = GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames();
        String family = "SansSerif";
        for (String f : new String[]{"Segoe UI", "Inter", "Open Sans", "Helvetica Neue", "Arial"}) {
            if (Arrays.asList(available).contains(f)) { family = f; break; }
        }
        font = new Font(family, Font.PLAIN, 13);
        fontSmall = new Font(family, Font.PLAIN, 11);
        fontBold = new Font(family, Font.BOLD, 13);
        fontTitle = new Font(family, Font.BOLD, 14);
        FontUIResource f = new FontUIResource(font);
        for (Object key : UIManager.getLookAndFeelDefaults().keySet()) {
            if (key.toString().endsWith(".font")) UIManager.put(key, f);
        }
        put("Panel.background", PANEL);
        put("Label.foreground", TEXT);
        put("Button.background", PANEL_ALT);
        put("Button.foreground", TEXT);
        put("Button.select", HOVER);
        put("Button.focus", PANEL_ALT);
        put("Button.disabledText", TEXT_FAINT);
        put("ToggleButton.background", PANEL_ALT);
        put("ToggleButton.foreground", TEXT);
        put("ToggleButton.select", ACCENT_DIM);
        put("ComboBox.background", FIELD);
        put("ComboBox.foreground", TEXT);
        put("ComboBox.selectionBackground", ACCENT_DIM);
        put("ComboBox.selectionForeground", TEXT);
        put("ComboBox.buttonBackground", PANEL_ALT);
        put("ComboBox.disabledForeground", TEXT_FAINT);
        put("List.background", FIELD);
        put("List.foreground", TEXT);
        put("TextField.background", FIELD);
        put("TextField.foreground", TEXT);
        put("TextField.caretForeground", TEXT);
        put("TextField.selectionBackground", ACCENT_DIM);
        put("TextField.inactiveForeground", TEXT_FAINT);
        put("ScrollPane.background", PANEL);
        put("Viewport.background", PANEL);
        put("ScrollBar.background", PANEL);
        put("ScrollBar.thumb", BORDER);
        put("ScrollBar.thumbShadow", BORDER);
        put("ScrollBar.thumbHighlight", BORDER);
        put("ScrollBar.thumbDarkShadow", BORDER);
        put("ScrollBar.track", PANEL);
        put("ScrollBar.trackHighlight", PANEL);
        put("SplitPane.background", PANEL);
        put("SplitPane.dividerFocusColor", BORDER);
        put("SplitPaneDivider.draggingColor", BORDER);
        put("ToolTip.background", PANEL_ALT);
        put("ToolTip.foreground", TEXT);
        put("OptionPane.background", PANEL);
        put("OptionPane.messageForeground", TEXT);
        put("FileChooser.background", PANEL);
        put("PopupMenu.background", PANEL_ALT);
        put("MenuItem.background", PANEL_ALT);
        put("MenuItem.foreground", TEXT);
        put("MenuItem.selectionBackground", ACCENT_DIM);
        put("MenuItem.selectionForeground", TEXT);
        put("Separator.foreground", BORDER);
        put("Separator.background", PANEL);
        put("ProgressBar.background", FIELD);
        put("ProgressBar.foreground", ACCENT);
        // Flat controls: Swing's Basic look uses the colours above (Metal paints gradients over them).
        UIManager.put("ButtonUI", "javax.swing.plaf.basic.BasicButtonUI");
        UIManager.put("ToggleButtonUI", "javax.swing.plaf.basic.BasicToggleButtonUI");
        UIManager.put("ComboBoxUI", FlatComboBoxUI.class.getName());
        UIManager.put("ScrollBarUI", FlatScrollBarUI.class.getName());
        UIManager.put("Button.rollover", Boolean.TRUE);
        put("Button.darkShadow", BORDER);
        put("Button.shadow", BORDER);
        put("Button.highlight", PANEL_ALT);
        put("Button.light", PANEL_ALT);
        put("ComboBox.buttonShadow", BORDER);
        put("ComboBox.buttonDarkShadow", BORDER);
        put("ComboBox.buttonHighlight", PANEL_ALT);
        put("controlHighlight", PANEL_ALT);
        put("controlLtHighlight", PANEL_ALT);
        put("controlShadow", BORDER);
        put("controlDkShadow", BORDER);
        put("control", PANEL_ALT);
        put("ToolTip.background", PANEL_ALT);
        UIManager.put("ToolTip.border", BorderFactory.createLineBorder(BORDER));
        UIManager.put("Button.border", button());
        UIManager.put("ToggleButton.border", button());
        UIManager.put("ComboBox.border", BorderFactory.createLineBorder(BORDER));
        UIManager.put("TextField.border", BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(BORDER), BorderFactory.createEmptyBorder(3, 6, 3, 6)));
        UIManager.put("ScrollPane.border", BorderFactory.createEmptyBorder());
        UIManager.put("SplitPane.border", BorderFactory.createEmptyBorder());
        UIManager.put("SplitPaneDivider.border", BorderFactory.createEmptyBorder());
    }

    /** Combo box with a flat arrow button in the theme colours. */
    public static final class FlatComboBoxUI extends javax.swing.plaf.basic.BasicComboBoxUI {
        public static javax.swing.plaf.ComponentUI createUI(javax.swing.JComponent c) {
            return new FlatComboBoxUI();
        }

        @Override
        protected javax.swing.JButton createArrowButton() {
            javax.swing.JButton b = new javax.swing.JButton() {
                @Override
                protected void paintComponent(java.awt.Graphics g) {
                    java.awt.Graphics2D g2 = Icons.smooth(g);
                    g2.setColor(getModel().isRollover() ? HOVER : PANEL_ALT);
                    g2.fillRect(0, 0, getWidth(), getHeight());
                    Icons.arrow(g2, getWidth() / 2 - 6, getHeight() / 2 - 6, true, TEXT_DIM);
                    g2.dispose();
                }
            };
            b.setBorder(BorderFactory.createMatteBorder(0, 1, 0, 0, BORDER));
            b.setFocusable(false);
            b.setRolloverEnabled(true);
            b.setPreferredSize(new java.awt.Dimension(22, 22));
            return b;
        }

        @Override
        public void paintCurrentValueBackground(java.awt.Graphics g, java.awt.Rectangle bounds, boolean hasFocus) {
            g.setColor(FIELD);
            g.fillRect(bounds.x, bounds.y, bounds.width, bounds.height);
        }
    }

    /** Thin flat scroll bar. */
    public static final class FlatScrollBarUI extends javax.swing.plaf.basic.BasicScrollBarUI {
        public static javax.swing.plaf.ComponentUI createUI(javax.swing.JComponent c) {
            return new FlatScrollBarUI();
        }

        @Override
        protected void configureScrollBarColors() {
            thumbColor = BORDER;
            trackColor = PANEL;
        }

        @Override
        protected javax.swing.JButton createDecreaseButton(int o) {
            return zero();
        }

        @Override
        protected javax.swing.JButton createIncreaseButton(int o) {
            return zero();
        }

        private static javax.swing.JButton zero() {
            javax.swing.JButton b = new javax.swing.JButton();
            b.setPreferredSize(new java.awt.Dimension(0, 0));
            return b;
        }

        @Override
        protected void paintThumb(java.awt.Graphics g, javax.swing.JComponent c, java.awt.Rectangle r) {
            java.awt.Graphics2D g2 = Icons.smooth(g);
            g2.setColor(isThumbRollover() ? TEXT_FAINT : BORDER);
            g2.fillRoundRect(r.x + 2, r.y + 2, r.width - 4, r.height - 4, 6, 6);
            g2.dispose();
        }

        @Override
        protected void paintTrack(java.awt.Graphics g, javax.swing.JComponent c, java.awt.Rectangle r) {
            g.setColor(PANEL);
            g.fillRect(r.x, r.y, r.width, r.height);
        }
    }

    public static Border button() {
        return BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(BORDER), BorderFactory.createEmptyBorder(4, 10, 4, 10));
    }

    private static void put(String key, Color c) {
        UIManager.put(key, new ColorUIResource(c));
    }

    public static Color rgb(int rgb) {
        return new Color(rgb);
    }

    public static Color withAlpha(int rgb, int alpha) {
        return new Color((rgb >> 16) & 255, (rgb >> 8) & 255, rgb & 255, alpha);
    }
}
