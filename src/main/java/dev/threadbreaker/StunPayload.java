package dev.threadbreaker;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Servidor a cliente: la entidad queda de rodillas durante estos ticks. */
public record StunPayload(int entityId, int ticks, int pose) implements CustomPacketPayload {
    public static final Type<StunPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(ThreadBreaker.MOD_ID, "stun"));
    public static final StreamCodec<RegistryFriendlyByteBuf, StunPayload> CODEC =
            StreamCodec.composite(ByteBufCodecs.VAR_INT, StunPayload::entityId,
                    ByteBufCodecs.VAR_INT, StunPayload::ticks,
                    ByteBufCodecs.VAR_INT, StunPayload::pose, StunPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
