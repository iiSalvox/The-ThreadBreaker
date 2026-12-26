package dev.threadbreaker;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

public record HoldPayload(boolean held) implements CustomPacketPayload {
    public static final Type<HoldPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(ThreadBreaker.MOD_ID, "hold"));
    public static final StreamCodec<RegistryFriendlyByteBuf, HoldPayload> CODEC =
            StreamCodec.composite(ByteBufCodecs.BOOL, HoldPayload::held, HoldPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
