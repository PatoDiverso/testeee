package com.exemplo.incursao.client;

import com.exemplo.incursao.Cosmos;
import com.exemplo.incursao.NaveVoadora;
import com.mojang.blaze3d.systems.RenderSystem;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.render.*;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

/** Céu do espaço, planetas, asteroides, painel e tecla da dobra. */
final class EspacoCliente {
    private static final Vector3f SOL = new Vector3f(-0.7f, 0.4f, -0.6f).normalize();
    private static KeyBinding dobra;

    static void registrar() {
        dobra = KeyBindingHelper.registerKeyBinding(
                new KeyBinding("Motor de dobra", GLFW.GLFW_KEY_V, "key.categories.misc"));
        ClientTickEvents.END_CLIENT_TICK.register(c -> {
            NaveVoadora.turbo = c.options.sprintKey.isPressed();
            while (dobra.wasPressed())
                if (c.player != null && c.player.getVehicle() instanceof NaveVoadora n && n.noEspaco())
                    c.setScreen(new TelaDobra());
        });
        WorldRenderEvents.AFTER_SETUP.register(EspacoCliente::ceu);
        HudRenderCallback.EVENT.register(EspacoCliente::painel);
    }

    private static void ceu(WorldRenderContext ctx) {
        if (ctx.world().getRegistryKey() != Cosmos.ESPACO) return;
        Matrix4f m = ctx.matrixStack().peek().getPositionMatrix();
        Vec3d cam = ctx.camera().getPos();
        RenderSystem.setShader(GameRenderer::getPositionColorProgram);
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        Tessellator tess = Tessellator.getInstance();
        BufferBuilder b = tess.getBuffer();
        b.begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR);

        // fundo preto por cima do céu do End
        for (int f = 0; f < 6; f++)
            for (int k = 0; k < 4; k++) {
                float[] p = new float[3];
                p[f / 2] = f % 2 == 0 ? -60 : 60;
                p[(f / 2 + 1) % 3] = k == 1 || k == 2 ? 60 : -60;
                p[(f / 2 + 2) % 3] = k / 2 == 1 ? 60 : -60;
                v(b, m, p[0], p[1], p[2], 0x010105, 1);
            }
        Random r = new Random(7);
        for (int i = 0; i < 1200; i++) {
            Vector3f d = new Vector3f((float) r.nextGaussian(), (float) r.nextGaussian(), (float) r.nextGaussian()).normalize();
            disco(b, m, d, 0.0008f + r.nextFloat() * 0.0018f, i % 9 == 0 ? 0xFFD8A0 : 0xD8E0FF);
        }
        disco(b, m, SOL, 0.11f, 0x3A2408);
        disco(b, m, SOL, 0.075f, 0x8A5A1A);
        disco(b, m, SOL, 0.045f, 0xFFF4D0);

        List<Cosmos.Corpo> todos = new ArrayList<>(Cosmos.ASTEROIDES);
        todos.addAll(List.of(Cosmos.CORPOS));
        todos.sort(Comparator.comparingDouble((Cosmos.Corpo c) -> -c.pos().distanceTo(cam)));
        for (Cosmos.Corpo c : todos) {
            Vec3d rel = c.pos().subtract(cam);
            double d = rel.length(), k = d > 90 ? 90 / d : 1;
            if (c.raio() / d < 0.002) continue;
            esfera(b, m, new Vector3f((float) (rel.x * k), (float) (rel.y * k), (float) (rel.z * k)),
                    (float) (c.raio() * k), c.tipo(), (int) c.pos().x);
        }
        tess.draw();
        RenderSystem.enableCull();
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
    }

    private static void disco(BufferBuilder b, Matrix4f m, Vector3f d, float tam, int cor) {
        Vector3f a = new Vector3f(0, 1, 0).orthogonalize(d, new Vector3f()).mul(tam * 50);
        Vector3f c = new Vector3f(d).cross(a);
        Vector3f o = new Vector3f(d).mul(50);
        for (int i = 0; i < 8; i++) {
            double g = i * Math.PI / 4, h = (i + 1) * Math.PI / 4;
            v(b, m, o.x, o.y, o.z, cor, 1);
            for (double ang : new double[]{g, h, h}) {
                Vector3f p = new Vector3f(o).add(new Vector3f(a).mul((float) Math.cos(ang)))
                        .add(new Vector3f(c).mul((float) Math.sin(ang)));
                v(b, m, p.x, p.y, p.z, cor, 1);
            }
        }
    }

    private static void esfera(BufferBuilder b, Matrix4f m, Vector3f c, float raio, int tipo, int semente) {
        int faixas = tipo == 3 ? 9 : 48, gomos = tipo == 3 ? 12 : 72;
        for (int i = 0; i < faixas; i++)
            for (int j = 0; j < gomos; j++) {
                Vector3f n = normal(i + 0.5f, j + 0.5f, faixas, gomos);
                if (new Vector3f(n).mul(raio).add(c).dot(n) >= 0) continue;
                double h = Math.sin(n.x * 5 + n.y * 2) + Math.sin(n.y * 7 - n.z * 3) + Math.sin(n.z * 6 + n.x * 4)
                        + 0.5 * Math.sin(n.x * 17 + n.z * 13) * Math.sin(n.y * 15);
                int grao = Math.floorMod(i * 31 + j * 17 + semente, 5);
                int cor;
                if (tipo == 0) cor = h > 1.6 ? 0x8A8A8A : h > 0.5 ? (grao < 2 ? 0x3F7A2E : 0x569A3A)
                        : h > 0.3 ? 0xD8C98C : 0x2456A8;
                else if (tipo == 1) cor = h > 1.4 ? 0xFF6A1F : h > 0.4 ? (grao < 2 ? 0x4A382C : 0x67584A)
                        : h > 0.2 ? 0x8A6A3A : 0x1D2F55;
                else cor = (h > 0.9 ? 0x6E6E72 : 0x9A9A9E) - grao * 0x040404;
                if (tipo < 2 && Math.abs(n.y) > 0.9f) cor = 0xE8EEF2;
                float luz = 0.15f + 0.85f * Math.max(0, n.dot(SOL) * 0.8f + 0.25f);
                for (int k = 0; k < 4; k++) {
                    int ii = i + (k == 1 || k == 2 ? 1 : 0), jj = j + k / 2;
                    Vector3f q = normal(ii, jj, faixas, gomos);
                    float calombo = tipo == 3 ? 0.75f + 0.25f * Math.abs((float) Math.sin(ii * 12.9 + (jj % gomos) * 7.3 + semente)) : 1;
                    if (ii == 0 || ii == faixas) calombo = 1;
                    q.mul(raio * calombo).add(c);
                    v(b, m, q.x, q.y, q.z, cor, Math.min(1, luz));
                }
            }
    }

    private static Vector3f normal(float i, float j, int faixas, int gomos) {
        double lat = Math.PI * i / faixas, lon = 2 * Math.PI * j / gomos;
        return new Vector3f((float) (Math.sin(lat) * Math.cos(lon)), (float) Math.cos(lat),
                (float) (Math.sin(lat) * Math.sin(lon)));
    }

    private static void v(BufferBuilder b, Matrix4f m, float x, float y, float z, int cor, float luz) {
        b.vertex(m, x, y, z).color((int) ((cor >> 16 & 255) * luz), (int) ((cor >> 8 & 255) * luz),
                (int) ((cor & 255) * luz), 255).next();
    }

    private static void painel(DrawContext g, float delta) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null || mc.options.hudHidden || !(mc.player.getVehicle() instanceof NaveVoadora n)) return;
        int w = g.getScaledWindowWidth(), h = g.getScaledWindowHeight();
        double vel = new Vec3d(n.getX() - n.prevX, n.getY() - n.prevY, n.getZ() - n.prevZ).length() * 20;
        g.drawTextWithShadow(mc.textRenderer, Math.round(vel) + " m/s", w / 2 - 90, h - 62, 0xFF7FE8FF);
        g.fill(w / 2 - 90, h - 51, w / 2 + 90, h - 49, 0x80101820);
        g.fill(w / 2 - 90, h - 51, w / 2 - 90 + (int) Math.min(180, vel * 180 / 160), h - 49, 0xFF6FE090);
        if (!n.noEspaco()) {
            g.drawTextWithShadow(mc.textRenderer, "Altitude " + (int) n.getY() + " / 220", w / 2 + 2, h - 62, 0xFF7FE8FF);
            return;
        }
        g.drawCenteredTextWithShadow(mc.textRenderer, "V: dobra   Ctrl: turbo", w / 2, h - 76, 0xFFAAB0B8);

        Camera cam = mc.gameRenderer.getCamera();
        double f = h / 2.0 / Math.tan(Math.toRadians(mc.options.getFov().getValue()) / 2);
        for (Cosmos.Corpo c : Cosmos.CORPOS) {
            Vec3d rel = c.pos().subtract(cam.getPos());
            Vector3f p = new Quaternionf(cam.getRotation()).conjugate()
                    .transform(new Vector3f((float) rel.x, (float) rel.y, (float) rel.z));
            if (p.z <= 0) continue;
            int x = (int) (w / 2.0 - p.x / p.z * f), y = (int) (h / 2.0 - p.y / p.z * f);
            if (x < 0 || x > w || y < 0 || y > h) continue;
            int cor = c.tipo() == 1 ? 0xFFFF5A4A : 0xFF7FE8FF;
            g.drawBorder(x - 8, y - 8, 16, 16, cor);
            g.drawCenteredTextWithShadow(mc.textRenderer, c.nome(), x, y + 11, cor);
            double km = Math.max(0, rel.length() - c.raio()) / 1000;
            g.drawCenteredTextWithShadow(mc.textRenderer, String.format("%.1f km", km), x, y + 21, 0xFFAAAAAA);
        }
    }
}
