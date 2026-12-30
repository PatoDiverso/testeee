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

import net.minecraft.entity.FallingBlockEntity;

import java.util.*;

/** A parte triste: cinzas, natureza morrendo, ecos e transmissões. */
final class Melancolia {
    private static final List<UUID> ecos = new ArrayList<>();

    private static final class Meteoro {
        final BlockPos alvo;
        int altura = 60;
        Meteoro(BlockPos alvo) { this.alvo = alvo; }
    }
    private static final List<Meteoro> meteoros = new ArrayList<>();

    private static final List<UUID> inimigos = new ArrayList<>();
    private static final Set<UUID> chefesSpawnados = new HashSet<>();
    private static boolean chefeVeio;

    private static final Map<BlockPos, Integer> queimando = new HashMap<>();

    private static final Map<BlockPos, Integer> fendas = new HashMap<>();
    private static final Map<UUID, Integer> rochas = new HashMap<>();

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
        // uma transmissão a cada 1/9 da contagem (protegido contra total < 9)
        int passo = Math.max(1, total / 9);
        if (total >= 9 && tempo % passo == 0 && tempo / passo <= RADIO.length) {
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

        // aos 80% a água envenena: meio coração a cada meio segundo
        if (tempo == total * 4 / 5) for (ServerPlayerEntity p : mundo.getPlayers())
            p.sendMessage(Text.literal("§2§oA água mudou. Não entre nela."), false);
        if (progresso >= 0.8f && tempo % 10 == 0) for (ServerPlayerEntity p : mundo.getPlayers())
            if (p.isTouchingWater()) p.damage(mundo.getDamageSources().magic(), 1f);

        for (ServerPlayerEntity p : mundo.getPlayers()) {
            if (tempo % 5 == 0) {
                mundo.spawnParticles(ParticleTypes.WHITE_ASH, p.getX(), p.getY() + 4, p.getZ(),
                        (progresso < Colapso.DEGRADACAO ? 2 : 30) + (int) (90 * progresso), 12, 5, 12, 0.01);
            }
            if (mundo.getGameRules().getBoolean(IncursaoMod.DESTRUIR) && progresso >= Colapso.DEGRADACAO)
                for (int i = 0; i < 8 + (int) (20 * progresso); i++) murchar(mundo, p.getBlockPos());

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

        boolean destruir = mundo.getGameRules().getBoolean(IncursaoMod.DESTRUIR);
        if (destruir) abalos(mundo, tempo, progresso);
        fimDosTempos(mundo, tempo, total, progresso);
        combate(mundo, tempo, progresso);
        if (destruir) queimar(mundo, tempo);
        else queimando.clear();
        caos(mundo, tempo, total, progresso);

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

    /** Quanto mais perto a outra Terra, maiores e mais frequentes as crateras. */
    private static final List<BlockPos> focos = new ArrayList<>();

    private static void abalos(ServerWorld mundo, int tempo, float progresso) {
        // colunas de fumaça visíveis de longe
        if (tempo % 20 == 0) for (BlockPos f : focos) for (ServerPlayerEntity p : mundo.getPlayers())
            mundo.spawnParticles(p, ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, true,
                    f.getX(), f.getY() + 1, f.getZ(), 6, 2, 1, 2, 0.01);
        if (progresso < Colapso.DESTRUICAO || tempo % (int) (200 - 160 * progresso) != 0) return;
        // limitado para não gerar chunks distantes no thread principal (o resto é com a Ruina)
        int longe = Math.min(160, Math.max(64, mundo.getServer().getPlayerManager().getViewDistance() * 16));
        for (ServerPlayerEntity p : mundo.getPlayers()) for (int n = 0; n < 4; n++) {
            BlockPos c = Incursao.posicaoPerto(mundo, p.getBlockPos(), n == 0 ? 10 : 40, n == 0 ? 40 : longe).down();
            int raio = 2 + (int) (progresso * (n == 0 ? 3 : 6));
            for (BlockPos pos : BlockPos.iterate(c.add(-raio, -raio, -raio), c.add(raio, raio, raio))) {
                double d = pos.getSquaredDistance(c);
                BlockState s = mundo.getBlockState(pos);
                if (d > raio * raio || !(s.isIn(BlockTags.DIRT) || s.isIn(BlockTags.LOGS) || s.isIn(BlockTags.LEAVES)
                        || s.isOf(Blocks.STONE) || s.isOf(Blocks.SAND))) continue;
                trocar(mundo, pos.toImmutable(), (pos.getY() < c.getY() - raio / 2 ? Blocks.MAGMA_BLOCK : Blocks.AIR).getDefaultState());
            }
            mundo.createExplosion(null, c.getX(), c.getY() + 1, c.getZ(), 1f + 3 * progresso, World.ExplosionSourceType.NONE);
            focos.add(c.down(raio / 2));
            if (focos.size() > 30) focos.remove(0);
        }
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
            if (progresso > Colapso.DESTRUICAO && tempo % (int) (50 - 35 * progresso) == 0) {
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
        if (!Paz.hostis()) return;
        for (ServerPlayerEntity p : mundo.getPlayers()) {
            if (p.isCreative() || p.isSpectator()) continue;
            if (tempo % 900 == 60) {
                p.sendMessage(Text.literal("§cEles atravessaram. Querem salvar a própria casa."), true);
                EntityType<?>[] tipos = {Invasor.TIPO};
                for (int i = 0; i < 1 + (int) (2 * progresso) && inimigos.size() < 9; i++)
                    soldado(mundo, p, tipos[mundo.random.nextInt(tipos.length)], "§cSoldado da outra Terra");
            }
            // Um boss espelho ("O Último Guardião") por jogador online, com a skin e o nick reais do player!
            if (progresso > 0.6f && chefesSpawnados.add(p.getUuid())) {
                MobEntity chefe = soldado(mundo, p, Invasor.TIPO, "§4§l" + p.getName().getString());
                if (chefe != null) {
                    chefeVeio = true;
                    if (chefe instanceof Invasor inv) inv.definirSkinJogador(p.getUuid());
                    chefe.setCustomNameVisible(true);
                    chefe.setGlowing(true);
                    chefe.getAttributeInstance(EntityAttributes.GENERIC_MAX_HEALTH).setBaseValue(150);
                    chefe.setHealth(150);
                    chefe.equipStack(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
                    chefe.equipStack(EquipmentSlot.CHEST, new ItemStack(Items.NETHERITE_CHESTPLATE));
                    p.sendMessage(Text.literal("§4" + p.getName().getString() + " §7(do outro universo): \"Eu também tenho quem proteger.\""), false);
                }
            }
        }
    }

    private static MobEntity soldado(ServerWorld mundo, ServerPlayerEntity p, EntityType<?> tipo, String nome) {
        Entity e = tipo.spawn(mundo, Incursao.posicaoPerto(mundo, p.getBlockPos(), 8, 16), SpawnReason.EVENT);
        if (!(e instanceof MobEntity mob)) return null;
        mob.setCustomName(Text.literal(nome));
        mob.setTarget(p);
        inimigos.add(mob.getUuid());
        return mob;
    }

    private static void queimar(ServerWorld mundo, int tempo) {
        List<BlockPos> vizinhas = new ArrayList<>();
        queimando.entrySet().removeIf(folha -> {
            BlockPos pos = folha.getKey();
            if (!mundo.isChunkLoaded(pos)) return true;
            BlockState atual = mundo.getBlockState(pos);
            if (!inflamavel(atual)) return true;
            // menos partículas, já que agora muita coisa queima ao mesmo tempo
            if ((tempo + pos.getX() + pos.getY() + pos.getZ()) % 10 == 0) {
                mundo.spawnParticles(ParticleTypes.FLAME, pos.getX() + 0.5, pos.getY() + 0.8, pos.getZ() + 0.5,
                        4, 0.4, 0.4, 0.4, 0.01);
                mundo.spawnParticles(ParticleTypes.SMOKE, pos.getX() + 0.5, pos.getY() + 1.2, pos.getZ() + 0.5,
                        2, 0.3, 0.3, 0.3, 0.01);
            }
            folha.setValue(folha.getValue() - 1);
            if (folha.getValue() > 0) return false;
            trocar(mundo, pos, Blocks.AIR.getDefaultState());
            for (net.minecraft.util.math.Direction lado : net.minecraft.util.math.Direction.values())
                vizinhas.add(pos.offset(lado));
            return true;
        });
        for (BlockPos v : vizinhas)
            acender(mundo, v);
    }

    static boolean neve(BlockState s) {
        return s.isOf(Blocks.SNOW) || s.isOf(Blocks.SNOW_BLOCK) || s.isOf(Blocks.POWDER_SNOW);
    }

    private static boolean inflamavel(BlockState s) {
        return s.isIn(BlockTags.LEAVES) || s.isIn(BlockTags.LOGS);
    }

    /** Folha queima em 2 a 4 s; madeira, em 15 a 30 s. */
    private static void acender(ServerWorld mundo, BlockPos pos) {
        float p = Incursao.progressoAtual();
        if (p < Colapso.INCINERACAO) return; // fogo só a partir dos 15 min
        if (queimando.size() >= 1500 || !mundo.isChunkLoaded(pos)) return;
        BlockState s = mundo.getBlockState(pos);
        if (s.isIn(BlockTags.LEAVES)) queimando.putIfAbsent(pos.toImmutable(), 40 + mundo.random.nextInt(41));
        else if (p >= Colapso.DESTRUICAO && s.isIn(BlockTags.LOGS)) queimando.putIfAbsent(pos.toImmutable(), 300 + mundo.random.nextInt(301));
    }

    private static void caos(ServerWorld mundo, int tempo, int total, float progresso) {
        for (ServerPlayerEntity p : mundo.getPlayers()) {
            // fases anunciadas na tela
            String fase = tempo == total / 4 ? "§cFASE I: O céu se parte"
                    : tempo == total / 2 ? "§cFASE II: A terra se levanta"
                    : tempo == total * 3 / 4 ? "§4FASE III: Ninguém vem nos salvar" : null;
            if (fase != null) {
                p.networkHandler.sendPacket(new TitleS2CPacket(Text.literal(fase)));
                p.playSound(SoundEvents.BLOCK_BELL_USE, SoundCategory.AMBIENT, 2f, 0.5f);
            }
            if (progresso > Colapso.DESTRUICAO && tempo % 500 == 0 && fendas.size() < 4)
                fendas.put(Incursao.posicaoPerto(mundo, p.getBlockPos(), 10, 20), 1200);
            // pedaços do chão sobem para o céu
            if (progresso > Colapso.COLAPSO && tempo % 3 == 0 && rochas.size() < 60 && mundo.getGameRules().getBoolean(IncursaoMod.DESTRUIR)) {
                BlockPos alvo = p.getBlockPos().add(mundo.random.nextBetween(-24, 24), 0,
                        mundo.random.nextBetween(-24, 24));
                if (!mundo.isChunkLoaded(alvo)) continue;
                BlockPos chao = mundo.getTopPosition(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, alvo).down();
                BlockState s = mundo.getBlockState(chao);
                if (!s.hasBlockEntity() && (s.isIn(BlockTags.DIRT) || s.isOf(Blocks.STONE) || s.isOf(Blocks.SAND))
                        && chao.getSquaredDistance(p.getBlockPos()) > 25) {
                    FallingBlockEntity rocha = FallingBlockEntity.spawnFromBlock(mundo, chao, s);
                    rocha.dropItem = false;
                    rocha.setNoGravity(true);
                    rocha.setVelocity(0, 0.15 + 0.3 * mundo.random.nextDouble(), 0);
                    rocha.velocityModified = true;
                    rochas.put(rocha.getUuid(), 90);
                }
            }
        }
        rochas.entrySet().removeIf(r -> {
            r.setValue(r.getValue() - 1);
            if (r.getValue() > 0) return false;
            Entity e = mundo.getEntity(r.getKey());
            if (e != null) e.discard();
            return true;
        });
        fendas.entrySet().removeIf(f -> {
            BlockPos pos = f.getKey();
            f.setValue(f.getValue() - 1);
            if (tempo % 3 == 0) mundo.spawnParticles(ParticleTypes.REVERSE_PORTAL,
                    pos.getX() + 0.5, pos.getY() + 3, pos.getZ() + 0.5, 40, 0.15, 1.8, 0.15, 0.02);
            if (f.getValue() % 300 == 0 && Paz.hostis() && inimigos.size() < 10 && !mundo.getPlayers().isEmpty()) {
                MobEntity m = soldado(mundo, mundo.getPlayers().get(0), Invasor.TIPO, "§5Vindo da fenda");
                if (m != null) m.refreshPositionAfterTeleport(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
            }
            return f.getValue() <= 0;
        });
    }

    private static void murchar(ServerWorld mundo, BlockPos centro) {
        boolean derreter = Incursao.progressoAtual() >= Colapso.INCINERACAO;
        BlockPos alvo = centro.add(mundo.random.nextBetween(-32, 32), 0, mundo.random.nextBetween(-32, 32));
        if (!mundo.isChunkLoaded(alvo)) return;
        BlockPos topo = mundo.getTopPosition(Heightmap.Type.MOTION_BLOCKING, alvo);
        BlockState emCima = mundo.getBlockState(topo);
        if (emCima.isIn(BlockTags.SMALL_FLOWERS)) trocar(mundo, topo, Blocks.DEAD_BUSH.getDefaultState());
        else if (emCima.isOf(Blocks.GRASS) || (derreter && neve(emCima))) trocar(mundo, topo, Blocks.AIR.getDefaultState());

        BlockPos chao = topo.down();
        BlockState estado = mundo.getBlockState(chao);
        if (estado.isOf(Blocks.GRASS_BLOCK)) trocar(mundo, chao, Blocks.COARSE_DIRT.getDefaultState());
        else if (derreter && neve(estado)) trocar(mundo, chao, Blocks.AIR.getDefaultState());
        else acender(mundo, chao);
    }

    static void trocar(ServerWorld mundo, BlockPos pos, BlockState novo) {
        if (mundo.getBlockState(pos).hasBlockEntity()) return;
        mundo.setBlockState(pos, novo, Block.NOTIFY_LISTENERS | Block.FORCE_STATE);
    }

    static void esquecer() {
        queimando.clear();
        fendas.clear();
        meteoros.clear();
        focos.clear();
    }

    static void encerrar(ServerWorld mundo) {
        encerrar(mundo, true);
    }

    static void encerrar(ServerWorld mundo, boolean limparInimigos) {
        focos.clear();
        meteoros.clear();
        fendas.clear();
        for (UUID id : rochas.keySet()) {
            Entity e = mundo.getEntity(id);
            if (e != null) e.discard();
        }
        rochas.clear();
        queimando.clear();
        if (limparInimigos) {
            for (UUID id : inimigos) {
                Entity e = mundo.getEntity(id);
                if (e != null) e.discard();
            }
            inimigos.clear();
        }
        chefeVeio = false;
        chefesSpawnados.clear();
        for (UUID id : ecos) {
            Entity e = mundo.getEntity(id);
            if (e != null) e.discard();
        }
        ecos.clear();
    }
}
