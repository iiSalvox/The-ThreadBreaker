package dev.threadbreaker;

import java.util.Random;
import java.util.UUID;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetActionBarTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/** Choque lanza contra taladro. El jugador pulsa sus teclas de movimiento (WASD). */
final class UnknownQte {
    private static final float PARRY_DAMAGE = 250f;
    private static final double DISTANCE = 4.8;   // con esto las dos puntas coinciden
    private static final int INTRO = 12;          // retraer y embestir
    // retroceso del choque en cada tick del empujon (igual que HIT en tools/qte_anim.py)
    private static final double[] HIT = {0, .6, 1, .92, .8, .62, .44, .27, .12, 0};

    private enum Stage { DUEL, WIN, LOSE }

    private final UnknownBoss boss;
    final UUID targetId;
    private final QteLogic logic;
    private final Vec3 dir;      // del jefe hacia el jugador
    private Vec3 anchor;         // donde aguanta el jugador
    private double slide;        // terreno ganado: >0 lo gana el jefe, <0 el jugador
    private Stage stage = Stage.DUEL;
    private int t;
    private int loopStart = INTRO;   // tick en el que arranca el bucle del forcejeo
    private int hitStart = -100;     // tick del ultimo empujon (tecla acertada)
    private final Vec3 bossStart;
    private UUID spear;
    private ItemStack hidden;        // lanza de la mano, invisible mientras dura el duelo
    private Identifier hiddenModel;

    UnknownQte(UnknownBoss boss, ServerPlayer p) {
        this.boss = boss;
        this.targetId = p.getUUID();
        this.logic = new QteLogic(new Random(), keys(p), boss.adaptation.level(Adaptation.Kind.DUEL));
        boss.face(p.position());
        this.dir = boss.forward();
        this.anchor = new Vec3(p.getX(), boss.pos.y, p.getZ());   // a ras de suelo
        this.bossStart = boss.pos;
        hide(p.getUseItem());
        this.spear = boss.display("qte_spear", anchor, UnknownBoss.transform(0, 1.3, 0, 1, 1, 1));
        boss.teleport(spear, anchor, boss.yaw);
        boss.posePart(spear, "spear_in", 0);
        boss.drill(true);
        boss.sendStun(p.getId(), 200, PlayerPose.BRACE_ID);
        show(p);
    }

    /** Solo cambia el modelo del objeto: la lanza sigue siendo la misma y se restaura despues. */
    private void hide(ItemStack stack) {
        hidden = stack;
        hiddenModel = stack.get(DataComponents.ITEM_MODEL);
        stack.set(DataComponents.ITEM_MODEL, Identifier.fromNamespaceAndPath(ThreadBreaker.MOD_ID, "empty"));
    }

    void removeSpear() {
        if (spear != null) boss.kill(spear);
        spear = null;
        if (hidden != null) {
            if (hiddenModel == null) hidden.remove(DataComponents.ITEM_MODEL);
            else hidden.set(DataComponents.ITEM_MODEL, hiddenModel);
        }
        hidden = null;
    }

    private static int keys(ServerPlayer p) {
        Input in = p.getLastClientInput();
        return (in.forward() ? 1 : 0) | (in.left() ? 2 : 0) | (in.backward() ? 4 : 0) | (in.right() ? 8 : 0);
    }

    private void show(ServerPlayer p) {
        StringBuilder rest = new StringBuilder();
        for (int i = logic.index + 1; i < QteLogic.KEYS; i++) {
            rest.append(QteLogic.name(logic.sequence[i])).append(' ');
        }
        String key = "[ " + QteLogic.name(logic.sequence[logic.index]) + " ]";
        String progress = (logic.index + 1) + "/" + QteLogic.KEYS + "   siguientes: " + rest.toString().trim();
        announce(p, key, progress);
        // copia en el chat: se ve aunque los titulos fallen o esten tapados
        p.sendSystemMessage(Component.literal("QTE " + (logic.index + 1) + "/" + QteLogic.KEYS + ": pulsa " + key));
    }

    /** Directo al cliente del jugador, sin pasar por comandos. */
    private static void announce(ServerPlayer p, String title, String subtitle) {
        p.connection.send(new ClientboundSetTitlesAnimationPacket(0, 60, 5));
        p.connection.send(new ClientboundSetSubtitleTextPacket(Component.literal(subtitle)));
        p.connection.send(new ClientboundSetTitleTextPacket(Component.literal(title)));
        p.connection.send(new ClientboundSetActionBarTextPacket(Component.literal(title + "   " + subtitle)));
    }

    private void dust(Vec3 at) {
        boss.run(UnknownBoss.fmt("particle minecraft:poof %.2f %.2f %.2f 0.25 0.02 0.25 0.02 3",
                at.x, at.y + 0.1, at.z));
    }

    /** Destello de usar y tirar en el punto de choque. */
    private void flare(String model, Vec3 at, double size, int life, double turn) {
        boss.fx.play(model, at, life, boss.yaw, age -> {
            double s = size * Fx.out(age, 3) * Fx.fade(age, life, Math.max(1, life - 3));
            return new double[] {s, s, s, -s / 2, turn + age * 0.25, 0, 0};
        });
    }

    /** Onda que se abre por el suelo. */
    private void wave(String model, Vec3 at, double size, int life, int delay) {
        Vec3 floor = new Vec3(at.x, boss.pos.y + 0.08 + delay * 0.02, at.z);
        boss.fx.play(model, floor, life, 0, age -> {
            double s = 0.05 + size * Fx.out(age - delay, life - delay - 2);
            double w = s * Fx.fade(age, life, 3);
            return new double[] {w, 1, w, 0, age * 0.1, 0, 0};
        });
    }

    /** Avance del jugador durante el lanzazo (igual que drive en tools/qte_anim.py). */
    private static double drive(int t) {
        if (t <= 6) return 0.18 * t;
        if (t <= 10) return 1.08 - (t - 6) * (1.08 + 2.2) / 4;
        return -2.2 - 0.25 * Math.min(8, t - 10);
    }

    private void hold(Vec3 at) {
        // siempre de cara al jefe: la lanza y las poses cuentan con ello
        boss.run(UnknownBoss.fmt("tp %s %.3f %.3f %.3f %.2f ~", targetId, at.x, at.y, at.z, boss.yaw + 180));
    }

    /** Devuelve false cuando ha terminado. */
    boolean tick() {
        ServerPlayer p = boss.player(targetId);
        if (p == null || !boss.canFight(p)) return false;
        p.fallDistance = 0;
        return switch (stage) {
            case DUEL -> duel(p);
            case WIN -> win(p);
            case LOSE -> lose(p);
        };
    }

    private boolean duel(ServerPlayer p) {
        int loop = Math.max(0, t - loopStart) % boss.length("lock");
        int hit = t - hitStart;
        double push = 0.22 * Math.sin(2 * Math.PI * loop / boss.length("lock"));
        // el choque se arrastra: cuanto mas tardas mas te empuja, cada acierto le ganas sitio
        double target = t < INTRO ? 0 : 0.95 * logic.pressure() - 0.35 * logic.index;
        slide += (target - slide) * 0.2;
        double sway = slide + (t < INTRO ? 0 : 0.2 * Math.sin(2 * Math.PI * loop / boss.length("lock")));
        Vec3 mine = anchor.add(dir.scale(sway));
        hold(mine);
        boss.teleport(spear, mine, boss.yaw);
        // el jefe retrocede a su sitio mientras los dos arman el golpe
        Vec3 spot = mine.subtract(dir.scale(DISTANCE));
        boss.pos = bossStart.add(spot.subtract(bossStart).scale(Math.min(1, t / 6.0)));
        if (t < INTRO) {
            boss.pose("clash_in", t);
            boss.posePart(spear, "spear_in", t);
        } else if (hit < boss.length("lock_hit")) {
            boss.pose("lock_hit", hit);
            boss.posePart(spear, "spear_hit", hit);
            push = -0.22 * HIT[hit];
        } else {
            boss.pose("lock", loop);
            boss.posePart(spear, "spear_lock", loop);
        }
        boss.drillSpin(t);
        // punto donde se tocan las puntas
        Vec3 clash = mine.subtract(dir.scale(2.1 - push)).add(0, 1.3, 0);
        if (t == INTRO) {
            boss.ring(clash, dir, 1.0);
            boss.sound("item.mace.smash_ground", clash, 1.3f);
            boss.flash(clash, "0x80FFF2C0");
            flare("fx_flare", clash, 6, 10, 0);
            wave("fx_ring_gold", clash, 8, 16, 0);
            wave("fx_ring", clash, 11, 18, 3);
        }
        if (t > INTRO && t % 3 == 0) flare("fx_flare", clash, 1.1 + 1.2 * logic.pressure(), 4, t * 1.7);
        if (t > INTRO && t % 16 == 4) wave("fx_ring", clash, 4.5, 12, 0);
        if (t >= INTRO) {
            boss.run(UnknownBoss.fmt("particle minecraft:crit %.2f %.2f %.2f 0.05 0.05 0.05 0.5 6",
                    clash.x, clash.y, clash.z));
        }
        if (t > INTRO && t % 8 == 0) boss.sound("block.anvil.land", clash, 1.8f);
        // polvo bajo los pies cuando alguno de los dos tiene que aguantar
        if (t >= INTRO && (Math.abs(target - slide) > 0.06 || push > 0.12 || hit >= 0 && hit < 5)) {
            dust(mine);
            dust(spot.add(dir.scale(0.1)));
        }
        if (t < INTRO) logic.ignore(keys(p));
        QteLogic.Result result = t < INTRO ? QteLogic.Result.WAIT : logic.update(keys(p));
        if (result == QteLogic.Result.NEXT) {
            boss.ring(clash, dir, 0.9);
            flare("fx_flare", clash, 4.5, 9, logic.index);
            wave("fx_ring_gold", clash, 5.5, 14, 0);
            boss.sound("block.note_block.pling", anchor, 1f + logic.index * 0.15f);
            show(p);
            if (t >= INTRO) {   // empujon: el jefe cede y vuelve a clavarse
                hitStart = t + 1;
                loopStart = hitStart + boss.length("lock_hit");
                boss.sendStun(p.getId(), 200, PlayerPose.SHOVE_ID);
            }
        } else if (result == QteLogic.Result.WIN) {
            stage = Stage.WIN;
            boss.adapt(Adaptation.Kind.DUEL, 1);
            t = 0;
            anchor = mine;
            flare("fx_flare", clash, 7, 12, 0.4);
            boss.flash(clash, "0x80FFFFFF");
            boss.drill(false);
            boss.sendStun(p.getId(), 44, PlayerPose.PIERCE_ID);
            announce(p, "PARRY!", "");
            p.sendSystemMessage(Component.literal("QTE: PARRY!"));
            boss.ring(clash, dir, 1.6);
            boss.sound("item.shield.block", clash, 0.7f);
        } else if (result == QteLogic.Result.FAIL) {
            stage = Stage.LOSE;
            removeSpear();
            t = 0;
            announce(p, "FALLASTE", "");
            p.sendSystemMessage(Component.literal("QTE: FALLASTE"));
            boss.sendStun(p.getId(), 60, PlayerPose.SUPINE_ID);
            anchor = mine;
            flare("fx_flare_red", clash, 6, 10, 0);
            wave("fx_ring_red", clash, 7, 14, 0);
        }
        if (stage == Stage.DUEL) t++;
        return true;
    }

    /** Desvia el taladro, toma impulso y lo atraviesa, arrastrandolo clavado en la lanza. */
    private boolean win(ServerPlayer p) {
        boss.pose("parried", Math.min(t, boss.length("parried") - 1));
        if (t <= 18) hold(anchor.add(dir.scale(drive(t))));
        if (t < 34) boss.posePart(spear, "spear_pierce", t);
        else if (spear != null) removeSpear();
        if (t == 10) {
            Vec3 chest = boss.pos.add(0, 1.4, 0);
            for (int i = 0; i <= 10; i++) {
                Vec3 at = chest.add(dir.scale(2.0 - i * 0.4));
                boss.run(UnknownBoss.fmt("particle minecraft:end_rod %.2f %.2f %.2f 0 0 0 0 1", at.x, at.y, at.z));
            }
            boss.ring(chest, dir, 1.2);
            boss.ring(chest, dir, 2.0);
            boss.run(UnknownBoss.fmt("particle minecraft:explosion %.2f %.2f %.2f 0 0 0 0 1", chest.x, chest.y, chest.z));
            boss.sound("item.mace.smash_ground_heavy", chest, 1f);
            boss.flash(chest, "0xC0FFFFFF");
            flare("fx_flare", chest, 10, 14, 0);
            wave("fx_ring_gold", chest, 10, 18, 0);
            wave("fx_ring", chest, 14, 20, 3);
            boss.fx.play("fx_beam", new Vec3(chest.x, boss.pos.y, chest.z), 14, boss.yaw, age -> {
                double h = 12 * Fx.out(age, 3);
                double w = 1.4 * Fx.fade(age, 14, 10);
                return new double[] {w, h, w, h / 2, age * 0.2, 0, 0};
            });
            boss.damageBoss(PARRY_DAMAGE);
        }
        // lo arrastra clavado y al final lo suelta de un tiron
        if (t > 10 && t <= 18) {
            boss.pos = boss.pos.subtract(dir.scale(0.25));
            dust(boss.pos);
            dust(anchor.add(dir.scale(drive(t))));
        }
        if (t == 19) {
            Vec3 tip = boss.pos.add(dir.scale(0.4)).add(0, 1.4, 0);
            flare("fx_flare", tip, 7, 10, 0.8);
            wave("fx_ring", tip, 8, 14, 0);
            boss.sound("item.mace.smash_ground", tip, 0.8f);
        }
        if (t > 18 && t <= 24) {
            boss.pos = boss.pos.subtract(dir.scale(0.4));
            dust(boss.pos);
        }
        return ++t < boss.length("parried") + 6;
    }

    /** Al suelo y taladrado: game over. */
    private boolean lose(ServerPlayer p) {
        Vec3 floor = new Vec3(anchor.x, boss.pos.y, anchor.z);
        hold(floor);
        if (t == 12) {
            boss.drill(true);
            boss.sound("item.mace.smash_ground_heavy", floor, 0.8f);
            boss.run(UnknownBoss.fmt("particle minecraft:explosion %.2f %.2f %.2f 0.5 0.1 0.5 0 3",
                    floor.x, floor.y + 0.3, floor.z));
        }
        // se acerca de forma continua mientras cae, sin saltos
        // el jugador cae de espaldas: el jefe corrige lo que el taladro se desvia al bajar
        double u = Math.max(0, Math.min(1, (t - 6) / 6.0));
        Vec3 left = new Vec3(-dir.z, 0, dir.x);
        boss.pos = floor.add(left.scale(-0.2 * u)).subtract(dir.scale(DISTANCE - (DISTANCE - 2.0) * u));
        boss.pose("finish_down", Math.min(t, boss.length("finish_down") - 1));
        if (t == 12) {
            flare("fx_flare_red", floor.add(0, 0.5, 0), 7, 12, 0);
            wave("fx_ring_red", floor, 9, 16, 0);
            wave("fx_ring_red", floor, 12, 18, 4);
            boss.flash(floor.add(0, 0.6, 0), "0x90FF2040");
        }
        if (t > 14 && t < 40 && t % 5 == 0) {
            flare("fx_flare_red", floor.add(0, 0.5, 0), 2.6, 5, t);
            wave("fx_ring_red", floor, 3.5, 9, 0);
        }
        if (t > 10 && t < 40) {
            boss.run(UnknownBoss.fmt("particle minecraft:crit %.2f %.2f %.2f 0.2 0.1 0.2 0.8 20",
                    floor.x, floor.y + 0.4, floor.z));
            if (t % 3 == 0) boss.sound("entity.player.attack.crit", floor, 0.6f);
        }
        if (t == 42) {
            announce(p, "GAME OVER", "");
            // generic_kill ignora armadura, escudo y totem
            boss.run("damage " + targetId + " 1000000 minecraft:generic_kill by " + boss.bodyId());
            return false;
        }
        t++;
        return true;
    }

    void finish() {
        removeSpear();
        boss.drill(false);
        ServerPlayer p = boss.player(targetId);
        if (p != null) boss.sendStun(p.getId(), 0, 0);
    }
}
