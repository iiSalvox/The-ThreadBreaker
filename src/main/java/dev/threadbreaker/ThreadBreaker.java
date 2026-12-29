package dev.threadbreaker;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ToolMaterial;

public final class ThreadBreaker implements ModInitializer {
    public static final String MOD_ID = "threadbreaker";
    public static Item WEAPON;

    @Override
    public void onInitialize() {
        ResourceKey<Item> key = ResourceKey.create(Registries.ITEM,
                Identifier.fromNamespaceAndPath(MOD_ID, "threadbreaker"));
        // Dano normal: 1 (jugador) + 2 (hierro) + 2 = 5
        WEAPON = Registry.register(BuiltInRegistries.ITEM, key,
                new Item(new Item.Properties().sword(ToolMaterial.IRON, 2.0f, -2.4f).setId(key)));

        PayloadTypeRegistry.serverboundPlay().register(HoldPayload.TYPE, HoldPayload.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(HoldPayload.TYPE,
                (payload, context) -> Combo.setHeld(context.player(), payload.held()));
        Combo.register();

        PayloadTypeRegistry.clientboundPlay().register(StunPayload.TYPE, StunPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(QtePayload.TYPE, QtePayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(CinePayload.TYPE, CinePayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(QteKeyPayload.TYPE, QteKeyPayload.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(QteKeyPayload.TYPE,
                (payload, context) -> UnknownBoss.qteKeys(context.player(), payload.mask()));
        UnknownBoss.register();
    }
}
