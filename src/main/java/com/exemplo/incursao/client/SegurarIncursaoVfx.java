package com.exemplo.incursao.client;

import com.exemplo.incursao.Aneis;
import com.exemplo.incursao.AneisPoderes;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.Tessellator;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.VertexFormat;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.client.render.model.json.ModelTransformationMode;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.RotationAxis;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * VFX cinematográfico do "Segurar Incursão" inspirado na foto de referência:
 * - Anéis/bolhas cósmicas gigantes se interceptando no céu (azul/ciano + halo dourado/pêssego + núcleo branco)
 * - Onda de choque horizontal brilhante no horizonte
 * - 10 modelos 3D reais do item dez_aneis orbitando e canalizando energia
 * - Fragmentos/estilhaços carmesim flutuando para cima no céu escuro
 */
public final class SegurarIncursaoVfx {
    private static final ItemStack MODELO_ANEL = new ItemStack(AneisPoderes.DEZ_ANEIS);
    private static final int AZUL_COSMICO = 0x2F8CFF;
    private static final int CIANO_BRILHO = 0x70E4FF;
    private static final int PESSEGO_OURO = 0xFFB870;
    private static final int BRANCO_QUENTE = 0xFFF8F0;
    private static final int CARMESIM = 0xE63B4D;

    private static final class EstadoSegurar {
        final UUID jogador;
        int tempo;
        Vec3d direcaoInicial;
        UUID magneto;

        EstadoSegurar(UUID jogador, int tempo, Vec3d dir) {
            this.jogador = jogador;
            this.tempo = tempo;
            this.direcaoInicial = dir;
        }
    }

    private static final Map<UUID, EstadoSegurar> segurando = new HashMap<>();

    public static boolean estaSegurando(UUID uuid) {
        return segurando.containsKey(uuid);
    }

    static void registrar() {
        ClientPlayNetworking.registerGlobalReceiver(Aneis.SEGURAR_ESTADO, (client, handler, buf, sender) -> {
            UUID id = buf.readUuid();
            boolean ativo = buf.readBoolean();
            int tempo = buf.readInt();
            UUID magneto = buf.readBoolean() ? buf.readUuid() : null;
            client.execute(() -> {
                if (ativo) {
                    EstadoSegurar e = segurando.get(id);
                    if (e == null) {
                        Vec3d dir = new Vec3d(0, 0, -1);
                        if (client.world != null) {
                            PlayerEntity p = client.world.getPlayerByUuid(id);
                            if (p != null) {
                                Vec3d d = p.getRotationVec(1f);
                                Vec3d horiz = new Vec3d(d.x, 0, d.z);
                                if (horiz.lengthSquared() > 1e-4) dir = horiz.normalize();
                            }
                        }
                        segurando.put(id, new EstadoSegurar(id, tempo, dir));
                    } else {
                        e.tempo = tempo;
                    }
                } else {
                    segurando.remove(id);
                }
                EstadoSegurar atual = segurando.get(id);
                if (atual != null) atual.magneto = magneto;
            });
        });
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.isPaused() || client.world == null) return;
            for (EstadoSegurar e : segurando.values()) e.tempo++;
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> segurando.clear());
        WorldRenderEvents.AFTER_ENTITIES.register(SegurarIncursaoVfx::renderizar);
    }

    private static void renderizar(WorldRenderContext ctx) {
        if (segurando.isEmpty() || ctx.world() == null) return;
        MinecraftClient client = MinecraftClient.getInstance();
        MatrixStack m = ctx.matrixStack();
        VertexConsumerProvider vcp = ctx.consumers();
        Vec3d cam = ctx.camera().getPos();
        float delta = ctx.tickDelta();

        for (EstadoSegurar e : segurando.values()) {
            PlayerEntity p = ctx.world().getPlayerByUuid(e.jogador);
            if (p == null) continue;
            Vec3d pos = p.getLerpedPos(delta);
            float t = e.tempo + delta;
            float forca = Math.min(1f, t / 25f); // entrada suave sem pulo
            float pulso = 0.92f + 0.08f * (float) Math.sin(t * 0.22f);

            // Direção horizontal para onde o jogador encara a incursão
            Vec3d frente = e.direcaoInicial;
            Vec3d direita = new Vec3d(-frente.z, 0, frente.x).normalize();

            // 1) Os 10 modelos 3D reais do Dez Anéis em órbita dramática ao redor do jogador e apontando para o céu
            if (vcp != null) {
                desenharModelos3D(client, ctx, m, vcp, cam, pos, frente, direita, t, forca);
            }

            // 2) VFX aditivo cósmico (bolhas/anéis gigantes no céu, onda de choque no horizonte, feixe, estilhaços vermelhos)
            RenderSystem.setShader(GameRenderer::getPositionColorProgram);
            RenderSystem.enableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            RenderSystem.enableBlend();
            RenderSystem.blendFunc(GlStateManager.SrcFactor.SRC_ALPHA, GlStateManager.DstFactor.ONE);

            Tessellator tess = Tessellator.getInstance();
            BufferBuilder b = tess.getBuffer();
            b.begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR);
            Matrix4f mat = m.peek().getPositionMatrix();

            // Ponto focal da colisão energética no céu (acima e à frente, enquadrando perfeitamente na foto)
            Vec3d focoCeu = pos.add(frente.multiply(42)).add(0, 34, 0);
            Vec3d focoHorizonte = pos.add(frente.multiply(22)).add(0, 4.5, 0);

            // Bolhas/anéis cósmicos gigantes se interceptando no céu (topo da foto)
            desenharBolhasCosmicas(b, mat, cam, focoCeu, frente, direita, t, forca * pulso);

            // Onda de choque horizontal luminosa com núcleo branco-dourado e névoa azul (base da foto)
            desenharOndaHorizonte(b, mat, cam, focoHorizonte, frente, direita, t, forca * pulso);

            // Feixe em dupla hélice luminosa ligando as mãos do jogador até o foco no céu
            desenharHeliceEnergia(b, mat, cam, pos.add(0, 1.35, 0), focoCeu, direita, t, forca);

            // Estilhaços/faíscas vermelhas flutuando para cima no céu escuro (como na parte superior da segunda foto)
            desenharEstilhacosCarmesim(b, mat, cam, pos, frente, direita, t, forca);

            // Clarão atrás/em volta do jogador para destacá-lo em silhueta dramática
            Vector3f pRel = rel(pos.add(0, 1.2, 0), cam);
            AneisVfx.anelLuminoso(b, mat, pRel, new Vector3f(0, 1, 0), 2.2f + forca * 1.4f, 0.35f, CIANO_BRILHO, 0.25f * forca);
            AneisVfx.anelLuminoso(b, mat, pRel, new Vector3f(0, 1, 0), 1.8f + forca * 1.1f, 0.14f, PESSEGO_OURO, 0.45f * forca);
            AneisVfx.anelLuminoso(b, mat, pRel, new Vector3f(0, 1, 0), 1.6f + forca * 0.9f, 0.05f, BRANCO_QUENTE, 0.7f * forca);

            PlayerEntity mag = e.magneto == null ? null : ctx.world().getPlayerByUuid(e.magneto);
            if (mag != null)
                desenharAjudaMagnetica(b, mat, cam, mag.getLerpedPos(delta), focoCeu, direita, t);

            tess.draw();
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableBlend();
            RenderSystem.enableCull();
            RenderSystem.depthMask(true);
        }
    }

    private static void desenharModelos3D(MinecraftClient client, WorldRenderContext ctx, MatrixStack m,
                                          VertexConsumerProvider vcp, Vec3d cam, Vec3d pos,
                                          Vec3d frente, Vec3d direita, float t, float forca) {
        Vec3d centro = pos.add(0, 1.35, 0);
        for (int i = 0; i < 10; i++) {
            double ang = i * Math.PI * 2.0 / 10.0 + t * 0.065;
            double avanco = 1.6 + Math.sin(t * 0.08 + i) * 0.45 + (i % 2) * 1.3;
            double raio = 2.0 + (i % 3) * 0.75 * forca;
            Vec3d pAnel = centro
                    .add(frente.multiply(avanco * forca))
                    .add(direita.multiply(Math.cos(ang) * raio))
                    .add(0, Math.sin(ang) * raio * 0.75 + 0.5, 0)
                    .subtract(cam);

            m.push();
            m.translate(pAnel.x, pAnel.y, pAnel.z);
            m.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(t * 14f + i * 36f));
            m.multiply(RotationAxis.POSITIVE_X.rotationDegrees(65f + (float) Math.sin(t * 0.1 + i) * 20f));
            m.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(t * 8f + i * 18f));
            float esc = (0.78f + (i % 2) * 0.18f) * (0.4f + 0.6f * forca);
            m.scale(esc, esc, esc);
            client.getItemRenderer().renderItem(MODELO_ANEL, ModelTransformationMode.FIXED,
                    LightmapTextureManager.MAX_LIGHT_COORDINATE, OverlayTexture.DEFAULT_UV,
                    m, vcp, ctx.world(), 0);
            m.pop();
        }
    }

    /** Magneto ajudando: feixes roxo/azul até o céu, aros magnéticos e metal subindo. */
    private static void desenharAjudaMagnetica(BufferBuilder b, Matrix4f mat, Vec3d cam, Vec3d mag,
                                               Vec3d foco, Vec3d direita, float t) {
        final int roxo = 0xB848FF, azul = 0x38B8FF;
        Vec3d mao = mag.add(0, 1.4, 0), dir = foco.subtract(mao);
        desenharHeliceEnergia(b, mat, cam, mao.add(direita.multiply(0.6)), foco.add(direita.multiply(9)), direita, -t, 1f);
        desenharHeliceEnergia(b, mat, cam, mao.add(direita.multiply(-0.6)), foco.add(direita.multiply(-9)), direita, -t, 1f);

        Vector3f ceu = rel(foco, cam);
        for (int i = 0; i < 3; i++) {
            Vector3f n = new Vector3f((float) Math.sin(t * 0.03 + i * 2), 0.6f, (float) Math.cos(t * 0.03 + i * 2));
            anelSuave(b, mat, ceu, n, 21f + i * 3f, 1.8f, i % 2 == 0 ? roxo : azul, 0.7f);
        }
        // placas de metal puxadas do chão até o céu
        for (int i = 0; i < 6; i++) {
            double f = (t * 0.012 + i / 6.0) % 1.0;
            MagnetoVfx.fragmentosMetal(b, mat, rel(mao.add(dir.multiply(f)), cam), 3,
                    1.5f + (float) f * 4f, t * 0.2f + i, 0.4f + (float) f, 0.9f);
        }
        Vector3f pes = rel(mag.add(0, 0.2, 0), cam);
        anelSuave(b, mat, pes, new Vector3f(0, 1, 0), 2.4f, 0.5f, roxo, 0.9f);
        anelSuave(b, mat, pes, new Vector3f(0, 1, 0), 3.4f + (float) Math.sin(t * 0.3) * 0.4f, 0.25f, azul, 0.8f);
    }

    /** Cinco bolhas/anéis cósmicos gigantes se cruzando + névoa azulada translúcida e aros equatoriais dourados. */
    private static void desenharBolhasCosmicas(BufferBuilder b, Matrix4f mat, Vec3d cam, Vec3d foco,
                                               Vec3d frente, Vec3d direita, float t, float forca) {
        double[][] bolhas = {
                { -10,  2,  0, 17.5,  0.22,  0.42,  0.18 }, // esquerda gigante inclinada
                {  11,  3, -4, 16.0, -0.30,  0.36, -0.22 }, // direita se interceptando
                {   0, -1,  3, 13.5,  0.08,  0.65,  0.12 }, // central brilhante
                { -19, -6,  6, 12.0,  0.44,  0.25,  0.30 }, // baixa esquerda
                {  20, -4,  2, 12.5, -0.20,  0.50, -0.30 }, // baixa direita
        };

        Vector3f paraCamera = new Vector3f((float) -frente.x, 0.25f, (float) -frente.z).normalize();

        for (int i = 0; i < bolhas.length; i++) {
            double[] d = bolhas[i];
            Vec3d cWorld = foco
                    .add(direita.multiply(d[0] + Math.sin(t * 0.02 + i) * 1.1))
                    .add(0, d[1] + Math.cos(t * 0.018 + i) * 0.8, 0)
                    .add(frente.multiply(d[2]));
            Vector3f c = rel(cWorld, cam);
            float r = (float) d[3] * (0.85f + 0.15f * forca);
            float spin = t * (0.01f + i * 0.002f);
            Vector3f n = new Vector3f(
                    (float) (d[4] + Math.sin(spin) * 0.14),
                    (float) d[5],
                    (float) (d[6] + Math.cos(spin) * 0.14)
            ).normalize();

            // Névoa azul/ciano translúcida preenchendo o interior da bolha cósmica (como no topo da foto)
            discoBrilho(b, mat, c, paraCamera, r * 1.18f, AZUL_COSMICO, 0.14f * forca);
            discoBrilho(b, mat, new Vector3f(c.x, c.y - r * 0.2f, c.z), paraCamera, r * 0.72f, CIANO_BRILHO, 0.16f * forca);

            // Halo externo azul cósmico largo
            anelSuave(b, mat, c, n, r * 1.04f, r * 0.26f, AZUL_COSMICO, 0.32f * forca);
            // Camada intermediária ciano elétrica
            anelSuave(b, mat, c, n, r, r * 0.12f, CIANO_BRILHO, 0.46f * forca);
            // Aro quente dourado/pêssego
            anelSuave(b, mat, c, n, r * 0.99f, r * 0.048f, PESSEGO_OURO, 0.78f * forca);
            // Núcleo branco-quente nítido
            anelSuave(b, mat, c, n, r * 0.99f, r * 0.020f, BRANCO_QUENTE, 0.98f * forca);

            // Anel equatorial laranja/branco cruzando dentro da bolha (exatamente como na foto)
            Vector3f nEq = new Vector3f(-n.z * 0.4f, 0.95f, n.x * 0.4f).normalize();
            anelSuave(b, mat, c, nEq, r * 0.94f, r * 0.042f, 0xFF8C5A, 0.55f * forca);
            anelSuave(b, mat, c, nEq, r * 0.94f, r * 0.015f, BRANCO_QUENTE, 0.85f * forca);

            // Terceiro aro fino em ângulo oposto para efeito esférico/bolha
            Vector3f n2 = new Vector3f(-n.z, n.y * 0.5f, n.x).normalize();
            anelSuave(b, mat, c, n2, r * 0.92f, r * 0.028f, CIANO_BRILHO, 0.36f * forca);
            anelSuave(b, mat, c, n2, r * 0.92f, r * 0.011f, BRANCO_QUENTE, 0.65f * forca);
        }

        // Clarão branco-pêssego intenso na interseção principal entre as duas maiores bolhas
        Vector3f intersec = rel(foco.add(0, 2.5, -1), cam);
        discoBrilho(b, mat, intersec, paraCamera, 14f * forca, PESSEGO_OURO, 0.24f * forca);
        discoBrilho(b, mat, intersec, paraCamera, 6.5f * forca, BRANCO_QUENTE, 0.48f * forca);
    }

    /** Onda de choque horizontal luminosa com névoa azul/branco/dourado na linha do horizonte. */
    private static void desenharOndaHorizonte(BufferBuilder b, Matrix4f mat, Vec3d cam, Vec3d foco,
                                              Vec3d frente, Vec3d direita, float t, float forca) {
        Vector3f c = rel(foco, cam);
        float pulso = (float) Math.sin(t * 0.12f) * 1.5f;
        Vector3f horizontal = new Vector3f(0, 1, 0);
        Vector3f inclinado = new Vector3f((float) (direita.x * 0.12), 1f, (float) (direita.z * 0.12)).normalize();
        Vector3f paraCamera = new Vector3f((float) -frente.x, 0.1f, (float) -frente.z).normalize();

        // Névoa luminosa inferior azul/pêssego/branca no horizonte (como na parte de baixo da foto)
        discoBrilho(b, mat, new Vector3f(c.x, c.y - 2.5f, c.z), paraCamera, 26f * forca, AZUL_COSMICO, 0.18f * forca);
        discoBrilho(b, mat, c, paraCamera, 18f * forca, 0xFFD4C8, 0.20f * forca);

        // Anéis expansivos azul cósmico e ciano
        anelSuave(b, mat, c, horizontal, 28f + pulso, 11f, AZUL_COSMICO, 0.30f * forca);
        anelSuave(b, mat, c, horizontal, 20f + pulso * 0.7f, 5.2f, CIANO_BRILHO, 0.40f * forca);
        // Faixa principal dourada/pêssego e branco-quente
        anelSuave(b, mat, c, inclinado, 17f + pulso * 0.5f, 2.1f, PESSEGO_OURO, 0.78f * forca);
        anelSuave(b, mat, c, inclinado, 17f + pulso * 0.5f, 0.75f, BRANCO_QUENTE, 0.98f * forca);

        // Clarão central intenso onde a onda de choque encontra o horizonte
        float flare = (5.8f + 1.4f * (float) Math.sin(t * 0.25f)) * forca;
        discoBrilho(b, mat, c, paraCamera, flare * 2.1f, CIANO_BRILHO, 0.30f * forca);
        discoBrilho(b, mat, c, paraCamera, flare * 1.3f, PESSEGO_OURO, 0.52f * forca);
        discoBrilho(b, mat, c, paraCamera, flare * 0.65f, BRANCO_QUENTE, 0.95f * forca);
    }

    /** Feixe duplo em hélice ligando o jogador às bolhas cósmicas no céu. */
    private static void desenharHeliceEnergia(BufferBuilder b, Matrix4f mat, Vec3d cam, Vec3d de,
                                              Vec3d ate, Vec3d direita, float t, float forca) {
        int passos = 26;
        Vec3d dir = ate.subtract(de);
        Vec3d perp = dir.crossProduct(direita);
        if (perp.lengthSquared() < 1e-4) perp = new Vec3d(0, 1, 0);
        else perp = perp.normalize();

        for (int ramo = -1; ramo <= 1; ramo += 2) {
            int cor = ramo < 0 ? CIANO_BRILHO : PESSEGO_OURO;
            Vector3f ant = null;
            for (int i = 0; i <= passos; i++) {
                float f = (float) i / passos;
                double ang = f * Math.PI * 5.0 - t * 0.28;
                double amp = (0.35 + f * 2.2) * forca;
                Vec3d p = de.add(dir.multiply(f))
                        .add(direita.multiply(Math.cos(ang) * amp * ramo))
                        .add(perp.multiply(Math.sin(ang) * amp * ramo));
                Vector3f atual = rel(p, cam);
                if (ant != null) {
                    fita(b, mat, ant, atual, 0.22f + f * 0.3f, cor, 0.45f * forca);
                    fita(b, mat, ant, atual, 0.08f + f * 0.08f, BRANCO_QUENTE, 0.8f * forca);
                }
                ant = atual;
            }
        }
    }

    /** Estilhaços carmesim/vermelhos flutuando no céu escuro acima do jogador (como na foto). */
    private static void desenharEstilhacosCarmesim(BufferBuilder b, Matrix4f mat, Vec3d cam, Vec3d pos,
                                                  Vec3d frente, Vec3d direita, float t, float forca) {
        for (int i = 0; i < 36; i++) {
            float h1 = hash(i, 3, 7), h2 = hash(i, 11, 2), h3 = hash(i, 5, 19);
            double xOff = (h1 - 0.5) * 44.0;
            double zOff = 6.0 + h2 * 34.0;
            double yCiclo = ((h3 * 24.0 + t * (0.04 + h1 * 0.04)) % 24.0) + 5.0;
            Vec3d pWorld = pos.add(direita.multiply(xOff)).add(frente.multiply(zOff)).add(0, yCiclo, 0);
            Vector3f c = rel(pWorld, cam);
            float tam = (0.35f + h2 * 0.85f) * forca;
            float alfa = (0.45f + 0.35f * (float) Math.sin(t * 0.1 + i)) * forca;

            // Quads finos angulares parecendo fragmentos de energia vermelha se desfazendo
            Vector3f p1 = new Vector3f(c.x - tam, c.y, c.z);
            Vector3f p2 = new Vector3f(c.x, c.y + tam * 0.55f, c.z + tam * 0.4f);
            Vector3f p3 = new Vector3f(c.x + tam * 0.85f, c.y + tam * 0.15f, c.z - tam * 0.3f);
            Vector3f p4 = new Vector3f(c.x - tam * 0.25f, c.y - tam * 0.45f, c.z + tam * 0.2f);
            int cr = CARMESIM >> 16 & 255, cg = CARMESIM >> 8 & 255, cb = CARMESIM & 255;
            int ca = (int) (Math.min(1f, alfa) * 255);
            b.vertex(mat, p1.x, p1.y, p1.z).color(cr, cg, cb, ca).next();
            b.vertex(mat, p2.x, p2.y, p2.z).color(255, 110, 120, ca).next();
            b.vertex(mat, p3.x, p3.y, p3.z).color(cr, cg, cb, ca / 2).next();
            b.vertex(mat, p4.x, p4.y, p4.z).color(180, 30, 45, ca / 3).next();
        }
    }

    /** Anel de 64 segmentos com bordas suaves (fade para alpha 0 nas extremidades). */
    private static void anelSuave(BufferBuilder b, Matrix4f m, Vector3f c, Vector3f normal,
                                  float r, float larg, int cor, float alfa) {
        if (alfa <= 0.01f || r <= 0.05f) return;
        Vector3f n = new Vector3f(normal).normalize();
        Vector3f ref = Math.abs(n.y) < 0.9f ? new Vector3f(0, 1, 0) : new Vector3f(1, 0, 0);
        Vector3f u = new Vector3f(n).cross(ref).normalize();
        Vector3f w = new Vector3f(n).cross(u).normalize();

        int seg = 64;
        int cr = cor >> 16 & 255, cg = cor >> 8 & 255, cb = cor & 255;
        int ca = (int) (Math.min(1f, alfa) * 255);
        float r0 = Math.max(0.01f, r - larg * 0.5f);
        float r2 = r + larg * 0.5f;

        for (int i = 0; i < seg; i++) {
            double a0 = i * Math.PI * 2.0 / seg;
            double a1 = (i + 1) * Math.PI * 2.0 / seg;
            float c0 = (float) Math.cos(a0), s0 = (float) Math.sin(a0);
            float c1 = (float) Math.cos(a1), s1 = (float) Math.sin(a1);

            // metade interna (transparente -> brilhante)
            pt(b, m, c, u, w, c0, s0, r0, cr, cg, cb, 0);
            pt(b, m, c, u, w, c0, s0, r,  cr, cg, cb, ca);
            pt(b, m, c, u, w, c1, s1, r,  cr, cg, cb, ca);
            pt(b, m, c, u, w, c1, s1, r0, cr, cg, cb, 0);
            // metade externa (brilhante -> transparente)
            pt(b, m, c, u, w, c0, s0, r,  cr, cg, cb, ca);
            pt(b, m, c, u, w, c0, s0, r2, cr, cg, cb, 0);
            pt(b, m, c, u, w, c1, s1, r2, cr, cg, cb, 0);
            pt(b, m, c, u, w, c1, s1, r,  cr, cg, cb, ca);
        }
    }

    private static void discoBrilho(BufferBuilder b, Matrix4f m, Vector3f c, Vector3f normal,
                                    float r, int cor, float alfa) {
        Vector3f n = new Vector3f(normal).normalize();
        Vector3f ref = Math.abs(n.y) < 0.9f ? new Vector3f(0, 1, 0) : new Vector3f(1, 0, 0);
        Vector3f u = new Vector3f(n).cross(ref).normalize();
        Vector3f w = new Vector3f(n).cross(u).normalize();
        int cr = cor >> 16 & 255, cg = cor >> 8 & 255, cb = cor & 255;
        int ca = (int) (Math.min(1f, alfa) * 255);
        int seg = 24;
        for (int i = 0; i < seg; i++) {
            double a0 = i * Math.PI * 2.0 / seg;
            double a1 = (i + 1) * Math.PI * 2.0 / seg;
            b.vertex(m, c.x, c.y, c.z).color(cr, cg, cb, ca).next();
            pt(b, m, c, u, w, (float) Math.cos(a0), (float) Math.sin(a0), r, cr, cg, cb, 0);
            pt(b, m, c, u, w, (float) Math.cos(a1), (float) Math.sin(a1), r, cr, cg, cb, 0);
            b.vertex(m, c.x, c.y, c.z).color(cr, cg, cb, ca).next();
        }
    }

    private static void fita(BufferBuilder b, Matrix4f m, Vector3f a, Vector3f c, float larg, int cor, float alfa) {
        Vector3f lado = new Vector3f(c).sub(a).cross(a);
        if (lado.lengthSquared() < 1e-6f) lado.set(0, 1, 0);
        lado.normalize().mul(larg);
        int cr = cor >> 16 & 255, cg = cor >> 8 & 255, cb = cor & 255;
        int ca = (int) (Math.min(1f, alfa) * 255);
        b.vertex(m, a.x - lado.x, a.y - lado.y, a.z - lado.z).color(cr, cg, cb, ca).next();
        b.vertex(m, a.x + lado.x, a.y + lado.y, a.z + lado.z).color(cr, cg, cb, ca).next();
        b.vertex(m, c.x + lado.x, c.y + lado.y, c.z + lado.z).color(cr, cg, cb, ca).next();
        b.vertex(m, c.x - lado.x, c.y - lado.y, c.z - lado.z).color(cr, cg, cb, ca).next();
    }

    private static void pt(BufferBuilder b, Matrix4f m, Vector3f c, Vector3f u, Vector3f w,
                           float cs, float sn, float r, int cr, int cg, int cb, int ca) {
        b.vertex(m,
                c.x + (u.x * cs + w.x * sn) * r,
                c.y + (u.y * cs + w.y * sn) * r,
                c.z + (u.z * cs + w.z * sn) * r)
                .color(cr, cg, cb, ca).next();
    }

    private static Vector3f rel(Vec3d p, Vec3d cam) {
        return new Vector3f((float) (p.x - cam.x), (float) (p.y - cam.y), (float) (p.z - cam.z));
    }

    private static float hash(int x, int y, int z) {
        int h = x * 374761393 + y * 668265263 + z * 1274126177;
        h = (h ^ (h >>> 13)) * 1103515245;
        return ((h ^ (h >>> 16)) & 0xFFFF) / 65535f;
    }
}
