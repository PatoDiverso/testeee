package com.exemplo.incursao;

import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LightningEntity;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.boss.BossBar;
import net.minecraft.entity.boss.ServerBossBar;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.Heightmap;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class Incursao {
    private static boolean ativa, destruida, novaTerra;
    private static int tempo, total, depois;
    private static boolean empurrando;
    static boolean jaSegurou; // os Dez Anéis só seguram uma vez por incursão
    private static int empurrao;
    private static int terras = 2; // quantas Terras estão nesta incursão
    private static int destruidas; // um bit por Terra inimiga destruída pela bomba
    static final int MAX_TERRAS = 8; // cada Terra são milhares de quadrados por quadro
    private static final int EMPURRAO = 400; // 20 s até sumir no horizonte
    private static BlockPos nucleo;
    private static int quebrando; // ticks da animação da sua Terra se partindo
    private static boolean outraSobrou; // vocês moram na Terra deles
    private static final java.util.Map<UUID, BlockPos> RACHAS = new java.util.HashMap<>();
    private static final java.util.Map<UUID, Integer> DERIVA = new java.util.HashMap<>(); // ticks à deriva no espaço sem nave
    private static final java.util.Map<UUID, UUID> NAVES_RESGATE = new java.util.HashMap<>(); // player -> nave 3D de resgate
    private static final java.util.Map<UUID, Integer> DOBRA_RESGATE = new java.util.HashMap<>(); // ticks até o salto de dobra
    private static final java.util.Map<UUID, Integer> PORTAL_RESGATE = new java.util.HashMap<>(); // ticks diante do portal roxo -> Nova Terra
    private static boolean bombaUsada; // eles só têm uma bomba por incursão
    private static BlockState blocoOriginal;
    private static int bombaTempo, bombaTotal;
    private static final List<UUID> invasores = new ArrayList<>();
    private static final ServerBossBar barra = new ServerBossBar(
            Text.literal("INCURSÃO"), BossBar.Color.RED, BossBar.Style.NOTCHED_10);
    private static final ServerBossBar barraBomba = new ServerBossBar(
            Text.literal("BOMBA INIMIGA"), BossBar.Color.PURPLE, BossBar.Style.NOTCHED_6);

    static int terras() { return Math.max(2, terras); } // 0 em mundos salvos antes
    static int limiteInvasores() { return 8 + 17 * (terras() - 2) / 6; } // 2 Terras: 8; 8 Terras: 25

    static boolean destruida(int i) { return (destruidas >> i & 1) != 0; }

    /** A bomba destrói só as Terras onde foi plantada; a incursão acaba quando não sobra nenhuma. */
    static void destruirTerras(MinecraftServer server, java.util.Set<Integer> alvos) {
        if (!ativa) return;
        int novas = destruidas;
        for (int i : alvos) novas |= 1 << i;
        if (alvos.contains(0)) avisar(server, "§8Lia, Tomé e Rosa moravam lá.");
        if (Integer.bitCount(novas) >= terras() - 1) { // a última explode com a animação final
            Multiverso.terminou(Multiverso.DESTRUIU);
            detonarOutraTerra(server);
            return;
        }
        destruidas = novas;
        sincronizar(server, (float) tempo / total);
        avisar(server, "§a§lTerra destruída! §eAinda restam " + (terras() - 1 - Integer.bitCount(destruidas)) + ".");
        for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList())
            p.playSound(SoundEvents.ENTITY_GENERIC_EXPLODE, SoundCategory.MASTER, 1.5f, 0.5f);
        // quem estava numa delas é lançado ao espaço, SEM nave (a nave de resgate 3D vem buscá-lo!)
        for (ServerPlayerEntity p : List.copyOf(server.getWorld(Missao.OUTRA).getPlayers())) {
            int i = Missao.regiao(server, p.getBlockPos());
            if (alvos.contains(i)) {
                Vec3d orb = Cosmos.orbita(Cosmos.outra((float) tempo / total, i, terras()));
                ejetarSemNave(server, p, orb);
            }
        }
    }

    public static boolean iniciar(MinecraftServer server, int segundos) {
        return iniciar(server, segundos, 2);
    }

    static boolean iniciar(MinecraftServer server, int segundos, int quantas) {
        ServerWorld mundo = server.getOverworld();
        if (ativa || mundo.getPlayers().isEmpty()) return false;
        if (depois > 0) encerrar(server);
        ServerPlayerEntity alvo = mundo.getPlayers().get(mundo.random.nextInt(mundo.getPlayers().size()));

        restaurar(server);
        nucleo = null;
        ativa = true;
        mundo.setWeather(0, segundos * 20, true, false);
        tempo = 0;
        total = segundos * 20;
        jaSegurou = false;
        bombaUsada = false;
        outraSobrou = false;
        quebrando = 0;
        empurrando = false;
        terras = quantas;
        destruidas = 0;
        avisar(server, "§4§lINCURSÃO DETECTADA! §c" + (quantas == 2 ? "Outra Terra está se aproximando."
                : "Outras " + (quantas - 1) + " Terras estão se aproximando."));
        total += Multiverso.aoIniciar(server, total);
        Missao.iniciar(server, alvo);
        return true;
    }

    /** De 0 a 1 durante a incursão; -1 sem incursão. */
    static float progressoAtual() {
        return ativa && total > 0 ? Math.min(1f, (float) tempo / total) : -1f;
    }

    static void tick(MinecraftServer server) {
        ServerWorld mundo = server.getOverworld();
        Random random = mundo.random;
        Missao.tick(server);
        resgateEspacial(server);
        if (destruida && server.getTicks() % 20 == 0) semTerra(server);

        if (!ativa && depois > 0) {
            depoisDoFim(server, mundo);
            return;
        }
        if (!ativa) {
            // em média uma vez por hora de jogo, se a regra estiver ligada
            if (mundo.getGameRules().getBoolean(IncursaoMod.ALEATORIA) && random.nextInt(72000) == 0) {
                iniciar(server, 1800);
            }
            return;
        }
        ServerWorld la = server.getWorld(Missao.OUTRA);
        if (server.getPlayerManager().getPlayerList().isEmpty()) return; // pausa só sem ninguém no servidor

        if (quebrando > 0) {
            rachar(mundo, quebrando);
            if (++quebrando > 200) mudarDeTerra(server, mundo);
            return;
        }

        if (empurrando) {
            empurrao++;
            feixe(server, Paz.bloco() != null ? Paz.bloco() : mundo.getSpawnPos(), (float) empurrao / EMPURRAO);
            if (empurrao % 10 == 0) sincronizar(server, (float) tempo / total);
            if (empurrao >= EMPURRAO && Paz.ataque()) {
                avisar(server, terras() == 2 ? "§a§lO Repulsor destruiu a outra Terra."
                        : "§a§lAs outras Terras se destruíram. Só sobrou a sua.");
                Multiverso.terminou(Multiverso.DESTRUIU);
                detonarOutraTerra(server);
            } else if (empurrao >= EMPURRAO) {
                avisar(server, "§a§lAs Terras se afastaram. Ninguém precisou morrer.");
                Multiverso.terminou(Multiverso.SALVAS);
                encerrar(server);
            }
            return;
        }

        tempo++;
        Paz.tick(mundo, tempo, total);
        Guerra.tick(mundo, tempo, total);
        if (!ativa) return; // A guerra pode encerrar a missão no meio deste tick.
        float progresso = Math.min(1f, (float) tempo / total);
        Melancolia.tick(mundo, tempo, total, progresso);
        Ruina.nivel(server, Colapso.nivel(progresso));
        if (tempo < total) Multiverso.destrocos(mundo, tempo, progresso);

        // Os invasores agem de forma independente (não esperam você plantar a sua bomba!)
        // Assim, no multiplayer dá para dividir Equipe Defesa x Equipe Ataque ao mesmo tempo.
        if (nucleo == null && !bombaUsada && tempo < total && tempo >= Math.max(100, total / 5) && !mundo.getPlayers().isEmpty()) {
            ServerPlayerEntity alvo = mundo.getPlayers().get(random.nextInt(mundo.getPlayers().size()));
            plantarBomba(server, alvo);
            if (nucleo != null) Paz.quebrarTregua();
        }

        // núcleo destruído: desarma a bomba deles, MAS NÃO destrói a outra Terra!
        if (nucleo != null && tempo < total && mundo.isChunkLoaded(nucleo) && !mundo.getBlockState(nucleo).isOf(Blocks.CRYING_OBSIDIAN)) {
            avisar(server, "§a§lBomba deles desarmada! §eA sua Terra está segura por enquanto — a incursão continua!");
            if (mundo.getBlockState(nucleo).isAir()) mundo.setBlockState(nucleo, Blocks.SOUL_LANTERN.getDefaultState());
            for (ServerPlayerEntity p : mundo.getPlayers())
                p.playSound(SoundEvents.ENTITY_PLAYER_LEVELUP, SoundCategory.MASTER, 1.0f, 1.2f);
            nucleo = null;
            bombaTempo = bombaTotal = 0;
            barraBomba.clearPlayers();
        }
        // timer da bomba inimiga: se chegar a zero, ela explode e destrói a sua Terra!
        if (nucleo != null && tempo < total) {
            if (bombaTempo > 0) {
                bombaTempo--;
                int seg = (bombaTempo + 19) / 20;
                barraBomba.setPercent(Math.max(0f, (float) bombaTempo / Math.max(1, bombaTotal)));
                barraBomba.setName(Text.literal(String.format("§d§lBOMBA INIMIGA - explode em %d:%02d", seg / 60, seg % 60)));
                for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) {
                    if (p.getWorld().getRegistryKey() == World.OVERWORLD) barraBomba.addPlayer(p);
                    else barraBomba.removePlayer(p);
                }
                if (bombaTempo == 0) {
                    barraBomba.clearPlayers();
                    bombaExplodiuSuaTerra(server, mundo);
                    return;
                }
            }
        } else {
            barraBomba.clearPlayers();
        }
        if (tempo >= total) {
            // 22 s de colisão jogável: o mundo se desfaz em volta antes do fim
            if (tempo == total) {
                Missao.prender(server);
                barra.clearPlayers();
        barraBomba.clearPlayers();
        bombaTempo = bombaTotal = 0;
                for (ServerPlayerEntity p : naSuperficie(server))
                    p.addStatusEffect(new net.minecraft.entity.effect.StatusEffectInstance(
                            net.minecraft.entity.effect.StatusEffects.RESISTANCE, 460, 4));
                cutscene(server, 2f); // todos, inclusive quem está no espaço
                avisar(server, "§4§lOs mundos colidem!");
                for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList())
                    p.playSound(net.minecraft.sound.SoundEvent.of(new net.minecraft.util.Identifier("incursao", "colisao")), SoundCategory.MASTER, 1f, 1f);
            }
            impacto(server, tempo - total);
            if (tempo >= total + 440) colidir(server, mundo);
            return;
        }
        // farol no Núcleo (com aura roxa ameaçadora), reforço de guardas e distância na tela
        if (nucleo != null && tempo % 4 == 0) {
            mundo.spawnParticles(net.minecraft.particle.ParticleTypes.END_ROD,
                    nucleo.getX() + 0.5, nucleo.getY() + 14, nucleo.getZ() + 0.5, 20, 0.1, 7, 0.1, 0);
            mundo.spawnParticles(net.minecraft.particle.ParticleTypes.REVERSE_PORTAL,
                    nucleo.getX() + 0.5, nucleo.getY() + 1.5, nucleo.getZ() + 0.5, 10, 1.2, 1.2, 1.2, 0.02);
        }
        if (nucleo != null && tempo % 600 == 0 && mundo.isChunkLoaded(nucleo)) {
            protegerBomba(mundo, nucleo, 2);
        }
        if (nucleo != null && tempo % 20 == 0) {
            int seg = (Math.max(0, bombaTempo) + 19) / 20;
            for (ServerPlayerEntity p : mundo.getPlayers()) {
                int d = (int) Math.sqrt(p.getBlockPos().getSquaredDistance(nucleo));
                p.sendMessage(Text.literal(String.format("§dBomba deles: §c%d:%02d §7| §d%d blocos §7(X %d Z %d)",
                        seg / 60, seg % 60, d, nucleo.getX(), nucleo.getZ())), true);
            }
        }

        if (tempo % 10 == 0) sincronizar(server, progresso);

        for (ServerPlayerEntity p : mundo.getPlayers()) {
            // tremores e batimentos ficam mais frequentes perto do fim
            if (tempo % (int) (100 - 80 * progresso) == 0) {
                p.playSound(SoundEvents.ENTITY_WARDEN_HEARTBEAT, SoundCategory.AMBIENT, 1f, 0.6f);
                if (progresso > 0.5f && p.isOnGround()) {
                    p.addVelocity((random.nextFloat() - 0.5) * 0.4, 0.15, (random.nextFloat() - 0.5) * 0.4);
                    p.velocityModified = true;
                }
            }
            if (random.nextFloat() < 0.002f + 0.02f * progresso) {
                LightningEntity raio = EntityType.LIGHTNING_BOLT.create(mundo);
                if (raio != null) {
                    raio.refreshPositionAfterTeleport(Vec3d.ofBottomCenter(posicaoPerto(mundo, p.getBlockPos(), 10, 60)));
                    raio.setCosmetic(true);
                    mundo.spawnEntity(raio);
                }
            }
            if (tempo % 900 == 0 && Paz.hostis()) invadir(mundo, p);
        }
    }

    /** Quem está em uma das duas Terras (cópia: a lista muda ao teleportar). */
    private static java.util.List<ServerPlayerEntity> naSuperficie(MinecraftServer server) {
        var lista = new java.util.ArrayList<>(server.getOverworld().getPlayers());
        lista.addAll(server.getWorld(Missao.OUTRA).getPlayers());
        return lista;
    }

    /** Tremores, explosões, raios e brasas em volta de cada jogador durante a colisão. */
    private static void impacto(MinecraftServer server, int t) {
        boolean destruir = server.getOverworld().getGameRules().getBoolean(IncursaoMod.DESTRUIR);
        for (ServerPlayerEntity p : naSuperficie(server)) {
            ServerWorld mundo = p.getServerWorld();
            Random random = mundo.random;
            if (t % 20 == 0) {
                BlockPos pos = posicaoPerto(mundo, p.getBlockPos(), 10, 48);
                mundo.createExplosion(null, pos.getX(), pos.getY(), pos.getZ(), Math.min(4f, 3f + t / 220f),
                        destruir ? World.ExplosionSourceType.TNT : World.ExplosionSourceType.NONE);
                mundo.spawnParticles(net.minecraft.particle.ParticleTypes.LAVA,
                        pos.getX(), pos.getY() + 1, pos.getZ(), 30, 2, 1, 2, 0);
            }
            if (t % 15 == 0) {
                LightningEntity raio = EntityType.LIGHTNING_BOLT.create(mundo);
                if (raio != null) {
                    raio.refreshPositionAfterTeleport(Vec3d.ofBottomCenter(posicaoPerto(mundo, p.getBlockPos(), 12, 60)));
                    raio.setCosmetic(true);
                    mundo.spawnEntity(raio);
                }
            }
            if (t % 10 == 0 && p.isOnGround()) {
                p.addVelocity((random.nextFloat() - 0.5) * 0.5, 0.2, (random.nextFloat() - 0.5) * 0.5);
                p.velocityModified = true;
            }
            mundo.spawnParticles(net.minecraft.particle.ParticleTypes.FLAME,
                    p.getX(), p.getY() + 14, p.getZ(), 12, 20, 6, 20, 0.3);
        }
    }

    private static void cutscene(MinecraftServer server, float tipo) {
        for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) {
            PacketByteBuf buf = PacketByteBufs.create();
            buf.writeFloat(tipo);
            ServerPlayNetworking.send(p, IncursaoMod.SYNC, buf);
        }
    }

    static boolean semCasa() { return destruida && !novaTerra; }

    static boolean novaTerra() { return novaTerra; }

    static void acharTerra(MinecraftServer server) {
        // Não perca os demais jogadores que já entraram no portal.
        var pendentes = new java.util.HashMap<>(PORTAL_RESGATE);
        encerrar(server);
        PORTAL_RESGATE.putAll(pendentes);
        Missao.resgatar(server); // solta os exilados; quem está no espaço fica lá
        Ruina.parar(server);
        novaTerra = true;
        outraSobrou = false;
        avisar(server, "§a§lOutro universo. Há uma Terra aqui, e ela está inteira.");
    }

    public static void restaurar(MinecraftServer server) {
        if (!ativa) Ruina.parar(server);
        if (!destruida) return;
        destruida = novaTerra = outraSobrou = false;
        enviarSync(server, 4f);
    }

    /** Não existe mais Overworld: quem aparecer lá (renascer, portal, login) fica à deriva no espaço. */
    private static void semTerra(MinecraftServer server) {
        enviarSync(server, novaTerra ? 5f : 3f);
        if (outraSobrou) {
            enviarSync(server, 8f);
            for (ServerPlayerEntity p : List.copyOf(server.getOverworld().getPlayers())) {
                ejetarSemNave(server, p, Cosmos.CASA.pos().add(0, 420, 1000));
            }
            return;
        }
        for (ServerPlayerEntity p : List.copyOf(server.getOverworld().getPlayers())) {
            if (novaTerra) {
                NaveVoadora.transferir(p, server.getWorld(Cosmos.NOVA), new Vec3d(4.5, 180, 0.5));
            } else {
                ejetarSemNave(server, p, Cosmos.CASA.pos().add(0, 420, 1000));
            }
        }
    }

    static boolean emResgate(UUID nave) {
        return NAVES_RESGATE.containsValue(nave);
    }

    // Desmontar no espaço pode enfileirar um reembarque. Cancele só depois de desmontar.
    static void iniciarDeriva(ServerPlayerEntity p, ServerWorld espaco) {
        UUID id = p.getUuid();
        Entity veiculo = p.getVehicle();
        p.stopRiding();
        NaveVoadora.cancelarEspera(id);
        if (veiculo instanceof NaveVoadora nv && !nv.hasPassengers()) nv.discard();
        UUID anterior = NAVES_RESGATE.remove(id);
        if (anterior != null && espaco.getEntity(anterior) instanceof NaveVoadora antiga
                && !antiga.hasPassengers()) antiga.discard();
        DOBRA_RESGATE.remove(id);
        PORTAL_RESGATE.remove(id);
        DERIVA.put(id, 0);
    }

    private static void ejetarSemNave(MinecraftServer server, ServerPlayerEntity p, Vec3d deriva) {
        ServerWorld espaco = server.getWorld(Cosmos.ESPACO);
        if (espaco == null) return;
        iniciarDeriva(p, espaco);
        p.addStatusEffect(new net.minecraft.entity.effect.StatusEffectInstance(
                net.minecraft.entity.effect.StatusEffects.SLOW_FALLING, 400, 0, false, false));
        p.addStatusEffect(new net.minecraft.entity.effect.StatusEffectInstance(
                net.minecraft.entity.effect.StatusEffects.RESISTANCE, 400, 4, false, false));
        p.teleport(espaco, deriva.x, deriva.y, deriva.z, p.getYaw(), 0f);
        p.setVelocity(0, 0.04, 0);
        p.velocityModified = true;
        p.fallDistance = 0f;
    }

    /** Resgate visual com nave 3D: a nave voa até o jogador, o coloca dentro e salta em dobra para a Terra viva mais próxima! */
    private static void resgateEspacial(MinecraftServer server) {
        ServerWorld espaco = server.getWorld(Cosmos.ESPACO);
        if (espaco == null) return;
        int agora = server.getTicks();

        // 1) Atualiza jogadores que JÁ foram colocados dentro da nave de resgate (contagem para a dobra)
        var itDobra = DOBRA_RESGATE.entrySet().iterator();
        while (itDobra.hasNext()) {
            var entry = itDobra.next();
            UUID id = entry.getKey();
            ServerPlayerEntity p = server.getPlayerManager().getPlayer(id);
            if (p == null || !p.isAlive() || p.getWorld() != espaco) {
                itDobra.remove();
                continue;
            }
            int resta = entry.getValue() - 1;
            if (resta > 0) {
                entry.setValue(resta);
                if (resta % 4 == 0) {
                    espaco.spawnParticles(net.minecraft.particle.ParticleTypes.END_ROD,
                            p.getX(), p.getY() + 1.0, p.getZ(), 12, 2.5, 1.0, 2.5, 0.15);
                    espaco.spawnParticles(net.minecraft.particle.ParticleTypes.SOUL_FIRE_FLAME,
                            p.getX(), p.getY() + 0.5, p.getZ(), 8, 1.8, 0.6, 1.8, 0.08);
                }
                continue;
            }
            // Motor de dobra acionado!
            itDobra.remove();
            espaco.spawnParticles(net.minecraft.particle.ParticleTypes.FLASH,
                    p.getX(), p.getY() + 1.0, p.getZ(), 2, 0.2, 0.2, 0.2, 0);
            espaco.spawnParticles(net.minecraft.particle.ParticleTypes.END_ROD,
                    p.getX(), p.getY() + 1.0, p.getZ(), 45, 3.0, 2.0, 3.0, 0.35);
            p.playSound(SoundEvents.ENTITY_ENDERMAN_TELEPORT, SoundCategory.MASTER, 1.3f, 0.7f);
            p.playSound(SoundEvents.ENTITY_PLAYER_LEVELUP, SoundCategory.MASTER, 1.0f, 1.1f);

            if (!destruida) {
                p.getCommandTags().remove(Viagem.NO_ESPACO);
                NaveVoadora.transferir(p, espaco, Cosmos.orbita(Cosmos.CASA));
                p.sendMessage(Text.literal("§a§lDOBRA CONCLUÍDA! §fVocê chegou à órbita da sua Terra."), false);
            } else if (novaTerra) {
                p.getCommandTags().remove(Viagem.NO_ESPACO);
                NaveVoadora.transferir(p, server.getWorld(Cosmos.NOVA), new Vec3d(4.5, 180, 0.5));
                p.sendMessage(Text.literal("§a§lDOBRA CONCLUÍDA! §fVocê chegou à Nova Terra."), false);
            } else if (outraSobrou) {
                p.getCommandTags().remove(Viagem.NO_ESPACO);
                NaveVoadora.transferir(p, espaco, Cosmos.orbita(Cosmos.outra(1f)));
                p.sendMessage(Text.literal("§a§lDOBRA CONCLUÍDA! §fVocê chegou à órbita da única Terra viva restante."), false);
            } else {
                // Colisão total: a nave leva primeiro ao PORTAL ROXO e depois atravessa para a nova Terra!
                NaveVoadora.transferir(p, espaco, Cosmos.FENDA.add(0, 0, 900));
                PORTAL_RESGATE.put(id, 60); // 3 s olhando o portal roxo antes de atravessar
                p.sendMessage(Text.literal("§d§lPORTAL ENCONTRADO! §fA nave está entrando no portal roxo..."), false);
            }
        }

        // 1.5) Jogadores diante do portal roxo sendo levados para a Nova Terra
        // acharTerra encerra a incursão e limpa mapas. Processe uma cópia das chaves.
        for (UUID id : List.copyOf(PORTAL_RESGATE.keySet())) {
            Integer restante = PORTAL_RESGATE.get(id);
            if (restante == null) continue;
            ServerPlayerEntity p = server.getPlayerManager().getPlayer(id);
            if (p == null || !p.isAlive() || p.getWorld() != espaco) {
                PORTAL_RESGATE.remove(id);
                continue;
            }
            int resta = restante - 1;
            if (resta > 0) {
                PORTAL_RESGATE.put(id, resta);
                if (resta % 4 == 0) {
                    espaco.spawnParticles(net.minecraft.particle.ParticleTypes.REVERSE_PORTAL,
                            p.getX(), p.getY() + 1.0, p.getZ(), 18, 2.5, 1.5, 2.5, 0.25);
                    espaco.spawnParticles(net.minecraft.particle.ParticleTypes.END_ROD,
                            p.getX(), p.getY() + 1.0, p.getZ(), 8, 1.8, 1.0, 1.8, 0.12);
                }
                continue;
            }
            PORTAL_RESGATE.remove(id);
            p.getCommandTags().remove(Viagem.NO_ESPACO);
            if (!novaTerra) acharTerra(server);
            p.playSound(SoundEvents.ENTITY_ENDERMAN_TELEPORT, SoundCategory.MASTER, 1.4f, 0.6f);
            p.playSound(SoundEvents.ENTITY_PLAYER_LEVELUP, SoundCategory.MASTER, 1.1f, 1.1f);
            NaveVoadora.transferir(p, server.getWorld(Cosmos.NOVA), new Vec3d(4.5, 180, 0.5));
            p.sendMessage(Text.literal("§a§lOUTRO UNIVERSO! §fA nave de resgate atravessou o portal até uma Terra viva."), false);
        }

        // 2) Atualiza naves 3D voando em direção a jogadores à deriva
        var itNave = NAVES_RESGATE.entrySet().iterator();
        while (itNave.hasNext()) {
            var entry = itNave.next();
            UUID id = entry.getKey();
            ServerPlayerEntity p = server.getPlayerManager().getPlayer(id);
            Entity e = espaco.getEntity(entry.getValue());
            if (p == null || !p.isAlive() || p.getWorld() != espaco || p.getVehicle() instanceof NaveVoadora
                    || !(e instanceof NaveVoadora nave) || !nave.isAlive()) {
                if (e instanceof NaveVoadora abandonada && !abandonada.hasPassengers()) abandonada.discard();
                itNave.remove();
                continue;
            }
            Vec3d alvo = p.getPos().add(0, 0.4, 0);
            Vec3d delta = alvo.subtract(nave.getPos());
            double dist = delta.length();
            if (dist < 4.5) {
                // Chegou! Coloca o jogador dentro da nave e inicia a dobra!
                itNave.remove();
                DERIVA.remove(id);
                p.stopRiding();
                if (!p.startRiding(nave, true)) {
                    if (!nave.hasPassengers()) nave.discard();
                    continue;
                }
                DOBRA_RESGATE.put(id, 40); // 2 s carregando o motor de dobra
                p.sendMessage(Text.literal("§b§lRESGATE! §fVocê entrou na nave — acionando motor de dobra..."), true);
                p.playSound(SoundEvents.ENTITY_WARDEN_SONIC_CHARGE, SoundCategory.MASTER, 1.0f, 1.15f);
                continue;
            }
            double vel = Math.min(dist, Math.max(0.45, dist * 0.035));
            Vec3d passo = delta.normalize().multiply(vel);
            float yaw = (float) (Math.toDegrees(Math.atan2(delta.z, delta.x)) - 90.0);
            nave.refreshPositionAndAngles(nave.getX() + passo.x, nave.getY() + passo.y, nave.getZ() + passo.z, yaw, 0f);
            nave.setVelocity(Vec3d.ZERO);
            if (agora % 2 == 0) {
                Vec3d tras = nave.getPos().subtract(delta.normalize().multiply(2.0));
                espaco.spawnParticles(net.minecraft.particle.ParticleTypes.SOUL_FIRE_FLAME,
                        tras.x, tras.y + 0.5, tras.z, 6, 0.35, 0.25, 0.35, 0.03);
                espaco.spawnParticles(net.minecraft.particle.ParticleTypes.END_ROD,
                        tras.x, tras.y + 0.5, tras.z, 3, 0.25, 0.2, 0.25, 0.02);
            }
        }

        // 3) Detecta novos jogadores sozinhos no espaço sem nave (fora da Lua)
        if (espaco.getPlayers().isEmpty()) {
            DERIVA.clear();
            return;
        }
        for (ServerPlayerEntity p : List.copyOf(espaco.getPlayers())) {
            UUID id = p.getUuid();
            if (DOBRA_RESGATE.containsKey(id) || NAVES_RESGATE.containsKey(id)
                    || PORTAL_RESGATE.containsKey(id) || NaveVoadora.embarquePendente(id)) {
                DERIVA.remove(id);
                continue;
            }
            boolean semNave = !(p.getVehicle() instanceof NaveVoadora);
            boolean foraDaLua = p.getX() < 150000;
            if (!semNave || !foraDaLua || !p.isAlive() || p.isSpectator()) {
                DERIVA.remove(id);
                continue;
            }
            // Conte ticks individuais, sem depender da fase do relógio global do servidor.
            int t = Math.min(100, DERIVA.getOrDefault(id, 0) + 1);
            DERIVA.put(id, t);
            if (t >= 100) {
                NaveVoadora nave = NaveVoadora.TIPO.create(espaco);
                if (nave == null) {
                    DERIVA.put(id, 80);
                    continue;
                }
                Vec3d frente = p.getRotationVector().normalize();
                Vec3d spawn = p.getPos().add(frente.multiply(48)).add(0, 6, 0);
                nave.refreshPositionAndAngles(spawn.x, spawn.y, spawn.z, p.getYaw() + 180f, 0f);
                nave.setNoGravity(true);
                if (!espaco.spawnEntity(nave)) {
                    DERIVA.put(id, 80); // tente de novo após um segundo
                    continue;
                }
                DERIVA.remove(id);
                NAVES_RESGATE.put(id, nave.getUuid());
                p.sendMessage(Text.literal("§e§lSINAL DETECTADO! §fUma nave de resgate está vindo te buscar!"), false);
                p.playSound(SoundEvents.BLOCK_BEACON_AMBIENT, SoundCategory.MASTER, 1.0f, 1.2f);
            }
        }
        if (agora % 20 == 0) DERIVA.keySet().removeIf(id -> {
            ServerPlayerEntity p = server.getPlayerManager().getPlayer(id);
            return p == null || p.getWorld() != espaco;
        });
    }

    private static void enviarSync(MinecraftServer server, float valor) {
        for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) {
            PacketByteBuf buf = PacketByteBufs.create();
            buf.writeFloat(valor);
            ServerPlayNetworking.send(p, IncursaoMod.SYNC, buf);
        }
    }

    /** Adia a colisão em alguns ticks (Dez Anéis). */
    static void atrasar(int ticks) {
        if (podeEmpurrar()) total += ticks;
    }

    static boolean podeEmpurrar() {
        return ativa && !empurrando && quebrando == 0 && tempo < total;
    }

    /** Ticks restantes até a colisão; -1 quando não existe uma incursão ativa. */
    static int ticksAteImpacto() {
        return ativa && !empurrando ? Math.max(0, total - tempo) : -1;
    }

    /** Os Dez Anéis só conseguem conter a aproximação no último minuto. */
    static boolean podeSegurarComAneis() {
        int restantes = ticksAteImpacto();
        return restantes >= 0 && restantes <= 20 * 60 && restantes > 0;
    }

    /** Manda o cliente desenhar o raio; sem pacote por 1 s, ele some sozinho. */
    static void feixe(MinecraftServer server, BlockPos pos, float empurrao) {
        for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) {
            PacketByteBuf buf = PacketByteBufs.create();
            buf.writeBlockPos(pos);
            buf.writeFloat(empurrao);
            buf.writeBoolean(Incursao.empurrando && Paz.ataque());
            ServerPlayNetworking.send(p, IncursaoMod.FEIXE, buf);
        }
    }

    static boolean empurrar(MinecraftServer server) {
        if (!podeEmpurrar()) return false;
        empurrando = true;
        empurrao = 0;
        if (Paz.ataque()) {
            Missao.fechar(server); // ninguém pousa numa Terra em guerra
            avisar(server, terras() == 2 ? "§cO Repulsor abre fogo contra a outra Terra!" : "§cAs outras Terras começam a se atacar!");
        } else avisar(server, terras() == 2 ? "§bO Repulsor acorda. A outra Terra começa a recuar."
                : "§bO Repulsor acorda. As outras Terras começam a recuar.");
        return true;
    }

    /** Detonação acionada pelo Controle Remoto da Bomba (da outra Terra, do Espaço ou da sua Terra). */
    static void detonarOutraTerra(MinecraftServer server) {
        if (!ativa || quebrando > 0) return;
        avisar(server, "§7§oDo outro lado, o céu deles apagou. Ninguém lá vai saber o seu nome.");
        avisar(server, "§cOs invasores que restaram na sua Terra não têm mais casa — eles continuam lutando!");
        ServerWorld mundo = server.getOverworld();
        if (nucleo != null && mundo.isChunkLoaded(nucleo) && mundo.getBlockState(nucleo).isOf(Blocks.CRYING_OBSIDIAN))
            mundo.setBlockState(nucleo, Blocks.SOUL_LANTERN.getDefaultState());
        nucleo = null;
        bombaTempo = bombaTotal = 0;
        barraBomba.clearPlayers();
        // Marca todas as Terras inimigas (e suas luas) como destruídas antes da cutscene final
        destruidas = (1 << Math.max(1, terras() - 1)) - 1;
        sincronizar(server, Math.max(0f, progressoAtual()));
        float progAgora = progressoAtual();
        cutscene(server, 7f);
        for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList())
            p.playSound(SoundEvents.ENTITY_GENERIC_EXPLODE, SoundCategory.MASTER, 1.5f, 0.5f);
        Vec3d posOutra = Cosmos.outra(Math.max(0f, progAgora)).pos();
        for (ServerPlayerEntity p : List.copyOf(server.getWorld(Missao.OUTRA).getPlayers()))
            Viagem.exilarPerto(p, posOutra, "§a§lMUNDO DESTRUÍDO!", "§7Você foi lançado para fora da explosão em órbita.");
        // manterInvasores = true: os invasores sobreviventes NÃO somem ao destruir o planeta deles!
        encerrar(server, false);
    }

    private static boolean podeFortificar(ServerWorld mundo, BlockPos pos) {
        BlockState bloco = mundo.getBlockState(pos);
        return !bloco.hasBlockEntity() && bloco.getHardness(mundo, pos) >= 0;
    }

    static void plantarBomba(MinecraftServer server, ServerPlayerEntity p) {
        ServerWorld mundo = server.getOverworld();
        if (!ativa || bombaUsada || nucleo != null || tempo >= total) return;
        BlockPos local = posicaoPerto(mundo, p.getBlockPos(), 30, 50);
        if (!mundo.getBlockState(local).isReplaceable() || mundo.getBlockState(local).hasBlockEntity()
                || local.getY() >= mundo.getTopY() - 1 || local.getY() <= mundo.getBottomY()) return;
        bombaUsada = true;
        nucleo = local;
        blocoOriginal = mundo.getBlockState(nucleo);

        if (mundo.getGameRules().getBoolean(IncursaoMod.DESTRUIR)) {
            // Fortificação de contenção ao redor da bomba para torná-la mais difícil de quebrar
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    BlockPos base = nucleo.add(dx, -1, dz);
                    if (podeFortificar(mundo, base)) {
                        mundo.setBlockState(base, (dx == 0 || dz == 0 ? Blocks.OBSIDIAN : Blocks.BLACKSTONE).getDefaultState());
                    }
                }
            }
            // 4 blocos de proteção lateral (obsidianas/blackstone) nos lados cardeais
            for (int[] off : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                BlockPos lado = nucleo.add(off[0], 0, off[1]);
                if (podeFortificar(mundo, lado))
                    mundo.setBlockState(lado, Blocks.OBSIDIAN.getDefaultState());
            }
            // Pilares curtos nos cantos com lanterna das almas
            for (int dx : new int[]{-1, 1}) {
                for (int dz : new int[]{-1, 1}) {
                    BlockPos canto = nucleo.add(dx, 0, dz);
                    BlockPos topo = nucleo.add(dx, 1, dz);
                    if (podeFortificar(mundo, canto))
                        mundo.setBlockState(canto, Blocks.BLACKSTONE.getDefaultState());
                    if (podeFortificar(mundo, topo))
                        mundo.setBlockState(topo, Blocks.SOUL_LANTERN.getDefaultState());
                }
            }
        }
        mundo.setBlockState(nucleo, Blocks.CRYING_OBSIDIAN.getDefaultState());
        // Timer próprio da bomba inimiga: sempre menor que o tempo restante da incursão
        int restanteIncursao = Math.max(200, total - tempo);
        bombaTotal = Math.min(3600, Math.max(120, Math.min(restanteIncursao - 100, restanteIncursao * 2 / 3)));
        bombaTempo = bombaTotal;
        // Escolta inicial protegendo a bomba
        protegerBomba(mundo, nucleo, 3);
        int seg = (bombaTempo + 19) / 20;
        avisar(server, String.format("§4§lELES PLANTARAM UMA BOMBA FORTIFICADA! §cExplode em %d:%02d — quebre a obsidiana chorona em X %d Y %d Z %d",
                seg / 60, seg % 60, nucleo.getX(), nucleo.getY(), nucleo.getZ()));
    }

    /** Spawna guardas da bomba ao redor do núcleo, respeitando o limite de invasores. */
    private static void protegerBomba(ServerWorld mundo, BlockPos centro, int qtd) {
        invasores.removeIf(id -> {
            Entity e = mundo.getEntity(id);
            return e == null || !e.isAlive();
        });
        int pertoDaBomba = mundo.getEntitiesByClass(Invasor.class,
                new net.minecraft.util.math.Box(centro).expand(16), Entity::isAlive).size();
        for (int i = 0; i < qtd && pertoDaBomba < 4 && invasores.size() < limiteInvasores(); i++) {
            BlockPos pos = posicaoPerto(mundo, centro, 3, 7);
            Entity e = Invasor.TIPO.spawn(mundo, pos, SpawnReason.EVENT);
            if (e instanceof MobEntity mob) {
                mob.setCustomName(Text.literal("§4Guarda da Bomba"));
                mob.equipStack(net.minecraft.entity.EquipmentSlot.CHEST,
                        new net.minecraft.item.ItemStack(net.minecraft.item.Items.IRON_CHESTPLATE));
                mob.equipStack(net.minecraft.entity.EquipmentSlot.MAINHAND,
                        new net.minecraft.item.ItemStack(i % 2 == 0 ? net.minecraft.item.Items.IRON_SWORD : net.minecraft.item.Items.BOW));
                if (mob instanceof Invasor inv) {
                    inv.setEquipmentDropChance(net.minecraft.entity.EquipmentSlot.CHEST, 0f);
                    inv.setEquipmentDropChance(net.minecraft.entity.EquipmentSlot.MAINHAND, 0f);
                }
                ServerPlayerEntity maisPerto = (ServerPlayerEntity) mundo.getClosestPlayer(
                        centro.getX(), centro.getY(), centro.getZ(), 48, false);
                if (maisPerto != null) mob.setTarget(maisPerto);
                invasores.add(mob.getUuid());
                pertoDaBomba++;
            }
        }
    }

    static void invadir(ServerWorld mundo, ServerPlayerEntity p) {
        invasores.removeIf(id -> {
            Entity e = mundo.getEntity(id);
            return e == null || !e.isAlive();
        });
        EntityType<?>[] tipos = {Invasor.TIPO};
        for (int i = 0; i < 3 && invasores.size() < limiteInvasores(); i++) {
            EntityType<?> tipo = tipos[mundo.random.nextInt(tipos.length)];
            Entity e = tipo.spawn(mundo, posicaoPerto(mundo, p.getBlockPos(), 12, 24), SpawnReason.EVENT);
            if (e instanceof MobEntity mob) {
                mob.setCustomName(Text.literal("§5Invasor de outro universo"));
                invasores.add(mob.getUuid());
            }
        }
    }

    /** Quando a bomba inimiga explode antes da colisão: só a SUA Terra cai; a deles sobrevive. */
    private static void bombaExplodiuSuaTerra(MinecraftServer server, ServerWorld mundo) {
        avisar(server, "§4§lA BOMBA DELES DETONOU! §cO chão está se partindo...");
        Multiverso.terminou(Multiverso.CAIU);
        if (nucleo != null && mundo.isChunkLoaded(nucleo) && mundo.getBlockState(nucleo).isOf(Blocks.CRYING_OBSIDIAN))
            mundo.setBlockState(nucleo, blocoOriginal != null ? blocoOriginal : Blocks.AIR.getDefaultState());
        nucleo = null;
        bombaTempo = bombaTotal = 0;
        barraBomba.clearPlayers();
        RACHAS.clear();
        quebrando = 1;
    }

    /** 10 s de fendas dramáticas, clarões, ondas de choque e tremores antes da Terra se partir. */
    private static void rachar(ServerWorld mundo, int t) {
        boolean destruir = mundo.getGameRules().getBoolean(IncursaoMod.DESTRUIR);
        for (ServerPlayerEntity p : mundo.getPlayers()) {
            BlockPos c = RACHAS.computeIfAbsent(p.getUuid(), k -> p.getBlockPos());
            if (t % 2 == 0) {
                for (int k = 0; k < 8; k++) {
                    double r = 4 + t / 3.5, a = k * Math.PI / 4 + Math.sin(r * 0.35 + k) * 0.22;
                    int x = c.getX() + (int) (Math.cos(a) * r), z = c.getZ() + (int) (Math.sin(a) * r);
                    if (!mundo.isChunkLoaded(new BlockPos(x, c.getY(), z))) continue;
                    int topo = mundo.getTopY(Heightmap.Type.MOTION_BLOCKING, x, z);
                    for (int lado = 0; destruir && lado <= t / 80; lado++)
                        for (int dy = 1; dy <= 4 + t / 12; dy++) {
                            BlockPos b = new BlockPos(x + lado, topo - dy, z);
                            if (mundo.getBlockState(b).getHardness(mundo, b) >= 0)
                                mundo.setBlockState(b, Blocks.AIR.getDefaultState(), 18);
                        }
                    mundo.spawnParticles(new net.minecraft.particle.BlockStateParticleEffect(
                            net.minecraft.particle.ParticleTypes.BLOCK, Blocks.MAGMA_BLOCK.getDefaultState()),
                            x, topo, z, 10, 0.7, 1.4, 0.7, 0.28);
                    mundo.spawnParticles(net.minecraft.particle.ParticleTypes.LAVA, x, topo - 1, z, 6, 0.5, 0.5, 0.5, 0.15);
                    mundo.spawnParticles(net.minecraft.particle.ParticleTypes.CAMPFIRE_COSY_SMOKE, x, topo + 1, z, 3, 0.4, 0.8, 0.4, 0.04);
                }
            }
            if (t % 12 == 0) {
                // Onda de choque luminosa crescendo no ar
                mundo.spawnParticles(net.minecraft.particle.ParticleTypes.FLASH,
                        p.getX(), p.getY() + 2.0, p.getZ(), 1, 2.0, 1.0, 2.0, 0);
                mundo.spawnParticles(net.minecraft.particle.ParticleTypes.END_ROD,
                        p.getX(), p.getY() + 1.5, p.getZ(), 24, 6.0, 1.2, 6.0, 0.25);
            }
            if (t % 15 == 1) {
                p.playSound(SoundEvents.ENTITY_GENERIC_EXPLODE, SoundCategory.MASTER, 1.8f, 0.45f);
                p.playSound(SoundEvents.ENTITY_LIGHTNING_BOLT_THUNDER, SoundCategory.MASTER, 1.3f, 0.45f);
                p.playSound(SoundEvents.ENTITY_WARDEN_ROAR, SoundCategory.MASTER, 0.9f, 0.55f);
                mundo.spawnParticles(net.minecraft.particle.ParticleTypes.EXPLOSION_EMITTER,
                        p.getX(), p.getY() + 1.5, p.getZ(), 4, 12, 3, 12, 0);
                p.addVelocity((mundo.random.nextFloat() - 0.5) * 0.55, 0.28, (mundo.random.nextFloat() - 0.5) * 0.55);
                p.velocityModified = true;
            }
            if (t == 175) {
                p.addStatusEffect(new net.minecraft.entity.effect.StatusEffectInstance(
                        net.minecraft.entity.effect.StatusEffects.DARKNESS, 40, 0, false, false));
                p.addStatusEffect(new net.minecraft.entity.effect.StatusEffectInstance(
                        net.minecraft.entity.effect.StatusEffects.BLINDNESS, 25, 0, false, false));
            }
        }
    }

    /** A sua Terra acabou; a deles sobrevive e vira a casa de vocês. */
    private static void mudarDeTerra(MinecraftServer server, ServerWorld mundo) {
        encerrar(server, false);
        destruida = true;
        novaTerra = false;
        outraSobrou = true;
        terras = 2;
        destruidas = 0;
        Ruina.nivel(server, 4);
        semTerra(server);
        avisar(server, "§7Sua Terra se foi. Você ficou à deriva no espaço... §eAguarde uma nave de resgate. §8(/incursao parar restaura a sua)");
    }

    static boolean permiteRuina() { return ativa || depois > 0 || outraSobrou; }

    static boolean moraNaOutra() { return outraSobrou; }

    /** Posição da outra Terra no espaço: parada e perto, quando é a única que sobrou. */
    static float progressoOutra() { return outraSobrou ? 1f : progressoAtual(); }

    private static void colidir(MinecraftServer server, ServerWorld mundo) {
        boolean destruir = mundo.getGameRules().getBoolean(IncursaoMod.DESTRUIR);
        avisar(server, "§4§lCOLISÃO!");
        Multiverso.terminou(Multiverso.CAIU);
        avisar(server, "§8§oVocê ouve bilhões de vozes. Depois, nenhuma.");
        for (ServerPlayerEntity p : naSuperficie(server)) {
            ServerWorld onde = p.getServerWorld();
            for (int i = 0; i < 3; i++) {
                BlockPos pos = posicaoPerto(onde, p.getBlockPos(), 8, 32);
                onde.createExplosion(null, pos.getX(), pos.getY(), pos.getZ(), 6f,
                        destruir ? World.ExplosionSourceType.TNT : World.ExplosionSourceType.NONE);
            }
            onde.spawnParticles(net.minecraft.particle.ParticleTypes.EXPLOSION_EMITTER,
                    p.getX(), p.getY() + 1, p.getZ(), 3, 2, 1, 2, 0);
            onde.spawnParticles(net.minecraft.particle.ParticleTypes.LAVA,
                    p.getX(), p.getY() + 2, p.getZ(), 40, 6, 3, 6, 0.2);
            Vec3d centroPlaneta = onde.getRegistryKey() == Missao.OUTRA
                    ? Cosmos.outra(1f).pos() : Cosmos.CASA.pos();
            Viagem.exilarPerto(p, centroPlaneta, "§4§lCOLISÃO!", "§7O planeta se partiu sob os seus pés.");
        }
        Ruina.nivel(server, 4);
        ativa = false;
        destruida = true;
        novaTerra = false;
        if (nucleo != null && mundo.isChunkLoaded(nucleo) && mundo.getBlockState(nucleo).isOf(Blocks.CRYING_OBSIDIAN))
            mundo.setBlockState(nucleo, blocoOriginal != null ? blocoOriginal : Blocks.AIR.getDefaultState());
        barra.clearPlayers();
        barraBomba.clearPlayers();
        bombaTempo = bombaTotal = 0;
        depois = 6000;
        mundo.setWeather(6000, 0, false, false);
        avisar(server, "§7Depois do fim. §8(5 minutos; a Terra só volta com /incursao parar)");
    }

    private static void depoisDoFim(MinecraftServer server, ServerWorld mundo) {
        if (server.getPlayerManager().getPlayerList().isEmpty()) return;
        depois--;
        if (depois == 0) {
            depois = 1;
            encerrar(server);
            Missao.resgatar(server);
            avisar(server, "§fSó o vazio ficou. §7/incursao parar restaura a sua Terra.");
            return;
        }
        if (depois % 10 == 0) {
            for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) {
                PacketByteBuf buf = PacketByteBufs.create();
                buf.writeFloat(p.getWorld().getRegistryKey() == World.OVERWORLD ? 1.2f : -1f);
                ServerPlayNetworking.send(p, IncursaoMod.SYNC, buf);
            }
            for (ServerPlayerEntity p : mundo.getPlayers())
                mundo.spawnParticles(net.minecraft.particle.ParticleTypes.ASH,
                        p.getX(), p.getY() + 3, p.getZ(), 150, 10, 4, 10, 0);
        }
        if (depois % 1000 == 500) {
            String[] cartas = {"Mãe, estou no porão. Volta logo.", "Guardei seu lugar à mesa.",
                    "Se você sobreviveu, regue as plantas.", "Não foi culpa sua.",
                    "Feliz aniversário. Caso eu não esteja.", "A luz acabou. Te amo."};
            for (ServerPlayerEntity p : mundo.getPlayers()) {
                net.minecraft.item.ItemStack carta = new net.minecraft.item.ItemStack(net.minecraft.item.Items.PAPER);
                carta.setCustomName(Text.literal("§7" + cartas[mundo.random.nextInt(cartas.length)]));
                p.giveItemStack(carta);
                p.sendMessage(Text.literal("§8Você encontrou uma carta entre as cinzas."), true);
            }
        }
    }

    public static void encerrar(MinecraftServer server) {
        encerrar(server, true);
    }

    public static void encerrar(MinecraftServer server, boolean limparInvasores) {
        if (!ativa && depois == 0) return;
        depois = 0;
        ativa = false;
        empurrando = false;
        quebrando = 0;
        RACHAS.clear();
        DERIVA.clear();
        NAVES_RESGATE.clear();
        DOBRA_RESGATE.clear();
        PORTAL_RESGATE.clear();
        bombaTempo = bombaTotal = 0;
        barraBomba.clearPlayers();
        ServerWorld mundo = server.getOverworld();
        if (nucleo != null && mundo.isChunkLoaded(nucleo) && mundo.getBlockState(nucleo).isOf(Blocks.CRYING_OBSIDIAN))
            mundo.setBlockState(nucleo, blocoOriginal != null ? blocoOriginal : Blocks.AIR.getDefaultState());
        if (!limparInvasores) Guerra.cancelarAlerta(mundo);
        if (limparInvasores) {
            for (UUID id : invasores) {
                Entity e = mundo.getEntity(id);
                if (e != null) e.discard();
            }
            invasores.clear();
            Guerra.limpar(mundo);
        }
        Missao.encerrar(server);
        Melancolia.encerrar(mundo, limparInvasores);
        Paz.encerrar(mundo);
        Ruina.parar(server);
        mundo.setWeather(6000, 0, false, false);
        sincronizar(server, -1f);
    }

    private static void sincronizar(MinecraftServer server, float progresso) {
        barra.setPercent(Math.min(1f, Math.max(0f, 1f - progresso)));
        int resto = (Math.max(0, total - tempo) + 19) / 20;
        barra.setName(Text.literal(String.format("INCURSÃO (%d Terras) - colisão em %d:%02d", terras() - Integer.bitCount(destruidas), resto / 60, resto % 60)));

        for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) {
            boolean ve = progresso >= 0 && (p.getWorld().getRegistryKey() == World.OVERWORLD
                    || p.getWorld().getRegistryKey() == Missao.OUTRA
                    || p.getWorld().getRegistryKey() == Cosmos.ESPACO);
            if (ve) barra.addPlayer(p); else barra.removePlayer(p);
            PacketByteBuf quantas = PacketByteBufs.create();
            quantas.writeFloat(100 + terras()); // 102 em diante = número de Terras
            ServerPlayNetworking.send(p, IncursaoMod.SYNC, quantas);
            PacketByteBuf mortas = PacketByteBufs.create();
            mortas.writeFloat(200 + destruidas); // 200 em diante = quais já caíram
            ServerPlayNetworking.send(p, IncursaoMod.SYNC, mortas);
            PacketByteBuf buf = PacketByteBufs.create();
            buf.writeFloat(ve ? progresso : -1f);
            ServerPlayNetworking.send(p, IncursaoMod.SYNC, buf);
        }
        if (progresso < 0) barra.clearPlayers();
    }

    static BlockPos posicaoPerto(ServerWorld mundo, BlockPos centro, int min, int max) {
        double angulo = mundo.random.nextDouble() * Math.PI * 2;
        int d = min + mundo.random.nextInt(max - min + 1);
        BlockPos pos = centro.add((int) (Math.cos(angulo) * d), 0, (int) (Math.sin(angulo) * d));
        mundo.getChunk(pos); // garante que a altura seja lida corretamente
        return mundo.getTopPosition(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, pos);
    }

    static void avisar(MinecraftServer server, String texto) {
        server.getPlayerManager().broadcast(Text.literal(texto), false);
    }
}
