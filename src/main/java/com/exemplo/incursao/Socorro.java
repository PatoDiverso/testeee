package com.exemplo.incursao;

/** Relógio independente por ocupante. Medidas em ticks e blocos. */
final class Socorro {
    enum Etapa { SINAL, BUSCA, DOBRA, PORTAL }
    Etapa etapa = Etapa.SINAL;
    int tempo;
    final double altura;

    Socorro(double y) { altura = y; }
    void entrar(Etapa proxima) { etapa = proxima; tempo = 0; }
    boolean venceu() {
        return ++tempo >= switch (etapa) {
            case SINAL -> 60;
            case BUSCA -> 90;
            case DOBRA -> 40;
            case PORTAL -> 60;
        };
    }
    double corrigir(double y) {
        return Math.max(-0.08, Math.min(0.08, (altura - y) * 0.35));
    }
    double passo(double distancia) {
        return Math.min(distancia, Math.max(0.55, distancia * 0.065));
    }
}
