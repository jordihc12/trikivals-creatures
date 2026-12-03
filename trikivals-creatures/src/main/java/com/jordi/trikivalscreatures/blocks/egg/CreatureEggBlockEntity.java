package com.jordi.trikivalscreatures.blocks.egg;

import com.jordi.trikivalscreatures.blocks.ModBlockEntities;
import net.minecraft.block.BlockState;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.storage.ReadView;
import net.minecraft.storage.WriteView;
import net.minecraft.util.math.BlockPos;

import java.util.ArrayList;
import java.util.List;

/**
 * Keeps the babies waiting inside the eggs of a {@link CreatureEggBlock}: one saved entity per egg,
 * made when the parents bred (so they already inherited variant, size, ...).
 * Eggs added by hand (egg items) have no saved baby: they hatch as fresh babies.
 */
public class CreatureEggBlockEntity extends BlockEntity {
    private static final String BABIES_KEY = "Babies";

    private final List<NbtCompound> babies = new ArrayList<>();

    public CreatureEggBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.CREATURE_EGG, pos, state);
    }

    /** Saved babies, in egg order (may be fewer than the eggs of the block). */
    public List<NbtCompound> getBabies() {
        return List.copyOf(this.babies);
    }

    public void setBabies(List<NbtCompound> babies) {
        this.babies.clear();
        for (NbtCompound baby : babies) {
            this.babies.add(baby.copy());
        }
        this.markDirty();
    }

    @Override
    protected void writeData(WriteView view) {
        super.writeData(view);
        if (this.babies.isEmpty()) return;
        WriteView.ListAppender<NbtCompound> list = view.getListAppender(BABIES_KEY, NbtCompound.CODEC);
        this.babies.forEach(list::add);
    }

    @Override
    protected void readData(ReadView view) {
        super.readData(view);
        this.babies.clear();
        view.getTypedListView(BABIES_KEY, NbtCompound.CODEC).stream().forEach(this.babies::add);
    }
}
