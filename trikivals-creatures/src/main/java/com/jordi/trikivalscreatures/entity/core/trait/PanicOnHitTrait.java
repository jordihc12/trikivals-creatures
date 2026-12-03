package com.jordi.trikivalscreatures.entity.core.trait;

import com.jordi.trikivalscreatures.entity.core.CreatureTrait;
import com.jordi.trikivalscreatures.entity.core.TraitSpec;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.server.world.ServerWorld;
import org.jetbrains.annotations.Nullable;

/**
 * After being hit, the creature is "in panic" for a while and remembers who hit it.
 * The trait only holds the state; a goal reads it to decide how to flee (server only).
 */
public final class PanicOnHitTrait<E extends MobEntity> implements CreatureTrait<E> {
    private final int duration;
    private int panicTicks = 0;
    private @Nullable LivingEntity panicSource;

    private PanicOnHitTrait(int duration) {
        this.duration = duration;
    }

    /** @param duration ticks of panic after each hit (20 = 1 second) */
    public static <E extends MobEntity> TraitSpec<E> spec(int duration) {
        return entity -> new PanicOnHitTrait<>(duration);
    }

    public boolean isInPanic() {
        return this.panicTicks > 0;
    }

    public @Nullable LivingEntity getPanicSource() {
        return this.panicSource;
    }

    @Override
    public void onDamaged(E entity, ServerWorld world, DamageSource source, float amount) {
        this.panicTicks = this.duration;
        if (source.getAttacker() instanceof LivingEntity attacker) {
            this.panicSource = attacker;
        }
    }

    @Override
    public void tick(E entity) {
        if (!entity.getEntityWorld().isClient() && this.panicTicks > 0) {
            this.panicTicks--;
            if (this.panicTicks == 0) {
                this.panicSource = null;
            }
        }
    }
}
