package dev.threadbreaker;

import java.util.Random;

/** Reglas del QTE, sin nada de Minecraft. Teclas como bits: W=1, A=2, S=4, D=8. */
final class QteLogic {
    static final int KEYS = 5;
    static final int TICKS_PER_KEY = 40;   // 2 s por tecla
    static final int GRACE = 20;           // margen antes de la primera

    enum Result { WAIT, NEXT, WIN, FAIL }

    final int[] sequence = new int[KEYS];
    int index;
    private final int perKey;
    private int left;
    private int previous;

    QteLogic(Random random, int heldNow) {
        this(random, heldNow, 0);
    }

    /** adapted = parrys que el jefe ya ha sufrido: cada uno acorta el tiempo por tecla. */
    QteLogic(Random random, int heldNow, int adapted) {
        perKey = Math.max(24, TICKS_PER_KEY - 4 * adapted);
        left = perKey + GRACE;
        previous = heldNow;   // lo que ya estaba pulsado (p. ej. W al correr) no cuenta
        int last = -1;
        for (int i = 0; i < KEYS; i++) {
            int k;
            do {
                k = random.nextInt(4);
            } while (k == last);
            sequence[i] = 1 << k;
            last = k;
        }
    }

    /** De 0 (recien cambiada la tecla) a 1 (a punto de fallar). */
    double pressure() {
        return 1 - Math.min(1, left / (double) perKey);
    }

    /** Antes de empezar: lo que se pulse no cuenta ni como acierto ni como fallo. */
    void ignore(int held) {
        previous = held;
    }

    Result update(int held) {
        int pressed = held & ~previous;
        previous = held;
        if (pressed != 0) {
            if (pressed != sequence[index]) return Result.FAIL;
            left = perKey;
            return ++index == KEYS ? Result.WIN : Result.NEXT;
        }
        return --left <= 0 ? Result.FAIL : Result.WAIT;
    }

    static String name(int bit) {
        return bit == 1 ? "W" : bit == 2 ? "A" : bit == 4 ? "S" : "D";
    }
}
