package dev.threadbreaker;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.resources.Identifier;
import net.fabricmc.fabric.api.event.client.player.ClientPreAttackCallback;

public final class ThreadBreakerClient implements ClientModInitializer {
    private boolean lastHeld;
    private int lastKeys = -1;

    /** id de entidad -> instante (ms) en que deja de estar de rodillas */
    public static final java.util.Map<Integer, Long> KNEELING = new java.util.concurrent.ConcurrentHashMap<>();

    /** igual, pero para jugadores tirados en el suelo */
    public static final java.util.Map<Integer, Long> DOWNED = new java.util.concurrent.ConcurrentHashMap<>();

    /** id de entidad -> {pose, inicio en ms, fin en ms} */
    public static final java.util.Map<Integer, long[]> POSES = new java.util.concurrent.ConcurrentHashMap<>();

    @Override
    public void onInitializeClient() {
        ClientPlayNetworking.registerGlobalReceiver(StunPayload.TYPE, (payload, context) -> {
            KNEELING.remove(payload.entityId());
            DOWNED.remove(payload.entityId());
            POSES.remove(payload.entityId());
            if (payload.ticks() > 0) {
                long now = System.currentTimeMillis();
                long end = now + payload.ticks() * 50L;
                if (payload.pose() == FinisherPose.ID) {
                    FinisherPose.barsUntil = end - 1000;
                    FinisherPose.start(now, payload.ticks());
                }
                if (payload.pose() == 1) DOWNED.put(payload.entityId(), end);
                if (payload.pose() == 0) KNEELING.put(payload.entityId(), end);
                else POSES.put(payload.entityId(), new long[] {payload.pose(), now, end});
            }
        });

        ClientPlayNetworking.registerGlobalReceiver(QtePayload.TYPE, (payload, context) -> QteHud.accept(payload));
        ClientPlayNetworking.registerGlobalReceiver(CinePayload.TYPE, (payload, context) -> CineActor.accept(payload));
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(ThreadBreaker.MOD_ID, "qte"), QteHud::draw);

        // El primer clic pega normal; mantener no rompe bloques
        ClientPreAttackCallback.EVENT.register((client, player, clickCount) ->
                clickCount == 0 && player.getMainHandItem().is(ThreadBreaker.WEAPON));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.player == null) {
                lastHeld = false;
                QteHud.clear();
                CineActor.clear();
                return;
            }
            // en el duelo se mira desde una camara: las teclas se mandan desde aqui
            if (QteHud.active()) {
                int keys = (client.options.keyUp.isDown() ? 1 : 0) | (client.options.keyLeft.isDown() ? 2 : 0)
                        | (client.options.keyDown.isDown() ? 4 : 0) | (client.options.keyRight.isDown() ? 8 : 0);
                if (keys != lastKeys) ClientPlayNetworking.send(new QteKeyPayload(keys));
                lastKeys = keys;
            } else {
                lastKeys = -1;
            }

            boolean held = client.options.keyAttack.isDown()
                    && client.player.getMainHandItem().is(ThreadBreaker.WEAPON);
            if (held != lastHeld) {
                ClientPlayNetworking.send(new HoldPayload(held));
                lastHeld = held;
            }
        });
    }
}
