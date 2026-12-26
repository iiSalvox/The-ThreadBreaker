package dev.threadbreaker;

import dev.threadbreaker.mixin.EntityAccessor;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/**
 * Combo largo del jefe sobre un jugador real.
 * Parte A: dos tajos, slapshot, salto y remate. El jugador queda libre al levantarse.
 * Persecucion: el jefe corre; si el jugador escapa de la patada, el combo termina.
 * Parte B: roundhouse, punos, rafaga, bofetada y golpe de rayo negro.
 */
final class UnknownRush {
    // Dano sin armadura. Solo el golpe final puede matar.
    private static final float SLASH = 1f, SLAPSHOT = 1f, SMASH = 1f, GROUND = 1f;
    private static final float KICK = 2f, PUNCH = 0.4f, FINISHER = 5f;

    // Ticks dentro de cada parte (salen de la cinematica, 20 ticks = 1 s)
    private static final int SLASH_1 = 7, SLASH_2 = 14, LAUNCH = 29, AIR_HIT = 46, IMPACT = 51, RELEASE_A = 71;
    private static final int KICK_HIT = 8, FINAL_HIT = 129, RELEASE_B = 152;
    private static final int[] PUNCHES = {28, 35, 42, 47, 52, 61, 69, 72, 75, 78, 81, 84, 87, 90, 93, 96, 105};

    private enum Stage { APPROACH, A, CHASE, B }

    private final UnknownBoss boss;
    private final UUID targetId;
    private final List<UUID> bolts = new ArrayList<>();
    private Stage stage = Stage.APPROACH;
    private Vec3 origin;
    private Vec3 dir;
    private int t;

    UnknownRush(UnknownBoss boss, ServerPlayer target) {
        this.boss = boss;
        this.targetId = target.getUUID();
    }

    /** Devuelve false cuando el combo ha terminado o se ha cortado. */
    boolean tick() {
        ServerPlayer p = boss.player(targetId);
        if (p == null || !boss.canFight(p)) return false;
        return switch (stage) {
            case APPROACH -> approach(p, 2.2, "run", Stage.A);
            case A -> partA(p);
            case CHASE -> approach(p, 2.0, "run_back", Stage.B);
            case B -> partB(p);
        };
    }

    void finish() {
        bolts.forEach(boss::kill);
        bolts.clear();
        ServerPlayer p = boss.player(targetId);
        if (p != null) boss.sendStun(p.getId(), 0, 0);
    }

    private boolean approach(ServerPlayer p, double range, String clip, Stage next) {
        boss.face(p.position());
        Vec3 offset = p.position().subtract(boss.pos);
        if (offset.horizontalDistance() > range) {
            boss.pos = boss.pos.add(boss.forward().scale(0.42));
            boss.pose(clip, t % 10);
            return t++ < 100;
        }
        stage = next;
        t = 0;
        dir = boss.forward();
        anchor(p, next == Stage.A ? "rush_a" : "rush_b", 0);
        return true;
    }

    /** Coloca la escena para que el jugador de la animacion coincida con el real. */
    private void anchor(ServerPlayer p, String path, int frame) {
        double x = boss.path(path, frame)[2];
        origin = new Vec3(p.getX() - dir.x * x, boss.pos.y, p.getZ() - dir.z * x);
    }

    private Vec3 at(double forward, double up) {
        return origin.add(dir.x * forward, up, dir.z * forward);
    }

    private boolean connects(ServerPlayer p) {
        Vec3 offset = p.position().subtract(boss.pos);
        Vec3 look = p.getLookAngle();
        boolean shielded = p.isBlocking() && look.x * offset.x + look.z * offset.z < 0;   // solo de frente
        return offset.horizontalDistance() <= 3.5 && Math.abs(offset.y) < 2.5 && !shielded;
    }

    private void move(String path, int frame) {
        double[] v = boss.path(path, frame);
        boss.pos = at(v[0], v[1]);
    }

    private void hold(ServerPlayer p, String path, int frame) {
        double[] v = boss.path(path, frame);
        Vec3 to = at(v[2], v[3]);
        boss.run(UnknownBoss.fmt("tp %s %.3f %.3f %.3f", targetId, to.x, to.y, to.z));
        p.fallDistance = 0;
    }

    private boolean partA(ServerPlayer p) {
        move("rush_a", t);
        boss.pose("rush_a", t);
        if (t == SLASH_1) {
            if (!connects(p)) return false;   // esquivado o bloqueado
            anchor(p, "rush_a", t);
        }
        if (t >= SLASH_1 && t <= RELEASE_A) hold(p, "rush_a", t);
        if (t == SLASH_1 || t == SLASH_2) strike(p, SLASH, "sweep_attack", "entity.player.attack.sweep");
        if (t == LAUNCH) strike(p, SLAPSHOT, "crit", "entity.player.attack.knockback");
        if (t == AIR_HIT) strike(p, SMASH, "sweep_attack", "entity.player.attack.strong");
        if (t == IMPACT) {
            strike(p, GROUND, "explosion", "item.mace.smash_ground_heavy");
            boss.sendStun(p.getId(), RELEASE_A - IMPACT, 1);
        }
        if (++t >= boss.length("rush_a")) {
            stage = Stage.CHASE;
            t = 0;
        }
        return true;
    }

    private boolean partB(ServerPlayer p) {
        move("rush_b", t);
        boss.pose("rush_b", t);
        if (t == KICK_HIT) {
            if (!connects(p)) return false;
            anchor(p, "rush_b", t);
            strike(p, KICK, "crit", "entity.player.attack.crit");
        }
        if (t >= KICK_HIT && t <= RELEASE_B) hold(p, "rush_b", t);
        for (int punch : PUNCHES) {
            if (t == punch) strike(p, PUNCH, "crit", "entity.player.attack.strong");
        }
        // carga del rayo en el puno
        if (t >= FINAL_HIT - 18 && t < FINAL_HIT) {
            Vec3 fist = boss.pos.add(dir.x * 0.6, 1.4, dir.z * 0.6);
            boss.run(UnknownBoss.fmt("particle minecraft:reverse_portal %.2f %.2f %.2f 0.15 0.15 0.15 0.03 8",
                    fist.x, fist.y, fist.z));
        }
        if (t == FINAL_HIT) {
            blackFlash(p);
            boss.ring(p.position().add(0, 1.2, 0), dir, 1.4);
            boss.sendStun(p.getId(), RELEASE_B - FINAL_HIT, 1);
        }
        if (t > FINAL_HIT && t <= FINAL_HIT + 16) flicker(t - FINAL_HIT);
        return ++t < boss.length("rush_b");
    }

    private void strike(ServerPlayer p, float damage, String particle, String sound) {
        // los golpes intermedios dejan siempre al menos 1 de vida
        float safe = Math.min(damage, p.getHealth() - 1f);
        if (safe > 0) {
            ((EntityAccessor) p).tb$setInvulnerableTime(0);
            boss.hurt(p, safe);
        }
        Vec3 at = p.position().add(0, 1.2, 0);
        boss.run(UnknownBoss.fmt("particle minecraft:%s %.2f %.2f %.2f 0.25 0.25 0.25 0 %d",
                particle, at.x, at.y, at.z, particle.equals("crit") ? 12 : 1));
        boss.run(UnknownBoss.fmt("playsound minecraft:%s hostile @a %.2f %.2f %.2f 1 0.9", sound, at.x, at.y, at.z));
        if (damage >= 1f) boss.ring(at, dir, 0.7);
    }

    private Vec3 flashAt;

    private void blackFlash(ServerPlayer p) {
        flashAt = p.position().add(0, 1.2, 0);
        ((EntityAccessor) p).tb$setInvulnerableTime(0);
        boss.hurt(p, FINISHER);
        bolts.add(boss.display("black_bolt_0", flashAt, UnknownBoss.transform(0, 0, 0, 0.5, 0.5, 0.5)));
        boss.run("effect give " + targetId + " minecraft:darkness 2 0 true");
        boss.run(UnknownBoss.fmt("particle minecraft:squid_ink %.2f %.2f %.2f 0.3 0.3 0.3 0.4 60",
                flashAt.x, flashAt.y, flashAt.z));
        boss.run(UnknownBoss.fmt("playsound minecraft:entity.lightning_bolt.thunder hostile @a %.2f %.2f %.2f 2 0.6",
                flashAt.x, flashAt.y, flashAt.z));
        boss.run(UnknownBoss.fmt("playsound minecraft:entity.generic.explode hostile @a %.2f %.2f %.2f 1.5 0.6",
                flashAt.x, flashAt.y, flashAt.z));
    }

    private void flicker(int age) {
        if (bolts.isEmpty()) return;
        if (age == 16) {
            bolts.forEach(boss::kill);
            bolts.clear();
            return;
        }
        UUID bolt = bolts.get(0);
        double size = age < 4 ? 0.5 + age : 4.5 - (age - 4) * 0.25;
        boss.reshape(bolt, UnknownBoss.transform(0, 0, 0, size, size, size));
        if (age % 2 == 0) {
            boss.run("data merge entity " + bolt + " {" + UnknownBoss.item("black_bolt_" + (age / 2 % 2)) + "}");
            boss.teleport(bolt, flashAt, age * 47 % 360);
        }
    }
}
