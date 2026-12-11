package com.jordi.tvcbench;

import java.util.function.Consumer;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.GameOptions;
import net.minecraft.client.option.GraphicsMode;
import net.minecraft.client.option.InactivityFpsLimit;
import net.minecraft.particle.ParticlesMode;

/**
 * Fixed video settings for every run. Applied in code at the start of a session (not only via
 * options.txt) so a changed options.txt cannot skew a run; the values used go into each CSV header.
 * options.txt is not rewritten.
 */
public final class BenchOptions {
	private BenchOptions() {}

	public static final int UNLIMITED_FPS = 260; // the "Unlimited" end of the Max Framerate slider

	public static void apply(MinecraftClient client, BenchConfig cfg, Consumer<String> log) {
		GameOptions o = client.options;
		// 1.21.11 graphics preset (Fast/Fancy/Fabulous/Custom): sets view/simulation distance, shadows,
		// entity distance, clouds... so it goes first and the distances are set after it.
		try {
			o.getPreset().setValue(GraphicsMode.FANCY);
			GraphicsMode.FANCY.apply(client);
		} catch (Throwable t) {
			log.accept("could not apply the Fancy preset: " + t);
		}
		o.getViewDistance().setValue(cfg.renderDistance);
		o.getSimulationDistance().setValue(cfg.simulationDistance);
		o.getEnableVsync().setValue(false);
		o.getMaxFps().setValue(UNLIMITED_FPS);
		o.getInactivityFpsLimit().setValue(InactivityFpsLimit.MINIMIZED); // never throttle while "AFK"
		o.getParticles().setValue(ParticlesMode.MINIMAL);
		o.getFov().setValue(70);
		// Small mobs are only drawn within 64 x (average hitbox side) x this scaling: at the default 1.0 a
		// Pejelagarto (0.45 x 0.2) disappears beyond ~23 blocks, a cod beyond ~28. Max (5.0) so every
		// creature in the camera view is drawn and the benchmark measures their rendering.
		o.getEntityDistanceScaling().setValue(cfg.entityDistanceScaling);
		o.pauseOnLostFocus = false;
		o.hudHidden = true;

		var window = client.getWindow();
		if (cfg.fullscreen) {
			if (!window.isFullscreen()) {
				window.toggleFullscreen();
			}
		} else {
			if (window.isFullscreen()) {
				window.toggleFullscreen();
			}
			if (cfg.windowWidth > 0 && cfg.windowHeight > 0) {
				window.setWindowedSize(cfg.windowWidth, cfg.windowHeight);
			}
		}
		o.getFullscreen().setValue(window.isFullscreen());
		log.accept("options applied: preset=" + o.getPreset().getValue() + " view=" + o.getViewDistance().getValue()
				+ " sim=" + o.getSimulationDistance().getValue() + " vsync=" + o.getEnableVsync().getValue()
				+ " maxFps=" + o.getMaxFps().getValue() + " entityDistance=" + o.getEntityDistanceScaling().getValue() + " window=" + window.getFramebufferWidth() + "x"
				+ window.getFramebufferHeight() + (window.isFullscreen() ? " fullscreen" : " windowed"));
	}
}
