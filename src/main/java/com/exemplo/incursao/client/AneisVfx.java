package com.exemplo.incursao.client;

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
 * Renderizador cliente dos VFX dos ataques dos Dez Anéis.
 * Exibe os modelos 3D reais do item dez_aneis interpolados suavemente (60+ FPS),
 * com trilhas, halos e ondas de choque aditivas.
 */
final class AneisVfx {
    private static final ItemStack MODELO_ANEL = new ItemStack(AneisPoderes.DEZ_ANEIS);
    private static final int OURO = 0xFFC840;
    private static final int AMBAR = 0xFF9030;
    private static final int CIANO = 0x3FE0FF;
    private static final int BRANCO = 0xFFF8E8;

    private static final class EstadoAtaque {
        final UUID dono;
        final int tipo; // 0=rajada, 1=punho, 2=escudo, 3=danca, 4=dragao, 5=ultimate
        final Vec3d direcao;
        final Vec3d origem;
        int tick;
        final int duracao;

        EstadoAtaque(UUID dono, int tipo, Vec3d origem, Vec3d direcao) {
            this.dono = dono;
            this.tipo = tipo;
            this.origem = origem;
            this.direcao = direcao.lengthSquared() < 1e-4 ? new Vec3d(0, 0, 1) : direcao.normalize();
            this.duracao = switch (tipo) {
                case 0 -> 55;  // rajada
                case 1 -> 28;  // punho
                case 2 -> 160; // escudo
                case 3 -> 72;  // danca
                case 4 -> 42;  // dragao
                default -> 142; // ultimate
            };
        }
    }

    private static final Map<UUID, EstadoAtaque> ativos = new HashMap<>();

    static void registrar() {
        ClientPlayNetworking.registerGlobalReceiver(AneisPoderes.VFX, (client, handler, buf, sender) -> {
            UUID dono = buf.readUuid();
            int tipo = buf.readInt();
            boolean iniciar = buf.readBoolean();
            double ox = buf.readDouble(), oy = buf.readDouble(), oz = buf.readDouble();
            double dx = buf.readDouble(), dy = buf.readDouble(), dz = buf.readDouble();
            client.execute(() -> {
                if (iniciar) {
                    ativos.put(dono, new EstadoAtaque(dono, tipo, new Vec3d(ox, oy, oz), new Vec3d(dx, dy, dz)));
                } else {
                    ativos.remove(dono);
                }
            });
        });
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.isPaused() || client.world == null) return;
            ativos.values().removeIf(a -> ++a.tick >= a.duracao);
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> ativos.clear());
        WorldRenderEvents.AFTER_ENTITIES.register(AneisVfx::renderizar);
    }

    private static void renderizar(WorldRenderContext ctx) {
        if (ativos.isEmpty() || ctx.world() == null) return;
        MinecraftClient client = MinecraftClient.getInstance();
        MatrixStack m = ctx.matrixStack();
        VertexConsumerProvider vcp = ctx.consumers();
        Vec3d cam = ctx.camera().getPos();
        float delta = ctx.tickDelta();

        for (EstadoAtaque a : ativos.values()) {
            PlayerEntity p = ctx.world().getPlayerByUuid(a.dono);
            Vec3d base = p != null ? p.getLerpedPos(delta) : a.origem;
            Vec3d olhar = p != null ? p.getRotationVec(delta).normalize() : a.direcao;
            float t = a.tick + delta;

            // 1) Modelos 3D reais do item Dez Anéis
            if (vcp != null) {
                desenharModelos(client, ctx, m, vcp, cam, a, base, olhar, t);
            }

            // 2) VFX aditivo luminoso (halos, trilhas, ondas de choque)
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

            desenharEnergia(b, mat, cam, a, base, olhar, t);

            tess.draw();
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableBlend();
            RenderSystem.enableCull();
            RenderSystem.depthMask(true);
        }
    }

    private static void desenharModelos(MinecraftClient client, WorldRenderContext ctx, MatrixStack m,
                                        VertexConsumerProvider vcp, Vec3d cam, EstadoAtaque a,
                                        Vec3d base, Vec3d olhar, float t) {
        Vec3d olho = base.add(0, 1.45, 0);
        Vec3d centro = base.add(0, 1.1, 0);
        Vec3d lado = new Vec3d(-olhar.z, 0, olhar.x);
        if (lado.lengthSquared() < 1e-4) lado = new Vec3d(1, 0, 0);
        else lado = lado.normalize();

        switch (a.tipo) {
            case 0 -> { // Rajada dos Anéis: 5 anéis voando em arco e voltando
                for (int i = 0; i < 5; i++) {
                    float fase = Math.min(1f, t / 26f);
                    float dist = (float) Math.sin(fase * Math.PI) * 18f;
                    double curva = (i - 2) * 1.45 * Math.sin(fase * Math.PI);
                    double sobe = Math.sin(t * 0.25 + i) * 0.35;
                    Vec3d pos = olho.add(olhar.multiply(dist)).add(lado.multiply(curva)).add(0, sobe, 0);
                    renderAnel3D(client, ctx, m, vcp, pos.subtract(cam), 0.72f, t * 22f + i * 36f, t * 9f, 90f);
                }
            }
            case 1 -> { // Punho Energizado: 5 anéis girando e comprimindo na frente da mão
                Vec3d mao = olho.add(olhar.multiply(t < 12 ? 0.9 : 1.0 + (t - 12) * 0.28)).add(0, -0.25, 0);
                float raio = t < 12 ? 0.75f - (t / 12f) * 0.42f : 0.45f + (t - 12) * 0.14f;
                float escala = t < 12 ? 0.62f : 0.85f * Math.max(0.15f, 1f - (t - 12) / 16f);
                for (int i = 0; i < 5; i++) {
                    double ang = t * 0.42 + i * Math.PI * 2 / 5;
                    Vec3d off = lado.multiply(Math.cos(ang) * raio).add(0, Math.sin(ang) * raio, 0);
                    renderAnel3D(client, ctx, m, vcp, mao.add(off).subtract(cam), escala, t * 26f + i * 72f, 0f, t * 14f);
                }
            }
            case 2 -> { // Escudo dos Anéis: 6 anéis girando em esfera protetora
                float fade = Math.min(1f, Math.min(t / 10f, (a.duracao - t) / 15f));
                for (int i = 0; i < 6; i++) {
                    double ang = t * 0.11 + i * Math.PI / 3;
                    double y = 0.55 + (i % 3) * 0.52 + Math.sin(t * 0.12 + i) * 0.18;
                    Vec3d pos = base.add(Math.cos(ang) * 1.35, y, Math.sin(ang) * 1.35);
                    renderAnel3D(client, ctx, m, vcp, pos.subtract(cam), 0.75f * fade, (float) Math.toDegrees(-ang), 90f, t * 6f);
                }
            }
            case 3 -> { // Dança dos Anéis: 10 anéis em vórtice rápido
                float fade = t < 60 ? 1f : Math.max(0f, 1f - (t - 60) / 12f);
                for (int i = 0; i < 10; i++) {
                    double ang = t * 0.48 + i * Math.PI / 5;
                    double r = (t < 60 ? 2.4 + Math.sin(t * 0.3 + i) * 0.6 : 2.4 + (t - 60) * 0.45);
                    double y = Math.sin(ang * 2) * 0.55;
                    Vec3d pos = centro.add(Math.cos(ang) * r, y, Math.sin(ang) * r);
                    renderAnel3D(client, ctx, m, vcp, pos.subtract(cam), 0.85f * fade, t * 24f + i * 36f, t * 15f, 35f);
                }
            }
            case 4 -> { // Dragão Ascendente: 5 anéis alinhados subindo em coluna
                for (int i = 0; i < 5; i++) {
                    double y = t < 20 ? 0.3 + i * 0.42 * (t / 20f) : (t - 20) * 0.9 + i * 0.75;
                    float esc = t < 20 ? 1.15f - t * 0.02f : 1.0f + (t - 20) * 0.03f;
                    Vec3d pos = base.add(0, y, 0);
                    renderAnel3D(client, ctx, m, vcp, pos.subtract(cam), esc, t * 18f + i * 30f, 90f, 0f);
                }
            }
            default -> { // Grande Dragão (Ultimate): 10 anéis em espiral gigante e retorno
                if (t < 60) {
                    for (int i = 0; i < 10; i++) {
                        double ang = t * (0.12 + t / 260.0) + i * Math.PI / 5;
                        double r = 0.8 + t / 13.0;
                        Vec3d pos = centro.add(Math.cos(ang) * r, Math.sin(t * 0.1 + i) * 0.4, Math.sin(ang) * r);
                        renderAnel3D(client, ctx, m, vcp, pos.subtract(cam), 1.05f, t * 22f + i * 36f, 25f, t * 10f);
                    }
                } else if (t < 100) {
                    for (int i = 0; i < 10; i++) {
                        double s = (t - 60) - i * 1.1;
                        if (s < 0) continue;
                        double ang = s * 0.42;
                        double r = 3.2 + s * 0.14;
                        Vec3d pos = centro.add(Math.cos(ang) * r, s * 0.4, Math.sin(ang) * r);
                        renderAnel3D(client, ctx, m, vcp, pos.subtract(cam), 1.25f - i * 0.04f, t * 30f + i * 28f, 65f, t * 14f);
                    }
                } else {
                    float f = Math.max(0f, 1f - (t - 100) / 42f);
                    for (int i = 0; i < 10; i++) {
                        double ang = i * Math.PI / 5 + t * 0.22;
                        double r = Math.max(0.6, 7.0 * f);
                        Vec3d pos = centro.add(Math.cos(ang) * r, Math.sin(ang) * 0.3, Math.sin(ang) * r);
                        renderAnel3D(client, ctx, m, vcp, pos.subtract(cam), 0.9f * Math.max(0.2f, f), t * 20f, 90f, 0f);
                    }
                }
            }
        }
    }

    private static void renderAnel3D(MinecraftClient client, WorldRenderContext ctx, MatrixStack m,
                                     VertexConsumerProvider vcp, Vec3d rel, float escala,
                                     float rotY, float rotX, float rotZ) {
        m.push();
        m.translate(rel.x, rel.y, rel.z);
        m.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(rotY));
        m.multiply(RotationAxis.POSITIVE_X.rotationDegrees(rotX));
        m.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(rotZ));
        m.scale(escala, escala, escala);
        client.getItemRenderer().renderItem(MODELO_ANEL, ModelTransformationMode.FIXED,
                LightmapTextureManager.MAX_LIGHT_COORDINATE, OverlayTexture.DEFAULT_UV,
                m, vcp, ctx.world(), 0);
        m.pop();
    }

    private static void desenharEnergia(BufferBuilder b, Matrix4f mat, Vec3d cam, EstadoAtaque a,
                                        Vec3d base, Vec3d olhar, float t) {
        Vec3d olho = base.add(0, 1.45, 0);
        Vec3d centro = base.add(0, 1.1, 0);
        Vec3d lado = new Vec3d(-olhar.z, 0, olhar.x);
        if (lado.lengthSquared() < 1e-4) lado = new Vec3d(1, 0, 0);
        else lado = lado.normalize();

        switch (a.tipo) {
            case 0 -> { // Rajada: halo dourado/ciano seguindo cada anel
                for (int i = 0; i < 5; i++) {
                    float fase = Math.min(1f, t / 26f);
                    float dist = (float) Math.sin(fase * Math.PI) * 18f;
                    double curva = (i - 2) * 1.45 * Math.sin(fase * Math.PI);
                    double sobe = Math.sin(t * 0.25 + i) * 0.35;
                    Vec3d pos = olho.add(olhar.multiply(dist)).add(lado.multiply(curva)).add(0, sobe, 0).subtract(cam);
                    Vector3f c = new Vector3f((float) pos.x, (float) pos.y, (float) pos.z);
                    anelLuminoso(b, mat, c, new Vector3f(0, 1, 0), 0.55f, 0.14f, i % 2 == 0 ? OURO : CIANO, 0.8f);
                    anelLuminoso(b, mat, c, new Vector3f((float) olhar.x, (float) olhar.y, (float) olhar.z), 0.42f, 0.08f, BRANCO, 0.9f);
                }
            }
            case 1 -> { // Punho: anéis de carga e onda de choque explosiva no impacto
                if (t < 12) {
                    Vec3d mao = olho.add(olhar.multiply(0.9)).add(0, -0.25, 0).subtract(cam);
                    Vector3f c = new Vector3f((float) mao.x, (float) mao.y, (float) mao.z);
                    Vector3f n = new Vector3f((float) olhar.x, (float) olhar.y, (float) olhar.z);
                    anelLuminoso(b, mat, c, n, 1.3f - t * 0.08f, 0.16f, OURO, 0.85f);
                    anelLuminoso(b, mat, c, n, 0.9f - t * 0.05f, 0.09f, BRANCO, 0.9f);
                } else {
                    float f = (t - 12) / 16f;
                    Vec3d alvo = olho.add(olhar.multiply(2.8)).subtract(cam);
                    Vector3f c = new Vector3f((float) alvo.x, (float) alvo.y, (float) alvo.z);
                    Vector3f n = new Vector3f((float) olhar.x, (float) olhar.y, (float) olhar.z);
                    float alpha = Math.max(0f, 1f - f);
                    anelLuminoso(b, mat, c, n, 0.6f + f * 5.2f, 0.35f, CIANO, alpha * 0.7f);
                    anelLuminoso(b, mat, c, n, 0.4f + f * 4.4f, 0.22f, OURO, alpha * 0.85f);
                    anelLuminoso(b, mat, c, n, 0.3f + f * 3.8f, 0.10f, BRANCO, alpha);
                }
            }
            case 2 -> { // Escudo: 3 aros luminosos contínuos em volta do jogador
                float fade = Math.min(1f, Math.min(t / 10f, (a.duracao - t) / 15f));
                Vector3f c = new Vector3f((float) (centro.x - cam.x), (float) (centro.y - cam.y), (float) (centro.z - cam.z));
                for (int i = 0; i < 3; i++) {
                    float ang = t * 0.06f + i * 2.094f;
                    Vector3f n = new Vector3f((float) Math.sin(ang) * 0.35f, 1f, (float) Math.cos(ang) * 0.35f).normalize();
                    anelLuminoso(b, mat, c, n, 1.55f + i * 0.12f, 0.14f, i == 1 ? CIANO : OURO, 0.55f * fade);
                    anelLuminoso(b, mat, c, n, 1.55f + i * 0.12f, 0.045f, BRANCO, 0.75f * fade);
                }
            }
            case 3 -> { // Dança: vórtice luminoso e explosão final
                Vector3f c = new Vector3f((float) (centro.x - cam.x), (float) (centro.y - cam.y), (float) (centro.z - cam.z));
                if (t < 60) {
                    for (int i = 0; i < 3; i++) {
                        float ang = t * 0.18f + i * 1.05f;
                        Vector3f n = new Vector3f((float) Math.cos(ang) * 0.5f, 1f, (float) Math.sin(ang) * 0.5f).normalize();
                        anelLuminoso(b, mat, c, n, 2.5f + i * 0.35f, 0.18f, i % 2 == 0 ? OURO : CIANO, 0.5f);
                        anelLuminoso(b, mat, c, n, 2.5f + i * 0.35f, 0.05f, BRANCO, 0.7f);
                    }
                } else {
                    float f = (t - 60) / 12f;
                    float alpha = Math.max(0f, 1f - f);
                    anelLuminoso(b, mat, c, new Vector3f(0, 1, 0), 1.5f + f * 7.5f, 0.45f, OURO, alpha * 0.85f);
                    anelLuminoso(b, mat, c, new Vector3f(0, 1, 0), 1.2f + f * 6.5f, 0.25f, CIANO, alpha * 0.75f);
                    anelLuminoso(b, mat, c, new Vector3f(0, 1, 0), 1.0f + f * 5.8f, 0.12f, BRANCO, alpha);
                }
            }
            case 4 -> { // Dragão Ascendente: coluna energética subindo
                Vector3f c = new Vector3f((float) (base.x - cam.x), (float) (base.y - cam.y), (float) (base.z - cam.z));
                if (t < 20) {
                    float r = 2.0f - t * 0.05f;
                    anelLuminoso(b, mat, new Vector3f(c.x, c.y + 0.3f, c.z), new Vector3f(0, 1, 0), r, 0.2f, OURO, 0.8f);
                    anelLuminoso(b, mat, new Vector3f(c.x, c.y + 0.3f, c.z), new Vector3f(0, 1, 0), r, 0.07f, BRANCO, 0.9f);
                } else {
                    float h = (t - 20) * 0.95f;
                    float alpha = Math.max(0f, 1f - (t - 20) / 22f);
                    for (int i = 0; i < 4; i++) {
                        float y = c.y + h + i * 0.9f;
                        anelLuminoso(b, mat, new Vector3f(c.x, y, c.z), new Vector3f(0, 1, 0), 2.1f - i * 0.3f, 0.26f, i % 2 == 0 ? CIANO : OURO, alpha * 0.8f);
                        anelLuminoso(b, mat, new Vector3f(c.x, y, c.z), new Vector3f(0, 1, 0), 2.1f - i * 0.3f, 0.08f, BRANCO, alpha);
                    }
                }
            }
            default -> { // Grande Dragão (Ultimate): anéis cósmicos e explosão colosal
                Vector3f c = new Vector3f((float) (centro.x - cam.x), (float) (centro.y - cam.y), (float) (centro.z - cam.z));
                if (t < 60) {
                    float r = 1.0f + t / 12f;
                    anelLuminoso(b, mat, c, new Vector3f(0, 1, 0), r, 0.28f, CIANO, 0.55f);
                    anelLuminoso(b, mat, c, new Vector3f(0, 1, 0), r, 0.09f, OURO, 0.85f);
                } else if (t < 100) {
                    float s = t - 60;
                    for (int i = 0; i < 5; i++) {
                        float y = c.y + s * 0.38f + i * 1.1f;
                        float ang = t * 0.1f + i * 0.6f;
                        Vector3f n = new Vector3f((float) Math.cos(ang) * 0.3f, 1f, (float) Math.sin(ang) * 0.3f).normalize();
                        anelLuminoso(b, mat, new Vector3f(c.x, y, c.z), n, 3.2f + s * 0.12f, 0.28f, i % 2 == 0 ? CIANO : AMBAR, 0.65f);
                        anelLuminoso(b, mat, new Vector3f(c.x, y, c.z), n, 3.2f + s * 0.12f, 0.09f, BRANCO, 0.85f);
                    }
                } else {
                    float f = (t - 100) / 42f;
                    float alpha = Math.max(0f, 1f - f);
                    anelLuminoso(b, mat, c, new Vector3f(0, 1, 0), 2.0f + f * 17f, 0.65f, CIANO, alpha * 0.7f);
                    anelLuminoso(b, mat, c, new Vector3f(0, 1, 0), 1.6f + f * 15f, 0.38f, OURO, alpha * 0.85f);
                    anelLuminoso(b, mat, c, new Vector3f(0, 1, 0), 1.4f + f * 13.5f, 0.16f, BRANCO, alpha);
                }
            }
        }
    }

    /** Desenha um anel circular suave (36 segmentos) em espaço 3D usando quads aditivos. */
    static void anelLuminoso(BufferBuilder b, Matrix4f m, Vector3f centro, Vector3f normal,
                             float raio, float largura, int cor, float alfa) {
        if (alfa <= 0.01f || raio <= 0.01f) return;
        Vector3f n = new Vector3f(normal).normalize();
        Vector3f ref = Math.abs(n.y) < 0.9f ? new Vector3f(0, 1, 0) : new Vector3f(1, 0, 0);
        Vector3f u = new Vector3f(n).cross(ref).normalize();
        Vector3f w = new Vector3f(n).cross(u).normalize();

        int seg = 36;
        int cr = cor >> 16 & 255, cg = cor >> 8 & 255, cb = cor & 255;
        int ca = (int) (Math.min(1f, alfa) * 255);
        float rIn = Math.max(0.01f, raio - largura * 0.5f);
        float rOut = raio + largura * 0.5f;

        for (int i = 0; i < seg; i++) {
            double a0 = i * Math.PI * 2.0 / seg;
            double a1 = (i + 1) * Math.PI * 2.0 / seg;
            float c0 = (float) Math.cos(a0), s0 = (float) Math.sin(a0);
            float c1 = (float) Math.cos(a1), s1 = (float) Math.sin(a1);

            vert(b, m, centro, u, w, c0, s0, rIn, cr, cg, cb, ca);
            vert(b, m, centro, u, w, c0, s0, rOut, cr, cg, cb, ca);
            vert(b, m, centro, u, w, c1, s1, rOut, cr, cg, cb, ca);
            vert(b, m, centro, u, w, c1, s1, rIn, cr, cg, cb, ca);
        }
    }

    private static void vert(BufferBuilder b, Matrix4f m, Vector3f c, Vector3f u, Vector3f w,
                             float cs, float sn, float r, int cr, int cg, int cb, int ca) {
        b.vertex(m,
                c.x + (u.x * cs + w.x * sn) * r,
                c.y + (u.y * cs + w.y * sn) * r,
                c.z + (u.z * cs + w.z * sn) * r)
                .color(cr, cg, cb, ca).next();
    }
}
