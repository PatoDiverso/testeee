package com.exemplo.incursao.client;

import com.mojang.blaze3d.systems.RenderSystem;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.render.*;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** A outra Terra: gerada por código, sem texturas. */
final class TerraNoCeu {
    private static final int LAT = 72, LON = 120;
    private static final Vector3f[] P = new Vector3f[(LAT + 1) * (LON + 1)];
    private static final float[] TERRENO = new float[P.length], NUVEM = new float[P.length],
            FENDA = new float[P.length], CIDADE = new float[P.length];
    private static final Vector3f SOL = new Vector3f(0.85f, -0.15f, 0.5f).normalize();
    private static float suave = 0;

    static {
        for (int i = 0; i <= LAT; i++) for (int j = 0; j <= LON; j++) {
            double a = Math.PI * i / LAT, o = 2 * Math.PI * (j % LON) / LON;
            Vector3f n = new Vector3f((float) (Math.sin(a) * Math.cos(o)), (float) Math.cos(a),
                    (float) (Math.sin(a) * Math.sin(o)));
            int k = i * (LON + 1) + j;
            P[k] = n;
            TERRENO[k] = fbm(n.x * 2.2f, n.y * 2.2f, n.z * 2.2f);
            NUVEM[k] = fbm(n.x * 3f + 9, n.y * 7f, n.z * 3f);
            FENDA[k] = Math.abs(fbm(n.x * 4f - 7, n.y * 4f, n.z * 4f + 3) - 0.5f);
            CIDADE[k] = hash(i, j, 7);
        }
    }

    static void desenhar(WorldRenderContext ctx, float progresso) {
        if (progresso < 0) { suave = 0; return; }
        suave += (progresso - suave) * 0.02f; // cresce sem dar saltos
        float t = (ctx.world().getTime() % 240000) + ctx.tickDelta();
        Matrix4f m = ctx.matrixStack().peek().getPositionMatrix();
        Vector3f centro = new Vector3f(0, 0.65f, -0.76f).normalize().mul(100);
        float raio = 8 + 46 * suave;

        RenderSystem.setShader(GameRenderer::getPositionColorProgram);
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        Tessellator tess = Tessellator.getInstance();
        BufferBuilder b = tess.getBuffer();
        b.begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR);

        atmosfera(b, m, centro, raio);
        esfera(b, m, centro, raio, t * 0.0015f, false, t);
        esfera(b, m, centro, raio * 1.025f, t * 0.0026f, true, t);
        destrocos(b, m, centro, raio, t);

        tess.draw();
        RenderSystem.disableBlend();
        RenderSystem.enableCull();
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
    }

    private static void esfera(BufferBuilder b, Matrix4f m, Vector3f c, float r, float giro,
                               boolean nuvens, float t) {
        Vector3f[] n = new Vector3f[P.length];
        for (int k = 0; k < P.length; k++) n[k] = new Vector3f(P[k]).rotateY(giro).rotateZ(0.4f);

        for (int i = 0; i < LAT; i++) for (int j = 0; j < LON; j++) {
            int a = i * (LON + 1) + j, d = a + LON + 1;
            if (new Vector3f(n[a]).mul(r).add(c).dot(n[a]) >= 0) continue; // lado de trás
            for (int k : new int[]{a, d, d + 1, a + 1}) {
                float sol = n[k].dot(SOL);
                float luz = 0.12f + 0.88f * Math.max(0, sol);
                float x = c.x + n[k].x * r, y = c.y + n[k].y * r, z = c.z + n[k].z * r;
                if (nuvens) {
                    float alfa = Math.max(0, Math.min(1, (NUVEM[k] - 0.5f) * 4));
                    ponto(b, m, x, y, z, 0xC9C6C2, luz, alfa * 0.75f);
                    continue;
                }
                float h = TERRENO[k];
                int cor = h < 0.46f ? 0x14263D : h < 0.50f ? 0x2C4A5E : h < 0.53f ? 0x8A7A5C
                        : h < 0.62f ? 0x46523A : h < 0.70f ? 0x5C4B3C : 0x8D8884;
                if (Math.abs(P[k].y) > 0.86f - h * 0.08f) cor = 0xC4CBD1;
                // cidades no lado escuro, apagando com o tempo
                if (sol < 0.05f && h > 0.50f && h < 0.62f && CIDADE[k] > 0.72f + 0.28f * suave) {
                    cor = 0xFFC766;
                    luz = 1;
                }
                // fendas incandescentes que pulsam
                if (FENDA[k] < 0.045f * suave) {
                    cor = 0xFF5A1F;
                    luz = 0.8f + 0.2f * (float) Math.sin(t * 0.15f);
                }
                ponto(b, m, x, y, z, cor, luz, 1);
            }
        }
    }

    private static void atmosfera(BufferBuilder b, Matrix4f m, Vector3f c, float r) {
        Vector3f frente = new Vector3f(c).normalize();
        Vector3f u = new Vector3f(1, 0, 0), v = new Vector3f(frente).cross(u).normalize();
        int cor = suave < 0.6f ? 0x6FA8DC : 0xD9603B;
        for (int s = 0; s < 96; s++) {
            Vector3f a = direcao(u, v, s), d = direcao(u, v, s + 1);
            anel(b, m, c, a, r * 0.97f, cor, 0.7f);
            anel(b, m, c, a, r * 1.18f, cor, 0);
            anel(b, m, c, d, r * 1.18f, cor, 0);
            anel(b, m, c, d, r * 0.97f, cor, 0.7f);
        }
    }

    private static Vector3f direcao(Vector3f u, Vector3f v, int s) {
        double a = Math.PI * 2 * s / 96;
        return new Vector3f(u).mul((float) Math.cos(a)).add(new Vector3f(v).mul((float) Math.sin(a)));
    }

    private static void anel(BufferBuilder b, Matrix4f m, Vector3f c, Vector3f d, float r, int cor, float alfa) {
        ponto(b, m, c.x + d.x * r, c.y + d.y * r, c.z + d.z * r, cor, 1, alfa);
    }

    /** Pedaços de rocha que se soltam depois da metade. */
    private static void destrocos(BufferBuilder b, Matrix4f m, Vector3f c, float r, float t) {
        int total = (int) (Math.max(0, suave - 0.5f) * 300);
        for (int i = 0; i < total; i++) {
            float ang = hash(i, 1, 2) * 6.283f + t * 0.002f;
            float dist = r * (1.05f + (hash(i, 3, 4) + t * 0.0008f) % 1f * 0.6f);
            float x = c.x + (float) Math.cos(ang) * dist;
            float y = c.y + (float) Math.sin(ang) * dist * 0.75f;
            float z = c.z + (float) Math.sin(ang) * dist * 0.65f;
            float s = 0.2f + hash(i, 5, 6) * 0.8f;
            int cor = i % 5 == 0 ? 0xFF7A33 : 0x55483F;
            ponto(b, m, x - s, y, z, cor, 1, 1);
            ponto(b, m, x, y - s, z, cor, 1, 1);
            ponto(b, m, x + s, y, z, cor, 1, 1);
            ponto(b, m, x, y + s, z, cor, 1, 1);
        }
    }

    private static void ponto(BufferBuilder b, Matrix4f m, float x, float y, float z, int cor, float luz, float alfa) {
        b.vertex(m, x, y, z).color((int) ((cor >> 16 & 255) * luz), (int) ((cor >> 8 & 255) * luz),
                (int) ((cor & 255) * luz), (int) (alfa * 255)).next();
    }

    private static float hash(int x, int y, int z) {
        int h = x * 374761393 + y * 668265263 + z * 1274126177;
        h = (h ^ (h >>> 13)) * 1103515245;
        return ((h ^ (h >>> 16)) & 0xFFFF) / 65535f;
    }

    private static float ruido(float x, float y, float z) {
        int xi = (int) Math.floor(x), yi = (int) Math.floor(y), zi = (int) Math.floor(z);
        float fx = x - xi, fy = y - yi, fz = z - zi, soma = 0;
        fx = fx * fx * (3 - 2 * fx);
        fy = fy * fy * (3 - 2 * fy);
        fz = fz * fz * (3 - 2 * fz);
        for (int i = 0; i < 8; i++) {
            int dx = i & 1, dy = i >> 1 & 1, dz = i >> 2;
            soma += hash(xi + dx, yi + dy, zi + dz)
                    * (dx == 1 ? fx : 1 - fx) * (dy == 1 ? fy : 1 - fy) * (dz == 1 ? fz : 1 - fz);
        }
        return soma;
    }

    private static float fbm(float x, float y, float z) {
        float soma = 0, peso = 0.5f;
        for (int o = 0; o < 5; o++) {
            soma += ruido(x, y, z) * peso;
            x *= 2.03f; y *= 2.03f; z *= 2.03f;
            peso *= 0.5f;
        }
        return soma / 0.97f;
    }
}
