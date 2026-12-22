package com.exemplo.incursao;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.command.argument.EntityAnchorArgumentType;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.Heightmap;

import java.util.*;

/** A parte triste: cinzas, natureza morrendo, ecos e transmissões. */
final class Melancolia {
    private record Mudanca(BlockState antes, BlockState depois) {}
    private static final Map<BlockPos, Mudanca> mudancas = new LinkedHashMap<>();
    private static final List<UUID> ecos = new ArrayList<>();

    private static final String[] RADIO = {
        "Alô? Tem alguém aí? Nosso céu está estranho.",
        "Disseram na TV para ficarmos em casa. Depois a TV parou.",
        "Minha filha perguntou se o outro planeta tem crianças. Eu disse que não.",
        "Se vocês vencerem, nós desaparecemos. Eu sei. Não culpo vocês.",
        "Plantei uma árvore ontem. Não sei por quê.",
        "As luzes da cidade vizinha apagaram. Estamos cantando para não ouvir.",
        "O cachorro não sai do meu lado. Ele acha que eu posso resolver.",
        "Se alguém ouvir isto: meu nome era Lia. Nós estivemos aqui."
    };
    private static final String[] FALAS = {
        "Você tem o rosto do meu irmão.",
        "Eu deixei o jantar no fogo.",
        "Já é de manhã na sua casa?",
        "Prometi que voltaria antes de escurecer.",
        "Guarde alguma coisa nossa. Qualquer coisa."
    };

    static void tick(ServerWorld mundo, int tempo, int total, float progresso) {
        // uma transmissão a cada 1/9 da contagem
        int passo = total / 9;
        if (tempo % passo == 0 && tempo / passo <= RADIO.length) {
            String fala = RADIO[tempo / passo - 1];
            for (ServerPlayerEntity p : mundo.getPlayers()) {
                p.sendMessage(Text.literal("§8[rádio da outra Terra] §7§o" + fala), false);
                p.playSound(SoundEvents.BLOCK_BELL_USE, SoundCategory.AMBIENT, 1f, 0.5f);
            }
        }

        for (ServerPlayerEntity p : mundo.getPlayers()) {
            if (tempo % 5 == 0) {
                mundo.spawnParticles(ParticleTypes.WHITE_ASH, p.getX(), p.getY() + 4, p.getZ(),
                        40 + (int) (160 * progresso), 12, 5, 12, 0.01);
            }
            for (int i = 0; i < 2 + (int) (20 * progresso); i++) murchar(mundo, p.getBlockPos());

            if (tempo % 400 == 100 && ecos.size() < 6) {
                BlockPos pos = Incursao.posicaoPerto(mundo, p.getBlockPos(), 10, 18);
                VillagerEntity eco = EntityType.VILLAGER.spawn(mundo, pos, SpawnReason.EVENT);
                if (eco != null) {
                    eco.setCustomName(Text.literal("§7Eco"));
                    eco.setAiDisabled(true);
                    eco.setSilent(true);
                    eco.setInvulnerable(true);
                    ecos.add(eco.getUuid());
                }
            }
        }

        // os ecos só olham para você; ao chegar perto, falam e viram cinza
        ecos.removeIf(id -> {
            Entity eco = mundo.getEntity(id);
            if (eco == null) return false;
            for (ServerPlayerEntity p : mundo.getPlayers()) {
                eco.lookAt(EntityAnchorArgumentType.EntityAnchor.EYES, p.getEyePos());
                if (eco.squaredDistanceTo(p) < 16) {
                    p.sendMessage(Text.literal("§7Eco: §o" + FALAS[mundo.random.nextInt(FALAS.length)]), false);
                    mundo.spawnParticles(ParticleTypes.ASH, eco.getX(), eco.getY() + 1, eco.getZ(),
                            200, 0.3, 0.8, 0.3, 0.02);
                    eco.discard();
                    return true;
                }
            }
            return false;
        });
    }

    private static void murchar(ServerWorld mundo, BlockPos centro) {
        if (mudancas.size() >= 20000) return;
        BlockPos topo = mundo.getTopPosition(Heightmap.Type.MOTION_BLOCKING,
                centro.add(mundo.random.nextBetween(-32, 32), 0, mundo.random.nextBetween(-32, 32)));
        BlockState emCima = mundo.getBlockState(topo);
        if (emCima.isIn(BlockTags.SMALL_FLOWERS)) trocar(mundo, topo, Blocks.DEAD_BUSH.getDefaultState());
        else if (emCima.isOf(Blocks.GRASS)) trocar(mundo, topo, Blocks.AIR.getDefaultState());

        BlockPos chao = topo.down();
        BlockState estado = mundo.getBlockState(chao);
        if (estado.isOf(Blocks.GRASS_BLOCK)) trocar(mundo, chao, Blocks.COARSE_DIRT.getDefaultState());
        else if (estado.isIn(BlockTags.LEAVES)) trocar(mundo, chao, Blocks.AIR.getDefaultState());
    }

    private static void trocar(ServerWorld mundo, BlockPos pos, BlockState novo) {
        BlockState antes = mundo.getBlockState(pos);
        Mudanca velha = mudancas.get(pos);
        mudancas.put(pos.toImmutable(), new Mudanca(velha == null ? antes : velha.antes(), novo));
        mundo.setBlockState(pos, novo, Block.NOTIFY_LISTENERS | Block.FORCE_STATE);
    }

    static void encerrar(ServerWorld mundo) {
        // devolve a natureza, sem apagar o que o jogador mudou
        mudancas.forEach((pos, m) -> {
            if (mundo.getBlockState(pos).equals(m.depois()))
                mundo.setBlockState(pos, m.antes(), Block.NOTIFY_LISTENERS | Block.FORCE_STATE);
        });
        mudancas.clear();
        for (UUID id : ecos) {
            Entity e = mundo.getEntity(id);
            if (e != null) e.discard();
        }
        ecos.clear();
    }
}
