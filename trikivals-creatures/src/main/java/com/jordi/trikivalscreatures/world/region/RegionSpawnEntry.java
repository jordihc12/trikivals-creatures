package com.jordi.trikivalscreatures.world.region;

import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * One entry of a creature's spawn file: exactly one of {@code region} / {@code subregion}, a weight (0 = no spawning
 * there), and optionally a group size and a list of variants (equal chance each).
 *
 * @param minGroup / maxGroup 0 = use the creature's default group size from its Java definition
 */
public record RegionSpawnEntry(@Nullable String region, @Nullable String subregion, int weight,
                               int minGroup, int maxGroup, List<String> variants) {

    public RegionSpawnEntry {
        variants = List.copyOf(variants);
    }

    public boolean isSubregion() {
        return this.subregion != null;
    }

    public boolean hasGroup() {
        return this.minGroup > 0;
    }

    /** "region mallorca" / "subregion peje-nido", for messages. */
    public String describe() {
        return this.isSubregion() ? "subregion " + this.subregion : "region " + this.region;
    }
}
