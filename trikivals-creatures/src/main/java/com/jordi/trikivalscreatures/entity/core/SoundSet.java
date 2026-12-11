package com.jordi.trikivalscreatures.entity.core;

import net.minecraft.entity.mob.MobEntity;
import net.minecraft.sound.SoundEvent;
import org.jetbrains.annotations.Nullable;

import java.util.function.Function;

/**
 * The sounds of a creature. Each sound is either fixed or computed from the entity
 * (per variant, easter eggs, ...). Sounds left unset keep the vanilla behaviour.
 */
public final class SoundSet<E extends MobEntity> {
    private final @Nullable Function<E, SoundEvent> ambient;
    private final @Nullable Function<E, SoundEvent> hurt;
    private final @Nullable Function<E, SoundEvent> death;
    private final @Nullable Function<E, SoundEvent> swim;
    private final @Nullable Function<E, SoundEvent> attack;

    private SoundSet(Builder<E> b) {
        this.ambient = b.ambient;
        this.hurt = b.hurt;
        this.death = b.death;
        this.swim = b.swim;
        this.attack = b.attack;
    }

    public static <E extends MobEntity> Builder<E> builder() {
        return new Builder<>();
    }

    public boolean hasAmbient() { return this.ambient != null; }
    public boolean hasHurt() { return this.hurt != null; }
    public boolean hasDeath() { return this.death != null; }
    public boolean hasSwim() { return this.swim != null; }
    public boolean hasAttack() { return this.attack != null; }

    public @Nullable SoundEvent ambient(MobEntity entity) { return resolve(this.ambient, entity); }
    public @Nullable SoundEvent hurt(MobEntity entity) { return resolve(this.hurt, entity); }
    public @Nullable SoundEvent death(MobEntity entity) { return resolve(this.death, entity); }
    public @Nullable SoundEvent swim(MobEntity entity) { return resolve(this.swim, entity); }
    public @Nullable SoundEvent attack(MobEntity entity) { return resolve(this.attack, entity); }

    @SuppressWarnings("unchecked")
    private @Nullable SoundEvent resolve(@Nullable Function<E, SoundEvent> sound, MobEntity entity) {
        return sound == null ? null : sound.apply((E) entity);
    }

    public static final class Builder<E extends MobEntity> {
        private @Nullable Function<E, SoundEvent> ambient;
        private @Nullable Function<E, SoundEvent> hurt;
        private @Nullable Function<E, SoundEvent> death;
        private @Nullable Function<E, SoundEvent> swim;
        private @Nullable Function<E, SoundEvent> attack;

        private Builder() {}

        public Builder<E> ambient(SoundEvent sound) { this.ambient = e -> sound; return this; }
        public Builder<E> ambient(Function<E, SoundEvent> sound) { this.ambient = sound; return this; }

        public Builder<E> hurt(SoundEvent sound) { this.hurt = e -> sound; return this; }
        public Builder<E> hurt(Function<E, SoundEvent> sound) { this.hurt = sound; return this; }

        public Builder<E> death(SoundEvent sound) { this.death = e -> sound; return this; }
        public Builder<E> death(Function<E, SoundEvent> sound) { this.death = sound; return this; }

        public Builder<E> swim(SoundEvent sound) { this.swim = e -> sound; return this; }
        public Builder<E> swim(Function<E, SoundEvent> sound) { this.swim = sound; return this; }

        public Builder<E> attack(SoundEvent sound) { this.attack = e -> sound; return this; }
        public Builder<E> attack(Function<E, SoundEvent> sound) { this.attack = sound; return this; }

        public SoundSet<E> build() {
            return new SoundSet<>(this);
        }
    }
}
