package com.exemplo.incursao.client;

import com.exemplo.incursao.DoomPoderes;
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
        int gap = 4;
        int totalW = w * 5 + gap * 4;
        int x0 = (width - totalW) / 2;
        coluna(OrdemAtaques.machado, TelaMachado.NOMES, x0, w);
        coluna(OrdemAtaques.teia, TeiaCliente.NOMES, x0 + (w + gap), w);
        coluna(OrdemAtaques.aneis, AneisCliente.NOMES, x0 + (w + gap) * 2, w);
        coluna(OrdemAtaques.magneto, MagnetoCliente.NOMES, x0 + (w + gap) * 3, w);
        coluna(OrdemAtaques.doom, DoomPoderes.NOMES, x0 + (w + gap) * 4, w);
        addDrawableChild(ButtonWidget.builder(Text.literal("Pronto"), b -> close())
                .dimensions(width / 2 - 50, 44 + 8 * 21, 100, 20).build());
    }

    private int larguraColuna() { return Math.min(110, (width - 28) / 5); }

    private void coluna(int[] ordem, String[] nomes, int x, int w) {
        for (int i = 0; i < ordem.length; i++) {
            int posicao = i;
            String nome = nomes[ordem[i]];
            if (nome.length() > 13 && w < 100) nome = nome.substring(0, 12) + "…";
            addDrawableChild(ButtonWidget.builder(Text.literal((i + 1) + ". " + nome + " ▲"), b -> {
                OrdemAtaques.subir(ordem, posicao);
                OrdemAtaques.salvar(arquivo());
                clearAndInit();
            }).dimensions(x, 38 + i * 21, w, 19).build());
        }
    }

    @Override
    public void render(DrawContext g, int x, int y, float delta) {
        renderBackground(g);
        int w = larguraColuna();
        int gap = 4;
        int totalW = w * 5 + gap * 4;
        int x0 = (width - totalW) / 2;
        g.drawCenteredTextWithShadow(textRenderer, "Machado", x0 + w / 2, 25, 0xFF7FD0FF);
        g.drawCenteredTextWithShadow(textRenderer, "Teia", x0 + (w + gap) + w / 2, 25, 0xFFFF6060);
        g.drawCenteredTextWithShadow(textRenderer, "Dez Anéis", x0 + (w + gap) * 2 + w / 2, 25, 0xFFFFC840);
        g.drawCenteredTextWithShadow(textRenderer, "Magneto", x0 + (w + gap) * 3 + w / 2, 25, 0xFFB86BFF);
        g.drawCenteredTextWithShadow(textRenderer, "Doom", x0 + (w + gap) * 4 + w / 2, 25, 0xFF40FF70);
        g.drawCenteredTextWithShadow(textRenderer, title, width / 2, 10, 0xFFFFFFFF);
        super.render(g, x, y, delta);
    }

    @Override
    public boolean shouldPause() { return false; }
}
