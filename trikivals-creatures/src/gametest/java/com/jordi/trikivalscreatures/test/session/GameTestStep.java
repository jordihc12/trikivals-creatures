package com.jordi.trikivalscreatures.test.session;

import net.minecraft.registry.Registries;
import net.minecraft.test.FailureLoggingTestCompletionListener;
import net.minecraft.test.GameTestState;
import net.minecraft.test.TestCompletionListener;
import net.minecraft.test.TestException;
import net.minecraft.test.TestFailureLogger;
import net.minecraft.test.TestServer;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Vec3d;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;

/**
 * Runs the GameTests matching a selector with vanilla's {@code /test run <selector>} and collects each result
 * (pass, or fail with its message) into the report. Tests are placed 64 blocks north of the origin, away from the
 * scene areas; their structures are removed afterwards ({@code /test clearall}).
 */
public final class GameTestStep implements Step {
    private static final Vec3d TEST_AREA = new Vec3d(0.5, -60, -64.5);

    private final String preset;
    private final String selector;
    private final int timeoutSeconds;
    private final Set<Identifier> pending = new LinkedHashSet<>();
    private CompletableFuture<Void> starting;
    private boolean finished;

    public GameTestStep(String preset, String selector, int timeoutSeconds) {
        this.preset = preset;
        this.selector = selector;
        this.timeoutSeconds = timeoutSeconds;
    }

    @Override
    public String name() {
        return this.preset + "/gametests " + this.selector;
    }

    @Override
    public int timeoutSeconds() {
        return this.timeoutSeconds;
    }

    @Override
    public void start(SessionContext c) {
        this.finished = false;
        this.starting = c.onServer(server -> {
            Set<Identifier> ids = TestServer.selectInstances(server.getRegistryManager(), this.selector)
                    .map(entry -> entry.registryKey().getValue())
                    .collect(Collectors.toCollection(LinkedHashSet::new));
            synchronized (this.pending) {
                this.pending.clear();
                this.pending.addAll(ids);
            }
            // A test method registered without its test_instance file would silently never run: report it
            String prefix = this.selector.endsWith("*") ? this.selector.substring(0, this.selector.length() - 1) : this.selector;
            for (Identifier function : Registries.TEST_FUNCTION.getIds()) {
                if (function.toString().startsWith(prefix) && !ids.contains(function)) {
                    c.report.add(this.preset, "gametest", function.getPath(), SessionReport.stepOf(function.getPath()),
                            SessionReport.Result.FAIL, 0, "test function without a test_instance file (data/"
                                    + function.getNamespace() + "/test_instance/" + function.getPath() + ".json)");
                }
            }
            if (ids.isEmpty()) {
                c.report.add(this.preset, "gametest", this.selector, "", SessionReport.Result.SKIP, 0,
                        "no GameTest matches (is tvc-tests.jar in mods? its test_instance files loaded?)");
                return;
            }
            c.report.log("running " + ids.size() + " GameTests: " + this.selector);
            TestFailureLogger.setCompletionListener(new Collector(c));
            server.getCommandManager().parseAndExecute(SessionContext.source(server, TEST_AREA), "test run " + this.selector);
        });
    }

    @Override
    public boolean tick(SessionContext c) {
        if (!this.starting.isDone()) {
            return false;
        }
        this.starting.join(); // rethrows a failure while starting
        synchronized (this.pending) {
            if (!this.pending.isEmpty()) {
                return false;
            }
        }
        if (!this.finished) {
            this.finished = true;
            this.end(c);
        }
        return true;
    }

    @Override
    public void onTimeout(SessionContext c) {
        synchronized (this.pending) {
            for (Identifier id : this.pending) {
                c.report.add(this.preset, "gametest", id.getPath(), SessionReport.stepOf(id.getPath()),
                        SessionReport.Result.FAIL, this.timeoutSeconds * 1000L, "no result within " + this.timeoutSeconds + " s");
            }
            this.pending.clear();
        }
        c.onServer(server -> SessionContext.commands(server, "test stop"));
        this.end(c);
    }

    private void end(SessionContext c) {
        c.onServer(server -> {
            TestFailureLogger.setCompletionListener(new FailureLoggingTestCompletionListener());
            server.getCommandManager().parseAndExecute(SessionContext.source(server, TEST_AREA), "test clearall");
        });
    }

    /** Receives every finished test (server thread) and records ours. */
    private final class Collector implements TestCompletionListener {
        private final SessionContext c;
        private final TestCompletionListener vanilla = new FailureLoggingTestCompletionListener();

        Collector(SessionContext c) {
            this.c = c;
        }

        @Override
        public void onTestFailed(GameTestState test) {
            this.vanilla.onTestFailed(test);
            TestException error = test.getThrowable();
            String message = error == null ? "failed" : error.getText().getString();
            this.record(test, SessionReport.Result.FAIL, message);
        }

        @Override
        public void onTestPassed(GameTestState test) {
            this.vanilla.onTestPassed(test);
            this.record(test, SessionReport.Result.PASS, "");
        }

        private void record(GameTestState test, SessionReport.Result result, String message) {
            Identifier id = test.getId();
            synchronized (GameTestStep.this.pending) {
                if (!GameTestStep.this.pending.remove(id)) {
                    return; // not one of ours, or already counted
                }
            }
            String step = SessionReport.stepOf(id.getPath());
            // Our failure messages start with the step ("G10-8: ..."); keep only the rest
            String clean = !step.isEmpty() && message.startsWith(step + ": ") ? message.substring(step.length() + 2) : message;
            this.c.report.add(GameTestStep.this.preset, "gametest", id.getPath(), step, result,
                    test.getElapsedMilliseconds(), clean);
        }
    }
}
