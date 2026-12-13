package com.jordi.trikivalscreatures.regiontool;

import com.jordi.trikivalscreatures.regiontool.data.Settings;
import com.jordi.trikivalscreatures.regiontool.ui.MainWindow;
import com.jordi.trikivalscreatures.regiontool.ui.Shortcuts;
import com.jordi.trikivalscreatures.regiontool.ui.Texts;
import com.jordi.trikivalscreatures.regiontool.ui.Theme;

import javax.swing.SwingUtilities;
import java.nio.file.Path;

/**
 * TrikiVals Region Tool: tags chunks of a world save with the regions and subregions that the
 * TrikiVals Creatures mod uses for spawning. Design: claude/region-tool.md.
 * Usage: {@code java -jar region-tool.jar [world folder]} (with no folder, asks which world to open).
 */
public final class Main {

    private Main() {
    }

    public static void main(String[] args) {
        Settings settings = Settings.load();
        Texts.load(settings.language);
        Shortcuts.load(settings.shortcuts);
        SwingUtilities.invokeLater(() -> {
            Theme.install();
            Theme.apply(settings);
            MainWindow w = new MainWindow(settings);
            MainWindow.setIcon(w);
            w.setVisible(true);
            // a world given on the command line opens directly; otherwise the "Abre un mundo" pop-up (no automatic reopening)
            if (args.length > 0 && MainWindow.stillThere(args[0])) w.openWorld(Path.of(args[0]));
            else SwingUtilities.invokeLater(w::showStart);
        });
    }
}
