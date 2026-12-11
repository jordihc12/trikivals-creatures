package com.jordi.trikivalscreatures.entity.dracopez.render;

import com.jordi.trikivalscreatures.TrikiValsCreatures;
import com.jordi.trikivalscreatures.entity.dracopez.anims.DracoPezAnimations;
import net.minecraft.client.model.*;
import net.minecraft.client.render.entity.animation.Animation;
import net.minecraft.client.render.entity.model.EntityModel;
import net.minecraft.client.render.entity.model.EntityModelLayer;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;

import java.util.EnumSet;

/**
 * Model generated from external_res/blockbench/DracoPez.bbmodel.
 * Texture: 128x128 image with 64x64 UV units (2 pixels per model pixel, same as the Pejelagarto).
 * Cubes with their own rotation are grouped by rotation into child parts named "<group>_r<n>"
 * (external_res/blockbench/scripts/group_rotations.py). TexturePassModels bakes those parts at load:
 * never animate a "_r" or "_c" part, animate the bone above it.
 */
public class DracoPezModel extends EntityModel<DracoPezRenderState> {
    public static final EntityModelLayer DRACOPEZ = new EntityModelLayer(Identifier.of(TrikiValsCreatures.MOD_ID, "dracopez"), "main");

    private final ModelPart dracopez;
    private final ModelPart head;

    //--- ANIMATIONS ---
    private final Animation swimAnimation;
    private final Animation idleWaterAnimation;
    private final Animation flopAnimation;

    public DracoPezModel(ModelPart root) {
        super(root);
        this.dracopez = root.getChild("dracopez");
        this.head = this.dracopez.getChild("head");

        this.swimAnimation = DracoPezAnimations.DRACOPEZ_SWIM.createAnimation(root);
        this.idleWaterAnimation = DracoPezAnimations.DRACOPEZ_IDLE_WATER.createAnimation(root);
        this.flopAnimation = DracoPezAnimations.DRACOPEZ_FLOP.createAnimation(root);
    }

    public static TexturedModelData getTexturedModelData() {
        ModelData modelData = new ModelData();
        ModelPartData modelPartData = modelData.getRoot();

        ModelPartData dracopez = modelPartData.addChild("dracopez", ModelPartBuilder.create(), ModelTransform.origin(-0.5000F, 20.7000F, -4.5745F));
        ModelPartData head = dracopez.addChild("head", ModelPartBuilder.create(), ModelTransform.origin(0.5000F, -0.7000F, -0.4255F));
        ModelPartData head_r1 = head.addChild("head_r1", ModelPartBuilder.create().uv(48, 0).cuboid(-1.0000F, -1.7636F, -3.9922F, 3.0000F, 3.0000F, 4.0000F, new Dilation(0.0F)).uv(24, 42).cuboid(-0.2500F, -0.8122F, -5.9769F, 1.5000F, 1.0000F, 2.0000F, new Dilation(0.0F)).uv(32, 42).cuboid(1.7500F, -1.5341F, -3.8974F, 0.5000F, 0.5000F, 2.0000F, new Dilation(0.0F)).uv(38, 42).cuboid(-1.2500F, -1.5341F, -3.8974F, 0.5000F, 0.5000F, 2.0000F, new Dilation(0.0F)), ModelTransform.of(-0.5000F, 0.7000F, 0.4255F, 0.0873F, 0.0000F, 0.0000F));
        ModelPartData aleta_1 = head.addChild("aleta_1", ModelPartBuilder.create(), ModelTransform.origin(0.0000F, -0.7000F, -2.8745F));
        ModelPartData aleta_1_r1 = aleta_1.addChild("aleta_1_r1", ModelPartBuilder.create().uv(29, 19).cuboid(-0.2500F, -0.4000F, -0.2255F, 0.5000F, 0.5000F, 4.0000F, new Dilation(0.0F)).uv(0, 19).cuboid(0.0400F, -0.2604F, -0.7132F, 0.0000F, 2.0000F, 4.0000F, EnumSet.of(Direction.WEST)), ModelTransform.of(0.0000F, 0.0000F, 0.0000F, 1.2217F, 0.0000F, 0.0000F));
        ModelPartData aleta_1_r2 = aleta_1.addChild("aleta_1_r2", ModelPartBuilder.create().uv(44, 42).cuboid(-0.0250F, -0.1500F, -0.2255F, 0.2500F, 0.2500F, 2.0000F, new Dilation(0.0F)), ModelTransform.of(-0.1000F, 0.0000F, 2.5000F, 0.8727F, 0.0000F, 0.0000F));
        ModelPartData aleta_1_r3 = aleta_1.addChild("aleta_1_r3", ModelPartBuilder.create().uv(39, 19).cuboid(-0.0250F, -0.1500F, -3.2255F, 0.2500F, 0.2500F, 4.0000F, new Dilation(0.0F)), ModelTransform.of(-0.1000F, -2.0000F, 2.5000F, 1.0472F, 0.0000F, 0.0000F));
        ModelPartData aleta_1_r4 = aleta_1.addChild("aleta_1_r4", ModelPartBuilder.create().uv(35, 37).cuboid(-0.1600F, -0.5000F, -3.2255F, 0.0000F, 1.6000F, 2.0000F, EnumSet.of(Direction.WEST)), ModelTransform.of(0.2000F, -3.0000F, 3.6000F, 0.8290F, 0.0000F, 0.0000F));
        ModelPartData aleta_2 = head.addChild("aleta_2", ModelPartBuilder.create(), ModelTransform.of(-1.3000F, 1.8000F, -2.0745F, 0.0000F, 0.0000F, -2.1380F));
        ModelPartData aleta_2_r1 = aleta_2.addChild("aleta_2_r1", ModelPartBuilder.create().uv(49, 19).cuboid(-0.2500F, -0.4000F, -0.2255F, 0.5000F, 0.5000F, 4.0000F, new Dilation(0.0F)).uv(50, 11).cuboid(0.0600F, -0.2604F, -0.7132F, 0.0000F, 2.0000F, 4.0000F, EnumSet.of(Direction.WEST)), ModelTransform.of(0.0000F, 0.0000F, 0.0000F, 1.2217F, 0.0000F, 0.0000F));
        ModelPartData aleta_2_r2 = aleta_2.addChild("aleta_2_r2", ModelPartBuilder.create().uv(50, 42).cuboid(-0.0250F, -0.1500F, -0.2255F, 0.2500F, 0.2500F, 2.0000F, new Dilation(0.0F)), ModelTransform.of(-0.1000F, 0.0000F, 2.5000F, 0.8727F, 0.0000F, 0.0000F));
        ModelPartData aleta_2_r3 = aleta_2.addChild("aleta_2_r3", ModelPartBuilder.create().uv(0, 26).cuboid(-0.0250F, -0.1500F, -3.2255F, 0.2500F, 0.2500F, 4.0000F, new Dilation(0.0F)), ModelTransform.of(-0.1000F, -2.0000F, 2.5000F, 1.0472F, 0.0000F, 0.0000F));
        ModelPartData aleta_2_r4 = aleta_2.addChild("aleta_2_r4", ModelPartBuilder.create().uv(25, 37).cuboid(0.1600F, -0.5000F, -3.2255F, 0.0000F, 1.6000F, 2.0000F, EnumSet.of(Direction.WEST)), ModelTransform.of(-0.1000F, -3.0000F, 3.6000F, 0.8290F, 0.0000F, 0.0000F));
        ModelPartData aleta_3 = head.addChild("aleta_3", ModelPartBuilder.create(), ModelTransform.of(1.3000F, 1.8000F, -2.0745F, 0.0000F, 0.0000F, 2.1380F));
        ModelPartData aleta_3_r1 = aleta_3.addChild("aleta_3_r1", ModelPartBuilder.create().uv(10, 26).cuboid(-0.2500F, -0.4000F, -0.2255F, 0.5000F, 0.5000F, 4.0000F, new Dilation(0.0F)).uv(9, 19).cuboid(-0.0600F, -0.2604F, -0.7132F, 0.0000F, 2.0000F, 4.0000F, EnumSet.of(Direction.WEST)), ModelTransform.of(0.0000F, 0.0000F, 0.0000F, 1.2217F, 0.0000F, 0.0000F));
        ModelPartData aleta_3_r2 = aleta_3.addChild("aleta_3_r2", ModelPartBuilder.create().uv(24, 46).cuboid(-0.2250F, -0.1500F, -0.2255F, 0.2500F, 0.2500F, 2.0000F, new Dilation(0.0F)), ModelTransform.of(0.1000F, 0.0000F, 2.5000F, 0.8727F, 0.0000F, 0.0000F));
        ModelPartData aleta_3_r3 = aleta_3.addChild("aleta_3_r3", ModelPartBuilder.create().uv(20, 26).cuboid(-0.2250F, -0.1500F, -3.2255F, 0.2500F, 0.2500F, 4.0000F, new Dilation(0.0F)), ModelTransform.of(0.1000F, -2.0000F, 2.5000F, 1.0472F, 0.0000F, 0.0000F));
        ModelPartData aleta_3_r4 = aleta_3.addChild("aleta_3_r4", ModelPartBuilder.create().uv(55, 37).cuboid(-0.1600F, -0.5000F, -3.2255F, 0.0000F, 1.6000F, 2.0000F, EnumSet.of(Direction.WEST)), ModelTransform.of(0.1000F, -3.0000F, 3.6000F, 0.8290F, 0.0000F, 0.0000F));
        ModelPartData jaw = head.addChild("jaw", ModelPartBuilder.create(), ModelTransform.origin(-0.5000F, 1.3000F, -3.1745F));
        ModelPartData jaw_r1 = jaw.addChild("jaw_r1", ModelPartBuilder.create().uv(45, 56).cuboid(-1.0000F, -0.1000F, -1.8255F, 1.0000F, 0.5000F, 1.5000F, new Dilation(0.0F)), ModelTransform.of(1.0000F, 0.0000F, 0.0000F, 0.0873F, 0.0000F, 0.0000F));
        ModelPartData body = dracopez.addChild("body", ModelPartBuilder.create(), ModelTransform.origin(0.5000F, 3.3000F, 4.5745F));
        ModelPartData parte_1 = body.addChild("parte_1", ModelPartBuilder.create(), ModelTransform.origin(0.0000F, -3.3000F, -5.0000F));
        ModelPartData parte_1_r1 = parte_1.addChild("parte_1_r1", ModelPartBuilder.create().uv(0, 11).cuboid(-1.0000F, -1.6925F, -0.1545F, 2.0000F, 3.0000F, 4.0000F, new Dilation(0.0F)), ModelTransform.of(0.0000F, -0.1583F, 0.0538F, 0.3491F, 0.0000F, 0.0000F));
        ModelPartData parte_1_r2 = parte_1.addChild("parte_1_r2", ModelPartBuilder.create().uv(56, 42).cuboid(-0.0250F, -0.1500F, -3.2255F, 0.2500F, 0.2500F, 2.0000F, new Dilation(0.0F)).uv(30, 37).cuboid(0.1000F, -0.0034F, -3.4732F, 0.0000F, 1.3000F, 2.0000F, EnumSet.of(Direction.WEST)), ModelTransform.of(-0.1000F, -4.8000F, 2.2255F, 1.2217F, 0.0000F, 0.0000F));
        ModelPartData ala_6 = parte_1.addChild("ala_6", ModelPartBuilder.create(), ModelTransform.origin(-1.0000F, -2.1583F, 5.0538F));
        ModelPartData ala_6_r1 = ala_6.addChild("ala_6_r1", ModelPartBuilder.create().uv(49, 53).cuboid(-2.9000F, -0.1152F, -0.3507F, 3.0000F, 0.5000F, 0.7500F, new Dilation(0.0F)).uv(35, 50).cuboid(-2.7153F, 0.0361F, 0.3083F, 3.0000F, 0.0000F, 1.7500F, EnumSet.of(Direction.DOWN)), ModelTransform.of(-0.7000F, 0.0000F, -2.8000F, 0.3491F, 0.0000F, 0.2182F));
        ModelPartData ala_6_r2 = ala_6.addChild("ala_6_r2", ModelPartBuilder.create().uv(56, 56).cuboid(-0.9000F, -0.1152F, -0.3507F, 1.0000F, 0.5000F, 0.7500F, new Dilation(0.0F)), ModelTransform.of(0.2000F, 0.0000F, -2.8000F, 0.3491F, 0.0000F, 0.0000F));
        ModelPartData ala_6_r3 = ala_6.addChild("ala_6_r3", ModelPartBuilder.create().uv(0, 56).cuboid(-2.9000F, -0.1152F, -0.3507F, 3.0000F, 0.5000F, 0.7500F, new Dilation(0.0F)).uv(42, 46).cuboid(-4.1223F, 0.1117F, 0.0173F, 4.0000F, 0.1500F, 1.2500F, new Dilation(0.0F)).uv(0, 32).cuboid(-6.1260F, 0.1637F, 0.0367F, 6.0000F, 0.0000F, 3.2500F, EnumSet.of(Direction.DOWN)), ModelTransform.of(-3.4225F, -0.5748F, -2.8054F, 0.2182F, 0.5672F, 0.0436F));
        ModelPartData ala_5 = parte_1.addChild("ala_5", ModelPartBuilder.create(), ModelTransform.origin(1.0000F, -2.1583F, 5.0538F));
        ModelPartData ala_5_r1 = ala_5.addChild("ala_5_r1", ModelPartBuilder.create().uv(51, 56).cuboid(-0.1000F, -0.1152F, -0.3507F, 1.0000F, 0.5000F, 0.7500F, new Dilation(0.0F)), ModelTransform.of(-0.2000F, 0.0000F, -2.8000F, 0.3491F, 0.0000F, 0.0000F));
        ModelPartData ala_5_r2 = ala_5.addChild("ala_5_r2", ModelPartBuilder.create().uv(31, 53).cuboid(-0.1000F, -0.1152F, -0.3507F, 3.0000F, 0.5000F, 0.7500F, new Dilation(0.0F)).uv(24, 50).cuboid(-0.2847F, 0.0361F, 0.3083F, 3.0000F, 0.0000F, 1.7500F, EnumSet.of(Direction.DOWN)), ModelTransform.of(0.7000F, 0.0000F, -2.8000F, 0.3491F, 0.0000F, -0.2182F));
        ModelPartData ala_5_r3 = ala_5.addChild("ala_5_r3", ModelPartBuilder.create().uv(40, 53).cuboid(-0.1000F, -0.1152F, -0.3507F, 3.0000F, 0.5000F, 0.7500F, new Dilation(0.0F)).uv(30, 46).cuboid(0.1223F, 0.1117F, 0.0173F, 4.0000F, 0.1500F, 1.2500F, new Dilation(0.0F)).uv(30, 26).cuboid(0.1260F, 0.1637F, 0.0367F, 6.0000F, 0.0000F, 3.2500F, EnumSet.of(Direction.DOWN)), ModelTransform.of(3.4225F, -0.5748F, -2.8054F, 0.2182F, -0.5672F, -0.0436F));
        ModelPartData parte_2 = parte_1.addChild("parte_2", ModelPartBuilder.create().uv(13, 11).cuboid(-1.0000F, -1.1583F, -0.3000F, 2.0000F, 2.0000F, 4.0000F, new Dilation(0.0F)), ModelTransform.origin(0.0000F, -1.3000F, 3.3000F));
        ModelPartData ala_13 = parte_2.addChild("ala_13", ModelPartBuilder.create(), ModelTransform.origin(-1.0000F, 0.0583F, 4.7538F));
        ModelPartData ala_13_r1 = ala_13.addChild("ala_13_r1", ModelPartBuilder.create().uv(9, 56).cuboid(-2.9000F, -0.3848F, 0.2462F, 3.0000F, 0.5000F, 0.7500F, new Dilation(0.0F)).uv(46, 50).cuboid(-2.7153F, -0.0361F, 0.4052F, 3.0000F, 0.0000F, 1.7500F, EnumSet.of(Direction.DOWN)), ModelTransform.of(-0.7000F, 0.0000F, -2.8000F, -0.3491F, 0.0000F, -0.2182F));
        ModelPartData ala_13_r2 = ala_13.addChild("ala_13_r2", ModelPartBuilder.create().uv(0, 59).cuboid(-0.9000F, -0.3848F, 0.2462F, 1.0000F, 0.5000F, 0.7500F, new Dilation(0.0F)), ModelTransform.of(0.2000F, 0.0000F, -2.8000F, -0.3491F, 0.0000F, 0.0000F));
        ModelPartData ala_13_r3 = ala_13.addChild("ala_13_r3", ModelPartBuilder.create().uv(18, 56).cuboid(-2.9000F, -0.3848F, 0.2516F, 3.0000F, 0.5000F, 0.7500F, new Dilation(0.0F)).uv(0, 50).cuboid(-4.1223F, -0.2617F, 0.2196F, 4.0000F, 0.1500F, 1.2500F, new Dilation(0.0F)).uv(20, 32).cuboid(-6.1260F, -0.1637F, 0.2390F, 6.0000F, 0.0000F, 3.2500F, EnumSet.of(Direction.DOWN)), ModelTransform.of(-3.4225F, 0.5748F, -2.8054F, -0.2182F, 0.5672F, -0.0436F));
        ModelPartData ala_14 = parte_2.addChild("ala_14", ModelPartBuilder.create(), ModelTransform.origin(1.0000F, 0.0583F, 4.7538F));
        ModelPartData ala_14_r1 = ala_14.addChild("ala_14_r1", ModelPartBuilder.create().uv(5, 59).cuboid(-0.1000F, -0.3848F, 0.2462F, 1.0000F, 0.5000F, 0.7500F, new Dilation(0.0F)), ModelTransform.of(-0.2000F, 0.0000F, -2.8000F, -0.3491F, 0.0000F, 0.0000F));
        ModelPartData ala_14_r2 = ala_14.addChild("ala_14_r2", ModelPartBuilder.create().uv(27, 56).cuboid(-0.1000F, -0.3848F, 0.2462F, 3.0000F, 0.5000F, 0.7500F, new Dilation(0.0F)).uv(0, 53).cuboid(-0.2847F, -0.0361F, 0.4052F, 3.0000F, 0.0000F, 1.7500F, EnumSet.of(Direction.DOWN)), ModelTransform.of(0.7000F, 0.0000F, -2.8000F, -0.3491F, 0.0000F, 0.2182F));
        ModelPartData ala_14_r3 = ala_14.addChild("ala_14_r3", ModelPartBuilder.create().uv(36, 56).cuboid(-0.1000F, -0.3848F, 0.2516F, 3.0000F, 0.5000F, 0.7500F, new Dilation(0.0F)).uv(12, 50).cuboid(0.1223F, -0.2617F, 0.2196F, 4.0000F, 0.1500F, 1.2500F, new Dilation(0.0F)).uv(40, 32).cuboid(0.1260F, -0.1637F, 0.2390F, 6.0000F, 0.0000F, 3.2500F, EnumSet.of(Direction.DOWN)), ModelTransform.of(3.4225F, 0.5748F, -2.8054F, -0.2182F, -0.5672F, 0.0436F));
        ModelPartData parte_2_r1 = parte_2.addChild("parte_2_r1", ModelPartBuilder.create().uv(0, 46).cuboid(-0.0250F, -0.1500F, -3.2255F, 0.2500F, 0.2500F, 2.0000F, new Dilation(0.0F)).uv(40, 37).cuboid(0.1400F, 0.0620F, -3.4026F, 0.0000F, 1.3000F, 2.0000F, EnumSet.of(Direction.WEST)), ModelTransform.of(-0.1000F, -3.0000F, 2.8255F, 0.9163F, 0.0000F, 0.0000F));
        ModelPartData parte_3 = parte_2.addChild("parte_3", ModelPartBuilder.create(), ModelTransform.origin(0.0000F, -0.5000F, 3.6000F));
        ModelPartData parte_3_r1 = parte_3.addChild("parte_3_r1", ModelPartBuilder.create().uv(6, 46).cuboid(-0.0250F, -0.1500F, -3.2255F, 0.2500F, 0.2500F, 2.0000F, new Dilation(0.0F)).uv(45, 37).cuboid(0.1400F, 0.1031F, -3.3157F, 0.0000F, 1.3000F, 2.0000F, EnumSet.of(Direction.WEST)), ModelTransform.of(-0.1000F, -1.4023F, 2.9732F, 0.6109F, 0.0000F, 0.0000F));
        ModelPartData parte_3_r2 = parte_3.addChild("parte_3_r2", ModelPartBuilder.create().uv(26, 11).cuboid(-1.0000F, -1.1735F, -0.1740F, 2.0000F, 2.0000F, 4.0000F, new Dilation(0.0F)), ModelTransform.of(0.0000F, 0.6394F, -0.0984F, -0.2618F, 0.0000F, 0.0000F));
        ModelPartData parte_4 = parte_3.addChild("parte_4", ModelPartBuilder.create(), ModelTransform.origin(-0.5000F, -0.3606F, 1.7016F));
        ModelPartData parte_4_r1 = parte_4.addChild("parte_4_r1", ModelPartBuilder.create().uv(39, 11).cuboid(-0.5000F, -1.0572F, -0.4073F, 1.0000F, 2.0000F, 4.0000F, new Dilation(0.0F)), ModelTransform.of(0.5000F, 1.7000F, 1.6000F, -0.0873F, 0.0000F, 0.0000F));
        ModelPartData parte_4_r2 = parte_4.addChild("parte_4_r2", ModelPartBuilder.create().uv(50, 37).cuboid(-0.1600F, -0.2000F, -3.2255F, 0.0000F, 1.3000F, 2.0000F, EnumSet.of(Direction.WEST)), ModelTransform.of(0.7000F, -0.3417F, 4.7717F, 0.6109F, 0.0000F, 0.0000F));
        ModelPartData aleta_4 = parte_4.addChild("aleta_4", ModelPartBuilder.create(), ModelTransform.origin(0.5000F, 2.0000F, 2.5000F));
        ModelPartData aleta_4_r1 = aleta_4.addChild("aleta_4_r1", ModelPartBuilder.create().uv(9, 37).cuboid(-0.1500F, -0.1303F, -0.1782F, 0.2500F, 0.2500F, 3.0000F, new Dilation(0.0F)).uv(0, 42).cuboid(-2.2226F, 0.0101F, -0.0736F, 2.1250F, 0.0000F, 3.0000F, EnumSet.of(Direction.DOWN)), ModelTransform.of(0.4000F, 0.0000F, -0.1000F, -0.0873F, 1.2217F, 0.0000F));
        ModelPartData aleta_4_r2 = aleta_4.addChild("aleta_4_r2", ModelPartBuilder.create().uv(12, 46).cuboid(-0.0004F, -0.0175F, -0.0395F, 0.1250F, 0.1250F, 2.0000F, new Dilation(0.0F)).uv(11, 53).cuboid(-2.0824F, 0.0129F, -0.1053F, 2.1250F, 0.0000F, 2.0000F, EnumSet.of(Direction.DOWN)), ModelTransform.of(3.0000F, 0.2000F, 0.9000F, -0.0873F, 0.6109F, 0.0000F));
        ModelPartData aleta_5 = parte_4.addChild("aleta_5", ModelPartBuilder.create(), ModelTransform.origin(0.5000F, 2.0000F, 2.5000F));
        ModelPartData aleta_5_r1 = aleta_5.addChild("aleta_5_r1", ModelPartBuilder.create().uv(17, 37).cuboid(-0.1000F, -0.1303F, -0.1782F, 0.2500F, 0.2500F, 3.0000F, new Dilation(0.0F)).uv(12, 42).cuboid(0.0976F, 0.0101F, -0.0736F, 2.1250F, 0.0000F, 3.0000F, EnumSet.of(Direction.DOWN)), ModelTransform.of(-0.4000F, 0.0000F, -0.1000F, -0.0873F, -1.2217F, 0.0000F));
        ModelPartData aleta_5_r2 = aleta_5.addChild("aleta_5_r2", ModelPartBuilder.create().uv(18, 46).cuboid(-0.1246F, -0.0175F, -0.0395F, 0.1250F, 0.1250F, 2.0000F, new Dilation(0.0F)).uv(21, 53).cuboid(-0.0426F, 0.0129F, -0.1053F, 2.1250F, 0.0000F, 2.0000F, EnumSet.of(Direction.DOWN)), ModelTransform.of(-3.0000F, 0.2000F, 0.9000F, -0.0873F, -0.6109F, 0.0000F));
        ModelPartData parte_5 = parte_4.addChild("parte_5", ModelPartBuilder.create(), ModelTransform.origin(0.0000F, 2.0000F, 2.0000F));
        ModelPartData parte_5_r1 = parte_5.addChild("parte_5_r1", ModelPartBuilder.create().uv(18, 19).cuboid(-0.5000F, -0.5417F, -0.1538F, 1.0000F, 1.0000F, 4.0000F, new Dilation(0.0F)), ModelTransform.of(0.5000F, 0.0000F, 3.0000F, 0.0873F, 0.0000F, 0.0000F));
        ModelPartData parte_5_r2 = parte_5.addChild("parte_5_r2", ModelPartBuilder.create().uv(10, 59).cuboid(-0.1600F, 0.1000F, -3.2255F, 0.0000F, 1.0000F, 1.0000F, EnumSet.of(Direction.WEST)), ModelTransform.of(0.7000F, -3.0417F, 6.5717F, 0.8290F, 0.0000F, 0.0000F));
        ModelPartData parte_6 = parte_4.addChild("parte_6", ModelPartBuilder.create(), ModelTransform.origin(0.5000F, 1.9606F, 8.3462F));
        ModelPartData parte_6_r1 = parte_6.addChild("parte_6_r1", ModelPartBuilder.create().uv(0, 37).cuboid(-0.3500F, -0.3421F, 0.0468F, 0.7000F, 0.7000F, 3.0000F, new Dilation(0.0F)), ModelTransform.of(0.0000F, -0.2520F, 0.3451F, 0.3927F, 0.0000F, 0.0000F));
        ModelPartData parte_9 = parte_6.addChild("parte_9", ModelPartBuilder.create(), ModelTransform.origin(0.0000F, -0.3000F, 0.4523F));
        ModelPartData parte_9_r1 = parte_9.addChild("parte_9_r1", ModelPartBuilder.create().uv(0, 0).cuboid(-13.7500F, 0.3579F, 0.0468F, 13.3000F, 0.0000F, 10.0000F, EnumSet.of(Direction.DOWN)), ModelTransform.of(7.1000F, -0.3520F, -0.0072F, 0.3927F, 0.0000F, 0.0000F));

        return TexturedModelData.of(modelData, 64, 64);
    }

    @Override
    public void setAngles(DracoPezRenderState state) {
        super.setAngles(state);

        if (state.touchingWater) {
            // Follow the swimming direction (up / down)
            this.dracopez.pitch += state.pitch * (float) (Math.PI / 180.0);
            float headYaw = MathHelper.clamp(state.relativeHeadYaw, -25.0F, 25.0F);
            this.head.yaw += headYaw * (float) (Math.PI / 180.0);
        }

        if (state.activeAnimation == null) {
            return;
        }

        switch (state.activeAnimation) {
            case SWIM -> this.swimAnimation.apply(state.activeAnimationState, state.age, 1f);
            case SWIM_FAST -> this.swimAnimation.apply(state.activeAnimationState, state.age, 2f);
            case IDLE_WATER -> this.idleWaterAnimation.apply(state.activeAnimationState, state.age, 1f);
            case FLOP -> this.flopAnimation.apply(state.activeAnimationState, state.age, 1f);
        }
    }
}
