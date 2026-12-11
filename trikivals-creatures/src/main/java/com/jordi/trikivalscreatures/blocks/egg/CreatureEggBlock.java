package com.jordi.trikivalscreatures.blocks.egg;

import net.minecraft.block.Block;
import net.minecraft.block.BlockEntityProvider;
import net.minecraft.block.BlockState;
import net.minecraft.block.ShapeContext;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.LoadedEntityProcessor;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.passive.PassiveEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.Registries;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.state.StateManager;
import net.minecraft.state.property.IntProperty;
import net.minecraft.state.property.Properties;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.random.Random;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.BlockView;
import net.minecraft.world.World;
import net.minecraft.world.WorldEvents;
import net.minecraft.world.WorldView;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Reusable egg block for creatures (1 to 4 eggs, cracks in 2 stages, then hatches).
 * <ul>
 *     <li>Eggs laid by an {@code EggLayingTrait} carry their babies (with everything they inherited)
 *     in a {@link CreatureEggBlockEntity}. Eggs added by hand hatch as fresh babies
 *     ({@link #createFallbackBaby}).</li>
 *     <li>Only hatches while the block below allows it ({@link #canIncubateOn}); otherwise it waits.</li>
 *     <li>Breaking it removes one egg at a time.</li>
 * </ul>
 * Subclasses can add block state properties (e.g. a variant) and override the hooks.
 * Remember to add every egg block to {@code ModBlockEntities.CREATURE_EGG}.
 * <p>
 * The egg item must be registered with the same id as the block.
 */
public class CreatureEggBlock extends Block implements BlockEntityProvider {
    public static final IntProperty EGGS = Properties.EGGS;
    public static final IntProperty HATCH = Properties.HATCH;
    public static final int MAX_EGGS = 4;
    public static final int MAX_HATCH = 2;

    private static final VoxelShape SMALL_SHAPE = Block.createCuboidShape(3.0, 0.0, 3.0, 12.0, 7.0, 12.0);
    private static final VoxelShape LARGE_SHAPE = Block.createCuboidShape(1.0, 0.0, 1.0, 15.0, 7.0, 15.0);

    private final Supplier<? extends EntityType<?>> hatchling;
    private final int ticksPerStage;

    /**
     * @param hatchling     creature that hatches from eggs without a saved baby
     * @param ticksPerStage time per crack stage (2 cracks, then it hatches on the 3rd)
     */
    public CreatureEggBlock(Settings settings, Supplier<? extends EntityType<?>> hatchling, int ticksPerStage) {
        super(settings);
        this.hatchling = hatchling;
        this.ticksPerStage = ticksPerStage;
        this.setDefaultState(this.stateManager.getDefaultState().with(EGGS, 1).with(HATCH, 0));
    }

    @Override
    protected void appendProperties(StateManager.Builder<Block, BlockState> builder) {
        builder.add(EGGS, HATCH);
    }

    @Override
    protected VoxelShape getOutlineShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
        return state.get(EGGS) > 1 ? LARGE_SHAPE : SMALL_SHAPE;
    }

    @Override
    public BlockEntity createBlockEntity(BlockPos pos, BlockState state) {
        return new CreatureEggBlockEntity(pos, state);
    }

    //region HOOKS (override in subclasses)
    /** True if eggs on top of {@code ground} incubate. Default: any block with a solid top. */
    public boolean canIncubateOn(BlockView world, BlockPos ground) {
        return world.getBlockState(ground).isSideSolidFullSquare(world, ground, Direction.UP);
    }

    /** Block state for eggs laid by this creature (e.g. its variant). Default: unchanged. */
    public BlockState getStateForLayer(BlockState state, LivingEntity layer) {
        return state;
    }

    /** Baby for an egg without a saved one (eggs placed by hand). */
    protected @Nullable Entity createFallbackBaby(ServerWorld world, BlockState state) {
        Entity baby = this.hatchling.get().create(world, SpawnReason.BREEDING);
        if (baby instanceof PassiveEntity passive) {
            passive.setBaby(true);
        }
        return baby;
    }

    /** Item stack of these eggs (drops, pick block, eggs dropped by a creature that gave up). */
    public ItemStack getEggStack(BlockState state, int count) {
        return new ItemStack(this.getEggItem(), count);
    }

    /** True if this stack can be added to the eggs at this block. */
    protected boolean canAddEgg(ItemStack stack, BlockState state) {
        return stack.isOf(this.getEggItem());
    }
    //endregion

    protected Item getEggItem() {
        return Registries.ITEM.get(Registries.BLOCK.getId(this));
    }

    //region HATCHING
    @Override
    protected void onBlockAdded(BlockState state, World world, BlockPos pos, BlockState oldState, boolean notify) {
        if (oldState.isOf(this)) return; // only more/less eggs: the hatch timer keeps running
        if (this.canIncubateOn(world, pos.down())) {
            world.syncWorldEvent(WorldEvents.TURTLE_EGG_PLACED, pos, 0);
        }
        world.scheduleBlockTick(pos, this, this.ticksPerStage);
    }

    @Override
    protected void scheduledTick(BlockState state, ServerWorld world, BlockPos pos, Random random) {
        if (!this.canIncubateOn(world, pos.down())) {
            world.scheduleBlockTick(pos, this, this.ticksPerStage); // waits until it is on a valid block
            return;
        }

        int hatch = state.get(HATCH);
        if (hatch < MAX_HATCH) {
            world.playSound(null, pos, SoundEvents.BLOCK_SNIFFER_EGG_CRACK, SoundCategory.BLOCKS, 0.7F, 0.9F + random.nextFloat() * 0.2F);
            world.setBlockState(pos, state.with(HATCH, hatch + 1), Block.NOTIFY_LISTENERS);
            world.scheduleBlockTick(pos, this, this.ticksPerStage);
        } else {
            this.hatch(world, pos, state, random);
        }
    }

    protected void hatch(ServerWorld world, BlockPos pos, BlockState state, Random random) {
        world.playSound(null, pos, SoundEvents.BLOCK_SNIFFER_EGG_HATCH, SoundCategory.BLOCKS, 0.7F, 0.9F + random.nextFloat() * 0.2F);
        List<NbtCompound> babies = world.getBlockEntity(pos) instanceof CreatureEggBlockEntity eggs ? eggs.getBabies() : List.of();
        int count = state.get(EGGS);
        world.breakBlock(pos, false);

        for (int i = 0; i < count; i++) {
            Entity baby = i < babies.size()
                    ? EntityType.loadEntityWithPassengers(babies.get(i), world, SpawnReason.BREEDING, LoadedEntityProcessor.NOOP)
                    : null;
            if (baby == null) {
                baby = this.createFallbackBaby(world, state);
            }
            if (baby != null) {
                baby.refreshPositionAndAngles(pos.getX() + 0.3 + i * 0.15, pos.getY(), pos.getZ() + 0.5,
                        MathHelper.wrapDegrees(random.nextFloat() * 360.0F), 0.0F);
                world.spawnEntity(baby);
            }
        }
    }
    //endregion

    //region ADDING / BREAKING EGGS
    @Override
    protected ActionResult onUseWithItem(ItemStack stack, BlockState state, World world, BlockPos pos, PlayerEntity player,
                                         Hand hand, BlockHitResult hit) {
        int eggs = state.get(EGGS);
        if (eggs >= MAX_EGGS || !this.canAddEgg(stack, state)) {
            return super.onUseWithItem(stack, state, world, pos, player, hand, hit);
        }
        if (!world.isClient()) {
            world.setBlockState(pos, state.with(EGGS, eggs + 1), Block.NOTIFY_ALL);
            world.playSound(null, pos, SoundEvents.BLOCK_SNIFFER_EGG_PLOP, SoundCategory.BLOCKS, 0.7F, 0.9F + world.random.nextFloat() * 0.2F);
            stack.decrementUnlessCreative(1, player);
        }
        return ActionResult.SUCCESS;
    }

    // Breaking the block drops one egg and puts the others back (with their saved babies)
    @Override
    public void afterBreak(World world, PlayerEntity player, BlockPos pos, BlockState state,
                           @Nullable BlockEntity blockEntity, ItemStack tool) {
        super.afterBreak(world, player, pos, state, blockEntity, tool);
        world.playSound(null, pos, SoundEvents.ENTITY_TURTLE_EGG_BREAK, SoundCategory.BLOCKS, 0.7F, 0.9F + world.random.nextFloat() * 0.2F);

        int eggs = state.get(EGGS);
        if (eggs <= 1 || !world.getBlockState(pos).isAir()) return;

        world.setBlockState(pos, state.with(EGGS, eggs - 1), Block.NOTIFY_ALL);
        if (blockEntity instanceof CreatureEggBlockEntity old && world.getBlockEntity(pos) instanceof CreatureEggBlockEntity remaining) {
            List<NbtCompound> babies = new ArrayList<>(old.getBabies());
            if (babies.size() >= eggs) {
                babies.removeLast(); // the broken egg had a saved baby
            }
            remaining.setBabies(babies);
        }
    }

    @Override
    protected ItemStack getPickStack(WorldView world, BlockPos pos, BlockState state, boolean includeData) {
        return this.getEggStack(state, 1);
    }
    //endregion
}
