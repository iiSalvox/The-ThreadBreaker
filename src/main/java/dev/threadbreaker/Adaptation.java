package dev.threadbreaker;

/**
 * El jefe se adapta, nivel a nivel, a lo que se usa contra el, y olvida poco a poco lo que deja
 * de recibir. Nunca llega a ser inmune. Sin nada de Minecraft.
 */
final class Adaptation {
    enum Kind {
        SWORD("la espada"), AXE("el hacha"), SPEAR("la lanza"), THREADBREAKER("la ThreadBreaker"),
        ARROW("las flechas"), OTHER("tus golpes"), SHIELD("tu escudo"), DUEL("tu parry");

        final String label;

        Kind(String label) {
            this.label = label;
        }
    }

    static final int MAX = 4;

    private final int[] level = new int[Kind.values().length];
    private final float[] points = new float[Kind.values().length];
    private final int[] idle = new int[Kind.values().length];

    int level(Kind kind) {
        return level[kind.ordinal()];
    }

    int total() {
        int n = 0;
        for (int l : level) n += l;
        return n;
    }

    /** Cuanto del dano le entra: 100 %, 82 %, 65 %, 47 % y 30 %. */
    float multiplier(Kind kind) {
        return 1 - 0.175f * level(kind);
    }

    /** Lo sufre una vez mas. True si con esto sube de nivel. */
    boolean absorb(Kind kind, float amount) {
        int i = kind.ordinal();
        idle[i] = 0;
        if (level[i] >= MAX) return false;
        points[i] += amount;
        float need = switch (kind) {
            case SHIELD -> 3;                                          // bloqueos
            case DUEL -> 1;                                            // parrys
            default -> Tuning.ADAPT_STEP + Tuning.ADAPT_STEP_UP * level[i];   // dano
        };
        if (points[i] < need) return false;
        points[i] = 0;
        level[i]++;
        return true;
    }

    /** Un tick. Devuelve lo que acaba de olvidar un nivel, o null. */
    Kind tick() {
        Kind lost = null;
        for (Kind kind : Kind.values()) {
            int i = kind.ordinal();
            if (level[i] == 0 || kind == Kind.DUEL) continue;
            if (++idle[i] >= Tuning.ADAPT_FORGET) {
                level[i]--;
                points[i] = 0;
                idle[i] = Tuning.ADAPT_FORGET - Tuning.ADAPT_FORGET_NEXT;
                lost = kind;
            }
        }
        return lost;
    }
}
