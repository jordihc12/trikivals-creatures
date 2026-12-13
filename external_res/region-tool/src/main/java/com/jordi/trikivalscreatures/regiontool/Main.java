package com.jordi.trikivalscreatures.regiontool;

import com.jordi.trikivalscreatures.regiontool.data.Settings;
import com.jordi.trikivalscreatures.regiontool.ui.MainWindow;
import com.jordi.trikivalscreatures.regiontool.ui.Texts;
import com.jordi.trikivalscreatures.regiontool.ui.Theme;

import javax.swing.SwingUtilities;
import java.nio.file.Path;

/**
 * TrikiVals Region Tool: tags chunks of a world save with the regions and subregions that the
 * TrikiVals Creatures mod uses for spawning. Design: claude/region-tool.md.
 * Usage: {@code java -jar region-tool.jar [world folder]} (with no folder, reopens the last world).
 */
public final class Main {

    private Main() {
    }

    public static void main(String[] args) {
        Settings settings = Settings.load();
        Texts.load(settings.language);
        SwingUtilities.invokeLater(() -> {
            Theme.install();
            MainWindow w = new MainWindow(settings);
            MainWindow.setIcon(w);
            w.setVisible(true);
            String world = args.length > 0 ? args[0] : (settings.recentWorlds.isEmpty() ? null : settings.recentWorlds.get(0));
            if (world != null && MainWindow.stillThere(world)) w.openWorld(Path.of(world));
        });
    }
}
