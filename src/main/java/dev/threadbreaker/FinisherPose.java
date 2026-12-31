package dev.threadbreaker;

import com.google.gson.Gson;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;

/**
 * Cliente: las posturas del doble del jugador en el finisher, 20 por segundo, leidas de
 * unknown_finisher.json. Mismas columnas que PlayerPose, mas el giro lateral de cada brazo.
 */
public final class FinisherPose {
    /** Numero de postura en StunPayload. */
    public static final int ID = 12;

    private static final class Data {
        float[][] pose;
        float[][] hits;            // tick, fuerza, x, y, z
        int end;
    }

    private static Data data;
    /** Reloj del sistema en el que fue el tick 0 del duelo. */
    private static long startedAt;
    /** Hasta cuando se ven las barras negras de cine (reloj del sistema). */
    public static long barsUntil;

    private static Data data() {
        if (data == null) {
            try (Reader in = new InputStreamReader(FinisherPose.class.getResourceAsStream(
                    "/data/threadbreaker/unknown_finisher.json"), StandardCharsets.UTF_8)) {
                data = new Gson().fromJson(in, Data.class);
            } catch (Exception e) {
                throw new IllegalStateException("No se pudo leer unknown_finisher.json", e);
            }
        }
        return data;
    }

    /** La orden de postura trae los ticks que quedan (fin + 20 - tick actual): de ahi sale el tick 0. */
    public static void start(long now, int ticks) {
        startedAt = now - (data().end + 20 - ticks) * 50L;
    }

    /** Fuerza del impacto que se esta viendo (0 si no hay) y cuantos ticks hace. */
    public static float[] impact(long now) {
        float tick = (now - startedAt) / 50f - 1;
        for (float[] h : data().hits) {
            float age = tick - h[0];
            if (age >= 0 && age < 7) return new float[] {h[1], age};
        }
        return null;
    }

    public static float[] sample(float tick) {
        float[][] rows = data().pose;
        tick = Math.max(0, tick - 1);              // el doble llega un tick tarde al cliente
        int a = Math.min((int) tick, rows.length - 1), b = Math.min(a + 1, rows.length - 1);
        float u = tick - (int) tick;
        float[] out = new float[rows[a].length];
        for (int i = 0; i < out.length; i++) out[i] = rows[a][i] + (rows[b][i] - rows[a][i]) * u;
        return out;
    }
}
