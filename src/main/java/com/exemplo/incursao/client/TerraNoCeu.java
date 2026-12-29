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

    private static final Vector3f ultimo = new Vector3f(0, 65, -76);
    private static float ultimoRaio = 30;
    private static final Vector3f ultimaLua = new Vector3f(); // zero = nenhuma desenhada

    /** Onde a outra Terra foi desenhada no último quadro. */
    static Vector3f centro() { return new Vector3f(ultimo); }

    static void desenhar(WorldRenderContext ctx, float progresso, boolean minha) {
        boolean explodiu = !minha && Colisao.vitoria >= 0; // a inimiga foi destruída
        if (progresso < 0) suave = 0;
        if (progresso < 0 && !explodiu) ultimaLua.zero();
        if (progresso < 0 && !explodiu) return;
        suave += (progresso - suave) * 0.02f; // cresce sem dar saltos
        float dano = minha ? 0 : suave * (1 + 3 * Math.max(0, Math.min(1, Colisao.choque / (float) Colisao.QUEBRA)));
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
        // a face do planeta vai se alinhando, virada para baixo
        float giro = (float) Math.IEEEremainder(t * 0.0006f, Math.PI * 2) * (1 - fim);
        // a nossa Terra brilha azul; a inimiga, vermelha e cada vez mais forte
        boolean propria = minha && i == 0; // só a principal pode ser a Terra de quem olha
        int aura = propria ? 0x3FA0FF : 0xFF2A1A;
        float forca = propria ? 0.7f : Math.min(1, 0.15f + suave) * (0.92f + 0.08f * (float) Math.sin(t * 0.15f));
        verm = propria ? 0 : 0.5f * suave;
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
            float a = -t / 1200 * 6.2832f;
            Vector3f lua = new Vector3f((float) Math.cos(a) * 1.7f, (float) Math.sin(a) * 0.5f, (float) Math.sin(a)).mul(raio).add(centro);
            boolean atras = lua.lengthSquared() > centro.lengthSquared();
            if (!minha && i == 0 && atras) Colisao.bloco(b, m, lua, raio * 0.14f, 0.6f, 0xA2A2A8, 1);
            cubo(b, m, centro, raio * 0.8f, giro, false, propria ? 0 : dano, propria);
            cubo(b, m, centro, raio * 0.84f, giro * 1.7f, true, propria ? 0 : dano, propria);
            Aura.borda(b, m, centro, cantos, aura, forca * 0.85f);
            if (!minha && i == 0 && !atras) Colisao.bloco(b, m, lua, raio * 0.14f, 0.6f, 0xA2A2A8, 1);
            if (!propria && e == 0) destrocos(b, m, centro, raio, t);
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

    private static final int N = 64; // blocos por lado de cada face
    private static final boolean[] PRONTO = new boolean[6 * N * N];
    private static final float[] H = new float[6 * N * N], NU = new float[6 * N * N], FE = new float[6 * N * N];

    private static void cubo(BufferBuilder b, Matrix4f m, Vector3f c, float r, float giro,
                             boolean nuvens, float dano, boolean minha) {
        Vector3f p = new Vector3f(), n = new Vector3f();
        for (int face = 0; face < 6; face++) {
            int eixo = face / 2, lado = face % 2 * 2 - 1;
            n.zero().setComponent(eixo, lado).rotateY(giro).rotateX(0.45f * (1 - fim)).rotateZ(0.35f * (1 - fim));
            if (p.set(n).mul(r).add(c).dot(n) >= 0) continue; // face escondida
            float luz = Math.max(0.8f * fim, 0.3f + 0.7f * Math.max(0, n.dot(SOL)));
            for (int i = 0; i < N; i++) for (int j = 0; j < N; j++) {
                p.setComponent(eixo, lado);
                p.setComponent((eixo + 1) % 3, (i + 0.5f) * 2 / N - 1);
                p.setComponent((eixo + 2) % 3, (j + 0.5f) * 2 / N - 1);
                float grao = 0.9f + 0.2f * hash(i, j, face);
                int k0 = (face * N + i) * N + j;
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
                    p.rotateY(giro).rotateX(0.45f * (1 - fim)).rotateZ(0.35f * (1 - fim)).mul(r).add(c);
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
