package com.jordi.trikivalscreatures.test.session;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.text.Text;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.util.List;

/**
 * The test session (tvc-tests.jar, client side). Two ways to use it:
 * <ul>
 *     <li>Automatically: run-tests.ps1 writes {@code <game dir>/tvctest/control.properties}; on start the mod reads
 *     (and moves) it, opens the world from the title screen, runs the presets, writes the report and quits.
 *     Same pattern as the client benchmark (tvc-bench).</li>
 *     <li>By hand in a throwaway singleplayer world: {@code /tvctest list | run <preset...> [creature...] | status | stop}.
 *     Results in {@code <game dir>/tvctest/results/manual-<time>/}.</li>
 * </ul>
 */
public final class TestSessionClient implements ClientModInitializer {
    private static final double SECOND = 1_000_000_000.0;

    private static SessionRunner runner;
    private static SessionConfig auto;
    private static long startNanos;
    private static long titleSeenAt;
    private static boolean worldRequested;
    private static long joinedAt;

    @Override
    public void onInitializeClient() {
        startNanos = System.nanoTime();
        ClientTickEvents.END_CLIENT_TICK.register(TestSessionClient::onClientTick);
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> dispatcher.register(
                ClientCommandManager.literal("tvctest")
                        .executes(ctx -> help(ctx.getSource()))
                        .then(ClientCommandManager.argument("args", StringArgumentType.greedyString())
                                .executes(TestSessionClient::command))));
        loadAutoConfig();
    }

    //region AUTO MODE
    private static void loadAutoConfig() {
        Path gameDir = FabricLoader.getInstance().getGameDir();
        Path control = SessionConfig.controlFile(gameDir);
        if (!Files.exists(control)) {
            return;
        }
        try {
            SessionConfig cfg = SessionConfig.load(control, gameDir);
            Files.createDirectories(cfg.outDir);
            // moved away so a normal launch of the instance never starts a session by accident
            Files.move(control, cfg.outDir.resolve("control.used.properties"), StandardCopyOption.REPLACE_EXISTING);
            if (cfg.auto) {
                auto = cfg;
                cfg.tags.put("trikivals_version", modVersion("trikivals-creatures"));
                System.out.println("[tvc-test] auto mode: world=" + cfg.world + " presets=" + cfg.presets + " out=" + cfg.outDir);
            }
        } catch (Exception e) {
            System.out.println("[tvc-test] cannot read " + control + ": " + e);
        }
    }

    private static String modVersion(String id) {
        return FabricLoader.getInstance().getModContainer(id)
                .map(m -> m.getMetadata().getVersion().getFriendlyString()).orElse("missing");
    }

    private static void autoFail(String why) {
        System.out.println("[tvc-test] auto mode failed: " + why);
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
                        System.out.println("[tvc-test] opening world " + auto.world);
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
                    runner = new SessionRunner(client, auto);
                }
            }
        }
        if (runner != null) {
            runner.tick();
        }
    }
    //endregion

    //region COMMANDS
    private static int help(FabricClientCommandSource src) {
        src.sendFeedback(Text.literal("/tvctest list | run <preset...> [creature...] | status | stop   (use a throwaway world: scenes build around 0,0)"));
        return 1;
    }

    private static int command(CommandContext<FabricClientCommandSource> ctx) {
        FabricClientCommandSource src = ctx.getSource();
        List<String> args = SessionConfig.parseList(StringArgumentType.getString(ctx, "args"));
        if (args.isEmpty()) {
            return help(src);
        }
        MinecraftClient client = MinecraftClient.getInstance();
        switch (args.get(0)) {
            case "list" -> {
                StringBuilder sb = new StringBuilder("presets:");
                Presets.ALL.values().forEach(p -> sb.append("\n  ").append(p.name()).append(" - ").append(p.description()));
                sb.append("\n  all - every preset");
                src.sendFeedback(Text.literal(sb.toString()));
            }
            case "status" -> src.sendFeedback(Text.literal(runner == null ? "idle" : runner.status()));
            case "stop" -> {
                if (runner != null && !runner.isFinished()) {
                    runner.abort("stopped by command");
                }
                src.sendFeedback(Text.literal("stopped"));
            }
            case "run" -> {
                if (client.getServer() == null) {
                    src.sendError(Text.literal("needs a singleplayer world"));
                    return 0;
                }
                if (runner != null && !runner.isFinished()) {
                    src.sendError(Text.literal("already running: " + runner.status()));
                    return 0;
                }
                List<String> presets = new java.util.ArrayList<>();
                List<String> creatures = new java.util.ArrayList<>();
                for (String arg : args.subList(1, args.size())) {
                    (RegionScenes.find(arg) == null ? presets : creatures).add(arg);
                }
                if (presets.isEmpty()) {
                    src.sendError(Text.literal("which preset? /tvctest list"));
                    return 0;
                }
                SessionConfig cfg = new SessionConfig();
                cfg.presets = List.copyOf(presets);
                cfg.creatures = List.copyOf(creatures);
                cfg.outDir = SessionConfig.defaultOutDir(FabricLoader.getInstance().getGameDir());
                cfg.tags.put("mode", "manual");
                cfg.tags.put("trikivals_version", modVersion("trikivals-creatures"));
                runner = new SessionRunner(client, cfg);
                src.sendFeedback(Text.literal("running " + presets + " -> " + cfg.outDir));
            }
            default -> {
                return help(src);
            }
        }
        return 1;
    }
    //endregion
}
