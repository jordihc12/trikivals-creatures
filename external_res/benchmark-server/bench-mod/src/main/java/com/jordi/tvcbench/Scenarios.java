package com.jordi.tvcbench;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Scene and scenarios. The scene and spawn grids mirror the server benchmark
 * (benchmark-server/scripts/bench.py): flat world, ground (grass) at y -61, creatures at y -60.
 */
public final class Scenarios {
	private Scenarios() {}

	public static final String NS = "trikivals-creatures";

	/** A fixed viewpoint: feet position, yaw (0 = south, 180 = north), pitch (down is positive). */
	public record Camera(String name, double x, double y, double z, float yaw, float pitch) {}

	public static final Camera CAM_PALGASTER_PEN = new Camera("palgaster_pen", -21.5, -45, 14.5, 180f, 27f);
	public static final Camera CAM_PEJELAGARTO_PEN = new Camera("pejelagarto_pen", 21.5, -45, 14.5, 180f, 27f);
	public static final Camera CAM_AQUARIUM = new Camera("aquarium", 0.5, -34, -2.5, 0f, 48f);
	/** Straight down over the whole scene (x/z -41..41 all in view and within tracking range). */
	public static final Camera CAM_OVERVIEW = new Camera("overview", 0.5, 5, 0.5, 0f, 90f);

	/** Riding path: a circle on open ground south of the aquarium. */
	public static final double RIDE_CX = 0.5;
	public static final double RIDE_CZ = 75.5;
	public static final double RIDE_RADIUS = 22;

	public record Spawn(String entityId, int count, String grid, String nbt) {}

	/**
	 * preyId: entity type whose hurt count is logged every second (tough prey that never dies, so the
	 * hunt lasts the whole measurement); projectileId: projectiles counted every second (albino spit).
	 */
	public record Scenario(String name, Camera camera, List<Spawn> spawns, String rideEntity, String rideNbt,
			String preyId, String projectileId) {
		public boolean isRide() {
			return rideEntity != null;
		}

		public int expected() {
			int n = 0;
			for (Spawn s : spawns) {
				n += s.count();
			}
			return n;
		}

		/** Entity ids this scenario needs (to skip it when a build lacks one). */
		public boolean isHunt() {
			return preyId != null || projectileId != null;
		}

		public List<String> entityIds() {
			List<String> ids = new ArrayList<>();
			if (projectileId != null) {
				ids.add(projectileId);
			}
			for (Spawn s : spawns) {
				ids.add(s.entityId());
			}
			if (rideEntity != null) {
				ids.add(rideEntity);
			}
			return ids;
		}
	}

	private static final String SADDLED_TAME = "{Tame:1b,equipment:{saddle:{id:\"minecraft:saddle\",count:1}}}";
	private static final String HORSE_FIXED = "{Tame:1b,Variant:0,equipment:{saddle:{id:\"minecraft:saddle\",count:1}},"
			+ "attributes:[{id:\"minecraft:movement_speed\",base:0.225d},{id:\"minecraft:jump_strength\",base:0.7d}]}";

	public static final Map<String, Scenario> ALL = new LinkedHashMap<>();

	private static void add(String name, Camera cam, Spawn... spawns) {
		ALL.put(name, new Scenario(name, cam, List.of(spawns), null, null, null, null));
	}

	private static void addHunt(String name, Camera cam, String preyId, String projectileId, Spawn... spawns) {
		ALL.put(name, new Scenario(name, cam, List.of(spawns), null, null, preyId, projectileId));
	}

	private static void addRide(String name, String entity, String nbt) {
		ALL.put(name, new Scenario(name, null, List.of(), entity, nbt, null, null));
	}

	// Pejelagarto variants (NBT Variant): 0 plains (never attacks), 1 jungle (territorial), 4 albino (territorial + spits)
	private static final String JUNGLE = "{Variant:1}";
	/**
	 * Albinos get +1990 max health as a separate modifier (10 + 1990 = 2000): their spit hits other albinos
	 * and killed 15-25% of them per run. A plain base of 2000 is not enough: the post-trait VariantTrait resets
	 * the max_health base to the default on load, but leaves other modifiers alone.
	 */
	private static final String ALBINO = "{Variant:4,Health:2000f,attributes:[{id:\"minecraft:max_health\",base:10d,modifiers:[{id:\"tvc-bench:tough\",amount:1990d,operation:\"add_value\"}]}]}";
	/** Prey that survives the whole run (like the server benchmark's jungle_prey cows). */
	private static final String TOUGH = "{PersistenceRequired:1b,Health:2000f,attributes:[{id:\"minecraft:max_health\",base:2000d}]}";
	/** Vanilla water mobs despawn far from players; keep them for the whole run. */
	private static final String KEEP = "{PersistenceRequired:1b}";

	static {
		add("empty", CAM_OVERVIEW);
		// Pejelagartos: idle (plains: never attack), hunting tough cows (jungle: bite; albino: bite + spit)
		add("pejelagarto300", CAM_PEJELAGARTO_PEN, new Spawn(NS + ":pejelagarto", 300, "pejelagarto", ""));
		add("jungle300", CAM_PEJELAGARTO_PEN, new Spawn(NS + ":pejelagarto", 300, "pejelagarto", JUNGLE));
		addHunt("jungle_prey", CAM_PEJELAGARTO_PEN, "minecraft:cow", null,
				new Spawn(NS + ":pejelagarto", 100, "pejelagarto_hunt", JUNGLE),
				new Spawn("minecraft:cow", 30, "cows", TOUGH));
		addHunt("albino_prey", CAM_PEJELAGARTO_PEN, "minecraft:cow", NS + ":pejelagarto_spit",
				new Spawn(NS + ":pejelagarto", 100, "pejelagarto_hunt", ALBINO),
				new Spawn("minecraft:cow", 30, "cows", TOUGH));
		// vanilla reference: axolotls idle on the same land grid, and hunting tough cod in the same pen's pond
		add("axolotl300", CAM_PEJELAGARTO_PEN, new Spawn("minecraft:axolotl", 300, "pejelagarto", KEEP));
		addHunt("axolotl_prey", CAM_PEJELAGARTO_PEN, "minecraft:cod", null,
				new Spawn("minecraft:axolotl", 100, "pond", KEEP),
				new Spawn("minecraft:cod", 30, "pond_prey", TOUGH));
		// DracoPez and its vanilla reference in the aquarium
		add("dracopez300", CAM_AQUARIUM, new Spawn(NS + ":dracopez", 300, "dracopez", ""));
		add("cod300", CAM_AQUARIUM, new Spawn("minecraft:cod", 300, "dracopez", KEEP));
		add("mixed", CAM_OVERVIEW,
				new Spawn(NS + ":pejelagarto", 150, "pejelagarto", ""),
				new Spawn(NS + ":dracopez", 150, "dracopez", ""));
		// Palgaster scenarios: no longer in the default lists (test creature, model to be redone); kept for manual use
		add("palgaster300", CAM_PALGASTER_PEN, new Spawn(NS + ":palgaster", 300, "palgaster", ""));
		add("horse300", CAM_PALGASTER_PEN, new Spawn("minecraft:horse", 300, "palgaster", ""));
		addRide("ride_palgaster", NS + ":palgaster", SADDLED_TAME);
		addRide("ride_horse", "minecraft:horse", HORSE_FIXED);
	}

	public static final List<String> QUICK = List.of("empty", "pejelagarto300", "jungle_prey", "albino_prey",
			"axolotl_prey", "dracopez300", "mixed");
	public static final List<String> FULL = List.of("empty", "pejelagarto300", "jungle300", "jungle_prey", "albino_prey",
			"axolotl300", "axolotl_prey", "dracopez300", "cod300", "mixed");

	/** Scene blocks. Re-run at the start of every scenario (cheap; also restores the water). */
	public static List<String> sceneCommands() {
		List<String> c = new ArrayList<>();
		c.add("gamerule spawn_mobs false");
		c.add("gamerule advance_time false");
		c.add("gamerule advance_weather false");
		c.add("time set noon");
		c.add("weather clear");
		c.add("difficulty easy");
		c.add("forceload add -48 -48 47 47");
		// Palgaster pen: x -40..-2, z -40..-2, barrier walls 4 high ("hollow" also fills the floor layer)
		c.add("fill -41 -60 -41 -1 -57 -1 minecraft:barrier hollow");
		c.add("fill -40 -60 -40 -2 -57 -2 minecraft:air");
		// Pejelagarto pen: x 2..40, z -40..-2, pond in the south half (z -20..-2), 3 deep
		c.add("fill 1 -60 -41 41 -57 -1 minecraft:barrier hollow");
		c.add("fill 2 -60 -40 40 -57 -2 minecraft:air");
		c.add("fill 2 -63 -20 40 -61 -2 minecraft:water");
		// DracoPez aquarium: x -40..40, z 2..40, water y -63..-55 inside glass.
		// Two halves: one hollow box of 83x11x41 would exceed the 32768 block limit of /fill.
		c.add("fill -41 -64 1 0 -54 41 minecraft:glass hollow");
		c.add("fill 0 -64 1 41 -54 41 minecraft:glass hollow");
		c.add("fill -40 -63 2 40 -55 40 minecraft:water");
		// riding area: make sure it is plain grass with nothing on it
		c.add("fill -30 -60 45 30 -58 105 minecraft:air");
		return c;
	}

	public static List<int[]> grid(String grid, int count) {
		return switch (grid) {
			case "palgaster" -> grid(-39, -3, -39, -3, 2, count);
			case "pejelagarto" -> grid(3, 39, -39, -22, 1, count);
			case "dracopez" -> grid(-39, 39, 3, 39, 2, count);
			// hunting scenes (server benchmark bench2.py: hunters every 2 blocks on the land half, 30 cows every 3)
			case "pejelagarto_hunt" -> grid(3, 39, -39, -22, 2, count);
			case "cows" -> grid(4, 38, -38, -23, 3, count);
			// the Pejelagarto pen's pond (x 2..40, z -20..-2, water y -63..-61)
			case "pond" -> grid(3, 39, -19, -3, 2, count);
			case "pond_prey" -> grid(4, 38, -18, -4, 4, count);
			default -> throw new IllegalArgumentException(grid);
		};
	}

	private static List<int[]> grid(int x0, int x1, int z0, int z1, int step, int count) {
		List<int[]> pts = new ArrayList<>();
		for (int x = x0; x <= x1 && pts.size() < count; x += step) {
			for (int z = z0; z <= z1 && pts.size() < count; z += step) {
				pts.add(new int[] {x, z});
			}
		}
		if (pts.size() < count) {
			throw new IllegalStateException("grid too small for " + count);
		}
		return pts;
	}

	public static List<String> spawnCommands(Spawn s) {
		List<String> c = new ArrayList<>();
		int y = switch (s.grid()) {
			case "dracopez" -> -59;
			case "pond", "pond_prey" -> -62;
			default -> -60;
		};
		for (int[] p : grid(s.grid(), s.count())) {
			c.add("summon " + s.entityId() + " " + p[0] + " " + y + " " + p[1] + (s.nbt().isEmpty() ? "" : " " + s.nbt()));
		}
		return c;
	}
}
