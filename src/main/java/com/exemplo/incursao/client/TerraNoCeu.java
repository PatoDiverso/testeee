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
    private static double quadroAnterior = Double.NaN;

    private static final Vector3f ultimo = new Vector3f(0, 65, -76);
    private static float ultimoRaio = 30;
    private static final Vector3f ultimaLua = new Vector3f(); // zero = nenhuma desenhada

    /** Onde a outra Terra foi desenhada no último quadro. */
    static Vector3f centro() { return new Vector3f(ultimo); }

    static void desenhar(WorldRenderContext ctx, float progresso, boolean minha) {
        boolean explodiu = !minha && Colisao.vitoria >= 0; // a inimiga foi destruída
        // Interpolação por tempo do jogo: o planeta se aproxima no mesmo ritmo a 30 e a 144 FPS.
        double agora = ctx.world().getTime() + (double) ctx.tickDelta();
        if (progresso < 0) {
            quadroAnterior = Double.NaN;
            suave = 0;
            if (!explodiu) {
                ultimaLua.zero();
                return;
            }
        } else {
            double dt = agora - quadroAnterior;
            if (Double.isNaN(dt) || dt < -1 || dt > 100) suave = progresso;
            else suave += (progresso - suave) * (float) -Math.expm1(-0.062 * Math.max(0, dt));
            quadroAnterior = agora;
        }
        float dano = suave * (1 + 3 * Math.max(0, Math.min(1, Colisao.choque / (float) Colisao.QUEBRA)));
        float t = (ctx.world().getTime() % 240000) + ctx.tickDelta();
        Matrix4f m = ctx.matrixStack().peek().getPositionMatrix();
        // nos últimos 12% da contagem o planeta desce sobre o mundo
        float q = Math.max(0, Math.min(1, (suave - 0.87f) / 0.12f));
        fim = q * q * (3 - 2 * q);
        // durante o choque pré-quebra, a outra Terra desce e treme sobre o horizonte
        float avancoChoque = Colisao.choque >= 0 ? Math.min(1f, (Colisao.choque + ctx.tickDelta()) / Colisao.QUEBRA) : 0f;
        float elev = 0.62f + 0.24f * fim + 0.08f * avancoChoque;
        float prof = -0.78f * (1 - fim * 0.65f);
        Vector3f centro = new Vector3f(0, elev, prof).normalize().mul(100);
        float raio = 8 + 44 * suave; // a distância é a mesma vista de qualquer um dos lados
        raio += (78 - raio) * fim;
        // uma volta completa dividida entre as inimigas; com muitas, cada uma fica menor para caber no céu
        // sem incursão (ou na explosão) só existe a principal
        int inimigas = !explodiu && IncursaoClient.progresso < 0 ? 1 : IncursaoClient.terras - 1;
        if (explodiu && Feixe.atacou) inimigas = Math.min(2, inimigas); // as outras já caíram na guerra
        raio *= Math.min(1, 3f / Math.max(1, IncursaoClient.terras - 1));
        float e = Feixe.empurrao(); // empurrada: encolhe no mesmo lugar até sumir
        if (fim > 0 || avancoChoque > 0) {
            float amp = 0.55f * fim + 0.85f * avancoChoque;
            centro.x += (float) Math.sin(t * 2.1f) * amp;
            centro.y += (float) Math.cos(t * 1.7f) * amp * 0.4f;
        }

        RenderSystem.setShader(GameRenderer::getPositionColorProgram);
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        Tessellator tess = Tessellator.getInstance();
        BufferBuilder b = tess.getBuffer();
        b.begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR);

        if (!minha && !explodiu) ultimo.set(centro); // os raios partem daqui mesmo sem a principal

        // de trás para a frente: a principal (i = 0) é desenhada por último
        boolean alvoBeamAtualizado = false;
        for (int i = inimigas - 1; i >= 0; i--) {
            float volta = (float) (i * Math.PI * 2 / Math.max(1, IncursaoClient.terras - 1));
            Vector3f onde = new Vector3f(centro).rotateY(volta);
            if (explodiu && Feixe.morta(i)) continue;
            float queda = explodiu || minha && i == 0 ? -1 : Feixe.caiu(i, ctx.tickDelta());
            if (queda < 0) {
                if (!minha && !explodiu && (!alvoBeamAtualizado || i == 0)) {
                    ultimo.set(onde);
                    ultimoRaio = raio * 0.8f;
                    alvoBeamAtualizado = true;
                }
                planeta(ctx, b, m, onde, raio, volta, i, t, e, dano, minha, explodiu);
            } else if (queda < 300) {
                Colisao.estilhacos(b, m, onde, raio * 0.8f, queda, 1, new Vector3f(0, -1, 0), Colisao.some(queda, 300));
                Colisao.explosao(b, m, new Vector3f(onde).mul(0.88f), raio * 0.5f, queda);
                if (i == 0) luaSeParte(b, m, raio * 0.8f, queda, 300);
            }
        }
        // guerra: todas as inteiras disparam umas nas outras
        if (Feixe.guerra() >= 0 && !explodiu)
            for (int i = 0; i < inimigas; i++)
                for (int j = i + 1; j < inimigas; j++)
                    if (Feixe.caiu(i, 0) < 0 && Feixe.caiu(j, 0) < 0) {
                        float passo = (float) (Math.PI * 2 / (IncursaoClient.terras - 1));
                        Colisao.raios(b, m, new Vector3f(centro).rotateY(i * passo).mul(0.9f),
                                new Vector3f(centro).rotateY(j * passo).mul(0.9f), 9, t + i * 13 + j * 7, 0.7f);
                    }

        // chuva de meteoros durante a colisão
        if (Colisao.choque >= 0 && Colisao.choque < 440) {
            Vector3f queda = new Vector3f(-0.45f, -1, 0.2f).normalize();
            for (int i = 0; i < 26; i++) {
                float k = ((Colisao.choque + ctx.tickDelta()) / (45f + i % 7 * 6) + hash(i, 9, 1)) % 1f;
                Vector3f de = new Vector3f((hash(i, 2, 7) - 0.5f) * 180, 75, (hash(i, 8, 3) - 0.5f) * 180)
                        .add(new Vector3f(queda).mul(k * 80));
                Colisao.meteoro(b, m, de, queda, 0.6f + hash(i, 4, 4) * 1.1f);
            }
        }
        tess.draw();
        RenderSystem.disableBlend();
        RenderSystem.enableCull();
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
    }

    private static void planeta(WorldRenderContext ctx, BufferBuilder b, Matrix4f m, Vector3f centro, float raio,
                                float volta, int i, float t, float e, float dano, boolean minha, boolean explodiu) {
        if (!minha) raio *= Math.max(0.001f, IncursaoClient.nasce(ctx.tickDelta()));
        raio *= Math.max(0.001f, 1 - e);
        // Ângulo periódico sem salto em +/- pi. A inclinação converge para zero no impacto.
        float giro = (float) (Math.IEEEremainder(ctx.world().getTime() + (double) ctx.tickDelta(), 10472)
                * (Math.PI * 2 / 10472)) + i * 1.37f;
        // a nossa Terra brilha azul; a inimiga, vermelha e cada vez mais forte
        boolean propria = minha && i == 0; // só a principal pode ser a Terra de quem olha
        int aura = propria ? 0x5BCCFF : mistura(0xED785D, 0xFF3214, suave);
        float forca = propria ? 0.7f : Math.min(1, 0.15f + suave) * (0.92f + 0.08f * (float) Math.sin(t * 0.15f));
        Vector3f[] cantos = Aura.cantos(centro, raio * 0.8f, giro, 0.45f * (1 - fim), 0.35f * (1 - fim));
        if (!explodiu && Colisao.choque < Colisao.QUEBRA) Aura.fora(b, m, centro, cantos, aura, forca);
        float quebra = Colisao.choque - Colisao.QUEBRA + ctx.tickDelta();
        if (explodiu) {
            Vector3f onde = new Vector3f(ultimo).rotateY(volta); // onde estava no último quadro
            Colisao.estilhacos(b, m, onde, ultimoRaio, Colisao.vitoria + ctx.tickDelta(), 1, new Vector3f(0, -1, 0),
                    Colisao.some(Colisao.vitoria + ctx.tickDelta(), 600));
            Colisao.explosao(b, m, new Vector3f(onde).mul(0.88f), ultimoRaio * 0.58f, Colisao.vitoria + ctx.tickDelta());
            if (i == 0) luaSeParte(b, m, ultimoRaio, Colisao.vitoria + ctx.tickDelta(), 600);
        } else if (Colisao.choque >= 0 && quebra >= 0) {
            // o céu se parte em blocos no local real da colisão (sem estourar dentro da câmera)
            if (quebra < 420) {
                Vector3f pontoImpacto = new Vector3f(centro).mul(0.72f);
                Colisao.estilhacos(b, m, centro, raio * 0.8f, quebra * 0.65f, 1, new Vector3f(0, -1, 0), Colisao.some(quebra, 420));
                Colisao.explosao(b, m, pontoImpacto, raio * 0.45f, quebra);
                if (!minha && i == 0) luaSeParte(b, m, raio * 0.8f, quebra, 420);
            }
        } else {
            float a = -(t % 1200) / 1200 * 6.2831855f;
            Vector3f lua = new Vector3f((float) Math.cos(a) * 1.7f, (float) Math.sin(a) * 0.5f, (float) Math.sin(a)).mul(raio).add(centro);
            boolean atras = lua.lengthSquared() > centro.lengthSquared();
            if (!minha && i == 0 && atras) cubo(b, m, lua, raio * 0.14f, 0.6f, Camada.LUA, 0, false);
            if (!propria && e == 0) destrocos(b, m, centro, raio, t, true);
            cubo(b, m, centro, raio * 0.8f, giro, Camada.SOLO, propria ? 0 : dano, propria);
            cubo(b, m, centro, raio * 0.84f, giro + 0.08f * (float) Math.sin((t % 2000) * (Math.PI / 1000)), Camada.NUVENS, propria ? 0 : dano, propria);
            Aura.borda(b, m, centro, cantos, aura, forca * 0.85f);
            if (!minha && i == 0 && !atras) cubo(b, m, lua, raio * 0.14f, 0.6f, Camada.LUA, 0, false);
            if (!propria && e == 0) destrocos(b, m, centro, raio, t, false);
            if (!minha && i == 0) { ultimo.set(centro); ultimoRaio = raio * 0.8f; ultimaLua.set(lua); }
        }

        // raios descendo diretamente da face inferior do planeta em colisão até o horizonte
        if (Colisao.choque >= 0 && Colisao.choque < Colisao.QUEBRA) {
            float forcaRaios = Math.min(1f, Colisao.choque / 50f);
            for (int k = -1; k <= 1; k += 2) {
                Vector3f origem = new Vector3f(centro).add(k * raio * 0.25f, -raio * 0.35f, 0);
                Vector3f destino = new Vector3f(k * 68f, 4f, -62f).rotateY(volta);
                Colisao.raios(b, m, origem, destino, 18f, Colisao.choque + k * 5 + i, forcaRaios);
            }
        }
        if (!minha && !explodiu) IncursaoClient.fenda(b, m, centro, 16, ctx.tickDelta());
    }

    private static void luaSeParte(BufferBuilder b, Matrix4f m, float raioTerra, float t, float fim) {
        if (ultimaLua.lengthSquared() == 0 || t >= fim) return;
        Colisao.estilhacos(b, m, ultimaLua, raioTerra * 0.175f, t, 2, new Vector3f(0, -1, 0), Colisao.some(t, fim));
    }

    private enum Camada { SOLO, NUVENS, LUA }

    private static final int N = 64;
    private static final int CELULAS = 6 * N * N;
    private static final boolean[] PRONTO = new boolean[CELULAS];
    private static final float[] H = new float[CELULAS], NU = new float[CELULAS],
            FE = new float[CELULAS], SORTE = new float[CELULAS];
    private static final int[] MAPA = new int[CELULAS];

    private static float limitar(float f) {
        return Math.max(0, Math.min(1, f));
    }

    private static int mistura(int a, int b, float f) {
        int k = (int) (256 * limitar(f)), j = 256 - k;
        int rb = ((a & 0xFF00FF) * j + (b & 0xFF00FF) * k) >>> 8;
        int g = ((a & 0x00FF00) * j + (b & 0x00FF00) * k) >>> 8;
        return (rb & 0xFF00FF) | (g & 0x00FF00);
    }

    // O ruído é amostrado em 3D para que as costas atravessem as arestas sem cortes.
    private static void cartografar(int id, int face, int i, int j, Vector3f p) {
        int eixo = face / 2;
        p.setComponent(eixo, face % 2 * 2 - 1);
        p.setComponent((eixo + 1) % 3, (i + 0.5f) * 2 / N - 1);
        p.setComponent((eixo + 2) % 3, (j + 0.5f) * 2 / N - 1);
        float h = H[id] = fbm(p.x * 1.8f + 4, p.y * 1.8f, p.z * 1.8f);
        NU[id] = fbm(p.x * 3 + 9, p.y * 6, p.z * 3);
        FE[id] = Math.abs(fbm(p.x * 3 - 7, p.y * 3, p.z * 3 + 3) - 0.5f);
        SORTE[id] = hash(i, j, face);
        float latitude = Math.abs(p.y) / (float) Math.sqrt(p.lengthSquared());
        int cor = h < 0.36f ? 0x143460 : h < 0.44f ? 0x185794 : h < 0.47f ? 0x208BAF
                : h < 0.485f ? 0x52C2C2 : h < 0.50f ? 0xEAC786
                : h < 0.555f ? 0x81AD50 : h < 0.635f ? 0x377853
                : h < 0.675f ? 0x546651 : h < 0.72f ? 0x978A7D : 0xE7F1FF;
        float gelo = latitude + 0.28f * (h - 0.5f);
        MAPA[id] = gelo > 0.92f ? 0xF0F9FF : gelo > 0.89f ? 0xA3D8E4 : cor;
        PRONTO[id] = true;
    }

    private static void cubo(BufferBuilder b, Matrix4f m, Vector3f c, float r, float giro,
                             Camada camada, float dano, boolean minha) {
        boolean lua = camada == Camada.LUA;
        int passo = lua ? 4 : 1;
        float escala = 2f * passo / N;
        float calor = minha || lua ? 0 : limitar(dano);
        float largura = 0.022f * Math.min(dano, 1) + 0.018f * Math.max(0, dano - 1);
        Vector3f p = new Vector3f(), n = new Vector3f(), u = new Vector3f(), v = new Vector3f();
        for (int face = 0; face < 6; face++) {
            int eixo = face / 2, lado = face % 2 * 2 - 1;
            float rx = lua ? 0.42f : 0.45f * (1 - fim), rz = lua ? 0 : 0.35f * (1 - fim);
            n.zero().setComponent(eixo, lado).rotateY(giro).rotateX(rx).rotateZ(rz);
            if (c.dot(n) + r >= 0) continue;
            // Base da face: três rotações de vetores por face em vez de quatro por pixel.
            u.zero().setComponent((eixo + 1) % 3, 1).rotateY(giro).rotateX(rx).rotateZ(rz);
            v.zero().setComponent((eixo + 2) % 3, 1).rotateY(giro).rotateX(rx).rotateZ(rz);
            float sol = n.dot(SOL), solU = u.dot(SOL), solV = v.dot(SOL);
            float dx = u.x * escala * r, dy = u.y * escala * r, dz = u.z * escala * r;
            float ex = v.x * escala * r, ey = v.y * escala * r, ez = v.z * escala * r;
            for (int i = 0; i < N; i += passo) for (int j = 0; j < N; j += passo) {
                int id = (face * N + i) * N + j;
                if (!PRONTO[id]) cartografar(id, face, i, j, p);
                float a = i * (2f / N) - 1, d = j * (2f / N) - 1;
                float luz = limitar(0.22f + sol * 0.88f + (a * solU + d * solV) * 0.55f);
                float brilho = (0.32f + 0.68f * luz) * (0.92f + 0.15f * SORTE[id]);
                float alfa = 1;
                int cor;
                if (lua) {
                    cor = H[id] < 0.4f ? 0x777989 : H[id] < 0.49f ? 0xADACB7 : 0xE0DCD2;
                } else if (camada == Camada.NUVENS) {
                    if (NU[id] < 0.535f) continue;
                    alfa = (0.18f + 0.58f * limitar((NU[id] - 0.535f) * 6)) * (1 - 0.6f * calor);
                    cor = mistura(0xEDF8FF, 0xFFAB81, calor);
                    brilho = 0.32f + brilho * 0.68f;
                } else {
                    cor = mistura(MAPA[id], 0x962C29, calor * calor * 0.38f);
                    // As cidades apagam aos poucos. Só as regiões habitáveis têm pontos de luz.
                    if (H[id] >= 0.50f && H[id] < 0.59f && SORTE[id] > 0.94f + 0.06f * calor
                            && luz < 0.35f && MAPA[id] != 0xF0F9FF && MAPA[id] != 0xA3D8E4) {
                        float noite = 1 - luz / 0.35f;
                        cor = mistura(cor, 0xFFCF78, noite);
                        brilho += (1 - brilho) * noite;
                    }
                    if (largura > 0 && FE[id] < largura * 2) {
                        // Borda carbonizada, lava laranja e um núcleo incandescente sem sombra.
                        float calorLocal = 2 - FE[id] / largura;
                        cor = calorLocal <= 1 ? mistura(cor, 0xF24717, calorLocal)
                                : mistura(0xF24717, 0xFFE18A, calorLocal - 1);
                        brilho += (1 - brilho) * limitar(calorLocal);
                    }
                }
                float x = c.x + r * (n.x + a * u.x + d * v.x);
                float y = c.y + r * (n.y + a * u.y + d * v.y);
                float z = c.z + r * (n.z + a * u.z + d * v.z);
                brilho = Math.min(1, brilho);
                ponto(b, m, x, y, z, cor, brilho, alfa);
                ponto(b, m, x + dx, y + dy, z + dz, cor, brilho, alfa);
                ponto(b, m, x + dx + ex, y + dy + ey, z + dz + ez, cor, brilho, alfa);
                ponto(b, m, x + ex, y + ey, z + ez, cor, brilho, alfa);
            }
        }
    }

    /** Órbita inclinada. A metade distante é ocultada pela superfície do planeta. */
    private static void destrocos(BufferBuilder b, Matrix4f m, Vector3f c, float r, float t, boolean atras) {
        int total = (int) (Math.max(0, suave - 0.5f) * 176);
        if (total == 0) return;
        Vector3f p = new Vector3f();
        Vector3f normal = new Vector3f(c).normalize();
        Vector3f u = new Vector3f(normal).cross(new Vector3f(0, 1, 0)).normalize();
        Vector3f v = new Vector3f(normal).cross(u);
        for (int i = 0; i < total; i++) {
            float ang = (hash(i, 1, 2) + (t % 3000) / 3000) * 6.2831855f;
            float profundidade = (float) Math.sin(ang);
            if ((profundidade > 0) != atras) continue;
            float fase = (hash(i, 3, 4) + (t % 1250) / 1250) % 1f;
            float dist = r * (1.12f + fase * 0.56f);
            float x = (float) Math.cos(ang) * dist;
            float y = (0.62f * profundidade + 0.16f * (hash(i, 8, 5) - 0.5f)) * dist;
            float z = 0.58f * profundidade * dist;
            p.set(c.x + u.x * x + v.x * y + normal.x * z,
                  c.y + u.y * x + v.y * y + normal.y * z,
                  c.z + u.z * x + v.z * y + normal.z * z);
            float tam = r * (0.004f + hash(i, 5, 6) * 0.011f);
            float alfa = limitar(8 * Math.min(fase, 1 - fase));
            Colisao.bloco(b, m, p, tam, ang * 3 + i, i % 5 == 0 ? 0xFF882A : 0x80645E, alfa);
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
        for (int o = 0; o < 4; o++) {
            soma += ruido(x, y, z) * peso;
            x *= 2.03f; y *= 2.03f; z *= 2.03f;
            peso *= 0.5f;
        }
        return soma / 0.94f;
    }
}
