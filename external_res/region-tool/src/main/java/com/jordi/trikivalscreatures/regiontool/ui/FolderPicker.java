package com.jordi.trikivalscreatures.regiontool.ui;

import javax.swing.JFileChooser;
import java.awt.SecondaryLoop;
import java.awt.Toolkit;
import java.awt.Window;
import java.io.File;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Picks a folder with the real Windows folder dialog (JavaFX's DirectoryChooser: Swing can't open Windows' folder
 * mode; MCA Selector does the same). If JavaFX can't start, falls back to Swing's folder chooser for the rest of the
 * session, so opening a world always works. {@code -Dtvc.regiontool.swingPicker=true} forces the Swing one.
 */
public final class FolderPicker {

    private static boolean fxFailed = Boolean.getBoolean("tvc.regiontool.swingPicker");
    private static boolean fxStarted;

    private FolderPicker() {
    }

    /** The chosen folder, or null if cancelled. Call on the Swing thread; the window is blocked while it's open. */
    public static Path choose(Window owner, String title, File start) {
        if (!fxFailed) {
            try {
                return chooseFx(owner, title, start);
            } catch (Throwable t) {
                fxFailed = true;
                System.err.println("Windows folder dialog not available (" + t + "), using the Swing one");
            }
        }
        return chooseSwing(owner, title, start);
    }

    private static Path chooseFx(Window owner, String title, File start) throws Throwable {
        if (!fxStarted) {
            try {
                javafx.application.Platform.startup(() -> { });
            } catch (IllegalStateException alreadyRunning) {
                // started before: fine
            }
            javafx.application.Platform.setImplicitExit(false);
            fxStarted = true;
        }
        AtomicReference<File> result = new AtomicReference<>();
        AtomicReference<Throwable> error = new AtomicReference<>();
        SecondaryLoop loop = Toolkit.getDefaultToolkit().getSystemEventQueue().createSecondaryLoop();
        javafx.application.Platform.runLater(() -> {
            javafx.stage.Stage holder = null;
            try {
                // an invisible always-on-top owner, so the dialog opens in front of the tool's window
                holder = new javafx.stage.Stage(javafx.stage.StageStyle.UTILITY);
                holder.setOpacity(0);
                holder.setAlwaysOnTop(true);
                holder.setWidth(1);
                holder.setHeight(1);
                if (owner != null) {
                    holder.setX(owner.getX() + owner.getWidth() / 2.0);
                    holder.setY(owner.getY() + owner.getHeight() / 3.0);
                }
                holder.show();
                javafx.stage.DirectoryChooser dc = new javafx.stage.DirectoryChooser();
                dc.setTitle(title);
                if (start != null && start.isDirectory()) dc.setInitialDirectory(start);
                result.set(dc.showDialog(holder));
            } catch (Throwable t) {
                error.set(t);
            } finally {
                if (holder != null) holder.hide();
                loop.exit();
            }
        });
        if (owner != null) owner.setEnabled(false);
        try {
            loop.enter();
        } finally {
            if (owner != null) {
                owner.setEnabled(true);
                owner.toFront();
            }
        }
        if (error.get() != null) throw error.get();
        return result.get() == null ? null : result.get().toPath();
    }

    private static Path chooseSwing(Window owner, String title, File start) {
        JFileChooser fc = new JFileChooser();
        fc.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        fc.setDialogTitle(title);
        if (start != null && start.isDirectory()) fc.setCurrentDirectory(start);
        return fc.showOpenDialog(owner) == JFileChooser.APPROVE_OPTION ? fc.getSelectedFile().toPath() : null;
    }
}
