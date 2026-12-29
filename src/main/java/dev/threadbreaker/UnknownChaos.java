package dev.threadbreaker;

import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * CHAOS BREAKER: si el jugador sobrevive al rush con medio corazon, Unknown salta, abre un circulo
 * negro y purpura, y deja caer una esfera que arrasa el terreno.
 *
 * El crater rompe bloques de verdad (menos los del tag threadbreaker:chaos_immune).
 */
final class UnknownChaos {
    private static final int TITLE = 18, HOLD = 24, ORB = 70, THROW = 118, FALL = 128, IMPACT = 148;
    private static final int CRATER_TICKS = 18, KILL = 188, END = 205;
    private static final double HEIGHT = 9;

    private final UnknownBoss boss;
    private final UUID targetId;
    private final Vec3 ground;          // donde esta el jugador
    private final Vec3 forward, side;   // forward: del jefe hacia el jugador
    private final float yaw;
    private final Vec3 from, high;      // el jefe, abajo y arriba
    private final Vec3 wide;            // camara del plano final
    private UUID camera, actor, orb, halo, rim;
    private final UUID[] bolts = new UUID[5];
    private int actorId = -1;
    private int t = -3;
    private double broken;              // radio ya destruido
    private boolean started, released;

    UnknownChaos(UnknownBoss boss, ServerPlayer p) {
        this.boss = boss;
        this.targetId = p.getUUID();
        boss.face(p.position());
        this.yaw = boss.yaw;
        this.forward = boss.forward();
        this.side = new Vec3(-forward.z, 0, forward.x);
        this.ground = new Vec3(p.getX(), boss.pos.y, p.getZ());
        this.from = boss.pos;
        this.high = ground.subtract(forward.scale(9)).add(0, HEIGHT, 0);
        Vec3 best = null;
        for (double d : new double[] {17, -17, 13, -13, 10, -10}) {
            Vec3 at = ground.add(side.scale(d)).add(forward.scale(1)).add(0, 7, 0);
            if (boss.fits(at)) {
                best = at;
                break;
            }
        }
        this.wide = best != null ? best : ground.add(side.scale(10)).add(0, 7, 0);
    }

    private void asTarget(String command) {
        boss.run("execute as " + targetId + " run " + command);
    }

    private void start(ServerPlayer p) {
        started = true;
        boss.run("tag " + targetId + " add " + UnknownRush.TAG);
        asTarget("execute if entity @s[gamemode=adventure] run tag @s add " + UnknownRush.ADVENTURE);
        asTarget("gamemode spectator @s");
        // el doble, de rodillas y sin fuerzas
        actor = UUID.randomUUID();
        boss.run(UnknownBoss.fmt("summon minecraft:mannequin %.3f %.3f %.3f {", ground.x, ground.y, ground.z)
                + UnknownBoss.uuidNbt(actor) + ",Tags:[\"" + UnknownRush.ACTOR + "\"],Invulnerable:1b,NoGravity:1b,"
                + "Silent:1b,immovable:1b,hide_description:1b,profile:{name:\"" + p.getScoreboardName() + "\"}}");
        for (String slot : UnknownRush.GEAR) {
            boss.run("item replace entity " + actor + " " + slot + " from entity " + targetId + " " + slot);
        }
        boss.run(UnknownBoss.fmt("tp %s %.3f %.3f %.3f %.2f 0", actor, ground.x, ground.y, ground.z, yaw + 180));
        camera = boss.display("empty", ground.add(side.scale(12)).add(0, 3.5, 0),
                UnknownBoss.transform(0, 0, 0, 1, 1, 1));
        boss.sound("entity.wither.spawn", ground, 0.6f);
    }

    /** Devuelve false cuando ha terminado. */
    boolean tick() {
        ServerPlayer p = boss.player(targetId);
        if (!released && (p == null || p.level() != boss.level() || !p.isAlive())) return false;
        if (!started) start(p);
        boss.yaw = yaw;
        if (t >= 0) scene();
        if (t == KILL && !released) kill();
        if (!released) {
            film();
            asTarget("spectate " + camera + " @s");
            // el doble sigue de rodillas hasta que le cae encima
            if (actor != null && t % 20 == 0) {
                Entity entity = boss.level().getEntity(actor);
                if (entity != null) actorId = entity.getId();
                if (actorId >= 0) boss.sendStun(actorId, 40, 1);
            }
        }
        if (++t < END) return true;
        finish();
        return false;
    }

    private static double ease(double u) {
        u = Math.max(0, Math.min(1, u));
        return u * u * (3 - 2 * u);
    }

    /** Donde esta el jefe en cada momento. */
    private Vec3 bossAt() {
        if (t < 8) return from;
        double u = ease((t - 8) / 20.0);
        double bob = t > 28 ? 0.15 * Math.sin(t * 0.16) : 0;
        return from.add(high.subtract(from).scale(u)).add(0, bob, 0);
    }

    private Vec3 circleAt() {
        return high.subtract(forward.scale(1.8)).add(0, 2.0, 0);
    }

    private Vec3 orbStart() {
        return high.add(forward.scale(2.6)).add(0, 2.2, 0);
    }

    private void scene() {
        boss.pos = bossAt();
        if (t < HOLD) boss.pose("chaos_rise", Math.min(t, 23));
        else if (t < THROW) boss.pose("chaos_hold", (t - HOLD) % 40);
        else boss.pose("chaos_throw", Math.min(t - THROW, 15));

        if (t == 8) {
            boss.sound("item.mace.smash_ground_heavy", from, 0.5f);
            boss.ring(from.add(0, 0.2, 0), forward, 3);
        }
        if (t == TITLE) title();
        if (t == HOLD) circle();
        if (t > HOLD && t < FALL) {
            gather();
            if (t % 12 == 0) boss.sound("block.beacon.power_select", circleAt(), 0.5f + (t - HOLD) * 0.008f);
        }
        if (t == ORB) summonOrb();
        if (orb != null) moveOrb();
        if (t == THROW) boss.sound("entity.warden.sonic_boom", high, 0.6f);
        if (t == FALL) boss.sound("entity.ender_dragon.growl", orbStart(), 0.5f);
        if (t == IMPACT) impact();
        if (t > IMPACT && t <= IMPACT + CRATER_TICKS) crater((t - IMPACT) / (double) CRATER_TICKS);
    }

    private void title() {
        String who = UnknownBoss.fmt("execute positioned %.2f %.2f %.2f run title @a[distance=..64] ",
                ground.x, ground.y, ground.z);
        boss.run(who + "times 6 50 16");
        boss.run(who + "subtitle {text:\"XXXXXXXXXXXXXX\",color:\"dark_gray\",obfuscated:true}");
        boss.run(who + "title {text:\"CHAOS BREAKER\",color:\"dark_purple\",bold:true}");
        boss.sound("entity.warden.sonic_charge", ground, 0.5f);
        boss.sound("entity.lightning_bolt.thunder", ground, 0.5f);
    }

    /** El circulo nace pequeno detras del jefe y crece hasta llenar el cielo, girando. */
    private void circle() {
        int life = IMPACT + 10 - HOLD;
        boss.fx.play("magic_circle_chaos", circleAt(), life, yaw, age -> {
            double size = 0.4 + 5.2 * ease(age / (double) (THROW - HOLD)) + 0.12 * Math.sin(age * 0.35);
            size *= Fx.fade(age, life, 8);
            // de pie (inclinado 90 grados) y girando en su plano
            return new double[] {size, 1, size, 0, age * 0.035, Math.PI / 2, 0};
        });
    }

    /** Chispas y rayos que acuden al circulo. */
    private void gather() {
        Vec3 c = circleAt();
        double reach = 1 + 5 * ease((t - HOLD) / (double) (THROW - HOLD));
        boss.run(UnknownBoss.fmt("particle minecraft:reverse_portal %.2f %.2f %.2f %.2f %.2f %.2f 0.05 %d force",
                c.x, c.y, c.z, reach * 0.4, reach * 0.4, reach * 0.4, 30));
        boss.run(UnknownBoss.fmt("particle minecraft:dust{color:[0.45f,0.0f,0.75f],scale:2.5} %.2f %.2f %.2f %.2f %.2f %.2f 0 8 force",
                c.x, c.y, c.z, reach * 0.5, reach * 0.5, reach * 0.5));
        if (t % 9 == 0) {
            double a = t * 2.4;
            Vec3 at = c.add(side.scale(Math.cos(a) * reach)).add(0, Math.sin(a) * reach, 0);
            boss.fx.play("black_bolt_" + (t / 9 % 2), at, 5, yaw, age -> {
                double s = 2.2 * Fx.fade(age, 5, 3);
                return new double[] {s, s, s, 0, a, 0, a};
            });
        }
    }

    private void summonOrb() {
        Vec3 at = orbStart();
        orb = boss.display("chaos_orb", at, UnknownBoss.transform(0, 0, 0, 0.1, 0.1, 0.1));
        halo = boss.display("fx_flare_violet", at, UnknownBoss.transform(0, 0, 0, 0.1, 0.1, 0.1));
        rim = boss.display("fx_ring_violet", at, UnknownBoss.transform(0, 0, 0, 0.1, 0.1, 0.1));
        for (int i = 0; i < bolts.length; i++) {
            bolts[i] = boss.display("black_bolt_" + i % 2, at, UnknownBoss.transform(0, 0, 0, 0.1, 0.1, 0.1));
        }
        boss.sound("entity.warden.sonic_charge", at, 0.7f);
    }

    /** La esfera crece junto al circulo y despues cae sobre el jugador. */
    private void moveOrb() {
        double grow = ease((t - ORB) / (double) (THROW - ORB));
        double size = 0.3 + 3.4 * grow;                     // bloques de diametro
        double u = Math.max(0, Math.min(1, (t - FALL) / (double) (IMPACT - FALL)));
        Vec3 start = orbStart();
        Vec3 at = start.add(ground.add(0, 1, 0).subtract(start).scale(u * u));
        // contorno: un anillo y un resplandor de cara a la camara
        Vec3 look = cameraAt().subtract(at);
        float face = (float) Math.toDegrees(Math.atan2(-look.x, look.z));
        double tilt = Math.atan2(Math.hypot(look.x, look.z), look.y);
        boss.teleport(orb, at, (t * 11) % 360);
        boss.reshape(orb, UnknownBoss.transform(0, 0, 0, size, size, size));
        boss.teleport(halo, at, yaw);
        boss.reshape(halo, UnknownBoss.transform(0, -size * 0.9, 0, size * 1.8, size * 1.8, size * 1.8));
        double ring = size * (1.3 + 0.06 * Math.sin(t * 1.3));
        boss.teleport(rim, at, face);
        boss.reshape(rim, standing(ring, tilt));
        for (int i = 0; i < bolts.length; i++) {
            double a = t * 0.55 + i * Math.PI * 2 / bolts.length;
            Vec3 spot = at.add(side.scale(Math.cos(a) * size * 0.65)).add(0, Math.sin(a) * size * 0.65, 0)
                    .add(forward.scale(Math.sin(a * 1.7) * size * 0.4));
            boss.teleport(bolts[i], spot, (t * 37 + i * 72) % 360);
            double s = (0.4 + size * 0.45) * (0.7 + 0.5 * ((t + i) % 3) / 2.0);
            boss.reshape(bolts[i], UnknownBoss.transform(0, 0, 0, s, s, s));
        }
        boss.run(UnknownBoss.fmt("particle minecraft:squid_ink %.2f %.2f %.2f %.2f %.2f %.2f 0.01 10 force",
                at.x, at.y, at.z, size * 0.35, size * 0.35, size * 0.35));
        if (t >= IMPACT) removeOrb();
    }

    /** Disco de pie, inclinado para mirar a la camara. */
    private static String standing(double size, double tilt) {
        return UnknownBoss.fmt("transformation:{translation:[0f,0f,0f],left_rotation:[%.4ff,0f,0f,%.4ff],"
                + "right_rotation:[0f,0f,0f,1f],scale:[%.3ff,1f,%.3ff]}",
                Math.sin(tilt / 2), Math.cos(tilt / 2), size, size);
    }

    private void removeOrb() {
        for (UUID id : new UUID[] {orb, halo, rim}) if (id != null) boss.kill(id);
        orb = halo = rim = null;
        for (int i = 0; i < bolts.length; i++) {
            if (bolts[i] != null) boss.kill(bolts[i]);
            bolts[i] = null;
        }
    }

    private void impact() {
        removeOrb();
        removeActor();
        Vec3 at = ground.add(0, 1, 0);
        boss.flash(at, "0xF0A040FF");
        boss.flash(at.add(0, 3, 0), "0xF0200030");
        boss.run(UnknownBoss.fmt("particle minecraft:explosion_emitter %.2f %.2f %.2f 3 1 3 0 5 force", at.x, at.y, at.z));
        boss.run(UnknownBoss.fmt("particle minecraft:large_smoke %.2f %.2f %.2f 4 2 4 0.1 250 force", at.x, at.y, at.z));
        boss.sound("entity.generic.explode", at, 0.5f);
        boss.sound("entity.wither.break_block", at, 0.5f);
        boss.sound("entity.lightning_bolt.thunder", at, 0.6f);
        boss.sound("entity.lightning_bolt.impact", at, 0.5f);
        // cupula de sombra, onda por el suelo y columna
        boss.fx.play("chaos_orb", at, 16, yaw, age -> {
            double s = (2 + Tuning.CHAOS_RADIUS * 0.7 * Fx.out(age, 9)) * Fx.fade(age, 16, 9);
            return new double[] {s, s * 0.7, s, 0, age * 0.15, 0, 0};
        });
        boss.fx.play("fx_flare_violet", at, 18, yaw, age -> {
            double s = Tuning.CHAOS_RADIUS * 2.2 * Fx.out(age, 4) * Fx.fade(age, 18, 12);
            return new double[] {s, s, s, -s / 2, age * 0.2, 0, 0};
        });
        boss.fx.play("fx_ring_violet", ground.add(0, 0.3, 0), 30, 0, age -> {
            double s = 1 + Tuning.CHAOS_RADIUS * 3 * Fx.out(age, 24), w = s * Fx.fade(age, 30, 8);
            return new double[] {w, 1, w, 0, age * 0.1, 0, 0};
        });
        boss.fx.play("fx_beam_dark", ground, 34, yaw, age -> {
            double h = 24 * Fx.out(age, 6), w = 4.5 * Fx.fade(age, 34, 20);
            return new double[] {w, h, w, h / 2, age * 0.3, 0, 0};
        });
        for (ServerPlayer other : boss.players()) {
            if (other.getUUID().equals(targetId) || !boss.canFight(other)) continue;
            if (other.position().subtract(ground).length() <= Tuning.CHAOS_RADIUS) boss.hurt(other, Tuning.CHAOS_DAMAGE);
        }
    }

    /** Rompe el terreno en anillos, desde el centro hacia fuera. */
    private void crater(double u) {
        double max = Tuning.CHAOS_RADIUS;
        if (max <= 0) return;
        double radius = max * (1 - (1 - u) * (1 - u));
        int cx = (int) Math.floor(ground.x), cy = (int) Math.floor(ground.y), cz = (int) Math.floor(ground.z);
        int r = (int) Math.ceil(radius);
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                double d = Math.sqrt(dx * dx + dz * dz);
                if (d > radius || (broken > 0 && d <= broken)) continue;
                int depth = (int) Math.round(Tuning.CHAOS_DEPTH * Math.sqrt(Math.max(0, 1 - (d / max) * (d / max))));
                for (int y = cy + 4; y >= cy - depth; y--) {
                    String at = (cx + dx) + " " + y + " " + (cz + dz);
                    boss.run("execute unless block " + at + " #threadbreaker:chaos_immune run setblock " + at
                            + " minecraft:air");
                }
                if ((dx * 7 + dz * 13 & 7) == 0) {
                    boss.run(UnknownBoss.fmt("particle minecraft:explosion %.2f %.2f %.2f 0 0 0 0 1 force",
                            cx + dx + 0.5, (double) cy, cz + dz + 0.5));
                }
            }
        }
        broken = radius;
        if ((t - IMPACT) % 4 == 0) boss.sound("entity.generic.explode", ground, 0.6f);
    }

    private Vec3 cameraAt() {
        if (t < HOLD + 10) return ground.add(side.scale(9)).subtract(forward.scale(4)).add(0, 2.8, 0);
        if (t < ORB) {                  // contrapicado cercano: el jefe delante del circulo
            double u = ease((t - HOLD - 10) / (double) (ORB - HOLD - 10));
            return high.add(forward.scale(5.0 - 1.0 * u)).add(side.scale(2.2 - 0.6 * u)).add(0, -1.7, 0);
        }
        if (t < THROW) {                // se aleja mientras la esfera crece
            double u = ease((t - ORB) / (double) (THROW - ORB));
            return high.add(forward.scale(8 + 4 * u)).add(side.scale(3 + 2 * u)).add(0, -3 - 2 * u, 0);
        }
        return wide;
    }

    private void film() {
        Vec3 eye = cameraAt();
        Vec3 aim;
        if (t < HOLD + 10) aim = boss.pos.scale(0.6).add(ground.scale(0.4)).add(0, 1.5, 0);
        else if (t < ORB) aim = high.add(0, 1.3, 0);
        else if (t < THROW) aim = high.add(forward.scale(0.8)).add(0, 2.0, 0);
        else if (t < IMPACT) aim = ground.subtract(forward.scale(3)).add(0, 4.5, 0);
        else aim = ground.subtract(forward.scale(1)).add(0, 1.5, 0);
        if (t >= IMPACT && t < IMPACT + 24) {           // sacudida
            double s = 0.7 * (1 - (t - IMPACT) / 24.0) * (t % 2 == 0 ? 1 : -1);
            eye = eye.add(0, s, 0).add(forward.scale(s * 0.6));
        }
        Vec3 d = aim.subtract(eye);
        double turn = Math.toDegrees(Math.atan2(-d.x, d.z));
        double pitch = Math.toDegrees(Math.atan2(-d.y, Math.hypot(d.x, d.z)));
        boolean cut = t <= 0 || t == HOLD + 10 || t == ORB || t == THROW;
        boss.run("data merge entity " + camera + " {teleport_duration:" + (cut ? 0 : 1) + "}");
        boss.run(UnknownBoss.fmt("tp %s %.3f %.3f %.3f %.2f %.2f", camera, eye.x, eye.y, eye.z, turn, pitch));
    }

    /** Devuelve al jugador, lo deja en el fondo del crater y lo remata. */
    private void kill() {
        release();
        // generic_kill ignora armadura y totem
        boss.run("damage " + targetId + " 1000000 minecraft:generic_kill by " + boss.bodyId());
    }

    private void removeActor() {
        if (actor == null) return;
        if (actorId >= 0) boss.sendStun(actorId, 0, 0);
        for (String slot : UnknownRush.GEAR) boss.run("item replace entity " + actor + " " + slot + " with minecraft:air");
        boss.run("execute as " + actor + " at @s run tp @s ~ -500 ~");
        boss.kill(actor);
        actor = null;
    }

    private void release() {
        if (released || !started) return;
        released = true;
        removeActor();
        removeOrb();
        if (camera != null) boss.kill(camera);
        camera = null;
        if (boss.player(targetId) == null) return;     // se restaura cuando vuelva a entrar
        asTarget("execute if entity @s[tag=" + UnknownRush.ADVENTURE + "] run gamemode adventure @s");
        asTarget("execute if entity @s[tag=!" + UnknownRush.ADVENTURE + "] run gamemode survival @s");
        boss.run("tag " + targetId + " remove " + UnknownRush.ADVENTURE);
        boss.run("tag " + targetId + " remove " + UnknownRush.TAG);
        double floor = ground.y - (broken > 0 ? Tuning.CHAOS_DEPTH : 0);
        boss.run(UnknownBoss.fmt("tp %s %.3f %.3f %.3f", targetId, ground.x, floor, ground.z));
    }

    void finish() {
        release();
    }
}
