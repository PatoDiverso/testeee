package com.exemplo.incursao.client;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.item.ItemStack;

/** Elementos comuns do visor. Todas as medidas usam pixels da interface. */
final class Painel {
    private Painel() {}

    static void moldura(DrawContext g, int x, int y, int w, int h, int cor) {
        g.fill(x + 2, y + 3, x + w + 2, y + h + 3, 0x58000000);
        g.fillGradient(x, y, x + w, y + h, 0xEE152535, 0xED060C16);
        g.drawBorder(x, y, w, h, 0xFF354B60);
        g.fill(x, y, x + w / 4, y + 2, cor);
        g.fill(x + w - 12, y + h - 2, x + w, y + h, cor);
    }

    static void menu(DrawContext g, int cx, int top, int w, int h, int cor, String titulo, String detalhe) {
        var fonte = MinecraftClient.getInstance().textRenderer;
        int x = cx - w / 2;
        moldura(g, x, top, w, h, cor);
        // Duas órbitas em pixel art.
        for (int i = 0; i < 2; i++) {
            int a = x + 12 + i * 6, b = top + 12 + i * 5;
            int tinta = i == 0 ? cor : 0xFFEBF8FF;
            g.fill(a + 2, b, a + 8, b + 10, tinta);
            g.fill(a, b + 2, a + 10, b + 8, tinta);
            g.fill(a + 2, b + 2, a + 8, b + 8, 0xFF142534);
        }
        g.drawTextWithShadow(fonte, titulo, x + 37, top + 9, 0xFFF4FAFF);
        g.drawTextWithShadow(fonte, detalhe, x + 37, top + 21, cor);
        g.fill(x + 10, top + 35, x + w - 10, top + 36, 0xFF354B60);
    }

    static void barra(DrawContext g, int[] ordem, String[] nomes, ItemStack[] itens,
                      int poder, int[] segundos, int cor, int carga, int tinta, int energia) {
        if (poder < 0 || poder >= ordem.length) return;
        var fonte = MinecraftClient.getInstance().textRenderer;
        int largura = ordem.length * 24 - 2;
        int x = g.getScaledWindowWidth() - largura - 8;
        int y = g.getScaledWindowHeight() - (x > g.getScaledWindowWidth() / 2 + 100 ? 39 : 95);
        int pos = OrdemAtaques.posicao(ordem, poder);
        String indice = (pos + 1) + "/" + ordem.length;
        String nome = nomes[poder];
        int limite = largura - fonte.getWidth(indice) - 8;
        if (fonte.getWidth(nome) > limite) nome = fonte.trimToWidth(nome, limite - fonte.getWidth("...")) + "...";
        moldura(g, x - 5, y - 18, largura + 10, 53, cor);
        g.drawTextWithShadow(fonte, nome, x, y - 12, 0xFFF4FAFF);
        g.drawTextWithShadow(fonte, indice, x + largura - fonte.getWidth(indice), y - 12, cor);
        for (int i = 0; i < ordem.length; i++) {
            int k = ordem[i], a = x + 24 * i;
            boolean ativo = i == pos;
            g.fill(a, y, a + 22, y + 22, ativo ? (cor & 0xFFFFFF) | 0x54000000 : 0xFF09131F);
            g.drawBorder(a, y, 22, 22, ativo ? cor : 0xFF344558);
            if (ativo) g.fill(a + 6, y + 20, a + 16, y + 22, 0xFFFFFFFF);
            g.drawItem(itens[k], a + 3, y + 3);
            if (segundos[k] <= 0) continue;
            var pilha = g.getMatrices();
            pilha.push();
            try {
                pilha.translate(0, 0, 200);
                g.fill(a + 1, y + 1, a + 21, y + 20, 0xC900050C);
                String tempo = segundos[k] >= 100 ? segundos[k] / 60 + "m" : segundos[k] + "s";
                g.drawCenteredTextWithShadow(fonte, tempo, a + 11, y + 7, 0xFFFFFFFF);
            } finally {
                pilha.pop();
            }
        }
        if (carga >= 0) medidor(g, x, y + 25, largura, carga, tinta);
        if (energia >= 0) medidor(g, x, y + 30, largura, energia, 0xFF7FE8FF);
        if (ordem == OrdemAtaques.doom && poder == 6)
            g.drawCenteredTextWithShadow(fonte, "Shift + clique direito", x + largura / 2, y + 24, cor);
    }

    private static void medidor(DrawContext g, int x, int y, int w, int valor, int cor) {
        g.fill(x, y, x + w, y + 3, 0xFF344558);
        int fim = x + w * Math.min(100, valor) / 100;
        if (fim > x) g.fill(x, y, fim, y + 3, cor);
        for (int i = 1; i < 5; i++) {
            int u = x + w * i / 5;
            g.fill(u, y, u + 1, y + 3, 0xFF0A121C);
        }
    }
}
