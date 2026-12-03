package com.jordi.trikivalscreatures.mixin.client;

import com.jordi.trikivalscreatures.entity.core.CreatureHost;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerInteractionManager;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The inventory key (E) while riding: vanilla opens the mount's storage for every mount type that can have one.
 * Our base classes are shared by every creature, so for them E opens the mount's storage only when a trait says
 * this creature has one right now (StorageMountTrait with storage attached); otherwise the player's own inventory.
 */
@Mixin(ClientPlayerInteractionManager.class)
public abstract class ClientPlayerInteractionManagerMixin {
    @Shadow
    @Final
    private MinecraftClient client;

    @Inject(method = "hasRidingInventory", at = @At("HEAD"), cancellable = true)
    private void trikivals$creatureRidingInventory(CallbackInfoReturnable<Boolean> cir) {
        if (this.client.player == null) return;
        Entity vehicle = this.client.player.getVehicle();
        if (vehicle instanceof CreatureHost host) {
            cir.setReturnValue(host.traits().hasRidingInventory());
        }
    }
}
