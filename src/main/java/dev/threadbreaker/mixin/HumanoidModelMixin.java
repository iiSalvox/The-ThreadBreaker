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
        float[] cine = ((FabricRenderState) state).getData(ComboPose.CINE);
        if (cine != null) {
            cine(cine);
            return;
        }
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
        if (q.length > 15) {       // finisher: brazos abiertos de lado y cuerpo articulado desde la cadera
            rightArm.zRot = q[14];
            leftArm.zRot = q[15];
            rig(q[7], q[8], q[4], q[5]);
            tumble(q[11], q[12], q[13]);
            return;
        }
        if (q[10] > 0) {
            lie(q[10]);
            return;
        }
        lean(q[8], q[4], q[5]);
        tumble(q[11], q[12], q[13]);
    }

    /** Doble de la cinematica: aletea en el aire, queda abierto en el suelo y encaja cada golpe. */
    private void cine(float[] c) {
        float pitch = c[0], height = c[1], hit = c[2], side = c[3], time = c[4];
        float air = Mth.clamp(height, 0, 1);
        float down = height < 0.2f ? Mth.clamp(Math.abs(pitch) / Mth.HALF_PI, 0, 1) : 0;
        float wave = Mth.sin(time * 14) * 0.35f * air;
        float breathe = Mth.sin(time * 3) * 0.04f;

        rightArm.xRot = -2.0f * air + wave + breathe;
        leftArm.xRot = -1.7f * air - wave - breathe;
        rightArm.yRot = 0;
        leftArm.yRot = 0;
        rightArm.zRot = 0.08f + 0.5f * air + 0.7f * down + 1.1f * hit;
        leftArm.zRot = -0.08f - 0.5f * air - 0.7f * down - 1.1f * hit;
        rightLeg.xRot = 0.5f * air + wave + 0.6f * hit;
        leftLeg.xRot = -0.3f * air - wave - 0.45f * hit;
        rightLeg.zRot = 0.2f * down;
        leftLeg.zRot = -0.2f * down;

        // subiendo, brazos y piernas se quedan atras; cayendo, se van hacia arriba
        float rise = Mth.clamp(c[5] * 1.6f, -1, 1) * air;
        rightArm.xRot += 1.1f * Math.max(0, rise) - 0.9f * Math.max(0, -rise);
        leftArm.xRot += 0.8f * Math.max(0, rise) - 0.7f * Math.max(0, -rise);
        rightLeg.xRot -= 0.9f * air + 0.4f * rise;
        leftLeg.xRot += 0.35f * air - 0.5f * rise;
        // de pie y aguantando golpes: se le doblan las piernas y da un paso atras
        float stagger = (1 - air) * (1 - down) * hit;
        rightLeg.xRot += 0.5f * stagger;
        leftLeg.xRot -= 0.5f * stagger;
        body.xRot = 0.35f * stagger;

        // latigazo: cabeza atras y de lado, torso torcido y brazos lanzados
        head.xRot = -1.0f * hit + 0.2f * air;
        head.yRot = 0.7f * hit * side;
        head.zRot = 0.35f * hit * side;
        body.yRot = 0.4f * hit * side;
        rightArm.xRot -= 0.8f * hit;
        leftArm.xRot -= 0.5f * hit;

        float up = height * 16 / 0.9375f;       // bloques a pixeles del modelo del jugador
        float entity = Math.max(0, up);         // lo positivo ya lo sube la propia entidad
        tumble(-pitch - 0.45f * hit, 0, up - entity);
        ModelPart root = ((Model<?>) (Object) this).root();
        root.z += 5 * hit;                      // sacudida hacia atras y a un lado
        root.x += 2 * hit * side;
    }

    /** El torso gira e inclina sobre la cadera, y cabeza y hombros van pegados a el. */
    private void rig(float twist, float angle, float right, float left) {
        float a = Mth.cos(right), b = Mth.cos(left);
        float hip = 12 + 12 * (1 - (0.75f * Math.max(a, b) + 0.25f * Math.min(a, b)));
        float st = Mth.sin(twist), ct = Mth.cos(twist), sl = Mth.sin(angle), cl = Mth.cos(angle);
        body.xRot = angle;
        body.yRot = twist;
        for (ModelPart part : new ModelPart[] {head, body}) {
            part.x = -12 * sl * st;
            part.y = hip - 12 * cl;
            part.z = -12 * sl * ct;
        }
        rightArm.x = -5 * ct - 10 * sl * st;
        leftArm.x = 5 * ct - 10 * sl * st;
        rightArm.z = 5 * st - 10 * sl * ct;
        leftArm.z = -5 * st - 10 * sl * ct;
        rightArm.y = leftArm.y = hip - 10 * cl;
        rightLeg.y = leftLeg.y = hip;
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
