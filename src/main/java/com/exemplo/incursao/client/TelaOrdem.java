package com.exemplo.incursao.client;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;

import java.nio.file.Path;

/** Clique num ataque para subir uma posição (tecla O). */
final class TelaOrdem extends Screen {
    TelaOrdem() { super(Text.literal("Ordem dos ataques")); }

    static Path arquivo() {
        return FabricLoader.getInstance().getConfigDir().resolve("incursao_ordem.txt");
    }

    @Override
    protected void init() {
        int w = larguraColuna();
        coluna(OrdemAtaques.machado, TelaMachado.NOMES, width / 2 - w * 3 / 2 - 5, w);
        coluna(OrdemAtaques.teia, TeiaCliente.NOMES, width / 2 - w / 2, w);
        coluna(OrdemAtaques.aneis, AneisCliente.NOMES, width / 2 + w / 2 + 5, w);
        addDrawableChild(ButtonWidget.builder(Text.literal("Pronto"), b -> close())
                .dimensions(width / 2 - 50, 48 + 7 * 22, 100, 20).build());
    }

    private int larguraColuna() { return Math.min(150, (width - 20) / 3); }

    private void coluna(int[] ordem, String[] nomes, int x, int w) {
        for (int i = 0; i < ordem.length; i++) {
            int posicao = i;
            addDrawableChild(ButtonWidget.builder(Text.literal((i + 1) + ". " + nomes[ordem[i]] + "  ▲"), b -> {
                OrdemAtaques.subir(ordem, posicao);
                OrdemAtaques.salvar(arquivo());
                clearAndInit();
            }).dimensions(x, 40 + i * 22, w, 20).build());
        }
    }

    @Override
    public void render(DrawContext g, int x, int y, float delta) {
        renderBackground(g);
        int w = larguraColuna();
        g.drawCenteredTextWithShadow(textRenderer, "Machado", width / 2 - w - 5, 28, 0xFF7FD0FF);
        g.drawCenteredTextWithShadow(textRenderer, "Teia", width / 2, 28, 0xFFFF6060);
        g.drawCenteredTextWithShadow(textRenderer, "Dez Anéis", width / 2 + w + 5, 28, 0xFFFFC840);
        g.drawCenteredTextWithShadow(textRenderer, title, width / 2, 12, 0xFFFFFFFF);
        super.render(g, x, y, delta);
    }

    @Override
    public boolean shouldPause() { return false; }
}
