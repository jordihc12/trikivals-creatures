package com.jordi.trikivalscreatures.regiontool.ui;

import javax.swing.KeyStroke;
import java.awt.Toolkit;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.util.EnumMap;
import java.util.Map;

/**
 * Every action of the menu bar with its keyboard shortcut (design: claude/region-tool.md, "Menu bar + Settings").
 * The menus show the shortcuts; the main window runs them. Part 2 (Settings) makes them editable: {@link #set}.
 */
public final class Shortcuts {

    /** The menu each action lives in (also the groups of Help > Keyboard Shortcuts). */
    public enum Menu { FILE, EDIT, VIEW, SELECTION, HELP }

    public enum Action {
        OPEN(Menu.FILE, "menu.file.open", KeyEvent.VK_O, true),
        CLOSE(Menu.FILE, "menu.file.close", KeyEvent.VK_W, true),
        SAVE(Menu.FILE, "menu.file.save", KeyEvent.VK_S, true),
        BACKUPS(Menu.FILE, "menu.file.backups", (KeyStroke) null),
        DIMENSION_1(Menu.FILE, "menu.file.dimension1", KeyEvent.VK_1, true),
        DIMENSION_2(Menu.FILE, "menu.file.dimension2", KeyEvent.VK_2, true),
        DIMENSION_3(Menu.FILE, "menu.file.dimension3", KeyEvent.VK_3, true),
        SETTINGS(Menu.FILE, "menu.file.settings", KeyEvent.VK_COMMA, true),
        QUIT(Menu.FILE, "menu.file.quit", KeyEvent.VK_Q, true),
        UNDO(Menu.EDIT, "menu.edit.undo", KeyEvent.VK_Z, true),
        REDO(Menu.EDIT, "menu.edit.redo", KeyEvent.VK_Y, true),
        TOOL_SELECT(Menu.EDIT, "menu.edit.select", KeyEvent.VK_V, false),
        TOOL_BRUSH(Menu.EDIT, "menu.edit.brush", KeyEvent.VK_B, false),
        TOOL_AREA(Menu.EDIT, "menu.edit.area", KeyEvent.VK_R, false),
        SIZE_DOWN(Menu.EDIT, "menu.edit.sizeDown", KeyEvent.VK_OPEN_BRACKET, false),
        SIZE_UP(Menu.EDIT, "menu.edit.sizeUp", KeyEvent.VK_CLOSE_BRACKET, false),
        FILTER_PICK(Menu.EDIT, "menu.edit.filterPick", KeyEvent.VK_F, false),
        FILTER_CLEAR(Menu.EDIT, "menu.edit.filterClear", KeyStroke.getKeyStroke(KeyEvent.VK_F, InputEvent.SHIFT_DOWN_MASK)),
        RELOAD(Menu.VIEW, "menu.view.reload", KeyEvent.VK_F5, false),
        CHUNK_GRID(Menu.VIEW, "menu.view.chunkGrid", KeyEvent.VK_G, false),
        REGION_GRID(Menu.VIEW, "menu.view.regionGrid", KeyStroke.getKeyStroke(KeyEvent.VK_G, InputEvent.SHIFT_DOWN_MASK)),
        TOOLTIP(Menu.VIEW, "menu.view.tooltip", KeyEvent.VK_T, false),
        LABELS(Menu.VIEW, "menu.view.labels", KeyEvent.VK_L, false),
        GO_TO(Menu.VIEW, "menu.view.goTo", KeyEvent.VK_G, true),
        RESET_ZOOM(Menu.VIEW, "menu.view.resetZoom", KeyEvent.VK_0, true),
        SELECT_ALL(Menu.SELECTION, "menu.selection.all", KeyEvent.VK_A, true),
        CLEAR_SELECTION(Menu.SELECTION, "menu.selection.clear", KeyEvent.VK_ESCAPE, false),
        INVERT_SELECTION(Menu.SELECTION, "menu.selection.invert", KeyEvent.VK_I, true),
        SHORTCUTS(Menu.HELP, "menu.help.shortcuts", KeyEvent.VK_F1, false),
        ABOUT(Menu.HELP, "menu.help.about", (KeyStroke) null);

        public final Menu menu;
        /** Text key of the menu item. */
        public final String textKey;
        public final KeyStroke defaultKey;

        Action(Menu menu, String textKey, int key, boolean ctrl) {
            // (not MENU_MASK: the enum is set up before the outer class)
            this(menu, textKey, KeyStroke.getKeyStroke(key, ctrl ? Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx() : 0));
        }

        Action(Menu menu, String textKey, KeyStroke key) {
            this.menu = menu;
            this.textKey = textKey;
            this.defaultKey = key;
        }
    }

    /** Ctrl on Windows and Linux, Cmd on macOS. */
    public static final int MENU_MASK = Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx();

    private static final Map<Action, KeyStroke> CURRENT = new EnumMap<>(Action.class);

    static {
        for (Action a : Action.values()) CURRENT.put(a, a.defaultKey);
    }

    private Shortcuts() {
    }

    /** The shortcut of an action, or null if it has none. */
    public static KeyStroke get(Action a) {
        return CURRENT.get(a);
    }

    /** Changes the shortcut of an action (null removes it). */
    public static void set(Action a, KeyStroke k) {
        CURRENT.put(a, k);
    }

    /** All shortcuts back to their defaults. */
    public static void restoreDefaults() {
        for (Action a : Action.values()) CURRENT.put(a, a.defaultKey);
    }

    /** A copy of every action's shortcut (for Settings to edit). */
    public static Map<Action, KeyStroke> all() {
        return new EnumMap<>(CURRENT);
    }

    /** Sets every shortcut at once (Settings > Apply). */
    public static void setAll(Map<Action, KeyStroke> keys) {
        for (Action a : Action.values()) CURRENT.put(a, keys.get(a));
    }

    /** Loads the changed shortcuts saved in the settings (action name -> "ctrl pressed G", "" = none). */
    public static void load(Map<String, String> changed) {
        restoreDefaults();
        for (Map.Entry<String, String> e : changed.entrySet()) {
            Action a;
            try {
                a = Action.valueOf(e.getKey());
            } catch (IllegalArgumentException ex) {
                continue; // an action that no longer exists
            }
            if (e.getValue() == null || e.getValue().isEmpty()) {
                CURRENT.put(a, null);
            } else {
                KeyStroke k = KeyStroke.getKeyStroke(e.getValue());
                if (k != null && allowed(k)) CURRENT.put(a, k);
            }
        }
    }

    /** The shortcuts that differ from their defaults, for saving. */
    public static Map<String, String> changes() {
        Map<String, String> m = new java.util.LinkedHashMap<>();
        for (Action a : Action.values()) {
            KeyStroke k = CURRENT.get(a);
            if (!java.util.Objects.equals(k, a.defaultKey)) m.put(a.name(), k == null ? "" : k.toString());
        }
        return m;
    }

    /**
     * Whether a key can be a shortcut: not a bare modifier, not keys that move around or type in a pop-up
     * (Esc, Enter, Tab, Space, arrows, Backspace, Delete on their own) and not copy / paste / cut.
     */
    public static boolean allowed(KeyStroke k) {
        int code = k.getKeyCode(), m = k.getModifiers() & (InputEvent.SHIFT_DOWN_MASK | InputEvent.CTRL_DOWN_MASK
                | InputEvent.ALT_DOWN_MASK | InputEvent.META_DOWN_MASK);
        switch (code) {
            case KeyEvent.VK_SHIFT, KeyEvent.VK_CONTROL, KeyEvent.VK_ALT, KeyEvent.VK_META, KeyEvent.VK_ALT_GRAPH,
                 KeyEvent.VK_CAPS_LOCK, KeyEvent.VK_WINDOWS, KeyEvent.VK_CONTEXT_MENU, KeyEvent.VK_UNDEFINED -> {
                return false;
            }
            default -> { }
        }
        if (m == 0 || m == InputEvent.SHIFT_DOWN_MASK) {
            switch (code) {
                case KeyEvent.VK_ESCAPE, KeyEvent.VK_ENTER, KeyEvent.VK_TAB, KeyEvent.VK_SPACE, KeyEvent.VK_UP,
                     KeyEvent.VK_DOWN, KeyEvent.VK_LEFT, KeyEvent.VK_RIGHT, KeyEvent.VK_BACK_SPACE, KeyEvent.VK_DELETE -> {
                    return false;
                }
                default -> { }
            }
        }
        if (m == MENU_MASK && (code == KeyEvent.VK_C || code == KeyEvent.VK_V || code == KeyEvent.VK_X)) return false;
        return true;
    }

    /** The action that uses a key in {@code keys}, other than {@code except}; null if none. */
    public static Action user(Map<Action, KeyStroke> keys, KeyStroke k, Action except) {
        for (Map.Entry<Action, KeyStroke> e : keys.entrySet()) {
            if (e.getKey() != except && k.equals(e.getValue())) return e.getKey();
        }
        return null;
    }

    /**
     * The action for a key press, or null. Ctrl+Shift+Z is always a second Redo. A shortcut without Ctrl/Alt/Meta
     * never fires while typing in a text field, and neither does one the text field uses itself (Ctrl+A, Ctrl+C...).
     */
    public static Action find(KeyEvent e, boolean inTextField, KeyStroke textFieldUses) {
        int mods = e.getModifiersEx() & (InputEvent.SHIFT_DOWN_MASK | InputEvent.CTRL_DOWN_MASK | InputEvent.ALT_DOWN_MASK
                | InputEvent.META_DOWN_MASK | InputEvent.ALT_GRAPH_DOWN_MASK);
        KeyStroke ks = KeyStroke.getKeyStroke(e.getKeyCode(), mods);
        if (inTextField) {
            boolean command = (mods & (InputEvent.CTRL_DOWN_MASK | InputEvent.ALT_DOWN_MASK | InputEvent.META_DOWN_MASK)) != 0;
            if (!command || ks.equals(textFieldUses)) return null;
        }
        for (Map.Entry<Action, KeyStroke> en : CURRENT.entrySet()) if (ks.equals(en.getValue())) return en.getKey();
        if (ks.equals(KeyStroke.getKeyStroke(KeyEvent.VK_Z, MENU_MASK | InputEvent.SHIFT_DOWN_MASK))) return Action.REDO;
        return null;
    }

    /** A shortcut as people read it: "Ctrl+Shift+G", "F5", "[". */
    public static String describe(KeyStroke k) {
        if (k == null) return "";
        StringBuilder b = new StringBuilder();
        int m = k.getModifiers();
        if ((m & InputEvent.CTRL_DOWN_MASK) != 0) b.append("Ctrl+");
        if ((m & InputEvent.META_DOWN_MASK) != 0) b.append("Cmd+");
        if ((m & InputEvent.ALT_DOWN_MASK) != 0) b.append("Alt+");
        if ((m & InputEvent.SHIFT_DOWN_MASK) != 0) b.append(Texts.t("key.shift")).append('+');
        b.append(switch (k.getKeyCode()) {
            case KeyEvent.VK_ESCAPE -> "Esc";
            case KeyEvent.VK_OPEN_BRACKET -> "[";
            case KeyEvent.VK_CLOSE_BRACKET -> "]";
            case KeyEvent.VK_COMMA -> ",";
            default -> KeyEvent.getKeyText(k.getKeyCode());
        });
        return b.toString();
    }
}
