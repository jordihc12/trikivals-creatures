package com.jordi.trikivalscreatures.network;

import com.jordi.trikivalscreatures.TrikiValsCreatures;
import com.jordi.trikivalscreatures.entity.core.CreatureHost;
import com.jordi.trikivalscreatures.entity.core.RiderKey;
import io.netty.buffer.ByteBuf;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;

/** Client to server: the rider pressed a mount key ({@link RiderKey}). */
public record RiderKeyPayload(RiderKey key) implements CustomPayload {
    public static final CustomPayload.Id<RiderKeyPayload> ID =
            new CustomPayload.Id<>(Identifier.of(TrikiValsCreatures.MOD_ID, "rider_key"));

    private static final RiderKey[] KEYS = RiderKey.values();
    public static final PacketCodec<ByteBuf, RiderKeyPayload> CODEC = PacketCodecs.VAR_INT.xmap(
            index -> new RiderKeyPayload(KEYS[Math.floorMod(index, KEYS.length)]),
            payload -> payload.key().ordinal());

    @Override
    public CustomPayload.Id<? extends CustomPayload> getId() {
        return ID;
    }

    /** Common init (both sides): the packet type and the server receiver. */
    public static void register() {
        PayloadTypeRegistry.playC2S().register(ID, CODEC);
        ServerPlayNetworking.registerGlobalReceiver(ID, (payload, context) -> handle(context.player(), payload.key()));
    }

    // Set by the client init; the common code can't use client classes directly
    private static java.util.function.Consumer<RiderKey> clientSender = key -> {};

    public static void setClientSender(java.util.function.Consumer<RiderKey> sender) {
        clientSender = sender;
    }

    /** Client only: tells the server about something the rider's client decided (no-op on a server). */
    public static void sendFromClient(RiderKey key) {
        clientSender.accept(key);
    }

    /** Passes the key to the traits of the mount the player controls. Used on both sides. */
    public static boolean handle(PlayerEntity rider, RiderKey key) {
        Entity vehicle = rider.getControllingVehicle();
        return vehicle instanceof CreatureHost host && host.traits().onRiderKey(rider, key);
    }
}
