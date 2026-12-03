package com.jordi.trikivalscreatures.entity.core.trait;

import com.jordi.trikivalscreatures.entity.core.CreatureHost;
import com.jordi.trikivalscreatures.entity.core.CreatureTrait;
import com.jordi.trikivalscreatures.entity.core.TraitSpec;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.attribute.EntityAttributeInstance;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.storage.ReadView;
import net.minecraft.storage.WriteView;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.ServerWorldAccess;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Every entity gets its own adult size, rolled from weighted size bands, applied through the
 * SCALE attribute. Babies use a fixed baby size and grow into their adult size.
 * Children inherit a size between both parents. Saved to NBT and into buckets.
 */
public final class RandomSizeTrait<E extends MobEntity> implements CreatureTrait<E> {

    public record Band(int weight, float minLength, float maxLength) {}

    /** Configuration of the sizes. Lengths are in blocks; scale = length / modelLength. */
    public static final class Sizes {
        private final float modelLength;
        private float minLength;
        private float maxLength;
        private float babyLength;
        private final List<Band> bands = new ArrayList<>();
        private float inheritanceJitter = 0.1f;
        private String nbtKey = "AdultScale";

        private Sizes(float modelLength) {
            this.modelLength = modelLength;
            this.minLength = modelLength;
            this.maxLength = modelLength;
            this.babyLength = modelLength * 0.5f;
        }

        public Sizes lengthRange(float minLength, float maxLength) {
            this.minLength = minLength;
            this.maxLength = maxLength;
            return this;
        }

        public Sizes babyLength(float babyLength) {
            this.babyLength = babyLength;
            return this;
        }

        /** A weighted band of adult lengths. Without bands the length is uniform in the range. */
        public Sizes band(int weight, float minLength, float maxLength) {
            this.bands.add(new Band(weight, minLength, maxLength));
            return this;
        }

        /** Random +- spread (in scale units) added to a child's inherited size. */
        public Sizes inheritanceJitter(float jitter) {
            this.inheritanceJitter = jitter;
            return this;
        }

        public Sizes nbtKey(String nbtKey) {
            this.nbtKey = nbtKey;
            return this;
        }

        public float modelLength() { return this.modelLength; }
        public float minScale() { return this.minLength / this.modelLength; }
        public float maxScale() { return this.maxLength / this.modelLength; }
        public float babyScale() { return this.babyLength / this.modelLength; }

        public float clamp(float scale) {
            return MathHelper.clamp(scale, this.minScale(), this.maxScale());
        }

        public <E extends MobEntity> TraitSpec<E> spec() {
            Sizes sizes = this;
            return entity -> new RandomSizeTrait<>(sizes);
        }

        private float rollScale(Random random) {
            if (this.bands.isEmpty()) {
                return this.clamp(MathHelper.nextBetween(random, this.minLength, this.maxLength) / this.modelLength);
            }
            int total = 0;
            for (Band band : this.bands) total += band.weight();
            int roll = random.nextInt(Math.max(total, 1));
            Band chosen = this.bands.get(this.bands.size() - 1);
            for (Band band : this.bands) {
                if (roll < band.weight()) {
                    chosen = band;
                    break;
                }
                roll -= band.weight();
            }
            return this.clamp(MathHelper.nextBetween(random, chosen.minLength(), chosen.maxLength()) / this.modelLength);
        }
    }

    public static Sizes sizes(float modelLengthBlocks) {
        return new Sizes(modelLengthBlocks);
    }

    private final Sizes sizes;
    private float adultScale;

    private RandomSizeTrait(Sizes sizes) {
        this.sizes = sizes;
        this.adultScale = sizes.minScale();
    }

    public float getAdultScale() {
        return this.adultScale;
    }

    public void setAdultScale(float scale) {
        this.adultScale = this.sizes.clamp(scale);
    }

    /** Length in blocks once it is an adult. */
    public float getAdultLength() {
        return this.adultScale * this.sizes.modelLength();
    }

    public void applyScale(E entity) {
        setBodyScale(entity, entity.isBaby() ? this.sizes.babyScale() : this.adultScale);
    }

    private static void setBodyScale(MobEntity entity, float scale) {
        EntityAttributeInstance scaleAttr = entity.getAttributeInstance(EntityAttributes.SCALE);
        if (scaleAttr != null) {
            scaleAttr.setBaseValue(scale);
        }
    }

    @Override
    public void onInitialize(E entity, ServerWorldAccess world, SpawnReason reason) {
        this.adultScale = this.sizes.rollScale(world.getRandom());
        this.applyScale(entity);
    }

    @Override
    public void write(E entity, WriteView view) {
        view.putFloat(this.sizes.nbtKey, this.adultScale);
    }

    @Override
    public void read(E entity, ReadView view) {
        this.adultScale = this.sizes.clamp(view.getFloat(this.sizes.nbtKey, this.sizes.minScale()));
    }

    @Override
    public void afterLoad(E entity) {
        this.applyScale(entity);
    }

    @Override
    public void writeToBucket(E entity, NbtCompound nbt) {
        nbt.putFloat(this.sizes.nbtKey, this.adultScale);
    }

    // Empty buckets (creative tab, /give) keep the random size picked when spawning
    @Override
    public void readFromBucket(E entity, NbtCompound nbt) {
        if (nbt.contains(this.sizes.nbtKey)) {
            this.adultScale = this.sizes.clamp(nbt.getFloat(this.sizes.nbtKey, this.adultScale));
        }
        this.applyScale(entity);
    }

    @Override
    public void onGrowUp(E entity) {
        this.applyScale(entity);
    }

    @Override
    public void onChildCreated(E parent, @Nullable E mate, E child) {
        RandomSizeTrait<?> childTrait = CreatureHost.traitOf(child, RandomSizeTrait.class);
        if (childTrait == null) return;

        float scale = this.adultScale;
        RandomSizeTrait<?> mateTrait = CreatureHost.traitOf(mate, RandomSizeTrait.class);
        if (mateTrait != null) {
            // Size somewhere between both parents, with a little variation
            Random random = parent.getRandom();
            scale = MathHelper.lerp(random.nextFloat(), this.adultScale, mateTrait.adultScale)
                    + (random.nextFloat() - 0.5F) * this.sizes.inheritanceJitter;
        }
        childTrait.setAdultScale(scale);
        setBodyScale(child, this.sizes.babyScale());
    }

    // Babies don't use the vanilla 0.5 multiplier: the SCALE attribute already holds the baby size
    @Override
    public @Nullable Float scaleFactor(E entity) {
        return 1.0F;
    }
}
