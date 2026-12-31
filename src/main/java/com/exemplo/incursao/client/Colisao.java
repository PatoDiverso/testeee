package com.exemplo.incursao.client;

import net.minecraft.client.render.BufferBuilder;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/** Colisão e destruição dentro do próprio mundo, sem tomar a câmera: as Terras se partem em blocos. */
public final class Colisao {
    static final int QUEBRA = com.exemplo.incursao.Lua.QUEBRA_TERRA;          // tick em que as Terras se partem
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
    private static final List<float[]> PEDACOS_CACHE = new ArrayList<>();
    private static final Vector3f TMP_N = new Vector3f();
    private static final Vector3f TMP_V = new Vector3f();
    private static final Vector3f TMP_C = new Vector3f();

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
        List<float[]> pedacos = PEDACOS_CACHE;
        pedacos.clear();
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
        // núcleo derretido com halo incandescente, encolhendo enquanto o planeta se abre
        float nucleo = r * 0.62f * Math.max(0, 1 - t / 280f);
        if (nucleo > 0) {
            clarao(b, m, c, nucleo * 2.2f, Math.min(1f, (1 - t / 280f) * 1.1f) * opac);
            pedacos.add(new float[]{c.x, c.y, c.z, nucleo * 0.85f, 0xFFB830, t * 0.045f, 0.95f});
            pedacos.add(new float[]{c.x, c.y, c.z, nucleo * 1.12f, 0xFF4A10, -t * 0.03f, 0.35f});
        }
        // feixes luminosos rompendo a crosta nos primeiros momentos da explosão
        if (t > 0 && t < 110) {
            float f = 1f - t / 110f;
            int raios = 8;
            Vector3f eixo = new Vector3f(c).normalize();
            Vector3f ref = Math.abs(eixo.y) < 0.9f ? new Vector3f(0, 1, 0) : new Vector3f(1, 0, 0);
            Vector3f u = new Vector3f(eixo).cross(ref).normalize();
            Vector3f w = new Vector3f(eixo).cross(u).normalize();
            for (int i = 0; i < raios; i++) {
                double ang = i * Math.PI * 2.0 / raios + sorte(i + tipo * 17) * 0.4;
                float comp = r * (1.2f + (t / 110f) * 3.4f) * (0.75f + 0.5f * sorte(i * 3));
                Vector3f ponta = new Vector3f(c)
                        .add(new Vector3f(u).mul((float) Math.cos(ang) * comp))
                        .add(new Vector3f(w).mul((float) Math.sin(ang) * comp));
                fita(b, m, c, ponta, r * 0.14f * f, 0xFF7A20, f * 0.45f * opac);
                fita(b, m, c, ponta, r * 0.05f * f, 0xFFF4D0, f * 0.9f * opac);
            }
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
            pedacos.add(new float[]{d.x, d.y, d.z, r * 0.015f * (1 - idade * 0.6f),
                    idade < 0.25f ? 0xFFF0C0 : idade < 0.6f ? 0xFFB020 : 0xE03A10, s * 3 + i, 1 - idade});
        }
        // sem teste de profundidade: os mais distantes primeiro
        pedacos.sort((a, d) -> Float.compare(d[0] * d[0] + d[1] * d[1] + d[2] * d[2], a[0] * a[0] + a[1] * a[1] + a[2] * a[2]));
        for (float[] q : pedacos)
            bloco(b, m, TMP_C.set(q[0], q[1], q[2]), q[3], q[5], (int) q[4], q[6] * opac);
        // explosões menores estourando no meio dos destroços
        for (int i = 0; i < 16; i++) {
            int id = i * 101 + tipo * 1009;
            float idade = t - 15 - sorte(id) * 230;
            if (idade < 0 || idade > 32) continue;
            Vector3f d = new Vector3f(sorte(id + 1) - 0.5f, sorte(id + 2) - 0.5f, sorte(id + 3) - 0.5f)
                    .normalize().mul(r * (0.8f + Math.min(t, 600) / 150f)).add(c);
            clarao(b, m, d, r * (0.14f + idade / 85), (1 - idade / 32) * opac);
        }
    }

    /** Explosão cinematográfica no ponto de contato: núcleo solar, feixes radiais e ondas circulares suaves. */
    static void explosao(BufferBuilder b, Matrix4f m, Vector3f c, float r, float t) {
        if (t < 0) return;
        float bola = t / 120f;
        if (bola < 1f) {
            float cresc = (float) Math.sqrt(bola);
            float desvanece = 1f - bola;
            // Aura quente envolvente e bola de fogo esférica/radial em camadas
            discoSuave(b, m, c, r * (0.4f + cresc * 2.2f), 0xFF4210, 0.24f * desvanece);
            discoSuave(b, m, c, r * (0.3f + cresc * 1.45f), 0xFF9620, 0.42f * desvanece);
            discoSuave(b, m, c, r * (0.2f + cresc * 0.85f), 0xFFF2C8, 0.72f * desvanece);
            // Miolo sólido sutil com cubos de magma girando dentro da explosão
            for (int i = 0; i < 3; i++)
                bloco(b, m, c, r * (0.16f + cresc * 0.72f) * (1 - i * 0.22f),
                        i + t * 0.025f * (i % 2 * 2 - 1),
                        i == 0 ? 0xD83008 : i == 1 ? 0xFF8A18 : 0xFFE070, 0.26f * desvanece);
        }
        // Clarão estelar intenso no instante do impacto
        clarao(b, m, c, r * (0.55f + Math.min(1, t / 30f) * 1.15f), 1f - t / 135f);

        // 4 ondas de choque circulares suaves e inclinadas se expandindo em tempos escalonados
        int[] cores = { 0xFFF0C0, 0x60D8FF, 0xFF9040, 0xFF4020 };
        for (int i = 0; i < 4; i++) {
            float idade = t - i * 14f;
            if (idade < 0 || idade > 110f) continue;
            float f = idade / 110f;
            float raio = r * (0.35f + 4.0f * (float) Math.sqrt(f));
            float larg = r * (0.28f - 0.12f * f);
            float alfa = (1f - f) * (i == 0 ? 0.95f : i == 1 ? 0.75f : 0.6f);
            onda(b, m, c, raio, larg, cores[i], alfa, i);
        }
    }

    /** Relâmpagos em degraus saltando de uma Terra para a outra antes do impacto. */
    static void raios(BufferBuilder b, Matrix4f m, Vector3f de, Vector3f ate, float espalha, float t, float forca) {
        int quadro = (int) (t / 3); // cada raio muda de forma algumas vezes por segundo
        for (int i = 0; i < 5; i++) {
            Vector3f antes = null;
            for (int k = 0; k <= 10; k++) {
                int id = quadro * 977 + i * 83 + k * 7;
                float meio = (float) Math.sin(Math.PI * k / 10);
                Vector3f p = new Vector3f(ate).add(new Vector3f(de).mul(-1)).mul(k / 10f).add(de)
                        .add(new Vector3f((sorte(id) - 0.5f) * 0.28f * meio, (i - 2f) * 0.26f + (sorte(id + 1) - 0.5f) * 0.38f * meio,
                                (sorte(id + 2) - 0.5f) * 0.28f * meio).mul(espalha));
                if (antes != null) {
                    fita(b, m, antes, p, espalha * 0.048f, 0xFF3820, forca * 0.28f);
                    fita(b, m, antes, p, espalha * 0.024f, 0xFF9040, forca * 0.55f);
                    fita(b, m, antes, p, espalha * 0.008f, 0xFFF8EC, forca);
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

    /** Onda de choque circular suave (48 segmentos) com bordas esfumaçadas em espaço 3D. */
    private static void onda(BufferBuilder b, Matrix4f m, Vector3f c, float r, float larg, int cor, float alfa, int i) {
        if (alfa <= 0.01f || r <= 0.05f) return;
        Vector3f eixo = new Vector3f(c).normalize();
        Vector3f ref = Math.abs(eixo.y) < 0.9f ? new Vector3f(0, 1, 0) : new Vector3f(1, 0, 0);
        Vector3f u = new Vector3f(eixo).cross(ref).normalize();
        Vector3f w = new Vector3f(eixo).cross(u).normalize();
        // Inclina cada anel em um plano diferente para criar um impacto espacial 3D
        float incl = i == 0 ? 1.8f : i == 1 ? -1.9f : i == 2 ? 0.55f : -0.8f;
        w.add(new Vector3f(eixo).mul(incl)).normalize();

        int seg = 48;
        int cr = cor >> 16 & 255, cg = cor >> 8 & 255, cb = cor & 255;
        int ca = (int) (Math.min(1f, alfa) * 255);
        float r0 = Math.max(0.01f, r - larg * 0.55f);
        float r2 = r + larg * 0.55f;
        for (int s = 0; s < seg; s++) {
            double a0 = s * Math.PI * 2.0 / seg;
            double a1 = (s + 1) * Math.PI * 2.0 / seg;
            float c0 = (float) Math.cos(a0), s0 = (float) Math.sin(a0);
            float c1 = (float) Math.cos(a1), s1 = (float) Math.sin(a1);
            // interno -> pico brilhante
            anelPt(b, m, c, u, w, c0, s0, r0, cr, cg, cb, 0);
            anelPt(b, m, c, u, w, c0, s0, r,  cr, cg, cb, ca);
            anelPt(b, m, c, u, w, c1, s1, r,  cr, cg, cb, ca);
            anelPt(b, m, c, u, w, c1, s1, r0, cr, cg, cb, 0);
            // pico brilhante -> externo
            anelPt(b, m, c, u, w, c0, s0, r,  cr, cg, cb, ca);
            anelPt(b, m, c, u, w, c0, s0, r2, cr, cg, cb, 0);
            anelPt(b, m, c, u, w, c1, s1, r2, cr, cg, cb, 0);
            anelPt(b, m, c, u, w, c1, s1, r,  cr, cg, cb, ca);
        }
    }

    private static void anelPt(BufferBuilder b, Matrix4f m, Vector3f c, Vector3f u, Vector3f w,
                               float cs, float sn, float r, int cr, int cg, int cb, int ca) {
        b.vertex(m,
                c.x + (u.x * cs + w.x * sn) * r,
                c.y + (u.y * cs + w.y * sn) * r,
                c.z + (u.z * cs + w.z * sn) * r)
                .color(cr, cg, cb, ca).next();
    }

    /** Disco radial suave encarando a câmera (para clarões, halos e núcleo de explosão). */
    private static void discoSuave(BufferBuilder b, Matrix4f m, Vector3f c, float r, int cor, float alfa) {
        if (alfa <= 0.01f || r <= 0.05f || c.lengthSquared() < 1e-4f) return;
        Vector3f eixo = new Vector3f(c).normalize();
        Vector3f ref = Math.abs(eixo.y) < 0.9f ? new Vector3f(0, 1, 0) : new Vector3f(1, 0, 0);
        Vector3f u = new Vector3f(eixo).cross(ref).normalize();
        Vector3f w = new Vector3f(eixo).cross(u).normalize();
        int seg = 24;
        int cr = cor >> 16 & 255, cg = cor >> 8 & 255, cb = cor & 255;
        int ca = (int) (Math.min(1f, alfa) * 255);
        for (int i = 0; i < seg; i++) {
            double a0 = i * Math.PI * 2.0 / seg;
            double a1 = (i + 1) * Math.PI * 2.0 / seg;
            b.vertex(m, c.x, c.y, c.z).color(cr, cg, cb, ca).next();
            anelPt(b, m, c, u, w, (float) Math.cos(a0), (float) Math.sin(a0), r, cr, cg, cb, 0);
            anelPt(b, m, c, u, w, (float) Math.cos(a1), (float) Math.sin(a1), r, cr, cg, cb, 0);
            b.vertex(m, c.x, c.y, c.z).color(cr, cg, cb, ca).next();
        }
    }

    /** Clarão radial estelar suave (sem parecer uma caixa). */
    static void clarao(BufferBuilder b, Matrix4f m, Vector3f c, float r, float forca) {
        if (forca <= 0 || c.lengthSquared() < 1e-4f) return;
        float f = Math.min(1f, forca);
        discoSuave(b, m, c, r * 1.45f, 0xFF6A20, 0.28f * f);
        discoSuave(b, m, c, r * 0.9f, 0xFFC050, 0.52f * f);
        discoSuave(b, m, c, r * 0.48f, 0xFFF8E0, 0.92f * f);

        // Raios em cruz tipo lens-flare suave
        Vector3f eixo = new Vector3f(c).normalize();
        Vector3f ref = Math.abs(eixo.y) < 0.9f ? new Vector3f(0, 1, 0) : new Vector3f(1, 0, 0);
        Vector3f u = new Vector3f(eixo).cross(ref).normalize();
        Vector3f w = new Vector3f(eixo).cross(u).normalize();
        for (int i = 0; i < 4; i++) {
            double ang = i * Math.PI / 4.0;
            Vector3f dir = new Vector3f(u).mul((float) Math.cos(ang)).add(new Vector3f(w).mul((float) Math.sin(ang)));
            float comp = r * (i % 2 == 0 ? 1.85f : 1.15f);
            float larg = r * (i % 2 == 0 ? 0.12f : 0.08f);
            Vector3f p1 = new Vector3f(c).add(new Vector3f(dir).mul(comp));
            Vector3f p2 = new Vector3f(c).sub(new Vector3f(dir).mul(comp));
            fita(b, m, p2, p1, larg, i % 2 == 0 ? 0xFFF4D0 : 0xFFB060, 0.55f * f);
        }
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
            Vector3f n = TMP_N.zero();
            n.setComponent(eixo, sinal);
            n.rotateY(giro).rotateX(giro * 0.7f);
            if (n.dot(c) + r >= 0) continue;
            float luz = fogo ? 0.8f + 0.04f * face : 0.3f + 0.14f * face;
            for (int k = 0; k < 4; k++) {
                Vector3f v = TMP_V.zero();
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
