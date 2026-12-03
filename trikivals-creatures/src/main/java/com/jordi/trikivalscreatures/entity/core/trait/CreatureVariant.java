package com.jordi.trikivalscreatures.entity.core.trait;

import com.jordi.trikivalscreatures.entity.core.trait.variants.VariantData;
import net.minecraft.registry.RegistryKey;
import net.minecraft.util.StringIdentifiable;
import net.minecraft.world.biome.Biome;
import org.jetbrains.annotations.Nullable;

/**
 * A variant of a creature, implemented by an enum. The enum only has to hold a {@link VariantData}
 * and return it from {@link #data()}: every other method comes from here.
 * <pre>{@code
 * public enum MyVariant implements CreatureVariant {
 *     RED(VariantData.of("red", 0)),
 *     BLUE(VariantData.of("blue", 1).biomes(BiomeKeys.OCEAN));
 *
 *     public static final Variants<MyVariant> VARIANTS = Variants.of(MyVariant.class);
 *     public static final Codec<MyVariant> CODEC = VARIANTS.codec();
 *
 *     private final VariantData data;
 *     MyVariant(VariantData.Builder data) { this.data = data.build(); }
 *     @Override public VariantData data() { return this.data; }
 * }
 * }</pre>
 * It is a StringIdentifiable, so it also works in block state properties and codecs.
 */
public interface CreatureVariant extends StringIdentifiable {
    VariantData data();

    /** Number saved in the world. */
    default int getId() {
        return this.data().id();
    }

    /** Lowercase name (textures, item names, codecs). */
    @Override
    default String asString() {
        return this.data().name();
    }

    /** Render scale (1 = model size). */
    default float getSize() {
        return this.data().size();
    }

    /** {@code {}} = any biome, a list = only those biomes, {@code null} = never spawns naturally. */
    default @Nullable RegistryKey<Biome>[] getSpawnBiomes() {
        return this.data().spawnBiomes();
    }
}
