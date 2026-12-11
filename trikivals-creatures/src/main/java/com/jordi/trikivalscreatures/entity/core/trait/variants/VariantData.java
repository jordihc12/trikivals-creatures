package com.jordi.trikivalscreatures.entity.core.trait.variants;

import net.minecraft.entity.attribute.EntityAttribute;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.world.biome.Biome;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The data every creature variant has: name, saved id, render size, where it spawns and how it
 * changes the creature's attributes. Built with {@link #of(String, int)}:
 * <pre>{@code
 * VariantData.of("sand", 3).biomes(BiomeKeys.DESERT).attribute(EntityAttributes.MAX_HEALTH, 2.0)
 * }</pre>
 * Data only one creature needs (e.g. a poison level) goes in that creature's enum instead.
 */
public final class VariantData {
    private final String name;
    private final int id;
    private final float size;
    private final @Nullable RegistryKey<Biome>[] spawnBiomes;
    private final Map<RegistryEntry<EntityAttribute>, Double> attributeMultipliers;

    private VariantData(Builder b) {
        this.name = b.name;
        this.id = b.id;
        this.size = b.size;
        this.spawnBiomes = b.spawnBiomes;
        this.attributeMultipliers = Map.copyOf(b.attributeMultipliers);
    }

    /**
     * @param name lowercase name, used for textures, item names and codecs (e.g. "albino")
     * @param id   number saved in the world. Never change it once released.
     */
    public static Builder of(String name, int id) {
        return new Builder(name, id);
    }

    public String name() { return this.name; }

    public int id() { return this.id; }

    /** Render scale of this variant (1 = model size). */
    public float size() { return this.size; }

    /** {@code {}} = any biome, a list = only those biomes, {@code null} = never spawns naturally. */
    public @Nullable RegistryKey<Biome>[] spawnBiomes() { return this.spawnBiomes; }

    public boolean canSpawnIn(RegistryKey<Biome> biome) {
        return this.spawnBiomes != null
                && (this.spawnBiomes.length == 0 || Arrays.asList(this.spawnBiomes).contains(biome));
    }

    /** Attribute multipliers of this variant (e.g. MAX_HEALTH x2). Applied by {@link VariantTrait}. */
    public Map<RegistryEntry<EntityAttribute>, Double> attributeMultipliers() {
        return this.attributeMultipliers;
    }

    public static final class Builder {
        private final String name;
        private final int id;
        private float size = 1.0F;
        @SuppressWarnings("unchecked")
        private @Nullable RegistryKey<Biome>[] spawnBiomes = new RegistryKey[0];
        private final Map<RegistryEntry<EntityAttribute>, Double> attributeMultipliers = new LinkedHashMap<>();

        private Builder(String name, int id) {
            this.name = name;
            this.id = id;
        }

        public Builder size(float size) {
            this.size = size;
            return this;
        }

        /** Spawns in any biome where the creature spawns (the default). */
        @SuppressWarnings("unchecked")
        public Builder anyBiome() {
            this.spawnBiomes = new RegistryKey[0];
            return this;
        }

        /** Spawns only in these biomes. */
        @SafeVarargs
        public final Builder biomes(RegistryKey<Biome>... biomes) {
            this.spawnBiomes = biomes;
            return this;
        }

        /** Never spawns naturally (e.g. only born as a rare mutation). */
        public Builder neverSpawns() {
            this.spawnBiomes = null;
            return this;
        }

        /** Multiplies the base value of an attribute, e.g. {@code attribute(MAX_HEALTH, 2.0)}. */
        public Builder attribute(RegistryEntry<EntityAttribute> attribute, double multiplier) {
            this.attributeMultipliers.put(attribute, multiplier);
            return this;
        }

        public VariantData build() {
            return new VariantData(this);
        }
    }
}
