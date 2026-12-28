package com.exemplo.incursao.client;

import com.mojang.blaze3d.systems.RenderSystem;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.render.*;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** A outra Terra: gerada por código, sem texturas. */
final class TerraNoCeu {
    private static final Vector3f SOL = new Vector3f(0.85f, -0.15f, 0.5f).normalize();
    private static float suave = 0;
    private static float fim = 0; // 0 longe, 1 quase encostando
    private static float verm = 0; // quanto o planeta está avermelhado

    static void desenhar(WorldRenderContext ctx, float progresso, boolean minha) {
        if (progresso < 0) { suave = 0; return; }
        suave += (progresso - suave) * 0.02f; // cresce sem dar saltos
        float dano = minha ? 0 : suave;
        float t = (ctx.world().getTime() % 240000) + ctx.tickDelta();
        Matrix4f m = ctx.matrixStack().peek().getPositionMatrix();
        // nos últimos 12% da contagem o planeta desce sobre o mundo
        float q = Math.max(0, Math.min(1, (suave - 0.87f) / 0.12f));
        fim = q * q * (3 - 2 * q);
        Vector3f centro = new Vector3f(0, 0.65f + 0.35f * fim, -0.76f * (1 - fim)).normalize().mul(100);
        float raio = 8 + 46 * suave; // a distância é a mesma vista de qualquer um dos lados
        raio += (106 - raio) * fim;
        if (fim > 0) centro.x += (float) Math.sin(t * 2.1f) * 0.6f * fim; // o céu treme

        RenderSystem.setShader(GameRenderer::getPositionColorProgram);
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        Tessellator tess = Tessellator.getInstance();
        BufferBuilder b = tess.getBuffer();
        b.begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR);

        // a face do planeta vai se alinhando, virada para baixo
        float giro = (float) Math.IEEEremainder(t * 0.0006f, Math.PI * 2) * (1 - fim);
        // a nossa Terra brilha azul; a inimiga, vermelha e cada vez mais forte
        int aura = minha ? 0x3FA0FF : 0xFF2A1A;
        float forca = minha ? 0.7f : Math.min(1, 0.15f + suave) * (0.92f + 0.08f * (float) Math.sin(t * 0.15f));
        verm = minha ? 0 : 0.5f * suave;
        Aura.fora(b, m, centro, raio * 0.84f, aura, forca);
        cubo(b, m, centro, raio * 0.8f, giro, false, dano, minha);
        cubo(b, m, centro, raio * 0.84f, giro * 1.7f, true, dano, minha);
        Aura.borda(b, m, centro, raio * 0.84f, aura, forca * 0.85f);
        if (!minha) destrocos(b, m, centro, raio, t);

        tess.draw();
        RenderSystem.disableBlend();
        RenderSystem.enableCull();
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
    }

    private static final int N = 64; // blocos por lado de cada face
    private static final boolean[] PRONTO = new boolean[6 * N * N];
    private static final float[] H = new float[6 * N * N], NU = new float[6 * N * N], FE = new float[6 * N * N];

    private static void cubo(BufferBuilder b, Matrix4f m, Vector3f c, float r, float giro,
                             boolean nuvens, float dano, boolean minha) {
        Vector3f p = new Vector3f(), n = new Vector3f();
        for (int face = 0; face < 6; face++) {
            int eixo = face / 2, lado = face % 2 * 2 - 1;
            n.zero().setComponent(eixo, lado).rotateY(giro).rotateX(0.45f * (1 - fim)).rotateZ(0.35f * (1 - fim));
            for (int i = 0; i < N; i++) for (int j = 0; j < N; j++) {
                p.setComponent(eixo, lado);
                p.setComponent((eixo + 1) % 3, (i + 0.5f) * 2 / N - 1);
                p.setComponent((eixo + 2) % 3, (j + 0.5f) * 2 / N - 1);
                float grao = 0.9f + 0.2f * hash(i, j, face);
                int k0 = (face * N + i) * N + j;
                // planeta redondo: a normal de cada bloco aponta do centro para ele
                n.set(p).normalize().rotateY(giro).rotateX(0.45f * (1 - fim)).rotateZ(0.35f * (1 - fim));
                if (n.dot(c) + r >= 0) continue; // bloco do lado escondido
                float luz = Math.max(0.8f * fim, 0.3f + 0.7f * Math.max(0, n.dot(SOL)));
                if (!PRONTO[k0]) {
                    PRONTO[k0] = true;
                    H[k0] = fbm(p.x * 1.8f + 4, p.y * 1.8f, p.z * 1.8f);
                    NU[k0] = fbm(p.x * 3 + 9, p.y * 6, p.z * 3);
                    FE[k0] = Math.abs(fbm(p.x * 3 - 7, p.y * 3, p.z * 3 + 3) - 0.5f);
                }
                float h = H[k0];
                int cor;
                float alfa = 1, brilho = luz * grao;
                if (nuvens) {
                    alfa = NU[k0] > 0.56f ? 0.6f : 0;
                    if (alfa == 0) continue;
                    cor = 0xEDEDF2;
                } else {
                    cor = h < 0.44f ? 0x1C3F78 : h < 0.48f ? 0x2F6FA8 : h < 0.51f ? 0xD6C58A
                            : h < 0.60f ? (minha ? 0x5A9A3C : 0x66703F) : h < 0.66f ? (minha ? 0x2F6B2A : 0x5C4632)
                            : h < 0.72f ? 0x777777 : 0xEEF2F5;
                    if (FE[k0] < 0.045f * dano) {
                        cor = 0xFF5A1F;
                        brilho = grao;
                    }
                }
                for (int k = 0; k < 4; k++) {
                    p.setComponent(eixo, lado);
                    p.setComponent((eixo + 1) % 3, (i + (k == 1 || k == 2 ? 1 : 0)) * 2f / N - 1);
                    p.setComponent((eixo + 2) % 3, (j + k / 2) * 2f / N - 1);
                    p.normalize().rotateY(giro).rotateX(0.45f * (1 - fim)).rotateZ(0.35f * (1 - fim)).mul(r).add(c);
                    ponto(b, m, p.x, p.y, p.z, cor, Math.min(1, brilho), alfa);
                }
            }
        }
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
        float k = Math.max(0.55f * fim, verm);
        cor = (int) ((cor >> 16 & 255) * (1 - k) + 150 * k) << 16
                | (int) ((cor >> 8 & 255) * (1 - k) + 40 * k) << 8
                | (int) ((cor & 255) * (1 - k) + 55 * k);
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
        for (int o = 0; o < 4; o++) {
            soma += ruido(x, y, z) * peso;
            x *= 2.03f; y *= 2.03f; z *= 2.03f;
            peso *= 0.5f;
        }
        return soma / 0.94f;
    }
}
