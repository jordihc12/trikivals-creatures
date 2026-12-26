package com.jordi.trikivalscreatures.test.session;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

/**
 * Settings of one test session. In auto mode they come from {@code <game dir>/tvctest/control.properties}, written
 * by run-tests.ps1 and moved into the results folder once read (so a normal launch never starts a session).
 */
public final class SessionConfig {
    public boolean auto;
    public String world = "tvctest";
    public List<String> presets = new ArrayList<>(List.of("region"));
    /** Creatures whose spawning to test (id paths); empty = every creature with natural spawns. */
    public List<String> creatures = new ArrayList<>();
    public boolean quitWhenDone = true;
    public boolean screenshots = true;
    public Path outDir;
    public int windowWidth;
    public int windowHeight;
    /** Copied into report headers (session, jar names and hashes...). */
    public final Map<String, String> tags = new LinkedHashMap<>();

    public static Path controlFile(Path gameDir) {
        return gameDir.resolve("tvctest").resolve("control.properties");
    }

    public static SessionConfig load(Path file, Path gameDir) throws IOException {
        Properties p = new Properties();
        try (Reader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            p.load(r);
        }
        SessionConfig c = new SessionConfig();
        c.auto = Boolean.parseBoolean(p.getProperty("auto", "true"));
        c.world = p.getProperty("world", c.world);
        String presets = p.getProperty("presets", "").trim();
        if (!presets.isEmpty()) {
            c.presets = parseList(presets);
        }
        c.creatures = parseList(p.getProperty("creatures", ""));
        c.quitWhenDone = Boolean.parseBoolean(p.getProperty("quitWhenDone", "true"));
        c.screenshots = Boolean.parseBoolean(p.getProperty("screenshots", "true"));
        c.windowWidth = Integer.parseInt(p.getProperty("windowWidth", "0"));
        c.windowHeight = Integer.parseInt(p.getProperty("windowHeight", "0"));
        String out = p.getProperty("outDir", "").trim();
        c.outDir = out.isEmpty() ? defaultOutDir(gameDir) : Path.of(out);
        for (String k : p.stringPropertyNames()) {
            if (k.startsWith("tag.")) {
                c.tags.put(k.substring(4), p.getProperty(k));
            }
        }
        return c;
    }

    public static Path defaultOutDir(Path gameDir) {
        String stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"));
        return gameDir.resolve("tvctest").resolve("results").resolve("manual-" + stamp);
    }

    public static List<String> parseList(String s) {
        List<String> out = new ArrayList<>();
        for (String part : s.split("[,;\\s]+")) {
            if (!part.isBlank()) {
                out.add(part.trim().toLowerCase(java.util.Locale.ROOT));
            }
        }
        return out;
    }
}
