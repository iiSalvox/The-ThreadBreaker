package dev.threadbreaker;

/** Ajustes del combate (20 ticks = 1 s). */
final class Tuning {
    // probabilidades de reaccion
    static final float EVADE_CHANCE = 0.35f;
    static final float ARROW_CHANCE = 0.25f;
    static final float PEARL_CHANCE = 0.40f;
    static final float COUNTER_CHANCE = 0.30f;
    static final float HEAL_CHANCE = 0.25f;
    static final float ADAPT_CHANCE = 0.40f;    // cambiar de ataque segun como juegue el objetivo

    // esperas
    static final int EVADE_COOLDOWN = 80;
    static final int ARROW_COOLDOWN = 60;
    static final int PEARL_COOLDOWN = 160;
    static final int COUNTER_COOLDOWN = 120;
    static final int HEAL_COOLDOWN = 200;

    // observacion
    static final int MEMORY = 200;              // lo que dura un recuerdo
    static final int PATTERN = 3;               // observaciones para reconocer un patron
    static final int TARGET_HOLD = 40;          // no cambia de objetivo antes
    static final double ARROW_SCAN = 24;
    static final double PEARL_SCAN = 40;

    // revenge (por dano recibido)
    static final float REVENGE_LIMIT = 45f;
    static final float REVENGE_MIN_HIT = 1.5f;  // golpes menores no cuentan
    static final float REVENGE_HIT_CAP = 10f;   // un solo golpe no suma mas
    static final int REVENGE_FORGET = 60;
    static final int REVENGE_COOLDOWN = 200;
    static final int REVENGE_RELEASE = 40;      // aura + guardia + carga = aviso de 2 s
    static final double REVENGE_RADIUS = 6.0;
    static final double REVENGE_SPEED = 1.0;    // bloques por tick de la onda
    static final float REVENGE_DAMAGE = 8f;
    static final double REVENGE_KNOCKBACK = 1.5;
    static final int REVENGE_PARTICLES = 24;    // puntos por anillo

    // combo de 4 golpes: impactos en el clip "quad"
    static final float[] QUAD_DAMAGE = {4f, 4f, 5f, 7f};
    static final int[][] QUAD_WINDOWS = {{8, 13}, {17, 22}, {28, 35}, {46, 53}};
    static final int QUAD_RECOVERY = 40;

    // efectos
    static final boolean MAGIC_CIRCLES = false; // circulos magicos en el desperation move

    // lanzamiento de espada contra perlas
    static final int THROW_WINDUP = 8;
    static final double THROW_SPEED = 1.6;
    static final double THROW_RANGE = 24;
    static final double THROW_ERROR = 1.2;
    static final float THROW_DAMAGE = 6f;

    private Tuning() {}
}
