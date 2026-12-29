package com.exemplo.incursao.client;

import com.exemplo.incursao.DoomPoderes;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.text.Text;

/** Menu dimensional do Portal de Doom (segurar Shift + clique direito), semelhante à Bifrost. */
final class TelaDoom extends Screen {
    TelaDoom() {
        super(Text.literal("Portal de Doom"));
    }

    private void enviar(int destino) {
        PacketByteBuf buf = PacketByteBufs.create();
        buf.writeInt(destino);
        ClientPlayNetworking.send(DoomPoderes.TELEPORTAR, buf);
    }

    @Override
    protected void init() {
        String[] destinos = {"Árvore da Vida", "Dimensão de Doom", "Mundo Normal"};
        for (int i = 0; i < destinos.length; i++) {
            int destino = i;
            addDrawableChild(ButtonWidget.builder(Text.literal(destinos[i]), botao -> {
                enviar(destino);
                close();
            }).dimensions(width / 2 - 100, height / 2 - 30 + i * 26, 200, 20).build());
        }
    }

    @Override
    public void render(DrawContext g, int x, int y, float delta) {
        renderBackground(g);
        g.drawCenteredTextWithShadow(textRenderer, title, width / 2, height / 2 - 54, 0xFF40FF70);
        g.drawCenteredTextWithShadow(textRenderer, Text.literal("Escolha o destino do portal místico"),
                width / 2, height / 2 - 43, 0xFF90C8A0);
        super.render(g, x, y, delta);
    }

    @Override
    public boolean shouldPause() {
        return false;
    }
}
