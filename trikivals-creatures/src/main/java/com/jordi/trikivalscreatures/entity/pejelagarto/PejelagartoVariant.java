package com.jordi.trikivalscreatures.entity.pejelagarto;

import com.jordi.trikivalscreatures.entity.core.trait.CreatureVariant;
import com.jordi.trikivalscreatures.entity.core.trait.variants.VariantData;
import com.jordi.trikivalscreatures.entity.core.trait.variants.Variants;
import com.mojang.serialization.Codec;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.world.biome.BiomeKeys;

/**
 * Pejelagarto variants. Common data (name, saved id, size, spawn biomes, attribute changes) is in
 * each VariantData; the poison level is Pejelagarto-specific data.
 * Never change a name or id once released: they are saved in worlds, eggs and item models.
 */
public enum PejelagartoVariant implements CreatureVariant {
    PLAINS(VariantData.of("plains", 0).anyBiome(), 0),
    JUNGLE(VariantData.of("jungle", 1).biomes(BiomeKeys.JUNGLE)
            .attribute(EntityAttributes.MOVEMENT_SPEED, 1.2), 0),
    PINK(VariantData.of("pink", 2).size(0.8F).biomes(BiomeKeys.MUSHROOM_FIELDS), 1),
    SAND(VariantData.of("sand", 3).biomes(BiomeKeys.DESERT)
            .attribute(EntityAttributes.ATTACK_DAMAGE, 1.2)
            .attribute(EntityAttributes.MAX_HEALTH, 2.0), 0),
    ALBINO(VariantData.of("albino", 4).size(2.0F).neverSpawns(), 0); // only born as a rare mutation

    public static final Variants<PejelagartoVariant> VARIANTS = Variants.of(PejelagartoVariant.class);
    public static final Codec<PejelagartoVariant> CODEC = VARIANTS.codec();

    private final VariantData data;
    private final int poisonLevel;

    PejelagartoVariant(VariantData.Builder data, int poisonLevel) {
        this.data = data.build();
        this.poisonLevel = poisonLevel;
    }

    @Override
    public VariantData data() {
        return this.data;
    }

    /** Extra poison amplifier of this variant (0 = normal, 1 = one level stronger). */
    public int poisonLevel() {
        return this.poisonLevel;
    }
}
