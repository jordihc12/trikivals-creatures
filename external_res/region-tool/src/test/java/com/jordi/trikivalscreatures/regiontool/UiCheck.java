package com.jordi.trikivalscreatures.regiontool;

import com.jordi.trikivalscreatures.regiontool.data.RegionCatalog;
import com.jordi.trikivalscreatures.regiontool.data.Settings;
import com.jordi.trikivalscreatures.regiontool.ui.Dialogs;
import com.jordi.trikivalscreatures.regiontool.ui.MainWindow;
import com.jordi.trikivalscreatures.regiontool.ui.Texts;
import com.jordi.trikivalscreatures.regiontool.ui.Theme;
import com.jordi.trikivalscreatures.regiontool.world.Dimension;

import javax.imageio.ImageIO;
import javax.swing.AbstractButton;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.Container;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.Robot;
import java.awt.Window;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;

/**
 * Automated UI walk-through for Claude's workspace (run under Xvfb, or on a PC without touching the mouse):
 * opens the test world, paints, undoes, creates a region with a creature in the pop-up, edits one, and saves
 * screenshots to the output folder. Prints CHECK lines. Not part of the tool's jar. Args: world folder, output folder.
 */
public final class UiCheck {

    private static Robot robot;
    private static final AtomicReference<Throwable> uncaught = new AtomicReference<>();
    private static MainWindow window;
    private static File out;
    private static int failures;

    public static void main(String[] args) throws Exception {
        // the walkthrough saves: it works on a fresh copy of the test world
        Path world = new File(args[1], "world").toPath();
        if (java.nio.file.Files.exists(world)) try (var w = java.nio.file.Files.walk(world)) {
            w.sorted(java.util.Comparator.reverseOrder()).forEach(f -> f.toFile().delete());
        }
        Path source = Path.of(args[0]);
        try (var w = java.nio.file.Files.walk(source)) {
            for (Path f : w.toList()) {
                Path t = world.resolve(source.relativize(f).toString());
                if (java.nio.file.Files.isDirectory(f)) java.nio.file.Files.createDirectories(t);
                else java.nio.file.Files.copy(f, t);
            }
        }
        out = new File(args[1]);
        out.mkdirs();
        // fresh tool data every run (library, settings): a region created by an earlier run would clash
        File appData = new File(out, "appdata");
        if (appData.exists()) try (var w = java.nio.file.Files.walk(appData.toPath())) {
            w.sorted(java.util.Comparator.reverseOrder()).forEach(f -> f.toFile().delete());
        }
        System.setProperty("tvc.regiontool.data", new File(out, "appdata").getAbsolutePath());
        // Go To position reading (no window needed)
        check("Go To reads 'x, z', 'x z', F3 'x y z', decimals; rejects text", java.util.Arrays.equals(Dialogs.parsePosition("-1250, 340"), new long[]{-1250, 340})
                && java.util.Arrays.equals(Dialogs.parsePosition("12 -7"), new long[]{12, -7})
                && java.util.Arrays.equals(Dialogs.parsePosition("100.7 64 -20.2"), new long[]{100, -21})
                && java.util.Arrays.equals(Dialogs.parsePosition("5,-9"), new long[]{5, -9})
                && Dialogs.parsePosition("abc") == null && Dialogs.parsePosition("1") == null && Dialogs.parsePosition("1 2 3 4") == null);
        Settings settings = Settings.load();
        settings.language = "es";
        Texts.load("es");
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> {
            uncaught.set(e);
            e.printStackTrace();
        });
        robot = new Robot();
        robot.setAutoDelay(30);
        SwingUtilities.invokeAndWait(() -> {
            Theme.install();
            Theme.apply(settings);
            window = new MainWindow(settings);
            window.setLocation(0, 0);
            window.setSize(1440, 880);
            window.setVisible(true);
            window.openWorld(world);
        });
        Thread.sleep(4500);
        shot("01-opened");

        // pick Mallorca as brush (click its name in the region list), size 3, paint a stroke
        clickListEntry(0, "mallorca");
        check("brush picked switches to the Brush tool", window.map().tool() == com.jordi.trikivalscreatures.regiontool.ui.MapPanel.Tool.BRUSH);
        SwingUtilities.invokeAndWait(() -> find(window, JComboBox.class, c -> c.getItemCount() == 8).setSelectedIndex(2));
        drag(chunk(8, 9), chunk(12, 9), InputEvent.BUTTON1_DOWN_MASK);
        Thread.sleep(500);
        int painted = window.model().pendingChunks();
        check("stroke painted 3 x 7 chunks", painted == 21);
        click(chunk(10, 9), InputEvent.BUTTON3_DOWN_MASK);
        Thread.sleep(300);
        check("right click erased a 3 x 3 square", window.model().pendingChunks() == 21 - 9);
        shot("02-painted-and-erased");
        key(KeyEvent.VK_Z, true);
        check("Ctrl+Z undoes the erase", window.model().pendingChunks() == 21);
        key(KeyEvent.VK_Z, true);
        check("Ctrl+Z again undoes the stroke", window.model().pendingChunks() == 0);
        key(KeyEvent.VK_Y, true);
        check("Ctrl+Y redoes the stroke", window.model().pendingChunks() == 21);
        check("after redo to the last step the map keeps the keyboard (no drop-down highlighted)", focusOnMap());
        click(centre(find(window, JComboBox.class, c -> c.getItemCount() == 2 && "es".equals(c.getItemAt(0)))), InputEvent.BUTTON1_DOWN_MASK);
        Thread.sleep(300);
        robot.keyPress(KeyEvent.VK_ESCAPE);
        robot.keyRelease(KeyEvent.VK_ESCAPE);
        Thread.sleep(200);
        check("a drop-down never keeps the keyboard focus", focusOnMap());
        check("Esc closes an open drop-down", find(window, JComboBox.class, c -> c.isPopupVisible()) == null);

        // Area tool (R): drag a rectangle, release paints it; right drag erases; options follow the tool
        JComboBox<?> sizeBox = find(window, JComboBox.class, c -> c.getItemCount() == 8);
        check("Brush tool shows the size", sizeBox.isShowing());
        key(KeyEvent.VK_R, false);
        check("R picks the Area tool, which hides the size", window.map().tool() == com.jordi.trikivalscreatures.regiontool.ui.MapPanel.Tool.AREA && !sizeBox.isShowing());
        int before = window.model().pendingChunks();
        drag(chunk(8, -12), chunk(11, -10), InputEvent.BUTTON1_DOWN_MASK);
        Thread.sleep(400);
        check("area painted a 4 x 3 rectangle on release", window.model().pendingChunks() == before + 12
                && "mallorca".equals(window.model().tags(Dimension.OVERWORLD, 11, -10).region()));
        shot("02b-area-painted");
        drag(chunk(8, -12), chunk(9, -11), InputEvent.BUTTON3_DOWN_MASK);
        Thread.sleep(400);
        check("right drag erased a 2 x 2 part", window.model().pendingChunks() == before + 8);
        key(KeyEvent.VK_Z, true);
        key(KeyEvent.VK_Z, true);
        check("undo the area (2 steps)", window.model().pendingChunks() == before);

        // Select tool: selection changes can be undone
        key(KeyEvent.VK_V, false);
        check("Select hides the brush options", !sizeBox.isShowing());
        click(chunk(0, 0), InputEvent.BUTTON1_DOWN_MASK);
        click(chunk(1, 1), InputEvent.BUTTON1_DOWN_MASK);
        Thread.sleep(300);
        long k00 = com.jordi.trikivalscreatures.regiontool.world.DimensionIndex.key(0, 0), k11 = com.jordi.trikivalscreatures.regiontool.world.DimensionIndex.key(1, 1);
        check("click selects chunk 1,1", window.selection().equals(java.util.Set.of(k11)));
        key(KeyEvent.VK_Z, true);
        check("Ctrl+Z brings back the previous selection (0,0)", window.selection().equals(java.util.Set.of(k00)));
        key(KeyEvent.VK_Y, true);
        check("Ctrl+Y redoes it (1,1)", window.selection().equals(java.util.Set.of(k11)));
        robot.keyPress(KeyEvent.VK_ESCAPE);
        robot.keyRelease(KeyEvent.VK_ESCAPE);
        Thread.sleep(200);
        key(KeyEvent.VK_Z, true);
        check("Esc clears, Ctrl+Z restores", window.selection().equals(java.util.Set.of(k11)));

        // picking a region goes back to the last paint tool (Area here, it was used before Select)
        clickListEntry(0, "mallorca");
        check("picking a region returns to the last paint tool (Area)", window.map().tool() == com.jordi.trikivalscreatures.regiontool.ui.MapPanel.Tool.AREA);
        key(KeyEvent.VK_B, false);
        clickListEntry(0, "mallorca");

        // Create pop-up: empty name -> error; name fills the id; creature row
        int mallorcaColour = window.model().catalog.get(RegionCatalog.Kind.REGION, "mallorca").colour;
        clickButton(window, Texts.t("list.createRegionButton"), 0);
        JDialog d = waitDialog();
        shot(d, "03-create-empty");
        clickButton(d, Texts.t("dialog.create"), 0);
        Thread.sleep(300);
        shot(d, "04-create-error");
        List<JTextField> fields = all(d, JTextField.class, f -> f.isShowing());
        click(centre(fields.get(0)), InputEvent.BUTTON1_DOWN_MASK);
        type("Isla Norte!");
        Thread.sleep(200);
        check("id follows the name (rules 1 and 5)", "isla-norte".equals(fields.get(1).getText()));
        JTextField group = ((JTextField) find(d, JComboBox.class, c -> c.isEditable()).getEditor().getEditorComponent());
        click(centre(group), InputEvent.BUTTON1_DOWN_MASK);
        type("Islas");
        clickButton(d, Texts.t("dialog.addCreature"), 0);
        Thread.sleep(400);
        JMenuItem first = find(d, JMenuItem.class, m -> m.isShowing());
        click(centre(first), InputEvent.BUTTON1_DOWN_MASK);
        Thread.sleep(400);
        fields = all(d, JTextField.class, f -> f.isShowing());
        // fields: name, id, group editor, weight, min, max
        JTextField weight = fields.get(3), min = fields.get(4), max = fields.get(5);
        click(centre(weight), InputEvent.BUTTON1_DOWN_MASK);
        selectAllAndType("25");
        click(centre(min), InputEvent.BUTTON1_DOWN_MASK);
        type("4");
        click(centre(max), InputEvent.BUTTON1_DOWN_MASK);
        type("2");
        AbstractButton sand = find(d, AbstractButton.class, b -> "sand".equals(b.getText()));
        click(centre(sand), InputEvent.BUTTON1_DOWN_MASK);
        clickButton(d, Texts.t("dialog.create"), 0);
        Thread.sleep(300);
        shot(d, "05-create-group-error");
        click(centre(min), InputEvent.BUTTON1_DOWN_MASK);
        selectAllAndType("2");
        click(centre(max), InputEvent.BUTTON1_DOWN_MASK);
        selectAllAndType("4");
        shot(d, "06-create-filled");
        clickButton(d, Texts.t("dialog.create"), 0);
        Thread.sleep(600);
        RegionCatalog.Entry isla = window.model().catalog.get(RegionCatalog.Kind.REGION, "isla-norte");
        check("created Isla Norte with group and creature row", isla != null && "Islas".equals(isla.group) && isla.spawns.size() == 1
                && isla.spawns.get(0).weight() == 25 && isla.spawns.get(0).minGroup() == 2 && isla.spawns.get(0).variants().contains("sand"));
        check("colours stay put when a region is added", window.model().catalog.get(RegionCatalog.Kind.REGION, "mallorca").colour == mallorcaColour);
        // the new region is the brush: paint one 3x3 spot with it
        click(chunk(13, 13), InputEvent.BUTTON1_DOWN_MASK);
        Thread.sleep(300);
        check("painted with the new region", "isla-norte".equals(window.model().tags(Dimension.OVERWORLD, 13, 13).region()));
        shot("07-new-region-painted");

        // Edit Mallorca (used): id and type locked
        clickEdit(0, "mallorca");
        JDialog e = waitDialog();
        List<JTextField> ef = all(e, JTextField.class, f -> f.isShowing());
        check("edit: id locked while used", !ef.get(1).isEnabled());
        shot(e, "08-edit-locked");
        clickButton(e, Texts.t("dialog.cancel"), 0);
        Thread.sleep(300);

        // select a painted chunk: right bar shows the new region
        key(KeyEvent.VK_V, false);
        check("V switches to Select after a pop-up", window.map().tool() == com.jordi.trikivalscreatures.regiontool.ui.MapPanel.Tool.SELECT);
        click(chunk(13, 13), InputEvent.BUTTON1_DOWN_MASK);
        Thread.sleep(900);
        shot("09-selected-new-region");

        // ---- menu bar (part 1) ----
        check("menu bar: Archivo, Editar, Ver, Selecci\u00f3n, Ayuda", window.getJMenuBar() != null && window.getJMenuBar().getMenuCount() == 5
                && "Archivo".equals(window.getJMenuBar().getMenu(0).getText()) && "Ayuda".equals(window.getJMenuBar().getMenu(4).getText()));
        click(centre(window.getJMenuBar().getMenu(1)), InputEvent.BUTTON1_DOWN_MASK);
        Thread.sleep(400);
        shotScreen("10-edit-menu");
        robot.keyPress(KeyEvent.VK_ESCAPE);
        robot.keyRelease(KeyEvent.VK_ESCAPE);
        Thread.sleep(300);
        check("Esc closes the menu without clearing the selection", window.selection().size() == 1);
        click(centre(window.getJMenuBar().getMenu(2)), InputEvent.BUTTON1_DOWN_MASK);
        Thread.sleep(400);
        shotScreen("11-view-menu");
        robot.keyPress(KeyEvent.VK_ESCAPE);
        robot.keyRelease(KeyEvent.VK_ESCAPE);
        Thread.sleep(300);

        int full = (int) window.model().indexes.get(Dimension.OVERWORLD).chunks.values().stream()
                .filter(c -> "minecraft:full".equals(c.status())).count();
        key(KeyEvent.VK_A, true);
        check("Ctrl+A selects every full chunk (" + full + ")", window.selection().size() == full);
        shot("12-select-all");
        key(KeyEvent.VK_I, true);
        check("Ctrl+I inverts (nothing left)", window.selection().isEmpty());
        key(KeyEvent.VK_Z, true);
        check("Ctrl+Z gives the full selection back", window.selection().size() == full);
        robot.keyPress(KeyEvent.VK_ESCAPE);
        robot.keyRelease(KeyEvent.VK_ESCAPE);
        Thread.sleep(200);
        key(KeyEvent.VK_I, true);
        check("Esc clears; Ctrl+I on nothing selects all", window.selection().size() == full);
        robot.keyPress(KeyEvent.VK_ESCAPE);
        robot.keyRelease(KeyEvent.VK_ESCAPE);
        Thread.sleep(200);

        key(KeyEvent.VK_G, false);
        check("G turns the chunk grid off (and is remembered)", !settings.chunkGrid && settings.regionGrid);
        robot.keyPress(KeyEvent.VK_SHIFT);
        key(KeyEvent.VK_G, false);
        robot.keyRelease(KeyEvent.VK_SHIFT);
        check("Shift+G turns the region file grid off", !settings.regionGrid);
        shot("13-grids-off");
        key(KeyEvent.VK_G, false);
        robot.keyPress(KeyEvent.VK_SHIFT);
        key(KeyEvent.VK_G, false);
        robot.keyRelease(KeyEvent.VK_SHIFT);
        check("both grids back on", settings.chunkGrid && settings.regionGrid);

        // Go To: wrong text keeps the pop-up with an error; F3-style "x y z" centres the map
        key(KeyEvent.VK_G, true);
        JDialog g = waitDialog();
        JTextField pos = find(g, JTextField.class, f -> f.isShowing());
        click(centre(pos), InputEvent.BUTTON1_DOWN_MASK);
        type("hola");
        key(KeyEvent.VK_ENTER, false);
        Thread.sleep(300);
        shot(g, "14-goto-error");
        check("Go To: wrong text shows an error and stays open", g.isShowing());
        selectAllAndType("160 70 -320");
        key(KeyEvent.VK_ENTER, false);
        Thread.sleep(400);
        double[] c = window.map().centre();
        check("Go To centres on X 160, Z -320", !g.isShowing() && Math.abs(c[0] - 160.5) < 0.01 && Math.abs(c[1] + 319.5) < 0.01);
        shot("15-goto-mark");
        key(KeyEvent.VK_0, true);
        check("Ctrl+0 resets the zoom to 100%", "100%".equals(window.map().zoomLabel()));

        // dimensions by shortcut
        key(KeyEvent.VK_2, true);
        Thread.sleep(800);
        check("Ctrl+2 shows the Nether", "minecraft:the_nether".equals(window.currentDimension()));

        // Help
        key(KeyEvent.VK_F1, false);
        JDialog h = waitDialog();
        shot(h, "16-shortcuts");
        robot.keyPress(KeyEvent.VK_ESCAPE);
        robot.keyRelease(KeyEvent.VK_ESCAPE);
        Thread.sleep(300);
        check("F1 shows the shortcuts and Esc closes it", !h.isShowing());
        click(centre(window.getJMenuBar().getMenu(4)), InputEvent.BUTTON1_DOWN_MASK);
        Thread.sleep(400);
        JMenuItem about = find(window.getJMenuBar().getMenu(4).getPopupMenu(), JMenuItem.class, m -> Texts.t("menu.help.about").equals(m.getText()));
        click(centre(about), InputEvent.BUTTON1_DOWN_MASK);
        JDialog ab = waitDialog();
        shot(ab, "17-about");
        clickButton(ab, Texts.t("dialog.close"), 0);
        check("About opens and closes", !ab.isShowing());

        // Reload with unsaved changes: asks, then reads the world again, same dimension and view
        int pendingBefore = window.model().pendingChunks();
        double[] viewBefore = window.map().view();
        key(KeyEvent.VK_F5, false);
        JDialog r = waitDialog();
        shot(r, "18-reload-confirm");
        clickButton(r, Texts.t("unsaved.discard"), 0);
        Thread.sleep(5000);
        check("F5 reload drops the " + pendingBefore + " changes and keeps the Nether and the view", pendingBefore > 0
                && window.model().pendingChunks() == 0 && "minecraft:the_nether".equals(window.currentDimension())
                && java.util.Arrays.equals(viewBefore, window.map().view()));
        check("after reload nothing to undo", !window.model().history.canUndo());

        // ---- Saving (step 3) ----
        key(KeyEvent.VK_1, true);
        Thread.sleep(800);
        clickListEntry(0, "mallorca");
        click(chunk(13, 13), InputEvent.BUTTON1_DOWN_MASK);
        Thread.sleep(300);
        check("painted before saving", window.model().pendingChunks() > 0);
        shot("26-unsaved");
        key(KeyEvent.VK_S, true);
        JDialog sum = waitDialog();
        shot(sum, "27-save-summary");
        clickButton(sum, Texts.t("save.button"), 0);
        Thread.sleep(3000);
        check("Ctrl+S saves: nothing pending, written to disk", window.model().pendingChunks() == 0
                && "mallorca".equals(SaveChecks.open(world).tags(Dimension.OVERWORLD, 13, 13).region()));
        shot("28-saved");
        click(centre(window.getJMenuBar().getMenu(0)), InputEvent.BUTTON1_DOWN_MASK);
        Thread.sleep(400);
        JMenuItem backupsItem = find(window.getJMenuBar().getMenu(0).getPopupMenu(), JMenuItem.class, mi -> Texts.t("menu.file.backups").equals(mi.getText()));
        click(centre(backupsItem), InputEvent.BUTTON1_DOWN_MASK);
        JDialog bk = waitDialog();
        javax.swing.JList<?> bl = find(bk, javax.swing.JList.class, l -> true);
        check("File > Backups lists the backup of the save", bl.getModel().getSize() == 1);
        SwingUtilities.invokeAndWait(() -> bl.setSelectedIndex(0));
        shot(bk, "29-backups");
        clickButton(bk, Texts.t("backups.restore"), 0);
        JDialog ra = waitDialog();
        shot(ra, "30-restore-confirm");
        clickButton(ra, Texts.t("backups.restore"), 0);
        Thread.sleep(5000);
        check("Restore puts the world back (13,13 not Mallorca) and makes a backup first", !"mallorca".equals(window.model().tags(Dimension.OVERWORLD, 13, 13).region())
                && com.jordi.trikivalscreatures.regiontool.save.Backups.list(world).size() == 2);

        // ---- Settings (part 2) ----
        key(KeyEvent.VK_COMMA, true);
        JDialog st = waitDialog();
        shot(st, "19-settings-general");
        clickNamed(st, "tab-shortcuts");
        shot(st, "20-settings-shortcuts");
        clickNamed(st, "key-TOOL_BRUSH");
        Thread.sleep(300);
        key(KeyEvent.VK_P, false);
        Thread.sleep(300);
        check("Settings: Brush rebound to P", "P".equals(named(st, "key-TOOL_BRUSH", AbstractButton.class).getText()));
        clickNamed(st, "key-TOOL_AREA");
        Thread.sleep(300);
        key(KeyEvent.VK_P, false);
        JDialog clash = waitOtherDialog(st);
        shot(clash, "21-shortcut-clash");
        clickButton(clash, Texts.t("settings.shortcuts.swap"), 0);
        Thread.sleep(400);
        check("clash pop-up + Swap: Area gets P, Brush gets R", "P".equals(named(st, "key-TOOL_AREA", AbstractButton.class).getText())
                && "R".equals(named(st, "key-TOOL_BRUSH", AbstractButton.class).getText()));
        clickNamed(st, "key-UNDO");
        Thread.sleep(300);
        key(KeyEvent.VK_SPACE, false);
        Thread.sleep(300);
        check("Space can't be a shortcut (message, Undo unchanged)", named(st, "key-UNDO", AbstractButton.class).getText().startsWith("Ctrl")
                && find(st, JLabel.class, l -> l.getText() != null && l.getText().contains("no se puede")) != null);
        check("reset arrow shows on changed rows only", named(st, "reset-TOOL_AREA", Component.class).isVisible()
                && !find(st, Component.class, x -> "reset-UNDO".equals(x.getName())).isVisible());
        clickNamed(st, "tab-theme");
        clickNamed(st, "theme-light");
        Thread.sleep(400);
        check("Light theme shows at once", (Theme.BG.getRGB() & 0xFFFFFF) == Theme.Preset.LIGHT.rgb(Theme.Role.BG));
        shot(st, "22-settings-theme-light");
        shotScreen("23-app-light");
        SwingUtilities.invokeAndWait(() -> ((com.jordi.trikivalscreatures.regiontool.ui.SettingsDialog) st).setColour(Theme.Role.ACCENT, 0xE91E63));
        Thread.sleep(400);
        JDialog st2 = waitDialog();
        check("editing a colour switches to Custom, live", (Theme.ACCENT.getRGB() & 0xFFFFFF) == 0xE91E63
                && named(st2, "theme-custom", AbstractButton.class).isSelected());
        shot(st2, "24-settings-custom");
        clickButton(st2, Texts.t("dialog.cancel"), 0);
        Thread.sleep(400);
        check("Cancel: Dark again, shortcuts unchanged", (Theme.BG.getRGB() & 0xFFFFFF) == Theme.Preset.DARK.rgb(Theme.Role.BG)
                && com.jordi.trikivalscreatures.regiontool.ui.Shortcuts.get(com.jordi.trikivalscreatures.regiontool.ui.Shortcuts.Action.TOOL_BRUSH)
                .equals(javax.swing.KeyStroke.getKeyStroke(KeyEvent.VK_B, 0)));

        // theme file reading (Export's format)
        File themeFile = new File(out, "pink-theme.json");
        java.nio.file.Files.writeString(themeFile.toPath(), "{\"format\": 1, \"colours\": {\"ACCENT\": \"#E91E63\", \"BG\": \"#101010\"}}");
        var read = com.jordi.trikivalscreatures.regiontool.ui.SettingsDialog.readTheme(themeFile);
        check("theme file: given colours read, the rest from Dark", read != null && read.get(Theme.Role.ACCENT) == 0xE91E63
                && read.get(Theme.Role.BG) == 0x101010 && read.get(Theme.Role.TEXT) == Theme.Preset.DARK.rgb(Theme.Role.TEXT));

        // OK saves: Brush on P, High Contrast, text 110 %, opacity 60 %
        key(KeyEvent.VK_COMMA, true);
        JDialog st3 = waitDialog();
        SwingUtilities.invokeAndWait(() -> {
            named(st3, "textSize", JComboBox.class).setSelectedItem(110);
            named(st3, "opacity", javax.swing.JSlider.class).setValue(60);
        });
        check("opacity shows on the map at once", Math.abs(Theme.regionOpacity - 0.6f) < 0.001);
        clickNamed(st3, "tab-shortcuts");
        clickNamed(st3, "key-TOOL_BRUSH");
        Thread.sleep(300);
        key(KeyEvent.VK_P, false);
        Thread.sleep(300);
        clickNamed(st3, "tab-theme");
        clickNamed(st3, "theme-high-contrast");
        clickButton(st3, Texts.t("dialog.ok"), 0);
        Thread.sleep(800);
        Settings saved = Settings.load();
        check("OK saves text size, opacity, theme and the changed shortcut", saved.textSize == 110 && saved.regionOpacity == 60
                && "high-contrast".equals(saved.theme) && "pressed P".equals(saved.shortcuts.get("TOOL_BRUSH")));
        check("text is 110 %", Theme.font.getSize() == Math.round(13 * 1.1f));
        key(KeyEvent.VK_V, false);
        key(KeyEvent.VK_P, false);
        check("P now picks the Brush", window.map().tool() == com.jordi.trikivalscreatures.regiontool.ui.MapPanel.Tool.BRUSH);
        shot("25-app-high-contrast-110");

        // ---- Close World, the start pop-up, drag and drop (2026-12-13 22:25) ----
        key(KeyEvent.VK_W, true);
        JDialog afterClose = waitDialog();
        if (find(afterClose, AbstractButton.class, b -> Texts.t("unsaved.discard").equals(b.getText())) != null) {
            clickButton(afterClose, Texts.t("unsaved.discard"), 0);
            afterClose = waitDialog();
        }
        JDialog start = afterClose;
        check("Ctrl+W closes the world and shows the start pop-up", window.model() == null && Texts.t("start.title").equals(start.getTitle()));
        shot(start, "31-start-popup");
        pickFromList(named(start, "language", JComboBox.class), 1); // with the mouse: the list is open while it changes
        Thread.sleep(600);
        check("the pop-up's language list switches the pop-up and the window to English", "Open a World".equals(start.getTitle())
                && "File".equals(window.getJMenuBar().getMenu(0).getText()));
        shot(start, "31b-start-popup-en");
        pickFromList(named(start, "language", JComboBox.class), 0);
        Thread.sleep(600);
        check("switching the language from the open list works both ways (no error)", Texts.t("start.title").equals(start.getTitle())
                && "Abrir un Mundo".equals(start.getTitle()) && uncaught.get() == null);
        // the drop zone: a folder that isn't a world is refused with a message; level.dat opens its world
        Component zone = named(start, "drop-zone", Component.class);
        boolean refused = drop(zone, new File(out, "appdata"));
        Thread.sleep(300);
        check("dropping a folder that isn't a world shows a message and keeps the pop-up", !refused && start.isShowing()
                && find(start, JLabel.class, l -> Texts.t("start.notWorld").equals(l.getText())) != null);
        shot(start, "31c-drop-refused");
        drop(zone, world.resolve("level.dat").toFile());
        Thread.sleep(5000);
        check("dropping level.dat on the pop-up opens its world", !start.isShowing() && window.model() != null
                && window.model().save.folder.equals(world.toAbsolutePath().normalize()));
        key(KeyEvent.VK_W, true);
        JDialog start2 = waitDialog();
        clickNamed(start2, "recent-world");
        Thread.sleep(5000);
        check("a recent world in the start pop-up opens it", window.model() != null);

        System.out.println(failures == 0 ? "UI CHECKS PASSED" : failures + " UI CHECK(S) FAILED");
        System.exit(0);
    }

    // ---- helpers ----

    private static boolean focusOnMap() throws Exception {
        AtomicReference<Boolean> ok = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> {
            Component f = java.awt.KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
            ok.set(f == window.map() && !(f instanceof JComboBox));
        });
        return ok.get();
    }

    private static void check(String name, boolean ok) {
        System.out.println((ok ? "CHECK PASS  " : "CHECK FAIL  ") + name);
        if (!ok) failures++;
    }

    private static Point chunk(int cx, int cz) throws Exception {
        AtomicReference<Point> ref = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> {
            Point c = window.map().chunkCentre(cx, cz);
            Point o = window.map().getLocationOnScreen();
            ref.set(new Point(o.x + c.x, o.y + c.y));
        });
        return ref.get();
    }

    private static Point centre(Component c) throws Exception {
        AtomicReference<Point> ref = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> {
            Point o = c.getLocationOnScreen();
            ref.set(new Point(o.x + c.getWidth() / 2, o.y + c.getHeight() / 2));
        });
        return ref.get();
    }

    private static void click(Point p, int button) {
        robot.mouseMove(p.x, p.y);
        robot.mousePress(button);
        robot.mouseRelease(button);
        robot.waitForIdle();
    }

    private static void drag(Point a, Point b, int button) {
        robot.mouseMove(a.x, a.y);
        robot.mousePress(button);
        for (int i = 1; i <= 10; i++) robot.mouseMove(a.x + (b.x - a.x) * i / 10, a.y + (b.y - a.y) * i / 10);
        robot.mouseRelease(button);
        robot.waitForIdle();
    }

    private static void key(int code, boolean ctrl) {
        if (ctrl) robot.keyPress(KeyEvent.VK_CONTROL);
        robot.keyPress(code);
        robot.keyRelease(code);
        if (ctrl) robot.keyRelease(KeyEvent.VK_CONTROL);
        robot.waitForIdle();
        try { Thread.sleep(200); } catch (InterruptedException ignored) { }
    }

    private static void type(String s) {
        for (char c : s.toCharArray()) {
            boolean shift = Character.isUpperCase(c) || c == '!';
            int code = c == '!' ? KeyEvent.VK_1 : KeyEvent.getExtendedKeyCodeForChar(Character.toLowerCase(c));
            if (shift) robot.keyPress(KeyEvent.VK_SHIFT);
            robot.keyPress(code);
            robot.keyRelease(code);
            if (shift) robot.keyRelease(KeyEvent.VK_SHIFT);
        }
        robot.waitForIdle();
    }

    private static void selectAllAndType(String s) {
        key(KeyEvent.VK_A, true);
        type(s);
    }

    /** Clicks the name of an entry in the region (0) or subregion (1) list. */
    private static void clickListEntry(int list, String id) throws Exception {
        Point p = listRow(list, id, 120);
        click(p, InputEvent.BUTTON1_DOWN_MASK);
        Thread.sleep(300);
    }

    private static void clickEdit(int list, String id) throws Exception {
        Component rows = rows(list);
        Point p = listRow(list, id, rows.getWidth() - 34);
        click(p, InputEvent.BUTTON1_DOWN_MASK);
    }

    private static Component rows(int list) {
        List<Component> r = all(window, Component.class, c -> c.getClass().getName().endsWith("RegionListPanel$Rows"));
        return r.get(list);
    }

    private static Point listRow(int list, String id, int x) throws Exception {
        Component rows = rows(list);
        RegionCatalog.Kind kind = list == 0 ? RegionCatalog.Kind.REGION : RegionCatalog.Kind.SUBREGION;
        int index = 0;
        for (var g : window.model().catalog.grouped(kind).entrySet()) {
            if (g.getKey() == null && g.getValue().isEmpty()) continue;
            index++;
            for (RegionCatalog.Entry e : g.getValue()) {
                if (e.id.equals(id)) {
                    Point o = rows.getLocationOnScreen();
                    return new Point(o.x + x, o.y + index * 26 + 13);
                }
                if (!window.model().catalog.isFolded(kind, g.getKey())) index++;
            }
        }
        throw new IllegalStateException("not in list: " + id);
    }

    private static void clickButton(Container root, String text, int nth) throws Exception {
        List<AbstractButton> b = all(root, AbstractButton.class, x -> text.equals(x.getText()) && x.isShowing());
        Point p = centre(b.get(nth));
        // modal dialogs block the EDT caller, so click from here (robot thread)
        robot.mouseMove(p.x, p.y);
        robot.mousePress(InputEvent.BUTTON1_DOWN_MASK);
        robot.mouseRelease(InputEvent.BUTTON1_DOWN_MASK);
        Thread.sleep(300);
    }

    /** Opens a drop-down with the mouse and clicks one of its entries. */
    private static void pickFromList(JComboBox<?> box, int index) throws Exception {
        click(centre(box), InputEvent.BUTTON1_DOWN_MASK);
        Thread.sleep(500);
        AtomicReference<Point> at = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> {
            javax.swing.plaf.basic.ComboPopup popup = (javax.swing.plaf.basic.ComboPopup) box.getUI().getAccessibleChild(box, 0);
            javax.swing.JList<?> list = popup.getList();
            Rectangle cell = list.getCellBounds(index, index);
            Point o = list.getLocationOnScreen();
            at.set(new Point(o.x + cell.x + cell.width / 2, o.y + cell.y + cell.height / 2));
        });
        click(at.get(), InputEvent.BUTTON1_DOWN_MASK);
    }

    /** Drops a file on a component through its TransferHandler (what a drag from Explorer does). */
    private static boolean drop(Component target, File file) throws Exception {
        AtomicReference<Boolean> ok = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> {
            java.awt.datatransfer.Transferable t = new java.awt.datatransfer.Transferable() {
                public java.awt.datatransfer.DataFlavor[] getTransferDataFlavors() {
                    return new java.awt.datatransfer.DataFlavor[]{java.awt.datatransfer.DataFlavor.javaFileListFlavor};
                }

                public boolean isDataFlavorSupported(java.awt.datatransfer.DataFlavor f) {
                    return java.awt.datatransfer.DataFlavor.javaFileListFlavor.equals(f);
                }

                public Object getTransferData(java.awt.datatransfer.DataFlavor f) {
                    return List.of(file);
                }
            };
            javax.swing.JComponent c = (javax.swing.JComponent) target;
            ok.set(c.getTransferHandler().importData(new javax.swing.TransferHandler.TransferSupport(c, t)));
        });
        return ok.get();
    }

    private static void clickNamed(Container root, String name) throws Exception {
        Component c = named(root, name, Component.class);
        if (c instanceof javax.swing.JComponent jc) {
            SwingUtilities.invokeAndWait(() -> jc.scrollRectToVisible(new Rectangle(0, 0, jc.getWidth(), jc.getHeight())));
            Thread.sleep(200);
        }
        Point p = centre(c);
        robot.mouseMove(p.x, p.y);
        robot.mousePress(InputEvent.BUTTON1_DOWN_MASK);
        robot.mouseRelease(InputEvent.BUTTON1_DOWN_MASK);
        Thread.sleep(300);
    }

    private static <T> T named(Container root, String name, Class<T> type) {
        T t = find(root, type, c -> name.equals(((Component) c).getName()) && ((Component) c).isShowing());
        if (t == null) throw new IllegalStateException("not found: " + name);
        return t;
    }

    private static JDialog waitOtherDialog(JDialog not) throws Exception {
        for (int i = 0; i < 40; i++) {
            for (Window w : Window.getWindows()) if (w instanceof JDialog d && d != not && d.isShowing()) {
                Thread.sleep(400);
                return d;
            }
            Thread.sleep(100);
        }
        throw new IllegalStateException("no second dialog");
    }

    private static JDialog waitDialog() throws Exception {
        for (int i = 0; i < 40; i++) {
            for (Window w : Window.getWindows()) if (w instanceof JDialog d && d.isShowing()) {
                Thread.sleep(400);
                return d;
            }
            Thread.sleep(100);
        }
        throw new IllegalStateException("no dialog");
    }

    private static void shot(String name) throws Exception {
        shot(window, name);
    }

    /** The whole screen (open menus are separate windows). */
    private static void shotScreen(String name) throws Exception {
        robot.waitForIdle();
        Thread.sleep(300);
        Rectangle r = window.getBounds();
        r.height += 0;
        ImageIO.write(robot.createScreenCapture(new Rectangle(r.x, r.y, Math.min(r.width, 900), Math.min(r.height, 560))), "png", new File(out, name + ".png"));
    }

    private static void shot(Window w, String name) throws Exception {
        robot.waitForIdle();
        Thread.sleep(300);
        Rectangle r = w.getBounds();
        ImageIO.write(robot.createScreenCapture(r), "png", new File(out, name + ".png"));
    }

    private static <T> T find(Container root, Class<T> type, Predicate<T> p) {
        List<T> l = all(root, type, p);
        return l.isEmpty() ? null : l.get(0);
    }

    private static <T> List<T> all(Container root, Class<T> type, Predicate<T> p) {
        List<T> out = new ArrayList<>();
        walk(root, c -> {
            if (type.isInstance(c) && p.test(type.cast(c))) out.add(type.cast(c));
        });
        return out;
    }

    private static void walk(Component c, java.util.function.Consumer<Component> f) {
        f.accept(c);
        if (c instanceof Container ct) for (Component k : ct.getComponents()) walk(k, f);
    }
}
