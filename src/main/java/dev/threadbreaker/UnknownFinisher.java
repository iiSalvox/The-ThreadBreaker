package dev.threadbreaker;

import com.google.gson.Gson;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * Finisher final, en tres partes: al llegar al 1 % el jefe sale despedido y frena clavando la espada
 * (deja una grieta); se queda de rodillas hasta que alguien le hace clic derecho; y entonces viene el
 * duelo, como cinematica: quien ha hecho clic pasa a espectador y le sustituye un maniqui con su skin.
 *
 * La coreografia esta en unknown_finisher.json (tools/finisher_anim.py). Escena: +z desde el jefe
 * hacia el jugador, camara en -x.
 */
final class UnknownFinisher {
    private static final int PUSH = 44, SLIDE_FROM = 2, SLIDE_TO = 31, PLANT = 9;
    private static final int PREP = 3;
    private static final double REACH = 6;

    private static final class Data {
        List<String> parts;
        double[][][] frames;       // duelo: [tick][pieza] = x, y, z, cuaternion
        double[][][] stagger;      // empujon
        double[][][] down;         // de rodillas, en bucle
        double[][] path;           // doble del jugador: x, z
        double[][] camera;         // x, y, z, yaw, pitch, 1 = corte
        double[][] hits;           // tick, fuerza, x, y, z
        double[][] sounds;         // tick, cual de SOUNDS, tono
        double[][] fx;             // tick, efecto, x, y, z, tamano, inclinacion
        double[] grind;            // forcejeo: desde, hasta
        double[][] spark;          // por tick: donde se cruzan las hojas
        double[][][] trails;       // por tick: triangulos de estela que nacen: tipo, t, q, s, r
        int shatter, gone;         // empieza a deshacerse y desaparece
        int end;
        double[] bossEnd;
        double[] playerEnd;
    }

    // en el orden de tools/finisher_anim.py
    private static final String[] SOUNDS = {"rush.draw", "rush.dash", "rush.slash", "rush.heavy", "rush.unsheathe"};

    private static Data data;

    static void load() {
        try (Reader in = new InputStreamReader(UnknownFinisher.class.getResourceAsStream(
                "/data/threadbreaker/unknown_finisher.json"), StandardCharsets.UTF_8)) {
            data = new Gson().fromJson(in, Data.class);
        } catch (Exception e) {
            throw new IllegalStateException("No se pudo leer unknown_finisher.json", e);
        }
    }

    private enum Phase { PUSHED, DOWN, SCENE }

    private final UnknownBoss boss;
    private final List<UUID> rift = new ArrayList<>();
    private Phase phase = Phase.PUSHED;
    private int t;
    private float yaw;
    private final Vec3 start, away;        // desde donde sale y hacia donde
    private Vec3 crack;                    // ultimo punto de la grieta

    // duelo
    private UUID targetId, camera, actor;
    private Vec3 origin;
    private double sin, cos;
    private int side = 1;
    private boolean posed;

    // estelas de las hojas: un anillo de triangulos por tipo, cada uno dura TRAIL_LIFE ticks
    private static final int TRAIL_SLOTS = 8, TRAIL_LIFE = 4;
    private static final String[] TRAILS = {"trail_pa", "trail_ba", "trail_pc", "trail_bc"};
    private final UUID[][] trail = new UUID[TRAILS.length][TRAIL_SLOTS];
    private final int[][] born = new int[TRAILS.length][TRAIL_SLOTS];
    private final int[] next = new int[TRAILS.length];

    UnknownFinisher(UnknownBoss boss, Vec3 pusher) {
        this.boss = boss;
        if (pusher.subtract(boss.pos).horizontalDistance() < 0.1) pusher = boss.pos.add(boss.forward());
        boss.face(pusher);
        this.yaw = boss.yaw;
        this.start = boss.pos;
        this.away = boss.forward().scale(-1);
        boss.flash(boss.pos.add(0, 1.6, 0), "0xD0F0F0FF");
        boss.sound("item.mace.smash_ground_heavy", boss.pos, 0.7f);
        boss.sound("entity.wither.hurt", boss.pos, 0.5f);
        burst("crit", boss.pos.add(0, 1.6, 0), 0.4, 0.8, 40);
    }

    /** Hay una cinematica en marcha (alguien esta de espectador). */
    boolean filming() {
        return phase == Phase.SCENE;
    }

    /** Devuelve false cuando el jefe ha desaparecido. */
    boolean tick() {
        switch (phase) {
            case PUSHED -> pushed();
            case DOWN -> waiting();
            case SCENE -> {
                return scene();
            }
        }
        return true;
    }

    // ---------- el empujon ----------
    private void pushed() {
        boss.yaw = yaw;
        if (t >= SLIDE_FROM && t <= SLIDE_TO) slide();
        frame(data.stagger[Math.min(t, data.stagger.length - 1)]);
        if (t == PLANT) {
            crack = tip(data.stagger[t]);
            boss.sound("item.trident.hit_ground", crack, 0.5f);
            boss.sound("entity.generic.explode", crack, 1.4f);
            boss.ring(crack.add(0, 0.2, 0), away, 1.4);
        }
        if (t > PLANT && t <= SLIDE_TO + 1 && (t - PLANT) % 2 == 0) split(tip(data.stagger[t]));
        if (++t >= PUSH) {
            phase = Phase.DOWN;
            t = 0;
            boss.run(UnknownBoss.fmt("execute positioned %.2f %.2f %.2f run title @a[distance=..48] actionbar "
                    + "{text:\"Unknown ha caido. Acercate y haz clic derecho.\",color:\"light_purple\"}",
                    boss.pos.x, boss.pos.y, boss.pos.z));
        }
    }

    /** Retrocede frenando, sin meterse en las paredes. */
    private void slide() {
        double done = out((t - SLIDE_FROM) / (double) (SLIDE_TO - SLIDE_FROM + 1));
        double next = out((t + 1 - SLIDE_FROM) / (double) (SLIDE_TO - SLIDE_FROM + 1));
        Vec3 step = away.scale(Tuning.FINISHER_PUSH * (next - done));
        Vec3 to = boss.pos.add(step.x, 0, step.z);
        if (boss.fits(to)) boss.pos = to;
        else if (boss.fits(to.add(0, 1, 0))) boss.pos = to.add(0, 1, 0);
    }

    private static double out(double u) {
        u = Math.max(0, Math.min(1, u));
        return 1 - Math.pow(1 - u, 1.25);     // sigue arrastrandose con la espada clavada
    }

    /** Donde toca el suelo la punta de la espada. */
    private Vec3 tip(double[][] pose) {
        double[] v = pose[data.parts.indexOf("sword")];
        double x = v[3], y = v[4], z = v[5], w = v[6];
        double lx = v[0] + 2 * (x * y - z * w) * 1.4;
        double lz = v[2] + 2 * (y * z + x * w) * 1.4;
        double a = Math.toRadians(yaw);
        return boss.pos.add(lx * Math.cos(a) - lz * Math.sin(a), 0, lx * Math.sin(a) + lz * Math.cos(a));
    }

    /** Un tramo de grieta desde el punto anterior. */
    private void split(Vec3 to) {
        Vec3 d = to.subtract(crack);
        double length = d.horizontalDistance();
        if (length < 0.05) return;
        Vec3 mid = crack.add(d.scale(0.5)).add(0, 0.05 + 0.002 * rift.size(), 0);
        float turn = (float) Math.toDegrees(Math.atan2(-d.x, d.z));
        UUID piece = boss.display("rift", mid, UnknownBoss.transform(0, 0, 0, 3.0, 1, length * 1.5));
        boss.teleport(piece, mid, turn);
        rift.add(piece);
        burst("large_smoke", to.add(0, 0.2, 0), 0.3, 0.02, 6);
        burst("reverse_portal", to.add(0, 0.3, 0), 0.4, 0.05, 14);
        burst("crit", to.add(0, 0.2, 0), 0.2, 0.5, 10);
        if (rift.size() % 3 == 1) boss.sound("block.anvil.land", to, 0.5f);
        crack = to;
    }

    // ---------- de rodillas ----------
    private void waiting() {
        boss.yaw = yaw;
        frame(data.down[t % data.down.length]);
        if (t % 20 == 0) {
            for (ServerPlayer p : boss.players()) {
                if (boss.canFight(p) && p.position().subtract(boss.pos).length() <= REACH) {
                    boss.run("title " + p.getUUID() + " actionbar {text:\"Clic derecho para rematar a Unknown\","
                            + "color:\"gold\",bold:true}");
                }
            }
        }
        if (t % 6 == 0) burst("reverse_portal", boss.pos.add(0, 1, 0), 0.5, 0.02, 6);
        t++;
    }

    /** Clic derecho sobre el jefe. */
    void begin(ServerPlayer p) {
        if (phase != Phase.DOWN || !boss.canFight(p) || p.position().subtract(boss.pos).length() > REACH) return;
        phase = Phase.SCENE;
        targetId = p.getUUID();
        t = -PREP;
        posed = false;
        stage(p.position());
        boss.run("tag " + targetId + " add " + UnknownRush.TAG);
        asTarget("execute if entity @s[gamemode=adventure] run tag @s add " + UnknownRush.ADVENTURE);
        // sin espada: se le da una
        asTarget("execute unless items entity @s weapon.mainhand #threadbreaker:finisher_swords run give @s minecraft:iron_sword");
        actor = UUID.randomUUID();
        Vec3 at = world(data.path[0][0], 0, data.path[0][1]);
        boss.run(UnknownBoss.fmt("summon minecraft:mannequin %.3f %.3f %.3f {", at.x, at.y, at.z)
                + UnknownBoss.uuidNbt(actor) + ",Tags:[\"" + UnknownRush.ACTOR + "\"],Invulnerable:1b,NoGravity:1b,"
                + "Silent:1b,immovable:1b,hide_description:1b,profile:{name:\"" + p.getScoreboardName() + "\"}}");
        for (String slot : UnknownRush.GEAR) {
            boss.run("item replace entity " + actor + " " + slot + " from entity " + targetId + " " + slot);
        }
        boss.run("execute unless items entity " + actor + " weapon.mainhand #threadbreaker:finisher_swords run "
                + "item replace entity " + actor + " weapon.mainhand with minecraft:iron_sword");
        boss.run(UnknownBoss.fmt("tp %s %.3f %.3f %.3f %.2f 0", actor, at.x, at.y, at.z, yaw + 180));
        asTarget("gamemode spectator @s");
        double[] c = data.camera[0];
        camera = boss.display("empty", world(side * c[0], c[1], c[2]), UnknownBoss.transform(0, 0, 0, 1, 1, 1));
    }

    /**
     * Orienta la escena hacia quien remata; si no hay sitio, prueba girandola. El jefe se queda donde
     * esta: la escena parte de el.
     */
    private void stage(Vec3 from) {
        boss.face(from);
        float wanted = boss.yaw;
        for (float turn : new float[] {0, 45, -45, 90, -90, 135, -135, 180}) {
            orient(wanted + turn);
            if (boss.fits(world(0, 0, -5)) && boss.fits(world(0, 0, -2)) && boss.fits(world(0, 0, 3))
                    && boss.fits(world(0, 0, 6.5))) {
                return;
            }
        }
        orient(wanted);
    }

    private void orient(float turn) {
        yaw = turn;
        sin = Math.sin(Math.toRadians(turn));
        cos = Math.cos(Math.toRadians(turn));
        origin = boss.pos;
        side = !boss.fits(world(-6, 1, 0)) && boss.fits(world(6, 1, 0)) ? -1 : 1;
    }

    private Vec3 world(double x, double y, double z) {
        return origin.add(x * cos - z * sin, y, x * sin + z * cos);
    }

    private void asTarget(String command) {
        boss.run("execute as " + targetId + " run " + command);
    }

    // ---------- el duelo ----------
    private boolean scene() {
        ServerPlayer p = boss.player(targetId);
        if (p == null || p.level() != boss.level() || !p.isAlive()) {
            release(false);                 // se fue a medias: vuelve a esperar de rodillas
            phase = Phase.DOWN;
            boss.pos = origin;
            t = 0;
            return true;
        }
        int now = Math.max(0, t);
        boss.pos = origin;                  // las poses ya llevan el desplazamiento
        boss.yaw = yaw;
        film(now);
        if (t > -PREP + 1) asTarget("spectate " + camera + " @s");
        if (now < data.shatter) frame(data.frames[now]);
        else dissolve(now);
        if (t >= 0) {
            act(now);
            effects(now);
            trails(now);
        }
        if (++t < data.end) return true;
        release(true);
        return false;
    }

    private void film(int frame) {
        double[] c = data.camera[frame];
        Vec3 to = world(side * c[0], c[1], c[2]);
        boss.run("data merge entity " + camera + " {teleport_duration:" + (c[5] != 0 ? 0 : 1) + "}");
        boss.run(UnknownBoss.fmt("tp %s %.3f %.3f %.3f %.2f %.2f",
                camera, to.x, to.y, to.z, yaw + side * c[3], c[4]));
    }

    /** Mueve el doble; su postura la anima el cliente con una sola orden. */
    private void act(int frame) {
        if (actor == null) return;
        Vec3 at = world(data.path[frame][0], 0, data.path[frame][1]);
        boss.run(UnknownBoss.fmt("tp %s %.3f %.3f %.3f %.2f 0", actor, at.x, at.y, at.z, yaw + 180));
        if (posed) return;
        Entity entity = boss.level().getEntity(actor);
        if (entity == null) return;
        boss.sendStun(entity.getId(), data.end - frame + 20, FinisherPose.ID);
        posed = true;
    }

    private void effects(int frame) {
        for (double[] s : data.sounds) {
            if ((int) s[0] != frame) continue;
            Vec3 point = world(0, 1.4, data.path[frame][1] * 0.5);
            boss.run(UnknownBoss.fmt("playsound threadbreaker:%s hostile @a %.2f %.2f %.2f 1.4 %.2f",
                    SOUNDS[(int) s[1]], point.x, point.y, point.z, s[2]));
        }
        for (double[] e : data.fx) {
            if ((int) e[0] == frame) effect((int) e[1], world(e[2], e[3], e[4]), e[5], e[6]);
        }
        for (double[] h : data.hits) {
            if ((int) h[0] == frame) clash(world(h[2], h[3], h[4]), (int) h[1], frame);
        }
        // choque de fuerza: chispas donde se cruzan las hojas
        if (frame > data.grind[0] && frame < data.grind[1] && frame % 3 == 0) {
            double[] c = data.spark[frame];
            Vec3 point = world(c[0], c[1], c[2]);
            burst("crit", point, 0.08, 0.6, 7);
            burst("electric_spark", point, 0.1, 0.4, 4);
            if (frame % 9 == 0) boss.sound("block.grindstone.use", point, 1.6f);
        }
    }

    /** Las estelas: nacen donde paso la hoja, se deshilachan y desaparecen. */
    private void trails(int frame) {
        for (int kind = 0; kind < TRAILS.length; kind++) {
            for (int i = 0; i < TRAIL_SLOTS; i++) {
                if (trail[kind][i] == null || born[kind][i] < 0) continue;
                int age = frame - born[kind][i];
                if (age >= TRAIL_LIFE - 1) {
                    boss.run("data merge entity " + trail[kind][i] + " {interpolation_duration:0,start_interpolation:0,"
                            + UnknownBoss.transform(0, 0, 0, 0, 0, 0) + "}");
                    born[kind][i] = -1;
                } else if (age > 0) {
                    boss.run("data merge entity " + trail[kind][i] + " {" + UnknownBoss.item(TRAILS[kind] + age) + "}");
                }
            }
        }
        for (double[] v : data.trails[frame]) {
            int kind = (int) v[0], i = next[kind];
            next[kind] = (i + 1) % TRAIL_SLOTS;
            if (trail[kind][i] == null) {
                trail[kind][i] = boss.display("empty", origin, UnknownBoss.transform(0, 0, 0, 0, 0, 0));
                boss.teleport(trail[kind][i], origin, yaw);
            }
            born[kind][i] = frame;
            boss.run(UnknownBoss.fmt("data merge entity %s {interpolation_duration:0,start_interpolation:0,%s,"
                    + "transformation:{translation:[%.4ff,%.4ff,%.4ff],left_rotation:[%.4ff,%.4ff,%.4ff,%.4ff],"
                    + "scale:[%.4ff,%.4ff,%.4ff],right_rotation:[%.4ff,%.4ff,%.4ff,%.4ff]}}",
                    trail[kind][i], UnknownBoss.item(TRAILS[kind] + 0),
                    v[1], v[2], v[3], v[4], v[5], v[6], v[7], v[8], v[9], v[10], v[11], v[12], v[13], v[14]));
        }
    }

    private void clearTrails() {
        for (UUID[] ring : trail) {
            for (int i = 0; i < ring.length; i++) {
                if (ring[i] != null) boss.kill(ring[i]);
                ring[i] = null;
            }
        }
    }

    /** Destello en cruz donde se cruzan las hojas, siempre de cara a quien mira. */
    private void star(Vec3 at, double size) {
        UUID id = boss.fx.play("fx_star", at, 7, yaw, age -> {
            double s = size * Fx.out(age, 2) * Fx.fade(age, 7, 5);
            return new double[] {s, s, 1, 0, 0, 0, age * 0.12};
        });
        boss.run("data merge entity " + id + " {billboard:\"center\"}");
    }

    /** Polvo, estelas de los tajos, ondas, los cortes finales y el aura. */
    private void effect(int kind, Vec3 point, double size, double tilt) {
        switch (kind) {
            case 0 -> {
                burst("large_smoke", point.add(0, 0.15, 0), 0.25 * size, 0.04, (int) (8 * size));
                burst("cloud", point.add(0, 0.1, 0), 0.2 * size, 0.08, (int) (6 * size));
            }
            case 1 -> boss.fx.play("fx_slash", point, 8, yaw, age -> {
                double s = size * (0.7 + 0.35 * Fx.out(age, 5)), w = Fx.fade(age, 8, 4);
                return new double[] {s * w, 1, s, 0, -0.9 + 1.5 * Fx.out(age, 6), 0, tilt};
            });
            case 2 -> {
                boss.flash(point, "0x80FFFFFF");
                burst("cloud", point, 0.2, 0.55, 45);
                burst("end_rod", point, 0.1, 0.45, 30);
                for (int i = 0; i < 28; i++) {
                    double a = i * Math.PI / 14;
                    burst("electric_spark", point.add(Math.cos(a) * size * 0.45, 0, Math.sin(a) * size * 0.45), 0.02, 0.1, 2);
                }
                boss.sound("item.mace.smash_ground_heavy", point, 1.2f);
            }
            case 3 -> {
                boss.fx.play("fx_slash", point, 12, yaw, age -> {
                    double s = size * (0.8 + 0.2 * Fx.out(age, 3)), w = Fx.fade(age, 12, 6);
                    return new double[] {s * w, 1, s, 0, 0.4, tilt, Math.PI / 2};
                });
                boss.flash(point, "0x90E0E0FF");
                burst("crit", point, 0.4, 0.9, 30);
                boss.sound("block.glass.break", point, 0.8f);
            }
            default -> {
                burst("reverse_portal", point, 0.5 * size, 0.1, (int) (30 * size));
                burst("soul_fire_flame", point, 0.3 * size, 0.03, (int) (8 * size));
                boss.sound("block.beacon.power_select", point, 0.5f);
                if (size > 1) boss.sound("entity.wither.ambient", point, 0.6f);
            }
        }
    }

    private void clash(Vec3 point, int strength, int frame) {
        if (strength >= 3) {                                 // el corte final: se queda helado
            boss.flash(point, "0xF0E0F4FF");
            boss.flash(point.add(0, 0.6, 0), "0xA0A060FF");
            flare("fx_flare_violet", point, 6, 14);
            star(point, 6.5);
            boss.fx.play("fx_slash", point, 16, yaw, age -> {
                double s = 4.5 * (0.6 + 0.4 * Fx.out(age, 4)) * Fx.fade(age, 16, 7);
                return new double[] {s, 1, s, 0, 2.4 + 0.05 * age, 0, Math.PI / 2};
            });
            boss.sound("block.glass.break", point, 0.5f);
            boss.sound("entity.player.hurt_freeze", point, 0.5f);
            boss.sound("entity.generic.explode", point, 1.5f);
            burst("snowflake", point, 0.6, 0.12, 90);
            burst("crit", point, 0.3, 1.4, 60);
            return;
        }
        double size = strength >= 2 ? 1.5 : 0.9;
        flare("fx_flare", point, size, 6);
        star(point, strength >= 2 ? 3.6 : 2.0);
        burst("crit", point, 0.1, 0.8, strength >= 2 ? 30 : 16);
        boss.sound("block.anvil.place", point, strength >= 2 ? 1.5f : 1.9f);
        if (strength >= 2) {
            boss.flash(point, "0x60C0F0FF");
            boss.sound("item.mace.smash_air", point, 1.2f);
        }
    }

    /** El jefe, helado, se deshace pieza a pieza. */
    private void dissolve(int frame) {
        double[][] pose = data.frames[data.shatter - 1];
        int piece = 0;
        for (int i = 0; i < pose.length && piece < boss.partCount(); i++) {
            double u = Math.max(0, Math.min(1, (frame - data.shatter - i % 5 * 3) / (double) (data.gone - data.shatter - 12)));
            double[] v = pose[i];
            double size = 1 - u;
            double lift = u * u * (0.8 + i % 3 * 0.4);
            boss.reshape(boss.partId(piece++), UnknownBoss.fmt("transformation:{translation:[%.4ff,%.4ff,%.4ff],"
                    + "left_rotation:[%.4ff,%.4ff,%.4ff,%.4ff],right_rotation:[0f,1f,0f,0f],scale:[%.3ff,%.3ff,%.3ff]}",
                    v[0], v[1] + lift, v[2], v[3], v[4], v[5], v[6], size, size, size));
        }
        Vec3 body = world(0, 1.4, data.bossEnd[2]);
        if (frame < data.gone && frame % 2 == 0) {
            burst("reverse_portal", body, 0.5, 0.08, 30);
            burst("snowflake", body, 0.6, 0.03, 12);
        }
        if (frame == data.shatter) boss.sound("entity.wither.death", body, 0.6f);
        if (frame == data.gone - 6) {
            boss.sound("block.glass.break", body, 0.7f);
            boss.sound("block.beacon.deactivate", body, 0.6f);
            flare("fx_flare_violet", body, 4, 10);
            burst("end_rod", body, 0.3, 0.25, 50);
        }
    }

    private void flare(String model, Vec3 at, double size, int life) {
        boss.fx.play(model, at, life, yaw, age -> {
            double s = size * Fx.out(age, 2) * Fx.fade(age, life, Math.max(1, life - 2));
            return new double[] {s, s, s, -s / 2, age * 0.25, 0, 0};
        });
    }

    private void burst(String particle, Vec3 at, double spread, double speed, int count) {
        boss.run(UnknownBoss.fmt("particle minecraft:%s %.2f %.2f %.2f %.2f %.2f %.2f %.2f %d force",
                particle, at.x, at.y, at.z, spread, spread, spread, speed, count));
    }

    private void frame(double[][] pose) {
        for (int i = 0; i < pose.length && i < boss.partCount(); i++) boss.posePart(boss.partId(i), pose[i]);
    }

    /** Recoge la escena y devuelve al jugador. */
    private void release(boolean finished) {
        clearTrails();
        if (actor != null) {
            for (String slot : UnknownRush.GEAR) boss.run("item replace entity " + actor + " " + slot + " with minecraft:air");
            boss.run("execute as " + actor + " at @s run tp @s ~ -500 ~");
            boss.kill(actor);
            actor = null;
        }
        if (camera != null) boss.kill(camera);
        camera = null;
        if (targetId == null || boss.player(targetId) == null) return;     // se restaura cuando vuelva a entrar
        asTarget("execute if entity @s[tag=" + UnknownRush.ADVENTURE + "] run gamemode adventure @s");
        asTarget("execute if entity @s[tag=!" + UnknownRush.ADVENTURE + "] run gamemode survival @s");
        boss.run("tag " + targetId + " remove " + UnknownRush.ADVENTURE);
        boss.run("tag " + targetId + " remove " + UnknownRush.TAG);
        Vec3 land = finished ? world(data.playerEnd[0], 0, data.playerEnd[2]) : world(data.path[0][0], 0, data.path[0][1]);
        boss.run(UnknownBoss.fmt("tp %s %.3f %.3f %.3f %.2f 0", targetId, land.x, land.y, land.z, yaw + 180));
        if (finished) {
            boss.run("title @a title {text:\" \"}");
            boss.run("title @a subtitle {text:\"Unknown ha sido derrotado\",color:\"light_purple\"}");
        }
        targetId = null;
    }

    void finish() {
        if (phase == Phase.SCENE) release(false);
        rift.forEach(boss::kill);
        rift.clear();
    }
}
