package com.exemplo.incursao.client;

import com.exemplo.incursao.Teia;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.network.PacketByteBuf;
import org.lwjgl.glfw.GLFW;

final class TeiaCliente {
    // a ordem precisa ser a mesma de Teia
    private static final String[] NOMES = {"Balanço", "Prender", "Puxar Inimigo", "Explosão de Teia"};
    private static final int[] recargas = new int[4];
    private static int poder, carga;

    static void registrar() {
        KeyBinding tecla = KeyBindingHelper.registerKeyBinding(
                new KeyBinding("Atirar teia", GLFW.GLFW_KEY_G, "key.categories.misc"));
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (tecla.wasPressed()) if (client.player != null) enviar(1);
        });
        ClientPlayNetworking.registerGlobalReceiver(Teia.ESTADO, (client, handler, buf, sender) -> {
            int[] v = new int[6];
            for (int i = 0; i < v.length; i++) v[i] = buf.readInt();
            client.execute(() -> {
                poder = v[0];
                carga = v[1];
                System.arraycopy(v, 2, recargas, 0, 4);
            });
        });
        HudRenderCallback.EVENT.register((g, delta) -> barra(g));
    }

    static void enviar(int acao) {
        PacketByteBuf buf = PacketByteBufs.create();
        buf.writeInt(acao);
        ClientPlayNetworking.send(Teia.ACAO, buf);
    }

    private static void barra(DrawContext g) {
        MinecraftClient client = MinecraftClient.getInstance();
        // com o machado na mão, quem aparece é a barra dele
        if (client.player == null || client.options.hudHidden || TelaMachado.segura(client)
                || !Teia.equipado(client.player)) return;
        ItemStack[] icones = {new ItemStack(Items.STRING), new ItemStack(Items.COBWEB),
                new ItemStack(Items.FISHING_ROD), new ItemStack(Items.SPIDER_EYE)};
        int meio = g.getScaledWindowWidth() / 2, y = g.getScaledWindowHeight() - 92;
        g.drawCenteredTextWithShadow(client.textRenderer, "[" + (poder + 1) + "/4] " + NOMES[poder], meio, y - 11, 0xFFFF6060);
        for (int i = 0; i < 4; i++) {
            int x = meio - 47 + i * 24;
            g.fill(x, y, x + 22, y + 22, 0xB0200000);
            g.drawBorder(x, y, 22, 22, i == poder ? 0xFFFF6060 : 0xFF603030);
            g.drawItem(icones[i], x + 3, y + 3);
            if (recargas[i] > 0) {
                g.getMatrices().push();
                g.getMatrices().translate(0, 0, 200); // por cima do ícone
                g.fill(x + 1, y + 1, x + 21, y + 21, 0xC0000000);
                g.drawCenteredTextWithShadow(client.textRenderer, recargas[i] + "s", x + 11, y + 7, 0xFFFFFFFF);
                g.getMatrices().pop();
            }
        }
        g.fill(meio - 47, y + 24, meio + 47, y + 28, 0xB0000000); // carga do shift
        g.fill(meio - 47, y + 24, meio - 47 + 94 * carga / 100, y + 28, 0xFFFFFFFF);
    }
}
