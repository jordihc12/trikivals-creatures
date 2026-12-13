package com.jordi.trikivalscreatures.regiontool.ui;

import javax.swing.BorderFactory;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.text.AbstractDocument;
import javax.swing.text.AttributeSet;
import javax.swing.text.BadLocationException;
import javax.swing.text.DocumentFilter;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.util.function.UnaryOperator;

/** Small themed controls for the pop-ups: text fields with a hint, number fields, check boxes, buttons, headers. */
public final class Fields {

    private Fields() {
    }

    /** Text field that shows a faint hint while empty. */
    public static final class HintField extends JTextField {
        private String hint;

        public HintField(String hint, int columns) {
            super(columns);
            this.hint = hint;
            setBackground(Theme.FIELD);
            setForeground(Theme.TEXT);
            setCaretColor(Theme.TEXT);
            setDisabledTextColor(Theme.TEXT_DIM);
        }

        public void setHint(String hint) {
            this.hint = hint;
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            if (getText().isEmpty() && hint != null) {
                Graphics2D g2 = Icons.smooth(g);
                g2.setColor(Theme.TEXT_FAINT);
                g2.setFont(getFont());
                var in = getInsets();
                var fm = g2.getFontMetrics();
                g2.drawString(hint, in.left, (getHeight() + fm.getAscent() - fm.getDescent()) / 2);
                g2.dispose();
            }
        }
    }

    /** A field that only accepts digits (up to {@code maxDigits}). */
    public static HintField number(String hint, int maxDigits) {
        HintField f = new HintField(hint, maxDigits + 1);
        filter(f, s -> s.replaceAll("[^0-9]", ""), maxDigits);
        f.setHorizontalAlignment(JTextField.RIGHT);
        return f;
    }

    /** Applies a per-insert character mapping and a length limit to a field. */
    public static void filter(JTextField f, UnaryOperator<String> map, int maxLength) {
        ((AbstractDocument) f.getDocument()).setDocumentFilter(new DocumentFilter() {
            @Override
            public void insertString(FilterBypass fb, int offset, String text, AttributeSet attr) throws BadLocationException {
                replace(fb, offset, 0, text, attr);
            }

            @Override
            public void replace(FilterBypass fb, int offset, int length, String text, AttributeSet attrs) throws BadLocationException {
                String t = text == null ? "" : map.apply(text);
                int room = maxLength - (fb.getDocument().getLength() - length);
                if (t.length() > room) t = t.substring(0, Math.max(0, room));
                super.replace(fb, offset, length, t, attrs);
            }
        });
    }

    /** Themed check box with a drawn box. */
    public static JCheckBox check(String text) {
        JCheckBox c = new JCheckBox(text);
        c.setOpaque(false);
        c.setForeground(Theme.TEXT);
        c.setFocusPainted(false);
        c.setIcon(new CheckIcon(false));
        c.setSelectedIcon(new CheckIcon(true));
        c.setIconTextGap(5);
        c.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return c;
    }

    /** Themed radio button with a drawn circle. */
    public static javax.swing.JRadioButton radio(String text) {
        javax.swing.JRadioButton r = new javax.swing.JRadioButton(text);
        r.setOpaque(false);
        r.setForeground(Theme.TEXT);
        r.setFocusPainted(false);
        r.setIcon(new RadioIcon(false));
        r.setSelectedIcon(new RadioIcon(true));
        r.setIconTextGap(6);
        r.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return r;
    }

    private record RadioIcon(boolean on) implements Icon {
        @Override
        public void paintIcon(Component c, Graphics g, int x, int y) {
            Graphics2D g2 = Icons.smooth(g);
            g2.setColor(Theme.FIELD);
            g2.fillOval(x, y + 1, 14, 14);
            g2.setColor(on ? Theme.ACCENT : Theme.BORDER);
            g2.drawOval(x, y + 1, 13, 13);
            if (on) g2.fillOval(x + 4, y + 5, 6, 6);
            g2.dispose();
        }

        @Override
        public int getIconWidth() {
            return 15;
        }

        @Override
        public int getIconHeight() {
            return 16;
        }
    }

    private record CheckIcon(boolean on) implements Icon {
        @Override
        public void paintIcon(Component c, Graphics g, int x, int y) {
            Graphics2D g2 = Icons.smooth(g);
            g2.setColor(on ? Theme.ACCENT : Theme.FIELD);
            g2.fillRoundRect(x, y + 1, 14, 14, 4, 4);
            g2.setColor(on ? Theme.ACCENT : Theme.BORDER);
            g2.drawRoundRect(x, y + 1, 13, 13, 4, 4);
            if (on) {
                g2.setColor(Theme.BG);
                g2.setStroke(new BasicStroke(2f));
                g2.drawLine(x + 3, y + 8, x + 6, y + 11);
                g2.drawLine(x + 6, y + 11, x + 11, y + 4);
            }
            g2.dispose();
        }

        @Override
        public int getIconWidth() {
            return 15;
        }

        @Override
        public int getIconHeight() {
            return 16;
        }
    }

    /** Button styles: primary (accent fill), danger (red text), plain. */
    public static JButton button(String text, String style) {
        JButton b = new JButton(text);
        b.setFocusPainted(false);
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        switch (style) {
            case "primary" -> {
                b.setBackground(Theme.ACCENT);
                b.setForeground(Theme.BG);
                b.setFont(Theme.fontBold);
                b.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(Theme.ACCENT), BorderFactory.createEmptyBorder(5, 16, 5, 16)));
            }
            case "danger" -> {
                b.setBackground(Theme.PANEL_ALT);
                b.setForeground(Theme.ERROR);
                b.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(Theme.BORDER), BorderFactory.createEmptyBorder(5, 14, 5, 14)));
            }
            default -> {
                b.setBackground(Theme.PANEL_ALT);
                b.setForeground(Theme.TEXT);
                b.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(Theme.BORDER), BorderFactory.createEmptyBorder(5, 14, 5, 14)));
            }
        }
        return b;
    }

    /**
     * Square toolbar button with an icon. As a toggle (tools) the selected one is highlighted with the accent colour,
     * so the current mode is always visible; disabled ones are dimmed.
     */
    public static IconButton iconButton(Icon icon, boolean toggle) {
        return new IconButton(icon, toggle);
    }

    /** See {@link #iconButton}. */
    public static final class IconButton extends javax.swing.JToggleButton {
        private final boolean toggle;

        IconButton(Icon icon, boolean toggle) {
            super(icon);
            this.toggle = toggle;
            setFocusPainted(false);
            setContentAreaFilled(false);
            setBorderPainted(false);
            setRolloverEnabled(true);
            setBorder(BorderFactory.createEmptyBorder());
            setPreferredSize(new Dimension(34, 28));
            setMaximumSize(new Dimension(34, 28));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setFocusable(false); // keep the keyboard on the map (shortcuts), never "jump" to the next control
            if (!toggle) {
                // a plain button: never stays pressed
                addActionListener(e -> setSelected(false));
            }
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = Icons.smooth(g);
            boolean on = toggle && isSelected();
            boolean hover = isEnabled() && getModel().isRollover();
            boolean pressed = isEnabled() && getModel().isPressed();
            g2.setColor(on ? Theme.ACCENT_DIM : pressed ? Theme.BORDER : hover ? Theme.HOVER : Theme.PANEL_ALT);
            g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 7, 7);
            g2.setColor(on ? Theme.ACCENT : Theme.BORDER);
            g2.setStroke(new BasicStroke(on ? 1.5f : 1f));
            g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 7, 7);
            g2.dispose();
            Icon icon = getIcon();
            icon.paintIcon(this, g, (getWidth() - icon.getIconWidth()) / 2, (getHeight() - icon.getIconHeight()) / 2);
        }
    }

    /** Small "x" button. */
    public static JButton cross(String tooltip) {
        JButton b = new JButton() {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = Icons.smooth(g);
                g2.setColor(getModel().isRollover() ? Theme.HOVER : Theme.PANEL_ALT);
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 6, 6);
                g2.setColor(getModel().isRollover() ? Theme.ERROR : Theme.TEXT_DIM);
                g2.setStroke(new BasicStroke(1.6f));
                int cx = getWidth() / 2, cy = getHeight() / 2;
                g2.drawLine(cx - 4, cy - 4, cx + 4, cy + 4);
                g2.drawLine(cx + 4, cy - 4, cx - 4, cy + 4);
                g2.dispose();
            }
        };
        b.setRolloverEnabled(true);
        b.setBorder(BorderFactory.createEmptyBorder());
        b.setPreferredSize(new Dimension(24, 24));
        b.setToolTipText(tooltip);
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return b;
    }

    /** Section title with a line to the right, like the right bar's. */
    public static JComponent header(String text) {
        JPanel p = new JPanel(new BorderLayout(8, 0));
        p.setOpaque(false);
        JLabel l = new JLabel(text);
        l.setFont(Theme.fontBold.deriveFont(Theme.size(11.5f)));
        l.setForeground(Theme.ACCENT);
        p.add(l, BorderLayout.WEST);
        JPanel line = new JPanel() {
            @Override
            protected void paintComponent(Graphics g) {
                g.setColor(Theme.BORDER);
                g.fillRect(0, getHeight() / 2, getWidth(), 1);
            }
        };
        line.setOpaque(false);
        p.add(line, BorderLayout.CENTER);
        return p;
    }

    public static JLabel label(String text, Color colour) {
        JLabel l = new JLabel(text);
        l.setForeground(colour);
        return l;
    }
}
