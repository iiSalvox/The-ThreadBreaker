package dev.threadbreaker;

import dev.threadbreaker.mixin.EntityAccessor;
import com.google.gson.Gson;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Jefe Unknown. El cuerpo es un golem de hierro invisible (vida y golpes) y el
 * modelo son item_display que se mueven con las animaciones de unknown_anim.json.
 * Pensado para una arena plana: no esquiva paredes.
 */
public final class UnknownBoss {
    // Ajustes (20 ticks = 1 s)
    private static final float HEALTH = 1500f;
    private static final int BARS = 19;               // barras de vida, estilo KH
    private static final double CHARGE_SPEED = 0.42;
    private static final TagKey<Item> SPEARS = TagKey.create(Registries.ITEM,
            Identifier.fromNamespaceAndPath("minecraft", "spears"));
    // lanzas que pueden abrir el duelo (sin madera, piedra ni oro): data/threadbreaker/tags/item/qte_spears.json
    private static final TagKey<Item> QTE_SPEARS = TagKey.create(Registries.ITEM,
            Identifier.fromNamespaceAndPath(ThreadBreaker.MOD_ID, "qte_spears"));
    private static final int SPEAR_WAIT = 160;        // tras un duelo, no abre otro enseguida (8 s)
    private static final float SLAM_DAMAGE = 8f;
    private static final float SLASH_DAMAGE = 4f;
    private static final float DRILL_DAMAGE = 2f;     // 4 impactos
    private static final float FINISH_DAMAGE = 4f;
    private static final double SWORD_RADIUS = 0.3;   // grosor de la hitbox del arma
    private static final double DRILL_RADIUS = 0.5;
    private static final double SWORD_TIP = 1.5;      // de la empunadura a la punta, en bloques
    private static final double GRIP = -0.25;
    private static final double SLAM_RANGE = 4.0;
    private static final double CIRCLE_RADIUS = 4.75;
    private static final int STUN = 40;          // 2 segundos
    private static final int PAUSE = 30;         // entre ataques
    private static final double SPEED = 0.22;
    private static final double AGGRO = 64;

    // orden de ataques: el combo basico va entre los especiales
    private static final Mode[] ROTATION = {
        Mode.QUAD, Mode.COMBO, Mode.BASIC, Mode.JUMP, Mode.QUAD, Mode.RUSH, Mode.BASIC, Mode.DRILL};
    private static final float BASIC_DAMAGE = 4f;
    private static final float BASIC_FINISH = 6f;
    private static final int HITSTUN = 12;

    private enum Mode {
        IDLE, CHASE, COMBO, JUMP, CIRCLE, END, RECOVER, RUSH, DRILL, QTE,
        BASIC, HURT, REVENGE, DESPERATION, QUAD, EVADE, BLOCK, THROW, SHOCK, CHAOS, FINISH
    }

    private static final class Data {
        List<String> parts;
        Map<String, double[][][]> clips;
        Map<String, double[][]> paths;
    }

    private static Data data;
    private static UnknownBoss current;
    private static boolean showHitbox;
    private static int sweep;

    private final MinecraftServer server;
    private final ServerLevel level;
    private final UUID body = UUID.randomUUID();
    private final List<UUID> parts = new ArrayList<>();
    private final List<UUID> effects = new ArrayList<>();
    private final List<UUID> pillars = new ArrayList<>();
    private final List<UUID> crystals = new ArrayList<>();
    private final Map<UUID, Vec3> stunned = new HashMap<>();
    private final Map<UUID, Integer> stunEnd = new HashMap<>();
    private UUID circle;
    final Fx fx = new Fx(this);
    private UUID burst;
    Vec3 pos;
    private UnknownRush rush;
    private UnknownChaos chaos;
    private UnknownFinisher finisher;
    private Vec3 lastStand;               // a 1 % de vida: desde donde le empujan
    private boolean beaten;               // ya esta rendido: la vida no baja mas
    private UnknownQte qte;
    private UnknownDesperation desperation;
    private final Vec3 home;              // donde aparecio: centro de la arena
    private final RevengeValue revenge = new RevengeValue();
    private final java.util.Map<UUID, Integer> lastHitBy = new java.util.HashMap<>();   // inmunidad por atacante
    final Adaptation adaptation = new Adaptation();
    private int dodges;                   // esquivas hechas
    private boolean punish;               // contraatacar al acabar la esquiva
    private final Map<UUID, Integer> hitters = new HashMap<>();   // quien le ha pegado y cuando
    private int shockWait;
    private double shockY;                // suelo bajo el mientras levita
    private int blocked;                  // ticks seguidos chocando
    private boolean flinch;               // golpe recibido pendiente de reaccionar
    private boolean desperate;            // el desperation move solo sale una vez
    private final UnknownSenses senses = new UnknownSenses(this);
    private UnknownRevenge burstAttack;
    private ServerPlayer focus;           // objetivo de este tick
    private int frontHits;                // golpes de frente seguidos
    private int lastFront;
    private boolean counter;              // tras bloquear, contraataca
    private Vec3 step = Vec3.ZERO;        // esquiva
    private UUID arrow;
    private Vec3 throwTo;
    private Vec3 thrown;                  // espada en el aire
    private int hurtSide;
    private float hp = HEALTH;
    private String barName = "";
    private final Map<UUID, Vec3> lastPos = new HashMap<>();
    private final Map<UUID, Vec3> speed = new HashMap<>();
    private Vec3 from;
    private Vec3 to;
    private Vec3 impact;
    float yaw;
    private double groundY;
    private Mode mode = Mode.IDLE;
    private int t;
    private int age;
    private int cooldown = 40;
    private int spearWait;
    private int huntWait;                 // espera entre saltos de caza
    private int lastFlinch = -1000;
    private final Guard guard = new Guard();
    private final Set<UUID> hitThisSwing = new HashSet<>();
    private int waveStart = -1;
    private int nextAttack;   // posicion en ROTATION

    private UnknownBoss(ServerLevel level, Vec3 pos) {
        this.level = level;
        this.server = level.getServer();
        this.pos = pos;
        this.home = pos;
    }

    static void register() {
        try (Reader in = new InputStreamReader(UnknownBoss.class.getResourceAsStream(
                "/data/threadbreaker/unknown_anim.json"), StandardCharsets.UTF_8)) {
            data = new Gson().fromJson(in, Data.class);
        } catch (Exception e) {
            throw new IllegalStateException("No se pudo leer unknown_anim.json", e);
        }

        UnknownRush.load();
        UnknownFinisher.load();

        // clic derecho sobre el jefe rendido: empieza el remate
        UseEntityCallback.EVENT.register((player, world, hand, entity, hit) -> {
            UnknownBoss boss = current;
            if (boss == null || !(player instanceof ServerPlayer p) || !entity.getUUID().equals(boss.body)) {
                return InteractionResult.PASS;
            }
            if (hand == InteractionHand.MAIN_HAND && boss.finisher != null) boss.finisher.begin(p);
            return InteractionResult.SUCCESS;
        });

        CommandRegistrationCallback.EVENT.register((dispatcher, registry, environment) -> {
            LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal("unknown")
                    .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS));
            root.then(Commands.literal("spawn").executes(c -> {
                remove();
                CommandSourceStack source = c.getSource();
                current = new UnknownBoss(source.getLevel(), source.getPosition());
                current.spawn();
                return 1;
            }));
            root.then(Commands.literal("remove").executes(c -> {
                remove();
                return 1;
            }));
            root.then(Commands.literal("combo").executes(c -> force(Mode.COMBO)));
            root.then(Commands.literal("circle").executes(c -> force(Mode.JUMP)));
            root.then(Commands.literal("hitbox").executes(c -> {
                showHitbox = !showHitbox;
                return 1;
            }));
            root.then(Commands.literal("basic").executes(c -> force(Mode.BASIC)));
            root.then(Commands.literal("revenge").executes(c -> force(Mode.REVENGE)));
            root.then(Commands.literal("quad").executes(c -> force(Mode.QUAD)));
            root.then(Commands.literal("evade").executes(c -> force(Mode.EVADE)));
            root.then(Commands.literal("block").executes(c -> force(Mode.BLOCK)));
            root.then(Commands.literal("throw").executes(c -> force(Mode.THROW)));
            root.then(Commands.literal("desperation").executes(c -> {
                if (current == null || current.qte != null || current.desperation != null) return 0;
                current.startDesperation();
                return 1;
            }));
            root.then(Commands.literal("rush").executes(c -> force(Mode.RUSH)));
            root.then(Commands.literal("chaos").executes(c -> force(Mode.CHAOS)));
            root.then(Commands.literal("drill").executes(c -> force(Mode.DRILL)));
            // prueba del finisher sin tener que bajarle la vida
            root.then(Commands.literal("finisher").executes(c -> {
                if (current == null || current.finisher != null) return 0;
                current.hp = HEALTH * Tuning.FINISHER_HP;
                current.beaten = true;
                current.lastStand = c.getSource().getPosition();
                return 1;
            }));
            root.then(Commands.literal("hp").then(Commands.argument("vida", IntegerArgumentType.integer(1, (int) HEALTH))
                    .executes(c -> {
                        if (current == null) return 0;
                        current.hp = IntegerArgumentType.getInteger(c, "vida");
                        return 1;
                    })));
            dispatcher.register(root);
        });

        // El golem solo pone la hitbox: la vida real (1500) se lleva aparte, porque
        // el atributo max_health de Minecraft no pasa de 1024.
        ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
            UnknownBoss boss = current;
            if (boss == null || !entity.getUUID().equals(boss.body)) return true;
            if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return true;   // /kill
            // asfixia, cactus, fuego, caidas...: el escenario no le hace dano ni le frena
            if (source.getEntity() == null) return false;
            if (boss.beaten) return false;                     // ya solo queda rematarlo
            if (boss.qte != null || boss.mode == Mode.REVENGE || (boss.age - boss.lastHitBy.getOrDefault(boss.attackerId(source.getEntity()), -100) < 10
                    && ((EntityAccessor) entity).tb$getInvulnerableTime() > 0)) return false;
            // proyectiles: se decide en el impacto, vengan de donde vengan
            if (source.getEntity() instanceof ServerPlayer shooter && source.getDirectEntity() instanceof Projectile shot
                    && boss.stopShot(shooter, shot)) return false;
            // quien le esta pegando, aunque el golpe no llegue a entrar
            if (source.getEntity() instanceof ServerPlayer hitter) boss.hitters.put(hitter.getUUID(), boss.age);
            if (boss.mode == Mode.SHOCK) return false;
            // mientras se aparta, los golpes no le alcanzan
            if (boss.mode == Mode.EVADE && boss.t < 10 && source.getDirectEntity() == source.getEntity()) return false;
            // con el arma en guardia no le entran los proyectiles
            if (boss.mode == Mode.BLOCK && source.getDirectEntity() != source.getEntity()) return false;
            if (boss.mode == Mode.RUSH || boss.mode == Mode.CHAOS) return false;   // cinematica
            if (boss.mode == Mode.DESPERATION) return false;   // solo lo corta un tackle
            if (source.getEntity() instanceof ServerPlayer attacker && boss.reactToHit(attacker,
                    source.getDirectEntity() == attacker, amount)) return false;
            ((EntityAccessor) entity).tb$setInvulnerableTime(20);
            boss.lastHitBy.put(boss.attackerId(source.getEntity()), boss.age);
            float taken = amount;
            if (source.getEntity() instanceof ServerPlayer attacker) {
                Adaptation.Kind kind = kind(attacker, source.getDirectEntity());
                taken = amount * boss.adaptation.multiplier(kind);
                boss.adapt(kind, amount / Math.max(1, boss.senses.count));   // en grupo tarda lo mismo
                taken = boss.guard.filter(taken, boss.age, source.getDirectEntity() instanceof Projectile,
                        boss.senses.count);
            }
            boss.damageBoss(taken);
            if (boss.beaten) boss.lastStand = source.getEntity().position();
            boss.revenge.hit(amount);
            // contra un grupo no se aturde, y solo una vez cada pocos segundos
            if (boss.senses.count < 2 && amount >= 4 && boss.age - boss.lastFlinch >= Tuning.FLINCH_COOLDOWN) {
                boss.flinch = true;
                boss.lastFlinch = boss.age;
            }
            return false;
        });

        // al desconectarse, el jefe se olvida de el
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            UnknownBoss boss = current;
            if (boss != null) boss.senses.forget(handler.getPlayer().getUUID());
        });

        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (current != null) current.tick();
            // red de seguridad: nadie se queda de espectador por una cinematica cortada
            if (++sweep % 20 == 0 && (current == null || current.rush == null && current.qte == null && current.chaos == null
                    && (current.finisher == null || !current.finisher.filming()))) {
                UnknownRush.restoreLeftovers(server);
            }
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> remove());
    }

    private static int force(Mode attack) {
        if (current == null) return 0;
        current.focus = current.senses.observe(AGGRO);
        ServerPlayer target = current.target();
        if (target == null || (current.mode != Mode.IDLE && current.mode != Mode.CHASE)) return 0;
        current.groundY = current.pos.y;
        current.start(attack, target);
        if (attack == Mode.REVENGE) current.revenge.spend();
        return 1;
    }

    private static void remove() {
        if (current == null) return;
        UnknownBoss boss = current;
        current = null;
        boss.endRush();
        boss.endChaos();
        boss.endFinisher();
        boss.endQte();
        boss.endDesperation();
        boss.clearEffects();
        boss.fx.clear();
        boss.parts.forEach(boss::kill);
        boss.kill(boss.body);
        boss.run("bossbar remove threadbreaker:unknown");
    }

    // ---------- comandos vanilla ----------
    void run(String command) {
        server.getCommands().performPrefixedCommand(
                server.createCommandSourceStack().withLevel(level).withSuppressedOutput(), command);
    }

    void kill(UUID id) {
        run("kill " + id);
    }

    static String fmt(String pattern, Object... args) {
        return String.format(Locale.ROOT, pattern, args);
    }

    static String uuidNbt(UUID id) {
        long a = id.getMostSignificantBits(), b = id.getLeastSignificantBits();
        return "UUID:[I;" + (int) (a >> 32) + "," + (int) a + "," + (int) (b >> 32) + "," + (int) b + "]";
    }

    static String item(String model) {
        return "item:{id:\"minecraft:stick\",count:1,components:{\"minecraft:item_model\":\"threadbreaker:"
                + model + "\"}}";
    }

    static String transform(double x, double y, double z, double sx, double sy, double sz) {
        return fmt("transformation:{translation:[%.3ff,%.3ff,%.3ff],left_rotation:[0f,0f,0f,1f],"
                + "right_rotation:[0f,0f,0f,1f],scale:[%.3ff,%.3ff,%.3ff]}", x, y, z, sx, sy, sz);
    }

    UUID display(String model, Vec3 at, String transformation) {
        UUID id = UUID.randomUUID();
        run(fmt("summon minecraft:item_display %.3f %.3f %.3f {", at.x, at.y, at.z) + uuidNbt(id)
                + ",Tags:[\"tb_unknown\"],teleport_duration:2,interpolation_duration:1,"
                + item(model) + "," + transformation + "}");
        return id;
    }

    void reshape(UUID id, String transformation) {
        run("data merge entity " + id + " {start_interpolation:0," + transformation + "}");
    }

    void teleport(UUID id, Vec3 at, float rotation) {
        run(fmt("tp %s %.3f %.3f %.3f %.2f 0", id, at.x, at.y, at.z, rotation));
    }

    ServerPlayer player(UUID id) {
        return server.getPlayerList().getPlayer(id);
    }

    boolean canFight(ServerPlayer p) {
        return p.level() == level && p.isAlive() && !p.isCreative() && !p.isSpectator();
    }

    double[] path(String name, int frame) {
        return data.paths.get(name)[frame];
    }

    int length(String clip) {
        return data.clips.get(clip).length;
    }

    // ---------- jefe ----------
    private void spawn() {
        run(fmt("summon minecraft:iron_golem %.3f %.3f %.3f {", pos.x, pos.y, pos.z) + uuidNbt(body)
                + ",Tags:[\"tb_unknown\"],NoAI:1b,NoGravity:1b,Silent:1b,PersistenceRequired:1b,"
                + "CustomName:\"Unknown\",attributes:[{id:\"minecraft:max_health\",base:1000}],"
                + "Health:1000f,active_effects:[{id:\"minecraft:invisibility\",duration:-1,"
                + "show_particles:0b}]}");
        for (String part : data.parts) {
            String model = part.equals("sword") ? "unknown_sword" : "unknown_" + part;
            parts.add(display(model, pos, transform(0, 1, 0, 1, 1, 1)));
        }
        run("bossbar add threadbreaker:unknown \"Unknown\"");
        run("bossbar set threadbreaker:unknown max 1000");
    }

    private ServerPlayer target() {
        return focus != null && focus.isAlive() && canFight(focus) ? focus : null;
    }

    ServerLevel level() {
        return level;
    }

    void face(Vec3 point) {
        yaw = (float) Math.toDegrees(Math.atan2(-(point.x - pos.x), point.z - pos.z));
    }

    Vec3 forward() {
        double a = Math.toRadians(yaw);
        return new Vec3(-Math.sin(a), 0, Math.cos(a));
    }

    private void start(Mode next, ServerPlayer target) {
        mode = next;
        t = 0;
        waveStart = -1;
        face(target.position());
        if (next == Mode.REVENGE) {
            drill(false);
            burstAttack = new UnknownRevenge(this);
        }
        if (next == Mode.THROW) {
            if (throwTo == null) throwTo = target.position();
            face(throwTo);
        }
        if (next == Mode.EVADE) {
            Vec3 f = forward();
            double side = (hurtSide++ % 2 == 0 ? 1 : -1) * 0.38;
            step = new Vec3(-f.z * side - f.x * 0.12, 0, f.x * side - f.z * 0.12);
        }
        if (next == Mode.RUSH) rush = new UnknownRush(this, target);
        if (next == Mode.CHAOS) chaos = new UnknownChaos(this, target);
        if (next == Mode.JUMP) {
            from = pos;
            to = target.position().subtract(forward().scale(2.75));
            // si ahi hay un bloque o esta mucho mas abajo que el jugador, cae donde esta el
            if (!fits(to) || fits(to.add(0, -2.5, 0))) to = target.position();
        }
    }

    void pose(String clip, int frame) {
        double[][] f = data.clips.get(clip)[frame];
        for (int i = 0; i < parts.size(); i++) posePart(parts.get(i), f[i]);
    }

    /** Coloca una pieza: v = desplazamiento (x, y, z) y cuaternion. */
    void posePart(UUID id, double[] v) {
        reshape(id, fmt("transformation:{translation:[%.4ff,%.4ff,%.4ff],"
                + "left_rotation:[%.4ff,%.4ff,%.4ff,%.4ff],right_rotation:[0f,1f,0f,0f],scale:[1f,1f,1f]}",
                v[0], v[1], v[2], v[3], v[4], v[5], v[6]));
    }

    int partCount() {
        return parts.size();
    }

    UUID partId(int index) {
        return parts.get(index);
    }

    private void tick() {
        if (!(level.getEntity(body) instanceof LivingEntity golem) || !golem.isAlive()) {
            remove();
            return;
        }
        age++;
        if (hp <= 0) {
            die();
            return;
        }
        if (lastStand != null) surrender();
        trackPlayers();
        ServerPlayer seen = senses.observe(AGGRO);
        // no cambia de victima a mitad de un ataque
        boolean busy = mode != Mode.IDLE && mode != Mode.CHASE && mode != Mode.RECOVER && mode != Mode.HURT;
        if (!busy || focus == null || !canFight(focus)) focus = seen;
        senses.tidy();
        ServerPlayer target = target();
        fx.tick();
        Adaptation.Kind lost = adaptation.tick();
        if (lost != null) run("title @a actionbar \"Unknown olvida parte de " + lost.label + "\"");
        react(target);
        // si le cargas con una lanza mientras no esta atacando, responde con el duelo
        if (huntWait > 0) huntWait--;
        if (spearWait > 0) spearWait--;
        else if (mode == Mode.IDLE || mode == Mode.CHASE) tryQte();
        switch (mode) {
            case IDLE -> {
                settle();
                pose("idle", age % data.clips.get("idle").length);
                cooldown = Math.max(0, cooldown - 1 - adaptation.total() / 4     // cuanto mas sabe
                        - Math.max(0, senses.count - 1));                     // y cuantos mas hay, menos pausa
                if (target != null && cooldown == 0) {
                    mode = Mode.CHASE;
                    t = 0;
                }
            }
            case CHASE -> chase(target);
            case COMBO -> combo();
            case BASIC -> basic();
            case HURT -> {
                pose(hurtSide % 2 == 0 ? "hurt_a" : "hurt_b", Math.min(t, length("hurt_a") - 1));
                if (t++ >= HITSTUN - 1) {
                    mode = Mode.CHASE;
                    t = 0;
                }
            }
            case REVENGE -> revengeBurst();
            case SHOCK -> shockwave();
            case QUAD -> quad();
            case EVADE -> evade(target);
            case BLOCK -> block();
            case THROW -> throwSword();
            case DESPERATION -> {
                if (!desperation.tick()) {
                    endDesperation();
                    pos = new Vec3(pos.x, home.y, pos.z);
                    mode = Mode.RECOVER;
                    t = -40;              // se queda sin aliento: ventana para pegarle
                }
            }
            case JUMP -> jump();
            case CIRCLE -> circle();
            case END -> end();
            case DRILL -> drillCharge(target);
            case QTE -> {
                if (!qte.tick()) {
                    endQte();
                    mode = Mode.RECOVER;
                    t = 0;
                }
            }
            case RUSH -> {
                if (!rush.tick()) {
                    UUID survivor = rush.survivor();
                    endRush();
                    pos = new Vec3(pos.x, groundY, pos.z);
                    mode = Mode.IDLE;
                    cooldown = PAUSE * 2;
                    ServerPlayer p = survivor == null ? null : player(survivor);
                    if (p != null && p.isAlive()) start(Mode.CHAOS, p);
                }
            }
            case FINISH -> {
                if (!finisher.tick()) {
                    vanish();
                    return;
                }
            }
            case CHAOS -> {
                if (!chaos.tick()) {
                    endChaos();
                    pos = new Vec3(pos.x, groundY, pos.z);
                    mode = Mode.RECOVER;
                    t = -20;
                }
            }
            case RECOVER -> {
                pose("recover", Math.max(0, Math.min(t, 30)));
                if (t++ >= 30) {
                    mode = Mode.IDLE;
                    cooldown = PAUSE;
                }
            }
        }
        holdStunned();
        teleport(body, pos, yaw);
        for (UUID part : parts) teleport(part, pos, yaw);
        updateBar();
        run("bossbar set threadbreaker:unknown players @a");
    }

    /** Llega al 1 %: corta lo que estuviera haciendo y sale despedido. */
    private void surrender() {
        Vec3 pusher = lastStand;
        lastStand = null;
        endRush();
        endChaos();
        endQte();
        endDesperation();
        clearEffects();
        drill(false);
        counter = false;
        arrow = null;
        for (int i = 0; i < 80 && fits(pos.add(0, -0.25, 0)); i++) pos = pos.add(0, -0.25, 0);
        mode = Mode.FINISH;
        finisher = new UnknownFinisher(this, pusher);
    }

    private void endFinisher() {
        if (finisher == null) return;
        finisher.finish();
        finisher = null;
    }

    /** Fin del finisher: desaparece sin explosion y suelta su botin. */
    private void vanish() {
        if (Math.random() < Tuning.WEAPON_DROP_CHANCE) {
            run(fmt("summon minecraft:item %.3f %.3f %.3f {Item:{id:\"threadbreaker:threadbreaker\",count:1}}",
                    pos.x, pos.y + 1, pos.z));
        }
        remove();
    }

    private void endChaos() {
        if (chaos == null) return;
        chaos.finish();
        chaos = null;
    }

    private void endRush() {
        if (rush == null) return;
        rush.finish();
        rush = null;
    }

    private void chase(ServerPlayer target) {
        if (target == null) {
            mode = Mode.IDLE;
            return;
        }
        face(target.position());
        double distance = target.position().subtract(pos).horizontalDistance();
        Mode attack = ROTATION[nextAttack % ROTATION.length];
        if (distance > 5 && senses.healing(target) && senses.tactics.roll(Tactics.Reaction.HEAL)) {
            start(Mode.DRILL, target);
            return;
        }
        if (t++ % 20 == 19) {             // de vez en cuando replantea el ataque
            switch (senses.tactics.plan(target.getUUID(), distance, senses.around(4))) {
                case GAP_CLOSE -> {
                    start(Mode.DRILL, target);
                    return;
                }
                case BACKSTEP -> {
                    start(Mode.EVADE, target);
                    return;
                }
                case KEEP -> { }
            }
        }
        double range = switch (attack) {
            case BASIC, QUAD -> 4;
            case COMBO -> 5.5;
            case DRILL -> 14;
            default -> 8;
        };
        if (distance < 32 && target.onGround() && target.getY() - pos.y > 2.5) {
            start(Mode.JUMP, target);       // subido a algo: salta a por el
            return;
        }
        // disparando, huyendo o muy lejos: le cae encima
        UUID prey = target.getUUID();
        if (huntWait == 0 && target.onGround() && distance > 10 && (distance > 24
                || senses.tactics.knows(prey, Tactics.Habit.RANGED)
                || senses.tactics.knows(prey, Tactics.Habit.RETREAT))) {
            huntWait = Tuning.HUNT_COOLDOWN;
            start(Mode.JUMP, target);
            return;
        }
        if (distance < range) {
            if (attack == Mode.RUSH) groundY = pos.y;
            start(attack, target);
            nextAttack++;
            senses.tactics.attacked(target.getUUID());   // el siguiente va a por otro
        } else {
            blocked = walk(forward().scale(distance > Tuning.HUNT_FROM && !target.isUsingItem()
                    ? Tuning.HUNT_SPEED : SPEED)) ? 0 : blocked + 1;
            settle();
            if (blocked >= 12) {            // una pared alta: la salta
                blocked = 0;
                start(Mode.JUMP, target);
                return;
            }
            pose("run", age % data.clips.get("run").length);
        }
    }

    // ---------- reacciones: desperation, revenge y golpes recibidos ----------
    private void react(ServerPlayer target) {
        revenge.tick();
        boolean hit = flinch;
        flinch = false;
        // no corta un ataque: espera a que termine
        boolean open = mode == Mode.IDLE || mode == Mode.CHASE || mode == Mode.RECOVER || mode == Mode.HURT;
        if (!desperate && hp <= HEALTH * UnknownDesperation.TRIGGER
                && (open || mode == Mode.EVADE || mode == Mode.BLOCK)) {
            startDesperation();
            return;
        }
        // dos o mas pegandole a la vez: cruza los brazos y los paraliza
        if (shockWait > 0) shockWait--;
        else if ((open || mode == Mode.EVADE || mode == Mode.BLOCK) && ganged()) {
            startShock();
            return;
        }
        // el revenge tambien corta una guardia o una esquiva: tiene prioridad sobre la contra
        if (revenge.full() && target != null && (open || mode == Mode.EVADE || mode == Mode.BLOCK)) {
            counter = false;
            arrow = null;
            revenge.spend();
            groundY = pos.y;
            start(Mode.REVENGE, target);
            return;
        }
        // en mitad de un ataque aguanta los golpes sin inmutarse
        if (!open) return;
        if (hit) {
            if (target != null) face(target.position());
            mode = Mode.HURT;
            t = 0;
            hurtSide++;
        }
        if (target == null || mode == Mode.RECOVER) return;
        Projectile incoming = senses.arrow();
        if (incoming != null) {
            face(incoming.position());
            arrow = incoming.getUUID();
            mode = Mode.BLOCK;
            t = 0;
            return;
        }
        Vec3 landing = senses.pearl();
        if (landing != null) {
            throwTo = landing;
            start(Mode.THROW, target);
        }
    }

    /**
     * Proyectil a punto de hacer dano. Libre: lo para o lo esquiva siempre. Atacando: rebota la mitad.
     * Solo entra seguro cuando esta sin aliento (RECOVER).
     */
    private boolean stopShot(ServerPlayer shooter, Projectile shot) {
        if (mode == Mode.RECOVER) return false;
        boolean free = mode == Mode.IDLE || mode == Mode.CHASE || mode == Mode.HURT;
        boolean guarding = mode == Mode.BLOCK || mode == Mode.EVADE;
        boolean far = shooter.position().subtract(pos).horizontalDistance() > Tuning.ARROW_FAR;
        senses.tactics.damagedBy(shooter.getUUID(), 4);       // quien dispara pasa a ser presa
        if (!free && !guarding && !far && Math.random() >= 0.5 + 0.12 * adaptation.level(Adaptation.Kind.ARROW)) return false;
        adapt(Adaptation.Kind.ARROW, 5);
        senses.tactics.observe(shooter.getUUID(), Tactics.Habit.RANGED);
        run(fmt("particle minecraft:crit %.2f %.2f %.2f 0.2 0.2 0.2 0.3 20", shot.getX(), shot.getY(), shot.getZ()));
        sound("item.shield.block", pos, 1.6f);
        if (free) {
            face(shooter.position());
            if (Math.random() < 0.35) start(Mode.EVADE, shooter);
            else {
                arrow = null;
                counter = false;
                mode = Mode.BLOCK;
                t = 0;
            }
        }
        return true;
    }

    // ---------- moverse sin atravesar bloques ----------
    private static final double HALF = 0.6, TALL = 2.6;

    boolean fits(Vec3 at) {
        return level.noCollision(new AABB(at.x - HALF, at.y + 0.01, at.z - HALF, at.x + HALF, at.y + TALL, at.z + HALF));
    }

    /** Avanza chocando con los bloques: sube escalones de 1 y resbala por las paredes. */
    private boolean walk(Vec3 step) {
        Vec3 to = pos.add(step.x, 0, step.z);
        if (!fits(pos) || fits(to)) {          // si ya esta metido en un bloque, que pueda salir
            pos = to;
            return true;
        }
        if (fits(pos.add(0, 1, 0)) && fits(to.add(0, 1, 0))) {
            pos = to.add(0, 1, 0);
            return true;
        }
        if (Math.abs(step.x) > 0.02 && fits(pos.add(step.x, 0, 0))) pos = pos.add(step.x, 0, 0);
        else if (Math.abs(step.z) > 0.02 && fits(pos.add(0, 0, step.z))) pos = pos.add(0, 0, step.z);
        return false;
    }

    /** Cae si no tiene nada debajo. */
    private void settle() {
        if (!fits(pos)) return;
        for (double drop : new double[] {0.25, 0.25, 0.05, 0.05, 0.05, 0.05}) {
            if (fits(pos.add(0, -drop, 0))) pos = pos.add(0, -drop, 0);
        }
    }

    private UUID attackerId(Object attacker) {
        return attacker instanceof ServerPlayer p ? p.getUUID() : body;
    }

    // ---------- adaptacion ----------
    private static final TagKey<Item> SWORDS = TagKey.create(Registries.ITEM,
            Identifier.fromNamespaceAndPath("minecraft", "swords"));
    private static final TagKey<Item> AXES = TagKey.create(Registries.ITEM,
            Identifier.fromNamespaceAndPath("minecraft", "axes"));

    private static Adaptation.Kind kind(ServerPlayer attacker, Object direct) {
        if (direct instanceof Projectile) return Adaptation.Kind.ARROW;
        ItemStack held = attacker.getMainHandItem();
        if (held.is(ThreadBreaker.WEAPON)) return Adaptation.Kind.THREADBREAKER;
        if (held.is(SPEARS)) return Adaptation.Kind.SPEAR;
        if (held.is(SWORDS)) return Adaptation.Kind.SWORD;
        if (held.is(AXES)) return Adaptation.Kind.AXE;
        return Adaptation.Kind.OTHER;
    }

    void adapt(Adaptation.Kind kind, float amount) {
        if (!adaptation.absorb(kind, amount)) return;
        run("title @a actionbar \"Unknown se adapta a " + kind.label + " (" + adaptation.level(kind) + "/"
                + Adaptation.MAX + ")\"");
        sound("block.bell.use", pos, 0.5f);
        sound("block.beacon.power_select", pos, 0.7f);
        // anillo dorado que gira sobre su cabeza
        fx.play("fx_ring_gold", pos.add(0, 3.4, 0), 30, yaw, age -> {
            double s = 2.4 * Fx.out(age, 8) * Fx.fade(age, 30, 8);
            return new double[] {s, 1, s, 0, age * 0.2, 0, 0};
        });
    }

    /** Antes de recibir un golpe: true si lo evita. */
    private boolean reactToHit(ServerPlayer attacker, boolean melee, float amount) {
        UUID id = attacker.getUUID();
        boolean back = senses.behind(attacker.position());
        senses.tactics.observe(id, !melee ? Tactics.Habit.RANGED : back ? Tactics.Habit.BACK : Tactics.Habit.MELEE);
        boolean free = mode == Mode.IDLE || mode == Mode.CHASE || mode == Mode.HURT;
        if (melee && free && senses.tactics.dodge(id, age, back, 0.08f * adaptation.level(kind(attacker, attacker)))) {
            punish = ++dodges % 2 == 0;      // cada dos esquivas, contraataca
            start(Mode.EVADE, attacker);
            return true;
        }
        if (melee && !back) {
            frontHits = age - lastFront < 40 ? frontHits + 1 : 1;
            lastFront = age;
            if (free && frontHits >= Tuning.PATTERN && senses.tactics.roll(Tactics.Reaction.COUNTER)) {
                frontHits = 0;
                counter = true;
                face(attacker.position());
                arrow = null;
                mode = Mode.BLOCK;
                t = 0;
                sound("item.shield.block", pos, 0.8f);
                return true;
            }
        }
        senses.tactics.damagedBy(id, amount);
        return false;
    }

    // ---------- esquiva, parada y lanzamiento ----------
    private void evade(ServerPlayer target) {
        pose("evade", Math.min(t, length("evade") - 1));
        if (t < 8) walk(step);
        if (t == 0) {
            sound("entity.breeze.jump", pos, 1.3f);
            shockRing(pos, "fx_ring", 3);
        }
        if (t == 8 && target != null) face(target.position());
        if (t++ >= length("evade") - 1) {
            boolean strikeBack = punish && target != null
                    && target.position().subtract(pos).horizontalDistance() < 6;
            punish = false;
            if (strikeBack) start(Mode.QUAD, target);
            else {
                mode = Mode.CHASE;
                t = 0;
            }
        }
    }

    private void block() {
        pose("block", Math.min(t, length("block") - 1));
        if (arrow != null && level.getEntity(arrow) instanceof Projectile a) {
            // solo la destruye si de verdad llega al arma
            Vec3 v = a.getDeltaMovement();
            if (t >= 2 && a.position().distanceTo(pos.add(0, 1.4, 0)) <= v.length() + 1.2) {
                run(fmt("particle minecraft:crit %.2f %.2f %.2f 0.2 0.2 0.2 0.3 20", a.getX(), a.getY(), a.getZ()));
                sound("item.shield.block", pos, 1.6f);
                Vec3 spot = a.position();
                fx.play("fx_flare", spot, 7, yaw, age -> {
                    double s = 2.6 * Fx.out(age, 2) * Fx.fade(age, 7, 5);
                    return new double[] {s, s, s, -s / 2, age * 0.4, 0, 0};
                });
                a.discard();
                arrow = null;
            }
        }
        if (t++ >= length("block") - 1) {
            arrow = null;
            ServerPlayer target = target();
            boolean strikeBack = counter && target != null
                    && target.position().subtract(pos).horizontalDistance() < 4;
            counter = false;
            if (strikeBack) start(Mode.QUAD, target);
            else {
                mode = Mode.CHASE;
                t = 0;
            }
        }
    }

    private void throwSword() {
        int last = length("throw") - 1;
        pose("throw", Math.min(t, last));
        if (t == 0) {
            thrown = null;
            hitThisSwing.clear();
        }
        int release = Tuning.THROW_WINDUP;
        double total = Math.max(1, throwTo.subtract(pos).horizontalDistance() / Tuning.THROW_SPEED);
        if (t >= release && t <= release + total) {
            if (t == release) sound("item.trident.throw", pos, 0.8f);
            double u = Math.min(1, (t - release) / total);
            Vec3 start = pos.add(0, 1.8, 0);
            Vec3 now = start.add(throwTo.add(0, 1.0, 0).subtract(start).scale(u));
            Vec3 before = thrown == null ? start : thrown;
            thrown = now;
            flySword(now, t * 1.3);
            if (showHitbox) draw(before, now);
            for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                if (canFight(p) && touches(p, before, now, 0.8)) strike(p, Tuning.THROW_DAMAGE, false);
            }
        }
        // dura el vuelo y 6 ticks clavada; despues vuelve a la mano
        if (t++ >= Math.max(last, release + (int) total + 6)) {
            throwTo = null;
            thrown = null;
            mode = Mode.IDLE;
            cooldown = PAUSE;
        }
    }

    /** Pone la espada en un punto del mundo, girando. */
    private void flySword(Vec3 at, double spin) {
        Vec3 d = at.subtract(pos);
        double a = Math.toRadians(yaw);
        double x = d.x * Math.cos(a) + d.z * Math.sin(a);
        double z = -d.x * Math.sin(a) + d.z * Math.cos(a);
        reshape(sword(), fmt("transformation:{translation:[%.4ff,%.4ff,%.4ff],left_rotation:[%.4ff,0f,0f,%.4ff],"
                + "right_rotation:[0f,1f,0f,0f],scale:[1f,1f,1f]}", x, d.y, z, Math.sin(spin / 2), Math.cos(spin / 2)));
    }

    // ---------- combo de 4: diagonal arriba, diagonal abajo, giro y voltereta ----------
    private void quad() {
        ServerPlayer target = target();
        // apunta antes de cada golpe; durante el golpe ya no gira
        if (target != null && (t < 8 || (t > 13 && t < 17) || (t > 22 && t < 27) || (t > 36 && t < 41))) {
            face(target.position());
        }
        int frame = Math.min(t, length("quad") - 1);
        pose("quad", frame);
        if (t == 0) {
            drill(false);
            hitThisSwing.clear();
        }
        if (target != null && ((t >= 6 && t < 11) || (t >= 15 && t < 20) || (t >= 26 && t < 32) || (t >= 41 && t < 50))) {
            double gap = target.position().subtract(pos).horizontalDistance() - 1.9;
            if (gap > 0) walk(forward().scale(Math.min(0.22, gap)));
        }
        if (t == Tuning.QUAD_WINDOWS[0][0]) slashArc("fx_slash", 1.7, 5.0, -0.5, 1.0, -0.9, 1.6);
        if (t == Tuning.QUAD_WINDOWS[1][0]) slashArc("fx_slash", 1.7, 5.0, -0.5, -1.0, 0.9, -1.6);
        if (t == Tuning.QUAD_WINDOWS[2][0]) slashArc("fx_slash", 1.8, 6.8, 0.0, 0.08, -1.6, 4.2);
        if (t == Tuning.QUAD_WINDOWS[3][0]) slashArc("fx_slash", 2.0, 6.0, 0.0, Math.PI / 2, -1.2, 0);
        if (t == 51) slam(weaponPoint("quad", frame, SWORD_TIP));
        for (int i = 0; i < Tuning.QUAD_WINDOWS.length; i++) {
            int[] w = Tuning.QUAD_WINDOWS[i];
            if (t == w[0]) {
                hitThisSwing.clear();
                sound(i == 3 ? "item.mace.smash_ground" : "entity.player.attack.sweep", pos, 0.8f + i * 0.15f);
            }
            if (t >= w[0] && t <= w[1] && mode == Mode.QUAD) {
                sweepWeapon("quad", frame, i == 3 ? DRILL_RADIUS : SWORD_RADIUS, Tuning.QUAD_DAMAGE[i], i == 3);
            }
            if (t >= w[0] - 1 && t <= w[1] + 1) trail(frame, i == 3);
        }
        if (mode != Mode.QUAD) return;    // cortado por un escudo
        if (t++ >= length("quad") - 1) {
            mode = Mode.IDLE;
            cooldown = Tuning.QUAD_RECOVERY;
        }
    }

    private void startDesperation() {
        desperate = true;
        endRush();
        endQte();
        clearEffects();
        revenge.reset();
        mode = Mode.DESPERATION;
        desperation = new UnknownDesperation(this, home);
    }

    private void endDesperation() {
        if (desperation == null) return;
        desperation.finish();
        desperation = null;
        revenge.reset();
        cooldown = PAUSE * 2;
    }

    private void revengeBurst() {
        if (!burstAttack.tick()) {
            burstAttack = null;
            mode = Mode.IDLE;
            cooldown = PAUSE;
        }
    }

    void flash(Vec3 at, String color) {
        run(fmt("particle minecraft:flash{color:%s} %.2f %.2f %.2f 0 0 0 0 1 force", color, at.x, at.y, at.z));
    }

    /** Arco de luz de un tajo, inclinado segun el golpe. */
    private void slashArc(String model, double height, double size, double tiltX, double tiltZ, double from, double turn) {
        Vec3 at = pos.add(0, height, 0).add(forward().scale(0.5));
        fx.play(model, at, 9, yaw, age -> {
            double s = size * (0.75 + 0.3 * Fx.out(age, 5)), w = Fx.fade(age, 9, 4);
            return new double[] {s * (0.6 + 0.4 * w), 1, s * (0.6 + 0.4 * w), 0, from + turn * Fx.out(age, 7), tiltX, tiltZ};
        });
    }

    /** Estela de la hoja: rellena el hueco entre el frame anterior y este. */
    private void trail(int frame, boolean finisher) {
        int last = Math.max(frame - 1, 0);
        String color = finisher ? "0.65f,0.3f,1.0f" : "0.35f,0.75f,1.0f";
        for (double along = 0.7; along <= SWORD_TIP; along += 0.4) {
            Vec3 a = weaponPoint("quad", last, along);
            Vec3 b = weaponPoint("quad", frame, along);
            for (int k = 1; k <= 4; k++) {
                Vec3 at = a.add(b.subtract(a).scale(k / 4.0));
                run(fmt("particle minecraft:dust{color:[%s],scale:1.1f} %.2f %.2f %.2f 0 0 0 0 1",
                        color, at.x, at.y, at.z));
            }
        }
    }

    // ---------- combo basico: corte ascendente, giro completo y salto ----------
    private void basic() {
        ServerPlayer target = target();
        // corrige la direccion entre golpes y se compromete antes de cada uno
        if (target != null && (t < 8 || (t > 16 && t < 22) || (t > 36 && t < 50))) face(target.position());
        pose("basic", Math.min(t, length("basic") - 1));
        if (t == 0) {
            drill(false);
            hitThisSwing.clear();
        }
        if (t == 5) sound("item.trident.return", pos, 0.6f);
        if (t == 20) sound("item.trident.riptide_1", pos, 1.3f);
        if (t == 44) {
            sound("entity.breeze.jump", pos, 0.6f);
            shockRing(pos, "fx_ring", 4);
        }
        // avanza con cada golpe, sin atravesar al jugador
        if (target != null && ((t >= 8 && t < 13) || (t >= 23 && t < 31) || (t >= 45 && t < 57))) {
            double gap = target.position().subtract(pos).horizontalDistance() - 2.0;
            if (gap > 0) walk(forward().scale(Math.min(t >= 45 ? 0.4 : 0.55, gap)));
        }
        if (t >= 8 && t <= 16 || t >= 23 && t <= 33 || t >= 54 && t <= 59) trail("basic", Math.min(t, length("basic") - 1));

        if (t == 10) slashArc("fx_slash", 1.7, 5.0, -0.5, 1.0, -0.9, 1.6);
        if (t == 25) slashArc("fx_slash", 1.8, 6.8, 0.0, 0.08, -1.6, 4.2);
        if (t == 28) slashArc("fx_slash", 1.5, 6.0, 0.0, -0.12, 0.6, 3.6);
        if (t == 55) slashArc("fx_slash", 2.2, 6.0, 0.0, Math.PI / 2, -1.2, 0);
        if (t == 22 || t == 50) hitThisSwing.clear();
        if (t >= 10 && t <= 15) sweepWeapon("basic", t, 1.0, BASIC_DAMAGE, false);
        if (t >= 28 && t <= 32) spinHit(3.4, BASIC_DAMAGE);
        if (t >= 56 && t <= 59) sweepWeapon("basic", t, DRILL_RADIUS, BASIC_FINISH, true);
        if (t == 58) slam(weaponPoint("basic", t, SWORD_TIP));

        if (mode != Mode.BASIC) return;   // cortado por un escudo
        if (t++ >= length("basic") - 1) {
            mode = Mode.IDLE;
            cooldown = PAUSE;
        }
    }

    /** El giro golpea en todas direcciones. */
    private void spinHit(double radius, float damage) {
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            Vec3 d = p.position().subtract(pos);
            if (canFight(p) && d.horizontalDistance() <= radius && Math.abs(d.y) < 2.5) strike(p, damage, false);
        }
    }

    private void shockRing(Vec3 at, String model, double size) {
        fx.play(model, at.add(0, 0.08, 0), 12, 0, age -> {
            double s = 0.2 + size * Fx.out(age, 10) * (age > 9 ? 1.05 : 1);
            return new double[] {s, 1, s, 0, age * 0.15, 0, 0};
        });
    }

    /** Impacto contra el suelo: onda, fogonazo y una fila de columnas hacia delante. */
    private void slam(Vec3 tip) {
        Vec3 at = new Vec3(tip.x, pos.y, tip.z);
        flash(at.add(0, 0.5, 0), "[0.8f,0.95f,1.0f,1.0f]");
        shockRing(at, "fx_ring", 9);
        shockRing(at.add(0, 0.3, 0), "fx_ring_gold", 6);
        fx.play("fx_flare", at.add(0, 0.6, 0), 9, 0, age -> {
            double s = 5 * Fx.out(age, 3) * Fx.fade(age, 9, 6);
            return new double[] {s, s, s, -s / 2, age * 0.3, 0, 0};
        });
        for (int k = 0; k < 4; k++) {
            int delay = k * 2;
            fx.play("fx_beam", at.add(forward().scale(k * 1.3)), 16, yaw + 45, age -> {
                double h = 0.05 + (5.5 - delay * 0.35) * Fx.out(age - delay, 3);
                double w = age < delay ? 0.02 : 1.4 * Fx.fade(age, 16, 8);
                return new double[] {w, h, w, h / 2, 0, 0, 0};
            });
        }
        run(fmt("particle minecraft:explosion %.2f %.2f %.2f 0.3 0.1 0.3 0 5", at.x, at.y + 0.3, at.z));
        sound("entity.generic.explode", at, 1.5f);
        sound("item.mace.smash_ground_heavy", at, 0.9f);
    }

    /** Estela de la hoja: el arco que ha barrido en los ultimos frames. */
    private void trail(String clip, int frame) {
        for (int f = Math.max(1, frame - 2); f <= frame; f++) {
            for (double along : new double[] {1.0, 1.5}) {
                Vec3 a = weaponPoint(clip, f - 1, along);
                Vec3 b = weaponPoint(clip, f, along);
                for (int i = 0; i < 5; i++) dust(a.add(b.subtract(a).scale(i / 5.0)));
            }
        }
    }

    // ---------- combo: dos tajos y taladro (Le_Boss.gif) ----------
    private void combo() {
        ServerPlayer target = target();
        // apunta mientras da los tajos; al lanzarse ya no gira, asi se puede esquivar
        if (target != null && t < 46) face(target.position());
        int frame = Math.min(t, length("combo") - 1);
        pose("combo", frame);
        UUID sword = parts.get(data.parts.indexOf("sword"));
        if (t >= 41 && t < 80) {
            int drill = t < 52 ? Math.min(3, (t - 41) / 3) : 3 + t % 4;
            run("data merge entity " + sword + " {" + item("unknown_drill_" + drill) + "}");
        }
        if (t == 80) run("data merge entity " + sword + " {" + item("unknown_sword") + "}");

        // tajos: la hoja golpea de cerca y lanza una onda cortante de lejos
        if (t == 0) hitThisSwing.clear();
        if (t == 11 || t == 23) {
            hitThisSwing.clear();
            waveStart = t;
            arc(t == 11 ? 1.2 : -0.2);
            run(fmt("playsound minecraft:entity.player.attack.sweep hostile @a %.2f %.2f %.2f 1.5 0.7",
                    pos.x, pos.y + 1, pos.z));
        }
        if ((t >= 8 && t <= 16) || (t >= 20 && t <= 28)) sweepWeapon("combo", frame, SWORD_RADIUS, SLASH_DAMAGE, false);
        if (waveStart >= 0 && t - waveStart < 6 && (mode == Mode.COMBO)) wave(t - waveStart);

        // embestida hasta dejar al jugador en la punta del taladro
        if (t >= 41 && t < 60 && tryQte()) return;
        if (t >= 52 && t < 60 && target != null) {
            double gap = target.position().subtract(pos).horizontalDistance() - 2.4;
            if (gap > 0) walk(forward().scale(Math.min(0.6, gap)));
        }
        if (t == 57 || t == 61 || t == 65 || t == 69) {
            hitThisSwing.clear();
            sweepWeapon("combo", frame, DRILL_RADIUS, DRILL_DAMAGE, false);
        }
        if (t == 74) {
            hitThisSwing.clear();
            sweepWeapon("combo", frame, DRILL_RADIUS, FINISH_DAMAGE, true);
        }

        if (mode != Mode.COMBO) return;   // cortado por un escudo
        if (t++ >= length("combo") - 1) {
            mode = Mode.IDLE;
            cooldown = PAUSE;
        }
    }

    // ---------- taladro a la carrera ----------
    private void drillCharge(ServerPlayer target) {
        if (target == null) {
            drill(false);
            mode = Mode.IDLE;
            cooldown = PAUSE;
            return;
        }
        face(target.position());
        if (t < 11) {                       // se forma el taladro
            pose("combo", 41 + t);
            run("data merge entity " + sword() + " {" + item("unknown_drill_" + Math.min(3, t / 3)) + "}");
        } else {
            if (tryQte()) return;
            pose("combo", 57 + t % 3);
            run("data merge entity " + sword() + " {" + item("unknown_drill_" + (3 + t % 4)) + "}");
            double gap = target.position().subtract(pos).horizontalDistance() - 2.4;
            if (gap <= 0.1 || t >= 45) {    // llega: enlaza con los golpes del combo
                mode = Mode.COMBO;
                t = 60;
                hitThisSwing.clear();
                return;
            }
            walk(forward().scale(Math.min(CHARGE_SPEED, gap)));
        }
        t++;
    }

    /** Jugador con lanza cargada que corre hacia el jefe: empieza el duelo. */
    private boolean tryQte() {
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (!canFight(p) || !p.isUsingItem() || !p.getUseItem().is(QTE_SPEARS)) continue;
            Vec3 toBoss = pos.subtract(p.position());
            double distance = toBoss.horizontalDistance();
            if (distance > 7 || distance < 0.5 || Math.abs(toBoss.y) > 2.5) continue;
            Vec3 v = speed.getOrDefault(p.getUUID(), Vec3.ZERO);
            double closing = (v.x * toBoss.x + v.z * toBoss.z) / distance;   // bloques por tick
            if (closing < 0.08) continue;
            mode = Mode.QTE;
            t = 0;
            p.stopUsingItem();
            qte = new UnknownQte(this, p);
            return true;
        }
        return false;
    }

    int age() {
        return age;
    }

    List<ServerPlayer> players() {
        return server.getPlayerList().getPlayers();
    }

    Vec3 velocity(ServerPlayer p) {
        return speed.getOrDefault(p.getUUID(), Vec3.ZERO);
    }

    boolean chargingSpear(ServerPlayer p) {
        return p.isUsingItem() && p.getUseItem().is(SPEARS);
    }

    private void trackPlayers() {
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            Vec3 now = p.position();
            Vec3 delta = now.subtract(lastPos.getOrDefault(p.getUUID(), now));
            speed.put(p.getUUID(), speed.getOrDefault(p.getUUID(), Vec3.ZERO).scale(0.5).add(delta.scale(0.5)));
            lastPos.put(p.getUUID(), now);
        }
    }

    private void endQte() {
        if (qte == null) return;
        qte.finish();
        qte = null;
        spearWait = SPEAR_WAIT;
        cooldown = PAUSE * 2;
    }

    private UUID sword() {
        return parts.get(data.parts.indexOf("sword"));
    }

    /** Coloca una sola entidad (la lanza) segun un clip de una pieza. */
    void posePart(UUID id, String clip, int frame) {
        double[] v = data.clips.get(clip)[frame][0];
        reshape(id, fmt("transformation:{translation:[%.4ff,%.4ff,%.4ff],"
                + "left_rotation:[%.4ff,%.4ff,%.4ff,%.4ff],right_rotation:[0f,1f,0f,0f],scale:[1f,1f,1f]}",
                v[0], v[1], v[2], v[3], v[4], v[5], v[6]));
    }

    void drillSpin(int tick) {
        run("data merge entity " + sword() + " {" + item("unknown_drill_" + (3 + tick % 4)) + "}");
    }

    void drill(boolean on) {
        run("data merge entity " + sword() + " {" + item(on ? "unknown_drill_4" : "unknown_sword") + "}");
    }

    UUID bodyId() {
        return body;
    }

    // ---------- vida y efectos ----------
    void damageBoss(float amount) {
        // no muere a golpes: se queda al 1 % esperando el finisher
        float floor = HEALTH * Tuning.FINISHER_HP;
        if (beaten) return;
        if (hp - amount <= floor) {
            hp = floor;
            beaten = true;
            lastStand = pos.add(forward());
        } else hp -= amount;
        run(fmt("particle minecraft:damage_indicator %.2f %.2f %.2f 0.3 0.4 0.3 0.1 6", pos.x, pos.y + 1.6, pos.z));
        sound("entity.iron_golem.hurt", pos, 0.8f);
    }

    private void updateBar() {
        float per = HEALTH / BARS;
        int left = Math.max(1, (int) Math.ceil(hp / per - 0.0001f));
        int value = Math.max(0, Math.min(1000, Math.round((hp - (left - 1) * per) / per * 1000)));
        String name = "Unknown   x" + left;
        if (!name.equals(barName)) {
            barName = name;
            String[] colors = {"red", "yellow", "green", "blue", "purple"};
            run("bossbar set threadbreaker:unknown name \"" + name + "\"");
            run("bossbar set threadbreaker:unknown color " + colors[(left - 1) % colors.length]);
        }
        run("bossbar set threadbreaker:unknown value " + value);
    }

    private void die() {
        run(fmt("particle minecraft:explosion_emitter %.2f %.2f %.2f", pos.x, pos.y + 1, pos.z));
        sound("entity.wither.death", pos, 0.8f);
        if (Math.random() < Tuning.WEAPON_DROP_CHANCE) {
            run(fmt("summon minecraft:item %.3f %.3f %.3f {Item:{id:\"threadbreaker:threadbreaker\",count:1}}",
                    pos.x, pos.y + 1, pos.z));
        }
        remove();
    }

    void sound(String id, Vec3 at, float pitch) {
        run(fmt("playsound minecraft:%s hostile @a %.2f %.2f %.2f 1.2 %.2f", id, at.x, at.y, at.z, pitch));
    }

    private void dust(Vec3 at) {
        run(fmt("particle minecraft:dust{color:[0.45f,0.9f,1.0f],scale:1.4f} %.2f %.2f %.2f 0 0 0 0 1",
                at.x, at.y, at.z));
    }

    /** Anillo de impacto, de cara a la direccion dir. */
    void ring(Vec3 center, Vec3 dir, double radius) {
        Vec3 side = new Vec3(-dir.z, 0, dir.x);
        for (int k = 0; k < 20; k++) {
            double a = k * Math.PI / 10;
            dust(center.add(side.scale(Math.cos(a) * radius)).add(0, Math.sin(a) * radius, 0));
        }
    }

    /** Estela de un tajo: medio arco delante del jefe. tilt = inclinacion en bloques. */
    private void arc(double tilt) {
        Vec3 f = forward();
        Vec3 side = new Vec3(-f.z, 0, f.x);
        for (int k = 0; k <= 16; k++) {
            double a = -1.4 + k * 0.175;
            dust(pos.add(f.scale(Math.cos(a) * 2.4)).add(side.scale(Math.sin(a) * 2.4))
                    .add(0, 1.4 + Math.sin(a) * tilt, 0));
        }
    }

    /** Punto del arma en el mundo; along = bloques desde el centro del modelo hacia la punta. */
    private Vec3 weaponPoint(String clip, int frame, double along) {
        double[] v = data.clips.get(clip)[frame][data.parts.indexOf("sword")];
        double x = v[3], y = v[4], z = v[5], w = v[6];
        double lx = v[0] + 2 * (x * y - z * w) * along;
        double ly = v[1] + (1 - 2 * (x * x + z * z)) * along;
        double lz = v[2] + 2 * (y * z + x * w) * along;
        double a = Math.toRadians(yaw);
        return pos.add(lx * Math.cos(a) - lz * Math.sin(a), ly, lx * Math.sin(a) + lz * Math.cos(a));
    }

    private static boolean touches(ServerPlayer p, Vec3 from, Vec3 to, double radius) {
        AABB box = p.getBoundingBox().inflate(radius);
        return box.contains(from) || box.contains(to) || box.clip(from, to).isPresent();
    }

    /** Hitbox del arma: la hoja actual y el recorrido de la punta desde el tick anterior. */
    private void sweepWeapon(String clip, int frame, double radius, float damage, boolean knock) {
        Vec3 grip = weaponPoint(clip, frame, GRIP);
        Vec3 tip = weaponPoint(clip, frame, SWORD_TIP);
        Vec3 before = weaponPoint(clip, Math.max(frame - 1, 0), SWORD_TIP);
        if (showHitbox) {
            draw(grip, tip);
            draw(before, tip);
        }
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (!canFight(p)) continue;
            if (touches(p, grip, tip, radius) || touches(p, before, tip, radius)) {
                strike(p, damage, knock);
            }
        }
    }

    /** Onda cortante de los tajos: avanza 1 bloque por tick hasta 6. */
    private void wave(int step) {
        Vec3 from = pos.add(forward().scale(step)).add(0, 1.1, 0);
        Vec3 to = from.add(forward());
        run(fmt("particle minecraft:sweep_attack %.2f %.2f %.2f 0 0 0 0 1", to.x, to.y, to.z));
        if (showHitbox) draw(from, to);
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (canFight(p) && touches(p, from, to, 0.6)) strike(p, SLASH_DAMAGE, false);
        }
    }

    private void strike(ServerPlayer p, float damage, boolean knock) {
        if ((mode != Mode.COMBO && mode != Mode.BASIC && mode != Mode.QUAD && mode != Mode.THROW) || !hitThisSwing.add(p.getUUID())) return;   // un golpe por swing
        Vec3 toBoss = pos.subtract(p.position());
        Vec3 look = p.getLookAngle();
        if (p.isBlocking() && look.x * toBoss.x + look.z * toBoss.z > 0) {
            if (adaptation.level(Adaptation.Kind.SHIELD) >= 2) {      // ya sabe romper la guardia
                run(fmt("damage %s %.1f minecraft:magic", p.getUUID(), damage * 0.5f));
                sound("item.shield.break", p.position(), 0.8f);
                return;
            }
            adapt(Adaptation.Kind.SHIELD, 1);
            if (mode == Mode.THROW) {     // la espada lanzada se para sin cortar nada mas
                sound("item.shield.block", p.position(), 1f);
                return;
            }
            run(fmt("playsound minecraft:item.shield.block player @a %.2f %.2f %.2f 1 1",
                    p.getX(), p.getY(), p.getZ()));
            run("data merge entity " + parts.get(data.parts.indexOf("sword")) + " {" + item("unknown_sword") + "}");
            mode = Mode.IDLE;
            cooldown = PAUSE * 2;
            return;
        }
        ((EntityAccessor) p).tb$setInvulnerableTime(0);
        hurt(p, damage);
        sendStun(p.getId(), knock ? 44 : 12, knock ? PlayerPose.LAUNCH_ID : PlayerPose.HIT_ID);
        run(fmt("particle minecraft:crit %.2f %.2f %.2f 0.3 0.3 0.3 0.2 14", p.getX(), p.getY() + 1.1, p.getZ()));
        if (knock) {
            Vec3 dir = forward();
            p.setDeltaMovement(dir.x * 2.0, 0.55, dir.z * 2.0);
            p.connection.send(new ClientboundSetEntityMotionPacket(p));
        }
    }

    private void draw(Vec3 from, Vec3 to) {
        for (int i = 0; i <= 8; i++) {
            Vec3 at = from.add(to.subtract(from).scale(i / 8.0));
            run(fmt("particle minecraft:end_rod %.2f %.2f %.2f 0 0 0 0 1", at.x, at.y, at.z));
        }
    }

    void hurt(ServerPlayer p, float damage) {
        run(fmt("damage %s %.1f minecraft:mob_attack by %s", p.getUUID(), damage, body));
    }

    // ---------- ataque del circulo ----------
    private void jump() {
        pose("jump", Math.min(t, 20));
        if (t > 4) {
            double u = (t - 4) / 16.0;
            pos = from.add(to.subtract(from).scale(u)).add(0, 4 * 2.2 * u * (1 - u), 0);
        }
        if (t++ >= 20) {
            pos = to;
            Vec3 tip = weaponPoint("jump", 20, SWORD_TIP);
            impact = new Vec3(tip.x, to.y, tip.z);
            if (showHitbox) draw(weaponPoint("jump", 20, GRIP), tip);
            slam();
            mode = Mode.CIRCLE;
            t = 0;
        }
    }

    private void slam() {
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (p.level() == level && p.isAlive() && p.getBoundingBox().distanceToSqr(impact) <= SLAM_RANGE * SLAM_RANGE) {
                hurt(p, SLAM_DAMAGE);
            }
        }
        circle = display("magic_circle", impact.add(0, 0.03, 0), transform(0, 0, 0, 0.1, 1, 0.1));
        effects.add(circle);
        run(fmt("playsound minecraft:item.mace.smash_ground_heavy hostile @a %.2f %.2f %.2f 1.5 0.8",
                impact.x, impact.y, impact.z));
    }

    private Vec3 around(double radius, double angle) {
        return impact.add(Math.cos(angle) * radius, 0, Math.sin(angle) * radius);
    }

    private void circle() {
        pose("slam", Math.min(t, 14));
        double u = Math.min(t / 20.0, 1);
        double grow = 1 - (1 - u) * (1 - u);
        if (t >= 1) {
            double scale = 4.12 * Math.max(grow, 0.03);
            reshape(circle, transform(0, 0, 0, scale, 1, scale));
            teleport(circle, impact.add(0, 0.03, 0), (age * 2) % 360);
        }
        double radius = CIRCLE_RADIUS * grow;
        if (showHitbox && t <= 20) {
            for (int k = 0; k < 24; k++) {
                Vec3 edge = around(radius, k * Math.PI / 12);
                draw(edge, edge);
            }
        }
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (p.level() != level || !p.isAlive() || p.isCreative() || p.isSpectator()) continue;
            Vec3 offset = p.position().subtract(impact);
            if (t <= 20 && !stunEnd.containsKey(p.getUUID()) && offset.horizontalDistance() - p.getBbWidth() / 2 <= radius
                    && Math.abs(offset.y) < 4) {
                stun(p);
            }
        }
        if (t == 8) spawnPillars();
        if (t > 9 && t <= 18) {
            double h = 7.0 * (t - 9) / 9.0;
            for (UUID id : pillars) reshape(id, transform(0, h / 2, 0, 0.7, h, 0.7));
            for (UUID id : crystals) reshape(id, transform(0, 0, 0, 0.7, 0.7, 0.7));
        }
        if (t % 4 == 0) {
            run(fmt("particle minecraft:end_rod %.2f %.2f %.2f %.2f 0.3 %.2f 0.02 14",
                    impact.x, impact.y + 0.4, impact.z, radius / 2, radius / 2));
        }
        boolean stunsOver = stunEnd.values().stream().allMatch(end -> age >= end);
        if (t++ >= 55 && stunsOver) {
            mode = Mode.END;
            t = 0;
        }
    }

    private void spawnPillars() {
        for (int k = 0; k < 8; k++) {
            UUID pillar = display(k % 2 == 0 ? "pillar_light" : "pillar_dark",
                    around(3.9, k * Math.PI / 4), transform(0, 0, 0, 0.7, 0.01, 0.7));
            UUID crystal = display("crystal_" + (k % 4),
                    around(4.25, Math.PI / 8 + k * Math.PI / 4).add(0, 0.9, 0), transform(0, 0, 0, 0.01, 0.01, 0.01));
            pillars.add(pillar);
            crystals.add(crystal);
            effects.add(pillar);
            effects.add(crystal);
        }
    }

    private void stun(ServerPlayer p) {
        stun(p, STUN);
    }

    private void stun(ServerPlayer p, int ticks) {
        stunned.put(p.getUUID(), p.position());
        stunEnd.put(p.getUUID(), age + ticks);
        p.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, ticks, 6));
        p.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, ticks, 4));
        sendStun(p.getId(), ticks, 0);
    }

    // ---------- onda de choque contra grupos ----------
    // clip "shock": brazos cruzados en X y apertura en este tick
    private static final int SHOCK_RELEASE = 28;

    private boolean ganged() {
        hitters.values().removeIf(when -> age - when > Tuning.SHOCK_WINDOW);
        return hitters.size() >= 2;
    }

    private void startShock() {
        hitters.clear();
        shockWait = Tuning.SHOCK_COOLDOWN;
        shockY = pos.y;
        counter = false;
        arrow = null;
        drill(false);
        mode = Mode.SHOCK;
        t = 0;
        sound("entity.warden.sonic_charge", pos, 1.2f);
    }

    private void shockwave() {
        pose("shock", Math.min(t, length("shock") - 1));
        // levita mientras carga y cae de golpe al soltarlo
        double lift = t < SHOCK_RELEASE ? 1.5 * Fx.out(t, 24) : 1.5 * Math.max(0, 1 - (t - SHOCK_RELEASE + 1) / 3.0);
        pos = new Vec3(pos.x, shockY + lift, pos.z);
        Vec3 chest = pos.add(0, 1.6, 0);
        if (t < SHOCK_RELEASE) charge(chest);
        if (t == SHOCK_RELEASE) release(chest);
        if (++t >= length("shock")) {
            pos = new Vec3(pos.x, shockY, pos.z);
            mode = Mode.IDLE;
            cooldown = 10;                // sin piedad: ataca mientras siguen quietos
        }
    }

    /** El aviso: todo se oscurece, laten corazones y la energia negra y roja se le echa encima. */
    private void charge(Vec3 chest) {
        double u = t / (double) SHOCK_RELEASE;
        if (t == 0) {
            for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                if (canFight(p) && p.position().subtract(pos).horizontalDistance() <= Tuning.SHOCK_RADIUS) {
                    run("effect give " + p.getUUID() + " minecraft:darkness 3 0 true");
                }
            }
            sound("entity.wither.ambient", chest, 0.5f);
        }
        if (t % Math.max(3, 9 - t / 4) == 0) sound("entity.warden.heartbeat", chest, 0.7f + (float) u);
        // circulo rojo que se cierra sobre el
        if (t % 7 == 0) {
            Vec3 floor = new Vec3(pos.x, shockY + 0.15, pos.z);
            fx.play("fx_ring_red", floor, 10, 0, age -> {
                double s = Math.max(0.05, Tuning.SHOCK_RADIUS * 2 * (1 - Fx.out(age, 9)));
                return new double[] {s, 1, s, 0, -age * 0.2, 0, 0};
            });
        }
        // jirones que caen hacia el pecho
        for (int i = 0; i < 6; i++) {
            double a = i * Math.PI / 3 + t * 0.35, r = 4.5 * (1 - (t % 9) / 9.0) + 0.4;
            Vec3 at = chest.add(Math.cos(a) * r, Math.sin(i * 2.1 + t * 0.2) * 1.4, Math.sin(a) * r);
            run(fmt("particle minecraft:dust{color:[0.6f,0.0f,0.05f],scale:2.2f} %.2f %.2f %.2f 0.08 0.08 0.08 0 3 force",
                    at.x, at.y, at.z));
            run(fmt("particle minecraft:squid_ink %.2f %.2f %.2f 0.05 0.05 0.05 0.01 2 force", at.x, at.y, at.z));
        }
        if (t > 10 && t % 3 == 0) {
            double turn = Math.random() * Math.PI * 2;
            double size = 1.2 + 2.6 * u;
            fx.play("black_bolt_" + (t / 3 % 2), chest, 3, (float) (turn * 57), age ->
                    new double[] {size, size, size, 0, turn, 0, 0});
        }
    }

    private void release(Vec3 chest) {
        flash(chest, "0xF0A00018");
        sound("entity.warden.sonic_boom", chest, 0.6f);
        sound("entity.warden.roar", chest, 0.6f);
        sound("entity.lightning_bolt.thunder", chest, 0.5f);
        Vec3 floor = new Vec3(pos.x, shockY, pos.z);
        double size = Tuning.SHOCK_RADIUS * 2;
        fx.play("fx_flare_red", chest, 14, yaw, age -> {
            double s = 14 * Fx.out(age, 3) * Fx.fade(age, 14, 9);
            return new double[] {s, s, s, -s / 2, age * 0.3, 0, 0};
        });
        fx.play("black_bolt_0", chest, 16, yaw, age -> {
            double s = 3 + 9 * Fx.out(age, 4) * Fx.fade(age, 16, 10);
            return new double[] {s, s, s, 0, (age / 2) * 1.9, 0, 0};
        });
        for (int k = 0; k < 3; k++) {
            int delay = k * 3;
            fx.play(k == 1 ? "fx_ring" : "fx_ring_red", floor.add(0, 0.2 + k * 0.5, 0), 16 + delay, 0, age -> {
                double s = 0.05 + size * Fx.out(age - delay, 12) * Fx.fade(age, 16 + delay, 4);
                return new double[] {s, 1, s, 0, age * 0.1, 0, 0};
            });
        }
        // columnas negras que revientan en el borde: hasta donde llega
        for (int i = 0; i < 12; i++) {
            double a = i * Math.PI / 6;
            Vec3 edge = floor.add(Math.cos(a) * (Tuning.SHOCK_RADIUS - 0.5), 0, Math.sin(a) * (Tuning.SHOCK_RADIUS - 0.5));
            fx.play("fx_beam_dark", edge, 22, 0, age -> {
                double h = 9 * Fx.out(age - 4, 6), w = 1.6 * Fx.fade(age, 22, 12);
                return new double[] {w, Math.max(0.05, h), w, h / 2, age * 0.3, 0, 0};
            });
        }
        // rayos negros que recorren el suelo
        for (int i = 0; i < 9; i++) {
            double a = i * Math.PI * 2 / 9 + 0.3, r = 3.5 + (i % 3) * 3;
            Vec3 at = floor.add(Math.cos(a) * r, 1.2, Math.sin(a) * r);
            fx.play("black_bolt_" + (i % 2), at, 14, (float) (a * 57), age -> {
                double s = 3.2 * Fx.out(age - 2, 3) * Fx.fade(age, 14, 8);
                return new double[] {s, s, s, 0, (age / 2) * 2.3, 0, 0};
            });
        }
        for (int i = 0; i < 16; i++) {
            double a = i * Math.PI / 8;
            for (double r = 1.5; r <= Tuning.SHOCK_RADIUS; r += 1.3) {
                Vec3 at = floor.add(Math.cos(a) * r + (Math.random() - 0.5), 0.3 + Math.random() * 1.6,
                        Math.sin(a) * r + (Math.random() - 0.5));
                run(fmt("particle minecraft:dust{color:[0.7f,0.0f,0.05f],scale:2.5f} %.2f %.2f %.2f 0.2 0.3 0.2 0 3 force",
                        at.x, at.y, at.z));
                if (((int) (r * 2) + i) % 2 == 0) {
                    run(fmt("particle minecraft:sculk_soul %.2f %.2f %.2f 0.1 0.1 0.1 0.04 1 force", at.x, at.y, at.z));
                }
            }
        }
        run(fmt("particle minecraft:explosion_emitter %.2f %.2f %.2f 0 0 0 0 1 force", pos.x, shockY + 1, pos.z));
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            Vec3 away = p.position().subtract(floor);
            if (canFight(p) && away.horizontalDistance() <= Tuning.SHOCK_RADIUS && Math.abs(away.y) < 6) {
                stun(p, Tuning.SHOCK_STUN);
                run("effect give " + p.getUUID() + " minecraft:darkness 5 0 true");
            }
        }
    }

    void sendCine(int entityId, float pitch, float lift, float hit) {
        for (ServerPlayer viewer : server.getPlayerList().getPlayers()) {
            ServerPlayNetworking.send(viewer, new CinePayload(entityId, pitch, lift, hit));
        }
    }

    static void qteKeys(ServerPlayer p, int mask) {
        if (current != null && current.qte != null && current.qte.targetId.equals(p.getUUID())) {
            current.qte.keysDown(mask);
        }
    }

    void sendStun(int entityId, int ticks, int pose) {
        for (ServerPlayer viewer : server.getPlayerList().getPlayers()) {
            ServerPlayNetworking.send(viewer, new StunPayload(entityId, ticks, pose));
        }
    }

    private void holdStunned() {
        stunned.forEach((id, at) -> {
            ServerPlayer p = server.getPlayerList().getPlayer(id);
            if (p == null || !p.isAlive() || p.isSpectator() || age >= stunEnd.get(id)) return;
            if (p.position().distanceToSqr(at) > 0.01) {
                run(fmt("tp %s %.3f %.3f %.3f", id, at.x, at.y, at.z));
            }
        });
    }

    // ---------- pilar central y explosion ----------
    private void end() {
        pose("slam", 14);
        if (t == 0) {
            burst = display("pillar_light", impact, transform(0, 0, 0, 1.4, 0.01, 1.4));
            effects.add(burst);
        }
        if (t >= 1 && t <= 5) {
            double h = 14.0 * t / 5;
            reshape(burst, transform(0, h / 2, 0, 1.6, h, 1.6));
        }
        if (t == 3) {
            run(fmt("particle minecraft:explosion %.2f %.2f %.2f 0.7 0.3 0.7 0 8",
                    impact.x, impact.y + 0.7, impact.z));
            run(fmt("particle minecraft:end_rod %.2f %.2f %.2f 0.2 0.4 0.2 0.25 70",
                    impact.x, impact.y + 0.7, impact.z));
            run(fmt("playsound minecraft:entity.generic.explode hostile @a %.2f %.2f %.2f 1.2 1.2",
                    impact.x, impact.y, impact.z));
        }
        if (t >= 12 && t <= 20) {
            double k = (20 - t) / 8.0 + 0.01;
            reshape(burst, transform(0, 7, 0, 1.6 * k, 14, 1.6 * k));
            reshape(circle, transform(0, 0, 0, 4.12 * k, 1, 4.12 * k));
            for (UUID id : pillars) reshape(id, transform(0, 3.5, 0, 0.7 * k, 7, 0.7 * k));
            for (UUID id : crystals) reshape(id, transform(0, 0, 0, 0.7 * k, 0.7 * k, 0.7 * k));
        }
        if (t++ >= 21) {
            clearEffects();
            mode = Mode.RECOVER;
            t = 0;
        }
    }

    private void clearEffects() {
        effects.forEach(this::kill);
        effects.clear();
        pillars.clear();
        crystals.clear();
        for (UUID id : stunned.keySet()) {
            ServerPlayer p = server.getPlayerList().getPlayer(id);
            if (p != null) sendStun(p.getId(), 0, 0);
        }
        stunned.clear();
        stunEnd.clear();
    }
}
