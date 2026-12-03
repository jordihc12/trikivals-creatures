package com.jordi.trikivalscreatures.entity.core.trait;

import com.jordi.trikivalscreatures.entity.core.CreatureHost;
import com.jordi.trikivalscreatures.entity.core.CreatureTrait;
import com.jordi.trikivalscreatures.entity.core.TraitSpec;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.DyeItem;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundEvents;
import net.minecraft.storage.ReadView;
import net.minecraft.storage.WriteView;
import net.minecraft.util.ActionResult;
import net.minecraft.util.DyeColor;
import net.minecraft.util.Hand;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.ServerWorldAccess;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;
import java.util.function.Function;

/**
 * A part of the creature that can be dyed like sheep wool (right click with a dye).
 * Gets a natural colour when it spawns, children mix their parents' colours.
 * Saved to NBT and into buckets. Read the colour from the renderer with {@link #getColor()}.
 */
public final class DyeableTrait<E extends MobEntity> implements CreatureTrait<E> {
    private final E entity;
    private final TrackedData<Integer> key;
    private final String nbtKey;
    private final Function<Random, DyeColor> naturalColor;

    private DyeableTrait(E entity, TrackedData<Integer> key, String nbtKey, Function<Random, DyeColor> naturalColor) {
        this.entity = entity;
        this.key = key;
        this.nbtKey = nbtKey;
        this.naturalColor = naturalColor;
    }

    /**
     * @param key          synced key declared by the entity class (INTEGER)
     * @param nbtKey       name used in saves and buckets, e.g. "FinColor"
     * @param naturalColor colour picked when the creature spawns naturally
     */
    public static <E extends MobEntity> TraitSpec<E> spec(TrackedData<Integer> key, String nbtKey,
                                                          Function<Random, DyeColor> naturalColor) {
        return new TraitSpec<E>() {
            @Override
            public CreatureTrait<E> create(E entity) {
                return new DyeableTrait<>(entity, key, nbtKey, naturalColor);
            }

            @Override
            public void initDataTracker(DataTracker.Builder builder) {
                builder.add(key, DyeColor.WHITE.getIndex());
            }
        };
    }

    public DyeColor getColor() {
        return DyeColor.byIndex(this.entity.getDataTracker().get(this.key));
    }

    public void setColor(DyeColor color) {
        this.entity.getDataTracker().set(this.key, color.getIndex());
    }

    @Override
    public void onInitialize(E entity, ServerWorldAccess world, SpawnReason reason) {
        this.setColor(this.naturalColor.apply(world.getRandom()));
    }

    @Override
    public Optional<ActionResult> interact(E entity, PlayerEntity player, Hand hand) {
        ItemStack itemStack = player.getStackInHand(hand);
        if (itemStack.getItem() instanceof DyeItem dyeItem) {
            DyeColor color = dyeItem.getColor();
            if (entity.isAlive() && color != this.getColor()) {
                if (!entity.getEntityWorld().isClient()) {
                    this.setColor(color);
                    itemStack.decrementUnlessCreative(1, player);
                    entity.getEntityWorld().playSoundFromEntity(null, entity, SoundEvents.ITEM_DYE_USE,
                            player.getSoundCategory(), 1.0F, 1.0F);
                }
                return Optional.of(ActionResult.SUCCESS);
            }
        }
        return Optional.empty();
    }

    @Override
    public void write(E entity, WriteView view) {
        view.putInt(this.nbtKey, this.getColor().getIndex());
    }

    @Override
    public void read(E entity, ReadView view) {
        this.setColor(DyeColor.byIndex(view.getInt(this.nbtKey, DyeColor.WHITE.getIndex())));
    }

    @Override
    public void writeToBucket(E entity, NbtCompound nbt) {
        nbt.putInt(this.nbtKey, this.getColor().getIndex());
    }

    // Empty buckets (creative tab, /give) keep the random colour picked when spawning
    @Override
    public void readFromBucket(E entity, NbtCompound nbt) {
        if (nbt.contains(this.nbtKey)) {
            this.setColor(DyeColor.byIndex(nbt.getInt(this.nbtKey, DyeColor.WHITE.getIndex())));
        }
    }

    @Override
    public void onChildCreated(E parent, @Nullable E mate, E child) {
        DyeableTrait<?> childTrait = CreatureHost.traitOf(child, DyeableTrait.class);
        if (childTrait == null) return;

        DyeColor color = this.getColor();
        DyeableTrait<?> mateTrait = CreatureHost.traitOf(mate, DyeableTrait.class);
        if (mateTrait != null && parent.getEntityWorld() instanceof ServerWorld world) {
            // Colours are mixed like sheep wool
            color = DyeColor.mixColors(world, this.getColor(), mateTrait.getColor());
        }
        childTrait.setColor(color);
    }
}
