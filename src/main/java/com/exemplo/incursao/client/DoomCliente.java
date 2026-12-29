package com.exemplo.incursao.client;

import com.exemplo.incursao.DoomPoderes;
import dev.emi.trinkets.api.client.TrinketRendererRegistry;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.util.hit.HitResult;

/** Barra de poderes da Luva do Doom. */
final class DoomCliente {
    private static final int[] recargas = new int[5];
    private static int poder;
    private static boolean antes;

    static void registrar() {
        ClientPlayNetworking.registerGlobalReceiver(DoomPoderes.ESTADO, (client, handler, buf, sender) -> {
            int[] v = new int[6];
            for (int i = 0; i < 6; i++) v[i] = buf.readInt();
            client.execute(() -> {
                poder = v[0];
                System.arraycopy(v, 1, recargas, 0, 5);
            });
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
    }

    static boolean segura(MinecraftClient client) { // "usa a luva"
        return client.player != null && DoomPoderes.equipado(client.player);
    }

    private static void tick(MinecraftClient client) {
        var p = client.player;
        boolean apertado = client.options.useKey.isPressed(), clicou = apertado && !antes;
        antes = apertado;
        if (p == null || client.isPaused() || !clicou || client.currentScreen != null) return;
        if (!p.getMainHandStack().isEmpty() || !segura(client) || client.crosshairTarget == null
                || client.crosshairTarget.getType() == HitResult.Type.BLOCK) return; // portas e baús seguem normais
        ClientPlayNetworking.send(DoomPoderes.USAR, PacketByteBufs.create());
    }

    static void trocar() {
        ClientPlayNetworking.send(DoomPoderes.TROCAR, PacketByteBufs.create());
    }

    private static void barra(DrawContext g) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.options.hudHidden || TelaMachado.segura(client) || !segura(client)) return;
        ItemStack[] icones = {new ItemStack(Items.ECHO_SHARD), new ItemStack(Items.SHIELD),
                new ItemStack(Items.LIGHTNING_ROD), new ItemStack(Items.FEATHER), new ItemStack(Items.WITHER_ROSE)};
        int x0 = g.getScaledWindowWidth() - 124, y = TelaMachado.hudY(g);
        g.drawCenteredTextWithShadow(client.textRenderer,
                "[" + (poder + 1) + "/5] " + DoomPoderes.NOMES[poder], x0 + 59, y - 11, 0xFF40FF60);
        for (int i = 0; i < 5; i++) {
            int x = x0 + i * 24;
            g.fill(x, y, x + 22, y + 22, 0xB0001400);
            g.drawBorder(x, y, 22, 22, i == poder ? 0xFF40FF60 : 0xFF1E4A24);
            g.drawItem(icones[i], x + 3, y + 3);
            if (recargas[i] > 0) {
                g.getMatrices().push();
                g.getMatrices().translate(0, 0, 200);
                g.fill(x + 1, y + 1, x + 21, y + 21, 0xC0000000);
                g.drawCenteredTextWithShadow(client.textRenderer, recargas[i] + "s", x + 11, y + 7, 0xFFFFFFFF);
                g.getMatrices().pop();
            }
        }
    }
}
