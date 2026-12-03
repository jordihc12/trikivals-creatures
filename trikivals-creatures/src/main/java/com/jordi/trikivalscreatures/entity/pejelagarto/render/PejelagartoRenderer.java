package com.jordi.trikivalscreatures.entity.pejelagarto.render;

import com.jordi.trikivalscreatures.entity.core.client.VariantTextures;
import com.jordi.trikivalscreatures.entity.pejelagarto.PejelagartoEntity;
import com.jordi.trikivalscreatures.entity.pejelagarto.PejelagartoVariant;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.render.entity.MobEntityRenderer;
import net.minecraft.client.render.state.CameraRenderState;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;

public class PejelagartoRenderer extends MobEntityRenderer<PejelagartoEntity, PejelagartoRenderState, PejelagartoModel> {
    // One texture per variant, by name: textures/entity/pejelagarto_<variant>.png
    private static final VariantTextures<PejelagartoVariant> TEXTURES =
            VariantTextures.of(PejelagartoVariant.class, "textures/entity/pejelagarto_%s.png");

    public PejelagartoRenderer(EntityRendererFactory.Context context) {
        super(context, new PejelagartoModel(context.getPart(PejelagartoModel.PEJELAGARTO)), 0.4f);
    }

    @Override
    public Identifier getTexture(PejelagartoRenderState state) {
        return TEXTURES.get(state.variant);
    }

    @Override
    public void render(PejelagartoRenderState state, MatrixStack matrixStack,
                       OrderedRenderCommandQueue orderedRenderCommandQueue, CameraRenderState cameraRenderState) {
        float scalingFactor = state.variant.getSize();

        if(state.baby) {
            scalingFactor *= 0.5f;
        }
        matrixStack.scale(scalingFactor, scalingFactor, scalingFactor);

        super.render(state, matrixStack, orderedRenderCommandQueue, cameraRenderState);
    }

    @Override
    public PejelagartoRenderState createRenderState() {
        return new PejelagartoRenderState();
    }

    @Override
    public void updateRenderState(PejelagartoEntity pejelagartoEntity, PejelagartoRenderState pejelagartoRenderState, float f) {
        super.updateRenderState(pejelagartoEntity, pejelagartoRenderState, f);

        pejelagartoRenderState.variant = pejelagartoEntity.getVariant();

        pejelagartoRenderState.copyAnimation(pejelagartoEntity.getAnimationManager());

        pejelagartoRenderState.inWater = pejelagartoEntity.isTouchingWater();
    }
}
