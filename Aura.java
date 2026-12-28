package com.exemplo.incursao.client;

import net.minecraft.client.render.BufferBuilder;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** Brilho em volta de um planeta redondo visto da origem (a câmera). Precisa de blend ligado. */
final class Aura {
    private static final int LADOS = 72;

    /** Halo para fora da borda. Desenhar antes do planeta. */
    static void fora(BufferBuilder b, Matrix4f m, Vector3f c, float r, int cor, float forca) {
        anel(b, m, c, r, 0.97f, 1.07f, cor, forca, forca * 0.55f);
        anel(b, m, c, r, 1.07f, 1.30f, cor, forca * 0.55f, 0);
    }

    /** Borda colorida por cima do planeta. Desenhar depois dele. */
    static void borda(BufferBuilder b, Matrix4f m, Vector3f c, float r, int cor, float forca) {
        anel(b, m, c, r, 0.80f, 0.93f, cor, 0, forca * 0.35f);
        anel(b, m, c, r, 0.93f, 1.01f, cor, forca * 0.35f, forca);
    }

    private static void anel(BufferBuilder b, Matrix4f m, Vector3f c, float r, float de, float ate,
                             int cor, float alfaDentro, float alfaFora) {
        float d2 = c.lengthSquared();
        if (d2 <= r * r) return; // câmera dentro do planeta
        // o contorno que a câmera vê de uma esfera é um círculo um pouco à frente do centro
        float k = 1 - r * r / d2;
        Vector3f meio = new Vector3f(c).mul(k);
        float raio = r * (float) Math.sqrt(k);
        Vector3f eixo = new Vector3f(c).normalize();
        Vector3f ref = Math.abs(eixo.y) < 0.9f ? new Vector3f(0, 1, 0) : new Vector3f(1, 0, 0);
        Vector3f u = new Vector3f(eixo).cross(ref).normalize().mul(raio);
        Vector3f w = new Vector3f(eixo).cross(u);
        for (int i = 0; i < LADOS; i++) {
            double g = i * 2 * Math.PI / LADOS, h = (i + 1) * 2 * Math.PI / LADOS;
            ponto(b, m, meio, u, w, g, de, cor, alfaDentro);
            ponto(b, m, meio, u, w, g, ate, cor, alfaFora);
            ponto(b, m, meio, u, w, h, ate, cor, alfaFora);
            ponto(b, m, meio, u, w, h, de, cor, alfaDentro);
        }
    }

    private static void ponto(BufferBuilder b, Matrix4f m, Vector3f meio, Vector3f u, Vector3f w,
                              double ang, float escala, int cor, float alfa) {
        float cos = (float) Math.cos(ang) * escala, sen = (float) Math.sin(ang) * escala;
        b.vertex(m, meio.x + u.x * cos + w.x * sen, meio.y + u.y * cos + w.y * sen, meio.z + u.z * cos + w.z * sen)
                .color(cor >> 16 & 255, cor >> 8 & 255, cor & 255, (int) (Math.min(1, alfa) * 255)).next();
    }
}
