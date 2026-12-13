package com.jordi.trikivalscreatures.regiontool;

import com.jordi.trikivalscreatures.regiontool.data.Settings;
import com.jordi.trikivalscreatures.regiontool.ui.MainWindow;
import com.jordi.trikivalscreatures.regiontool.ui.Texts;
import com.jordi.trikivalscreatures.regiontool.ui.Theme;

import javax.imageio.ImageIO;
import javax.swing.JComboBox;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.Container;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.Robot;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.io.File;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Automated UI walk-through for Claude's workspace (run under Xvfb): opens the test world, clicks
 * chunks, switches language and dimension, and saves screenshots. Not part of the tool's jar.
 * Args: world folder, output folder.
 */
public final class UiCheck {

    private static Robot robot;
    private static MainWindow window;

    public static void main(String[] args) throws Exception {
        Path world = Path.of(args[0]);
        File out = new File(args[1]);
        out.mkdirs();
        System.setProperty("tvc.regiontool.data", new File(out, "appdata").getAbsolutePath());
        Settings settings = Settings.load();
        settings.language = "es";
        Texts.load("es");
        robot = new Robot();
        robot.setAutoDelay(40);
        SwingUtilities.invokeAndWait(() -> {
            Theme.install();
            window = new MainWindow(settings);
            window.setLocation(0, 0);
            window.setSize(1400, 860);
            window.setVisible(true);
            window.openWorld(world);
        });
        Thread.sleep(4000);
        shot(out, "01-opened");

        clickChunk(3, 3, 0);
        Thread.sleep(1200);
        shot(out, "02-one-chunk");

        clickChunk(4, 4, InputEvent.SHIFT_DOWN_MASK);
        clickChunk(-1, -1, InputEvent.SHIFT_DOWN_MASK);
        clickChunk(-5, -5, InputEvent.SHIFT_DOWN_MASK);
        Thread.sleep(600);
        shot(out, "03-many-chunks");
        System.out.println("selection=" + window.selection().size());

        // zoom in twice around chunk 2,2 and drag a rectangle
        Point p = screen(2, 2);
        robot.mouseMove(p.x, p.y);
        robot.mouseWheel(-1);
        robot.mouseWheel(-1);
        Thread.sleep(1500);
        shot(out, "04-zoomed");

        // rectangle selection: chunks 0..1 x 0..3 (8 chunks), right bar sorted x then z with a line between each
        Point a = screen(0, 0), b = screen(1, 3);
        robot.mouseMove(a.x - 2, a.y - 2);
        robot.mousePress(InputEvent.BUTTON1_DOWN_MASK);
        robot.mouseMove((a.x + b.x) / 2, (a.y + b.y) / 2);
        robot.mouseMove(b.x + 2, b.y + 2);
        robot.mouseRelease(InputEvent.BUTTON1_DOWN_MASK);
        Thread.sleep(800);
        shot(out, "04b-rectangle");
        System.out.println("rectangle selection=" + window.selection().size());

        // language to English
        SwingUtilities.invokeAndWait(() -> find(window, JComboBox.class, 1).setSelectedItem("en"));
        Thread.sleep(800);
        shot(out, "05-english");

        // Nether
        SwingUtilities.invokeAndWait(() -> find(window, JComboBox.class, 0).setSelectedIndex(1));
        Thread.sleep(3000);
        clickChunk(0, 0, 0);
        Thread.sleep(1200);
        shot(out, "06-nether");

        // hide both bars
        robot.keyPress(KeyEvent.VK_ESCAPE);
        robot.keyRelease(KeyEvent.VK_ESCAPE);
        System.out.println("done");
        System.exit(0);
    }

    private static Point screen(int cx, int cz) throws Exception {
        AtomicReference<Point> ref = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> {
            Point c = window.map().chunkCentre(cx, cz);
            Point o = window.map().getLocationOnScreen();
            ref.set(new Point(o.x + c.x, o.y + c.y));
        });
        return ref.get();
    }

    private static void clickChunk(int cx, int cz, int modifiers) throws Exception {
        Point p = screen(cx, cz);
        robot.mouseMove(p.x, p.y);
        if ((modifiers & InputEvent.SHIFT_DOWN_MASK) != 0) robot.keyPress(KeyEvent.VK_SHIFT);
        robot.mousePress(InputEvent.BUTTON1_DOWN_MASK);
        robot.mouseRelease(InputEvent.BUTTON1_DOWN_MASK);
        if ((modifiers & InputEvent.SHIFT_DOWN_MASK) != 0) robot.keyRelease(KeyEvent.VK_SHIFT);
        robot.waitForIdle();
    }

    private static void shot(File dir, String name) throws Exception {
        robot.waitForIdle();
        Thread.sleep(300);
        Rectangle r = window.getBounds();
        ImageIO.write(robot.createScreenCapture(r), "png", new File(dir, name + ".png"));
    }

    @SuppressWarnings("unchecked")
    private static <T> T find(Container root, Class<T> type, int nth) {
        int[] n = {0};
        Object[] hit = {null};
        walk(root, c -> {
            if (hit[0] == null && type.isInstance(c) && n[0]++ == nth) hit[0] = c;
        });
        return (T) hit[0];
    }

    private static void walk(Component c, java.util.function.Consumer<Component> f) {
        f.accept(c);
        if (c instanceof Container ct) for (Component k : ct.getComponents()) walk(k, f);
    }
}
