package com.jordi.trikivalscreatures.test.session;

import net.minecraft.client.MinecraftClient;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.integrated.IntegratedServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.Vec3d;

import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

/** What a step can use: the client, the integrated server, the config and the report. */
public final class SessionContext {
    public final MinecraftClient client;
    public final SessionConfig config;
    public final SessionReport report;

    public SessionContext(MinecraftClient client, SessionConfig config, SessionReport report) {
        this.client = client;
        this.config = config;
        this.report = report;
    }

    public IntegratedServer server() {
        IntegratedServer server = this.client.getServer();
        if (server == null) {
            throw new IllegalStateException("no integrated server (the session needs a singleplayer world)");
        }
        return server;
    }

    /** Runs something on the server thread; the future completes (or fails) when it's done. */
    public CompletableFuture<Void> onServer(Consumer<MinecraftServer> task) {
        MinecraftServer server = this.server();
        return server.submit(() -> task.accept(server));
    }

    /** An op command source in the Overworld at a position (server thread). */
    public static ServerCommandSource source(MinecraftServer server, Vec3d pos) {
        ServerWorld overworld = server.getOverworld();
        return server.getCommandSource().withWorld(overworld).withPosition(pos).withSilent();
    }

    /** Runs commands (without the slash) as an op at the origin of the Overworld (server thread). */
    public static void commands(MinecraftServer server, String... commands) {
        ServerCommandSource source = source(server, new Vec3d(0.5, -60, 0.5));
        for (String command : commands) {
            server.getCommandManager().parseAndExecute(source, command);
        }
    }
}
