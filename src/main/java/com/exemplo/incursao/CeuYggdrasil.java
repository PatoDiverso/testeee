package com.exemplo.incursao;

import com.mojang.blaze3d.systems.RenderSystem;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.DimensionRenderingRegistry;
import net.minecraft.client.render.*;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.util.Identifier;
import org.joml.Matrix4f;

/** Céu cósmico: nebulosas, auroras douradas e estrelas. */
public final class CeuYggdrasil implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        DimensionRenderingRegistry.registerSkyRenderer(
                RegistryKey.of(RegistryKeys.WORLD, new Identifier("incursao", "arquivo")), ctx -> {
                    Matrix4f m = ctx.matrixStack().peek().getPositionMatrix();
                    float tempo = (ctx.world().getTime() + ctx.tickDelta()) * 0.004f;
                    RenderSystem.enableBlend();
                    RenderSystem.defaultBlendFunc();
                    RenderSystem.disableCull();
                    RenderSystem.depthMask(false);
                    RenderSystem.setShader(GameRenderer::getPositionColorProgram);
                    Tessellator t = Tessellator.getInstance();
                    BufferBuilder b = t.getBuffer();
                    b.begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR);
                    int fatias = 72, faixas = 36;
                    for (int i = 0; i < fatias; i++)
                        for (int j = 0; j < faixas; j++) {
                            vertice(b, m, i, j, fatias, faixas, tempo);
                            vertice(b, m, i + 1, j, fatias, faixas, tempo);
                            vertice(b, m, i + 1, j + 1, fatias, faixas, tempo);
                            vertice(b, m, i, j + 1, fatias, faixas, tempo);
                        }
                    java.util.Random r = new java.util.Random(7);
                    for (int i = 0; i < 900; i++) {
                        float x = (float) r.nextGaussian(), y = (float) r.nextGaussian(), z = (float) r.nextGaussian();
                        float n = 90f / (float) Math.sqrt(x * x + y * y + z * z), s = 0.1f + r.nextFloat() * 0.25f;
                        x *= n; y *= n; z *= n;
                        int verde = 200 + r.nextInt(55);
                        b.vertex(m, x - s, y, z).color(255, verde, 190, 220).next();
                        b.vertex(m, x, y - s, z).color(255, verde, 190, 220).next();
                        b.vertex(m, x + s, y, z).color(255, verde, 190, 220).next();
                        b.vertex(m, x, y + s, z).color(255, verde, 190, 220).next();
                    }
                    t.draw();
                    RenderSystem.depthMask(true);
                    RenderSystem.enableCull();
                    RenderSystem.disableBlend();
                });
    }

    private static void vertice(BufferBuilder b, Matrix4f m, int i, int j, int fatias, int faixas, float tempo) {
        double a = Math.PI * 2 * (i % fatias) / fatias, e = Math.PI * j / faixas - Math.PI / 2;
        float x = (float) (Math.cos(e) * Math.cos(a)), y = (float) Math.sin(e), z = (float) (Math.cos(e) * Math.sin(a));
        float nuvem = forca(Math.sin(x * 4 + Math.sin(z * 3 + tempo) * 2) * Math.cos(y * 5 + x * 2)
                + 0.5 * Math.sin(z * 9 + y * 7));
        float turquesa = forca(Math.sin(z * 3 - y * 4 + Math.sin(x * 5) * 1.5));
        float aurora = forca(Math.sin(a * 3 + Math.sin(a * 7 + tempo * 3) + tempo))
                * (float) Math.exp(-Math.pow((e - 0.45 - 0.15 * Math.sin(a * 2)) * 6, 2));
        float r = 0.01f + 0.05f * nuvem + 0.75f * aurora;
        float g = 0.03f + 0.38f * nuvem + 0.25f * turquesa + 0.55f * aurora;
        float az = 0.09f + 0.22f * nuvem + 0.45f * turquesa + 0.1f * aurora;
        b.vertex(m, x * 100, y * 100, z * 100)
                .color(Math.min(1, r), Math.min(1, g), Math.min(1, az), 1f).next();
    }

    private static float forca(double v) {
        return (float) Math.pow(Math.max(0, Math.min(1, v)), 1.4);
    }
}
