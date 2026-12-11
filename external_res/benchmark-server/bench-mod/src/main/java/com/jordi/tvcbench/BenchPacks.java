package com.jordi.tvcbench;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

import net.minecraft.client.MinecraftClient;
import net.minecraft.resource.ResourcePackManager;

/**
 * Loads / unloads resource packs from the instance's resourcepacks folder for a run, like F3+T after
 * picking packs in the menu, but without touching options.txt: every session sets the list explicitly
 * (empty = no pack), so a pack never leaks into a later launch.
 */
public final class BenchPacks {
	private BenchPacks() {}

	/** Pack ids of resourcepacks/ files are "file/" + the file or folder name. */
	public static String id(String name) {
		return name.startsWith("file/") ? name : "file/" + name;
	}

	/**
	 * Enables exactly the given packs from resourcepacks/ (on top of the built-in ones) and reloads
	 * resources if anything changed. Returns null if nothing had to change; throws if a pack is missing.
	 */
	public static CompletableFuture<Void> apply(MinecraftClient client, List<String> names, Consumer<String> log) {
		ResourcePackManager manager = client.getResourcePackManager();
		manager.scanPacks();
		List<String> missing = new ArrayList<>();
		for (String n : names) {
			if (!manager.getIds().contains(id(n))) {
				missing.add(n);
			}
		}
		if (!missing.isEmpty()) {
			throw new IllegalStateException("resource pack(s) not found in resourcepacks/: " + missing + ", available: " + manager.getIds());
		}
		Set<String> wanted = new LinkedHashSet<>();
		for (String enabled : manager.getEnabledIds()) {
			if (!enabled.startsWith("file/")) {
				wanted.add(enabled); // vanilla, fabric and mod packs stay
			}
		}
		for (String n : names) {
			wanted.add(id(n)); // later = higher priority, overrides the mod's textures
		}
		if (new ArrayList<>(manager.getEnabledIds()).equals(new ArrayList<>(wanted))) {
			log.accept("resource packs unchanged: " + manager.getEnabledIds());
			return null;
		}
		manager.setEnabledProfiles(wanted);
		log.accept("resource packs set to " + manager.getEnabledIds() + ", reloading resources");
		return client.reloadResources();
	}

	public static String enabledFilePacks(MinecraftClient client) {
		List<String> out = new ArrayList<>();
		for (String id : client.getResourcePackManager().getEnabledIds()) {
			if (id.startsWith("file/")) {
				out.add(id.substring(5));
			}
		}
		return out.isEmpty() ? "none" : String.join(",", out);
	}
}
