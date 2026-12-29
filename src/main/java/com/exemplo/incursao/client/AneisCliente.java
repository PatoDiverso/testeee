package com.exemplo.incursao.client;

import com.exemplo.incursao.Aneis;
import com.exemplo.incursao.AneisPoderes;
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

/** Lado do cliente dos Dez Anéis: botão direito, barra de poderes e anéis nos braços. */
final class AneisCliente {
    // a ordem precisa ser a mesma de AneisPoderes
    static final String[] NOMES = {"Rajada dos Anéis", "Punho Energizado", "Escudo dos Anéis",
            "Dança dos Anéis", "Dragão Ascendente", "Grande Dragão", "Segurar Incursão"};
    private static final int SEGURAR = 6;
    private static final int[] recargas = new int[7];
    private static int poder, carga;
    private static boolean antes, segurando;

    static void registrar() {
        ClientTickEvents.END_CLIENT_TICK.register(AneisCliente::tick);
        ClientPlayNetworking.registerGlobalReceiver(AneisPoderes.ESTADO, (client, handler, buf, sender) -> {
            int[] v = new int[9];
            for (int i = 0; i < v.length; i++) v[i] = buf.readInt();
            client.execute(() -> {
                poder = v[0];
                carga = v[1];
                System.arraycopy(v, 2, recargas, 0, 7);
            });
        });
        HudRenderCallback.EVENT.register((g, delta) -> barra(g));
        TrinketRendererRegistry.registerRenderer(AneisPoderes.DEZ_ANEIS, (stack, slot, modelo, matrizes, consumidores, luz,
                entidade, a, b, c, d, e, f) -> {
            if (modelo instanceof PlayerEntityModel<?> corpo && entidade instanceof AbstractClientPlayerEntity p) {
                AneisModelo.desenhar(corpo, p, true, matrizes, consumidores);
                AneisModelo.desenhar(corpo, p, false, matrizes, consumidores);
            }
        });
    }

    static void trocar(MinecraftClient client) {
        if (client.player == null || !AneisPoderes.equipado(client.player)) return;
        poder = OrdemAtaques.proximo(OrdemAtaques.aneis, poder);
        enviar(10 + poder);
    }

    /** Botão direito com a mão vazia; no Segurar Incursão, mantenha o botão apertado. */
    private static void tick(MinecraftClient client) {
        var p = client.player;
        boolean apertado = client.options.useKey.isPressed(), clicou = apertado && !antes;
        antes = apertado;
        if (p == null) {
            segurando = false;
            return;
        }
        if (client.isPaused()) return;
        boolean pode = client.currentScreen == null && p.getMainHandStack().isEmpty() && p.isAlive()
                && !p.isSpectator() && AneisPoderes.equipado(p);

        if (segurando) {
            if (!pode || !apertado || poder != SEGURAR) {
                segurando = false;
                segurar(false);
            }
            return;
        }
        if (!pode || !clicou || client.crosshairTarget == null) return;
        // bloco ao alcance da mão (porta, baú) continua funcionando normalmente
        if (client.crosshairTarget.getType() == HitResult.Type.BLOCK) return;
        if (poder == SEGURAR) {
            segurando = true;
            segurar(true);
        } else enviar(1);
    }

    private static void enviar(int acao) {
        PacketByteBuf buf = PacketByteBufs.create();
        buf.writeInt(acao);
        ClientPlayNetworking.send(AneisPoderes.PODER, buf);
    }

    private static void segurar(boolean apertou) {
        PacketByteBuf buf = PacketByteBufs.create();
        buf.writeBoolean(apertou);
        ClientPlayNetworking.send(Aneis.SEGURAR, buf);
    }

    private static final ItemStack[] ICONES = {new ItemStack(Items.GOLD_NUGGET), new ItemStack(Items.BLAZE_POWDER),
            new ItemStack(Items.SHIELD), new ItemStack(Items.HEART_OF_THE_SEA), new ItemStack(Items.DRAGON_BREATH),
            new ItemStack(Items.DRAGON_HEAD), new ItemStack(Items.BEACON)};

    private static void barra(DrawContext g) {
        MinecraftClient client = MinecraftClient.getInstance();
        // com o machado na mão, quem aparece é a barra dele
        if (client.player == null || client.options.hudHidden || TelaMachado.segura(client) || DoomCliente.segura(client)
                || !AneisPoderes.equipado(client.player)) return;
        ItemStack[] icones = ICONES;
        // 7 quadros: barra mais larga que a do machado, então tem posição própria
        int largura = 7 * 24 - 2, meio = g.getScaledWindowWidth() - largura / 2 - 6;
        boolean cabe = g.getScaledWindowWidth() - largura - 6 > g.getScaledWindowWidth() / 2 + 95;
        int y = g.getScaledWindowHeight() - (cabe ? 36 : 92), x0 = meio - largura / 2;
        g.drawCenteredTextWithShadow(client.textRenderer, "[" + (OrdemAtaques.posicao(OrdemAtaques.aneis, poder) + 1) + "/7] " + NOMES[poder], meio, y - 11, 0xFFFFC840);
        for (int i = 0; i < 7; i++) {
            int x = x0 + i * 24, k = OrdemAtaques.aneis[i];
            g.fill(x, y, x + 22, y + 22, 0xB0201400);
            g.drawBorder(x, y, 22, 22, k == poder ? 0xFFFFC840 : 0xFF605030);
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
        g.fill(x0, y + 24, x0 + largura * carga / 100, y + 28, carga > 50 ? 0xFF33E6FF : 0xFFFFC840);
    }
}
