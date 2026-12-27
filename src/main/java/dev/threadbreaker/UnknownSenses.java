package dev.threadbreaker;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Lo que el jefe ve: jugadores, flechas y perlas. */
final class UnknownSenses {
    final Tactics tactics = new Tactics(new Random());
    private final UnknownBoss boss;
    private final Random random = new Random();
    int count;                                          // jugadores a la vista
    private final Set<UUID> seen = new HashSet<>();     // cada proyectil se decide una vez
    private final Map<UUID, Integer> retreating = new HashMap<>();

    UnknownSenses(UnknownBoss boss) {
        this.boss = boss;
    }

    /** Observa y devuelve el objetivo de este tick. */
    ServerPlayer observe(double range) {
        tactics.tick();
        Map<UUID, Double> threats = new HashMap<>();
        for (ServerPlayer p : boss.players()) {
            if (!boss.canFight(p)) continue;
            Vec3 to = boss.pos.subtract(p.position());
            double distance = to.horizontalDistance();
            if (distance > range) continue;
            UUID id = p.getUUID();
            Vec3 v = boss.velocity(p);
            boolean away = distance > 5 && (v.x * to.x + v.z * to.z) / distance < -0.12;
            int ticks = away ? retreating.getOrDefault(id, 0) + 1 : 0;
            if (ticks >= 20) {
                tactics.observe(id, Tactics.Habit.RETREAT);
                ticks = 0;
            }
            retreating.put(id, ticks);
            threats.put(id, tactics.threat(id, distance, behind(p.position())));
        }
        count = threats.size();
        if (threats.isEmpty()) return null;
        return boss.player(tactics.choose(threats));
    }

    boolean behind(Vec3 point) {
        Vec3 d = point.subtract(boss.pos);
        Vec3 f = boss.forward();
        double length = d.horizontalDistance();
        return length > 0.1 && (f.x * d.x + f.z * d.z) / length < -0.3;
    }

    int around(double radius) {
        int n = 0;
        for (ServerPlayer p : boss.players()) {
            if (boss.canFight(p) && p.position().distanceTo(boss.pos) <= radius) n++;
        }
        return n;
    }

    /** Bebiendo una pocion o comiendo una manzana dorada a distancia. */
    boolean healing(ServerPlayer p) {
        if (!p.isUsingItem()) return false;
        String item = BuiltInRegistries.ITEM.getKey(p.getUseItem().getItem()).getPath();
        return item.equals("potion") || item.endsWith("golden_apple");
    }

    private Iterable<Projectile> projectiles(double radius) {
        Vec3 c = boss.pos;
        return boss.level().getEntitiesOfClass(Projectile.class,
                new AABB(c.x - radius, c.y - radius, c.z - radius, c.x + radius, c.y + radius, c.z + radius));
    }

    private static String type(Projectile p) {
        return BuiltInRegistries.ENTITY_TYPE.getKey(p.getType()).getPath();
    }

    /** Flecha que va a dar al jefe y que ha decidido parar, o null. */
    Projectile arrow() {
        for (Projectile a : projectiles(Tuning.ARROW_SCAN)) {
            if (!type(a).endsWith("arrow") || !(a.getOwner() instanceof ServerPlayer owner)) continue;
            Vec3 v = a.getDeltaMovement();
            if (v.lengthSqr() < 0.25 || !seen.add(a.getUUID())) continue;    // clavada o ya vista
            tactics.observe(owner.getUUID(), Tactics.Habit.RANGED);
            Vec3 to = boss.pos.add(0, 1.3, 0).subtract(a.position());
            double ticks = to.dot(v) / v.lengthSqr();                       // hasta el punto mas cercano
            if (ticks < 1 || ticks > 20) continue;                          // no le da tiempo o queda lejos
            if (to.subtract(v.scale(ticks)).length() > 1.6) continue;       // va a fallar
            if (tactics.roll(Tactics.Reaction.ARROW)) return a;
        }
        return null;
    }

    /** Punto donde calcula que caera una perla recien lanzada, con error, o null. */
    Vec3 pearl() {
        for (Projectile e : projectiles(Tuning.PEARL_SCAN)) {
            if (!type(e).equals("ender_pearl") || !(e.getOwner() instanceof ServerPlayer)) continue;
            if (!seen.add(e.getUUID())) continue;
            Vec3 at = e.position(), v = e.getDeltaMovement();
            double[] fall = Tactics.landing(at.x, at.y, at.z, v.x, v.y, v.z, boss.pos.y);
            if (fall == null) continue;
            Vec3 point = new Vec3(fall[0] + random.nextGaussian() * Tuning.THROW_ERROR * 0.6, boss.pos.y,
                    fall[1] + random.nextGaussian() * Tuning.THROW_ERROR * 0.6);
            double distance = point.subtract(boss.pos).horizontalDistance();
            double flight = Tuning.THROW_WINDUP + distance / Tuning.THROW_SPEED;
            if (distance < 4 || distance > Tuning.THROW_RANGE || flight > fall[2] + 15) continue;
            if (tactics.roll(Tactics.Reaction.PEARL)) return point;
        }
        return null;
    }

    void forget(UUID id) {
        tactics.forget(id);
        retreating.remove(id);
    }

    /** La lista de proyectiles vistos no crece sin fin. */
    void tidy() {
        if (seen.size() > 200) seen.clear();
    }
}
