package com.jordi.trikivalscreatures.entity.core.capability;

import com.jordi.trikivalscreatures.entity.core.CreatureHost;
import com.jordi.trikivalscreatures.entity.core.trait.BucketableTrait;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.NbtComponent;
import net.minecraft.entity.Bucketable;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.sound.SoundEvent;

/**
 * Vanilla detects bucketable mobs with {@code instanceof Bucketable}, so the creature class has to
 * implement it. This interface implements every Bucketable method by forwarding to the
 * {@link BucketableTrait}: the creature just adds {@code implements BucketableCreature}.
 * <p>
 * Every trait can store data in the bucket through {@code writeToBucket / readFromBucket}.
 */
public interface BucketableCreature extends Bucketable, CreatureHost {

    @SuppressWarnings("rawtypes")
    private BucketableTrait bucketTrait() {
        return this.traits().get(BucketableTrait.class);
    }

    @Override
    default boolean isFromBucket() {
        return this.bucketTrait().isFromBucket();
    }

    @Override
    default void setFromBucket(boolean fromBucket) {
        this.bucketTrait().setFromBucket(fromBucket);
    }

    @Override
    default void copyDataToStack(ItemStack stack) {
        Bucketable.copyDataToStack((MobEntity) this, stack);
        NbtComponent.set(DataComponentTypes.BUCKET_ENTITY_DATA, stack, nbt -> this.traits().writeToBucket(nbt));
    }

    @Override
    default void copyDataFromNbt(NbtCompound nbt) {
        Bucketable.copyDataFromNbt((MobEntity) this, nbt);
        this.traits().readFromBucket(nbt);
    }

    @Override
    default ItemStack getBucketItem() {
        return this.bucketTrait().createBucketItem();
    }

    @Override
    default SoundEvent getBucketFillSound() {
        return this.bucketTrait().getFillSound();
    }
}
