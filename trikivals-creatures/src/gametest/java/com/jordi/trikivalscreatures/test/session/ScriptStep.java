package com.jordi.trikivalscreatures.test.session;

import net.minecraft.client.util.ScreenshotRecorder;
import net.minecraft.server.MinecraftServer;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * A scene written as a list of actions run one after the other: server work, commands, waits, client work,
 * screenshots. If an action throws, the scene records a FAIL and jumps to its {@link #always} actions (clean-up).
 * <pre>{@code
 * ScriptStep.of("region", "land spawning", 600)
 *         .commands("kill @e[type=!player]", "gamerule spawn_mobs true")
 *         .waitTicks(20)
 *         .server(server -> ...checks...)
 *         .screenshot("g10_18_land")
 *         .always(c -> ...)          // runs even after a failure or timeout
 * }</pre>
 */
public final class ScriptStep implements Step {
    private interface Action {
        void start(SessionContext c);

        boolean tick(SessionContext c);
    }

    private final String preset;
    private final String name;
    private final int timeoutSeconds;
    private final List<Action> actions = new ArrayList<>();
    private final List<Action> cleanup = new ArrayList<>();
    private List<Action> running;
    private int index;
    private boolean started;
    private boolean inCleanup;

    private ScriptStep(String preset, String name, int timeoutSeconds) {
        this.preset = preset;
        this.name = name;
        this.timeoutSeconds = timeoutSeconds;
    }

    public static ScriptStep of(String preset, String name, int timeoutSeconds) {
        return new ScriptStep(preset, name, timeoutSeconds);
    }

    @Override
    public String name() {
        return this.preset + "/" + this.name;
    }

    @Override
    public int timeoutSeconds() {
        return this.timeoutSeconds;
    }

    //region BUILDER
    /** Work on the server thread; the next action waits until it's done. */
    public ScriptStep server(Consumer<MinecraftServer> work) {
        return this.add(this.actions, serverAction(work));
    }

    /** Commands (without the slash) as an op at the Overworld origin. */
    public ScriptStep commands(String... commands) {
        return this.server(server -> SessionContext.commands(server, commands));
    }

    /** Work on the client thread. */
    public ScriptStep client(Consumer<SessionContext> work) {
        return this.add(this.actions, new Action() {
            @Override public void start(SessionContext c) { work.accept(c); }
            @Override public boolean tick(SessionContext c) { return true; }
        });
    }

    public ScriptStep waitTicks(int clientTicks) {
        return this.add(this.actions, new Action() {
            int left;
            @Override public void start(SessionContext c) { this.left = clientTicks; }
            @Override public boolean tick(SessionContext c) { return --this.left <= 0; }
        });
    }

    /** Waits until the condition holds (checked on the client thread every tick). */
    public ScriptStep waitUntil(Predicate<SessionContext> condition) {
        return this.add(this.actions, new Action() {
            @Override public void start(SessionContext c) {}
            @Override public boolean tick(SessionContext c) { return condition.test(c); }
        });
    }

    /** Saves {@code <results>/screenshots/<name>.png} (when screenshots are on). */
    public ScriptStep screenshot(String fileName) {
        return this.add(this.actions, new Action() {
            @Override
            public void start(SessionContext c) {
                if (!c.config.screenshots) return;
                ScreenshotRecorder.saveScreenshot(c.report.outDir().toFile(), fileName + ".png",
                        c.client.getFramebuffer(), 1, message -> c.report.log("screenshot " + fileName + ": " + message.getString()));
            }
            @Override public boolean tick(SessionContext c) { return true; }
        });
    }

    /** Clean-up on the server thread; runs at the end, also after a failure or a timeout. */
    public ScriptStep always(Consumer<MinecraftServer> work) {
        return this.add(this.cleanup, serverAction(work));
    }

    private ScriptStep add(List<Action> list, Action action) {
        list.add(action);
        return this;
    }

    private static Action serverAction(Consumer<MinecraftServer> work) {
        return new Action() {
            CompletableFuture<Void> future;
            @Override public void start(SessionContext c) { this.future = c.onServer(work); }
            @Override public boolean tick(SessionContext c) {
                if (!this.future.isDone()) return false;
                this.future.join(); // rethrows a failure of the server work
                return true;
            }
        };
    }
    //endregion

    //region RUNNING
    @Override
    public void start(SessionContext c) {
        this.running = this.actions;
        this.index = 0;
        this.started = false;
        this.inCleanup = false;
    }

    @Override
    public boolean tick(SessionContext c) {
        while (this.index < this.running.size()) {
            Action action = this.running.get(this.index);
            try {
                if (!this.started) {
                    action.start(c);
                    this.started = true;
                }
                if (!action.tick(c)) {
                    return false;
                }
            } catch (RuntimeException e) {
                Throwable cause = e.getCause() != null ? e.getCause() : e;
                c.report.add(this.preset, "scene", this.name + " (error)", "", SessionReport.Result.FAIL, 0,
                        cause.getClass().getSimpleName() + ": " + cause.getMessage());
                if (this.inCleanup) {
                    this.index++;
                    this.started = false;
                    continue;
                }
                this.toCleanup();
                continue;
            }
            this.index++;
            this.started = false;
        }
        if (!this.inCleanup) {
            this.toCleanup();
            return this.cleanup.isEmpty();
        }
        return true;
    }

    private void toCleanup() {
        this.inCleanup = true;
        this.running = this.cleanup;
        this.index = 0;
        this.started = false;
    }

    @Override
    public void onTimeout(SessionContext c) {
        c.report.add(this.preset, "scene", this.name + " (timeout)", "", SessionReport.Result.FAIL,
                this.timeoutSeconds * 1000L, "didn't finish in " + this.timeoutSeconds + " s");
        // clean-up straight away, without waiting
        for (Action action : this.cleanup) {
            try {
                action.start(c);
            } catch (RuntimeException ignored) {
                // best effort
            }
        }
    }
    //endregion
}
