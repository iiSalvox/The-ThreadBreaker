package dev.threadbreaker;

import dev.threadbreaker.mixin.EntityAccessor;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.phys.Vec3;

/** Combo de ThreadBreaker. Todo el dano se calcula en el servidor. */
public final class Combo {
    // Ajustes (20 ticks = 1 s)
    private static final int HOLD_TICKS = 6;
    private static final int SECOND_SLASH = 8;
    private static final int DRILL_START = 16;
    private static final int DRILL_END = 36;
    private static final int TRANSFORM = 6;
    private static final float SLASH_DAMAGE = 6f;
    private static final float DRILL_HIT = 2f; // 4 impactos = 8
    private static final int COOLDOWN = 20;
    private static final int STUN = 20;
    private static final double KNOCKBACK = 2.0; // ajustar hasta unos 15 bloques

    private static final class State {
        boolean held;
        boolean spent;
        int ticks = -HOLD_TICKS;
        long readyAt;
        Vec3 dir = Vec3.ZERO;
        final Set<LivingEntity> drilled = new HashSet<>();
        LivingEntity tapTarget;
        float tapDamage;
        long tapTime;
        ItemStack drillStack; // arma con el modelo de taladro puesto

        boolean attacking() {
            return held && !spent && ticks >= 0;
        }
    }

    private static final Map<UUID, State> STATES = new HashMap<>();
    private static boolean dealing;

    private static State state(ServerPlayer player) {
        return STATES.computeIfAbsent(player.getUUID(), id -> new State());
    }

    static void setHeld(ServerPlayer player, boolean held) {
        State s = state(player);
        if (!held && s.attacking()) finish(player, s);
        s.held = held;
        if (!held) {
            s.spent = false;
            s.ticks = -HOLD_TICKS;
        }
    }

    static void register() {
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            STATES.keySet().removeIf(id -> server.getPlayerList().getPlayer(id) == null);
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                State s = STATES.get(player.getUUID());
                if (s != null) tick(player, s);
            }
        });

        // Si se desconecta a mitad, el arma no se queda como taladro
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            State s = STATES.get(handler.getPlayer().getUUID());
            if (s != null) restore(s);
        });

        // iframes durante el combo
        ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
            if (!(entity instanceof ServerPlayer player)) return true;
            State s = STATES.get(player.getUUID());
            return s == null || !s.attacking() || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY);
        });

        // Recordar el golpe del primer clic para no sumarlo al primer tajo
        ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
            if (dealing || blocked || !(source.getEntity() instanceof ServerPlayer player)) return;
            if (!player.getMainHandItem().is(ThreadBreaker.WEAPON)) return;
            State s = state(player);
            s.tapTarget = entity;
            s.tapDamage = base;
            s.tapTime = player.level().getGameTime();
        });
    }

    private static void tick(ServerPlayer player, State s) {
        if (!s.held || s.spent) return;
        long now = player.level().getGameTime();
        if (!player.isAlive() || !player.getMainHandItem().is(ThreadBreaker.WEAPON)) {
            if (s.attacking()) finish(player, s);
            s.spent = true;
            return;
        }
        if (s.ticks == -HOLD_TICKS && now < s.readyAt) return;
        int t = s.ticks++;
        if (t < 0) return;

        if (t == 0) {
            Vec3 look = player.getLookAngle();
            s.dir = new Vec3(look.x, 0, look.z).normalize();
            s.drilled.clear();
        }
        if (t < DRILL_END) animate(player, s, t);
        if (t == 0 || t == SECOND_SLASH) {
            slash(player, s, t == 0);
        } else if (t >= DRILL_START && t < DRILL_END) {
            drill(player, s, t - DRILL_START);
        } else if (t >= DRILL_END) {
            launch(player, s);
            finish(player, s);
        }
    }

    private static void swing(ServerPlayer player) {
        var animation = player.getMainHandItem().get(DataComponents.ATTACK_ANIMATION);
        if (animation != null) player.swing(InteractionHand.MAIN_HAND, animation, true);
    }

    private static void slash(ServerPlayer player, State s, boolean first) {
        swing(player);
        move(player, s.dir.scale(0.5));
        ServerLevel level = player.level();
        for (LivingEntity target : targets(player, s.dir)) {
            if (blocks(target, player)) {
                stun(player, s);
                return;
            }
            float damage = SLASH_DAMAGE;
            if (first && target == s.tapTarget && level.getGameTime() - s.tapTime <= HOLD_TICKS + 4) {
                damage = Math.max(0, damage - s.tapDamage);
            }
            hurt(player, target, damage);
        }
    }

    private static void drill(ServerPlayer player, State s, int t) {
        if (t < TRANSFORM) return; // brazo atras mientras se transforma
        move(player, s.dir.scale(0.8));
        Vec3 tip = player.position().add(s.dir.scale(1.2)).add(0, 1.1, 0);
        player.level().sendParticles(ParticleTypes.CRIT, tip.x, tip.y, tip.z, 12, 0.25, 0.25, 0.25, 0.3);
        if ((t - TRANSFORM) % 4 != 0) return; // 4 impactos
        swing(player);
        for (LivingEntity target : targets(player, s.dir)) {
            if (blocks(target, player)) {
                stun(player, s);
                return;
            }
            hurt(player, target, DRILL_HIT);
            s.drilled.add(target);
        }
    }

    private static void launch(ServerPlayer player, State s) {
        for (LivingEntity target : s.drilled) {
            if (!target.isAlive()) continue;
            move(target, new Vec3(s.dir.x * KNOCKBACK, 0.5, s.dir.z * KNOCKBACK));
            target.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 60), player);
            if (player.getRandom().nextFloat() < 0.15f) {
                target.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 100), player);
            }
        }
    }

    private static Iterable<LivingEntity> targets(ServerPlayer player, Vec3 dir) {
        return player.level().getEntitiesOfClass(LivingEntity.class,
                player.getBoundingBox().expandTowards(dir.scale(2.2)).inflate(0.6),
                e -> e != player && e.isAlive() && !e.isSpectator() && player.hasLineOfSight(e));
    }

    private static boolean blocks(LivingEntity target, ServerPlayer attacker) {
        if (target.getItemBlockingWith() == null) return false;
        Vec3 toAttacker = attacker.position().subtract(target.position());
        Vec3 look = target.getLookAngle();
        return look.x * toAttacker.x + look.z * toAttacker.z > 0;
    }

    private static void hurt(ServerPlayer player, LivingEntity target, float amount) {
        ServerLevel level = player.level();
        dealing = true;
        ((EntityAccessor) target).tb$setInvulnerableTime(0);
        target.hurtServer(level, level.damageSources().playerAttack(player), amount);
        dealing = false;
    }

    private static void move(LivingEntity entity, Vec3 velocity) {
        entity.setDeltaMovement(velocity);
        if (entity instanceof ServerPlayer player) {
            player.connection.send(new ClientboundSetEntityMotionPacket(player));
        }
    }

    private static void stun(ServerPlayer player, State s) {
        finish(player, s);
        move(player, Vec3.ZERO);
        player.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, STUN, 6));
        player.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, STUN, 4));
        s.readyAt = player.level().getGameTime() + STUN + COOLDOWN;
    }

    /** Valor 0: modelo del arma. Valor 1: tick del combo, para la pose del brazo. */
    private static void animate(ServerPlayer player, State s, int t) {
        int d = t - DRILL_START;
        float model = d < 0 ? 0 : d < TRANSFORM ? 1 + d / 2 : 4 + d % 4;
        s.drillStack = player.getMainHandItem();
        s.drillStack.set(DataComponents.CUSTOM_MODEL_DATA,
                new CustomModelData(List.of(model, (float) (t + 1)), List.of(), List.of(), List.of()));
    }

    private static void restore(State s) {
        if (s.drillStack != null) {
            s.drillStack.remove(DataComponents.CUSTOM_MODEL_DATA);
            s.drillStack = null;
        }
    }

    private static void finish(ServerPlayer player, State s) {
        restore(s);
        s.spent = true; // hay que soltar M1 para repetir
        s.drilled.clear();
        s.readyAt = player.level().getGameTime() + COOLDOWN;
    }
}
