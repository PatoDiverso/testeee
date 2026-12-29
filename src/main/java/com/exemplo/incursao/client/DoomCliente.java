package com.exemplo.incursao.client;

import com.exemplo.incursao.DoomPoderes;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;

/** Barra de poderes da Manopla do Doom. */
final class DoomCliente {
    private static final int[] recargas = new int[5];

    static void registrar() {
        ClientPlayNetworking.registerGlobalReceiver(DoomPoderes.ESTADO, (client, handler, buf, sender) -> {
            int[] v = new int[5];
            for (int i = 0; i < 5; i++) v[i] = buf.readInt();
            client.execute(() -> System.arraycopy(v, 0, recargas, 0, 5));
        });
        HudRenderCallback.EVENT.register((g, delta) -> barra(g));
    }

    private static ItemStack manopla(MinecraftClient client) {
        if (client.player == null) return ItemStack.EMPTY;
        ItemStack s = client.player.getMainHandStack();
        if (s.isOf(DoomPoderes.MANOPLA)) return s;
        s = client.player.getOffHandStack();
        return s.isOf(DoomPoderes.MANOPLA) ? s : ItemStack.EMPTY;
    }

    static boolean segura(MinecraftClient client) {
        return !manopla(client).isEmpty();
    }

    static void trocar() {
        ClientPlayNetworking.send(DoomPoderes.TROCAR, PacketByteBufs.create());
    }

    private static void barra(DrawContext g) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.options.hudHidden || TelaMachado.segura(client) || !segura(client)) return;
        int poder = manopla(client).hasNbt() ? Math.floorMod(manopla(client).getNbt().getInt("poder"), 5) : 0;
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
