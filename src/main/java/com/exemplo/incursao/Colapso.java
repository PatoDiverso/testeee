package com.exemplo.incursao;

/** Estágios da incursão terrestre (frações da duração total; 30 min = 10/15/20/25). */
public final class Colapso {
   public static final float DEGRADACAO = 1.0F / 3.0F;
   public static final float INCINERACAO = 0.5F;
   public static final float DESTRUICAO = 2.0F / 3.0F;
   public static final float COLAPSO = 5.0F / 6.0F;

   /** Nível de destruição entregue à Ruina (0 a 4). */
   public static int nivel(float p) {
      return p >= COLAPSO ? 4 : p >= DESTRUICAO ? 3 : p >= INCINERACAO ? 2 : p >= DEGRADACAO ? 1 : 0;
   }
}
