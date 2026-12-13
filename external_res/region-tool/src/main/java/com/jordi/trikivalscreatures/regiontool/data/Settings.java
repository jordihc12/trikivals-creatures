package com.jordi.trikivalscreatures.regiontool.data;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The tool's own settings, in its data folder (never in the world or Minecraft's folders):
 * Windows {@code %APPDATA%\TrikiVals Region Tool\settings.json}, macOS
 * {@code ~/Library/Application Support/TrikiVals Region Tool}, others {@code ~/.config/trikivals-region-tool}.
 */
public final class Settings {

    public String language;
    public final List<String> recentWorlds = new ArrayList<>();
    public boolean leftBarVisible = true;
    public boolean rightBarVisible = true;

    public static Path dataFolder() {
        String override = System.getProperty("tvc.regiontool.data");
        if (override != null) return Path.of(override);
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        String home = System.getProperty("user.home");
        if (os.contains("win")) {
            String appData = System.getenv("APPDATA");
            return Path.of(appData != null ? appData : home, "TrikiVals Region Tool");
        }
        if (os.contains("mac")) return Path.of(home, "Library", "Application Support", "TrikiVals Region Tool");
        return Path.of(home, ".config", "trikivals-region-tool");
    }

    private static Path file() {
        return dataFolder().resolve("settings.json");
    }

    public static Settings load() {
        Settings s = new Settings();
        try {
            Path f = file();
            if (Files.exists(f)) {
                Map<String, Object> m = Json.obj(Json.parse(Files.readString(f, StandardCharsets.UTF_8)));
                if (m != null) {
                    s.language = Json.str(m.get("language"));
                    List<Object> recent = Json.arr(m.get("recentWorlds"));
                    if (recent != null) for (Object o : recent) if (o instanceof String str) s.recentWorlds.add(str);
                    if (m.get("leftBarVisible") instanceof Boolean b) s.leftBarVisible = b;
                    if (m.get("rightBarVisible") instanceof Boolean b) s.rightBarVisible = b;
                }
            }
        } catch (IOException | RuntimeException e) {
            // broken settings: start with defaults
        }
        if (s.language == null) {
            s.language = Locale.getDefault().getLanguage().equals("en") ? "en" : "es";
        }
        return s;
    }

    public void save() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("language", language);
        m.put("recentWorlds", new ArrayList<Object>(recentWorlds));
        m.put("leftBarVisible", leftBarVisible);
        m.put("rightBarVisible", rightBarVisible);
        try {
            Files.createDirectories(dataFolder());
            Files.writeString(file(), Json.write(m), StandardCharsets.UTF_8);
        } catch (IOException e) {
            System.err.println("Couldn't save settings: " + e.getMessage());
        }
    }

    public void addRecent(Path world) {
        String w = world.toAbsolutePath().toString();
        recentWorlds.remove(w);
        recentWorlds.add(0, w);
        while (recentWorlds.size() > 8) recentWorlds.remove(recentWorlds.size() - 1);
    }
}
