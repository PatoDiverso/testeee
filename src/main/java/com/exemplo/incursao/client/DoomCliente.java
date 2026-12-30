package com.exemplo.incursao.client;

import com.exemplo.incursao.DoomArquivo;
import com.exemplo.incursao.DoomPoderes;
import dev.emi.trinkets.api.client.TrinketRendererRegistry;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.entity.model.EntityModelLayers;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.util.DefaultSkinHelper;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.util.Identifier;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.RotationAxis;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;

/** Cliente da Manopla do Doom: HUD 8 poderes, menu de teleporte, arcos místicos e hologramas de jogadores. */
final class DoomCliente {
    private static final int TOTAL = DoomPoderes.NOMES.length;
    private static final int[] recargas = new int[TOTAL];
    private static int poder, relogio;
    private static boolean antes;

    private record Arco(Vec3d de, Vec3d ate, int cor, int fim, long semente) {}
    private static final List<Arco> ARCOS = new ArrayList<>();
    private static final java.util.Map<UUID, Integer> CAMPOS = new java.util.HashMap<>();
    private record FendaVis(Vec3d pos, int fim) {}
    private static final List<FendaVis> FENDAS = new ArrayList<>();

    private record EspecimeJogador(UUID uuid, String nick, BlockPos pos) {}
    private static final List<EspecimeJogador> JOGADORES = new ArrayList<>();
    private static final List<BlockPos> PILARES_MOBS = new ArrayList<>();
    private static PlayerEntityModel<?> modeloHolograma;

    static void registrar() {
        ClientPlayNetworking.registerGlobalReceiver(DoomPoderes.ESTADO, (client, handler, buf, sender) -> {
            int p = buf.readInt();
            int n = buf.readInt();
            int[] v = new int[Math.min(TOTAL, n)];
            for (int i = 0; i < n; i++) {
                int val = buf.readInt();
                if (i < v.length) v[i] = val;
            }
            client.execute(() -> {
                poder = p;
                System.arraycopy(v, 0, recargas, 0, v.length);
            });
        });
        ClientPlayNetworking.registerGlobalReceiver(DoomPoderes.ABRIR_MENU,
                (client, handler, buf, sender) -> client.execute(() -> client.setScreen(new TelaDoom())));
        ClientPlayNetworking.registerGlobalReceiver(DoomPoderes.ARCO, (client, handler, buf, sender) -> {
            Vec3d de = new Vec3d(buf.readDouble(), buf.readDouble(), buf.readDouble());
            Vec3d ate = new Vec3d(buf.readDouble(), buf.readDouble(), buf.readDouble());
            int cor = buf.readInt(), duracao = buf.readInt();
            client.execute(() -> ARCOS.add(new Arco(de, ate, cor, relogio + duracao, RNG.nextLong())));
        });
        ClientPlayNetworking.registerGlobalReceiver(DoomPoderes.CAMPO_SYNC, (client, handler, buf, sender) -> {
            UUID dono = buf.readUuid();
            int ticks = buf.readInt();
            client.execute(() -> {
                if (ticks > 0) CAMPOS.put(dono, relogio + ticks);
                else CAMPOS.remove(dono);
            });
        });
        ClientPlayNetworking.registerGlobalReceiver(DoomPoderes.FENDA_SYNC, (client, handler, buf, sender) -> {
            Vec3d pos = new Vec3d(buf.readDouble(), buf.readDouble(), buf.readDouble());
            int ticks = buf.readInt();
            client.execute(() -> FENDAS.add(new FendaVis(pos, relogio + ticks)));
        });
        ClientPlayNetworking.registerGlobalReceiver(DoomArquivo.SYNC_ESPECIES, (client, handler, buf, sender) -> {
            int n = buf.readInt();
            List<EspecimeJogador> lista = new ArrayList<>(n);
            for (int i = 0; i < n; i++) {
                UUID uuid = buf.readUuid();
                String nick = buf.readString();
                BlockPos pos = buf.readBlockPos();
                lista.add(new EspecimeJogador(uuid, nick, pos));
            }
            int mCount = buf.readableBytes() >= 4 ? buf.readInt() : 0;
            List<BlockPos> mobsPos = new ArrayList<>(mCount);
            for (int i = 0; i < mCount; i++) mobsPos.add(buf.readBlockPos());
            client.execute(() -> {
                JOGADORES.clear();
                JOGADORES.addAll(lista);
                PILARES_MOBS.clear();
                PILARES_MOBS.addAll(mobsPos);
            });
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            ARCOS.clear();
            JOGADORES.clear();
            PILARES_MOBS.clear();
            CAMPOS.clear();
            FENDAS.clear();
        });
        ClientTickEvents.END_CLIENT_TICK.register(DoomCliente::tick);
        TrinketRendererRegistry.registerRenderer(DoomPoderes.MANOPLA, (stack, slot, modelo, matrizes, consumidores, luz,
                entidade, a, b, c, d, e, f) -> {
            if (modelo instanceof PlayerEntityModel<?> corpo && entidade instanceof AbstractClientPlayerEntity p) {
                DoomLuvaModelo.desenhar(corpo, p, true, matrizes, consumidores, luz);
                DoomLuvaModelo.desenhar(corpo, p, false, matrizes, consumidores, luz);
            }
        });
        HudRenderCallback.EVENT.register((g, delta) -> barra(g));
        WorldRenderEvents.AFTER_ENTITIES.register(DoomCliente::desenharMundo);
    }

    static boolean segura(MinecraftClient client) {
        return client.player != null && DoomPoderes.equipado(client.player);
    }

    private static void tick(MinecraftClient client) {
        if (!client.isPaused()) relogio++;
        ARCOS.removeIf(a -> relogio >= a.fim());
        CAMPOS.values().removeIf(fim -> relogio >= fim);
        FENDAS.removeIf(f -> relogio >= f.fim());
        var p = client.player;
        boolean apertado = client.options.useKey.isPressed(), clicou = apertado && !antes;
        antes = apertado;
        if (p == null || client.isPaused() || !clicou || client.currentScreen != null) return;
        if (!p.getMainHandStack().isEmpty() || !segura(client) || client.crosshairTarget == null
                || client.crosshairTarget.getType() == HitResult.Type.BLOCK) return;
        ClientPlayNetworking.send(DoomPoderes.USAR, PacketByteBufs.create());
    }

    static void trocar() {
        poder = OrdemAtaques.proximo(OrdemAtaques.doom, poder);
        var buf = PacketByteBufs.create();
        buf.writeInt(poder);
        ClientPlayNetworking.send(DoomPoderes.DEFINIR, buf);
    }

    private static final Random RNG = new Random();
    private static final ItemStack[] ICONES = {
            new ItemStack(Items.ECHO_SHARD),       // 0 Rajada Mística
            new ItemStack(Items.SHIELD),           // 1 Campo de Força
            new ItemStack(Items.LIGHTNING_ROD),    // 2 Tempestade
            new ItemStack(Items.FEATHER),          // 3 Ascensão
            new ItemStack(Items.ENDER_EYE),        // 4 Fenda Arcana
            new ItemStack(Items.SPAWNER),          // 5 Colheita de Espécie
            new ItemStack(Items.ENDER_PEARL),      // 6 Portal de Doom
            new ItemStack(Items.NETHERITE_SCRAP)   // 7 Punho de Latveria
    };

    private static void barra(DrawContext g) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.options.hudHidden || TelaMachado.segura(client) || !segura(client)) return;
        ItemStack[] icones = ICONES;
        int cols = 4;
        int x0 = g.getScaledWindowWidth() - 104;
        int yBase = TelaMachado.hudY(g) - 24;
        String titulo = "[" + (OrdemAtaques.posicao(OrdemAtaques.doom, poder) + 1) + "/" + TOTAL + "] " + DoomPoderes.NOMES[poder];
        int tw = client.textRenderer.getWidth(titulo);
        int tx = Math.min(g.getScaledWindowWidth() - tw / 2 - 4, x0 + 47);
        g.drawCenteredTextWithShadow(client.textRenderer, titulo, tx, yBase - 11, 0xFF40FF70);
        for (int i = 0; i < TOTAL; i++) {
            int col = i % cols;
            int row = i / cols;
            int x = x0 + col * 24;
            int y = yBase + row * 24;
            int k = OrdemAtaques.doom[i];
            g.fill(x, y, x + 22, y + 22, 0xB8001806);
            g.drawBorder(x, y, 22, 22, k == poder ? 0xFF40FF70 : 0xFF1D4F28);
            g.drawItem(icones[k], x + 3, y + 3);
            if (recargas[k] > 0) {
                g.getMatrices().push();
                g.getMatrices().translate(0, 0, 200);
                g.fill(x + 1, y + 1, x + 21, y + 21, 0xC0000000);
                g.drawCenteredTextWithShadow(client.textRenderer, recargas[k] + "s", x + 11, y + 7, 0xFFFFFFFF);
                g.getMatrices().pop();
            }
        }
        if (poder == 6) {
            g.drawCenteredTextWithShadow(client.textRenderer, "§aShift+Clique: Menu",
                    x0 + 47, yBase + 49, 0xFF80FF98);
        }
    }

    private static void desenharMundo(WorldRenderContext ctx) {
        if (ctx.consumers() == null) return;
        desenharArcos(ctx);
        desenharCampos(ctx);
        desenharFendas(ctx);
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.world != null && client.world.getRegistryKey().equals(DoomArquivo.DOOM)) {
            desenharHologramas(ctx, client);
        }
    }

    /** Cúpula 3D de energia verde translúcida em volta de quem ativou o Campo de Força. */
    private static void desenharCampos(WorldRenderContext ctx) {
        if (CAMPOS.isEmpty()) return;
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.world == null) return;
        Vec3d cam = ctx.camera().getPos();
        Matrix4f m = ctx.matrixStack().peek().getPositionMatrix();
        VertexConsumer vc = ctx.consumers().getBuffer(RenderLayer.getLightning());
        float t = relogio + ctx.tickDelta();
        for (var entry : CAMPOS.entrySet()) {
            var dono = client.world.getPlayerByUuid(entry.getKey());
            if (dono == null || !dono.isAlive()) continue;
            Vec3d c = dono.getLerpedPos(ctx.tickDelta()).add(0, 1.0, 0).subtract(cam);
            float r = 2.6f;
            // 3 meridianos + 3 anéis horizontais girando (estilo escudo geodésico de Latveria)
            for (int h = -1; h <= 1; h++) {
                double y = c.y + h * 0.95;
                double rh = Math.sqrt(Math.max(0.2, r * r - (h * 0.95) * (h * 0.95)));
                desenharRunaHex(vc, m, c.x, y, c.z, t * (h == 0 ? 0.04 : -0.03) + h, 0x35FF60, (float) rh, 150);
            }
            for (int k = 0; k < 3; k++) {
                double ang = t * 0.025 + k * Math.PI / 3.0;
                double nx = Math.cos(ang), nz = Math.sin(ang);
                for (int s = 0; s < 12; s++) {
                    double a1 = s * Math.PI * 2 / 12, a2 = (s + 1) * Math.PI * 2 / 12;
                    Vec3d p1 = new Vec3d(c.x + nx * Math.cos(a1) * r, c.y + Math.sin(a1) * r, c.z + nz * Math.cos(a1) * r);
                    Vec3d p2 = new Vec3d(c.x + nx * Math.cos(a2) * r, c.y + Math.sin(a2) * r, c.z + nz * Math.cos(a2) * r);
                    TelaMachado.faixa(vc, m, p1, p2, new Vec3d(0, 0.055, 0), 0x45FF80, 115);
                }
            }
        }
    }

    /** Singularidade verde giratória para a nova habilidade Fenda Arcana. */
    private static void desenharFendas(WorldRenderContext ctx) {
        if (FENDAS.isEmpty()) return;
        Vec3d cam = ctx.camera().getPos();
        Matrix4f m = ctx.matrixStack().peek().getPositionMatrix();
        VertexConsumer vc = ctx.consumers().getBuffer(RenderLayer.getLightning());
        float t = relogio + ctx.tickDelta();
        for (FendaVis f : FENDAS) {
            Vec3d c = f.pos().subtract(cam);
            float pulso = 1.6f + 0.35f * (float) Math.sin(t * 0.35);
            desenharRunaHex(vc, m, c.x, c.y, c.z, t * 0.12, 0x35FF60, pulso, 220);
            desenharRunaHex(vc, m, c.x, c.y + 0.4, c.z, -t * 0.10, 0xA0FFC0, pulso * 0.65f, 200);
            desenharRunaHex(vc, m, c.x, c.y - 0.4, c.z, t * 0.15, 0x10B038, pulso * 0.85f, 190);
        }
    }

    private static void desenharArcos(WorldRenderContext ctx) {
        if (ARCOS.isEmpty()) return;
        Vec3d camera = ctx.camera().getPos();
        Matrix4f m = ctx.matrixStack().peek().getPositionMatrix();
        VertexConsumer vc = ctx.consumers().getBuffer(RenderLayer.getLightning());
        for (Arco a : ARCOS) {
            RNG.setSeed(a.semente() + relogio / 2);
            Random r = RNG;
            Vec3d de = a.de().subtract(camera), ate = a.ate().subtract(camera);
            float brilho = Math.min(1f, (a.fim() - relogio) / 5f);
            List<Vec3d> pontos = new ArrayList<>();
            pontos.add(de);
            quebrar(pontos, de, ate, Math.min(1.6, de.distanceTo(ate) * 0.10), 4, r);
            for (int i = 1; i < pontos.size(); i++) {
                Vec3d p1 = pontos.get(i - 1), p2 = pontos.get(i);
                Vec3d lado = p2.subtract(p1).crossProduct(p1);
                if (lado.lengthSquared() < 1e-6) continue;
                lado = lado.normalize();
                TelaMachado.faixa(vc, m, p1, p2, lado.multiply(0.32), a.cor(), (int) (36 * brilho));
                TelaMachado.faixa(vc, m, p1, p2, lado.multiply(0.14), a.cor(), (int) (110 * brilho));
                TelaMachado.faixa(vc, m, p1, p2, lado.multiply(0.055), 0xE0FFE8, (int) (255 * brilho));
            }
        }
    }

    private static void quebrar(List<Vec3d> pontos, Vec3d de, Vec3d ate, double desvio, int nivel, Random r) {
        if (nivel == 0) {
            pontos.add(ate);
            return;
        }
        Vec3d meio = de.lerp(ate, 0.5).add((r.nextDouble() - 0.5) * desvio,
                (r.nextDouble() - 0.5) * desvio, (r.nextDouble() - 0.5) * desvio);
        quebrar(pontos, de, meio, desvio / 2, nivel - 1, r);
        quebrar(pontos, meio, ate, desvio / 2, nivel - 1, r);
    }

    /** Renderiza anéis rúnicos nos pilares de mobs e jogadores, etiquetas de setor e hologramas com skin real. */
    private static void desenharHologramas(WorldRenderContext ctx, MinecraftClient client) {
        if (JOGADORES.isEmpty() && PILARES_MOBS.isEmpty()) return;
        Vec3d cam = ctx.camera().getPos();
        MatrixStack m = ctx.matrixStack();
        float t = relogio + ctx.tickDelta();
        Matrix4f matBase = m.peek().getPositionMatrix();
        VertexConsumer vcRuna = ctx.consumers().getBuffer(RenderLayer.getLightning());

        // Anéis rúnicos hexagonais verdes também nos pilares de MOBS
        for (int i = 0; i < PILARES_MOBS.size(); i++) {
            BlockPos bp = PILARES_MOBS.get(i);
            desenharRunaHex(vcRuna, matBase, bp.getX() + 0.5 - cam.x, bp.getY() + 0.08 - cam.y,
                    bp.getZ() + 0.5 - cam.z, t * 0.03 + i, 0x35FF60);
        }

        // Placas flutuantes de setor acima do centro dos arcos
        if (!PILARES_MOBS.isEmpty()) {
            desenharEtiqueta(client, m, ctx, cam, 0.5, 106.5, -13.5, "§a§lSETOR: ESPÉCIES (" + PILARES_MOBS.size() + ")");
        }
        if (!JOGADORES.isEmpty()) {
            EspecimeJogador primeiro = JOGADORES.get(0);
            desenharEtiqueta(client, m, ctx, cam, primeiro.pos().getX() + 0.5,
                    primeiro.pos().getY() + 4.8, primeiro.pos().getZ() + 0.5,
                    "§b§lSETOR: JOGADORES (" + JOGADORES.size() + ")");
        }

        if (JOGADORES.isEmpty()) return;
        if (modeloHolograma == null) {
            modeloHolograma = new PlayerEntityModel<>(
                    client.getEntityModelLoader().getModelPart(EntityModelLayers.PLAYER), false);
            modeloHolograma.child = false;
        }

        for (int i = 0; i < JOGADORES.size(); i++) {
            EspecimeJogador ej = JOGADORES.get(i);
            Identifier skin = DefaultSkinHelper.getTexture(ej.uuid());
            if (client.getNetworkHandler() != null) {
                PlayerListEntry entry = client.getNetworkHandler().getPlayerListEntry(ej.uuid());
                if (entry != null) skin = entry.getSkinTexture();
            }
            double bob = Math.sin(t * 0.08 + i) * 0.12;
            double x = ej.pos().getX() + 0.5 - cam.x;
            double y = ej.pos().getY() + 1.55 + bob - cam.y;
            double z = ej.pos().getZ() + 0.5 - cam.z;
            double dx = 0.5 - (ej.pos().getX() + 0.5);
            double dz = 0.5 - (ej.pos().getZ() + 0.5);
            float yaw = (float) Math.toDegrees(Math.atan2(dz, dx)) - 90f;

            // Anel rúnico hexagonal verde emissivo na base do pilar (referência imagem 3)
            desenharRunaHex(vcRuna, matBase, ej.pos().getX() + 0.5 - cam.x,
                    ej.pos().getY() + 0.08 - cam.y, ej.pos().getZ() + 0.5 - cam.z, t * 0.03 + i, 0x35FF60);

            // Modelo do jogador com a skin dele
            m.push();
            m.translate(x, y, z);
            m.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(-yaw + 180f));
            m.scale(-0.9375f, -0.9375f, 0.9375f);
            VertexConsumer vc = ctx.consumers().getBuffer(RenderLayer.getEntityTranslucent(skin));
            modeloHolograma.render(m, vc, LightmapTextureManager.MAX_LIGHT_COORDINATE,
                    OverlayTexture.DEFAULT_UV, 0.72f, 1.0f, 0.78f, 0.95f);
            m.pop();

            // Nick flutuando acima da cabeça dentro do pilar
            desenharEtiqueta(client, m, ctx, cam, ej.pos().getX() + 0.5,
                    ej.pos().getY() + 2.8 + bob, ej.pos().getZ() + 0.5, ej.nick());
        }
    }

    private static void desenharRunaHex(VertexConsumer vc, Matrix4f mat, double bx, double by, double bz, double giro, int cor) {
        desenharRunaHex(vc, mat, bx, by, bz, giro, cor, 1.15f, 175);
    }

    private static void desenharRunaHex(VertexConsumer vc, Matrix4f mat, double bx, double by, double bz,
                                        double giro, int cor, float raio, int alfa) {
        for (int seg = 0; seg < 6; seg++) {
            double a1 = giro + seg * Math.PI / 3.0;
            double a2 = giro + (seg + 1) * Math.PI / 3.0;
            Vec3d p1 = new Vec3d(bx + Math.cos(a1) * raio, by, bz + Math.sin(a1) * raio);
            Vec3d p2 = new Vec3d(bx + Math.cos(a2) * raio, by, bz + Math.sin(a2) * raio);
            TelaMachado.faixa(vc, mat, p1, p2, new Vec3d(0, 0.08, 0), cor, alfa);
        }
    }

    private static void desenharEtiqueta(MinecraftClient client, MatrixStack m, WorldRenderContext ctx,
                                         Vec3d cam, double wx, double wy, double wz, String label) {
        m.push();
        m.translate(wx - cam.x, wy - cam.y, wz - cam.z);
        m.multiply(ctx.camera().getRotation());
        m.scale(-0.028f, -0.028f, 0.028f);
        Matrix4f mat = m.peek().getPositionMatrix();
        float w = client.textRenderer.getWidth(label) / 2f;
        client.textRenderer.draw(label, -w, 0f, 0xFF80FF98, false, mat, ctx.consumers(),
                TextRenderer.TextLayerType.NORMAL, 0x66001A08, LightmapTextureManager.MAX_LIGHT_COORDINATE);
        m.pop();
    }
}
