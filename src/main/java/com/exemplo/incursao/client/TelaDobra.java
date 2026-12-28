package com.exemplo.incursao.client;

import com.exemplo.incursao.Cosmos;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

final class TelaDobra extends Screen {
    TelaDobra() { super(Text.literal("Motor de Dobra")); }

    @Override
    protected void init() {
        int linha = 0;
        for (int i = 0; i < Cosmos.CORPOS.length; i++) {
            if (i == 1 && IncursaoClient.progresso < 0) continue;
            int destino = i;
            addDrawableChild(ButtonWidget.builder(Text.literal(Cosmos.CORPOS[i].nome()), botao -> {
                PacketByteBuf buf = PacketByteBufs.create();
                buf.writeInt(destino);
                ClientPlayNetworking.send(new Identifier("incursao", "dobra"), buf);
                close();
            }).dimensions(width / 2 - 100, height / 2 - 30 + linha++ * 24, 200, 20).build());
        }
    }

    @Override
    public void render(DrawContext g, int x, int y, float delta) {
        renderBackground(g);
        g.drawCenteredTextWithShadow(textRenderer, title, width / 2, height / 2 - 52, 0xFF7FE8FF);
        super.render(g, x, y, delta);
    }

    @Override
    public boolean shouldPause() { return false; }
}
