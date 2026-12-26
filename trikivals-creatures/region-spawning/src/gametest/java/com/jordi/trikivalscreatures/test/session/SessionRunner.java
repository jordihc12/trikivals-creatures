package com.jordi.trikivalscreatures.test.session;

import net.minecraft.client.MinecraftClient;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Runs the steps of the chosen presets one after the other (client thread, one {@link #tick} per client tick),
 * with a timeout per step, then writes the report. In auto mode the game quits when done.
 */
public final class SessionRunner {
    private static volatile @Nullable SessionReport current;

    private final SessionContext context;
    private final List<Step> steps;
    private final boolean quitWhenDone;
    private int index = -1;
    private long stepStarted;
    private boolean finished;

    public SessionRunner(MinecraftClient client, SessionConfig config) {
        SessionReport report = new SessionReport(config.outDir, config.tags);
        this.context = new SessionContext(client, config, report);
        List<String> unknown = new ArrayList<>();
        this.steps = Presets.stepsFor(config.presets, config.creatures, unknown);
        for (String name : unknown) {
            report.add(name, "preset", name, "", SessionReport.Result.SKIP, 0, "unknown preset (known: " + Presets.ALL.keySet() + ", all)");
        }
        this.quitWhenDone = config.auto && config.quitWhenDone;
        current = report;
        report.log("presets " + config.presets + ", creatures " + (config.creatures.isEmpty() ? "all" : config.creatures) + ": " + this.steps.size() + " step(s)");
    }

    /** The report of the session in progress (for scene code running on the server thread). */
    public static SessionReport currentReport() {
        SessionReport report = current;
        if (report == null) {
            throw new IllegalStateException("no test session running");
        }
        return report;
    }

    public boolean isFinished() {
        return this.finished;
    }

    public String status() {
        if (this.finished) return "finished";
        if (this.index < 0) return "starting";
        return "step " + (this.index + 1) + "/" + this.steps.size() + ": " + this.steps.get(this.index).name();
    }

    public void tick() {
        if (this.finished) return;
        try {
            if (this.index < 0 || this.stepDone()) {
                this.index++;
                if (this.index >= this.steps.size()) {
                    this.finish("ok", "");
                    return;
                }
                Step step = this.steps.get(this.index);
                this.context.report.log("step " + (this.index + 1) + "/" + this.steps.size() + ": " + step.name());
                this.stepStarted = System.nanoTime();
                step.start(this.context);
            }
        } catch (RuntimeException e) {
            Step step = this.index >= 0 && this.index < this.steps.size() ? this.steps.get(this.index) : null;
            this.context.report.add("session", "error", step == null ? "-" : step.name(), "", SessionReport.Result.FAIL, 0,
                    e.getClass().getSimpleName() + ": " + e.getMessage());
            // move on to the next step
            this.stepStarted = 0;
        }
    }

    private boolean stepDone() {
        if (this.stepStarted == 0) return true; // the step crashed
        Step step = this.steps.get(this.index);
        double seconds = (System.nanoTime() - this.stepStarted) / 1_000_000_000.0;
        if (seconds > step.timeoutSeconds()) {
            step.onTimeout(this.context);
            return true;
        }
        return step.tick(this.context);
    }

    public void abort(String reason) {
        if (!this.finished) {
            this.finish("aborted", reason);
        }
    }

    private void finish(String status, String reason) {
        this.finished = true;
        this.context.report.finish(status, reason);
        current = null;
        if (this.quitWhenDone) {
            this.context.client.scheduleStop();
        }
    }
}
