package dev.threadbreaker;

import java.util.HashMap;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

/** Memoria y decisiones del jefe. Sin nada de Minecraft. */
final class Tactics {
    enum Habit { MELEE, BACK, RANGED, RETREAT }
    enum Reaction { EVADE, ARROW, PEARL, COUNTER, HEAL }
    enum Plan { KEEP, GAP_CLOSE, BACKSTEP }

    private static final class Memory {
        final float[] habits = new float[Habit.values().length];
        float damage;
        int lastHit = -1000;    // ritmo de sus golpes
        int gap;
        int rhythm;             // golpes seguidos a intervalos parecidos
        int landed;             // golpes que le ha dado desde la ultima esquiva
    }

    private final Random random;
    private final Map<UUID, Memory> players = new HashMap<>();
    private final int[] wait = new int[Reaction.values().length];
    private UUID target;
    private final Map<UUID, Integer> turns = new HashMap<>();   // cuando le toco a cada uno
    private int turn;
    private int held;

    Tactics(Random random) {
        this.random = random;
    }

    private Memory memory(UUID id) {
        return players.computeIfAbsent(id, k -> new Memory());
    }

    void observe(UUID id, Habit habit) {
        float[] h = memory(id).habits;
        h[habit.ordinal()] = Math.min(Tuning.PATTERN * 2, h[habit.ordinal()] + 1);
    }

    void damagedBy(UUID id, float amount) {
        memory(id).damage += amount;
    }

    /** Hace falta verlo varias veces, y se olvida con el tiempo. */
    boolean knows(UUID id, Habit habit) {
        Memory m = players.get(id);
        return m != null && m.habits[habit.ordinal()] >= Tuning.PATTERN - 0.5f;
    }

    void tick() {
        float fade = 1f / Tuning.MEMORY;
        for (Memory m : players.values()) {
            for (int i = 0; i < m.habits.length; i++) m.habits[i] = Math.max(0, m.habits[i] - fade);
            m.damage *= 0.99f;
        }
        for (int i = 0; i < wait.length; i++) if (wait[i] > 0) wait[i]--;
        held++;
    }

    /**
     * Le llega un golpe cuerpo a cuerpo: true si lo esquiva. Cuanto mas regular es el ritmo del
     * jugador, mejor lo lee, y nunca se traga mas de unos pocos seguidos.
     */
    boolean dodge(UUID id, int now, boolean behind, float bonus) {
        Memory m = memory(id);
        int gap = now - m.lastHit;
        m.rhythm = gap < 80 && Math.abs(gap - m.gap) <= 6 ? m.rhythm + 1 : 0;
        m.gap = gap;
        m.lastHit = now;
        float chance = Math.min(Tuning.DODGE_MAX,
                Tuning.DODGE_BASE + Tuning.DODGE_LEARN * m.rhythm + (behind ? 0.25f : 0) + bonus);
        boolean ready = wait[Reaction.EVADE.ordinal()] == 0;
        if (ready && (m.landed >= Tuning.DODGE_AFTER || random.nextFloat() < chance)) {
            m.landed = 0;
            wait[Reaction.EVADE.ordinal()] = Tuning.EVADE_COOLDOWN;
            return true;
        }
        m.landed++;
        return false;
    }

    /** Tira el dado; si sale, la reaccion queda en espera. */
    boolean roll(Reaction reaction) {
        if (wait[reaction.ordinal()] > 0) return false;
        float chance = switch (reaction) {
            case EVADE -> Tuning.EVADE_CHANCE;
            case ARROW -> Tuning.ARROW_CHANCE;
            case PEARL -> Tuning.PEARL_CHANCE;
            case COUNTER -> Tuning.COUNTER_CHANCE;
            case HEAL -> Tuning.HEAL_CHANCE;
        };
        if (random.nextFloat() >= chance) return false;
        wait[reaction.ordinal()] = switch (reaction) {
            case EVADE -> Tuning.EVADE_COOLDOWN;
            case ARROW -> Tuning.ARROW_COOLDOWN;
            case PEARL -> Tuning.PEARL_COOLDOWN;
            case COUNTER -> Tuning.COUNTER_COOLDOWN;
            case HEAL -> Tuning.HEAL_COOLDOWN;
        };
        return true;
    }

    /** Amenaza: cercania, dano reciente y si esta a la espalda. */
    double threat(UUID id, double distance, boolean behind) {
        Memory m = players.get(id);
        double damage = m == null ? 0 : m.damage;
        return 20.0 / (distance + 2) + damage * 0.15 + (behind && distance < 5 ? 3 : 0);
    }

    void attacked(UUID id) {
        turns.put(id, ++turn);
    }

    /** Solo: el de siempre. En grupo: a quien lleva mas tiempo sin atacar, para que nadie se libre. */
    UUID choose(Map<UUID, Double> threats) {
        if (threats.size() > 1) {
            UUID next = null;
            for (UUID id : threats.keySet()) {
                int mine = turns.getOrDefault(id, 0), its = next == null ? 0 : turns.getOrDefault(next, 0);
                if (next == null || mine < its || mine == its && threats.get(id) > threats.get(next)) next = id;
            }
            target = next;
            return next;
        }
        UUID best = null;
        for (Map.Entry<UUID, Double> e : threats.entrySet()) {
            if (best == null || e.getValue() > threats.get(best)) best = e.getKey();
        }
        Double current = target == null ? null : threats.get(target);
        boolean keep = current != null && (held < Tuning.TARGET_HOLD || threats.get(best) < current * 1.4);
        if (!keep && best != null) {
            target = best;
            held = 0;
        }
        return threats.containsKey(target) ? target : best;
    }

    Plan plan(UUID id, double distance, int around) {
        if (random.nextFloat() >= Tuning.ADAPT_CHANCE) return Plan.KEEP;
        if (around >= 2) return Plan.BACKSTEP;
        if (distance > 6 && (knows(id, Habit.RANGED) || knows(id, Habit.RETREAT))) return Plan.GAP_CLOSE;
        if (distance < 4 && knows(id, Habit.BACK)) return Plan.BACKSTEP;
        return Plan.KEEP;
    }

    void forget(UUID id) {
        players.remove(id);
        if (id.equals(target)) target = null;
    }

    /**
     * Donde caera una perla (gravedad 0,03 y rozamiento 0,99) a la altura floor.
     * Devuelve {x, z, ticks} o null si no baja en 100 ticks.
     */
    static double[] landing(double x, double y, double z, double vx, double vy, double vz, double floor) {
        for (int t = 1; t <= 100; t++) {
            vy -= 0.03;
            vx *= 0.99;
            vy *= 0.99;
            vz *= 0.99;
            x += vx;
            y += vy;
            z += vz;
            if (y <= floor && vy < 0) return new double[] {x, z, t};
        }
        return null;
    }
}
