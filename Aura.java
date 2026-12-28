package com.exemplo.incursao.client;

import net.minecraft.client.render.BufferBuilder;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/** Brilho em volta de um planeta cúbico visto da origem (a câmera). Precisa de blend ligado. */
final class Aura {
    /** Os 8 cantos do cubo, já girados e posicionados. */
    static Vector3f[] cantos(Vector3f c, float r, float giroY, float giroX, float giroZ) {
        Vector3f[] v = new Vector3f[8];
        for (int i = 0; i < 8; i++)
            v[i] = new Vector3f((i & 1) * 2 - 1, (i >> 1 & 1) * 2 - 1, (i >> 2) * 2 - 1)
                    .rotateY(giroY).rotateX(giroX).rotateZ(giroZ).mul(r).add(c);
        return v;
    }

    /** Halo para fora do contorno. Desenhar antes do planeta. */
    static void fora(BufferBuilder b, Matrix4f m, Vector3f c, Vector3f[] cantos, int cor, float forca) {
        List<float[]> borda = contorno(c, cantos);
        anel(b, m, c, borda, 0.97f, 1.08f, cor, forca, forca * 0.55f);
        anel(b, m, c, borda, 1.08f, 1.30f, cor, forca * 0.55f, 0);
    }

    /** Borda colorida por cima do planeta. Desenhar depois dele. */
    static void borda(BufferBuilder b, Matrix4f m, Vector3f c, Vector3f[] cantos, int cor, float forca) {
        List<float[]> borda = contorno(c, cantos);
        anel(b, m, c, borda, 0.82f, 0.93f, cor, 0, forca * 0.35f);
        anel(b, m, c, borda, 0.93f, 1.005f, cor, forca * 0.35f, forca);
    }

    /** Contorno do cubo como a câmera o vê, num plano que passa pelo centro dele. */
    private static List<float[]> contorno(Vector3f c, Vector3f[] cantos) {
        Vector3f eixo = new Vector3f(c).normalize();
        Vector3f ref = Math.abs(eixo.y) < 0.9f ? new Vector3f(0, 1, 0) : new Vector3f(1, 0, 0);
        Vector3f u = new Vector3f(eixo).cross(ref).normalize();
        Vector3f w = new Vector3f(eixo).cross(u);
        float dist = c.dot(eixo);
        List<float[]> pontos = new ArrayList<>();
        for (Vector3f v : cantos) {
            float fundo = v.dot(eixo);
            if (fundo <= dist * 0.05f) return List.of(); // canto atrás da câmera
            Vector3f p = new Vector3f(v).mul(dist / fundo);
            // cada ponto guarda a posição 2D (para o contorno) e a 3D
            pontos.add(new float[]{p.dot(u), p.dot(w), p.x, p.y, p.z});
        }
        // envoltória convexa (cadeia monótona)
        pontos.sort((p, q) -> p[0] != q[0] ? Float.compare(p[0], q[0]) : Float.compare(p[1], q[1]));
        List<float[]> casco = new ArrayList<>();
        for (int volta = 0; volta < 2; volta++) {
            int base = casco.size();
            for (int i = 0; i < pontos.size(); i++) {
                float[] p = pontos.get(volta == 0 ? i : pontos.size() - 1 - i);
                while (casco.size() >= base + 2 && giro(casco.get(casco.size() - 2), casco.get(casco.size() - 1), p) <= 0)
                    casco.remove(casco.size() - 1);
                casco.add(p);
            }
            casco.remove(casco.size() - 1); // o último repete o começo da outra metade
        }
        return casco;
    }

    private static float giro(float[] o, float[] a, float[] b) {
        return (a[0] - o[0]) * (b[1] - o[1]) - (a[1] - o[1]) * (b[0] - o[0]);
    }

    private static void anel(BufferBuilder b, Matrix4f m, Vector3f c, List<float[]> borda, float de, float ate,
                             int cor, float alfaDentro, float alfaFora) {
        for (int i = 0; i < borda.size(); i++) {
            float[] p = borda.get(i), q = borda.get((i + 1) % borda.size());
            ponto(b, m, c, p, de, cor, alfaDentro);
            ponto(b, m, c, p, ate, cor, alfaFora);
            ponto(b, m, c, q, ate, cor, alfaFora);
            ponto(b, m, c, q, de, cor, alfaDentro);
        }
    }

    private static void ponto(BufferBuilder b, Matrix4f m, Vector3f c, float[] p, float escala, int cor, float alfa) {
        b.vertex(m, c.x + (p[2] - c.x) * escala, c.y + (p[3] - c.y) * escala, c.z + (p[4] - c.z) * escala)
                .color(cor >> 16 & 255, cor >> 8 & 255, cor & 255, (int) (Math.min(1, alfa) * 255)).next();
    }
}
