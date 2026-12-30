package com.exemplo.incursao.client;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Ordem escolhida pelo jogador para os ataques do machado, da teia, dos anéis, do Magneto e do Doom. */
final class OrdemAtaques {
    static int[] machado = padrao(6), teia = padrao(6), aneis = padrao(7), magneto = padrao(6), doom = padrao(8);

    static int[] padrao(int n) {
        int[] o = new int[n];
        for (int i = 0; i < n; i++) o[i] = i;
        return o;
    }

    /** Lê "2,0,1"; se não for uma ordem completa e sem repetição, volta ao padrão. */
    static int[] validar(String linha, int n) {
        String[] partes = linha.trim().split(",");
        if (partes.length != n) return padrao(n);
        int[] o = new int[n];
        boolean[] visto = new boolean[n];
        for (int i = 0; i < n; i++) {
            try {
                o[i] = Integer.parseInt(partes[i].trim());
            } catch (NumberFormatException e) {
                return padrao(n);
            }
            if (o[i] < 0 || o[i] >= n || visto[o[i]]) return padrao(n);
            visto[o[i]] = true;
        }
        return o;
    }

    static int posicao(int[] o, int poder) {
        for (int i = 0; i < o.length; i++) if (o[i] == poder) return i;
        return 0;
    }

    static int proximo(int[] o, int poder) {
        return o[(posicao(o, poder) + 1) % o.length];
    }

    /** Sobe o item i; o primeiro vai para o fim. */
    static void subir(int[] o, int i) {
        int j = (i + o.length - 1) % o.length, t = o[i];
        o[i] = o[j];
        o[j] = t;
    }

    static void carregar(Path arquivo) {
        try {
            if (!Files.exists(arquivo)) return;
            var linhas = Files.readAllLines(arquivo);
            if (linhas.size() > 0) machado = validar(linhas.get(0), 6);
            if (linhas.size() > 1) teia = validar(linhas.get(1), 6);
            if (linhas.size() > 2) aneis = validar(linhas.get(2), 7);
            if (linhas.size() > 3) magneto = validar(linhas.get(3), 6);
            if (linhas.size() > 4) doom = validar(linhas.get(4), 8);
        } catch (IOException e) {
            System.err.println("[incursao] nao foi possivel ler a ordem dos ataques: " + e);
        }
    }

    static void salvar(Path arquivo) {
        try {
            Files.writeString(arquivo, texto(machado) + "\n" + texto(teia) + "\n" + texto(aneis)
                    + "\n" + texto(magneto) + "\n" + texto(doom) + "\n");
        } catch (IOException e) {
            System.err.println("[incursao] nao foi possivel salvar a ordem dos ataques: " + e);
        }
    }

    private static String texto(int[] o) {
        StringBuilder s = new StringBuilder();
        for (int v : o) s.append(s.isEmpty() ? "" : ",").append(v);
        return s.toString();
    }
}
