package com.jordi.trikivalscreatures.entity.core.trait;

import com.jordi.trikivalscreatures.entity.core.CreatureTrait;
import com.jordi.trikivalscreatures.entity.core.TraitSpec;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundEvent;
import org.jetbrains.annotations.Nullable;

/**
 * Breathes only in water, like vanilla fish: out of water it loses air, then takes dry-out damage
 * until it dies, and it flops around on the ground.
 */
public final class WaterBreatherTrait<E extends MobEntity> implements CreatureTrait<E> {
    private final int maxAir;
    private final float dryOutDamage;
    private final @Nullable SoundEvent flopSound;
    private int airBeforeTick;

    private WaterBreatherTrait(int maxAir, float dryOutDamage, @Nullable SoundEvent flopSound) {
        this.maxAir = maxAir;
        this.dryOutDamage = dryOutDamage;
        this.flopSound = flopSound;
    }

    /** Vanilla fish values: 300 ticks of air, 2 damage per second when dry. */
    public static <E extends MobEntity> TraitSpec<E> fish(@Nullable SoundEvent flopSound) {
        return spec(300, 2.0F, flopSound);
    }

    /** @param flopSound sound of each jump on land, or null to not flop */
    public static <E extends MobEntity> TraitSpec<E> spec(int maxAir, float dryOutDamage, @Nullable SoundEvent flopSound) {
        return entity -> new WaterBreatherTrait<>(maxAir, dryOutDamage, flopSound);
    }

    @Override
    public void beforeBaseTick(E entity) {
        this.airBeforeTick = entity.getAir();
    }

    @Override
    public void afterBaseTick(E entity) {
        if (entity.isAiDisabled() || !(entity.getEntityWorld() instanceof ServerWorld world)) {
            return;
        }
        if (entity.isAlive() && !entity.isTouchingWater()) {
            entity.setAir(this.airBeforeTick - 1);
            if (entity.getAir() == -20) {
                entity.setAir(0);
                entity.damage(world, entity.getDamageSources().dryOut(), this.dryOutDamage);
            }
        } else {
            entity.setAir(this.maxAir);
        }
    }

    // Flop around like a fish when on land
    @Override
    public void beforeTickMovement(E entity) {
        if (this.flopSound != null && !entity.isTouchingWater() && entity.isOnGround() && entity.verticalCollision) {
            var random = entity.getRandom();
            entity.setVelocity(entity.getVelocity().add(
                    (random.nextFloat() * 2.0F - 1.0F) * 0.05F,
                    0.4F,
                    (random.nextFloat() * 2.0F - 1.0F) * 0.05F));
            entity.setOnGround(false);
            entity.velocityDirty = true;
            entity.playSound(this.flopSound, 1.0F, (random.nextFloat() - random.nextFloat()) * 0.2F + 1.0F);
        }
    }
}
