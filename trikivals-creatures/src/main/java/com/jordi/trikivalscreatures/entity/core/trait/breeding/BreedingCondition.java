package com.jordi.trikivalscreatures.entity.core.trait.breeding;

import net.minecraft.entity.passive.AbstractHorseEntity;
import net.minecraft.entity.passive.AnimalEntity;
import net.minecraft.entity.passive.TameableEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;

import java.util.function.BiPredicate;

/**
 * An extra rule for breeding, added with {@code BreedableTrait.Builder#condition}. Every condition
 * must pass (they are combined with AND). Without conditions only the breeding item is checked.
 * <p>
 * A condition is checked at two moments; override the one(s) you need:
 * <ul>
 *     <li>{@link #canEnterLove}: a player feeds the breeding item. False = it doesn't go into love mode.</li>
 *     <li>{@link #canMateWith}: two creatures in love look for each other. False = they ignore each other.
 *     Both creatures check their own conditions, so both sides must agree.</li>
 * </ul>
 */
public interface BreedingCondition<E extends AnimalEntity> {

    default boolean canEnterLove(E entity, PlayerEntity player, ItemStack stack) {
        return true;
    }

    default boolean canMateWith(E entity, AnimalEntity partner) {
        return true;
    }

    //region READY-MADE CONDITIONS
    /** Only tamed creatures breed (tameable creatures and horse-like creatures). */
    static <E extends AnimalEntity> BreedingCondition<E> tamed() {
        return new BreedingCondition<>() {
            @Override
            public boolean canEnterLove(E entity, PlayerEntity player, ItemStack stack) {
                return isTamed(entity);
            }

            @Override
            public boolean canMateWith(E entity, AnimalEntity partner) {
                return isTamed(entity);
            }
        };
    }

    /** Sitting creatures don't mate (like wolves and cats). */
    static <E extends AnimalEntity> BreedingCondition<E> notSitting() {
        return new BreedingCondition<>() {
            @Override
            public boolean canMateWith(E entity, AnimalEntity partner) {
                return !(entity instanceof TameableEntity tameable && tameable.isSitting());
            }
        };
    }

    /** Only with full health (like horses). */
    static <E extends AnimalEntity> BreedingCondition<E> fullHealth() {
        return new BreedingCondition<>() {
            @Override
            public boolean canEnterLove(E entity, PlayerEntity player, ItemStack stack) {
                return entity.getHealth() >= entity.getMaxHealth();
            }

            @Override
            public boolean canMateWith(E entity, AnimalEntity partner) {
                return entity.getHealth() >= entity.getMaxHealth();
            }
        };
    }

    /** Not while being ridden or riding something (like horses). */
    static <E extends AnimalEntity> BreedingCondition<E> notRiding() {
        return new BreedingCondition<>() {
            @Override
            public boolean canMateWith(E entity, AnimalEntity partner) {
                return !entity.hasPassengers() && !entity.hasVehicle();
            }
        };
    }

    /** Custom rule for going into love mode, e.g. {@code (entity, player) -> entity.isOwner(player)}. */
    static <E extends AnimalEntity> BreedingCondition<E> whenFed(BiPredicate<E, PlayerEntity> rule) {
        return new BreedingCondition<>() {
            @Override
            public boolean canEnterLove(E entity, PlayerEntity player, ItemStack stack) {
                return rule.test(entity, player);
            }
        };
    }

    /** Custom rule for choosing a partner. */
    static <E extends AnimalEntity> BreedingCondition<E> whenMating(BiPredicate<E, AnimalEntity> rule) {
        return new BreedingCondition<>() {
            @Override
            public boolean canMateWith(E entity, AnimalEntity partner) {
                return rule.test(entity, partner);
            }
        };
    }
    //endregion

    private static boolean isTamed(AnimalEntity entity) {
        if (entity instanceof TameableEntity tameable) return tameable.isTamed();
        if (entity instanceof AbstractHorseEntity horse) return horse.isTame();
        return true;
    }
}
