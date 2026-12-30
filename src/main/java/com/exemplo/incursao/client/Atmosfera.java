package com.exemplo.incursao.client;

import net.minecraft.world.World;
import net.minecraft.util.math.Vec3d;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import com.mojang.blaze3d.systems.RenderSystem;

/** Céu, nuvens, neblina e coloração da tela na Terra. Só visual, só no cliente. */
public final class Atmosfera {
   /** Progresso suavizado, atualizado a cada tick pela Ventania. */
   static float suave;
   static int relogio;

   private static final float[][] CURVA = {
      {0.0F, 0.0F}, {1.0F / 3.0F, 0.2F}, {0.5F, 0.45F}, {2.0F / 3.0F, 0.7F}, {5.0F / 6.0F, 0.88F}, {1.0F, 1.0F}
   };

   static void avancar(float progresso) {
      relogio++;
      float alvo = Math.max(0.0F, Math.min(1.0F, progresso));
      suave += (alvo - suave) * 0.02F;
      if (alvo == 0.0F && suave < 0.002F) suave = 0.0F;
   }

   static float intensidade(float p) {
      for (int i = 1; i < CURVA.length; i++) {
         if (p <= CURVA[i][0]) {
            float f = (p - CURVA[i - 1][0]) / (CURVA[i][0] - CURVA[i - 1][0]);
            return CURVA[i - 1][1] + f * (CURVA[i][1] - CURVA[i - 1][1]);
         }
      }
      return 1.0F;
   }

   private static boolean naTerra() {
      MinecraftClient mc = MinecraftClient.getInstance();
      return mc.world != null && mc.world.getRegistryKey() == World.OVERWORLD && !IncursaoClient.depois;
   }

   private static double luz(Vec3d cor) {
      return Math.min(1.0, 0.22 + Math.max(cor.x, Math.max(cor.y, cor.z)));
   }

   /** Âmbar no horizonte, vermelho no céu e violeta nas sombras da fumaça. */
   public static Vec3d ceu(Vec3d original) {
      float p = IncursaoClient.progresso;
      if (naTerra()) {
         if (suave <= 0) return original;
         float k = intensidade(suave);
         double noite = Math.max(0, (k - 0.68) / 0.32);
         double claro = luz(original);
         Vec3d alvo = new Vec3d((0.92 - 0.54 * noite) * claro,
                 (0.045 + 0.34 * (1 - k)) * claro, (0.08 + 0.16 * (1 - k)) * claro);
         return original.lerp(alvo, Math.min(1, 1.34 * k));
      }
      if (p < 0.0F) return original;
      Vec3d fim = new Vec3d(0.35, 0.04, 0.05).lerp(new Vec3d(0.09, 0.09, 0.1), p);
      return original.lerp(fim, 0.4 + 0.6 * p);
   }

   public static Vec3d nuvens(Vec3d original) {
      float p = IncursaoClient.progresso;
      if (naTerra()) {
         if (suave <= 0) return original;
         float k = intensidade(suave);
         double claro = luz(original);
         return original.lerp(new Vec3d((0.86 - 0.66 * k) * claro,
                 (0.48 - 0.42 * k) * claro, (0.40 - 0.28 * k) * claro), k);
      }
      return p < 0.0F ? original : original.lerp(new Vec3d(0.12, 0.11, 0.11), p);
   }

   public static void neblina() {
      if (suave > 0.0F && naTerra()) {
         float k = intensidade(suave);
         float base = 1.0F - k * 0.84F;
         float[] c = RenderSystem.getShaderFogColor();
         float claro = Math.max(c[0], Math.max(c[1], c[2]));
         float v = (1 - base) * claro;
         RenderSystem.setShaderFogColor(c[0] * base + (1 - 0.16F * k) * v,
                 c[1] * base + (0.54F - 0.39F * k) * v, c[2] * base + (0.28F - 0.20F * k) * v);
      }
   }

   /** O brilho se concentra no alto da tela e não cobre a mira nem a barra de itens. */
   public static void tinta(DrawContext g) {
      if (suave <= 0.0F || !naTerra()) return;
      float k = intensidade(suave);
      float pulso = Math.max(0, k - 0.8f) * 5 * (1 + (float) Math.sin(relogio * 0.12));
      int alfa = (int) (k * k * 42 + 8 * pulso);
      if (alfa == 0) return;
      int w = g.getScaledWindowWidth(), h = g.getScaledWindowHeight();
      g.fillGradient(0, 0, w, h / 2, alfa << 24 | 0xC32C13, 0x00FF8C3A);
   }
}
