package dev.threadbreaker;

import com.google.gson.Gson;
import dev.threadbreaker.mixin.EntityAccessor;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * Combo largo del rayo negro, como cinematica e imposible de esquivar.
 *
 * Mientras dura, el jugador pasa a espectador y mira por una camara que sigue la pista grabada
 * en unknown_cinematic.json; en la escena le sustituye un maniqui con su skin y su equipo. Al terminar recupera su modo
 * de juego, aparece donde cayo el muneco y recibe el dano.
 *
 * Coordenadas de la escena: +z hacia delante desde el jefe, el jugador empieza en z = 2.5.
 */
final class UnknownRush {
    // Dano sin armadura. Solo el golpe final puede matar.
    private static final float HITS = 12.8f, FINISHER = 5f;

    private static final int PREP = 3;              // ticks para que el cliente reciba la camara
    private static final double VICTIM_START = 2.5;
    private static final String TAG = "tb_cine", ADVENTURE = "tb_cine_adv", ACTOR = "tb_actor";
    private static final String[] GEAR = {
            "armor.head", "armor.chest", "armor.legs", "armor.feet", "weapon.mainhand", "weapon.offhand"};

    private static final class Data {
        List<String> parts;
        double[][][] frames;      // [tick][pieza] = x, y, z, cuaternion
        double[][] camera;        // x, y, z, yaw, pitch, 1 = corte de plano
        double[][] hits;          // tick, x, y, z, tamano
        double[][] charge;        // tick, x, y, z, tamano
        int finalHit;
        double[] bossEnd;
        double[] victimEnd;
    }

    private static Data data;

    static void load() {
        try (Reader in = new InputStreamReader(UnknownRush.class.getResourceAsStream(
                "/data/threadbreaker/unknown_cinematic.json"), StandardCharsets.UTF_8)) {
            data = new Gson().fromJson(in, Data.class);
        } catch (Exception e) {
            throw new IllegalStateException("No se pudo leer unknown_cinematic.json", e);
        }
    }

    /**
     * Devuelve su modo de juego a quien se quedo dentro de una cinematica (desconexion, cierre).
     * Solo se puede llamar cuando no hay ninguna en marcha.
     */
    static void restoreLeftovers(MinecraftServer server) {
        for (String command : new String[] {
                // maniquies que quedaran de una escena cortada: fuera del mundo y eliminados
                "execute as @e[type=minecraft:mannequin,tag=" + ACTOR + "] at @s run tp @s ~ -500 ~",
                "kill @e[type=minecraft:mannequin,tag=" + ACTOR + "]",
                "execute as @a[tag=" + TAG + ",tag=" + ADVENTURE + "] run gamemode adventure @s",
                "execute as @a[tag=" + TAG + ",tag=!" + ADVENTURE + "] run gamemode survival @s",
                "tag @a[tag=" + TAG + "] remove " + ADVENTURE,
                "tag @a[tag=" + TAG + "] remove " + TAG}) {
            server.getCommands().performPrefixedCommand(
                    server.createCommandSourceStack().withSuppressedOutput(), command);
        }
    }

    private final UnknownBoss boss;
    private final UUID targetId;
    private UUID actor;
    private final Vec3 origin;
    private final float yaw;
    private final double sin, cos;
    private UUID camera;
    private UUID bolt;
    private int t = -PREP;
    private boolean started;
    private boolean finished;

    UnknownRush(UnknownBoss boss, ServerPlayer target) {
        this.boss = boss;
        this.targetId = target.getUUID();
        boss.face(target.position());
        this.yaw = boss.yaw;
        this.sin = Math.sin(Math.toRadians(yaw));
        this.cos = Math.cos(Math.toRadians(yaw));
        this.origin = target.position().subtract(at(0, 0, VICTIM_START, Vec3.ZERO));
    }

    private Vec3 at(double x, double y, double z, Vec3 from) {
        return from.add(x * cos - z * sin, y, x * sin + z * cos);
    }

    private Vec3 at(double x, double y, double z) {
        return at(x, y, z, origin);
    }

    /** Ejecuta un comando como el jugador: asi @s vale donde Minecraft solo admite jugadores. */
    private void asTarget(String command) {
        boss.run("execute as " + targetId + " run " + command);
    }

    private void start() {
        started = true;
        boss.pos = origin;
        boss.run("tag " + targetId + " add " + TAG);
        asTarget("execute if entity @s[gamemode=adventure] run tag @s add " + ADVENTURE);
        asTarget("gamemode spectator @s");
        spawnActor();
        camera = boss.display("empty", at(data.camera[0][0], data.camera[0][1], data.camera[0][2]),
                UnknownBoss.transform(0, 0, 0, 1, 1, 1));
        pose(0);
        film(0);
    }

    /** El doble del jugador: su skin, su armadura y lo que lleva en las manos. */
    private void spawnActor() {
        ServerPlayer p = boss.player(targetId);
        actor = UUID.randomUUID();
        Vec3 start = at(0, 0, VICTIM_START);
        boss.run(UnknownBoss.fmt("summon minecraft:mannequin %.3f %.3f %.3f {", start.x, start.y, start.z)
                + UnknownBoss.uuidNbt(actor) + ",Tags:[\"" + ACTOR + "\"],Invulnerable:1b,NoGravity:1b,Silent:1b,"
                + "immovable:1b,hide_description:1b,profile:{name:\"" + p.getScoreboardName() + "\"}}");
        for (String slot : GEAR) {
            boss.run("item replace entity " + actor + " " + slot + " from entity " + targetId + " " + slot);
        }
    }

    /** Coloca el maniqui donde estaba el torso grabado y manda su inclinacion y golpes al cliente. */
    private void act(int frame) {
        double[] v = data.frames[frame][data.parts.indexOf("dummy_torso")];
        double pitch = 2 * Math.atan2(v[3], v[6]);      // >0 = cae de espaldas
        // la cintura queda 0.375 por debajo del torso y 0.75 por encima de los pies
        double feet = v[1] - 0.375 * Math.cos(pitch) - 0.75;
        double z = v[2] - 0.375 * Math.sin(pitch);
        double ground = Math.max(0, feet);              // sin hundir la entidad en el suelo
        Vec3 to = at(v[0], ground, z);
        boss.run(UnknownBoss.fmt("tp %s %.3f %.3f %.3f %.2f 0", actor, to.x, to.y, to.z, yaw + 180));
        float strength = 0;
        for (double[] h : data.hits) {
            if ((int) h[0] != frame) continue;
            strength = (float) h[4];
            boss.sound("entity.player.hurt", to.add(0, 1, 0), 1f);
        }
        Entity entity = boss.level().getEntity(actor);
        // lift: altura total que se ve (negativa si esta tumbado)
        if (entity != null) boss.sendCine(entity.getId(), (float) pitch, (float) feet, strength);
    }

    private void removeActor() {
        if (actor == null) return;
        for (String slot : GEAR) boss.run("item replace entity " + actor + " " + slot + " with minecraft:air");
        boss.run("execute as " + actor + " at @s run tp @s ~ -500 ~");   // sin animacion de muerte a la vista
        boss.kill(actor);
        actor = null;
    }

    /** Devuelve false cuando ha terminado. */
    boolean tick() {
        ServerPlayer p = boss.player(targetId);
        if (p == null || !p.isAlive()) return false;
        if (!started) start();
        int frame = Math.max(0, Math.min(t, data.frames.length - 1));
        boss.pos = origin;          // las poses ya llevan el desplazamiento
        boss.yaw = yaw;
        pose(frame);
        film(frame);
        if (t >= 0) act(frame);
        // cada tick: si pulsa agacharse para salir de la camara, vuelve a ella
        if (t > -PREP + 1) asTarget("spectate " + camera + " @s");
        if (t >= 0) effects(p, frame);
        if (++t < data.frames.length) return true;
        release(true);
        return false;
    }

    private void pose(int frame) {
        double[][] f = data.frames[frame];
        int piece = 0;
        for (int i = 0; i < data.parts.size(); i++) {
            String part = data.parts.get(i);
            double[] v = f[i];
            if (!part.startsWith("dummy_") && piece < boss.partCount()) boss.posePart(boss.partId(piece++), v);
        }
    }

    private void film(int frame) {
        double[] c = data.camera[frame];
        Vec3 to = at(c[0], c[1], c[2]);
        boolean cut = c[5] != 0;                       // un corte salta, el resto se desliza
        boss.run("data merge entity " + camera + " {teleport_duration:" + (cut ? 0 : 1) + "}");
        boss.run(UnknownBoss.fmt("tp %s %.3f %.3f %.3f %.2f %.2f",
                camera, to.x, to.y, to.z, yaw + c[3], c[4]));
    }

    private void effects(ServerPlayer p, int frame) {
        if (frame == 4) {
            asTarget("title @s times 8 30 10");
            asTarget("title @s title \"U N K N O W N\"");
        }
        Vec3 forward = new Vec3(-sin, 0, cos);
        for (double[] h : data.hits) {
            if ((int) h[0] != frame) continue;
            Vec3 point = at(h[1], h[2], h[3]);
            boss.ring(point, forward, h[4] * 0.6);
            boss.run(UnknownBoss.fmt("particle minecraft:crit %.2f %.2f %.2f 0.25 0.25 0.25 0.4 %d force",
                    point.x, point.y, point.z, (int) (10 * h[4])));
            boss.sound(h[4] >= 1.6 ? "item.mace.smash_ground_heavy" : "entity.player.attack.strong", point, 0.9f);
        }
        for (double[] c : data.charge) {
            if ((int) c[0] != frame) continue;
            Vec3 point = at(c[1], c[2], c[3]);
            if (bolt == null) {
                bolt = boss.display("black_bolt_0", point, UnknownBoss.transform(0, 0, 0, 0.1, 0.1, 0.1));
            }
            boss.teleport(bolt, point, frame * 47 % 360);
            boss.reshape(bolt, UnknownBoss.transform(0, 0, 0, c[4], c[4], c[4]));
        }
        int since = frame - data.finalHit;
        if (since == 0) {
            Vec3 point = bolt == null ? p.position() : at(0, 1.4, 5.5);
            boss.flash(point, "0xC07020C0");
            boss.sound("entity.lightning_bolt.thunder", point, 0.6f);
            boss.sound("entity.generic.explode", point, 0.6f);
        }
        if (bolt != null && since >= 0) {
            if (since >= 24) {
                boss.kill(bolt);
                bolt = null;
            } else {
                double size = since < 4 ? 1 + since : 5 - (since - 4) * 0.2;
                boss.reshape(bolt, UnknownBoss.transform(0, 0, 0, size, size, size));
                if (since % 2 == 0) {
                    boss.run("data merge entity " + bolt + " {" + UnknownBoss.item("black_bolt_" + since / 2 % 2) + "}");
                }
            }
        }
    }

    /** Recoge la escena y devuelve al jugador; con damage = true ha llegado al final. */
    private void release(boolean damage) {
        if (finished || !started) return;
        finished = true;
        removeActor();
        if (camera != null) boss.kill(camera);
        if (bolt != null) boss.kill(bolt);
        camera = null;
        bolt = null;
        if (damage) boss.pos = at(data.bossEnd[0], data.bossEnd[1], data.bossEnd[2]);
        ServerPlayer p = boss.player(targetId);
        if (p == null) return;                     // se restaura cuando vuelva a entrar
        asTarget("execute if entity @s[tag=" + ADVENTURE + "] run gamemode adventure @s");
        asTarget("execute if entity @s[tag=!" + ADVENTURE + "] run gamemode survival @s");
        boss.run("tag " + targetId + " remove " + ADVENTURE);
        boss.run("tag " + targetId + " remove " + TAG);
        Vec3 land = damage ? at(data.victimEnd[0], data.victimEnd[1], data.victimEnd[2])
                : at(0, 0, VICTIM_START);
        boss.run(UnknownBoss.fmt("tp %s %.3f %.3f %.3f %.2f 0", targetId, land.x, land.y, land.z, yaw + 180));
        p.fallDistance = 0;
        if (!damage) return;
        float safe = Math.min(HITS, p.getHealth() - 1f);   // el combo deja al menos medio corazon
        if (safe > 0) {
            ((EntityAccessor) p).tb$setInvulnerableTime(0);
            boss.hurt(p, safe);
        }
        ((EntityAccessor) p).tb$setInvulnerableTime(0);
        boss.hurt(p, FINISHER);
        boss.run("effect give " + targetId + " minecraft:darkness 2 0 true");
        boss.sendStun(p.getId(), 30, 1);
    }

    void finish() {
        release(false);
    }
}
