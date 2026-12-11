package com.jordi.trikivalscreatures.blocks.pejelagarto;

import com.jordi.trikivalscreatures.entity.pejelagarto.PejelagartoVariant;
import net.minecraft.block.Block;
import net.minecraft.item.BlockItem;
import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;

/**
 * Pejelagarto egg item. Its variant is stored in the BLOCK_STATE component, which vanilla applies
 * to the placed block automatically.
 */
public class PejelagartoEggBlockItem extends BlockItem {
    public PejelagartoEggBlockItem(Block block, Settings settings) {
        super(block, settings);
    }

    @Override
    public Text getName(ItemStack stack) {
        PejelagartoVariant variant = PejelagartoEggBlock.getVariant(stack);
        String name = (variant != null ? variant : PejelagartoVariant.PLAINS).asString();
        return Text.translatable(this.getTranslationKey() + "." + name);
    }
}
