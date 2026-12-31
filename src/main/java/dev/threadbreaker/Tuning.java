package dev.threadbreaker;

/** Ajustes del combate (20 ticks = 1 s). */
final class Tuning {
    // CHAOS BREAKER
    static final double CHAOS_RADIUS = 9;       // radio del crater (0 = no rompe bloques)
    static final double CHAOS_DEPTH = 5;
    static final float CHAOS_DAMAGE = 40f;      // a los demas que pille la explosion

    // probabilidades de reaccion
    static final float EVADE_CHANCE = 0.45f;
    static final float ARROW_CHANCE = 0.90f;
    static final float PEARL_CHANCE = 0.40f;
    static final float COUNTER_CHANCE = 0.55f;
    static final float HEAL_CHANCE = 0.25f;
    static final float ADAPT_CHANCE = 0.40f;    // cambiar de ataque segun como juegue el objetivo

    // onda de choque contra grupos
    static final int SHOCK_WINDOW = 60;         // 2 jugadores golpeando en 3 s la activan
    static final int SHOCK_COOLDOWN = 400;      // como mucho una cada 20 s
    static final double SHOCK_RADIUS = 12;
    static final int SHOCK_STUN = 60;           // 3 s inmovilizados

    // adaptacion
    static final float ADAPT_STEP = 50f;        // dano de un mismo tipo para el primer nivel
    static final float ADAPT_STEP_UP = 20f;     // cada nivel cuesta esto mas
    static final int ADAPT_FORGET = 900;        // 45 s sin sufrirlo: pierde un nivel
    static final int ADAPT_FORGET_NEXT = 600;   // y otro cada 30 s

    // esquiva cuerpo a cuerpo
    static final float DODGE_BASE = 0.20f;      // al primer golpe
    static final float DODGE_LEARN = 0.20f;     // por cada golpe repetido al mismo ritmo
    static final float DODGE_MAX = 0.85f;
    static final int DODGE_AFTER = 3;           // tras tantos golpes encajados, esquiva seguro

    // esperas
    static final int EVADE_COOLDOWN = 30;
    static final int ARROW_COOLDOWN = 8;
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
    static final float REVENGE_LIMIT = 40f;
    static final float REVENGE_MIN_HIT = 5f;    // lo minimo que suma un golpe (8 golpes como mucho)
    static final float REVENGE_HIT_CAP = 10f;   // un solo golpe no suma mas
    static final int REVENGE_FORGET = 100;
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

    // aguante
    static final float HIT_CAP = 30f;           // ni un mazazo quita mas
    static final float ARROW_RESIST = 0.5f;     // los proyectiles le hacen la mitad
    static final float ARROW_CAP = 8f;
    static final double ARROW_FAR = 16;         // de mas lejos los desvia siempre
    static final float TEAM_ARMOR = 0.35f;      // por cada jugador de mas
    static final int BURST_WINDOW = 200;        // en 10 s...
    static final float BURST_BUDGET = 180f;     // ...a partir de este dano...
    static final float BURST_EXCESS = 0.2f;     // ...solo le entra la quinta parte

    // caza
    static final double HUNT_SPEED = 0.36;      // mas rapido que un jugador esprintando
    static final double HUNT_FROM = 8;
    static final int HUNT_COOLDOWN = 80;        // salto sobre quien dispara o huye
    static final int FLINCH_COOLDOWN = 60;      // no se le puede tener aturdido a golpes

    // botin al morir
    static final float WEAPON_DROP_CHANCE = 0.25f;

    private Tuning() {}

    // finisher: vida a la que se rinde (0.01 = 1 %) y cuanto le empujan
    static final float FINISHER_HP = 0.01f;
    static final double FINISHER_PUSH = 6;
}
