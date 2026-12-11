package com.jordi.trikivalscreatures.entity.dracopez.render;

import com.jordi.trikivalscreatures.TrikiValsCreatures;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.entity.feature.FeatureRenderer;
import net.minecraft.client.render.entity.feature.FeatureRendererContext;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;

/**
 * Emissive layer (glows in the dark like spider eyes): eyes, spine tips and lateral line dots.
 * Same as vanilla's EyesFeatureRenderer, but drawn with its own model that only has the faces the glow
 * texture paints (17 of 402). The eyes layer is translucent, so every face sent here is also sorted by
 * distance every frame: drawing the whole model here was a third of the DracoPez frame time.
 */
public class DracoPezGlowFeatureRenderer extends FeatureRenderer<DracoPezRenderState, DracoPezModel> {
    static final Identifier TEXTURE = Identifier.of(TrikiValsCreatures.MOD_ID, "textures/entity/dracopez/dracopez_glow.png");
    private static final RenderLayer GLOW = RenderLayers.eyes(TEXTURE);

    private final DracoPezModel glowModel;

    public DracoPezGlowFeatureRenderer(FeatureRendererContext<DracoPezRenderState, DracoPezModel> context,
                                       DracoPezModel glowModel) {
        super(context);
        this.glowModel = glowModel;
    }

    @Override
    public void render(MatrixStack matrices, OrderedRenderCommandQueue queue, int light, DracoPezRenderState state,
                       float limbAngle, float limbDistance) {
        queue.getBatchingQueue(1).submitModel(this.glowModel, state, matrices, GLOW, light,
                OverlayTexture.DEFAULT_UV, -1, null, state.outlineColor, null);
    }
}
