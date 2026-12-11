package com.jordi.trikivalscreatures.entity.core.trait;

import com.jordi.trikivalscreatures.entity.core.CreatureTrait;
import com.jordi.trikivalscreatures.entity.core.TraitSpec;
import net.minecraft.entity.effect.StatusEffect;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.registry.entry.RegistryEntry;

import java.util.List;

/** Immune to the given status effects (e.g. a poisonous creature immune to poison). */
public final class EffectImmunityTrait<E extends MobEntity> implements CreatureTrait<E> {
    private final List<RegistryEntry<StatusEffect>> immuneTo;

    private EffectImmunityTrait(List<RegistryEntry<StatusEffect>> immuneTo) {
        this.immuneTo = immuneTo;
    }

    @SafeVarargs
    public static <E extends MobEntity> TraitSpec<E> spec(RegistryEntry<StatusEffect>... effects) {
        EffectImmunityTrait<E> shared = new EffectImmunityTrait<>(List.of(effects)); // stateless: one for all
        return entity -> shared;
    }

    @Override
    public boolean canHaveEffect(E entity, StatusEffectInstance effect) {
        return !this.immuneTo.contains(effect.getEffectType());
    }
}
