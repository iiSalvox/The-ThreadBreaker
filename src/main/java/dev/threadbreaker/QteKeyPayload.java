package dev.threadbreaker;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Cliente a servidor: que teclas de movimiento estan apretadas durante el duelo (bits W, A, S, D). */
public record QteKeyPayload(int mask) implements CustomPacketPayload {
    public static final Type<QteKeyPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(ThreadBreaker.MOD_ID, "qte_key"));
    public static final StreamCodec<RegistryFriendlyByteBuf, QteKeyPayload> CODEC =
            StreamCodec.composite(ByteBufCodecs.VAR_INT, QteKeyPayload::mask, QteKeyPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
