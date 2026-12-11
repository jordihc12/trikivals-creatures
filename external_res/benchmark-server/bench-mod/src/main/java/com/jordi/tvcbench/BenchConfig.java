package com.jordi.tvcbench;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

/**
 * Settings of one bench session. In auto mode they come from
 * <game dir>/tvcbench/control.properties (written by run-client-bench.ps1 and deleted by the mod
 * once read, so a normal launch of the instance never starts a benchmark by accident).
 */
public final class BenchConfig {
	public boolean auto;
	public String world = "tvcbench";
	public List<String> scenarios = new ArrayList<>(Scenarios.QUICK);
	public int warmupSeconds = 20;
	public int measureSeconds = 60;
	public int rideWarmupSeconds = 10;
	public boolean jfr;
	public boolean quitWhenDone;
	public Path outDir;
	/** Window: 0 = leave as is. */
	public int windowWidth;
	public int windowHeight;
	public boolean fullscreen;
	public int renderDistance = 8;
	public int simulationDistance = 6;
	/** Entity Distance video option (0.5..5.0). 5.0 so small creatures far from the camera are still drawn. */
	public double entityDistanceScaling = 5.0;
	/** Resource packs (file names in resourcepacks/) enabled for the session; empty = none. */
	public List<String> resourcePacks = new ArrayList<>();
	/** Free-form tags copied into every header (build, rep, jar, sha256, session...). */
	public final Map<String, String> tags = new LinkedHashMap<>();

	public static Path controlFile(Path gameDir) {
		return gameDir.resolve("tvcbench").resolve("control.properties");
	}

	public static BenchConfig load(Path file, Path gameDir) throws IOException {
		Properties p = new Properties();
		try (Reader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
			p.load(r);
		}
		BenchConfig c = new BenchConfig();
		c.auto = Boolean.parseBoolean(p.getProperty("auto", "true"));
		c.world = p.getProperty("world", c.world);
		String sc = p.getProperty("scenarios", "").trim();
		if (!sc.isEmpty()) {
			c.scenarios = parseList(sc);
		}
		c.warmupSeconds = Integer.parseInt(p.getProperty("warmupSeconds", "" + c.warmupSeconds));
		c.measureSeconds = Integer.parseInt(p.getProperty("measureSeconds", "" + c.measureSeconds));
		c.rideWarmupSeconds = Integer.parseInt(p.getProperty("rideWarmupSeconds", "" + c.rideWarmupSeconds));
		c.jfr = Boolean.parseBoolean(p.getProperty("jfr", "false"));
		c.quitWhenDone = Boolean.parseBoolean(p.getProperty("quitWhenDone", "true"));
		c.windowWidth = Integer.parseInt(p.getProperty("windowWidth", "0"));
		c.windowHeight = Integer.parseInt(p.getProperty("windowHeight", "0"));
		c.fullscreen = Boolean.parseBoolean(p.getProperty("fullscreen", "false"));
		c.renderDistance = Integer.parseInt(p.getProperty("renderDistance", "" + c.renderDistance));
		c.simulationDistance = Integer.parseInt(p.getProperty("simulationDistance", "" + c.simulationDistance));
		c.entityDistanceScaling = Double.parseDouble(p.getProperty("entityDistanceScaling", "" + c.entityDistanceScaling));
		c.resourcePacks = parseList(p.getProperty("resourcePacks", "").replace(",", " "));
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
		String stamp = java.time.LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"));
		return gameDir.resolve("tvcbench").resolve("results").resolve("manual-" + stamp);
	}

	public static List<String> parseList(String s) {
		List<String> out = new ArrayList<>();
		for (String part : s.split("[,;\\s]+")) {
			if (!part.isBlank()) {
				out.add(part.trim());
			}
		}
		return out;
	}
}
