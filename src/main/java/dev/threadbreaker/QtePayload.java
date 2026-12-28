package dev.threadbreaker;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Servidor a cliente: estado del duelo para el HUD. */
public record QtePayload(int key, int index, float share, float time, int state) implements CustomPacketPayload {
    public static final Type<QtePayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(ThreadBreaker.MOD_ID, "qte"));
    public static final StreamCodec<RegistryFriendlyByteBuf, QtePayload> CODEC =
            StreamCodec.composite(ByteBufCodecs.VAR_INT, QtePayload::key,
                    ByteBufCodecs.VAR_INT, QtePayload::index,
                    ByteBufCodecs.FLOAT, QtePayload::share,
                    ByteBufCodecs.FLOAT, QtePayload::time,
                    ByteBufCodecs.VAR_INT, QtePayload::state, QtePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
