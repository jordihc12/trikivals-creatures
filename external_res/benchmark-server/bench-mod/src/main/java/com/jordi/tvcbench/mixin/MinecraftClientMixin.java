package com.jordi.tvcbench.mixin;

import com.jordi.tvcbench.FrameRecorder;
import net.minecraft.client.MinecraftClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Frame and client tick timing. render(boolean) runs once per frame on the render thread,
 * so the time between two HEAD calls is the full frame time (what the player feels).
 * tick() runs 0..n times inside a frame; its time is added to the current frame.
 */
@Mixin(MinecraftClient.class)
public abstract class MinecraftClientMixin {
	@Inject(method = "render", at = @At("HEAD"))
	private void tvcbench$frameStart(boolean tick, CallbackInfo ci) {
		FrameRecorder.onFrameStart();
	}

	@Inject(method = "tick", at = @At("HEAD"))
	private void tvcbench$tickStart(CallbackInfo ci) {
		FrameRecorder.onClientTickStart();
	}

	@Inject(method = "tick", at = @At("RETURN"))
	private void tvcbench$tickEnd(CallbackInfo ci) {
		FrameRecorder.onClientTickEnd();
	}
}
