package dev.threadbreaker;

/** Cuanto dano le entra de verdad: nadie lo funde de un golpe, a flechazos ni en grupo. Sin nada de Minecraft. */
final class Guard {
    private float spent;
    private int start = -100000;

    float filter(float amount, int now, boolean projectile, int players) {
        float d = projectile ? Math.min(Tuning.ARROW_CAP, amount * Tuning.ARROW_RESIST) : amount;
        d = Math.min(Tuning.HIT_CAP, d);
        d /= 1 + Tuning.TEAM_ARMOR * Math.max(0, players - 1);
        if (now - start >= Tuning.BURST_WINDOW) {
            start = now;
            spent = 0;
        }
        float free = Math.max(0, Tuning.BURST_BUDGET - spent);
        spent += d;
        return d <= free ? d : free + (d - free) * Tuning.BURST_EXCESS;
    }
}
