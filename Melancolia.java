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

import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.passive.AnimalEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.network.packet.s2c.play.SubtitleS2CPacket;
import net.minecraft.network.packet.s2c.play.TitleS2CPacket;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.mob.MobEntity;

import java.util.*;

/** A parte triste: cinzas, natureza morrendo, ecos e transmissões. */
final class Melancolia {
    private record Mudanca(BlockState antes, BlockState depois) {}
    private static final Map<BlockPos, Mudanca> mudancas = new LinkedHashMap<>();
    private static final List<UUID> ecos = new ArrayList<>();

    private static final class Meteoro {
        final BlockPos alvo;
        int altura = 60;
        Meteoro(BlockPos alvo) { this.alvo = alvo; }
    }
    private static final List<Meteoro> meteoros = new ArrayList<>();

    private static final List<UUID> inimigos = new ArrayList<>();
    private static boolean chefeVeio;

    private static final Map<BlockPos, Integer> queimando = new HashMap<>();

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
                if (tempo / passo == RADIO.length) {
                    ItemStack carta = new ItemStack(Items.PAPER);
                    carta.setCustomName(Text.literal("§7Carta de Lia: \"nós estivemos aqui\""));
                    p.giveItemStack(carta);
                }
            }
        }

        for (ServerPlayerEntity p : mundo.getPlayers()) {
            if (tempo % 5 == 0) {
                mundo.spawnParticles(ParticleTypes.WHITE_ASH, p.getX(), p.getY() + 4, p.getZ(),
                        40 + (int) (160 * progresso), 12, 5, 12, 0.01);
            }
            for (int i = 0; i < 20 + (int) (60 * progresso); i++) murchar(mundo, p.getBlockPos());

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

        fimDosTempos(mundo, tempo, total, progresso);
        combate(mundo, tempo, progresso);
        queimar(mundo, tempo);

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

    private static void fimDosTempos(ServerWorld mundo, int tempo, int total, float progresso) {
        for (ServerPlayerEntity p : mundo.getPlayers()) {
            List<AnimalEntity> animais = mundo.getEntitiesByClass(AnimalEntity.class,
                    p.getBoundingBox().expand(24), a -> true);
            for (AnimalEntity a : animais) {
                // os animais olham para o céu, na direção da outra Terra
                a.lookAt(EntityAnchorArgumentType.EntityAnchor.EYES, a.getEyePos().add(0, 6, -7));
                // a gravidade começa a falhar
                if (progresso > 0.75f && tempo % 100 == 0 && mundo.random.nextInt(3) == 0)
                    a.addStatusEffect(new StatusEffectInstance(StatusEffects.LEVITATION, 60, 0));
            }
            if (progresso > 0.75f && tempo % 300 == 0) {
                p.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOW_FALLING, 160, 0));
                p.addStatusEffect(new StatusEffectInstance(StatusEffects.LEVITATION, 30, 0));
                p.sendMessage(Text.literal("§7§oO chão já não te segura direito."), true);
            }
            if (progresso > 0.15f && tempo % (int) (50 - 35 * progresso) == 0) {
                for (int i = 0; i < 1 + (int) (3 * progresso) && meteoros.size() < 40; i++)
                    meteoros.add(new Meteoro(Incursao.posicaoPerto(mundo, p.getBlockPos(), 8, 48)));
            }

            // último minuto
            int resto = total - tempo;
            if (resto <= 1200 && resto % 200 == 0 && resto > 0) {
                p.networkHandler.sendPacket(new SubtitleS2CPacket(Text.literal("§7Abrace alguém.")));
                p.networkHandler.sendPacket(new TitleS2CPacket(Text.literal("§4" + resto / 20 + " segundos")));
                p.addStatusEffect(new StatusEffectInstance(StatusEffects.DARKNESS, 80, 0));
            }
        }

        boolean destruir = mundo.getGameRules().getBoolean(IncursaoMod.DESTRUIR);
        meteoros.removeIf(m -> {
            m.altura -= 2;
            Vec3d v = Vec3d.ofBottomCenter(m.alvo).add(m.altura * 0.4, m.altura, 0);
            mundo.spawnParticles(ParticleTypes.FLAME, v.x, v.y, v.z, 30, 0.4, 0.4, 0.4, 0.02);
            mundo.spawnParticles(ParticleTypes.LARGE_SMOKE, v.x, v.y + 1, v.z, 12, 0.5, 0.5, 0.5, 0.01);
            if (m.altura > 0) return false;
            mundo.createExplosion(null, v.x, v.y, v.z, 3f,
                    destruir ? World.ExplosionSourceType.TNT : World.ExplosionSourceType.NONE);
            return true;
        });
    }

    /** Ondas da outra Terra: eles lutam para que o mundo deles sobreviva. */
    private static void combate(ServerWorld mundo, int tempo, float progresso) {
        inimigos.removeIf(id -> {
            Entity e = mundo.getEntity(id);
            return e != null && !e.isAlive();
        });
        for (ServerPlayerEntity p : mundo.getPlayers()) {
            if (p.isCreative() || p.isSpectator()) continue;
            if (tempo % 400 == 60) {
                p.sendMessage(Text.literal("§cEles atravessaram. Querem salvar a própria casa."), true);
                EntityType<?>[] tipos = {EntityType.HUSK, EntityType.VINDICATOR, EntityType.PILLAGER};
                for (int i = 0; i < 2 + (int) (3 * progresso) && inimigos.size() < 16; i++)
                    soldado(mundo, p, tipos[mundo.random.nextInt(tipos.length)], "§cSoldado da outra Terra");
            }
            if (!chefeVeio && progresso > 0.6f) {
                MobEntity chefe = soldado(mundo, p, EntityType.WITHER_SKELETON, "§4§lO Último Guardião");
                if (chefe != null) {
                    chefeVeio = true;
                    chefe.getAttributeInstance(EntityAttributes.GENERIC_MAX_HEALTH).setBaseValue(150);
                    chefe.setHealth(150);
                    chefe.equipStack(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
                    chefe.equipStack(EquipmentSlot.CHEST, new ItemStack(Items.NETHERITE_CHESTPLATE));
                    p.sendMessage(Text.literal("§4O Último Guardião: §7\"Eu também tenho quem proteger.\""), false);
                }
            }
        }
    }

    private static MobEntity soldado(ServerWorld mundo, ServerPlayerEntity p, EntityType<?> tipo, String nome) {
        Entity e = tipo.spawn(mundo, Incursao.posicaoPerto(mundo, p.getBlockPos(), 8, 16), SpawnReason.EVENT);
        if (!(e instanceof MobEntity mob)) return null;
        mob.setCustomName(Text.literal(nome));
        mob.setGlowing(true);
        mob.setTarget(p);
        inimigos.add(mob.getUuid());
        return mob;
    }

    private static void queimar(ServerWorld mundo, int tempo) {
        queimando.entrySet().removeIf(folha -> {
            BlockPos pos = folha.getKey();
            if (!mundo.getBlockState(pos).isIn(BlockTags.LEAVES)) return true;
            if (tempo % 4 == 0) {
                mundo.spawnParticles(ParticleTypes.FLAME, pos.getX() + 0.5, pos.getY() + 0.8, pos.getZ() + 0.5,
                        4, 0.4, 0.4, 0.4, 0.01);
                mundo.spawnParticles(ParticleTypes.SMOKE, pos.getX() + 0.5, pos.getY() + 1.2, pos.getZ() + 0.5,
                        2, 0.3, 0.3, 0.3, 0.01);
            }
            folha.setValue(folha.getValue() - 1);
            if (folha.getValue() > 0) return false;
            trocar(mundo, pos, Blocks.AIR.getDefaultState());
            return true;
        });
    }

    private static void murchar(ServerWorld mundo, BlockPos centro) {
        if (mudancas.size() >= 60000) return;
        BlockPos topo = mundo.getTopPosition(Heightmap.Type.MOTION_BLOCKING,
                centro.add(mundo.random.nextBetween(-32, 32), 0, mundo.random.nextBetween(-32, 32)));
        BlockState emCima = mundo.getBlockState(topo);
        if (emCima.isIn(BlockTags.SMALL_FLOWERS)) trocar(mundo, topo, Blocks.DEAD_BUSH.getDefaultState());
        else if (emCima.isOf(Blocks.GRASS)) trocar(mundo, topo, Blocks.AIR.getDefaultState());

        BlockPos chao = topo.down();
        BlockState estado = mundo.getBlockState(chao);
        if (estado.isOf(Blocks.GRASS_BLOCK)) trocar(mundo, chao, Blocks.COARSE_DIRT.getDefaultState());
        else if (estado.isIn(BlockTags.LEAVES) && queimando.size() < 300)
            queimando.putIfAbsent(chao.toImmutable(), 20 + mundo.random.nextInt(40));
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
        meteoros.clear();
        queimando.clear();
        for (UUID id : inimigos) {
            Entity e = mundo.getEntity(id);
            if (e != null) e.discard();
        }
        inimigos.clear();
        chefeVeio = false;
        for (UUID id : ecos) {
            Entity e = mundo.getEntity(id);
            if (e != null) e.discard();
        }
        ecos.clear();
    }
}
