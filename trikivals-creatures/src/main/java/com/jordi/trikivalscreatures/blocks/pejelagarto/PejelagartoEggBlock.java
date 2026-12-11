package com.jordi.trikivalscreatures.blocks.pejelagarto;

import com.jordi.trikivalscreatures.blocks.egg.CreatureEggBlock;
import com.jordi.trikivalscreatures.entity.ModEntities;
import com.jordi.trikivalscreatures.entity.pejelagarto.PejelagartoEntity;
import com.jordi.trikivalscreatures.entity.pejelagarto.PejelagartoVariant;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.BlockStateComponent;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.state.StateManager;
import net.minecraft.state.property.EnumProperty;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.BlockView;
import org.jetbrains.annotations.Nullable;

/**
 * Pejelagarto eggs: a {@link CreatureEggBlock} with a variant (its look). Hatches on sand.
 */
public class PejelagartoEggBlock extends CreatureEggBlock {
    public static final EnumProperty<PejelagartoVariant> VARIANT = EnumProperty.of("variant", PejelagartoVariant.class);

    private static final int HATCH_STAGE_TICKS = 18000; // 15 min per stage = 15 min * 60 s * 20 ticks

    public PejelagartoEggBlock(Settings settings) {
        super(settings, () -> ModEntities.PEJELAGARTO, HATCH_STAGE_TICKS);
        this.setDefaultState(this.getDefaultState().with(VARIANT, PejelagartoVariant.PLAINS));
    }

    @Override
    protected void appendProperties(StateManager.Builder<Block, BlockState> builder) {
        super.appendProperties(builder);
        builder.add(VARIANT);
    }

    //region VARIANT
    public static PejelagartoVariant getVariant(BlockState state) {
        return state.get(VARIANT);
    }

    /** Variant stored in an egg item (null if the item has none). */
    public static @Nullable PejelagartoVariant getVariant(ItemStack stack) {
        BlockStateComponent component = stack.get(DataComponentTypes.BLOCK_STATE);
        return component != null && !component.isEmpty() ? component.getValue(VARIANT) : null;
    }
    //endregion

    //region EGG HOOKS
    // TODO: replace BlockTags.SAND with an incubation blocks tag
    @Override
    public boolean canIncubateOn(BlockView world, BlockPos ground) {
        return world.getBlockState(ground).isIn(BlockTags.SAND);
    }

    // The eggs look like the Pejelagarto that laid them
    @Override
    public BlockState getStateForLayer(BlockState state, LivingEntity layer) {
        return layer instanceof PejelagartoEntity pejelagarto ? state.with(VARIANT, pejelagarto.getVariant()) : state;
    }

    // Eggs placed by hand: a baby of the egg's variant (with the albino mutation chance)
    @Override
    protected @Nullable Entity createFallbackBaby(ServerWorld world, BlockState state) {
        return PejelagartoEntity.createNewChild(world, Vec3d.ZERO, getVariant(state));
    }

    @Override
    public ItemStack getEggStack(BlockState state, int count) {
        ItemStack stack = super.getEggStack(state, count);
        stack.set(DataComponentTypes.BLOCK_STATE, BlockStateComponent.DEFAULT.with(VARIANT, getVariant(state)));
        return stack;
    }

    // Only eggs of the same variant can be added
    @Override
    protected boolean canAddEgg(ItemStack stack, BlockState state) {
        return super.canAddEgg(stack, state) && getVariant(stack) == getVariant(state);
    }
    //endregion
}
