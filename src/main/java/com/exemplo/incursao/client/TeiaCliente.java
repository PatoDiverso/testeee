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

final class TeiaCliente {
    // a ordem precisa ser a mesma de Teia
    static final String[] NOMES = {"Balanço", "Prender", "Puxar Inimigo", "Explosão de Teia", "Chute de Teia"};
    private static final int[] recargas = new int[5];
    private static int poder, carga;
    private static Vec3d ancora;
    private static double corda;
    private static int tempo;
    private static boolean antes;

    static void registrar() {
        ClientTickEvents.END_CLIENT_TICK.register(TeiaCliente::tick);
        WorldRenderEvents.AFTER_ENTITIES.register(TeiaCliente::desenharTeia);
        ClientPlayNetworking.registerGlobalReceiver(Teia.ESTADO, (client, handler, buf, sender) -> {
            int[] v = new int[7];
            for (int i = 0; i < v.length; i++) v[i] = buf.readInt();
            client.execute(() -> {
                poder = v[0];
                carga = v[1];
                System.arraycopy(v, 2, recargas, 0, 5);
            });
        });
        HudRenderCallback.EVENT.register((g, delta) -> barra(g));
        TrinketRendererRegistry.registerRenderer(Teia.LUVA_TEIA, (stack, slot, modelo, matrizes, consumidores, luz,
                entidade, a, b, c, d, e, f) -> {
            if (modelo instanceof PlayerEntityModel<?> corpo && entidade instanceof AbstractClientPlayerEntity p)
                LuvaModelo.desenhar(corpo, p, p.getMainArm() == Arm.RIGHT, matrizes, consumidores, luz);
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
    }

    private static void desenharTeia(WorldRenderContext ctx) {
        var p = MinecraftClient.getInstance().player;
        if (ancora == null || p == null || ctx.consumers() == null) return;
        Vec3d camera = ctx.camera().getPos();
        Vec3d mao = p.getLerpedPos(ctx.tickDelta()).add(0, 1.1, 0)
                .add(Vec3d.fromPolar(0, p.getYaw() + 90).multiply(0.35)).subtract(camera);
        Vec3d fim = ancora.subtract(camera);
        TelaMachado.faixa(ctx.consumers().getBuffer(RenderLayer.getLightning()), ctx.matrixStack().peek().getPositionMatrix(),
                mao, fim, fim.subtract(mao).crossProduct(mao).normalize().multiply(0.025), 0xFFFFFF, 220);
    }

    static void enviar(int acao) {
        PacketByteBuf buf = PacketByteBufs.create();
        buf.writeInt(acao);
        ClientPlayNetworking.send(Teia.ACAO, buf);
    }

    private static void barra(DrawContext g) {
        MinecraftClient client = MinecraftClient.getInstance();
        // com o machado na mão, quem aparece é a barra dele
        if (client.player == null || client.options.hudHidden || TelaMachado.segura(client) || DoomCliente.segura(client)
                || !Teia.equipado(client.player)) return;
        ItemStack[] icones = {new ItemStack(Items.STRING), new ItemStack(Items.COBWEB),
                new ItemStack(Items.FISHING_ROD), new ItemStack(Items.SPIDER_EYE), new ItemStack(Items.LEATHER_BOOTS)};
        int meio = TelaMachado.hudX(g), y = TelaMachado.hudY(g);
        g.drawCenteredTextWithShadow(client.textRenderer, "[" + (OrdemAtaques.posicao(OrdemAtaques.teia, poder) + 1) + "/5] " + NOMES[poder], meio, y - 11, 0xFFFF6060);
        for (int i = 0; i < 5; i++) {
            int x = meio - 59 + i * 24, k = OrdemAtaques.teia[i];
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
        g.fill(meio - 59, y + 24, meio + 59, y + 28, 0xB0000000); // carga do shift
        g.fill(meio - 59, y + 24, meio - 59 + 118 * carga / 100, y + 28, 0xFFFFFFFF);
    }
}
