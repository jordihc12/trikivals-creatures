package com.jordi.trikivalscreatures.test.session;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * The test presets: a name -> the steps to run (GameTests by name pattern + scenes).
 * GameTest ids are {@code trikivals-creatures-test:<class_in_snake_case>_<method>}, so a preset's tests are the
 * ones of its class. To add a preset: a {@code <Name>Tests} class listed under {@code fabric-gametest} in the test
 * fabric.mod.json, plus an entry here.
 */
public final class Presets {
    /** {@code steps} gets the creature names asked for (empty = all), for the presets that test them one by one. */
    public record Preset(String name, String description, Function<List<String>, List<Step>> steps) {}

    private static final String TEST_MOD = "trikivals-creatures-test:";

    public static final Map<String, Preset> ALL = new LinkedHashMap<>();

    static {
        add(new Preset("region", "Region Spawning (testing guide Group 10)", creatures -> {
            List<Step> steps = new ArrayList<>();
            steps.add(new GameTestStep("region", TEST_MOD + "region_tests_*", 180));
            steps.addAll(RegionScenes.forCreatures(creatures));
            return steps;
        }));
    }

    private Presets() {}

    private static void add(Preset preset) {
        ALL.put(preset.name(), preset);
    }

    /** The steps for these preset names ("all" = every preset), with unknown names reported. */
    public static List<Step> stepsFor(List<String> names, List<String> creatures, List<String> unknown) {
        List<String> expanded = new ArrayList<>();
        for (String name : names) {
            if (name.equals("all")) {
                for (String n : ALL.keySet()) if (!expanded.contains(n)) expanded.add(n);
            } else if (!expanded.contains(name)) {
                expanded.add(name);
            }
        }
        List<Step> steps = new ArrayList<>();
        for (String name : expanded) {
            Preset preset = ALL.get(name);
            if (preset == null) {
                unknown.add(name);
            } else {
                steps.addAll(preset.steps().apply(creatures));
            }
        }
        return steps;
    }
}
