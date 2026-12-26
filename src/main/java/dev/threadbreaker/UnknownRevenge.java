package dev.threadbreaker;

import dev.threadbreaker.mixin.EntityAccessor;
import java.util.HashSet;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/** Revenge: aura morada, guardia con los brazos cruzados, compresion y explosion de luz y oscuridad. */
final class UnknownRevenge {
    private static final int GUARD = 12, CHARGE = 26;   // frames del clip "revenge"

    private final UnknownBoss boss;
    private final Set<UUID> hit = new HashSet<>();
    private int t;
    private final Random random = new Random();

    UnknownRevenge(UnknownBoss boss) {
        this.boss = boss;
    }

    /** Devuelve false cuando ha terminado. */
    boolean tick() {
        boss.pose("revenge", Math.min(t, boss.length("revenge") - 1));
        Vec3 chest = boss.pos.add(0, 1.4, 0);
        if (t == 0) boss.sound("entity.warden.sonic_charge", boss.pos, 1.4f);
        if (t == GUARD) boss.sound("block.beacon.power_select", boss.pos, 0.6f);
        if (t == CHARGE) boss.sound("block.respawn_anchor.charge", boss.pos, 0.5f);
        if (t < Tuning.REVENGE_RELEASE) aura(chest);
        if (t >= GUARD && t < Tuning.REVENGE_RELEASE && t % 3 == 0) bolts(chest, t < CHARGE ? 1 : 3, 1.3);
        int since = t - Tuning.REVENGE_RELEASE;
        if (since == 0) release(chest);
        if (since >= 0) wave(since);
        if (since > 4 && since < 20 && since % 3 == 0) {
            particle("reverse_portal", boss.pos.add(0, 0.3, 0), 2.0, 0.1, 0.05, 20);
            particle("end_rod", chest, 1.5, 0.8, 0.02, 6);
        }
        return ++t < boss.length("revenge");
    }

    private void aura(Vec3 chest) {
        double strength = t / (double) Tuning.REVENGE_RELEASE;
        int count = 3 + (int) (14 * strength);
        dust("0.6f,0.1f,0.9f", 1.0 + strength, chest, 0.7, 1.0, count);
        particle("witch", chest, 0.5, 0.8, 0.0, count / 2);
        if (t >= GUARD) particle("reverse_portal", chest, 0.3, 0.3, 0.1, count);
        if (t >= CHARGE) {          // luz y oscuridad se juntan en el torso
            double r = 1.8 * (Tuning.REVENGE_RELEASE - t) / (Tuning.REVENGE_RELEASE - CHARGE);
            for (int k = 0; k < 8; k++) {
                double a = k * Math.PI / 4 + t * 0.4;
                Vec3 at = chest.add(Math.cos(a) * r, Math.sin(a * 2) * 0.4, Math.sin(a) * r);
                dust(k % 2 == 0 ? "0.95f,0.85f,1.0f" : "0.08f,0.0f,0.12f", 1.4, at, 0, 0, 1);
            }
        }
    }

    private void release(Vec3 chest) {
        particle("end_rod", chest, 0.2, 0.2, 0.6, 160);          // nucleo blanco
        dust("0.9f,0.7f,1.0f", 3.0, chest, 1.0, 1.0, 60);
        particle("squid_ink", chest, 0.3, 0.3, 0.35, 60);
        bolts(chest, 14, Tuning.REVENGE_RADIUS);
        spectacle(chest);
        boss.sound("entity.generic.explode", boss.pos, 0.7f);
        boss.sound("block.beacon.deactivate", boss.pos, 1.8f);
    }

    /** Destello, ondas, pilares oscuros y cristales al reventar. */
    private void spectacle(Vec3 chest) {
        boss.flash(chest, "[0.8f,0.55f,1.0f,1.0f]");
        boss.fx.play("fx_flare_violet", chest.add(0, 0.6, 0), 12, 0, age -> {
            double s = 9 * Fx.out(age, 4) * Fx.fade(age, 12, 7);
            return new double[] {s, s, s, -s / 2, age * 0.2, 0, 0};
        });
        double diameter = Tuning.REVENGE_RADIUS * 2 / 0.9;     // el aro esta al 90 % de la textura
        for (int k = 0; k < 3; k++) {
            double delay = k * 3, size = diameter - k * 2, height = 0.15 + k * 0.5;
            boss.fx.play("fx_ring_violet", boss.pos.add(0, height, 0), 18, 0, age -> {
                double s = 0.1 + size * Fx.out((int) (age - delay), 8);
                return new double[] {s, 1, s, 0, age * 0.1, 0, 0};
            });
        }
        boss.fx.play("fx_ring_violet", chest, 10, boss.yaw, age -> {
            double s = 1 + 9 * Fx.out(age, 9);
            return new double[] {s, 1, s, 0, 0, Math.PI / 2, 0};
        });
        for (int k = 0; k < 10; k++) {
            double a = k * Math.PI / 5;
            Vec3 at = boss.pos.add(Math.cos(a) * 3.8, 0, Math.sin(a) * 3.8);
            boss.fx.play("fx_beam_dark", at, 26, (float) (k * 36), age -> {
                double h = 9 * Fx.out(age, 5), w = 1.6 * Fx.fade(age, 26, 12);
                return new double[] {w, h, w, h / 2, 0, 0, 0};
            });
            boss.fx.play("crystal_0", at, 22, 0, age -> {
                double s = 1.1 * Fx.fade(age, 22, 8);
                return new double[] {s, s, s, 0.6 + 2.5 * Fx.out(age, 18), age * 0.4, 0, 0};
            });
        }
    }

    /** Onda que avanza desde el cuerpo; cada jugador recibe el golpe una sola vez. */
    private void wave(int since) {
        double r = Math.min(Tuning.REVENGE_RADIUS, (since + 1) * Tuning.REVENGE_SPEED);
        if (since * Tuning.REVENGE_SPEED >= Tuning.REVENGE_RADIUS) return;
        for (int k = 0; k < Tuning.REVENGE_PARTICLES; k++) {
            double a = k * Math.PI * 2 / Tuning.REVENGE_PARTICLES;
            Vec3 outer = boss.pos.add(Math.cos(a) * r, 0.4, Math.sin(a) * r);
            dust("0.25f,0.0f,0.35f", 2.5, outer, 0.1, 0.4, 2);
            double in = Math.max(0, r - 1);
            dust("0.92f,0.8f,1.0f", 1.6, boss.pos.add(Math.cos(a) * in, 1.0, Math.sin(a) * in), 0.1, 0.1, 1);
        }
        for (ServerPlayer p : boss.players()) {
            Vec3 d = p.position().subtract(boss.pos);
            if (!boss.canFight(p) || d.horizontalDistance() > r || Math.abs(d.y) > 3 || !hit.add(p.getUUID())) continue;
            ((EntityAccessor) p).tb$setInvulnerableTime(0);
            boss.hurt(p, Tuning.REVENGE_DAMAGE);       // mob_attack: armadura y escudo cuentan
            Vec3 out = new Vec3(d.x, 0, d.z).normalize().scale(Tuning.REVENGE_KNOCKBACK);
            boss.sendStun(p.getId(), 44, PlayerPose.LAUNCH_ID);
            p.setDeltaMovement(out.x, 0.55, out.z);
            p.connection.send(new ClientboundSetEntityMotionPacket(p));
        }
    }

    /** Rayos quebrados que salen del torso. */
    private void bolts(Vec3 from, int count, double length) {
        for (int n = 0; n < count; n++) {
            double a = random.nextDouble() * Math.PI * 2;
            Vec3 end = from.add(Math.cos(a) * length, random.nextDouble() * 2.4 - 1.2, Math.sin(a) * length);
            Vec3 last = from;
            for (int i = 1; i <= 5; i++) {
                Vec3 next = from.add(end.subtract(from).scale(i / 5.0))
                        .add(random.nextGaussian() * 0.2, random.nextGaussian() * 0.2, random.nextGaussian() * 0.2);
                for (int k = 0; k < 4; k++) {
                    dust("0.7f,0.25f,1.0f", 0.8, last.add(next.subtract(last).scale(k / 4.0)), 0, 0, 1);
                }
                last = next;
            }
        }
    }

    private void particle(String name, Vec3 at, double spread, double height, double speed, int count) {
        boss.run(UnknownBoss.fmt("particle minecraft:%s %.2f %.2f %.2f %.2f %.2f %.2f %.2f %d",
                name, at.x, at.y, at.z, spread, height, spread, speed, count));
    }

    private void dust(String color, double scale, Vec3 at, double spread, double height, int count) {
        boss.run(UnknownBoss.fmt("particle minecraft:dust{color:[%s],scale:%.1ff} %.2f %.2f %.2f %.2f %.2f %.2f 0 %d",
                color, scale, at.x, at.y, at.z, spread, height, spread, count));
    }
}
