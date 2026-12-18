package com.jordi.trikivalscreatures.entity.pejelagarto.render;

import com.jordi.trikivalscreatures.TrikiValsCreatures;
import com.jordi.trikivalscreatures.entity.pejelagarto.anims.PejelagartoAnimations;
import net.minecraft.client.model.*;
import net.minecraft.client.render.entity.animation.Animation;
import net.minecraft.client.render.entity.model.EntityModel;
import net.minecraft.client.render.entity.model.EntityModelLayer;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;

public class PejelagartoModel extends EntityModel<PejelagartoRenderState> {
    public static final EntityModelLayer PEJELAGARTO = new EntityModelLayer(Identifier.of(TrikiValsCreatures.MOD_ID, "pejelagarto"), "main");

	private final ModelPart root;
    private final ModelPart head;

    //--- ANIMATIONS ---
    //IDLE
    private final Animation idlingAnimation;
    private final Animation idlingWaterAnimation;

    //ATTACK
    private final Animation attackAnimation;

    //NOT TOUCHING GROUND
    private final Animation fallAnimation;

    //SIT
    private final Animation sitAnimation;

    //MOVEMENT
    private final Animation walkingAnimation;
    private final Animation swimAnimation;

	public PejelagartoModel(ModelPart root) {
        super(root);
        this.root = root.getChild("pejelagarto");
        this.head = this.root.getChild("body").getChild("head");

        this.walkingAnimation = PejelagartoAnimations.PEJELAGARTO_WALK.createAnimation(root);
        this.idlingAnimation = PejelagartoAnimations.PEJELAGARTO_IDLE.createAnimation(root);
        this.idlingWaterAnimation = PejelagartoAnimations.PEJELAGARTO_IDLE_WATER.createAnimation(root);
        this.swimAnimation = PejelagartoAnimations.PEJELAGARTO_SWIM.createAnimation(root);
        this.attackAnimation = PejelagartoAnimations.PEJELAGARTO_ATTACK.createAnimation(root);
        this.fallAnimation = PejelagartoAnimations.PEJELAGARTO_FALL.createAnimation(root);
        this.sitAnimation = PejelagartoAnimations.PEJELAGARTO_SIT.createAnimation(root);
	}

    // Generated from external_res/blockbench/pejelagarto.bbmodel (check_models.py --fix): change the model in Blockbench, not here.
    public static TexturedModelData getTexturedModelData() {
        ModelData modelData = new ModelData();
        ModelPartData modelPartData = modelData.getRoot();

        ModelPartData pejelagarto = modelPartData.addChild("pejelagarto", ModelPartBuilder.create(), ModelTransform.origin(0.0000F, 24.0000F, 0.0000F));
        ModelPartData body = pejelagarto.addChild("body", ModelPartBuilder.create(), ModelTransform.origin(0.0000F, 0.0000F, 0.0000F));
        ModelPartData head = body.addChild("head", ModelPartBuilder.create().uv(11, 0).cuboid(-1.5000F, -1.0000F, -0.6667F, 1.0000F, 1.0000F, 2.0000F, new Dilation(0.0F)).uv(11, 0).mirrored().cuboid(0.5000F, -1.0000F, -0.6667F, 1.0000F, 1.0000F, 2.0000F, new Dilation(0.0F)).mirrored(false), ModelTransform.origin(0.5000F, -4.0000F, -5.3133F));
        ModelPartData mouth = head.addChild("mouth", ModelPartBuilder.create().uv(0, 6).cuboid(-1.5000F, -0.7500F, 0.0000F, 3.0000F, 2.0000F, 2.0000F, new Dilation(0.0F)), ModelTransform.origin(0.0000F, 0.7500F, -0.6667F));
        ModelPartData mouth_r1 = mouth.addChild("mouth_r1", ModelPartBuilder.create().uv(0, 0).cuboid(-1.5000F, -0.5000F, -1.0000F, 3.0000F, 1.0000F, 2.0000F, new Dilation(0.0F)), ModelTransform.of(0.0000F, -0.2500F, -1.0000F, 0.0000F, 3.1416F, 0.0000F));
        ModelPartData jaw = mouth.addChild("jaw", ModelPartBuilder.create().uv(0, 3).cuboid(-1.5000F, -0.5000F, -1.0000F, 3.0000F, 1.0000F, 2.0000F, new Dilation(0.0F)), ModelTransform.origin(0.0000F, 0.7500F, -1.0000F));
        ModelPartData left_legs = body.addChild("left_legs", ModelPartBuilder.create(), ModelTransform.origin(0.0000F, 0.0000F, 0.0000F));
        ModelPartData left_first = left_legs.addChild("left_first", ModelPartBuilder.create().uv(26, 4).cuboid(-0.5000F, -1.0000F, -0.5000F, 1.0000F, 2.0000F, 1.0000F, new Dilation(0.0F)), ModelTransform.origin(3.5000F, -1.0000F, -3.4577F));
        ModelPartData left_second = left_legs.addChild("left_second", ModelPartBuilder.create().uv(22, 7).cuboid(-0.5000F, -1.1425F, -0.5000F, 1.0000F, 2.0000F, 1.0000F, new Dilation(0.0F)), ModelTransform.origin(3.5000F, -0.8575F, -1.4843F));
        ModelPartData left_third = left_legs.addChild("left_third", ModelPartBuilder.create().uv(26, 7).cuboid(-0.5000F, -1.2435F, -0.5000F, 1.0000F, 2.0000F, 1.0000F, new Dilation(0.0F)), ModelTransform.origin(3.5000F, -0.7565F, 0.4685F));
        ModelPartData left_fourth = left_legs.addChild("left_fourth", ModelPartBuilder.create().uv(22, 4).cuboid(0.0000F, -0.9328F, -0.5000F, 1.0000F, 2.0000F, 1.0000F, new Dilation(0.0F)), ModelTransform.origin(2.5000F, -1.0672F, 2.5002F));
        ModelPartData right_legs = body.addChild("right_legs", ModelPartBuilder.create(), ModelTransform.origin(0.0000F, 0.0000F, 0.0000F));
        ModelPartData right_first = right_legs.addChild("right_first", ModelPartBuilder.create().uv(22, 7).cuboid(-0.5000F, -1.0000F, -0.5000F, 1.0000F, 2.0000F, 1.0000F, new Dilation(0.0F)), ModelTransform.origin(-2.5000F, -1.0000F, -3.5000F));
        ModelPartData right_second = right_legs.addChild("right_second", ModelPartBuilder.create().uv(22, 7).cuboid(-0.5000F, -1.0000F, -0.5000F, 1.0000F, 2.0000F, 1.0000F, new Dilation(0.0F)), ModelTransform.origin(-2.5000F, -1.0000F, -1.5000F));
        ModelPartData right_third = right_legs.addChild("right_third", ModelPartBuilder.create().uv(26, 4).cuboid(-0.5000F, -1.0000F, -0.5000F, 1.0000F, 2.0000F, 1.0000F, new Dilation(0.0F)), ModelTransform.origin(-2.5000F, -1.0000F, 0.5000F));
        ModelPartData right_fourth = right_legs.addChild("right_fourth", ModelPartBuilder.create().uv(26, 7).cuboid(-1.0000F, -1.0000F, -0.5000F, 1.0000F, 2.0000F, 1.0000F, new Dilation(0.0F)), ModelTransform.origin(-1.5000F, -1.0000F, 2.5000F));
        ModelPartData torso = body.addChild("torso", ModelPartBuilder.create().uv(4, 4).cuboid(-2.5000F, 0.2500F, -3.5833F, 5.0000F, 2.0000F, 7.0000F, new Dilation(0.0F)).uv(1, 24).cuboid(-1.5000F, -0.7500F, -1.5833F, 1.0000F, 1.0000F, 1.0000F, new Dilation(0.0F)).uv(0, 21).cuboid(-0.5000F, -0.7500F, -2.5833F, 1.0000F, 1.0000F, 6.0000F, new Dilation(0.0F)).uv(1, 24).cuboid(0.5000F, -0.7500F, -1.5833F, 1.0000F, 1.0000F, 1.0000F, new Dilation(0.0F)).uv(1, 24).cuboid(-1.5000F, -0.7500F, 0.4167F, 1.0000F, 1.0000F, 1.0000F, new Dilation(0.0F)).uv(1, 24).cuboid(0.5000F, -0.7500F, 0.4167F, 1.0000F, 1.0000F, 1.0000F, new Dilation(0.0F)), ModelTransform.origin(0.5000F, -3.2500F, -1.4167F));
        ModelPartData tail_1 = torso.addChild("tail_1", ModelPartBuilder.create().uv(17, 14).cuboid(-1.4895F, -0.8249F, -1.7818F, 3.0000F, 2.0000F, 4.0000F, new Dilation(0.0F)), ModelTransform.of(-0.0105F, 0.6999F, 4.8985F, 0.2182F, 0.0000F, 0.0000F));
        ModelPartData tail_2 = tail_1.addChild("tail_2", ModelPartBuilder.create().uv(9, 15).cuboid(-0.5000F, -1.0000F, -1.5000F, 1.0000F, 2.0000F, 3.0000F, new Dilation(0.0F)), ModelTransform.of(0.0105F, -0.1341F, 3.4619F, 0.2182F, 0.0000F, 0.0000F));
        ModelPartData tail_3 = tail_2.addChild("tail_3", ModelPartBuilder.create().uv(1, 15).cuboid(-0.5000F, -1.0000F, -1.5000F, 1.0000F, 2.0000F, 3.0000F, new Dilation(0.0F)), ModelTransform.of(0.0000F, -0.2971F, 2.7661F, 0.2182F, 0.0000F, 0.0000F));

        return TexturedModelData.of(modelData, 32, 32);
    }

	@Override
	public void setAngles(PejelagartoRenderState state) {
        super.setAngles(state);
        this.setHeadAngles(state.relativeHeadYaw, state.pitch);

        switch (state.activeAnimation) {
            case ATTACK -> this.attackAnimation.apply(state.activeAnimationState, state.age, 1f);
            case FALL -> this.fallAnimation.apply(state.activeAnimationState, state.age, 1f);
            case IDLE_WATER -> this.idlingWaterAnimation.apply(state.activeAnimationState, state.age, 1f);
            case IDLE -> this.idlingAnimation.apply(state.activeAnimationState, state.age, 1f);
            case SWIM -> this.swimAnimation.apply(state.activeAnimationState, state.age, 1f);
            case WALK -> this.walkingAnimation.applyWalking(state.limbSwingAnimationProgress, state.limbSwingAmplitude, 2f, 2.5f);
            case SIT -> this.sitAnimation.apply(state.activeAnimationState, state.age, 2f);
        }
    }

    private void setHeadAngles(float headYaw, float headPitch) {
        headYaw = MathHelper.clamp(headYaw, -30.0F, 30.0F);
        headPitch = MathHelper.clamp(headPitch, -25.0F, 45.0F);

        this.head.yaw = headYaw * (float) (Math.PI / 180.0);
        this.head.pitch = headPitch * (float) (Math.PI / 180.0);
    }
}