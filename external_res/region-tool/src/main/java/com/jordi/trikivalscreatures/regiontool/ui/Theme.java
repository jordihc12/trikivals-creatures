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

/**
 * The tool's colour palette and fonts. Every window and pop-up uses these (design decision 10).
 * The colours are "live": each one is a single object whose value changes when the theme changes (Settings > Theme),
 * so everything that holds it (backgrounds, borders, Swing's defaults) shows the new colour on the next repaint.
 */
public final class Theme {

    /** A colour whose value can change; everything that paints asks it for its value (getRGB) each time. */
    public static final class Live extends Color {
        private volatile int argb;

        Live(int argb) {
            super(argb, true);
            this.argb = argb;
        }

        @Override
        public int getRGB() {
            return argb;
        }

        void set(int value) {
            argb = value;
        }
    }

    /** The same for Swing's own defaults (UIManager wants a UIResource). */
    private static final class LiveResource extends ColorUIResource {
        private final Live live;

        LiveResource(Live live) {
            super(live.getRGB());
            this.live = live;
        }

        @Override
        public int getRGB() {
            return live.getRGB();
        }
    }

    public static final Live BG = new Live(0xFF1E2227);
    public static final Live PANEL = new Live(0xFF262B31);
    public static final Live PANEL_ALT = new Live(0xFF2D333A);
    public static final Live FIELD = new Live(0xFF1A1D21);
    public static final Live BORDER = new Live(0xFF3A414A);
    public static final Live TEXT = new Live(0xFFE3E6EA);
    public static final Live TEXT_DIM = new Live(0xFF9AA3AD);
    public static final Live TEXT_FAINT = new Live(0xFF6B747E);
    public static final Live ACCENT = new Live(0xFF4FB3A9);
    public static final Live ACCENT_DIM = new Live(0xFF2F6E68);
    public static final Live HOVER = new Live(0xFF343B43);
    public static final Live ERROR = new Live(0xFFE5645C);
    public static final Live MAP_BG = new Live(0xFF15181C);
    // map
    public static final Live PARTIAL = new Live(0xC8464A50);
    public static final Live CHUNK_GRID = new Live(0x2D000000);
    public static final Live REGION_GRID = new Live(0x6E000000);
    public static final Live SELECTION = new Live(0xFFFFFFFF);
    public static final Live PREVIEW = new Live(0xFFFFFFFF);

    /** The colours you can change in a custom theme, in the order Settings shows them. */
    public enum Role {
        BG(Theme.BG), PANEL(Theme.PANEL), PANEL_ALT(Theme.PANEL_ALT), FIELD(Theme.FIELD), BORDER(Theme.BORDER),
        TEXT(Theme.TEXT), TEXT_DIM(Theme.TEXT_DIM), TEXT_FAINT(Theme.TEXT_FAINT), ACCENT(Theme.ACCENT),
        ACCENT_DIM(Theme.ACCENT_DIM), HOVER(Theme.HOVER), ERROR(Theme.ERROR), MAP_BG(Theme.MAP_BG),
        PARTIAL(Theme.PARTIAL), CHUNK_GRID(Theme.CHUNK_GRID), REGION_GRID(Theme.REGION_GRID),
        SELECTION(Theme.SELECTION), PREVIEW(Theme.PREVIEW);

        public final Live colour;

        Role(Live colour) {
            this.colour = colour;
        }

        /** Text key of the colour's name in Settings. */
        public String textKey() {
            return "theme.role." + name().toLowerCase(java.util.Locale.ROOT);
        }

        /** Its transparency is part of the role (grids, greyed-out chunks); the picker only changes the colour. */
        public int alpha() {
            return switch (this) {
                case PARTIAL -> 0xC8;
                case CHUNK_GRID -> 0x2D;
                case REGION_GRID -> 0x6E;
                default -> 0xFF;
            };
        }
    }

    /** The built-in themes. Values are RGB in Role order (the alpha comes from the role). */
    public enum Preset {
        DARK(0x1E2227, 0x262B31, 0x2D333A, 0x1A1D21, 0x3A414A, 0xE3E6EA, 0x9AA3AD, 0x6B747E, 0x4FB3A9, 0x2F6E68, 0x343B43,
                0xE5645C, 0x15181C, 0x464A50, 0x000000, 0x000000, 0xFFFFFF, 0xFFFFFF),
        LIGHT(0xEEF0F3, 0xF8F9FA, 0xE4E7EB, 0xFFFFFF, 0xC5CBD3, 0x1F2328, 0x55606B, 0x8A949E, 0x1F8A80, 0xB9DFDA, 0xDCE1E6,
                0xC93C33, 0xD3D7DC, 0x9AA0A8, 0x000000, 0x000000, 0xFFFFFF, 0xFFFFFF),
        HIGH_CONTRAST(0x000000, 0x000000, 0x141414, 0x000000, 0xFFFFFF, 0xFFFFFF, 0xF0F0F0, 0xC8C8C8, 0xFFD400, 0x6B5900,
                0x2A2A2A, 0xFF6B6B, 0x000000, 0x303030, 0x000000, 0x000000, 0xFFD400, 0xFFFFFF);

        private final int[] rgb;

        Preset(int... rgb) {
            this.rgb = rgb;
        }

        public int rgb(Role r) {
            return rgb[r.ordinal()];
        }

        public String key() {
            return name().toLowerCase(java.util.Locale.ROOT).replace('_', '-');
        }

        public static Preset of(String key) {
            for (Preset p : values()) if (p.key().equals(key)) return p;
            return null;
        }
    }

    /** The current value (RGB, no alpha) of every role. */
    public static java.util.Map<Role, Integer> current() {
        java.util.Map<Role, Integer> m = new java.util.EnumMap<>(Role.class);
        for (Role r : Role.values()) m.put(r, r.colour.getRGB() & 0xFFFFFF);
        return m;
    }

    public static java.util.Map<Role, Integer> colours(Preset p) {
        java.util.Map<Role, Integer> m = new java.util.EnumMap<>(Role.class);
        for (Role r : Role.values()) m.put(r, p.rgb(r));
        return m;
    }

    /** Sets every colour (missing roles: Dark) and repaints every window. */
    public static void setColours(java.util.Map<Role, Integer> colours) {
        for (Role r : Role.values()) {
            Integer v = colours.get(r);
            int rgb = v != null ? v : Preset.DARK.rgb(r);
            r.colour.set((r.alpha() << 24) | (rgb & 0xFFFFFF));
        }
        for (java.awt.Window w : java.awt.Window.getWindows()) w.repaint();
    }

    /** Role name -> RGB (settings and theme files) to roles; unknown names are skipped. */
    public static java.util.Map<Role, Integer> fromNames(java.util.Map<String, Integer> named) {
        java.util.Map<Role, Integer> m = colours(Preset.DARK);
        for (Role r : Role.values()) if (named.get(r.name()) != null) m.put(r, named.get(r.name()) & 0xFFFFFF);
        return m;
    }

    public static java.util.Map<String, Integer> toNames(java.util.Map<Role, Integer> colours) {
        java.util.Map<String, Integer> m = new java.util.LinkedHashMap<>();
        for (Role r : Role.values()) m.put(r.name(), colours.get(r));
        return m;
    }

    /** Region fill opacity on the map, 0.2 to 0.8 (Settings > General). */
    public static volatile float regionOpacity = 0.42f;

    /** Text size, 0.9 to 1.3 (Settings > General). */
    private static float scale = 1f;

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
        fontFamily = family;
        makeFonts();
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
        put("ComboBox.disabledBackground", PANEL_ALT);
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
        // menu bar (flat Basic menus: Metal paints a gradient bar)
        UIManager.put("MenuBarUI", "javax.swing.plaf.basic.BasicMenuBarUI");
        UIManager.put("MenuUI", "javax.swing.plaf.basic.BasicMenuUI");
        UIManager.put("MenuItemUI", "javax.swing.plaf.basic.BasicMenuItemUI");
        UIManager.put("CheckBoxMenuItemUI", "javax.swing.plaf.basic.BasicCheckBoxMenuItemUI");
        UIManager.put("RadioButtonMenuItemUI", "javax.swing.plaf.basic.BasicRadioButtonMenuItemUI");
        UIManager.put("PopupMenuSeparatorUI", "javax.swing.plaf.basic.BasicPopupMenuSeparatorUI");
        put("MenuBar.background", BG);
        put("MenuBar.foreground", TEXT);
        UIManager.put("MenuBar.border", BorderFactory.createEmptyBorder());
        for (String k : new String[]{"Menu", "MenuItem", "CheckBoxMenuItem", "RadioButtonMenuItem"}) {
            put(k + ".background", PANEL_ALT);
            put(k + ".foreground", TEXT);
            put(k + ".selectionBackground", ACCENT_DIM);
            put(k + ".selectionForeground", TEXT);
            put(k + ".disabledForeground", TEXT_FAINT);
            put(k + ".acceleratorForeground", TEXT_DIM);
            put(k + ".acceleratorSelectionForeground", TEXT);
        }
        UIManager.put("Menu.submenuPopupOffsetY", -1);
        UIManager.put("CheckBoxMenuItem.checkIcon", Icons.menuMark(1));
        UIManager.put("RadioButtonMenuItem.checkIcon", Icons.menuMark(2));
        UIManager.put("MenuItem.checkIcon", Icons.menuMark(0));
        UIManager.put("Menu.checkIcon", Icons.menuMark(0));
        UIManager.put("Menu.arrowIcon", new javax.swing.Icon() {
            @Override
            public void paintIcon(java.awt.Component c, java.awt.Graphics g, int x, int y) {
                java.awt.Graphics2D g2 = Icons.smooth(g);
                g2.setColor(c.isEnabled() ? TEXT_DIM : TEXT_FAINT);
                g2.fillPolygon(new int[]{x + 2, x + 7, x + 2}, new int[]{y + 1, y + 5, y + 9}, 3);
                g2.dispose();
            }

            @Override
            public int getIconWidth() {
                return 8;
            }

            @Override
            public int getIconHeight() {
                return 10;
            }
        });
        UIManager.put("PopupMenu.border", BorderFactory.createLineBorder(BORDER));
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

        /** Never paints the "focused" highlight: a closed drop-down looks the same with or without the keyboard focus. */
        @Override
        public void paintCurrentValue(java.awt.Graphics g, java.awt.Rectangle bounds, boolean hasFocus) {
            super.paintCurrentValue(g, bounds, false);
        }

        @Override
        public void paintCurrentValueBackground(java.awt.Graphics g, java.awt.Rectangle bounds, boolean hasFocus) {
            g.setColor(comboBox.isEnabled() ? FIELD : PANEL_ALT);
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

    private static String fontFamily = "SansSerif";

    private static void makeFonts() {
        font = new Font(fontFamily, Font.PLAIN, Math.round(13 * scale));
        fontSmall = new Font(fontFamily, Font.PLAIN, Math.round(11 * scale));
        fontBold = new Font(fontFamily, Font.BOLD, Math.round(13 * scale));
        fontTitle = new Font(fontFamily, Font.BOLD, Math.round(14 * scale));
        FontUIResource f = new FontUIResource(font);
        for (Object key : UIManager.getLookAndFeelDefaults().keySet()) {
            if (key.toString().endsWith(".font")) UIManager.put(key, f);
        }
    }

    /** A font size at the current text size ({@code base} at 100%). */
    public static float size(float base) {
        return base * scale;
    }

    public static float scale() {
        return scale;
    }

    /**
     * Changes the text size: new fonts for new windows, and every open window's text grows or shrinks in place
     * (each component remembers its size at 100%).
     */
    public static void setScale(float newScale) {
        float old = scale;
        scale = Math.max(0.9f, Math.min(1.3f, newScale));
        if (old == scale) return;
        makeFonts();
        for (java.awt.Window w : java.awt.Window.getWindows()) {
            rescale(w, old);
            w.validate();
            w.repaint();
        }
    }

    private static final String BASE_SIZE = "tvc.baseFontSize";

    private static void rescale(java.awt.Component c, float old) {
        if (c instanceof javax.swing.JComponent j) {
            Font f = j.getFont();
            if (f != null) {
                Object b = j.getClientProperty(BASE_SIZE);
                float base = b instanceof Float x ? x : f.getSize2D() / old;
                j.putClientProperty(BASE_SIZE, base);
                Font nf = f.deriveFont(base * scale);
                j.setFont(f instanceof javax.swing.plaf.UIResource ? new FontUIResource(nf) : nf);
            }
            j.revalidate();
        }
        if (c instanceof javax.swing.JMenu m) rescale(m.getPopupMenu(), old);
        if (c instanceof java.awt.Container ct) for (java.awt.Component k : ct.getComponents()) rescale(k, old);
    }

    /** Applies the saved theme, opacity and text size (at start, before the window is made). */
    public static void apply(com.jordi.trikivalscreatures.regiontool.data.Settings s) {
        Preset p = Preset.of(s.theme);
        setColours(p != null ? colours(p) : fromNames(s.customColours));
        regionOpacity = s.regionOpacity / 100f;
        setScale(s.textSize / 100f);
    }

    public static Border button() {
        return BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(BORDER), BorderFactory.createEmptyBorder(4, 10, 4, 10));
    }

    private static void put(String key, Color c) {
        UIManager.put(key, c instanceof Live l ? new LiveResource(l) : new ColorUIResource(c));
    }

    public static Color rgb(int rgb) {
        return new Color(rgb);
    }

    public static Color withAlpha(int rgb, int alpha) {
        return new Color((rgb >> 16) & 255, (rgb >> 8) & 255, rgb & 255, alpha);
    }
}
