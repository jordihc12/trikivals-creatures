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
    /** Grid toggles (View menu): on = drawn when zoomed in enough, off = never. */
    public boolean chunkGrid = true;
    public boolean regionGrid = true;
    /** View > Tooltip: the chunk's regions near the cursor after a short pause (step 4). */
    public boolean mapTooltip = true;
    /** View > Labels: region names on the map (step 4 part 2). */
    public boolean mapLabels = true;
    /** Region names show from this zoom (%) up, the same for every name (Jordi 2026-12-14; Settings > General). */
    public int labelsFromZoom = 100;
    public static final int[] LABEL_ZOOMS = {25, 50, 100, 200, 400};
    /** Settings > Theme: "dark", "light", "high-contrast" or "custom". */
    public String theme = "dark";
    /** The custom theme: role name -> RGB. Empty = a copy of Dark. */
    public final Map<String, Integer> customColours = new LinkedHashMap<>();
    /** Settings > General: region fill opacity on the map (20-80 %) and text size (90-130 %). */
    public int regionOpacity = 42;
    public int textSize = 100;
    /** Settings > Shortcuts: only the changed ones, action name -> key ("ctrl pressed G", "" = none). */
    public final Map<String, String> shortcuts = new LinkedHashMap<>();
    /** How many worlds File > Open Recent keeps. */
    public static final int MAX_RECENT = 5;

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
                    if (m.get("chunkGrid") instanceof Boolean b) s.chunkGrid = b;
                    if (m.get("regionGrid") instanceof Boolean b) s.regionGrid = b;
                    if (m.get("mapTooltip") instanceof Boolean b) s.mapTooltip = b;
                    if (m.get("mapLabels") instanceof Boolean b) s.mapLabels = b;
                    if (m.get("labelsFromZoom") instanceof Number n && java.util.Arrays.stream(LABEL_ZOOMS).anyMatch(z -> z == n.intValue())) {
                        s.labelsFromZoom = n.intValue();
                    }
                    if (Json.str(m.get("theme")) != null) s.theme = Json.str(m.get("theme"));
                    Map<String, Object> cc = Json.obj(m.get("customColours"));
                    if (cc != null) for (Map.Entry<String, Object> e : cc.entrySet()) {
                        Integer rgb = parseColour(Json.str(e.getValue()));
                        if (rgb != null) s.customColours.put(e.getKey(), rgb);
                    }
                    if (m.get("regionOpacity") instanceof Number n) s.regionOpacity = Math.max(20, Math.min(80, n.intValue()));
                    if (m.get("textSize") instanceof Number n) s.textSize = Math.max(90, Math.min(130, n.intValue()));
                    Map<String, Object> sc = Json.obj(m.get("shortcuts"));
                    if (sc != null) for (Map.Entry<String, Object> e : sc.entrySet()) {
                        if (Json.str(e.getValue()) != null) s.shortcuts.put(e.getKey(), Json.str(e.getValue()));
                    }
                    while (s.recentWorlds.size() > MAX_RECENT) s.recentWorlds.remove(s.recentWorlds.size() - 1);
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
        m.put("chunkGrid", chunkGrid);
        m.put("regionGrid", regionGrid);
        m.put("mapTooltip", mapTooltip);
        m.put("mapLabels", mapLabels);
        m.put("labelsFromZoom", labelsFromZoom);
        m.put("theme", theme);
        Map<String, Object> cc = new LinkedHashMap<>();
        for (Map.Entry<String, Integer> e : customColours.entrySet()) cc.put(e.getKey(), colourText(e.getValue()));
        m.put("customColours", cc);
        m.put("regionOpacity", regionOpacity);
        m.put("textSize", textSize);
        m.put("shortcuts", new LinkedHashMap<String, Object>(shortcuts));
        try {
            Files.createDirectories(dataFolder());
            Files.writeString(file(), Json.write(m), StandardCharsets.UTF_8);
        } catch (IOException e) {
            System.err.println("Couldn't save settings: " + e.getMessage());
        }
    }

    /** "#1E2227" -> 0x1E2227, or null. */
    public static Integer parseColour(String s) {
        if (s == null || !s.matches("#?[0-9a-fA-F]{6}")) return null;
        return Integer.parseInt(s.startsWith("#") ? s.substring(1) : s, 16);
    }

    public static String colourText(int rgb) {
        return String.format(Locale.ROOT, "#%06X", rgb & 0xFFFFFF);
    }

    public void addRecent(Path world) {
        String w = world.toAbsolutePath().toString();
        recentWorlds.remove(w);
        recentWorlds.add(0, w);
        while (recentWorlds.size() > MAX_RECENT) recentWorlds.remove(recentWorlds.size() - 1);
    }
}
