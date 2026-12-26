package dev.threadbreaker.mixin;

import dev.threadbreaker.ComboPose;
import dev.threadbreaker.PlayerPose;
import net.fabricmc.fabric.api.client.rendering.v1.FabricRenderState;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.util.Mth;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(HumanoidModel.class)
public class HumanoidModelMixin {
    @Shadow @Final public ModelPart rightArm;
    @Shadow @Final public ModelPart leftArm;
    @Shadow @Final public ModelPart body;
    @Shadow @Final public ModelPart head;
    @Shadow @Final public ModelPart rightLeg;
    @Shadow @Final public ModelPart leftLeg;

    @Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/HumanoidRenderState;)V", at = @At("TAIL"))
    private void threadbreaker$pose(HumanoidRenderState state, CallbackInfo ci) {
        if (Boolean.TRUE.equals(((FabricRenderState) state).getData(ComboPose.KNEEL))) {
            // de rodillas: todo baja, piernas hacia atras y cabeza inclinada
            for (ModelPart part : new ModelPart[] {head, body, rightArm, leftArm, rightLeg, leftLeg}) {
                part.y += 10;
            }
            rightLeg.xRot = 1.5f;
            leftLeg.xRot = 1.5f;
            rightArm.xRot = -0.2f;
            leftArm.xRot = -0.2f;
            head.xRot = 0.75f;
            return;
        }
        float[] q = ((FabricRenderState) state).getData(ComboPose.QTE);
        Float tick = ((FabricRenderState) state).getData(ComboPose.TICK);
        // sin pose del servidor, el combo del arma mueve todo el cuerpo
        if (q == null && tick != null) q = PlayerPose.sample(PlayerPose.ATTACK_ID, tick);
        if (q == null) return;
        arm(q[0], q[1] - q[7], q[7]);   // arm() suma el giro del torso al brazo
        leftArm.xRot = q[2];
        leftArm.yRot = q[3];
        leftArm.zRot = 0;
        rightLeg.xRot = q[4];
        leftLeg.xRot = q[5];
        head.xRot = q[6];
        head.yRot = q[9];
        if (q[10] > 0) {
            lie(q[10]);
            return;
        }
        lean(q[8], q[4], q[5]);
        tumble(q[11], q[12], q[13]);
    }

    /** Voltereta y giro de cuerpo entero alrededor de la cintura. */
    private void tumble(float flip, float spin, float up) {
        ModelPart root = ((Model<?>) (Object) this).root();
        root.xRot = flip;
        root.yRot = spin;
        root.y += 12 - 12 * Mth.cos(flip) - up;
        root.z += -12 * Mth.sin(flip) * Mth.cos(spin);
        root.x += -12 * Mth.sin(flip) * Mth.sin(spin);
    }

    private void arm(float x, float y, float bodyY) {
        rightArm.xRot = x;
        rightArm.yRot = y + bodyY;
        rightArm.zRot = 0;
        body.yRot = bodyY;
        // los hombros acompanan el giro del torso
        rightArm.x = -Mth.cos(bodyY) * 5;
        rightArm.z = Mth.sin(bodyY) * 5;
        leftArm.x = Mth.cos(bodyY) * 5;
        leftArm.z = -Mth.sin(bodyY) * 5;
    }

    /** Gira el modelo entero para que caiga de espaldas, con el pecho sobre el ancla. */
    private void lie(float k) {
        ModelPart root = ((Model<?>) (Object) this).root();
        root.xRot = -Mth.HALF_PI * k;
        root.y += 21 * k;
        root.z += 6 * k;
        rightArm.zRot = 0.7f * k;    // brazos abiertos: el pecho queda libre
        leftArm.zRot = -0.7f * k;
    }

    /** Inclina el torso y baja la cadera para que los pies sigan en el suelo. */
    private void lean(float angle, float right, float left) {
        float a = Mth.cos(right), b = Mth.cos(left);
        float drop = 12 * (1 - (0.75f * Math.max(a, b) + 0.25f * Math.min(a, b)));
        float y = drop + 12 * (1 - Mth.cos(angle));
        float z = -12 * Mth.sin(angle);
        body.xRot = angle;
        for (ModelPart part : new ModelPart[] {head, body, rightArm, leftArm}) {
            part.y += y;
            part.z += z;
        }
        rightLeg.y += drop;
        leftLeg.y += drop;
    }
}
