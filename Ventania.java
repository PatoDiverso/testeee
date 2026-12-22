package com.exemplo.incursao.client;

import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.particle.Particle;
import net.minecraft.particle.BlockStateParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.Heightmap;
import net.minecraft.world.World;

/** Tempestade ao redor do jogador: nuvens escuras, vento e destroços. */
final class Ventania {
    private static final Block[] DESTROCOS = {Blocks.DIRT, Blocks.COARSE_DIRT, Blocks.STONE, Blocks.OAK_PLANKS, Blocks.OAK_LEAVES};
    private static int relogio;

    static void tick(MinecraftClient client, float progresso) {
        if (client.world == null || client.player == null || progresso < 0.05f
                || client.world.getRegistryKey() != World.OVERWORLD) return;
        relogio++;
        Random r = client.world.random;
        double px = client.player.getX(), py = client.player.getY(), pz = client.player.getZ();
        double vento = 0.3 + 0.9 * progresso;
        // dentro de casa ou em cavernas não há ventania
        if (!client.world.isSkyVisible(client.player.getBlockPos().up())) return;

        for (int i = 0; i < 2 + (int) (6 * progresso); i++) { // massas de nuvem escura no alto
            Particle n = client.particleManager.addParticle(ParticleTypes.LARGE_SMOKE,
                    px + r.nextBetween(-50, 50), py + 22 + r.nextInt(14), pz + r.nextBetween(-50, 50),
                    vento * 0.25, 0, vento * 0.08);
            if (n != null) {
                n.scale(7f + r.nextFloat() * 6f);
                n.setMaxAge(70 + r.nextInt(50));
            }
        }
        for (int i = 0; i < 4 + (int) (20 * progresso); i++) { // rajadas
            client.world.addParticle(i % 3 == 0 ? ParticleTypes.CLOUD : ParticleTypes.SMOKE, true,
                    px + r.nextBetween(-30, 16), py + r.nextInt(14), pz + r.nextBetween(-24, 24),
                    vento, 0.02, vento * 0.3);
        }
        for (int i = 0; i < 1 + (int) (10 * progresso); i++) { // pedaços de blocos no ar
            Block bloco = DESTROCOS[r.nextInt(DESTROCOS.length)];
            Particle d = client.particleManager.addParticle(
                    new BlockStateParticleEffect(ParticleTypes.BLOCK, bloco.getDefaultState()),
                    px + r.nextBetween(-28, 28), py + 6 + r.nextInt(18), pz + r.nextBetween(-28, 28),
                    vento * 4, 1.5, vento * 1.5);
            if (d != null) {
                d.scale(1.5f + r.nextFloat() * 2f);
                d.setMaxAge(40 + r.nextInt(30));
            }
        }
        if (relogio % 60 == 0)
            client.player.playSound(SoundEvents.ITEM_ELYTRA_FLYING, 0.15f + 0.35f * progresso, 0.6f);
    }
}
