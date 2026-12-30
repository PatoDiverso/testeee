package com.exemplo.incursao.client;

import com.exemplo.incursao.Teia;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import dev.emi.trinkets.api.client.TrinketRendererRegistry;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.util.Arm;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.network.PacketByteBuf;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Vec3d;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class TeiaCliente {
    // a ordem precisa ser a mesma de Teia
    static final String[] NOMES = {"Balanço", "Prender", "Puxar Inimigo", "Explosão de Teia", "Chute de Teia", "Teia de Impacto"};
    private static final int[] recargas = new int[6];
    private static int poder, carga;
    private static Vec3d ancora;
    private static double corda;
    private static int tempo;
    private static boolean antes, puloAntes, usouDuploPulo;
    private static final Map<UUID, Vec3d> BALANCOS_OUTROS = new HashMap<>();
    private static final Map<UUID, Integer> CAMBALHOTA = new HashMap<>();
    private static final int DURACAO_FLIP = 14;
    private static boolean temPoderAranha;

    /** Progresso de 0..1 da cambalhota acrobática; -1 se não estiver girando. */
    public static float progressoCambalhota(UUID uuid) {
        Integer t = CAMBALHOTA.get(uuid);
        return t == null ? -1f : 1f - (t / (float) DURACAO_FLIP);
    }

    static void registrar() {
        ClientTickEvents.END_CLIENT_TICK.register(TeiaCliente::tick);
        WorldRenderEvents.AFTER_ENTITIES.register(TeiaCliente::desenharTeia);
        ClientPlayNetworking.registerGlobalReceiver(Teia.ESTADO, (client, handler, buf, sender) -> {
            int[] v = new int[8];
            for (int i = 0; i < v.length && buf.readableBytes() >= 4; i++) v[i] = buf.readInt();
            client.execute(() -> {
                poder = v[0];
                carga = v[1];
                System.arraycopy(v, 2, recargas, 0, Math.min(6, v.length - 2));
            });
        });
        ClientPlayNetworking.registerGlobalReceiver(Teia.BALANCO_SYNC, (client, handler, buf, sender) -> {
            UUID dono = buf.readUuid();
            boolean ativa = buf.readBoolean();
            Vec3d ponto = ativa ? new Vec3d(buf.readDouble(), buf.readDouble(), buf.readDouble()) : null;
            client.execute(() -> {
                if (ativa && ponto != null) BALANCOS_OUTROS.put(dono, ponto);
                else BALANCOS_OUTROS.remove(dono);
            });
        });
        ClientPlayNetworking.registerGlobalReceiver(com.exemplo.incursao.AranhaPoderes.SYNC, (client, handler, buf, sender) -> {
            boolean tem = buf.readBoolean();
            client.execute(() -> temPoderAranha = tem);
        });
        ClientPlayNetworking.registerGlobalReceiver(com.exemplo.incursao.AranhaPoderes.DUPLO_PULO, (client, handler, buf, sender) -> {
            UUID dono = buf.readUuid();
            client.execute(() -> CAMBALHOTA.put(dono, DURACAO_FLIP));
        });
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.DISCONNECT
                .register((handler, client) -> {
                    BALANCOS_OUTROS.clear();
                    CAMBALHOTA.clear();
                    temPoderAranha = false;
                });
        HudRenderCallback.EVENT.register((g, delta) -> barra(g));
        TrinketRendererRegistry.registerRenderer(Teia.LUVA_TEIA, (stack, slot, modelo, matrizes, consumidores, luz,
                entidade, a, b, c, d, e, f) -> {
            if (modelo instanceof PlayerEntityModel<?> corpo && entidade instanceof AbstractClientPlayerEntity p)
                LuvaModelo.desenhar(corpo, p, p.getMainArm() == Arm.RIGHT, matrizes, consumidores, luz);
        });
        TrinketRendererRegistry.registerRenderer(com.exemplo.incursao.AranhaPoderes.TRAJE_ARANHA,
                (stack, slot, modelo, matrizes, consumidores, luz, entidade, a, b, c, d, e, f) -> {
                    if (modelo instanceof PlayerEntityModel<?> corpo && entidade instanceof AbstractClientPlayerEntity p)
                        AranhaTrajeModelo.desenhar(corpo, p, matrizes, consumidores, luz);
                });
    }

    static void trocar(MinecraftClient client) {
        if (client.player == null || !Teia.equipado(client.player)) return;
        poder = OrdemAtaques.proximo(OrdemAtaques.teia, poder);
        enviar(10 + poder);
    }

    /** Botão direito com a mão vazia; no Balanço, segurar mantém a teia presa. */
    private static void tick(MinecraftClient client) {
        var p = client.player;
        boolean apertado = client.options.useKey.isPressed(), clicou = apertado && !antes;
        antes = apertado;
        if (p == null || client.isPaused()) {
            if (p == null) ancora = null;
            return;
        }
        boolean pode = client.currentScreen == null && p.getMainHandStack().isEmpty() && p.isAlive()
                && !p.isSpectator() && Teia.equipado(p);

        // Atualiza timer das cambalhotas ativas
        if (!client.isPaused() && !CAMBALHOTA.isEmpty()) {
            CAMBALHOTA.replaceAll((u, t) -> t - 1);
            CAMBALHOTA.values().removeIf(t -> t <= 0);
        }

        // Duplo pulo acrobático com cambalhota no ar (poderes biológicos do Homem-Aranha)
        boolean puloApertado = client.options.jumpKey.isPressed();
        boolean puloClicou = puloApertado && !puloAntes;
        puloAntes = puloApertado;
        if (p.isOnGround() || p.isTouchingWater() || p.horizontalCollision) {
            usouDuploPulo = false;
        } else if (temPoderAranha && puloClicou && !usouDuploPulo && client.currentScreen == null
                && !p.hasVehicle() && !p.getAbilities().flying && !p.isFallFlying() && ancora == null) {
            usouDuploPulo = true;
            Vec3d vel = p.getVelocity();
            Vec3d frente = Vec3d.fromPolar(0, p.getYaw()).multiply(0.42);
            p.setVelocity(vel.x * 0.7 + frente.x, Math.max(0.72, vel.y + 0.58), vel.z * 0.7 + frente.z);
            p.fallDistance = 0f;
            CAMBALHOTA.put(p.getUuid(), DURACAO_FLIP);
            p.playSound(SoundEvents.ENTITY_BAT_TAKEOFF, 0.8f, 1.35f);
            ClientPlayNetworking.send(com.exemplo.incursao.AranhaPoderes.DUPLO_PULO, PacketByteBufs.create());
        }

        // Escalar paredes: só para quem adquiriu os poderes biológicos do Homem-Aranha (Aranha Radioativa)
        if (temPoderAranha && p.isAlive() && !p.isSpectator() && !p.hasVehicle()
                && !p.getAbilities().flying && p.horizontalCollision) {
            Vec3d vel = p.getVelocity();
            if (p.isSneaking()) {
                p.setVelocity(vel.x * 0.5, 0.0, vel.z * 0.5); // gruda na parede parado
                p.fallDistance = 0f;
            } else if (p.input.pressingForward || p.input.jumping) {
                p.setVelocity(vel.x, Math.max(vel.y, 0.24), vel.z); // sobe a parede
                p.fallDistance = 0f;
            }
        }

        if (ancora != null) {
            tempo++;
            if (!pode || !apertado || poder != 0 || p.hasVehicle() || (tempo > 10 && p.isOnGround())) soltar(p);
            else balancar(p);
            return;
        }
        if (!pode || !clicou || client.crosshairTarget == null) return;
        var mira = client.crosshairTarget.getType();
        // bloco ao alcance da mão (porta, baú) continua funcionando normalmente
        if (mira == HitResult.Type.BLOCK || (poder == 0 && mira == HitResult.Type.ENTITY)) return;
        if (poder != 0) {
            enviar(1);
            return;
        }
        HitResult alvo = p.raycast(48, 1f, false);
        if (alvo.getType() != HitResult.Type.BLOCK) {
            p.sendMessage(Text.literal("§7Nada para prender a teia."), true);
            return;
        }
        ancora = alvo.getPos();
        corda = Math.max(3, ancora.distanceTo(p.getPos()) * 0.9); // um pouco menor: tira você do chão
        tempo = 0;
        if (p.isOnGround()) p.setVelocity(p.getVelocity().add(0, 0.6, 0));
        p.playSound(SoundEvents.ENTITY_FISHING_BOBBER_THROW, 1f, 0.6f);
        enviar(2);
        enviarBalanco(true, ancora);
    }

    /** Pêndulo: a corda não estica, então só sobra a velocidade em volta do ponto preso. */
    private static void balancar(ClientPlayerEntity p) {
        Vec3d fio = ancora.subtract(p.getPos());
        double dist = fio.length();
        Vec3d v = p.getVelocity().multiply(1.07, 1.02, 1.07); // compensa o atrito do ar do jogo
        if (p.input.pressingForward) v = v.add(Vec3d.fromPolar(0, p.getYaw()).multiply(0.04));
        if (dist > corda) {
            Vec3d n = fio.multiply(1 / dist);
            double fugindo = v.dotProduct(n);
            if (fugindo < 0) v = v.subtract(n.multiply(fugindo));
            v = v.add(n.multiply(Math.min(0.4, (dist - corda) * 0.15)));
        }
        if (v.length() > 2.2) v = v.normalize().multiply(2.2);
        p.setVelocity(v);
        corda = Math.max(3, corda - 0.05); // recolhe devagar
        if (tempo % 10 == 0) enviar(2); // avisa o servidor para não dar dano de queda
    }

    private static void soltar(ClientPlayerEntity p) {
        ancora = null;
        if (!p.isOnGround()) p.setVelocity(p.getVelocity().multiply(1.1).add(0, 0.25, 0)); // impulso ao soltar
        if (Teia.equipado(p)) enviar(2);
        enviarBalanco(false, Vec3d.ZERO);
    }

    private static void enviarBalanco(boolean ativa, Vec3d ponto) {
        PacketByteBuf buf = PacketByteBufs.create();
        buf.writeBoolean(ativa);
        if (ativa) {
            buf.writeDouble(ponto.x);
            buf.writeDouble(ponto.y);
            buf.writeDouble(ponto.z);
        }
        ClientPlayNetworking.send(Teia.BALANCO_SYNC, buf);
    }

    private static void desenharTeia(WorldRenderContext ctx) {
        var mc = MinecraftClient.getInstance();
        var p = mc.player;
        if (p == null || ctx.consumers() == null) return;
        if (ancora == null && BALANCOS_OUTROS.isEmpty()) return;
        Vec3d camera = ctx.camera().getPos();
        var vc = ctx.consumers().getBuffer(RenderLayer.getLightning());
        var mat = ctx.matrixStack().peek().getPositionMatrix();

        // Sua própria teia de balanço
        if (ancora != null) {
            desenharFio(vc, mat, p, ancora, camera, ctx.tickDelta());
        }
        // Teia de balanço dos OUTROS jogadores no multiplayer
        if (mc.world != null && !BALANCOS_OUTROS.isEmpty()) {
            for (var it = BALANCOS_OUTROS.entrySet().iterator(); it.hasNext(); ) {
                var entry = it.next();
                var outro = mc.world.getPlayerByUuid(entry.getKey());
                if (outro == null || !outro.isAlive()) {
                    it.remove();
                    continue;
                }
                desenharFio(vc, mat, outro, entry.getValue(), camera, ctx.tickDelta());
            }
        }
    }

    private static void desenharFio(net.minecraft.client.render.VertexConsumer vc, org.joml.Matrix4f mat,
                                    net.minecraft.entity.player.PlayerEntity dono, Vec3d ponto,
                                    Vec3d camera, float delta) {
        Vec3d mao = dono.getLerpedPos(delta).add(0, 1.1, 0)
                .add(Vec3d.fromPolar(0, dono.getYaw() + 90).multiply(0.35)).subtract(camera);
        Vec3d fim = ponto.subtract(camera);
        Vec3d lado = fim.subtract(mao).crossProduct(mao);
        if (lado.lengthSquared() < 1e-6) return;
        TelaMachado.faixa(vc, mat, mao, fim, lado.normalize().multiply(0.03), 0xFFFFFF, 225);
    }

    static void enviar(int acao) {
        PacketByteBuf buf = PacketByteBufs.create();
        buf.writeInt(acao);
        ClientPlayNetworking.send(Teia.ACAO, buf);
    }

    private static final ItemStack[] ICONES = {new ItemStack(Items.STRING), new ItemStack(Items.COBWEB),
            new ItemStack(Items.FISHING_ROD), new ItemStack(Items.SPIDER_EYE), new ItemStack(Items.LEATHER_BOOTS),
            new ItemStack(Items.SNOWBALL)};

    private static void barra(DrawContext g) {
        MinecraftClient client = MinecraftClient.getInstance();
        // com o machado na mão, quem aparece é a barra dele
        if (client.player == null || client.options.hudHidden || TelaMachado.segura(client) || DoomCliente.segura(client)
                || !Teia.equipado(client.player)) return;
        ItemStack[] icones = ICONES;
        int largura = 6 * 24 - 2;
        int meio = g.getScaledWindowWidth() - largura / 2 - 6;
        int y = TelaMachado.hudY(g);
        int x0 = meio - largura / 2;
        g.drawCenteredTextWithShadow(client.textRenderer,
                "[" + (OrdemAtaques.posicao(OrdemAtaques.teia, poder) + 1) + "/6] " + NOMES[poder], meio, y - 11, 0xFFFF6060);
        for (int i = 0; i < 6; i++) {
            int x = x0 + i * 24, k = OrdemAtaques.teia[i];
            g.fill(x, y, x + 22, y + 22, 0xB0200000);
            g.drawBorder(x, y, 22, 22, k == poder ? 0xFFFF6060 : 0xFF603030);
            g.drawItem(icones[k], x + 3, y + 3);
            if (recargas[k] > 0) {
                g.getMatrices().push();
                g.getMatrices().translate(0, 0, 200); // por cima do ícone
                g.fill(x + 1, y + 1, x + 21, y + 21, 0xC0000000);
                g.drawCenteredTextWithShadow(client.textRenderer, recargas[k] + "s", x + 11, y + 7, 0xFFFFFFFF);
                g.getMatrices().pop();
            }
        }
        g.fill(x0, y + 24, x0 + largura, y + 28, 0xB0000000); // carga do shift
        g.fill(x0, y + 24, x0 + largura * carga / 100, y + 28, 0xFFFFFFFF);
    }
}
