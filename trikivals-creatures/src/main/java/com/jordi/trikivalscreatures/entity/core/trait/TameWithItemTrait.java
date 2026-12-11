package com.jordi.trikivalscreatures.entity.core.trait;

import com.jordi.trikivalscreatures.entity.core.CreatureTrait;
import com.jordi.trikivalscreatures.entity.core.TraitSpec;
import net.minecraft.entity.EntityStatuses;
import net.minecraft.entity.passive.TameableEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;

import java.util.Optional;
import java.util.function.Predicate;

/**
 * Feed it the right item to tame it, with a 1-in-N chance per item (like wolves with bones).
 * Shows hearts on success and smoke on failure.
 */
public final class TameWithItemTrait<E extends TameableEntity> implements CreatureTrait<E> {
    private final Predicate<ItemStack> item;
    private final int chanceOneIn;

    private TameWithItemTrait(Predicate<ItemStack> item, int chanceOneIn) {
        this.item = item;
        this.chanceOneIn = Math.max(1, chanceOneIn);
    }

    /** @param chanceOneIn 3 = one chance in three per item */
    public static <E extends TameableEntity> TraitSpec<E> spec(Predicate<ItemStack> item, int chanceOneIn) {
        TameWithItemTrait<E> shared = new TameWithItemTrait<>(item, chanceOneIn); // stateless: one for all
        return entity -> shared;
    }

    @Override
    public Optional<ActionResult> interact(E entity, PlayerEntity player, Hand hand) {
        ItemStack itemStack = player.getStackInHand(hand);
        if (entity.isTamed() || entity.getEntityWorld().isClient() || !this.item.test(itemStack)) {
            return Optional.empty();
        }

        itemStack.decrementUnlessCreative(1, player);
        if (entity.getRandom().nextInt(this.chanceOneIn) == 0) {
            entity.setTamedBy(player);
            entity.getNavigation().stop();
            entity.setTarget(null);
            entity.getEntityWorld().sendEntityStatus(entity, EntityStatuses.ADD_POSITIVE_PLAYER_REACTION_PARTICLES);
        } else {
            entity.getEntityWorld().sendEntityStatus(entity, EntityStatuses.ADD_NEGATIVE_PLAYER_REACTION_PARTICLES);
        }
        return Optional.of(ActionResult.SUCCESS_SERVER);
    }
}
