package dev.threadbreaker.mixin;

import dev.threadbreaker.CineActor;
import dev.threadbreaker.ComboPose;
import dev.threadbreaker.ThreadBreaker;
import dev.threadbreaker.ThreadBreakerClient;
import net.fabricmc.fabric.api.client.rendering.v1.FabricRenderState;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomModelData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LivingEntityRenderer.class)
public class LivingRendererMixin {
    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;F)V",
            at = @At("TAIL"))
    private void threadbreaker$extract(LivingEntity entity, LivingEntityRenderState state, float partial, CallbackInfo ci) {
        Float tick = null;
        ItemStack stack = entity.getMainHandItem();
        if (stack.is(ThreadBreaker.WEAPON)) {
            CustomModelData data = stack.get(DataComponents.CUSTOM_MODEL_DATA);
            if (data != null && data.floats().size() > 1) tick = data.floats().get(1) - 1 + partial;
        }
        ((FabricRenderState) state).setData(ComboPose.TICK, tick);
        Long until = ThreadBreakerClient.KNEELING.get(entity.getId());
        Long down = ThreadBreakerClient.DOWNED.get(entity.getId());
        if (down != null && System.currentTimeMillis() < down) state.deathTime = 20f;   // tumbado
        long[] pose = ThreadBreakerClient.POSES.get(entity.getId());
        long now = System.currentTimeMillis();
        ((FabricRenderState) state).setData(ComboPose.QTE, pose != null && now < pose[2]
                ? (pose[0] == dev.threadbreaker.FinisherPose.ID
                        ? dev.threadbreaker.FinisherPose.sample((now - pose[1]) / 50f)
                        : dev.threadbreaker.PlayerPose.sample((int) pose[0], (now - pose[1]) / 50f))
                : null);
        if (pose != null && now < pose[2]) {   // el cuerpo mira hacia donde apunta el jugador
            state.bodyRot = entity.getYRot();
            state.yRot = 0;
        }
        float[] cine = CineActor.sample(entity.getId());
        ((FabricRenderState) state).setData(ComboPose.CINE, cine);
        if (cine != null) {
            state.bodyRot = entity.getYRot();
            state.yRot = 0;
            if (cine[2] > 0.2f) state.hasRedOverlay = true;   // destello rojo al recibir
        }
        ((FabricRenderState) state).setData(ComboPose.KNEEL, until != null && System.currentTimeMillis() < until);
    }
}
