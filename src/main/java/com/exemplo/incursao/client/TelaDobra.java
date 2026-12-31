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
        int linha = 0, extra = 0;
        for (int i = 0; i <= Cosmos.CORPOS.length; i++) {
            boolean temOutra = IncursaoClient.sobrou || (IncursaoClient.progresso >= 0 && !Feixe.morta(0));
            if (i == 1 && !temOutra) continue;
            if (i == 0 && IncursaoClient.semTerra) continue;
            if (i == 2 && IncursaoClient.luaDestruida() && !IncursaoClient.sobrou) continue;
            if (i == 3 && (!IncursaoClient.semTerra || IncursaoClient.sobrou)) continue;
            int destino = i;
            String nome = i == 3 ? "Sinal de outro universo"
                    : (i == 2 && IncursaoClient.semTerra && IncursaoClient.sobrou) ? "Lua deles"
                    : Cosmos.CORPOS[i].nome();
            addDrawableChild(ButtonWidget.builder(Text.literal(nome), botao -> {
                Salto.iniciar(destino);
                close();
            }).dimensions(width / 2 - 137, height / 2 - 40 + linha++ * 24, 180, 20).build());
        }
        if (MosaicoCliente.pronto()) addDrawableChild(ButtonWidget.builder(Text.literal("§aBattleworld"),botao->{
            Salto.iniciar(9);close();
        }).dimensions(width/2-137,height/2-40+linha*24,180,20).build());
        if (IncursaoClient.progresso < 0) return;
        for (int i = 1; i < IncursaoClient.terras - 1; i++) { // coluna das Terras extras
            if (Feixe.morta(i)) continue;
            int destino = 10 + i;
            addDrawableChild(ButtonWidget.builder(Text.literal("Terra " + (i + 2)), botao -> {
                Salto.iniciar(destino);
                close();
            }).dimensions(width / 2 + 49, height / 2 - 40 + extra++ * 18, 88, 16).build());
        }
    }

    @Override
    public void render(DrawContext g, int x, int y, float delta) {
        renderBackground(g);
        Painel.menu(g, width / 2, height / 2 - 84, 298, 164, 0xFF64E4FF,
                title.getString(), "Selecione uma rota");
        if (IncursaoClient.progresso >= 0 && IncursaoClient.terras > 2)
            g.fill(width / 2 + 45, height / 2 - 40, width / 2 + 46, height / 2 + 66, 0xFF354B60);
        super.render(g, x, y, delta);
    }

    @Override
    public boolean shouldPause() { return false; }
}
