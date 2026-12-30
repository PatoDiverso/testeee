package com.exemplo.incursao.client;

import com.exemplo.incursao.DoomPoderes;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;
import java.nio.file.Path;

final class TelaOrdem extends Screen {
    private static final String[] GRUPOS = {"Machado", "Teia", "Dez Anéis", "Magneto", "Doom"};
    private static final int[] CORES = {0xFF7FD0FF, 0xFFFF7378, 0xFFFFC840, 0xFFCB94FF, 0xFF59F793};
    private int grupo;
    private final int[][] ordens = {OrdemAtaques.machado, OrdemAtaques.teia, OrdemAtaques.aneis,
                                    OrdemAtaques.magneto, OrdemAtaques.doom};
    private final String[][] nomes = {TelaMachado.NOMES, TeiaCliente.NOMES, AneisCliente.NOMES,
                                      MagnetoCliente.NOMES, DoomPoderes.NOMES};

    TelaOrdem() { super(Text.literal("Ordem dos ataques")); }

    static Path arquivo() {
        return FabricLoader.getInstance().getConfigDir().resolve("incursao_ordem.txt");
    }

    @Override
    protected void init() {
        int x = width / 2 - 137, y = height / 2 - 66;
        for (int i = 0; i < GRUPOS.length; i++) {
            int alvo = i;
            var aba = addDrawableChild(ButtonWidget.builder(Text.literal(GRUPOS[i]), b -> {
                grupo = alvo;
                clearAndInit();
            }).dimensions(x, y + i * 22, 82, 19).build());
            aba.active = grupo != i;
        }
        int[] ordem = ordens[grupo];
        for (int i = 0; i < ordem.length; i++) {
            int pos = i;
            String nome = (i + 1) + ". " + nomes[grupo][ordem[i]];
            addDrawableChild(ButtonWidget.builder(Text.literal(nome), b -> {
                OrdemAtaques.subir(ordem, pos);
                OrdemAtaques.salvar(arquivo());
                clearAndInit();
            }).dimensions(x + 92, y + i * 21, 182, 19).build());
        }
        addDrawableChild(ButtonWidget.builder(Text.literal("Pronto"), b -> close())
                .dimensions(x, y + 147, 82, 19).build());
    }

    @Override
    public void render(DrawContext g, int x, int y, float delta) {
        renderBackground(g);
        Painel.menu(g, width / 2, height / 2 - 110, 298, 220, CORES[grupo],
                title.getString(), "Clique para subir. O primeiro vai ao fim.");
        super.render(g, x, y, delta);
        int linha = height / 2 - 66 + grupo * 22;
        g.fill(width / 2 - 141, linha, width / 2 - 138, linha + 19, CORES[grupo]);
        g.drawCenteredTextWithShadow(textRenderer, GRUPOS[grupo], width / 2 - 96, linha + 5, CORES[grupo]);
    }

    @Override
    public boolean shouldPause() { return false; }
}
