package com.exemplo.incursao.client;

import com.exemplo.incursao.MagnetoPoderes;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.render.Tessellator;
import net.minecraft.client.render.VertexFormat;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.entity.Entity;
import net.minecraft.entity.mob.Monster;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * VFX cinematográfico do Poder do Magneto:
 * - Campos e ondas de energia magnética roxa e azul-elétrico (aditivos)
 * - Fragmentos metálicos 3D levitando em órbita e sendo disparados
 * - Arcos elétricos ligando as mãos do Magneto aos inimigos presos
 * - Iluminação roxa e azul no céu durante a Ultimate Domínio Magnético
 */
public final class MagnetoVfx {
    private static final int ROXO = 0xB848FF;
    private static final int AZUL = 0x38B8FF;
    private static final int BRANCO = 0xF4EEFF;
    private static final int METAL = 0xA8B4C8;

    private static final class EstadoVfx {
        final UUID dono;
        final int tipo;
        final int duracao;
        int tick;

        EstadoVfx(UUID dono, int tipo) {
            this.dono = dono;
            this.tipo = tipo;
            this.duracao = switch (tipo) {
                case 0 -> 62;  // Controle Magnético
                case 1 -> 62;  // Campo de Repulsão
                case 2 -> 72;  // Prisão Magnética
                case 3 -> 74;  // Chuva de Metal
                case 4 -> 94;  // Manipulação Gravitacional
                default -> 148; // Domínio Magnético (Ultimate)
            };
        }
    }

    private static final Map<UUID, EstadoVfx> ativos = new HashMap<>();

    public static boolean estaUsando(UUID id) {
        return ativos.containsKey(id);
    }

    public static int tipoAtivo(UUID id) {
        EstadoVfx e = ativos.get(id);
        return e == null ? -1 : e.tipo;
    }

    static void registrar() {
        ClientPlayNetworking.registerGlobalReceiver(MagnetoPoderes.VFX, (client, handler, buf, sender) -> {
            UUID dono = buf.readUuid();
            int tipo = buf.readInt();
            boolean iniciar = buf.readBoolean();
            client.execute(() -> {
                if (iniciar) ativos.put(dono, new EstadoVfx(dono, tipo));
                else ativos.remove(dono);
            });
        });
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.isPaused() || client.world == null) return;
            ativos.values().removeIf(e -> ++e.tick >= e.duracao);
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> ativos.clear());
        WorldRenderEvents.AFTER_ENTITIES.register(MagnetoVfx::renderizar);
        HudRenderCallback.EVENT.register(MagnetoVfx::tintaCeuUltimate);
    }

    private static void tintaCeuUltimate(DrawContext g, float delta) {
        for (EstadoVfx e : ativos.values()) {
            if (e.tipo != 5) continue;
            float t = e.tick + delta;
            float forca = t < 85 ? Math.min(1f, t / 30f) : Math.max(0f, 1f - (t - 85) / 55f);
            int w = g.getScaledWindowWidth(), h = g.getScaledWindowHeight();
            int alphaRoxo = (int) (forca * 58);
            int alphaAzul = (int) (forca * 42);
            g.fill(0, 0, w, h / 2, (alphaRoxo << 24) | 0x4A1088);
            g.fill(0, h / 3, w, h, (alphaAzul << 24) | 0x0C3A88);
            // clarão rápido na explosão magnética (t == 85)
            float flash = Math.max(0f, 1f - Math.abs(t - 85f) / 10f);
            if (flash > 0f) g.fill(0, 0, w, h, ((int) (flash * 165) << 24) | 0xD8D0FF);
            break;
        }
    }

    private static void renderizar(WorldRenderContext ctx) {
        if (ativos.isEmpty() || ctx.world() == null) return;
        Vec3d cam = ctx.camera().getPos();
        float delta = ctx.tickDelta();
        Matrix4f mat = ctx.matrixStack().peek().getPositionMatrix();

        RenderSystem.setShader(GameRenderer::getPositionColorProgram);
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.enableBlend();
        RenderSystem.blendFunc(GlStateManager.SrcFactor.SRC_ALPHA, GlStateManager.DstFactor.ONE);

        Tessellator tess = Tessellator.getInstance();
        BufferBuilder b = tess.getBuffer();
        b.begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR);

        for (EstadoVfx e : ativos.values()) {
            PlayerEntity p = ctx.world().getPlayerByUuid(e.dono);
            if (p == null) continue;
            Vec3d pos = p.getLerpedPos(delta);
            Vec3d olhar = p.getRotationVec(delta).normalize();
            float t = e.tick + delta;
            Vector3f c = rel(pos.add(0, 1.3, 0), cam);

            switch (e.tipo) {
                case 0 -> { // Controle Magnético: anéis e fragmentos metálicos flutuando à frente
                    Vec3d foco = pos.add(0, 1.45, 0).add(olhar.multiply(4.2));
                    Vector3f fRel = rel(foco, cam);
                    AneisVfx.anelLuminoso(b, mat, fRel, new Vector3f(0, 1, 0), 1.6f + 0.15f * (float) Math.sin(t * 0.2), 0.18f, ROXO, 0.72f);
                    AneisVfx.anelLuminoso(b, mat, fRel, new Vector3f((float) olhar.x, (float) olhar.y, (float) olhar.z), 1.35f, 0.10f, AZUL, 0.8f);
                    fragmentosMetal(b, mat, fRel, 6, 1.5f, t * 0.12f, 0.36f, 0.9f);
                }
                case 1 -> { // Campo de Repulsão: onda circular rápida roxa/azul/branca
                    float f = Math.min(1f, t / 24f);
                    float a = Math.max(0f, 1f - f);
                    AneisVfx.anelLuminoso(b, mat, c, new Vector3f(0, 1, 0), 0.8f + f * 9.5f, 0.55f, ROXO, a * 0.75f);
                    AneisVfx.anelLuminoso(b, mat, c, new Vector3f(0, 1, 0), 0.6f + f * 8.6f, 0.28f, AZUL, a * 0.85f);
                    AneisVfx.anelLuminoso(b, mat, c, new Vector3f(0, 1, 0), 0.5f + f * 8.0f, 0.10f, BRANCO, a);
                }
                case 2 -> { // Prisão Magnética: feixes das mãos aos inimigos suspensos
                    Vector3f mao = rel(pos.add(0, 1.35, 0).add(olhar.multiply(0.7)), cam);
                    List<Entity> alvos = ctx.world().getOtherEntities(p, new Box(pos, pos).expand(24),
                            x -> x instanceof Monster && x.isAlive());
                    alvos.sort(java.util.Comparator.comparingDouble(p::squaredDistanceTo));
                    int lim = Math.min(6, alvos.size());
                    for (int i = 0; i < lim; i++) {
                        Vector3f alvoRel = rel(alvos.get(i).getLerpedPos(delta).add(0, 1.0, 0), cam);
                        arcoMagnetico(b, mat, mao, alvoRel, 0.08f, t + i * 7, 0.85f);
                        AneisVfx.anelLuminoso(b, mat, alvoRel, new Vector3f(0, 1, 0), 0.95f, 0.12f, i % 2 == 0 ? ROXO : AZUL, 0.8f);
                    }
                    if (t > 64) {
                        float f = (t - 64) / 8f;
                        AneisVfx.anelLuminoso(b, mat, c, new Vector3f(0, 1, 0), 1.5f + f * 7.5f, 0.35f, AZUL, Math.max(0f, 1f - f));
                    }
                }
                case 3 -> { // Chuva de Metal: 10 lâminas metálicas orbitando e disparando
                    if (t < 24) {
                        fragmentosMetal(b, mat, c, 10, 2.2f + t * 0.04f, t * 0.16f, 0.55f, 0.95f);
                        AneisVfx.anelLuminoso(b, mat, c, new Vector3f(0, 1, 0), 2.3f, 0.16f, ROXO, 0.55f);
                    } else {
                        float f = (t - 24) / 50f;
                        fragmentosMetal(b, mat, c, 10, 2.8f + f * 12f, t * 0.25f, 0.52f, Math.max(0f, 1f - f * 0.85f));
                    }
                }
                case 4 -> { // Manipulação Gravitacional Magnética: esfera roxa/azul e descarga final
                    if (t < 70) {
                        float r = 4.5f + 0.5f * (float) Math.sin(t * 0.2f);
                        for (int i = 0; i < 4; i++) {
                            float ang = t * 0.06f + i * 0.785f;
                            Vector3f n = new Vector3f((float) Math.sin(ang), (float) Math.cos(ang * 0.7f), (float) Math.cos(ang)).normalize();
                            AneisVfx.anelLuminoso(b, mat, c, n, r, 0.24f, i % 2 == 0 ? ROXO : AZUL, 0.52f);
                        }
                        fragmentosMetal(b, mat, c, 8, r * 0.78f, t * 0.14f, 0.48f, 0.9f);
                    } else {
                        float f = (t - 70) / 24f;
                        float a = Math.max(0f, 1f - f);
                        AneisVfx.anelLuminoso(b, mat, c, new Vector3f(0, 1, 0), 1.5f + f * 14f, 0.6f, ROXO, a * 0.8f);
                        AneisVfx.anelLuminoso(b, mat, c, new Vector3f(0, 1, 0), 1.2f + f * 13f, 0.32f, AZUL, a * 0.88f);
                        AneisVfx.anelLuminoso(b, mat, c, new Vector3f(0, 1, 0), 1.0f + f * 12f, 0.14f, BRANCO, a);
                    }
                }
                default -> { // ULTIMATE — Domínio Magnético
                    if (t < 85) {
                        float prog = t / 85f;
                        float r = 2.0f + prog * 7.5f;
                        for (int i = 0; i < 5; i++) {
                            float ang = t * 0.07f + i * 0.62f;
                            Vector3f n = new Vector3f((float) Math.sin(ang) * 0.65f, 1f, (float) Math.cos(ang) * 0.65f).normalize();
                            AneisVfx.anelLuminoso(b, mat, c, n, r + i * 0.55f, 0.28f, i % 2 == 0 ? ROXO : AZUL, 0.48f + prog * 0.25f);
                        }
                        fragmentosMetal(b, mat, c, 12, 3.2f + prog * 4.5f, t * 0.15f, 0.68f, 0.95f);
                    } else {
                        float f = (t - 85) / 60f;
                        float a = Math.max(0f, 1f - f);
                        AneisVfx.anelLuminoso(b, mat, c, new Vector3f(0, 1, 0), 2.0f + f * 22f, 0.95f, ROXO, a * 0.85f);
                        AneisVfx.anelLuminoso(b, mat, c, new Vector3f(0, 1, 0), 1.6f + f * 20f, 0.55f, AZUL, a * 0.92f);
                        AneisVfx.anelLuminoso(b, mat, c, new Vector3f(0, 1, 0), 1.4f + f * 18.5f, 0.22f, BRANCO, a);
                        fragmentosMetal(b, mat, c, 12, 5.0f + f * 18f, t * 0.22f, 0.72f, a);
                    }
                }
            }
            extras(ctx, b, mat, cam, p, delta, t, e.tipo);
        }

        tess.draw();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
        RenderSystem.enableCull();
        RenderSystem.depthMask(true);
    }

    /** Camada extra de cada ataque: arcos, gaiolas, portais e ondas no chão. */
    private static void extras(WorldRenderContext ctx, BufferBuilder b, Matrix4f mat, Vec3d cam,
                               PlayerEntity p, float delta, float t, int tipo) {
        Vec3d pos = p.getLerpedPos(delta);
        Vec3d mao = pos.add(0, 1.35, 0).add(p.getRotationVec(delta).multiply(0.7));
        Vec3d centro = pos.add(0, 1.3, 0);
        Vector3f cima = new Vector3f(0, 1, 0);
        List<Entity> alvos = ctx.world().getOtherEntities(p, new Box(pos, pos).expand(24),
                x -> x instanceof Monster && x.isAlive());
        alvos.sort(java.util.Comparator.comparingDouble(p::squaredDistanceTo));
        if (alvos.size() > 12) alvos = alvos.subList(0, 12);

        switch (tipo) {
            case 0 -> { // arcos das mãos até o que está agarrado
                Vec3d foco = pos.add(0, 1.45, 0).add(p.getRotationVec(delta).multiply(4.2));
                for (Entity a : alvos)
                    if (a.squaredDistanceTo(foco) < 25)
                        arcoMagnetico(b, mat, rel(mao, cam), rel(a.getLerpedPos(delta).add(0, 1, 0), cam), 0.07f, t + a.getId(), 0.9f);
            }
            case 1 -> { // cúpula que fica enquanto o campo devolve projéteis
                float raio = Math.min(6f, t * 0.8f), alfa = Math.min(0.8f, (62 - t) / 20f);
                if (alfa <= 0) return;
                for (int i = 0; i < 5; i++) {
                    float h = i / 5f;
                    AneisVfx.anelLuminoso(b, mat, rel(pos.add(0, h * raio, 0), cam), cima,
                            raio * (float) Math.sqrt(1 - h * h), 0.09f, i % 2 == 0 ? ROXO : AZUL, alfa);
                }
            }
            case 2 -> { // gaiola de três aros girando em cada preso
                for (Entity a : alvos.subList(0, Math.min(6, alvos.size()))) {
                    Vector3f c = rel(a.getLerpedPos(delta).add(0, 1, 0), cam);
                    float g = t * 0.15f;
                    AneisVfx.anelLuminoso(b, mat, c, new Vector3f((float) Math.cos(g), 0, (float) Math.sin(g)), 1.2f, 0.07f, ROXO, 0.85f);
                    AneisVfx.anelLuminoso(b, mat, c, new Vector3f((float) -Math.sin(g), 0, (float) Math.cos(g)), 1.2f, 0.07f, AZUL, 0.85f);
                    AneisVfx.anelLuminoso(b, mat, c, cima, 1.2f, 0.07f, BRANCO, 0.6f);
                }
            }
            case 3 -> { // portal de metal sobre cada alvo
                if (t < 12) return;
                for (Entity a : alvos) {
                    Vector3f c = rel(a.getLerpedPos(delta).add(0, 5, 0), cam);
                    AneisVfx.anelLuminoso(b, mat, c, cima, 1.4f, 0.18f, ROXO, 0.75f);
                    fragmentosMetal(b, mat, c, 5, 1.1f, t * 0.3f, 0.25f, 0.9f);
                }
            }
            case 4 -> { // arcos do centro até os presos e rachaduras no esmagamento
                if (t < 70) {
                    for (Entity a : alvos)
                        if (a.squaredDistanceTo(p) < 196)
                            arcoMagnetico(b, mat, rel(centro, cam), rel(a.getLerpedPos(delta).add(0, 1, 0), cam), 0.06f, t + a.getId(), 0.7f);
                } else {
                    float f = (t - 70) / 24f;
                    for (int i = 1; i <= 3; i++)
                        AneisVfx.anelLuminoso(b, mat, rel(pos.add(0, 0.1, 0), cam), cima, i * 1.5f + f * 9f, 0.3f,
                                i % 2 == 0 ? AZUL : ROXO, Math.max(0f, 1f - f));
                }
            }
            case 5 -> { // arcos até os orbitando e coluna de energia na explosão
                if (t < 85) {
                    for (Entity a : alvos)
                        arcoMagnetico(b, mat, rel(centro, cam), rel(a.getLerpedPos(delta).add(0, 1, 0), cam), 0.1f, t + a.getId(), 0.8f);
                } else {
                    float alfa = Math.max(0f, 1f - (t - 85) / 40f);
                    if (alfa > 0) arcoMagnetico(b, mat, rel(pos, cam), rel(pos.add(0, 60, 0), cam), 1.2f, t, alfa);
                }
            }
        }
    }

    /** Fragmentos metálicos alongados flutuando em órbita com brilho azul/roxo nas bordas. */
    static void fragmentosMetal(BufferBuilder b, Matrix4f m, Vector3f centro, int qtd,
                                          float raio, float fase, float tam, float alfa) {
        int mr = METAL >> 16 & 255, mg = METAL >> 8 & 255, mb = METAL & 255;
        int ca = (int) (Math.min(1f, alfa) * 255);
        for (int i = 0; i < qtd; i++) {
            double a = fase + i * Math.PI * 2.0 / qtd;
            float y = (float) Math.sin(fase * 1.4 + i) * 1.1f;
            float x = centro.x + (float) Math.cos(a) * raio;
            float z = centro.z + (float) Math.sin(a) * raio;
            float cy = centro.y + y;
            float dx = (float) -Math.sin(a) * tam;
            float dz = (float) Math.cos(a) * tam;
            float t2 = tam * 0.35f;

            // Lâmina metálica central
            b.vertex(m, x - dx, cy - t2, z - dz).color(mr, mg, mb, ca).next();
            b.vertex(m, x + dx, cy - t2, z + dz).color(225, 232, 245, ca).next();
            b.vertex(m, x + dx, cy + t2, z + dz).color(mr, mg, mb, ca).next();
            b.vertex(m, x - dx, cy + t2, z - dz).color(140, 120, 220, ca).next();

            // Aura magnética ao redor do fragmento
            int cor = i % 2 == 0 ? ROXO : AZUL;
            b.vertex(m, x - dx * 1.35f, cy - t2 * 1.9f, z - dz * 1.35f).color(cor >> 16 & 255, cor >> 8 & 255, cor & 255, ca / 3).next();
            b.vertex(m, x + dx * 1.35f, cy - t2 * 1.9f, z + dz * 1.35f).color(cor >> 16 & 255, cor >> 8 & 255, cor & 255, ca / 3).next();
            b.vertex(m, x + dx * 1.35f, cy + t2 * 1.9f, z + dz * 1.35f).color(cor >> 16 & 255, cor >> 8 & 255, cor & 255, ca / 3).next();
            b.vertex(m, x - dx * 1.35f, cy + t2 * 1.9f, z - dz * 1.35f).color(cor >> 16 & 255, cor >> 8 & 255, cor & 255, ca / 3).next();
        }
    }

    /** Arco de eletricidade magnética roxa/azul/branca conectando dois pontos. */
    private static void arcoMagnetico(BufferBuilder b, Matrix4f m, Vector3f de, Vector3f ate,
                                      float larg, float t, float alfa) {
        Vector3f ant = de;
        int passos = 6;
        for (int i = 1; i <= passos; i++) {
            float f = (float) i / passos;
            float meio = (float) Math.sin(Math.PI * f);
            Vector3f p = new Vector3f(de).lerp(ate, f);
            p.add((float) Math.sin(t * 1.9 + i * 3.1) * 0.28f * meio,
                  (float) Math.cos(t * 1.7 + i * 2.3) * 0.28f * meio,
                  (float) Math.sin(t * 2.1 + i * 1.7) * 0.28f * meio);
            fita(b, m, ant, p, larg * 1.8f, ROXO, alfa * 0.45f);
            fita(b, m, ant, p, larg, AZUL, alfa * 0.72f);
            fita(b, m, ant, p, larg * 0.38f, BRANCO, alfa);
            ant = p;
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

    private static Vector3f rel(Vec3d p, Vec3d cam) {
        return new Vector3f((float) (p.x - cam.x), (float) (p.y - cam.y), (float) (p.z - cam.z));
    }
}
