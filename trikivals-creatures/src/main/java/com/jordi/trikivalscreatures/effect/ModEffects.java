package com.jordi.trikivalscreatures.effect;

import com.jordi.trikivalscreatures.TrikiValsCreatures;
import net.minecraft.entity.effect.StatusEffect;
import net.minecraft.entity.effect.StatusEffectCategory;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.util.Identifier;

/** Status effects of the mod. Mount effects are only indicators (like ARK's creature buffs): they do nothing. */
public final class ModEffects {
    private ModEffects() {}

    /** Shown to the rider while their mount is in climb mode (ClimberTrait). */
    public static final RegistryEntry<StatusEffect> CLIMBING = register("climbing",
            new IndicatorStatusEffect(StatusEffectCategory.BENEFICIAL, 0x8B6B3D));

    /** Shown to the rider while their mount is flying (FlyingTrait). */
    public static final RegistryEntry<StatusEffect> FLYING = register("flying",
            new IndicatorStatusEffect(StatusEffectCategory.BENEFICIAL, 0xBFE3F2));

    private static RegistryEntry<StatusEffect> register(String name, StatusEffect effect) {
        return Registry.registerReference(Registries.STATUS_EFFECT, Identifier.of(TrikiValsCreatures.MOD_ID, name), effect);
    }

    public static void registerEffects() {
        TrikiValsCreatures.LOGGER.info("Registering Mod Effects for " + TrikiValsCreatures.MOD_ID);
    }

    /** An effect with no gameplay, only its icon and name. */
    private static final class IndicatorStatusEffect extends StatusEffect {
        private IndicatorStatusEffect(StatusEffectCategory category, int color) {
            super(category, color);
        }
    }
}
