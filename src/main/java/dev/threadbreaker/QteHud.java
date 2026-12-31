package dev.threadbreaker;

import java.util.Random;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;

/** HUD del duelo: la tecla sale en un lado al azar y la barra de fuerza va sobre la hotbar. */
final class QteHud {
    private static final Identifier BOSS_FACE =
            Identifier.fromNamespaceAndPath(ThreadBreaker.MOD_ID, "textures/gui/boss_face.png");
    private static final int PLAYER = 0xFF2F9BFF, BOSS = 0xFFC3263F, WHITE = 0xFFFFFFFF;

    private static final Random RANDOM = new Random();
    private static QtePayload data;
    private static long at, last;
    private static float shown = 0.5f;
    private static float spotX, spotY;
    private static int spot = -1, index = -1;

    static void accept(QtePayload payload) {
        if (payload.state() < 0) {
            clear();
            return;
        }
        if (data == null) {
            shown = 0.5f;
            index = -1;
        }
        if (payload.state() == 0 && payload.index() != index) {
            index = payload.index();
            move();
        }
        data = payload;
        at = System.currentTimeMillis();
    }

    /** Izquierda, derecha o arriba, nunca dos veces seguidas en el mismo sitio. */
    private static void move() {
        int next;
        do {
            next = RANDOM.nextInt(3);
        } while (next == spot);
        spot = next;
        spotX = spot == 0 ? 0.16f + RANDOM.nextFloat() * 0.14f
                : spot == 1 ? 0.70f + RANDOM.nextFloat() * 0.14f
                : 0.38f + RANDOM.nextFloat() * 0.24f;
        spotY = spot == 2 ? 0.18f + RANDOM.nextFloat() * 0.08f : 0.28f + RANDOM.nextFloat() * 0.32f;
    }

    /** El duelo esta en marcha y esperando teclas. */
    static boolean active() {
        return data != null && data.state() == 0;
    }

    static void clear() {
        data = null;
    }

    static void draw(GuiGraphicsExtractor graphics, DeltaTracker delta) {
        QtePayload q = data;
        Minecraft client = Minecraft.getInstance();
        if (client.player == null) return;
        if (client.player.isSpectator() && System.currentTimeMillis() < FinisherPose.barsUntil) {
            impact(graphics);
            int bar = graphics.guiHeight() / 10;
            graphics.fill(0, 0, graphics.guiWidth(), bar, 0xFF000000);
            graphics.fill(0, graphics.guiHeight() - bar, graphics.guiWidth(), graphics.guiHeight(), 0xFF000000);
        }
        if (q == null) return;
        long now = System.currentTimeMillis();
        // el resultado se queda un momento; si el servidor deja de mandar, se quita solo
        if (now - at > (q.state() == 0 ? 2000 : 1500)) {
            clear();
            return;
        }
        shown += (q.share() - shown) * Math.min(1, (now - last) / 90f);
        last = now;
        bar(graphics, client);

        int w = graphics.guiWidth(), h = graphics.guiHeight();
        if (q.state() == 0) {
            key(graphics, client, q, (int) (w * spotX), (int) (h * spotY));
        } else {
            String text = q.state() == 1 ? "PARRY!" : q.state() == 2 ? "FALLASTE" : "GAME OVER";
            label(graphics, client, text, w / 2, h - 90, 1.5f, q.state() == 1 ? 0xFFFFE27A : 0xFFFF5566);
        }
    }

    /** Fotograma de impacto: destello blanco y lineas de velocidad hacia el centro. */
    private static void impact(GuiGraphicsExtractor graphics) {
        float[] hit = FinisherPose.impact(System.currentTimeMillis());
        if (hit == null) return;
        int strength = (int) hit[0];
        float age = hit[1];
        int w = graphics.guiWidth(), h = graphics.guiHeight();
        if (strength >= 2 && age < 3) {
            float white = (strength >= 3 ? 0.85f : 0.5f) * (1 - age / 3);
            graphics.fill(0, 0, w, h, (int) (white * 255) << 24 | 0xF2F6FF);
        }
        float life = strength >= 2 ? 7 : 3;
        if (age >= life) return;
        float fade = 1 - age / life;
        int far = (int) Math.hypot(w, h) / 2 + 4;
        Random lines = new Random((long) (age * 2) * 31 + strength);      // cambian cada dos imagenes
        int count = strength >= 2 ? 56 : 22;
        for (int i = 0; i < count; i++) {
            float angle = (float) ((i + lines.nextFloat()) * Math.PI * 2 / count);
            int near = (int) (far * (0.42f + 0.3f * lines.nextFloat()));
            int thick = 1 + lines.nextInt(strength >= 2 ? 3 : 2);
            int rgb = lines.nextInt(4) == 0 ? 0x101018 : 0xFFFFFF;
            graphics.pose().pushMatrix();
            graphics.pose().translate(w / 2f, h / 2f);
            graphics.pose().rotate(angle);
            graphics.fill(near + (far - near) / 2, 0, far, thick, (int) (fade * 190) << 24 | rgb);
            graphics.fill(near, 0, near + (far - near) / 2, 1, (int) (fade * 130) << 24 | rgb);
            graphics.pose().popMatrix();
        }
    }

    private static void key(GuiGraphicsExtractor graphics, Minecraft client, QtePayload q, int x, int y) {
        int ring = 16 + Math.round(16 * Math.max(0, Math.min(1, q.time())));   // se cierra con el tiempo
        int color = q.time() < 0.3f ? 0xFFFF5566 : WHITE;
        disc(graphics, x, y, ring, ring - 2, color);
        disc(graphics, x, y, 15, 0, 0xFF3A3A3A);
        disc(graphics, x, y, 13, 0, 0xE6141414);
        if (q.key() != 0) label(graphics, client, QteLogic.name(q.key()), x, y, 2f, WHITE);
        label(graphics, client, (q.index() + 1) + "/" + QteLogic.KEYS, x, y + 40, 1f, WHITE);
    }

    /** Barra compartida: lo que gana uno lo pierde el otro. */
    private static void bar(GuiGraphicsExtractor graphics, Minecraft client) {
        int width = 150, x = graphics.guiWidth() / 2 - width / 2, y = graphics.guiHeight() - 72;
        int split = x + Math.round(width * shown);
        graphics.fill(x - 1, y - 1, x + width + 1, y + 9, 0xFF101010);
        graphics.fill(x, y, split, y + 8, PLAYER);
        graphics.fill(split, y, x + width, y + 8, BOSS);
        graphics.fill(split - 1, y - 2, split + 1, y + 10, WHITE);

        graphics.fill(x - 19, y - 5, x - 1, y + 13, PLAYER);
        PlayerFaceExtractor.extractRenderState(graphics, client.player.getSkin(), x - 18, y - 4, 16);
        graphics.fill(x + width + 1, y - 5, x + width + 19, y + 13, BOSS);
        graphics.blit(RenderPipelines.GUI_TEXTURED, BOSS_FACE, x + width + 2, y - 4,
                0f, 0f, 16, 16, 32, 32, 32, 32);
    }

    /** Circulo (inner = 0) o anillo, linea a linea. */
    private static void disc(GuiGraphicsExtractor graphics, int x, int y, int outer, int inner, int color) {
        for (int row = -outer; row < outer; row++) {
            double mid = row + 0.5;
            int far = (int) Math.round(Math.sqrt(outer * outer - mid * mid));
            if (Math.abs(mid) < inner) {
                int near = (int) Math.round(Math.sqrt(inner * inner - mid * mid));
                graphics.fill(x - far, y + row, x - near, y + row + 1, color);
                graphics.fill(x + near, y + row, x + far, y + row + 1, color);
            } else {
                graphics.fill(x - far, y + row, x + far, y + row + 1, color);
            }
        }
    }

    private static void label(GuiGraphicsExtractor graphics, Minecraft client, String text,
            int x, int y, float scale, int color) {
        graphics.pose().pushMatrix();
        graphics.pose().translate(x, y);
        graphics.pose().scale(scale);
        graphics.centeredText(client.font, text, 0, -4, color);
        graphics.pose().popMatrix();
    }
}
