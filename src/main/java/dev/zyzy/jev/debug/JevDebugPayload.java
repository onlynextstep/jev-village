package dev.zyzy.jev.debug;

import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;

/** A bounded immutable server snapshot; an empty string clears the overlay. */
public record JevDebugPayload(String snapshot) implements CustomPayload {
    public static final int MAX_LENGTH = 4096;
    public static final Id<JevDebugPayload> ID = new Id<>(Identifier.of("jev_minecraft", "debug_hud"));
    public static final PacketCodec<RegistryByteBuf, JevDebugPayload> CODEC = PacketCodec.of(
            (payload, buffer) -> buffer.writeString(payload.snapshot(), MAX_LENGTH),
            buffer -> new JevDebugPayload(buffer.readString(MAX_LENGTH)));

    public JevDebugPayload {
        if (snapshot == null || snapshot.length() > MAX_LENGTH) {
            throw new IllegalArgumentException("Invalid HUD snapshot length");
        }
    }

    @Override public Id<JevDebugPayload> getId() { return ID; }
}
