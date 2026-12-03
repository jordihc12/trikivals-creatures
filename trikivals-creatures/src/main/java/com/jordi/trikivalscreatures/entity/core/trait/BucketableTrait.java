package com.jordi.trikivalscreatures.entity.core.trait;

import com.jordi.trikivalscreatures.entity.core.CreatureTrait;
import com.jordi.trikivalscreatures.entity.core.TraitSpec;
import com.jordi.trikivalscreatures.entity.core.capability.BucketableCreature;
import net.minecraft.entity.Bucketable;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.passive.PassiveEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.sound.SoundEvent;
import net.minecraft.storage.ReadView;
import net.minecraft.storage.WriteView;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;

import java.util.Optional;
import java.util.function.Supplier;

/**
 * Can be caught with a water bucket (like fish and axolotls). Creatures caught or released from a
 * bucket never despawn. The entity class must also {@code implements BucketableCreature}.
 * Babies keep their age inside the bucket; other traits add their own data.
 */
public final class BucketableTrait<E extends MobEntity & BucketableCreature> implements CreatureTrait<E> {
    private final E entity;
    private final TrackedData<Boolean> key;
    private final Supplier<ItemStack> bucketItem;
    private final SoundEvent fillSound;

    private BucketableTrait(E entity, TrackedData<Boolean> key, Supplier<ItemStack> bucketItem, SoundEvent fillSound) {
        this.entity = entity;
        this.key = key;
        this.bucketItem = bucketItem;
        this.fillSound = fillSound;
    }

    /**
     * @param key        synced key declared by the entity class (BOOLEAN)
     * @param bucketItem the filled bucket, e.g. {@code () -> new ItemStack(ModItems.DRACOPEZ_BUCKET)}
     *                   (a supplier because items are registered after entities)
     */
    public static <E extends MobEntity & BucketableCreature> TraitSpec<E> spec(TrackedData<Boolean> key,
                                                                                Supplier<ItemStack> bucketItem,
                                                                                SoundEvent fillSound) {
        return new TraitSpec<E>() {
            @Override
            public CreatureTrait<E> create(E entity) {
                return new BucketableTrait<>(entity, key, bucketItem, fillSound);
            }

            @Override
            public void initDataTracker(DataTracker.Builder builder) {
                builder.add(key, false);
            }
        };
    }

    public boolean isFromBucket() {
        return this.entity.getDataTracker().get(this.key);
    }

    public void setFromBucket(boolean fromBucket) {
        this.entity.getDataTracker().set(this.key, fromBucket);
    }

    public ItemStack createBucketItem() {
        return this.bucketItem.get();
    }

    public SoundEvent getFillSound() {
        return this.fillSound;
    }

    @Override
    public Optional<ActionResult> interact(E entity, PlayerEntity player, Hand hand) {
        return Bucketable.tryBucket(player, hand, entity);
    }

    @Override
    public void write(E entity, WriteView view) {
        view.putBoolean("FromBucket", this.isFromBucket());
    }

    @Override
    public void read(E entity, ReadView view) {
        this.setFromBucket(view.getBoolean("FromBucket", false));
    }

    @Override
    public boolean preventsDespawn(E entity) {
        return this.isFromBucket();
    }

    @Override
    public void writeToBucket(E entity, NbtCompound nbt) {
        if (entity instanceof PassiveEntity passive) {
            nbt.putInt("Age", passive.getBreedingAge());
        }
    }

    @Override
    public void readFromBucket(E entity, NbtCompound nbt) {
        if (entity instanceof PassiveEntity passive && nbt.contains("Age")) {
            passive.setBreedingAge(nbt.getInt("Age", 0));
        }
    }
}
