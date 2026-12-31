package com.exemplo.incursao;

enum Fase {
    REPOUSO, APROXIMACAO, RUPTURA, REPULSOR, IMPACTO, CINZAS;

    boolean ativa() { return this != REPOUSO && this != CINZAS; }

    static Fase legado(boolean ativa, boolean raio, int ruptura, int depois, int tempo, int total) {
        if (!ativa) return depois > 0 ? CINZAS : REPOUSO;
        if (ruptura > 0) return RUPTURA;
        if (raio) return REPULSOR;
        return tempo >= total ? IMPACTO : APROXIMACAO;
    }

    static int duracaoBomba(int restante) {
        if (restante <= 120) return 0;
        return Math.min(3600, Math.max(120, Math.min(restante - 100, restante * 2 / 3)));
    }

    static int sobrevivente(int destruidas, int terras) {
        for (int i=0; i<terras-1; i++) if ((destruidas & (1<<i)) == 0) return i;
        return -1;
    }

    static int detonar(int anteriores, int terras, Iterable<Integer> alvos) {
        for (int i : alvos) if (i >= 0 && i < terras - 1) anteriores |= 1 << i;
        return anteriores;
    }
}
