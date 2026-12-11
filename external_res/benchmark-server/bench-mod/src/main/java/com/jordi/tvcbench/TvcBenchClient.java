package com.jordi.tvcbench;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.text.Text;

/**
 * Entry point. Two ways to use it:
 * - by hand in a singleplayer world: /tvcbench list | scene <s> | run <s...> | all [quick|full] | status | stop
 * - automatically: run-client-bench.ps1 writes <game dir>/tvcbench/control.properties; on start the mod
 *   reads (and removes) it, opens the world from the title screen, runs the scenarios and quits.
 */
public final class TvcBenchClient implements ClientModInitializer {
	private static final double SECOND = 1_000_000_000.0;

	private static BenchRunner runner;
	private static BenchConfig auto;
	private static long startNanos;
	private static long titleSeenAt;
	private static boolean worldRequested;
	private static long joinedAt;

	@Override
	public void onInitializeClient() {
		startNanos = System.nanoTime();
		ServerTickEvents.START_SERVER_TICK.register(server -> FrameRecorder.onServerTickStart());
		ServerTickEvents.END_SERVER_TICK.register(server -> FrameRecorder.onServerTickEnd());
		ClientTickEvents.END_CLIENT_TICK.register(TvcBenchClient::onClientTick);
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> dispatcher.register(
				ClientCommandManager.literal("tvcbench")
						.executes(ctx -> help(ctx.getSource()))
						.then(ClientCommandManager.argument("args", StringArgumentType.greedyString())
								.executes(TvcBenchClient::command))));
		loadAutoConfig();
	}

	// ------------------------------------------------------------------ auto mode

	private static void loadAutoConfig() {
		Path gameDir = FabricLoader.getInstance().getGameDir();
		Path control = BenchConfig.controlFile(gameDir);
		if (!Files.exists(control)) {
			return;
		}
		try {
			BenchConfig cfg = BenchConfig.load(control, gameDir);
			Files.createDirectories(cfg.outDir);
			// moved away so a normal launch never starts a benchmark by accident
			Files.move(control, cfg.outDir.resolve("control.used.properties"), StandardCopyOption.REPLACE_EXISTING);
			if (cfg.auto) {
				auto = cfg;
				System.out.println("[tvc-bench] auto mode: world=" + cfg.world + " scenarios=" + cfg.scenarios + " out=" + cfg.outDir);
			}
		} catch (Exception e) {
			System.out.println("[tvc-bench] cannot read " + control + ": " + e);
		}
	}

	private static void autoFail(String why) {
		System.out.println("[tvc-bench] auto mode failed: " + why);
		try {
			Files.createDirectories(auto.outDir);
			Files.writeString(auto.outDir.resolve("done.properties"),
					"status=failed\nreason=" + why + "\ntime=" + LocalDateTime.now() + "\n", StandardCharsets.UTF_8);
		} catch (IOException ignored) {
			// nothing more we can do
		}
		auto = null;
		MinecraftClient.getInstance().scheduleStop();
	}

	private static void onClientTick(MinecraftClient client) {
		long now = System.nanoTime();
		if (auto != null && runner == null) {
			if (client.world == null) {
				if (!worldRequested && client.currentScreen instanceof TitleScreen && client.getOverlay() == null) {
					if (titleSeenAt == 0) {
						titleSeenAt = now;
					} else if (now - titleSeenAt > 2 * SECOND) {
						worldRequested = true;
						System.out.println("[tvc-bench] opening world " + auto.world);
						client.createIntegratedServerLoader().start(auto.world, () -> autoFail("world load cancelled"));
					}
				}
				if (auto != null && now - startNanos > 600 * SECOND) {
					autoFail("world not loaded after 10 min");
				}
			} else if (client.player != null && client.currentScreen == null) {
				if (joinedAt == 0) {
					joinedAt = now;
				} else if (now - joinedAt > 5 * SECOND) {
					runner = new BenchRunner(client, auto, true);
					runner.start(auto.scenarios);
				}
			}
		}
		if (runner != null) {
			runner.tick();
		}
	}

	// ------------------------------------------------------------------ commands

	private static int help(FabricClientCommandSource src) {
		src.sendFeedback(Text.literal("/tvcbench list | scene <scenario> | run <scenario...> | all [quick|full] | pack <file.zip...|none> | status | stop"));
		return 1;
	}

	private static int command(CommandContext<FabricClientCommandSource> ctx) {
		FabricClientCommandSource src = ctx.getSource();
		List<String> args = BenchConfig.parseList(StringArgumentType.getString(ctx, "args"));
		if (args.isEmpty()) {
			return help(src);
		}
		MinecraftClient client = MinecraftClient.getInstance();
		String sub = args.get(0);
		List<String> rest = new ArrayList<>(args.subList(1, args.size()));
		switch (sub) {
			case "list" -> src.sendFeedback(Text.literal("scenarios: " + String.join(", ", Scenarios.ALL.keySet())
					+ "\nquick: " + Scenarios.QUICK + "\nfull: " + Scenarios.FULL));
			case "status" -> src.sendFeedback(Text.literal((runner == null ? "idle" : runner.status())
					+ ", resource packs: " + BenchPacks.enabledFilePacks(client)));
			case "pack" -> {
				List<String> packs = rest.contains("none") ? List.of() : rest;
				try {
					BenchPacks.apply(client, packs, msg -> src.sendFeedback(Text.literal(msg)));
				} catch (IllegalStateException e) {
					src.sendError(Text.literal(e.getMessage()));
					return 0;
				}
			}
			case "stop" -> {
				if (runner != null && !runner.isFinished()) {
					runner.abort("stopped by command");
				}
				src.sendFeedback(Text.literal("stopped"));
			}
			case "scene", "run", "all" -> {
				if (client.getServer() == null) {
					src.sendError(Text.literal("needs a singleplayer world"));
					return 0;
				}
				if (runner != null && !runner.isFinished()) {
					src.sendError(Text.literal("already running: " + runner.status()));
					return 0;
				}
				List<String> scenarios;
				if (sub.equals("all")) {
					scenarios = rest.contains("full") ? Scenarios.FULL : Scenarios.QUICK;
				} else {
					scenarios = rest;
				}
				if (scenarios.isEmpty()) {
					src.sendError(Text.literal("which scenario? /tvcbench list"));
					return 0;
				}
				BenchConfig cfg = new BenchConfig();
				cfg.outDir = BenchConfig.defaultOutDir(FabricLoader.getInstance().getGameDir());
				cfg.tags.put("build", "manual");
				cfg.tags.put("rep", "0");
				boolean measure = !sub.equals("scene");
				if (!measure) {
					scenarios = List.of(scenarios.get(0));
				}
				runner = new BenchRunner(client, cfg, measure);
				runner.start(scenarios);
				src.sendFeedback(Text.literal((measure ? "measuring " : "building ") + scenarios
						+ (measure ? " -> " + cfg.outDir + " (HUD hidden; F1 shows it again afterwards)" : "")));
			}
			default -> {
				return help(src);
			}
		}
		return 1;
	}
}
