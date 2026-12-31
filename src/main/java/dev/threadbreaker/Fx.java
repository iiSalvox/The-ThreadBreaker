package dev.threadbreaker;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;
import net.minecraft.world.phys.Vec3;

/** Efectos de usar y tirar: un item_display que se anima tick a tick y se borra solo. */
final class Fx {
    /** Estado en cada tick: {ancho, alto, fondo, altura, giro, inclinacion X, inclinacion Z} (radianes). */
    interface Anim {
        double[] at(int age);
    }

    private static final class One {
        UUID id;
        Vec3 at;
        int age, life;
        float yaw;
        Anim anim;
    }

    private final UnknownBoss boss;
    private final List<One> live = new ArrayList<>();

    Fx(UnknownBoss boss) {
        this.boss = boss;
    }

    UUID play(String model, Vec3 at, int life, float yaw, Anim anim) {
        One one = new One();
        one.at = at;
        one.life = life;
        one.yaw = yaw;
        one.anim = anim;
        one.id = boss.display(model, at, transform(anim.at(0)));
        boss.teleport(one.id, at, yaw);
        live.add(one);
        return one.id;
    }

    void tick() {
        Iterator<One> it = live.iterator();
        while (it.hasNext()) {
            One one = it.next();
            if (++one.age >= one.life) {
                boss.kill(one.id);
                it.remove();
            } else {
                boss.reshape(one.id, transform(one.anim.at(one.age)));
            }
        }
    }

    void clear() {
        live.forEach(one -> boss.kill(one.id));
        live.clear();
    }

    /** De 0 a 1 con frenazo al final. */
    static double out(int age, int ticks) {
        double u = Math.min(1, Math.max(0, age / (double) ticks));
        return 1 - (1 - u) * (1 - u) * (1 - u);
    }

    /** 1 casi todo el rato y baja a 0 en los ultimos ticks. */
    static double fade(int age, int life, int ticks) {
        return Math.min(1, Math.max(0.02, (life - age) / (double) ticks));
    }

    private static String transform(double[] v) {
        double[] q = mul(mul(axis(0, v[5]), axis(2, v[6])), axis(1, v[4]));
        return UnknownBoss.fmt("transformation:{translation:[0f,%.3ff,0f],left_rotation:[%.4ff,%.4ff,%.4ff,%.4ff],"
                + "right_rotation:[0f,0f,0f,1f],scale:[%.3ff,%.3ff,%.3ff]}",
                v[3], q[0], q[1], q[2], q[3], v[0], v[1], v[2]);
    }

    private static double[] axis(int i, double angle) {
        double[] q = {0, 0, 0, Math.cos(angle / 2)};
        q[i] = Math.sin(angle / 2);
        return q;
    }

    private static double[] mul(double[] a, double[] b) {
        return new double[] {
            a[3] * b[0] + a[0] * b[3] + a[1] * b[2] - a[2] * b[1],
            a[3] * b[1] - a[0] * b[2] + a[1] * b[3] + a[2] * b[0],
            a[3] * b[2] + a[0] * b[1] - a[1] * b[0] + a[2] * b[3],
            a[3] * b[3] - a[0] * b[0] - a[1] * b[1] - a[2] * b[2]};
    }
}
