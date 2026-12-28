package dev.threadbreaker;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Servidor a cliente: como esta el doble de la cinematica y si acaba de recibir un golpe. */
public record CinePayload(int entityId, float pitch, float lift, float hit) implements CustomPacketPayload {
    public static final Type<CinePayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(ThreadBreaker.MOD_ID, "cine"));
    public static final StreamCodec<RegistryFriendlyByteBuf, CinePayload> CODEC =
            StreamCodec.composite(ByteBufCodecs.VAR_INT, CinePayload::entityId,
                    ByteBufCodecs.FLOAT, CinePayload::pitch,
                    ByteBufCodecs.FLOAT, CinePayload::lift,
                    ByteBufCodecs.FLOAT, CinePayload::hit, CinePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
