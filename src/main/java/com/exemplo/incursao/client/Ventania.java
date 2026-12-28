package com.exemplo.incursao.client;

import com.exemplo.incursao.Colapso;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.world.World;
import net.minecraft.block.Blocks;
import net.minecraft.block.Block;
import net.minecraft.particle.BlockStateParticleEffect;
import net.minecraft.particle.DustParticleEffect;
import net.minecraft.particle.ParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.util.Identifier;
import net.minecraft.client.MinecraftClient;
import net.minecraft.sound.SoundEvent;
import net.minecraft.util.math.random.Random;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.client.network.ClientPlayerEntity;
import org.joml.Vector3f;

/** Partículas, sons e tremores por estágio. Não altera blocos. */
final class Ventania {
   private static final Block[] DESTROCOS = {
      Blocks.DIRT, Blocks.COARSE_DIRT, Blocks.STONE, Blocks.OAK_PLANKS, Blocks.OAK_LEAVES
   };
   private static int relogio;
   private static float desvio;

   static void tick(MinecraftClient client, float progresso) {
      Atmosfera.avancar(progresso);
      ClientPlayerEntity p = client.player;
      ClientWorld mundo = client.world;
      if (mundo == null || p == null) {
         Atmosfera.suave = 0.0F;
         desvio = 0.0F;
         return;
      }
      tremor(p, progresso >= Colapso.COLAPSO && mundo.getRegistryKey() == World.OVERWORLD);
      if (progresso < 0.0F || mundo.getRegistryKey() != World.OVERWORLD) return;

      relogio++;
      int estagio = Colapso.nivel(progresso);
      Random r = mundo.random;
      double px = p.getX(), py = p.getY(), pz = p.getZ();
      double vento = 0.05 + 1.15 * progresso;
      boolean ceuAberto = mundo.isSkyVisible(p.getBlockPos().up());

      // horizonte: poeira distante, desde o começo
      for (int i = 0; i < 1 + estagio; i++) {
         double a = r.nextDouble() * Math.PI * 2.0;
         double d = 40 + r.nextInt(24);
         par(mundo, true, new DustParticleEffect(new Vector3f(0.55F, 0.22F, 0.12F), 4.0F),
            px + Math.cos(a) * d, py + r.nextInt(10), pz + Math.sin(a) * d, 0.0, 0.01, 0.0);
      }
      if (!ceuAberto) {
         sons(p, r, estagio);
         return;
      }
      // cinzas e poeira no ar
      int[] cinzas = {1, 8, 18, 30, 45};
      for (int i = 0; i < cinzas[estagio]; i++) {
         par(mundo, false, ParticleTypes.ASH, px + r.nextBetween(-20, 20), py + r.nextInt(14), pz + r.nextBetween(-20, 20), vento * 0.3, 0.0, vento * 0.1);
      }
      if (estagio >= 1) {
         for (int i = 0; i < estagio * 3; i++) {
            par(mundo, false, new DustParticleEffect(new Vector3f(0.45F, 0.3F, 0.18F), 1.0F),
               px + r.nextBetween(-16, 16), py + r.nextInt(5), pz + r.nextBetween(-16, 16), vento, 0.0, vento * 0.3);
         }
      }
      // brasas e fumaça
      if (estagio >= 2) {
         for (int i = 0; i < (estagio - 1) * 2; i++) {
            par(mundo, false, ParticleTypes.FLAME, px + r.nextBetween(-18, 18), py + r.nextInt(8), pz + r.nextBetween(-18, 18), vento * 0.08, 0.04, vento * 0.03);
            par(mundo, false, new DustParticleEffect(new Vector3f(1.0F, 0.35F, 0.05F), 0.6F),
               px + r.nextBetween(-14, 14), py + r.nextInt(9), pz + r.nextBetween(-14, 14), 0.0, 0.05, 0.0);
         }
         for (int i = 0; i < (estagio - 1) * 3; i++) {
            par(mundo, false, i % 3 == 0 ? ParticleTypes.LARGE_SMOKE : ParticleTypes.SMOKE,
               px + r.nextBetween(-28, 28), py + r.nextInt(12), pz + r.nextBetween(-28, 28), vento * 0.3, 0.05, vento * 0.1);
         }
      }
      // detritos levados pelo vento
      if (estagio >= 3) {
         for (int i = 0; i < (estagio - 2) * 4; i++) {
            Block b = DESTROCOS[r.nextInt(DESTROCOS.length)];
            par(mundo, false, new BlockStateParticleEffect(ParticleTypes.BLOCK, b.getDefaultState()),
               px + r.nextBetween(-28, 28), py + 6 + r.nextInt(18), pz + r.nextBetween(-28, 28), vento * 4.0, 1.5, vento * 1.5);
         }
      }
      sons(p, r, estagio);
   }

   private static void par(ClientWorld m, boolean longe, ParticleEffect tipo, double x, double y, double z, double vx, double vy, double vz) {
      m.addParticle(tipo, longe, x, y, z, vx, vy, vz);
   }

   private static void sons(ClientPlayerEntity p, Random r, int estagio) {
      // troque os ids abaixo para usar sons personalizados
      if (relogio % 600 == 40) tocar(p, "ambient.cave", 0.35F + 0.1F * estagio, 0.6F);
      if (estagio >= 1 && relogio % 200 == 0) tocar(p, "item.elytra.flying", 0.1F * estagio, 0.6F);
      if (estagio >= 2 && relogio % (estagio >= 3 ? 25 : 45) == 0) tocar(p, "block.fire.ambient", 0.5F + 0.1F * estagio, 0.8F + 0.4F * r.nextFloat());
      if (estagio >= 3 && r.nextInt(estagio >= 4 ? 60 : 140) == 0) tocar(p, "entity.generic.explode", 0.4F, 0.5F + 0.3F * r.nextFloat());
      if (estagio >= 4) {
         if (relogio % 40 == 0) tocar(p, "entity.warden.heartbeat", 0.9F, 0.8F);
         if (relogio % 260 == 0) tocar(p, "entity.ender_dragon.growl", 0.7F, 0.6F);
      }
   }

   private static void tocar(ClientPlayerEntity p, String nome, float volume, float tom) {
      p.playSound(SoundEvent.of(new Identifier("minecraft", nome)), volume, tom);
   }

   /** Balança a câmera em surtos; o desvio é sempre desfeito no tick seguinte. */
   private static void tremor(ClientPlayerEntity p, boolean ativo) {
      float novo = ativo && relogio % 200 < 50 ? (relogio % 2 == 0 ? 0.6F : -0.6F) : 0.0F;
      if (novo != desvio) {
         PlayerEntity j = p;
         p.setYaw(j.getYaw() + novo - desvio);
         desvio = novo;
      }
   }
}
