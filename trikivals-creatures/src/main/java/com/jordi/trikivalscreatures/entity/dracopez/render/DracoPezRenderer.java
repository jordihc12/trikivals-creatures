package com.jordi.trikivalscreatures.entity.dracopez.render;

import com.jordi.trikivalscreatures.TrikiValsCreatures;
import com.jordi.trikivalscreatures.entity.core.client.RenderBudget;
import com.jordi.trikivalscreatures.entity.core.client.TexturePassModels;
import com.jordi.trikivalscreatures.entity.dracopez.DracoPezEntity;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.render.entity.MobEntityRenderer;
import net.minecraft.resource.ResourceManager;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.ColorHelper;

/**
 * Three layers, each drawn with its own copy of the model that keeps only the faces its texture paints
 * (TexturePassModels): base 258, fins 48, glow 17 faces instead of 402 + 402 + 402. The glow layer is
 * translucent, so its faces are also sorted every frame: keep it small.
 */
public class DracoPezRenderer extends MobEntityRenderer<DracoPezEntity, DracoPezRenderState, DracoPezModel> {
    private static final Identifier TEXTURE = Identifier.of(TrikiValsCreatures.MOD_ID, "textures/entity/dracopez/dracopez.png");

    public DracoPezRenderer(EntityRendererFactory.Context context) {
        super(context, layerModel(context, TEXTURE, "base"), 0.35f);
        DracoPezModel finsModel = layerModel(context, DracoPezFinsFeatureRenderer.TEXTURE, "fins");
        DracoPezModel glowModel = layerModel(context, DracoPezGlowFeatureRenderer.TEXTURE, "glow");

        // Fins: white texture tinted with the dye color (like sheep wool)
        this.addFeature(new DracoPezFinsFeatureRenderer(this, finsModel));
        // Bioluminescent eyes, spines and lateral line
        this.addFeature(new DracoPezGlowFeatureRenderer(this, glowModel));

        RenderBudget.check("DracoPez", RenderBudget.faces(this.model.getRootPart())
                + RenderBudget.faces(finsModel.getRootPart())
                + RenderBudget.faces(glowModel.getRootPart()), RenderBudget.GROUP_MOB_FACES);
    }

    /** The DracoPez model with only the faces this texture paints. */
    private static DracoPezModel layerModel(EntityRendererFactory.Context context, Identifier texture, String layer) {
        ModelPart root = context.getPart(DracoPezModel.DRACOPEZ);
        ResourceManager resources = context.getResourceManager();
        return new DracoPezModel(TexturePassModels.paintedBy(root, texture, resources, "dracopez/" + layer));
    }

    @Override
    public Identifier getTexture(DracoPezRenderState state) {
        return TEXTURE;
    }

    @Override
    public DracoPezRenderState createRenderState() {
        return new DracoPezRenderState();
    }

    @Override
    public void updateRenderState(DracoPezEntity entity, DracoPezRenderState state, float tickDelta) {
        super.updateRenderState(entity, state, tickDelta);

        state.copyAnimation(entity.getAnimationManager());
        state.finColor = ColorHelper.fullAlpha(entity.getFinColor().getEntityColor());
    }
}
