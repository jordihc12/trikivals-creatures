package com.jordi.tvcbench;

import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.passive.AbstractHorseEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.integrated.IntegratedServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;

/**
 * Runs a list of scenarios as a sequence of small steps driven by the client tick
 * (END_CLIENT_TICK). Never blocks the render thread: server work is posted to the integrated
 * server and the next step waits for it.
 */
public final class BenchRunner {
	private static final double SECOND = 1_000_000_000.0;

	private final MinecraftClient client;
	private final BenchConfig config;
	private final boolean measure;
	private final Deque<Step> steps = new ArrayDeque<>();
	private Step current;
	private boolean finished;
	private boolean aborted;
	private final List<String> completed = new ArrayList<>();
	private final List<String> failed = new ArrayList<>();
	private PrintWriter log;

	// state of the scenario being run
	private Scenarios.Scenario scenario;
	private Scenarios.Camera lockCamera;
	private boolean steering;
	private final List<Sample> samples = new ArrayList<>();
	private Map<String, String> header;
	private Object jfrRecording;
	private int warmupFramesSeen;

	private record Sample(long nanos, int targetEntities, int clientEntities, int renderedEntities, long heapUsedMb,
			boolean paused, boolean riding, double mountX, double mountZ, int serverTickIndex, int preyHurt, int projectiles) {}

	// hunting scenes: counted on the server thread once per second, read by the next sample (-1 = not counted)
	private volatile int preyHurt = -1;
	private volatile int projectiles = -1;

	public BenchRunner(MinecraftClient client, BenchConfig config, boolean measure) {
		this.client = client;
		this.config = config;
		this.measure = measure;
	}

	// ------------------------------------------------------------------ lifecycle

	public void start(List<String> scenarioNames) {
		try {
			Files.createDirectories(config.outDir);
			log = new PrintWriter(Files.newBufferedWriter(config.outDir.resolve("bench-log.txt"), StandardCharsets.UTF_8,
					StandardOpenOption.CREATE, StandardOpenOption.APPEND), true);
		} catch (IOException e) {
			throw new RuntimeException("cannot create " + config.outDir, e);
		}
		log("session start: scenarios=" + scenarioNames + " measure=" + measure + " out=" + config.outDir + " tags=" + config.tags);
		steps.add(run("apply bench options", () -> BenchOptions.apply(client, config, this::log)));
		steps.add(resourcePackStep());
		steps.add(waitSeconds(3));
		for (String name : scenarioNames) {
			Scenarios.Scenario sc = Scenarios.ALL.get(name);
			if (sc == null) {
				log("unknown scenario '" + name + "', skipped. Known: " + Scenarios.ALL.keySet());
				failed.add(name);
				continue;
			}
			addScenario(sc);
		}
		steps.add(run("session end", this::finish));
	}

	public void abort(String why) {
		if (finished) {
			return;
		}
		log("ABORT: " + why);
		aborted = true;
		steps.clear();
		current = null;
		FrameRecorder.disarm();
		stopJfr(null);
		releaseControls();
		finish();
	}

	public boolean isFinished() {
		return finished;
	}

	public String status() {
		return finished ? "finished" : "running " + (scenario == null ? "-" : scenario.name()) + " / "
				+ (current == null ? "-" : current.label) + ", " + steps.size() + " steps left";
	}

	private void finish() {
		if (finished) {
			return;
		}
		finished = true;
		lockCamera = null;
		releaseControls();
		log("session end: completed=" + completed + " failed=" + failed + (aborted ? " (aborted)" : ""));
		try {
			String done = "status=" + (aborted ? "aborted" : failed.isEmpty() ? "ok" : "partial") + "\n"
					+ "completed=" + String.join(",", completed) + "\n"
					+ "failed=" + String.join(",", failed) + "\n"
					+ "time=" + LocalDateTime.now() + "\n";
			Files.writeString(config.outDir.resolve("done.properties"), done, StandardCharsets.UTF_8);
		} catch (IOException e) {
			log("cannot write done.properties: " + e);
		}
		if (log != null) {
			log.flush();
		}
		if (config.quitWhenDone) {
			log("quitting the game");
			client.scheduleStop();
		}
	}

	/** Called every client tick (END_CLIENT_TICK). */
	public void tick() {
		if (finished) {
			return;
		}
		holdCamera();
		steer();
		try {
			while (true) {
				if (current == null) {
					current = steps.poll();
					if (current == null) {
						return;
					}
					current.startedAt = System.nanoTime();
					current.start();
				}
				if (current.tick()) {
					current = null;
					continue; // instant steps chain within one tick
				}
				if (finished || current == null) {
					return; // aborted inside the step
				}
				if (current.timeoutSeconds > 0 && System.nanoTime() - current.startedAt > current.timeoutSeconds * SECOND) {
					log("TIMEOUT after " + current.timeoutSeconds + " s: " + current.label
							+ (current.failScenarioOnTimeout ? " -> scenario skipped" : " -> continuing"));
					if (current.failScenarioOnTimeout) {
						skipRestOfScenario();
					}
					current = null;
					continue;
				}
				return;
			}
		} catch (Throwable t) {
			StringWriter sw = new StringWriter();
			t.printStackTrace(new PrintWriter(sw));
			log("ERROR in step '" + (current == null ? "?" : current.label) + "': " + sw);
			FrameRecorder.disarm();
			stopJfr(null);
			releaseControls();
			current = null;
			skipRestOfScenario();
		}
	}

	private void skipRestOfScenario() {
		if (scenario != null && !failed.contains(scenario.name())) {
			failed.add(scenario.name());
		}
		// drop steps up to and including this scenario's end marker
		while (!steps.isEmpty() && !(steps.peek().label.startsWith("end "))) {
			steps.poll();
		}
		if (!steps.isEmpty()) {
			steps.poll();
		}
		lockCamera = null;
		releaseControls();
	}

	// ------------------------------------------------------------------ scenario plan

	private void addScenario(Scenarios.Scenario sc) {
		steps.add(run("begin " + sc.name(), () -> {
			scenario = sc;
			preyHurt = -1;
			projectiles = -1;
			lockCamera = null;
			steering = false;
			samples.clear();
			List<String> missing = new ArrayList<>();
			for (String id : sc.entityIds()) {
				if (!Registries.ENTITY_TYPE.containsId(Identifier.of(id))) {
					missing.add(id);
				}
			}
			if (!missing.isEmpty()) {
				throw new IllegalStateException("entity types not registered in this build: " + missing);
			}
			log("scenario " + sc.name() + ": expected entities=" + sc.expected() + (sc.isRide() ? " ride=" + sc.rideEntity() : ""));
		}));
		steps.add(onServer("clear entities", this::discardAllButPlayers));
		steps.add(commands("scene", Scenarios::sceneCommands));
		steps.add(waitSeconds(2));
		if (sc.isRide()) {
			addRideSteps(sc);
		} else {
			addStaticSteps(sc);
		}
		steps.add(run("end " + sc.name(), () -> {
			lockCamera = null;
			releaseControls();
			if (measure && !completed.contains(sc.name())) {
				completed.add(sc.name());
			}
		}));
		if (measure) {
			steps.add(onServer("clear after", this::discardAllButPlayers));
			steps.add(waitSeconds(3));
		}
	}

	private void addStaticSteps(Scenarios.Scenario sc) {
		Scenarios.Camera cam = sc.camera();
		steps.add(commands("spectator + camera", () -> List.of(
				"gamemode spectator @a",
				String.format(java.util.Locale.ROOT, "tp @a %.2f %.2f %.2f %.1f %.1f", cam.x(), cam.y(), cam.z(), cam.yaw(), cam.pitch()))));
		steps.add(waitSeconds(1));
		steps.add(run("lock camera", () -> lockCamera = cam));
		for (Scenarios.Spawn s : sc.spawns()) {
			steps.add(commands("spawn " + s.count() + " " + s.entityId(), () -> Scenarios.spawnCommands(s)));
		}
		Step waitEntities = waitUntil("client sees " + sc.expected() + " entities",
				() -> countTargetEntities() >= Math.floor(sc.expected() * 0.98), 60);
		steps.add(waitEntities);
		steps.add(run("entities seen", () -> log("client entities of the scenario: " + countTargetEntities() + " / " + sc.expected())));
		steps.add(waitUntil("terrain built", () -> client.worldRenderer.isTerrainRenderComplete(), 60));
		steps.add(run("reset rendered count", FrameRecorder::takeRenderedAverage));
		steps.add(waitSeconds(2));
		steps.add(run("rendered check", () -> {
			int rendered = FrameRecorder.takeRenderedAverage();
			String msg = "entities drawn per frame: " + rendered + " (expected about " + sc.expected() + ")";
			if (sc.expected() > 0 && rendered >= 0 && rendered < sc.expected() * 0.9) {
				msg = "WARNING " + msg + ": many creatures are not drawn (out of view or too far for their size)";
			}
			log(msg);
		}));
		if (measure) {
			steps.add(warmup(config.warmupSeconds));
			steps.add(measureStep());
		}
	}

	private void addRideSteps(Scenarios.Scenario sc) {
		double sx = Scenarios.RIDE_CX + Scenarios.RIDE_RADIUS;
		double sz = Scenarios.RIDE_CZ;
		steps.add(commands("creative + start point", () -> List.of(
				"gamemode creative @a",
				String.format(java.util.Locale.ROOT, "tp @a %.2f -60 %.2f 180 15", sx, sz))));
		steps.add(waitSeconds(1));
		steps.add(commands("summon mount", () -> List.of(
				String.format(java.util.Locale.ROOT, "summon %s %.2f -60 %.2f %s", sc.rideEntity(), sx, sz, sc.rideNbt()))));
		steps.add(onServer("saddle + tame mount", server -> prepareMount(server, sc.rideEntity())));
		steps.add(waitSeconds(1));
		steps.add(commands("mount", () -> List.of("ride @a[limit=1] mount @e[type=" + sc.rideEntity() + ",limit=1]")));
		steps.add(waitUntil("riding", () -> client.player != null && client.player.hasVehicle(), 15, true));
		steps.add(run("start steering", () -> steering = true));
		steps.add(waitUntil("terrain built", () -> client.worldRenderer.isTerrainRenderComplete(), 60));
		if (measure) {
			steps.add(warmup(config.rideWarmupSeconds));
			steps.add(measureStep());
		} else {
			steps.add(waitSeconds(15));
		}
		steps.add(run("stop steering", () -> {
			steering = false;
			releaseControls();
		}));
		steps.add(commands("dismount", () -> List.of("ride @a dismount")));
	}

	// ------------------------------------------------------------------ steps

	private abstract static class Step {
		final String label;
		long startedAt;
		double timeoutSeconds;
		boolean failScenarioOnTimeout;

		Step(String label) {
			this.label = label;
		}

		void start() {}

		abstract boolean tick();
	}

	private Step run(String label, Runnable r) {
		return new Step(label) {
			@Override
			boolean tick() {
				r.run();
				return true;
			}
		};
	}

	private Step waitSeconds(double s) {
		return new Step("wait " + s + " s") {
			@Override
			boolean tick() {
				return System.nanoTime() - startedAt >= s * SECOND;
			}
		};
	}

	private Step waitUntil(String label, BooleanSupplier cond, double timeout) {
		return waitUntil(label, cond, timeout, false);
	}

	private Step waitUntil(String label, BooleanSupplier cond, double timeout, boolean failOnTimeout) {
		Step s = new Step(label) {
			@Override
			boolean tick() {
				return cond.getAsBoolean();
			}
		};
		s.timeoutSeconds = timeout;
		s.failScenarioOnTimeout = failOnTimeout;
		return s;
	}

	private Step onServer(String label, Consumer<IntegratedServer> work) {
		Step s = new Step(label) {
			final AtomicBoolean done = new AtomicBoolean();

			@Override
			void start() {
				done.set(false);
				IntegratedServer server = client.getServer();
				if (server == null) {
					throw new IllegalStateException("no integrated server (singleplayer world needed)");
				}
				server.execute(() -> {
					try {
						work.accept(server);
					} catch (Throwable t) {
						log("server step '" + label + "' failed: " + t);
					} finally {
						done.set(true);
					}
				});
			}

			@Override
			boolean tick() {
				return done.get();
			}
		};
		s.timeoutSeconds = 120;
		s.failScenarioOnTimeout = true;
		return s;
	}

	private Step commands(String label, Supplier<List<String>> cmds) {
		return onServer(label, server -> {
			ServerCommandSource src = server.getCommandSource().withSilent();
			for (String c : cmds.get()) {
				server.getCommandManager().parseAndExecute(src, c);
			}
		});
	}

	/** Loads exactly config.resourcePacks (none = unload any pack) and waits for the reload to finish. */
	private Step resourcePackStep() {
		Step s = new Step("resource packs") {
			java.util.concurrent.CompletableFuture<Void> reload;
			String error;

			@Override
			void start() {
				try {
					reload = BenchPacks.apply(client, config.resourcePacks, BenchRunner.this::log);
				} catch (IllegalStateException e) {
					error = e.getMessage();
				}
			}

			@Override
			boolean tick() {
				if (error != null) {
					abort(error); // no point measuring with the wrong textures
					return false;
				}
				if (reload != null && !reload.isDone()) {
					return false;
				}
				if (client.getOverlay() != null) {
					return false; // reload screen still fading out
				}
				if (reload != null) {
					log("resources reloaded; active packs: " + BenchPacks.enabledFilePacks(client));
				}
				return true;
			}
		};
		s.timeoutSeconds = 180;
		return s;
	}

	private Step warmup(int seconds) {
		return new Step("warm-up " + seconds + " s") {
			@Override
			void start() {
				log("warm-up " + seconds + " s");
			}

			@Override
			boolean tick() {
				return System.nanoTime() - startedAt >= seconds * SECOND;
			}
		};
	}

	private Step measureStep() {
		return new Step("measure " + config.measureSeconds + " s") {
			long nextSample;

			@Override
			void start() {
				header = BenchInfo.header(client, config, scenario, lockCamera);
				samples.clear();
				startJfr();
				FrameRecorder.arm();
				FrameRecorder.takeRenderedAverage();
				nextSample = FrameRecorder.armedAt();
				sample();
				nextSample += (long) SECOND;
				log("measuring " + config.measureSeconds + " s");
			}

			@Override
			boolean tick() {
				long now = System.nanoTime();
				if (now >= nextSample) {
					sample();
					nextSample += (long) SECOND;
				}
				if (now - FrameRecorder.armedAt() >= config.measureSeconds * SECOND) {
					FrameRecorder.disarm();
					stopJfr(config.outDir.resolve(fileBase() + ".jfr"));
					BenchReport.write(config, scenario, header, samplesView(), FrameRecorder.serverTicksCopy(), fileBase(), BenchRunner.this::log);
					return true;
				}
				return false;
			}
		};
	}

	private String fileBase() {
		String build = config.tags.getOrDefault("build", "build");
		String rep = config.tags.getOrDefault("rep", "0");
		return build + "-r" + rep + "-" + scenario.name();
	}

	// ------------------------------------------------------------------ samples

	public record SampleView(double t, int targetEntities, int clientEntities, int renderedEntities, long heapUsedMb,
			boolean paused, boolean riding, double mountX, double mountZ, int serverTickIndex, int preyHurt, int projectiles) {}

	private List<SampleView> samplesView() {
		List<SampleView> out = new ArrayList<>();
		long t0 = FrameRecorder.armedAt();
		for (Sample s : samples) {
			out.add(new SampleView((s.nanos - t0) / SECOND, s.targetEntities, s.clientEntities, s.renderedEntities, s.heapUsedMb,
					s.paused, s.riding, s.mountX, s.mountZ, s.serverTickIndex, s.preyHurt, s.projectiles));
		}
		return out;
	}

	private void sample() {
		int target = countTargetEntities();
		int all = 0;
		if (client.world != null) {
			for (Entity e : client.world.getEntities()) {
				all++;
			}
		}
		int rendered = FrameRecorder.takeRenderedAverage();
		Runtime rt = Runtime.getRuntime();
		long heap = (rt.totalMemory() - rt.freeMemory()) / (1024 * 1024);
		ClientPlayerEntity p = client.player;
		boolean riding = p != null && p.hasVehicle();
		double mx = Double.NaN;
		double mz = Double.NaN;
		if (riding) {
			mx = p.getVehicle().getX();
			mz = p.getVehicle().getZ();
		}
		samples.add(new Sample(System.nanoTime(), target, all, rendered, heap, client.isPaused(), riding, mx, mz,
				FrameRecorder.serverTickCount(), preyHurt, projectiles));
		requestHuntCounts();
	}

	/** Hurt prey (health below max) and projectiles in flight, counted on the server for the next sample. */
	private void requestHuntCounts() {
		Scenarios.Scenario sc = scenario;
		IntegratedServer server = client.getServer();
		if (sc == null || !sc.isHunt() || server == null) {
			return;
		}
		EntityType<?> prey = sc.preyId() == null ? null : Registries.ENTITY_TYPE.get(Identifier.of(sc.preyId()));
		EntityType<?> proj = sc.projectileId() == null ? null : Registries.ENTITY_TYPE.get(Identifier.of(sc.projectileId()));
		server.execute(() -> {
			int hurt = 0;
			int flying = 0;
			for (Entity e : server.getOverworld().iterateEntities()) {
				if (prey != null && e.getType() == prey && e instanceof LivingEntity le && le.getHealth() < le.getMaxHealth()) {
					hurt++;
				} else if (proj != null && e.getType() == proj) {
					flying++;
				}
			}
			preyHurt = prey == null ? -1 : hurt;
			projectiles = proj == null ? -1 : flying;
		});
	}

	private int countTargetEntities() {
		if (client.world == null || scenario == null) {
			return 0;
		}
		Set<EntityType<?>> types = new HashSet<>();
		for (Scenarios.Spawn s : scenario.spawns()) {
			types.add(Registries.ENTITY_TYPE.get(Identifier.of(s.entityId())));
		}
		if (scenario.isRide()) {
			types.add(Registries.ENTITY_TYPE.get(Identifier.of(scenario.rideEntity())));
		}
		int n = 0;
		for (Entity e : client.world.getEntities()) {
			if (types.contains(e.getType())) {
				n++;
			}
		}
		return n;
	}

	// ------------------------------------------------------------------ camera and riding

	/** Keeps the viewpoint fixed even if the mouse is touched. */
	private void holdCamera() {
		Scenarios.Camera c = lockCamera;
		ClientPlayerEntity p = client.player;
		if (c == null || p == null || p.hasVehicle()) {
			return;
		}
		double dx = p.getX() - c.x();
		double dy = p.getY() - c.y();
		double dz = p.getZ() - c.z();
		if (dx * dx + dy * dy + dz * dz > 1.0e-4 || Math.abs(p.getYaw() - c.yaw()) > 0.01f || Math.abs(p.getPitch() - c.pitch()) > 0.01f) {
			p.refreshPositionAndAngles(c.x(), c.y(), c.z(), c.yaw(), c.pitch());
			p.setVelocity(0, 0, 0);
		}
	}

	/** Rides the circle: forward key held, yaw aimed at a point a little ahead on the circle. */
	private void steer() {
		ClientPlayerEntity p = client.player;
		if (!steering || p == null) {
			return;
		}
		Entity v = p.getVehicle();
		if (v == null) {
			client.options.forwardKey.setPressed(false);
			return;
		}
		double ang = Math.atan2(v.getZ() - Scenarios.RIDE_CZ, v.getX() - Scenarios.RIDE_CX);
		double ahead = ang + 0.35; // radians ahead along the circle
		double tx = Scenarios.RIDE_CX + Scenarios.RIDE_RADIUS * Math.cos(ahead);
		double tz = Scenarios.RIDE_CZ + Scenarios.RIDE_RADIUS * Math.sin(ahead);
		// Minecraft yaw: 0 faces +z, direction (-sin(yaw), cos(yaw))
		float target = (float) Math.toDegrees(Math.atan2(-(tx - v.getX()), tz - v.getZ()));
		float yaw = p.getYaw();
		float diff = wrap(target - yaw);
		float step = Math.max(-8f, Math.min(8f, diff));
		p.setYaw(yaw + step);
		p.setPitch(15f);
		client.options.forwardKey.setPressed(true);
	}

	private static float wrap(float deg) {
		deg %= 360f;
		if (deg >= 180f) {
			deg -= 360f;
		}
		if (deg < -180f) {
			deg += 360f;
		}
		return deg;
	}

	private void releaseControls() {
		steering = false;
		client.options.forwardKey.setPressed(false);
	}

	// ------------------------------------------------------------------ server-side helpers (server thread)

	private void discardAllButPlayers(IntegratedServer server) {
		ServerWorld w = server.getOverworld();
		List<Entity> list = new ArrayList<>();
		for (Entity e : w.iterateEntities()) {
			if (!e.isPlayer()) {
				list.add(e);
			}
		}
		for (Entity e : list) {
			e.discard();
		}
		log("discarded " + list.size() + " entities");
	}

	private void prepareMount(IntegratedServer server, String entityId) {
		EntityType<?> type = Registries.ENTITY_TYPE.get(Identifier.of(entityId));
		int n = 0;
		for (Entity e : server.getOverworld().iterateEntities()) {
			if (e.getType() != type) {
				continue;
			}
			n++;
			if (e instanceof AbstractHorseEntity h) {
				h.setTame(true);
			}
			if (e instanceof LivingEntity le && le.getEquippedStack(EquipmentSlot.SADDLE).isEmpty()) {
				le.equipStack(EquipmentSlot.SADDLE, new ItemStack(Items.SADDLE));
				log("saddle equipped by code (summon NBT did not do it)");
			}
		}
		log("mount entities of " + entityId + ": " + n);
	}

	// ------------------------------------------------------------------ JFR (optional)

	private void startJfr() {
		if (!config.jfr) {
			return;
		}
		try {
			jdk.jfr.Recording r = new jdk.jfr.Recording(jdk.jfr.Configuration.getConfiguration("profile"));
			r.setName("tvcbench-" + scenario.name());
			r.setToDisk(true);
			r.start();
			jfrRecording = r;
		} catch (Throwable t) {
			log("JFR not available: " + t);
		}
	}

	private void stopJfr(Path dump) {
		if (jfrRecording == null) {
			return;
		}
		try {
			jdk.jfr.Recording r = (jdk.jfr.Recording) jfrRecording;
			r.stop();
			if (dump != null) {
				r.dump(dump);
				log("JFR written: " + dump.getFileName());
			}
			r.close();
		} catch (Throwable t) {
			log("JFR stop failed: " + t);
		}
		jfrRecording = null;
	}

	// ------------------------------------------------------------------ log

	public synchronized void log(String msg) {
		String line = "[" + LocalDateTime.now().toLocalTime().withNano(0) + "] " + msg;
		System.out.println("[tvc-bench] " + line);
		if (log != null) {
			log.println(line);
		}
	}

	public BenchConfig config() {
		return config;
	}

	public Map<String, String> lastHeader() {
		return header == null ? new LinkedHashMap<>() : header;
	}
}
