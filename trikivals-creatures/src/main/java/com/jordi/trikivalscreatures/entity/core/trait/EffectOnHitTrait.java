package com.jordi.trikivalscreatures.entity.core.trait;

import com.jordi.trikivalscreatures.entity.core.CreatureTrait;
import com.jordi.trikivalscreatures.entity.core.TraitSpec;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.server.world.ServerWorld;

import java.util.function.Function;

/**
 * Its melee attacks apply a status effect (poison bite, slowness sting, ...).
 * The effect is built per hit, so it can depend on the variant, age, etc.
 */
public final class EffectOnHitTrait<E extends MobEntity> implements CreatureTrait<E> {
    private final Function<E, StatusEffectInstance> effect;

    private EffectOnHitTrait(Function<E, StatusEffectInstance> effect) {
        this.effect = effect;
    }

    /** @param effect the effect for this hit, or null for no effect */
    public static <E extends MobEntity> TraitSpec<E> spec(Function<E, StatusEffectInstance> effect) {
        EffectOnHitTrait<E> shared = new EffectOnHitTrait<>(effect); // stateless: one for all
        return entity -> shared;
    }

    @Override
    public void onAttackHit(E entity, ServerWorld world, Entity target) {
        if (target instanceof LivingEntity living) {
            StatusEffectInstance instance = this.effect.apply(entity);
            if (instance != null) {
                living.addStatusEffect(instance, entity);
            }
        }
    }
}
