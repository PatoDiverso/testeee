package com.exemplo.incursao;

/** O solo lunar e o espaço aberto compartilham a mesma dimensão. */
public final class Lua {
    public static final int SOLO = 150000;
    public static final int QUEBRA_TERRA = 140;
    public static final int QUEBRA_LUA = QUEBRA_TERRA + 60;
    public static final int FIM = 440;
    public static final int SYNC_IMPACTO = 1000;

    public static boolean noSolo(double x) { return x >= SOLO; }

    static boolean destruida(boolean perdeuTerra, int impacto) {
        return perdeuTerra || impacto >= QUEBRA_LUA;
    }

    public static float curva(float fracao) {
        float p = Math.max(0, Math.min(1, fracao));
        return p * p * (3 - 2 * p);
    }
}
