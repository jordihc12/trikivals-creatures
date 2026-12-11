package com.jordi.tvcbench;

import java.lang.management.ManagementFactory;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;

import com.mojang.blaze3d.systems.GpuDevice;
import com.mojang.blaze3d.systems.RenderSystem;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.minecraft.SharedConstants;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.GameOptions;
import net.minecraft.client.util.Window;

/** The header written at the top of every CSV: what was measured, on what, with which settings. */
public final class BenchInfo {
	private BenchInfo() {}

	public static Map<String, String> header(MinecraftClient client, BenchConfig cfg, Scenarios.Scenario sc, Scenarios.Camera cam) {
		Map<String, String> h = new LinkedHashMap<>();
		h.put("time", LocalDateTime.now().toString());
		h.put("scenario", sc == null ? "" : sc.name());
		h.put("expected_entities", sc == null ? "" : "" + sc.expected());
		h.putAll(cfg.tags);
		h.put("camera", cam == null ? (sc != null && sc.isRide() ? "ride first person" : "") :
				cam.name() + " " + cam.x() + " " + cam.y() + " " + cam.z() + " yaw " + cam.yaw() + " pitch " + cam.pitch());
		h.put("warmup_s", "" + (sc != null && sc.isRide() ? cfg.rideWarmupSeconds : cfg.warmupSeconds));
		h.put("measure_s", "" + cfg.measureSeconds);
		h.put("jfr", "" + cfg.jfr);
		h.put("resource_packs", BenchPacks.enabledFilePacks(client));

		try {
			h.put("minecraft", SharedConstants.getGameVersion().name());
		} catch (Throwable t) {
			h.put("minecraft", "?");
		}
		Map<String, String> mods = new TreeMap<>();
		for (ModContainer m : FabricLoader.getInstance().getAllMods()) {
			String id = m.getMetadata().getId();
			if (id.equals("trikivals-creatures") || id.equals("tvc-bench") || id.equals("fabricloader") || id.equals("fabric-api")
					|| id.equals("minecraft") || id.equals("java")) {
				mods.put(id, m.getMetadata().getVersion().getFriendlyString());
			}
		}
		mods.forEach((k, v) -> h.put("mod." + k, v));
		h.put("mod_count", "" + FabricLoader.getInstance().getAllMods().size());

		h.put("java", System.getProperty("java.vendor") + " " + System.getProperty("java.runtime.version"));
		h.put("jvm_args", String.join(" ", ManagementFactory.getRuntimeMXBean().getInputArguments()));
		h.put("os", System.getProperty("os.name") + " " + System.getProperty("os.version") + " " + System.getProperty("os.arch"));
		h.put("cpu_threads", "" + Runtime.getRuntime().availableProcessors());
		h.put("cpu_env", String.valueOf(System.getenv("PROCESSOR_IDENTIFIER")));
		h.put("max_heap_mb", "" + Runtime.getRuntime().maxMemory() / (1024 * 1024));
		try {
			GpuDevice d = RenderSystem.getDevice();
			h.put("gpu_renderer", d.getRenderer());
			h.put("gpu_vendor", d.getVendor());
			h.put("gpu_version", d.getVersion());
			h.put("gpu_backend", d.getBackendName());
		} catch (Throwable t) {
			h.put("gpu_renderer", "? " + t);
		}

		Window w = client.getWindow();
		h.put("framebuffer", w.getFramebufferWidth() + "x" + w.getFramebufferHeight());
		h.put("fullscreen", "" + w.isFullscreen());
		try {
			var vm = w.getMonitor() == null ? null : w.getMonitor().getCurrentVideoMode();
			h.put("monitor_mode", vm == null ? "?" : vm.toString());
		} catch (Throwable t) {
			h.put("monitor_mode", "?");
		}
		GameOptions o = client.options;
		h.put("opt.preset", "" + o.getPreset().getValue());
		h.put("opt.render_distance", "" + o.getViewDistance().getValue());
		h.put("opt.simulation_distance", "" + o.getSimulationDistance().getValue());
		h.put("opt.vsync", "" + o.getEnableVsync().getValue());
		h.put("opt.max_fps", "" + o.getMaxFps().getValue());
		h.put("opt.inactivity_fps_limit", "" + o.getInactivityFpsLimit().getValue());
		h.put("opt.particles", "" + o.getParticles().getValue());
		h.put("opt.fov", "" + o.getFov().getValue());
		h.put("opt.entity_shadows", "" + o.getEntityShadows().getValue());
		h.put("opt.entity_distance_scaling", "" + o.getEntityDistanceScaling().getValue());
		h.put("opt.gui_scale", "" + o.getGuiScale().getValue());
		h.put("opt.pause_on_lost_focus", "" + o.pauseOnLostFocus);
		return h;
	}
}
