package com.exemplo.incursao.client;

import com.exemplo.incursao.IncursaoMod;
import com.mojang.blaze3d.systems.RenderSystem;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.render.*;
import org.joml.Matrix4f;
import org.joml.Vector3f;

public class IncursaoClient implements ClientModInitializer {
    /** De 0 a 1 durante a incursão; -1 sem incursão. */
    public static float progresso = -1f;

    @Override
    public void onInitializeClient() {
        ClientPlayNetworking.registerGlobalReceiver(IncursaoMod.SYNC, (client, handler, buf, sender) -> {
            float p = buf.readFloat();
            client.execute(() -> progresso = p);
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> progresso = -1f);
        // depois do céu e antes do terreno: montanhas ficam na frente do planeta
        WorldRenderEvents.AFTER_SETUP.register(IncursaoClient::desenharTerra);
    }

    private static void desenharTerra(WorldRenderContext ctx) {
        if (progresso < 0) return;
        Matrix4f matriz = ctx.matrixStack().peek().getPositionMatrix();
        Vector3f centro = new Vector3f(0f, 0.7f, -0.7f).normalize().mul(100f);
        float raio = 6f + 44f * progresso;

        RenderSystem.setShader(GameRenderer::getPositionColorProgram);
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        Tessellator tess = Tessellator.getInstance();
        BufferBuilder b = tess.getBuffer();
        b.begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR);

        int faixas = 48, gomos = 64;
        for (int i = 0; i < faixas; i++) {
            for (int j = 0; j < gomos; j++) {
                Vector3f n = normal(i + 0.5f, j + 0.5f, faixas, gomos);
                // só as faces voltadas para a câmera
                if (new Vector3f(n).mul(raio).add(centro).dot(n) >= 0) continue;

                double ruido = Math.sin(n.x * 5 + n.y * 2) + Math.sin(n.y * 7 - n.z * 3) + Math.sin(n.z * 6 + n.x * 4);
                int cor = ruido > 0.6 ? 0x4E8C3A : 0x23579E;            // terra ou oceano
                if (Math.abs(n.y) > 0.88f) cor = 0xE8EEF2;              // polos
                float luz = 0.65f + 0.35f * Math.max(0f, n.x * 0.6f + n.y * 0.2f + n.z * 0.75f);

                vertice(b, matriz, centro, raio, normal(i, j, faixas, gomos), cor, luz);
                vertice(b, matriz, centro, raio, normal(i + 1, j, faixas, gomos), cor, luz);
                vertice(b, matriz, centro, raio, normal(i + 1, j + 1, faixas, gomos), cor, luz);
                vertice(b, matriz, centro, raio, normal(i, j + 1, faixas, gomos), cor, luz);
            }
        }
        tess.draw();
        RenderSystem.enableCull();
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
    }

    private static Vector3f normal(float i, float j, int faixas, int gomos) {
        double lat = Math.PI * i / faixas, lon = 2 * Math.PI * j / gomos;
        return new Vector3f((float) (Math.sin(lat) * Math.cos(lon)), (float) Math.cos(lat),
                (float) (Math.sin(lat) * Math.sin(lon)));
    }

    private static void vertice(BufferBuilder b, Matrix4f m, Vector3f c, float r, Vector3f n, int cor, float luz) {
        b.vertex(m, c.x + n.x * r, c.y + n.y * r, c.z + n.z * r)
         .color((int) ((cor >> 16 & 255) * luz), (int) ((cor >> 8 & 255) * luz), (int) ((cor & 255) * luz), 255)
         .next();
    }
}
