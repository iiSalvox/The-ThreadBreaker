package dev.threadbreaker;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Cliente: suaviza la postura del doble de la cinematica y el impacto de cada golpe. */
public final class CineActor {
    private static final class State {
        float fromPitch, pitch, fromLift, lift, strength, side = 1;
        long at, hitAt;
    }

    private static final Map<Integer, State> ACTORS = new ConcurrentHashMap<>();

    static void accept(CinePayload payload) {
        long now = System.currentTimeMillis();
        State s = ACTORS.get(payload.entityId());
        if (s == null) {
            s = new State();
            s.pitch = payload.pitch();
            s.lift = payload.lift();
            ACTORS.put(payload.entityId(), s);
        }
        s.fromPitch = s.pitch;
        s.fromLift = s.lift;
        // por el camino corto, para que una voltereta no gire al reves
        float turn = payload.pitch() - s.pitch;
        turn -= (float) (Math.round(turn / (Math.PI * 2)) * Math.PI * 2);
        s.pitch += turn;
        s.lift = payload.lift();
        s.at = now;
        if (payload.hit() > 0) {
            s.hitAt = now;
            s.strength = Math.max(0.45f, Math.min(1.2f, payload.hit() / 2));
            s.side = -s.side;
        }
    }

    /** {inclinacion, altura, golpe, lado, segundos, velocidad vertical en bloques por tick} o null si la entidad no es un doble. */
    public static float[] sample(int entityId) {
        State s = ACTORS.get(entityId);
        if (s == null) return null;
        long now = System.currentTimeMillis();
        if (now - s.at > 1000) {
            ACTORS.remove(entityId);
            return null;
        }
        float u = Math.min(1, (now - s.at) / 50f);
        float since = (now - s.hitAt) / 1000f;
        float hit = 0;
        if (since < 0.06f) hit = since / 0.06f;                 // entra de golpe
        else if (since < 0.51f) {                               // y se recupera poco a poco
            float k = 1 - (since - 0.06f) / 0.45f;
            hit = k * k;
        }
        return new float[] {
            s.fromPitch + (s.pitch - s.fromPitch) * u,
            s.fromLift + (s.lift - s.fromLift) * u,
            hit * s.strength, s.side, (now % 100000) / 1000f, u < 1 ? s.lift - s.fromLift : 0};
    }

    static void clear() {
        ACTORS.clear();
    }
}
