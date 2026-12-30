package com.exemplo.incursao.client;

import com.exemplo.incursao.Cosmos;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;

final class TelaDobra extends Screen {
    TelaDobra() { super(Text.literal("Motor de Dobra")); }

    @Override
    protected void init() {
        int linha = 0;
        for (int i = 0; i <= Cosmos.CORPOS.length; i++) {
            boolean temOutra = IncursaoClient.sobrou || (IncursaoClient.progresso >= 0 && !Feixe.morta(0));
            if (i == 1 && !temOutra) continue;
            if (i == 0 && IncursaoClient.semTerra) continue;
            if (i == 2 && IncursaoClient.semTerra && !IncursaoClient.sobrou) continue;
            if (i == 3 && (!IncursaoClient.semTerra || IncursaoClient.sobrou)) continue;
            int destino = i;
            String nome = i == 3 ? "Sinal de outro universo"
                    : (i == 2 && IncursaoClient.semTerra && IncursaoClient.sobrou) ? "Lua deles"
                    : Cosmos.CORPOS[i].nome();
            addDrawableChild(ButtonWidget.builder(Text.literal(nome), botao -> {
                Salto.iniciar(destino);
                close();
            }).dimensions(width / 2 - 100, height / 2 - 30 + linha++ * 24, 200, 20).build());
        }
        if (IncursaoClient.progresso < 0) return;
        for (int i = 1; i < IncursaoClient.terras - 1; i++) { // coluna das Terras extras
            if (Feixe.morta(i)) continue;
            int destino = 10 + i;
            addDrawableChild(ButtonWidget.builder(Text.literal("Terra " + (i + 2)), botao -> {
                Salto.iniciar(destino);
                close();
            }).dimensions(width / 2 + 106, height / 2 - 30 + (i - 1) * 22, 80, 20).build());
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
