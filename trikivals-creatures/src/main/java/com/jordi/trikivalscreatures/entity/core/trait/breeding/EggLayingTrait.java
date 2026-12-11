package com.jordi.trikivalscreatures.entity.core.trait.breeding;

import com.jordi.trikivalscreatures.TrikiValsCreatures;
import com.jordi.trikivalscreatures.blocks.egg.CreatureEggBlock;
import com.jordi.trikivalscreatures.blocks.egg.CreatureEggBlockEntity;
import com.jordi.trikivalscreatures.entity.core.CreatureTrait;
import com.jordi.trikivalscreatures.entity.core.TraitSpec;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.passive.AnimalEntity;
import net.minecraft.entity.passive.PassiveEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.storage.NbtWriteView;
import net.minecraft.storage.ReadView;
import net.minecraft.storage.WriteView;
import net.minecraft.util.ErrorReporter;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.WorldView;
import net.minecraft.world.event.GameEvent;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Carries eggs after breeding and lays them on a valid spot (like turtles). Works with
 * {@code BreedingOutcome.layEggs()} and needs the {@code Behaviours.layEggs(speed)} goal.
 * <ul>
 *     <li>The babies are made when the creature breeds (both parents alive, so every trait's
 *     onChildCreated runs) and are stored inside the eggs until they hatch.</li>
 *     <li>While carrying eggs the creature can't go into love mode again.</li>
 *     <li>The spot: an empty block whose ground the egg block accepts ({@link CreatureEggBlock#canIncubateOn}),
 *     so the eggs are always laid where they can hatch.</li>
 * </ul>
 */
public final class EggLayingTrait<E extends AnimalEntity> implements CreatureTrait<E> {
    private static final String EGGS_KEY = "CarriedEggs";
    private static final String CARRY_TICKS_KEY = "EggCarryTicks";

    /** What happens when no spot was found in time (see {@link Builder#giveUpAfter}). */
    public enum GiveUp {
        /** The eggs drop as items (they hatch as fresh babies, without the parents' inheritance). */
        DROP_EGGS,
        /** The eggs are lost. */
        DISCARD
    }

    private final Config config;
    private final List<NbtCompound> eggs = new ArrayList<>(); // one saved baby per egg; empty = not carrying
    private int carryTicks;
    private boolean hasLayGoal;

    private EggLayingTrait(Config config) {
        this.config = config;
    }

    //region BUILDER
    /** @param eggBlock the {@link CreatureEggBlock} to lay, e.g. {@code () -> ModBlocks.PEJELAGARTO_EGG} */
    public static <E extends AnimalEntity> Builder<E> builder(Supplier<? extends Block> eggBlock) {
        return new Builder<>(eggBlock);
    }

    private record Config(Supplier<? extends Block> eggBlock, int minEggs, int maxEggs, int layingTicks,
                          int searchRange, int giveUpTicks, GiveUp giveUp, SoundEvent laySound) {}

    public static final class Builder<E extends AnimalEntity> {
        private final Supplier<? extends Block> eggBlock;
        private int minEggs = 1;
        private int maxEggs = 1;
        private int layingTicks = 40;
        private int searchRange = 12;
        private int giveUpTicks = -1;
        private GiveUp giveUp = GiveUp.DROP_EGGS;
        private SoundEvent laySound = SoundEvents.ENTITY_TURTLE_LAY_EGG;

        private Builder(Supplier<? extends Block> eggBlock) {
            this.eggBlock = eggBlock;
        }

        /** Eggs per breeding (1 to 4, the egg block holds at most 4). Default: 1. */
        public Builder<E> eggs(int min, int max) {
            this.minEggs = MathHelper.clamp(min, 1, CreatureEggBlock.MAX_EGGS);
            this.maxEggs = MathHelper.clamp(max, this.minEggs, CreatureEggBlock.MAX_EGGS);
            return this;
        }

        /** Time spent on the spot before the eggs appear (turtles: 200). Default: 40 (2 s). */
        public Builder<E> layingTicks(int ticks) {
            this.layingTicks = Math.max(1, ticks);
            return this;
        }

        /** How far it looks for a spot (blocks). Default: 12. */
        public Builder<E> searchRange(int blocks) {
            this.searchRange = Math.max(1, blocks);
            return this;
        }

        /** Without a spot after this time, the eggs are dropped or lost. Default: keeps looking forever. */
        public Builder<E> giveUpAfter(int ticks, GiveUp action) {
            this.giveUpTicks = ticks;
            this.giveUp = action;
            return this;
        }

        public Builder<E> laySound(SoundEvent sound) {
            this.laySound = sound;
            return this;
        }

        public TraitSpec<E> spec() {
            Config config = new Config(this.eggBlock, this.minEggs, this.maxEggs, this.layingTicks,
                    this.searchRange, this.giveUpTicks, this.giveUp, this.laySound);
            return entity -> new EggLayingTrait<>(config);
        }
    }
    //endregion

    //region STATE
    public boolean isCarryingEggs() {
        return !this.eggs.isEmpty();
    }

    public int getCarriedEggCount() {
        return this.eggs.size();
    }

    public int getLayingTicks() {
        return this.config.layingTicks;
    }

    public int getSearchRange() {
        return this.config.searchRange;
    }

    /** Called by the lay egg goal, so {@link #validate} knows the eggs can actually be laid. */
    public void markHasLayGoal() {
        this.hasLayGoal = true;
    }

    private CreatureEggBlock eggBlock() {
        return (CreatureEggBlock) this.config.eggBlock.get();
    }
    //endregion

    //region HOOKS
    @Override
    public void validate(E entity) {
        String name = EntityType.getId(entity.getType()).toString();
        if (!(this.config.eggBlock.get() instanceof CreatureEggBlock)) {
            throw new IllegalStateException(name + "'s EggLayingTrait needs a CreatureEggBlock as egg block.");
        }
        if (!this.hasLayGoal) {
            throw new IllegalStateException(name + " has an EggLayingTrait but no Behaviours.layEggs(...) behaviour,"
                    + " so it could never lay its eggs. Add it to the creature definition.");
        }
    }

    @Override
    public void tick(E entity) {
        if (!this.isCarryingEggs() || !(entity.getEntityWorld() instanceof ServerWorld world)) return;

        this.carryTicks++;
        if (this.config.giveUpTicks > 0 && this.carryTicks >= this.config.giveUpTicks) {
            if (this.config.giveUp == GiveUp.DROP_EGGS) {
                BlockState state = this.eggBlock().getStateForLayer(this.eggBlock().getDefaultState(), entity);
                entity.dropStack(world, this.eggBlock().getEggStack(state, this.eggs.size()));
            }
            this.clear();
        }
    }

    @Override
    public void write(E entity, WriteView view) {
        if (!this.isCarryingEggs()) return;
        WriteView.ListAppender<NbtCompound> list = view.getListAppender(EGGS_KEY, NbtCompound.CODEC);
        this.eggs.forEach(list::add);
        view.putInt(CARRY_TICKS_KEY, this.carryTicks);
    }

    @Override
    public void read(E entity, ReadView view) {
        this.eggs.clear();
        view.getTypedListView(EGGS_KEY, NbtCompound.CODEC).stream().forEach(this.eggs::add);
        this.carryTicks = view.getInt(CARRY_TICKS_KEY, 0);
    }
    //endregion

    //region EGGS
    /** Makes the babies now (inheritance from both parents) and keeps them until the eggs are laid. */
    public void conceive(ServerWorld world, E parent, AnimalEntity partner) {
        int count = MathHelper.nextBetween(parent.getRandom(), this.config.minEggs, this.config.maxEggs);
        for (int i = 0; i < count; i++) {
            PassiveEntity baby = BreedableTrait.createBaby(world, parent, partner, parent.getType());
            NbtCompound saved = baby != null ? save(world, baby) : null;
            if (saved != null) {
                this.eggs.add(saved);
            }
        }
        this.carryTicks = 0;
    }

    /** True if the eggs can be laid on top of {@code ground}. */
    public boolean canNestOn(WorldView world, BlockPos ground) {
        return world.getBlockState(ground.up()).isAir() && this.eggBlock().canIncubateOn(world, ground);
    }

    /** Places the eggs at {@code pos} (the block above the ground). Returns false if the spot isn't valid anymore. */
    public boolean layEggs(ServerWorld world, E entity, BlockPos pos) {
        if (!this.isCarryingEggs() || !this.canNestOn(world, pos.down())) {
            return false;
        }

        CreatureEggBlock block = this.eggBlock();
        BlockState state = block.getStateForLayer(block.getDefaultState(), entity)
                .with(CreatureEggBlock.EGGS, Math.min(this.eggs.size(), CreatureEggBlock.MAX_EGGS));
        world.setBlockState(pos, state, Block.NOTIFY_ALL);
        if (world.getBlockEntity(pos) instanceof CreatureEggBlockEntity eggs) {
            eggs.setBabies(this.eggs);
        }
        world.emitGameEvent(GameEvent.BLOCK_PLACE, pos, GameEvent.Emitter.of(entity, state));
        world.playSound(null, pos, this.config.laySound, SoundCategory.BLOCKS, 0.3F, 0.9F + world.random.nextFloat() * 0.2F);
        this.clear();
        return true;
    }

    private void clear() {
        this.eggs.clear();
        this.carryTicks = 0;
    }

    /** The baby as NBT (without its UUID, so every hatchling gets a fresh one). */
    private static @Nullable NbtCompound save(ServerWorld world, PassiveEntity baby) {
        try (ErrorReporter.Logging logging = new ErrorReporter.Logging(TrikiValsCreatures.LOGGER)) {
            NbtWriteView view = NbtWriteView.create(logging, world.getRegistryManager());
            if (!baby.saveSelfData(view)) {
                return null;
            }
            NbtCompound nbt = view.getNbt();
            nbt.remove("UUID");
            return nbt;
        }
    }
    //endregion
}
