package com.jordi.trikivalscreatures.test.session;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Results of a session: one row per check in {@code report.csv}, a readable {@code session-log.txt}
 * (run-tests.ps1 echoes its RESULT / FAIL lines) and {@code done.properties} at the end. Thread-safe
 * (GameTest results arrive on the server thread, scene checks on either).
 */
public final class SessionReport {
    public enum Result { PASS, FAIL, SKIP }

    public record Row(String preset, String kind, String check, String step, Result result, long millis, String message) {}

    private static final Pattern STEP_IN_ID = Pattern.compile("g(\\d+)_(\\d+)");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss");

    private final Path outDir;
    private final List<Row> rows = new ArrayList<>();

    public SessionReport(Path outDir, Map<String, String> tags) {
        this.outDir = outDir;
        try {
            Files.createDirectories(outDir);
        } catch (IOException e) {
            System.out.println("[tvc-test] can't create " + outDir + ": " + e);
        }
        StringBuilder header = new StringBuilder();
        tags.forEach((k, v) -> header.append("tag ").append(k).append('=').append(v).append('\n'));
        this.log("session start " + LocalDateTime.now() + "\n" + header.toString().trim());
    }

    public Path outDir() {
        return this.outDir;
    }

    /** "G10-8" from a test id or check name containing "g10_08", or "" when there's none. */
    public static String stepOf(String id) {
        Matcher m = STEP_IN_ID.matcher(id);
        return m.find() ? "G" + Integer.parseInt(m.group(1)) + "-" + Integer.parseInt(m.group(2)) : "";
    }

    public synchronized void add(String preset, String kind, String check, String step, Result result, long millis, String message) {
        String clean = message == null ? "" : message.replace('\n', ' ').replace('\r', ' ');
        this.rows.add(new Row(preset, kind, check, step, result, millis, clean));
        String tag = result == Result.PASS ? "RESULT pass" : result == Result.FAIL ? "FAIL" : "SKIP";
        this.log(String.format("%s %s %s (%d ms)%s", tag, step.isEmpty() ? "-" : step, check, millis,
                clean.isEmpty() ? "" : " - " + clean));
    }

    public synchronized void check(String preset, String check, String step, boolean ok, String message) {
        this.add(preset, "scene", check, step, ok ? Result.PASS : Result.FAIL, 0, message);
    }

    public synchronized int count(Result result) {
        return (int) this.rows.stream().filter(r -> r.result() == result).count();
    }

    public synchronized void log(String line) {
        String stamped = "[" + LocalTime.now().format(TIME) + "] " + line;
        System.out.println("[tvc-test] " + line);
        try {
            Files.writeString(this.outDir.resolve("session-log.txt"), stamped + "\n", StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException ignored) {
            // the console line is still there
        }
    }

    /** Writes report.csv and done.properties. {@code status}: ok (everything ran), aborted, failed. */
    public synchronized void finish(String status, String reason) {
        StringBuilder csv = new StringBuilder("preset,kind,check,guide_step,result,millis,message\n");
        for (Row r : this.rows) {
            csv.append(csvField(r.preset())).append(',').append(csvField(r.kind())).append(',')
                    .append(csvField(r.check())).append(',').append(csvField(r.step())).append(',')
                    .append(r.result().name().toLowerCase(java.util.Locale.ROOT)).append(',').append(r.millis()).append(',')
                    .append(csvField(r.message())).append('\n');
        }
        String done = "status=" + status + "\n"
                + "passed=" + this.count(Result.PASS) + "\n"
                + "failed=" + this.count(Result.FAIL) + "\n"
                + "skipped=" + this.count(Result.SKIP) + "\n"
                + (reason == null || reason.isEmpty() ? "" : "reason=" + reason.replace('\n', ' ') + "\n")
                + "time=" + LocalDateTime.now() + "\n";
        try {
            Files.writeString(this.outDir.resolve("report.csv"), csv.toString(), StandardCharsets.UTF_8);
            Files.writeString(this.outDir.resolve("done.properties"), done, StandardCharsets.UTF_8);
        } catch (IOException e) {
            System.out.println("[tvc-test] can't write the report: " + e);
        }
        this.log(String.format("session %s: %d passed, %d failed, %d skipped%s", status, this.count(Result.PASS),
                this.count(Result.FAIL), this.count(Result.SKIP), reason == null || reason.isEmpty() ? "" : " (" + reason + ")"));
    }

    private static String csvField(String s) {
        if (s == null) return "";
        if (s.contains(",") || s.contains("\"")) {
            return "\"" + s.replace("\"", "\"\"") + "\"";
        }
        return s;
    }
}
