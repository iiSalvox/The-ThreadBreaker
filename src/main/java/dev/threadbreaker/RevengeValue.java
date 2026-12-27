package dev.threadbreaker;

/** Revenge value: acumula el dano recibido; al llegar al limite, el jefe puede contraatacar. */
final class RevengeValue {
    private float value;
    private int quiet;
    private int lock;

    void hit(float damage) {
        if (lock > 0 || damage <= 0) return;
        // cada golpe cuenta, aunque sea flojo (espadazos sin recargar)
        value += Math.max(Tuning.REVENGE_MIN_HIT, Math.min(damage, Tuning.REVENGE_HIT_CAP));
        quiet = 0;
    }

    void tick() {
        if (lock > 0) lock--;
        if (value > 0 && ++quiet >= Tuning.REVENGE_FORGET) reset();
    }

    boolean full() {
        return value >= Tuning.REVENGE_LIMIT;
    }

    void reset() {
        value = 0;
        quiet = 0;
    }

    /** Se gasta: no vuelve a acumular hasta que pase la espera. */
    void spend() {
        reset();
        lock = Tuning.REVENGE_COOLDOWN;
    }
}
