package com.jordi.trikivalscreatures.client.input;

import com.jordi.trikivalscreatures.TrikiValsCreatures;
import com.jordi.trikivalscreatures.entity.core.RiderKey;
import com.jordi.trikivalscreatures.network.RiderKeyPayload;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.util.Identifier;

/**
 * Mount keys (Options > Controls > Key Binds > TrikiVals Creatures). A press runs the action on the
 * rider's client right away (it moves the mount) and tells the server, which runs it too.
 */
@Environment(EnvType.CLIENT)
public final class ModKeyBindings {
    private ModKeyBindings() {}

    public static final KeyBinding.Category CATEGORY =
            KeyBinding.Category.create(Identifier.of(TrikiValsCreatures.MOD_ID, "creatures"));

    public static final KeyBinding TOGGLE_CLIMB = KeyBindingHelper.registerKeyBinding(new KeyBinding(
            "key." + TrikiValsCreatures.MOD_ID + ".toggle_climb", InputUtil.Type.KEYSYM, InputUtil.GLFW_KEY_R, CATEGORY));

    public static void register() {
        ClientTickEvents.END_CLIENT_TICK.register(ModKeyBindings::tick);
        RiderKeyPayload.setClientSender(key -> ClientPlayNetworking.send(new RiderKeyPayload(key)));
    }

    private static void tick(MinecraftClient client) {
        while (TOGGLE_CLIMB.wasPressed()) {
            press(client, RiderKey.CLIMB);
        }
    }

    private static void press(MinecraftClient client, RiderKey key) {
        if (client.player == null || client.player.getControllingVehicle() == null) {
            return; // not riding: the key does nothing
        }
        RiderKeyPayload.handle(client.player, key);
        ClientPlayNetworking.send(new RiderKeyPayload(key));
    }
}
