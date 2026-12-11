package com.jordi.trikivalscreatures.entity.core.trait;

import com.jordi.trikivalscreatures.entity.core.CreatureTrait;
import com.jordi.trikivalscreatures.entity.core.TraitSpec;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.projectile.ProjectileEntity;
import net.minecraft.sound.SoundEvent;
import org.jetbrains.annotations.Nullable;

import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Shoots a projectile at its target (spit, quills, ...). Holds the projectile, the ranges and
 * when the creature is allowed to shoot. The entity implements CustomRangedAttackMob by forwarding
 * to this trait, and uses Behaviours.rangedAttack(...) for the goal.
 */
public final class RangedProjectileTrait<E extends MobEntity> implements CreatureTrait<E> {
    private final Config<E> config;

    private RangedProjectileTrait(Config<E> config) {
        this.config = config;
    }

    /** @param projectile creates the projectile at the shooter (position and owner) */
    public static <E extends MobEntity> Config<E> builder(Function<E, ProjectileEntity> projectile) {
        return new Config<>(projectile);
    }

    public static final class Config<E extends MobEntity> {
        private final Function<E, ProjectileEntity> projectile;
        private @Nullable SoundEvent sound;
        private float power = 1.5F;
        private float divergence = 10.0F;
        private int minRange = 4;
        private int maxRange = 40;
        private Predicate<E> canShoot = entity -> true;

        private Config(Function<E, ProjectileEntity> projectile) {
            this.projectile = projectile;
        }

        public Config<E> sound(SoundEvent sound) { this.sound = sound; return this; }

        /** Projectile speed and inaccuracy (vanilla llama spit: 1.5 and 10). */
        public Config<E> velocity(float power, float divergence) {
            this.power = power;
            this.divergence = divergence;
            return this;
        }

        /** Only shoots when the target is between these distances (blocks). */
        public Config<E> range(int minRange, int maxRange) {
            this.minRange = minRange;
            this.maxRange = maxRange;
            return this;
        }

        /** Extra condition, e.g. only one variant can shoot. */
        public Config<E> when(Predicate<E> canShoot) { this.canShoot = canShoot; return this; }

        public TraitSpec<E> spec() {
            RangedProjectileTrait<E> shared = new RangedProjectileTrait<>(this); // stateless: one for all
            return entity -> shared;
        }
    }

    public int getMinRange() { return this.config.minRange; }

    public int getMaxRange() { return this.config.maxRange; }

    public boolean canShoot(E entity) {
        return this.config.canShoot.test(entity);
    }

    public void shoot(E entity, LivingEntity target) {
        ProjectileEntity projectile = this.config.projectile.apply(entity);
        double dx = target.getX() - entity.getX();
        double dy = target.getBodyY(0.3333333333333333) - projectile.getY();
        double dz = target.getZ() - entity.getZ();
        double arc = Math.sqrt(dx * dx + dz * dz) * 0.2F;
        projectile.setVelocity(dx, dy + arc, dz, this.config.power, this.config.divergence);

        if (!entity.isSilent() && this.config.sound != null) {
            entity.getEntityWorld().playSound(
                    null,
                    entity.getX(),
                    entity.getY(),
                    entity.getZ(),
                    this.config.sound,
                    entity.getSoundCategory(),
                    1.0F,
                    1.0F + (entity.getRandom().nextFloat() - entity.getRandom().nextFloat()) * 0.2F);
        }

        entity.getEntityWorld().spawnEntity(projectile);
    }
}
