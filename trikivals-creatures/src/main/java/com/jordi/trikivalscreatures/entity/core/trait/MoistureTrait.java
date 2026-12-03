package com.jordi.trikivalscreatures.entity.core.trait;

import com.jordi.trikivalscreatures.entity.core.CreatureTrait;
import com.jordi.trikivalscreatures.entity.core.TraitSpec;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.storage.ReadView;
import net.minecraft.storage.WriteView;

/**
 * Amphibian skin moisture: charges while touching water, slowly dries on land.
 * Goals read {@link #isDehydrated()} / {@link #isFullyHydrated()} to send the creature back to
 * the water. Server only, saved to NBT.
 */
public final class MoistureTrait<E extends MobEntity> implements CreatureTrait<E> {
    private final int maxMoisture;
    private final int minMoisture;
    private int moisture = 0;

    private MoistureTrait(int maxMoisture, int minMoisture) {
        this.maxMoisture = maxMoisture;
        this.minMoisture = minMoisture;
    }

    /**
     * @param maxMoisture ticks in water to be fully hydrated (600 = 30 s)
     * @param minMoisture at or below this value the creature is dehydrated (200 = 10 s)
     */
    public static <E extends MobEntity> TraitSpec<E> spec(int maxMoisture, int minMoisture) {
        return entity -> new MoistureTrait<>(maxMoisture, minMoisture);
    }

    public boolean isDehydrated() {
        return this.moisture <= this.minMoisture;
    }

    public boolean isFullyHydrated() {
        return this.moisture >= this.maxMoisture;
    }

    public int getMoisture() {
        return this.moisture;
    }

    @Override
    public void tick(E entity) {
        if (entity.getEntityWorld().isClient()) {
            return;
        }
        if (entity.isTouchingWater()) {
            if (this.moisture < this.maxMoisture) this.moisture++;
        } else if (this.moisture > 0) {
            this.moisture--;
        }
    }

    @Override
    public void write(E entity, WriteView view) {
        view.putInt("Moisture", this.moisture);
    }

    @Override
    public void read(E entity, ReadView view) {
        this.moisture = view.getInt("Moisture", 0);
    }
}
