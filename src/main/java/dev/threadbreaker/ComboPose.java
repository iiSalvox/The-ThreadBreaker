package dev.threadbreaker;

import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;

/** Tick del combo (con fraccion) que se pasa al modelo del jugador. Solo cliente. */
public final class ComboPose {
    public static final RenderStateDataKey<Float> TICK =
            RenderStateDataKey.create(() -> "threadbreaker:combo_tick");
    public static final RenderStateDataKey<float[]> QTE =
            RenderStateDataKey.create(() -> "threadbreaker:qte_pose");
    /** Doble de la cinematica: {inclinacion, altura, golpe, golpe lateral, reloj}. */
    public static final RenderStateDataKey<float[]> CINE =
            RenderStateDataKey.create(() -> "threadbreaker:cine");
    public static final RenderStateDataKey<Boolean> KNEEL =
            RenderStateDataKey.create(() -> "threadbreaker:kneel");
}
