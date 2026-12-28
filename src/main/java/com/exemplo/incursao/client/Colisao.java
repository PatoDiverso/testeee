package com.exemplo.incursao.client;

import net.minecraft.client.render.BufferBuilder;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/** Colisão e destruição dentro do próprio mundo, sem tomar a câmera: as Terras se partem em blocos. */
public final class Colisao {
    static final int QUEBRA = 140;          // tick em que as Terras se partem
    static int choque = -1;                 // ticks desde o impacto; -1 = não há
    static int vitoria = -1;                // ticks desde a destruição da Terra inimiga

    static float ondeExplodiu; // progresso da incursão quando a inimiga foi destruída

    /** Opacidade dos destroços: apaga nos últimos 150 ticks antes de \"fim\". */
    static float some(float t, float fim) {
        return Math.max(0, Math.min(1, (fim - t) / 150));
    }

    static void tick() {
        if (choque >= 0 && choque < 6000) choque++; // a sua Terra continua destruída até limpar()
        if (vitoria >= 0 && ++vitoria > 600) vitoria = -1;
    }

    static void limpar() {
        choque = vitoria = -1;
    }

    private static final int N = 9; // pedaços por lado de cada Terra

    /** Força do tremor da câmera, de 0 a 1. */
    public static float tremor() {
        float t = choque;
        float f = 0;
        if (t >= 0 && t < 440) f = t < QUEBRA ? 0.6f * t / QUEBRA : Math.max(0.25f, 1 - (t - QUEBRA) / 120f);
        if (vitoria >= 0 && vitoria < 80) f = Math.max(f, 1 - vitoria / 80f);
        return f;
    }

    /**
     * Um planeta (centro c, meia aresta r, visto da origem) se desfazendo há t ticks.
     * A quebra é uma onda: começa no lado do impacto e varre o cubo até o outro.
     */
    static void estilhacos(BufferBuilder b, Matrix4f m, Vector3f c, float r, float t, int tipo, Vector3f impacto, float opac) {
        List<float[]> pedacos = new ArrayList<>();
        float passo = 2 * r / N;
        Vector3f dir = new Vector3f(impacto).normalize();
        for (int i = 0; i < N; i++) for (int j = 0; j < N; j++) for (int k = 0; k < N; k++) {
            if (i > 0 && i < N - 1 && j > 0 && j < N - 1 && k > 0 && k < N - 1) continue; // só a casca
            int id = (i * N + j) * N + k + tipo * 997;
            Vector3f off = new Vector3f((i + 0.5f) * passo - r, (j + 0.5f) * passo - r, (k + 0.5f) * passo - r);
            float atraso = Math.max(0, 1 - off.dot(dir) / r) * 28 + sorte(id + 1) * 8;
            float voo = Math.max(0, Math.min(t, 600) - atraso) / 60f; // segundos voando
            float vel = 0.12f + sorte(id) * sorte(id + 4) * 0.9f;
            Vector3f p = new Vector3f(off).mul(1 + voo * vel).add(c);
            float queima = sorte(id + 5);
            boolean lava = queima < 0.22f;
            int crosta = tipo == 2 ? (sorte(id + 2) < 0.5f ? 0xA2A2A8 : sorte(id + 3) < 0.6f ? 0x8E8E94 : 0x6A6A70)
                    : tipo == 0 ? (sorte(id + 2) < 0.45f ? 0x4C8C33 : sorte(id + 3) < 0.75f ? 0x2456A8 : 0x7A7A7A)
                    : (sorte(id + 2) < 0.5f ? 0x5A4436 : sorte(id + 3) < 0.6f ? 0x8A2A1A : 0x2B2220);
            int cor = lava && voo > 0 ? (queima < 0.11f ? 0xFF5A14 : 0xFFB020) : crosta;
            float lado = passo * 0.5f * (voo == 0 ? 1 : 0.96f - Math.min(0.55f, voo * 0.08f) * sorte(id + 7));
            float giro = voo * (sorte(id + 11) - 0.5f) * 3;
            float parte = voo - 1.2f - sorte(id + 15) * 2.5f; // segundos desde que rachou de novo
            if (sorte(id + 13) < 0.35f && parte > 0) {
                for (int f = 0; f < 8; f++) {
                    Vector3f d = new Vector3f((f & 1) * 2 - 1, (f >> 1 & 1) * 2 - 1, (f >> 2) * 2 - 1)
                            .mul(lado * (0.5f + parte * 0.9f)).add(p);
                    pedacos.add(new float[]{d.x, d.y, d.z, lado * 0.42f,
                            parte < 0.25f ? 0xFFF0C0 : f < 3 ? 0xFF7A1A : crosta, giro + parte * (f - 4), 1});
                }
            } else pedacos.add(new float[]{p.x, p.y, p.z, lado, cor, giro, 1});
            if (lava && voo > 0) // rastro de fogo
                for (int g = 1; g <= 4; g++) {
                    Vector3f a = new Vector3f(off).mul(1 + Math.max(0, voo - g * 0.09f) * vel).add(c);
                    pedacos.add(new float[]{a.x, a.y, a.z, lado * (1 - g * 0.18f), g < 3 ? 0xFF7A1A : 0xB0200A,
                            giro + g, 0.55f - g * 0.11f});
                }
        }
        // núcleo derretido, encolhendo enquanto o planeta se abre
        float nucleo = r * 0.55f * Math.max(0, 1 - t / 260f);
        if (nucleo > 0) {
            pedacos.add(new float[]{c.x, c.y, c.z, nucleo, 0xFF8A20, t * 0.04f, 1});
            pedacos.add(new float[]{c.x, c.y, c.z, nucleo * 1.25f, 0xFF3A10, -t * 0.03f, 0.3f});
        }
        float s = Math.min(t, 600) / 60f;
        for (int i = 0; i < 45; i++) { // fumaça escura que incha e some
            int id = i * 53 + tipo * 3571;
            float idade = (s - sorte(id) * 1.5f) / 7;
            if (idade <= 0 || idade >= 1) continue;
            Vector3f d = new Vector3f(sorte(id + 1) - 0.5f, sorte(id + 2) - 0.5f, sorte(id + 3) - 0.5f)
                    .normalize().mul(r * (0.5f + idade * 2.2f)).add(c);
            pedacos.add(new float[]{d.x, d.y, d.z, r * (0.1f + idade * 0.28f),
                    idade < 0.2f ? 0x6A2A14 : 0x241C1C, i + s * 0.3f, 0.3f * (1 - idade)});
        }
        // brasas
        for (int i = 0; i < 260; i++) {
            int id = i * 31 + tipo * 7919;
            float vida = 2 + sorte(id) * 6;
            if (s <= 0 || s > vida) continue;
            Vector3f d = new Vector3f(sorte(id + 1) - 0.5f, sorte(id + 2) - 0.5f, sorte(id + 3) - 0.5f)
                    .normalize().mul(r * (0.6f + s * (0.3f + sorte(id + 4) * 0.9f))).add(c);
            float idade = s / vida;
            pedacos.add(new float[]{d.x, d.y, d.z, r * 0.014f * (1 - idade * 0.6f),
                    idade < 0.25f ? 0xFFF0C0 : idade < 0.6f ? 0xFFB020 : 0xE03A10, s * 3 + i, 1 - idade});
        }
        // sem teste de profundidade: os mais distantes primeiro
        pedacos.sort((a, d) -> Float.compare(d[0] * d[0] + d[1] * d[1] + d[2] * d[2], a[0] * a[0] + a[1] * a[1] + a[2] * a[2]));
        for (float[] q : pedacos)
            bloco(b, m, new Vector3f(q[0], q[1], q[2]), q[3], q[5], (int) q[4], q[6] * opac);
        // explosões menores estourando no meio dos destroços
        for (int i = 0; i < 16; i++) {
            int id = i * 101 + tipo * 1009;
            float idade = t - 15 - sorte(id) * 230;
            if (idade < 0 || idade > 28) continue;
            Vector3f d = new Vector3f(sorte(id + 1) - 0.5f, sorte(id + 2) - 0.5f, sorte(id + 3) - 0.5f)
                    .normalize().mul(r * (0.8f + Math.min(t, 600) / 150f)).add(c);
            clarao(b, m, d, r * (0.1f + idade / 100), (1 - idade / 28) * opac);
        }
    }

    /** Explosão no ponto de contato: clarão, clarões secundários e ondas de choque quadradas. */
    static void explosao(BufferBuilder b, Matrix4f m, Vector3f c, float r, float t) {
        if (t < 0) return;
        float bola = t / 100;
        if (bola < 1) // bola de fogo em camadas, do amarelo ao vermelho
            for (int i = 0; i < 5; i++)
                bloco(b, m, c, r * (0.2f + (float) Math.sqrt(bola) * 1.1f) * (1 - i * 0.14f), i + t * 0.02f * (i % 2 * 2 - 1),
                        i < 2 ? 0xD02808 : i < 4 ? 0xFF7A10 : 0xFFD040, 0.3f * (1 - bola));
        clarao(b, m, c, r * (0.35f + Math.min(1, t / 25f) * 0.4f), 1 - t / 110);
        for (int i = 0; i < 3; i++) {
            float idade = t - i * 18;
            if (idade < 0 || idade > 90) continue;
            float f = idade / 90;
            onda(b, m, c, r * (0.3f + 3.2f * (float) Math.sqrt(f)), i == 1 ? 0x80D0FF : 0xFFC060, 1 - f, i);
        }
    }

    /** Relâmpagos em degraus saltando de uma Terra para a outra antes do impacto. */
    static void raios(BufferBuilder b, Matrix4f m, Vector3f de, Vector3f ate, float espalha, float t, float forca) {
        int quadro = (int) (t / 3); // cada raio muda de forma algumas vezes por segundo
        for (int i = 0; i < 4; i++) {
            Vector3f antes = null;
            for (int k = 0; k <= 8; k++) {
                int id = quadro * 977 + i * 83 + k * 7;
                float meio = (float) Math.sin(Math.PI * k / 8);
                Vector3f p = new Vector3f(ate).add(new Vector3f(de).mul(-1)).mul(k / 8f).add(de)
                        .add(new Vector3f((sorte(id) - 0.5f) * 0.25f * meio, (i - 1.5f) * 0.3f + (sorte(id + 1) - 0.5f) * 0.35f * meio,
                                (sorte(id + 2) - 0.5f) * 0.25f * meio).mul(espalha));
                if (antes != null) {
                    fita(b, m, antes, p, espalha * 0.03f, 0xFF3020, forca * 0.45f);
                    fita(b, m, antes, p, espalha * 0.008f, 0xFFF0E0, forca);
                }
                antes = p;
            }
        }
    }

    private static void fita(BufferBuilder b, Matrix4f m, Vector3f a, Vector3f c, float larg, int cor, float alfa) {
        Vector3f lado = new Vector3f(c).add(new Vector3f(a).mul(-1)).cross(a);
        if (lado.lengthSquared() < 1.0e-6f) return;
        lado.normalize().mul(larg);
        for (int k = 0; k < 4; k++) {
            Vector3f p = new Vector3f(k < 2 ? a : c).add(new Vector3f(lado).mul(k == 1 || k == 2 ? 1 : -1));
            b.vertex(m, p.x, p.y, p.z).color(cor >> 16 & 255, cor >> 8 & 255, cor & 255,
                    (int) (Math.min(1, alfa) * 255)).next();
        }
    }

    /** Anel quadrado que se abre; o plano encara a câmera, um pouco inclinado. */
    private static void onda(BufferBuilder b, Matrix4f m, Vector3f c, float r, int cor, float alfa, int i) {
        Vector3f eixo = new Vector3f(c).normalize();
        Vector3f ref = Math.abs(eixo.y) < 0.9f ? new Vector3f(0, 1, 0) : new Vector3f(1, 0, 0);
        Vector3f u = new Vector3f(eixo).cross(ref).normalize();
        Vector3f w = new Vector3f(eixo).cross(u);
        // inclina o anel para parecer um disco no espaço
        w.add(new Vector3f(eixo).mul(i == 1 ? -2.4f : 2.4f)).normalize(); // quase deitado
        for (int lado = 0; lado < 4; lado++) {
            int ax = lado == 0 || lado == 3 ? -1 : 1, ay = lado < 2 ? -1 : 1;
            int bx = lado < 2 ? 1 : -1, by = lado == 1 || lado == 2 ? 1 : -1;
            float[][] v = {{ax, ay, 0.86f, 0}, {ax, ay, 1, alfa}, {bx, by, 1, alfa}, {bx, by, 0.86f, 0}};
            for (float[] p : v) {
                float x = p[0] * r * p[2], y = p[1] * r * p[2];
                b.vertex(m, c.x + u.x * x + w.x * y, c.y + u.y * x + w.y * y, c.z + u.z * x + w.z * y)
                        .color(cor >> 16 & 255, cor >> 8 & 255, cor & 255, (int) (p[3] * 255)).next();
            }
        }
    }

    /** Clarão quadrado. */
    static void clarao(BufferBuilder b, Matrix4f m, Vector3f c, float r, float forca) {
        if (forca <= 0) return;
        Vector3f[] cantos = Aura.cantos(c, r, 0.6f, 0.6f, 0);
        Aura.fora(b, m, c, cantos, 0xFF9A30, forca);
        // camadas transparentes: o miolo fica branco sem parecer uma caixa
        for (int i = 1; i <= 5; i++)
            bloco(b, m, c, r * i * 0.13f, 0.6f + i * 0.5f, 0xFFF0C0, Math.min(1, forca) * 0.3f);
    }

    /** Meteoro em cubo com cauda, caindo de "de" na direção "dir". */
    static void meteoro(BufferBuilder b, Matrix4f m, Vector3f de, Vector3f dir, float r) {
        for (int g = 7; g >= 1; g--) {
            Vector3f p = new Vector3f(dir).mul(-g * r * 1.3f).add(de);
            bloco(b, m, p, r * (1 - g * 0.11f), g, g < 3 ? 0xFFB020 : 0xE0400E, 0.7f - g * 0.085f);
        }
        bloco(b, m, de, r, 0.7f, 0x3A2418, 1);
    }

    static void bloco(BufferBuilder b, Matrix4f m, Vector3f c, float r, float giro, int cor, float alfa) {
        if (alfa <= 0 || c.lengthSquared() < r * r * 4) return; // em cima da câmera
        boolean fogo = (cor >> 16 & 255) > 0xC0 && (cor & 255) < 0x40 || cor == 0xFFF0C0;
        for (int face = 0; face < 6; face++) {
            int eixo = face / 2, sinal = face % 2 * 2 - 1;
            Vector3f n = new Vector3f();
            n.setComponent(eixo, sinal);
            n.rotateY(giro).rotateX(giro * 0.7f);
            if (n.dot(c) + r >= 0) continue;
            float luz = fogo ? 0.8f + 0.04f * face : 0.3f + 0.14f * face;
            for (int k = 0; k < 4; k++) {
                Vector3f v = new Vector3f();
                v.setComponent(eixo, sinal);
                v.setComponent((eixo + 1) % 3, k == 1 || k == 2 ? 1 : -1);
                v.setComponent((eixo + 2) % 3, k / 2 == 1 ? 1 : -1);
                v.rotateY(giro).rotateX(giro * 0.7f).mul(r).add(c);
                b.vertex(m, v.x, v.y, v.z).color((int) ((cor >> 16 & 255) * luz), (int) ((cor >> 8 & 255) * luz),
                        (int) ((cor & 255) * luz), (int) (alfa * 255)).next();
            }
        }
    }

    private static float sorte(int n) {
        int h = n * 374761393;
        h = (h ^ (h >>> 13)) * 1103515245;
        return ((h ^ (h >>> 16)) & 0xFFFF) / 65535f;
    }
}
