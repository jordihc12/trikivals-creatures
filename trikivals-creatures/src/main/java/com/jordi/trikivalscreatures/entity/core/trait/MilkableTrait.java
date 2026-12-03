package com.jordi.trikivalscreatures.entity.core.trait;

import com.jordi.trikivalscreatures.entity.core.CreatureTrait;
import com.jordi.trikivalscreatures.entity.core.TraitSpec;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.PotionContentsComponent;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.passive.TameableEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ItemUsage;
import net.minecraft.item.Items;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;
import java.util.function.Function;

/**
 * Right click the creature with an item (a glass bottle by default) to collect a potion of its
 * effect (a splash potion by default): venom, healing fluid, ...
 * The effect is built per use, so it can depend on the variant, age, etc.
 * By default only tamed creatures can be milked.
 */
public final class MilkableTrait<E extends MobEntity> implements CreatureTrait<E> {
    private final Config<E> config;

    private MilkableTrait(Config<E> config) {
        this.config = config;
    }

    /** @param effect the effect stored in the potion for this creature, or null to refuse */
    public static <E extends MobEntity> Config<E> builder(Function<E, StatusEffectInstance> effect) {
        return new Config<>(effect);
    }

    public static final class Config<E extends MobEntity> {
        private final Function<E, StatusEffectInstance> effect;
        private Item item = Items.GLASS_BOTTLE;
        private Item result = Items.SPLASH_POTION;
        private boolean onlyWhenTamed = true;
        private @Nullable SoundEvent sound = SoundEvents.ITEM_BOTTLE_FILL;

        private Config(Function<E, StatusEffectInstance> effect) {
            this.effect = effect;
        }

        /** The item the player right clicks with (consumed). Default: glass bottle. */
        public Config<E> item(Item item) { this.item = item; return this; }

        /** The potion item given back. Default: splash potion. */
        public Config<E> result(Item result) { this.result = result; return this; }

        /** Whether wild creatures can be milked too. Default: only tamed ones. */
        public Config<E> anyone() { this.onlyWhenTamed = false; return this; }

        public Config<E> sound(@Nullable SoundEvent sound) { this.sound = sound; return this; }

        public TraitSpec<E> spec() {
            MilkableTrait<E> shared = new MilkableTrait<>(this); // stateless: one for all
            return entity -> shared;
        }
    }

    @Override
    public Optional<ActionResult> interact(E entity, PlayerEntity player, Hand hand) {
        ItemStack itemStack = player.getStackInHand(hand);
        if (!itemStack.isOf(this.config.item)) {
            return Optional.empty();
        }
        if (this.config.onlyWhenTamed && !(entity instanceof TameableEntity tameable && tameable.isTamed())) {
            return Optional.empty();
        }
        StatusEffectInstance effect = this.config.effect.apply(entity);
        if (effect == null) {
            return Optional.empty();
        }

        if (this.config.sound != null) {
            player.playSound(this.config.sound, 1.0F, 1.0F);
        }

        ItemStack potion = this.config.result.getDefaultStack();
        potion.set(DataComponentTypes.POTION_CONTENTS, PotionContentsComponent.DEFAULT.with(effect));
        player.setStackInHand(hand, ItemUsage.exchangeStack(itemStack, player, potion));
        return Optional.of(ActionResult.SUCCESS);
    }
}
