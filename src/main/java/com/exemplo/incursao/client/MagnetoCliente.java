package com.exemplo.incursao.client;

import com.exemplo.incursao.MagnetoPoderes;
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
import net.minecraft.network.PacketByteBuf;
import net.minecraft.util.hit.HitResult;

/** Lado do cliente das Luvas do Magneto: controles, HUD de poderes e renderizador 3D das duas luvas. */
final class MagnetoCliente {
    static final String[] NOMES = {
            "Controle Magnético",
            "Campo de Repulsão",
            "Prisão Magnética",
            "Chuva de Metal",
            "Manipulação Gravitacional",
            "Domínio Magnético"
    };
    private static final int[] recargas = new int[6];
    private static int poder, carga;
    private static boolean antes;

    static void registrar() {
        ClientTickEvents.END_CLIENT_TICK.register(MagnetoCliente::tick);
        ClientPlayNetworking.registerGlobalReceiver(MagnetoPoderes.ESTADO, (client, handler, buf, sender) -> {
            int[] v = new int[8];
            for (int i = 0; i < v.length; i++) v[i] = buf.readInt();
            client.execute(() -> {
                poder = v[0];
                carga = v[1];
                System.arraycopy(v, 2, recargas, 0, 6);
            });
        });
        HudRenderCallback.EVENT.register((g, delta) -> barra(g));
        TrinketRendererRegistry.registerRenderer(MagnetoPoderes.LUVAS_MAGNETO, (stack, slot, modelo, matrizes, consumidores, luz,
                entidade, a, b, c, d, e, f) -> {
            if (modelo instanceof PlayerEntityModel<?> corpo && entidade instanceof AbstractClientPlayerEntity p) {
                MagnetoModelo.desenhar(corpo, p, true, matrizes, consumidores, luz);
                MagnetoModelo.desenhar(corpo, p, false, matrizes, consumidores, luz);
            }
        });
    }

    static void trocar(MinecraftClient client) {
        if (client.player == null || !MagnetoPoderes.equipado(client.player)) return;
        poder = OrdemAtaques.proximo(OrdemAtaques.magneto, poder);
        enviar(10 + poder);
    }

    private static void tick(MinecraftClient client) {
        var p = client.player;
        boolean apertado = client.options.useKey.isPressed(), clicou = apertado && !antes;
        antes = apertado;
        if (p == null || client.isPaused() || !clicou) return;
        boolean pode = client.currentScreen == null && p.getMainHandStack().isEmpty() && p.isAlive()
                && !p.isSpectator() && MagnetoPoderes.equipado(p);
        if (!pode || client.crosshairTarget == null) return;
        if (client.crosshairTarget.getType() == HitResult.Type.BLOCK) return;
        enviar(1);
    }

    private static void enviar(int acao) {
        PacketByteBuf buf = PacketByteBufs.create();
        buf.writeInt(acao);
        ClientPlayNetworking.send(MagnetoPoderes.PODER, buf);
    }

    private static final ItemStack[] ICONES = {
            new ItemStack(Items.IRON_INGOT),
            new ItemStack(Items.ECHO_SHARD),
            new ItemStack(Items.CHAIN),
            new ItemStack(Items.IRON_SWORD),
            new ItemStack(Items.AMETHYST_CLUSTER),
            new ItemStack(Items.NETHER_STAR)
    };

    private static void barra(DrawContext g) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null || client.options.hudHidden || TelaMachado.segura(client) || DoomCliente.segura(client)
                || !MagnetoPoderes.equipado(client.player)) return;
        ItemStack[] icones = ICONES;
        int largura = 6 * 24 - 2;
        int meio = g.getScaledWindowWidth() - largura / 2 - 6;
        boolean cabe = g.getScaledWindowWidth() - largura - 6 > g.getScaledWindowWidth() / 2 + 95;
        int y = g.getScaledWindowHeight() - (cabe ? 36 : 92);
        int x0 = meio - largura / 2;

        g.drawCenteredTextWithShadow(client.textRenderer,
                "[" + (OrdemAtaques.posicao(OrdemAtaques.magneto, poder) + 1) + "/6] " + NOMES[poder], meio, y - 11, 0xFFB86BFF);
        for (int i = 0; i < 6; i++) {
            int x = x0 + i * 24, k = OrdemAtaques.magneto[i];
            g.fill(x, y, x + 22, y + 22, 0xB0180C2E);
            g.drawBorder(x, y, 22, 22, k == poder ? 0xFF38B8FF : 0xFF6A3A9A);
            g.drawItem(icones[k], x + 3, y + 3);
            if (recargas[k] > 0) {
                g.getMatrices().push();
                g.getMatrices().translate(0, 0, 200);
                g.fill(x + 1, y + 1, x + 21, y + 21, 0xC0000000);
                g.drawCenteredTextWithShadow(client.textRenderer, recargas[k] + "s", x + 11, y + 7, 0xFFFFFFFF);
                g.getMatrices().pop();
            }
        }
        g.fill(x0, y + 24, x0 + largura, y + 28, 0xB0000000);
        g.fill(x0, y + 24, x0 + largura * carga / 100, y + 28, carga > 50 ? 0xFF38B8FF : 0xFFB848FF);
    }
}
