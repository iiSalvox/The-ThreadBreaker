package dev.threadbreaker;

import dev.threadbreaker.mixin.EntityAccessor;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/**
 * Desperation move: salta al centro de la arena, lanza la espada, abre los brazos y
 * hace caer pilares de luz. Se corta con un tackle o aguantando un minuto.
 */
final class UnknownDesperation {
    // Ajustes (20 ticks = 1 s)
    static final float TRIGGER = 0.25f;               // fraccion de vida que lo dispara (una vez)
    private static final double ARENA = 50;           // mitad del lado: 100x100 alrededor del spawn
    private static final int LEAP = 30;
    private static final int DURATION = 1200;         // 1 minuto de pilares
    private static final int WARNING = 18;            // aviso en el suelo antes del impacto
    private static final float DAMAGE = 8f;           // magico: ignora armadura; nunca mata
    private static final double RADIUS = 1.8;
    private static final double TACKLE_RANGE = 1.9;
    private static final float TACKLE_DAMAGE = 100f;
    private static final int TACKLE_AFTER = 400;      // 20 s de pilares antes de poder cortarlo

    private enum Stage { LEAP, CAST, RAIN, END, TACKLED }

    private static final class Pillar {
        final Vec3 at;
        int t;
        Pillar(Vec3 at) { this.at = at; }
    }

    private final UnknownBoss boss;
    private final Vec3 center;
    private final Vec3 from;
    private final List<Pillar> pillars = new ArrayList<>();
    private final Random random = new Random();
    private Stage stage = Stage.LEAP;
    private int t;
    private int next;       // ticks hasta el siguiente pilar
    private int age0;       // cuando se abrio el halo
    private int empty;      // ticks sin nadie vivo en la arena
    private UUID floor;                                    // circulo bajo el jefe
    private UUID halo;                                     // circulo vertical a su espalda
    private final List<UUID> orbit = new ArrayList<>();    // cristales a su alrededor
    private final List<UUID> columns = new ArrayList<>();  // corona de columnas

    UnknownDesperation(UnknownBoss boss, Vec3 center) {
        this.boss = boss;
        this.center = center;
        this.from = boss.pos;
        boss.drill(false);
        boss.sound("entity.wither.spawn", boss.pos, 1.4f);
    }

    private List<ServerPlayer> fighters() {
        List<ServerPlayer> in = new ArrayList<>();
        for (ServerPlayer p : boss.players()) {
            Vec3 d = p.position().subtract(center);
            if (boss.canFight(p) && Math.abs(d.x) <= ARENA && Math.abs(d.z) <= ARENA) in.add(p);
        }
        return in;
    }

    /** Devuelve false cuando ha terminado. */
    boolean tick() {
        List<ServerPlayer> players = fighters();
        empty = players.isEmpty() ? empty + 1 : 0;
        if (empty > 100) return false;

        if (stage == Stage.RAIN && t >= TACKLE_AFTER && tackled(players)) return true;
        tickPillars(players);

        switch (stage) {
            case LEAP -> {
                double u = Math.min(1, t / (double) LEAP);
                boss.pose("jump", (int) (u * 20));
                boss.pos = from.add(center.subtract(from).scale(u)).add(0, 4 * 4 * u * (1 - u), 0);
                boss.run(UnknownBoss.fmt("particle minecraft:end_rod %.2f %.2f %.2f 0.3 0.3 0.3 0.01 6 force",
                        boss.pos.x, boss.pos.y + 1.4, boss.pos.z));
                if (++t > LEAP) {
                    boss.pos = center;
                    if (!players.isEmpty()) boss.face(players.get(0).position());
                    shock(center, "fx_ring_gold", 14);
                    boss.sound("item.mace.smash_ground_heavy", center, 0.8f);
                    next(Stage.CAST);
                }
            }
            case CAST -> {
                boss.pose("dm_in", t);
                if (t == 9) boss.sound("item.trident.throw", boss.pos, 0.6f);
                if (t == 8 && Tuning.MAGIC_CIRCLES) summonFloor();
                if (t == boss.length("dm_in") - 1) unleash(players);
                if (t % 3 == 0) {
                    boss.run(UnknownBoss.fmt("particle minecraft:witch %.2f %.2f %.2f 0.8 1.2 0.8 0 25",
                            boss.pos.x, boss.pos.y + 1.4, boss.pos.z));
                }
                aura();
                if (++t >= boss.length("dm_in")) next(Stage.RAIN);
            }
            case RAIN -> {
                boss.pose("dm_loop", t % boss.length("dm_loop"));
                rain(players);
                aura();
                if (t % 20 == 0) {
                    boss.run("title @a actionbar \"Aguanta " + (DURATION - t) / 20 + " s"
                            + (t >= TACKLE_AFTER ? " o embiste a Unknown" : "") + "\"");
                }
                if (++t >= DURATION) {
                    finale();
                    clear();
                    next(Stage.END);
                }
            }
            case END -> {
                boss.pose("dm_out", t);
                return ++t < boss.length("dm_out");
            }
            case TACKLED -> {
                boss.pose("parried", t);
                if (t == 7) {
                    shock(center, "fx_ring", 10);
                    boss.sound("entity.iron_golem.death", center, 0.7f);
                }
                return ++t < boss.length("parried");
            }
        }
        return true;
    }

    private void next(Stage s) {
        stage = s;
        t = 0;
    }

    /** Tackle: chocar con el esprintando o con la lanza cargada. */
    private boolean tackled(List<ServerPlayer> players) {
        for (ServerPlayer p : players) {
            Vec3 to = boss.pos.subtract(p.position());
            double distance = to.horizontalDistance();
            if (distance > TACKLE_RANGE || distance < 0.1 || Math.abs(to.y) > 2.5) continue;
            boolean spear = boss.chargingSpear(p);
            if (!p.isSprinting() && !spear) continue;
            Vec3 v = boss.velocity(p);
            double closing = (v.x * to.x + v.z * to.z) / distance;
            // de frente hacia el, no de pasada mientras esquiva
            if (closing < 0.08 || closing < 0.9 * v.horizontalDistance()) continue;
            boss.face(p.position());
            clear();
            next(Stage.TACKLED);
            boss.damageBoss(TACKLE_DAMAGE);
            boss.sendStun(p.getId(), 26, PlayerPose.TACKLE_ID);
            boss.flash(boss.pos.add(0, 2, 0), "[0.8f,0.95f,1.0f,1.0f]");
            shock(boss.pos.add(0, 1.6, 0), "fx_ring", 9);
            boss.ring(boss.pos.add(0, 1.4, 0), boss.forward(), 2);
            boss.sound("item.shield.block", boss.pos, 0.6f);
            boss.sound("item.mace.smash_ground_heavy", boss.pos, 1.2f);
            boss.run("title @a actionbar \"Ataque interrumpido\"");
            return true;
        }
        return false;
    }

    private void rain(List<ServerPlayer> players) {
        if (--next > 0 || players.isEmpty()) return;
        // cada vez mas seguidos: de 14 ticks al empezar a 6 al final
        next = Math.max(2, (14 - 8 * t / DURATION) / players.size());   // mas gente, mas pilares
        ServerPlayer p = players.get(random.nextInt(players.size()));
        Vec3 at;
        if (random.nextFloat() < 0.6f) {            // a por el jugador, adelantandose a su paso
            Vec3 v = boss.velocity(p);
            at = p.position().add(v.x * 12 + random.nextGaussian(), 0, v.z * 12 + random.nextGaussian());
        } else {                                    // al azar alrededor
            double a = random.nextDouble() * Math.PI * 2, r = 3 + random.nextDouble() * 12;
            at = p.position().add(Math.cos(a) * r, 0, Math.sin(a) * r);
        }
        pillars.add(new Pillar(new Vec3(
                Math.max(center.x - ARENA, Math.min(center.x + ARENA, at.x)), center.y,
                Math.max(center.z - ARENA, Math.min(center.z + ARENA, at.z)))));
    }

    private void tickPillars(List<ServerPlayer> players) {
        Iterator<Pillar> it = pillars.iterator();
        while (it.hasNext()) {
            Pillar pillar = it.next();
            Vec3 at = pillar.at;
            int k = pillar.t++;
            if (k == 0) warn(at);
            if (k < WARNING) {
                if (!Tuning.MAGIC_CIRCLES && k % 3 == 0) edge(at);
                continue;
            }
            strikeDown(at);
            for (ServerPlayer p : players) strike(p, at);
            it.remove();
        }
    }

    /** Aviso: un circulo que se abre y una aguja de luz que baja. */
    private void warn(Vec3 at) {
        boss.sound("block.beacon.activate", at, 2f);
        if (Tuning.MAGIC_CIRCLES) {
            boss.fx.play("magic_circle", at.add(0, 0.07, 0), WARNING + 6, 0, age -> {
                double s = RADIUS / 1.15 * Fx.out(age, 7) * Fx.fade(age, WARNING + 6, 5);
                return new double[] {s, 1, s, 0, age * 0.25, 0, 0};
            });
        }
        boss.fx.play("fx_beam", at, WARNING, 0, age -> {
            double u = Math.min(1, age / (double) (WARNING - 2));
            return new double[] {0.12, 14 * u, 0.12, 16 - 9 * u, age * 0.3, 0, 0};
        });
    }

    /** Borde de la zona de impacto, con particulas. */
    private void edge(Vec3 at) {
        for (int i = 0; i < 12; i++) {
            double a = i * Math.PI / 6;
            boss.run(UnknownBoss.fmt("particle minecraft:end_rod %.2f %.2f %.2f 0 0 0 0 1 force",
                    at.x + Math.cos(a) * RADIUS, at.y + 0.15, at.z + Math.sin(a) * RADIUS));
        }
    }

    private void strikeDown(Vec3 at) {
        boss.fx.play("fx_beam", at, 14, 0, age -> {
            double w = age < 2 ? 4.4 : 3.2 * Fx.fade(age, 14, 9);
            return new double[] {w, 18, w, 9, age * 0.22, 0, 0};
        });
        boss.fx.play("fx_beam_dark", at, 18, 45, age -> {
            double w = 4.6 * Fx.out(age, 5) * Fx.fade(age, 18, 8);
            return new double[] {w, 7, w, 3.5, -age * 0.15, 0, 0};
        });
        boss.fx.play("fx_ring_gold", at.add(0, 0.12, 0), 10, 0, age -> {
            double s = 1 + 6 * Fx.out(age, 9);
            return new double[] {s, 1, s, 0, 0, 0, 0};
        });
        boss.fx.play("fx_flare", at.add(0, 0.5, 0), 8, 0, age -> {
            double s = 4.5 * Fx.out(age, 2) * Fx.fade(age, 8, 6);
            return new double[] {s, s, s, -s / 2, age * 0.4, 0, 0};
        });
        boss.run(UnknownBoss.fmt("particle minecraft:explosion %.2f %.2f %.2f 0.4 0.2 0.4 0 4 force",
                at.x, at.y + 0.5, at.z));
        boss.sound("entity.generic.explode", at, 1.4f);
    }

    private void strike(ServerPlayer p, Vec3 at) {
        Vec3 d = p.position().subtract(at);
        double distance = d.horizontalDistance();
        if (distance > RADIUS * 2.2 || d.y < -2 || d.y > 14) return;
        if (distance > RADIUS) {            // por los pelos: rueda para apartarse
            boss.sendStun(p.getId(), 16, PlayerPose.DIVE_ID);
            return;
        }
        float safe = Math.min(DAMAGE, p.getHealth() - 1f);   // deja siempre medio corazon
        if (safe <= 0) return;
        ((EntityAccessor) p).tb$setInvulnerableTime(0);
        boss.run(UnknownBoss.fmt("damage %s %.1f minecraft:magic", p.getUUID(), safe));
        boss.sendStun(p.getId(), 44, PlayerPose.LAUNCH_ID);
    }

    private void shock(Vec3 at, String model, double size) {
        boss.fx.play(model, at.add(0, 0.1, 0), 14, 0, age -> {
            double s = 0.2 + size * Fx.out(age, 13);
            return new double[] {s, 1, s, 0, age * 0.1, 0, 0};
        });
    }

    private void summonFloor() {
        floor = boss.display("magic_circle", center.add(0, 0.04, 0), UnknownBoss.transform(0, 0, 0, 0.1, 1, 0.1));
        boss.sound("block.end_portal.spawn", center, 1.4f);
    }

    /** La espada llega arriba: se abre el halo y sube la corona de columnas y cristales. */
    private void unleash(List<ServerPlayer> players) {
        boss.flash(center.add(0, 4, 0), "[1.0f,0.92f,0.7f,1.0f]");
        shock(center, "fx_ring_gold", 22);
        boss.sound("entity.lightning_bolt.thunder", center, 0.8f);
        boss.sound("block.beacon.power_select", center, 0.6f);
        if (Tuning.MAGIC_CIRCLES) {
            halo = boss.display("magic_circle", center, UnknownBoss.transform(0, 0, 0, 0.1, 0.1, 0.1));
        }
        for (int k = 0; k < 8; k++) {
            columns.add(boss.display(k % 2 == 0 ? "fx_beam" : "fx_beam_dark", column(k),
                    UnknownBoss.transform(0, 0, 0, 0.1, 0.1, 0.1)));
            orbit.add(boss.display("crystal_" + (k % 4), column(k), UnknownBoss.transform(0, 0, 0, 0.1, 0.1, 0.1)));
        }
        age0 = boss.age();
        for (ServerPlayer p : players) {
            if (p.position().distanceToSqr(center) < 400) boss.sendStun(p.getId(), 30, PlayerPose.GUARD_ID);
        }
    }

    private Vec3 column(int k) {
        double a = k * Math.PI / 4 + Math.PI / 8;
        return center.add(Math.cos(a) * 6.6, 0, Math.sin(a) * 6.6);
    }

    private void aura() {
        int now = boss.age();
        if (floor != null) {
            double s = Math.max(0.05, 6.6 * Fx.out(t + (stage == Stage.RAIN ? 40 : 0) - 8, 20));
            boss.reshape(floor, UnknownBoss.transform(0, 0, 0, s, 1, s));
            boss.teleport(floor, center.add(0, 0.04, 0), now * 1.5f % 360);
        }
        if (columns.isEmpty()) return;
        double k = Fx.out(now - age0, 14);
        if (halo != null) {
            // vertical, detras del jefe y girando sobre su eje
            double spin = now * 0.04;
            boss.reshape(halo, UnknownBoss.fmt("transformation:{translation:[0f,0f,-1.6f],"
                    + "left_rotation:[%.4ff,%.4ff,%.4ff,%.4ff],right_rotation:[0f,0f,0f,1f],scale:[%.3ff,1f,%.3ff]}",
                    Math.cos(spin / 2) * 0.7071, -Math.sin(spin / 2) * 0.7071, Math.sin(spin / 2) * 0.7071,
                    Math.cos(spin / 2) * 0.7071, Math.max(0.05, 2.6 * k), Math.max(0.05, 2.6 * k)));
            boss.teleport(halo, boss.pos.add(0, 3.3, 0), boss.yaw);
        }
        for (int i = 0; i < columns.size(); i++) {
            double pulse = 1 + 0.18 * Math.sin(now * 0.5 + i);
            double h = Math.max(0.1, 11 * k);
            boss.reshape(columns.get(i), UnknownBoss.transform(0, h / 2, 0, 1.5 * pulse, h, 1.5 * pulse));
            double y = 1.6 + 2.2 * k + 0.45 * Math.sin(now * 0.13 + i * 1.7);
            double s = Math.max(0.05, 0.85 * k);
            boss.reshape(orbit.get(i), UnknownBoss.transform(0, 0, 0, s, s, s));
            double a = now * 0.035 + i * Math.PI / 4;
            boss.teleport(orbit.get(i), center.add(Math.cos(a) * 4.2, y, Math.sin(a) * 4.2), now * 7 % 360);
        }
        if (now % 2 == 0) {
            boss.run(UnknownBoss.fmt("particle minecraft:end_rod %.2f %.2f %.2f 3 0.2 3 0.06 5 force",
                    center.x, center.y + 0.5, center.z));
        }
    }

    /** Aguantaste el minuto: todo se recoge en un pilar central. */
    private void finale() {
        boss.flash(center.add(0, 3, 0), "[1.0f,1.0f,1.0f,1.0f]");
        shock(center, "fx_ring_gold", 30);
        boss.fx.play("fx_beam", center, 24, 0, age -> {
            double w = 9 * Fx.fade(age, 24, 18);
            return new double[] {w, 24, w, 12, age * 0.2, 0, 0};
        });
        boss.sound("block.beacon.deactivate", center, 0.8f);
        boss.sound("entity.generic.explode", center, 0.6f);
    }

    private void clear() {
        pillars.clear();
        if (floor != null) boss.kill(floor);
        if (halo != null) boss.kill(halo);
        columns.forEach(boss::kill);
        orbit.forEach(boss::kill);
        columns.clear();
        orbit.clear();
        floor = null;
        halo = null;
    }

    void finish() {
        clear();
        boss.drill(false);
    }
}
