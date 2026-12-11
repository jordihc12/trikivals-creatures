package com.jordi.tvcbench.mixin;

import com.jordi.tvcbench.FrameRecorder;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.Frustum;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.client.render.WorldRenderer;
import net.minecraft.client.render.state.WorldRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Entities actually drawn this frame (inside the frustum and render distance). The F3 "E:" counter
 * reads the same list, but the list is cleared at the end of every world render, so it can't be read
 * from a client tick: we read it right after it is filled.
 */
@Mixin(WorldRenderer.class)
public abstract class WorldRendererMixin {
	@Inject(method = "fillEntityRenderStates", at = @At("RETURN"))
	private void tvcbench$countRendered(Camera camera, Frustum frustum, RenderTickCounter tickCounter, WorldRenderState state,
			CallbackInfo ci) {
		FrameRecorder.onEntitiesRendered(state.entityRenderStates.size());
	}
}
