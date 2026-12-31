package com.exemplo.incursao;

import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Identifier;
import net.minecraft.util.TypedActionResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.Heightmap;
import net.minecraft.world.World;

import java.util.*;

/** Naves, viagem entre mundos e a sua bomba. */
public final class Missao {
    public static final RegistryKey<World> OUTRA =
            RegistryKey.of(RegistryKeys.WORLD, new Identifier("incursao", "outra_terra"));
    private static BlockPos naveAqui, origem;
    private static int morada;

    private static BlockPos referencia(MinecraftServer s) {
        if (origem == null) origem = pousoEmCasa(s);
        return origem;
    }

    static void escolherMoradia(MinecraftServer s, int indice) {
        referencia(s);
        morada = indice;
    }

    private static boolean aberta;
    // cada Terra inimiga é uma região da mesma dimensão, a DISTANCIA blocos da anterior
    private static final int DISTANCIA = 20000;
    private static int preparadas; // um bit por região já arruinada
    private static final List<BlockPos> bombas = new ArrayList<>(); // no máximo uma por Terra
    private static int relogio, travaControle;
    private static final List<UUID> guardas = new ArrayList<>();

    private static final ArrayDeque<BlockPos> ruinas = new ArrayDeque<>();

    /** Número da Terra (0 = a principal) onde fica a posição. */
    static int regiao(MinecraftServer server, BlockPos pos) {
        return Math.max(0, Math.round((pos.getX() - referencia(server).getX()) / (float) DISTANCIA));
    }

    /** Ponto de chegada da Terra i. */
    private static BlockPos base(ServerWorld la, int i) {
        BlockPos b = referencia(la.getServer()).add(i * DISTANCIA, 0, 0); // usa o spawn se não houver nave
        la.getChunk(b);
        return la.getTopPosition(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, b);
    }

    private static void preparar(ServerWorld la, int i) {
        if (!la.getGameRules().getBoolean(IncursaoMod.DESTRUIR) || i < 0 || i >= Incursao.terras() - 1 || (preparadas & 1 << i) != 0) return;
        preparadas |= 1 << i;
        BlockPos centro = base(la, i);
        // Reduz crateras síncronas na chegada (de 35 para 10) para evitar congelamento ao viajar entre Terras
        for (int n = 0; n < 10; n++) cratera(la, centro);
        prepararRuinas(centro);
    }

    private static boolean temBomba(MinecraftServer server, int i) {
        ServerWorld la = server.getWorld(OUTRA);
        if (la != null) bombas.removeIf(b -> !la.getBlockState(b).isOf(Blocks.TNT));
        return bombas.stream().anyMatch(b -> regiao(server, b) == i);
    }

    private static void cratera(ServerWorld la, BlockPos centro) {
        BlockPos c = Incursao.posicaoPerto(la, centro, 14, 90).down();
        int r = 3 + la.random.nextInt(5);
        for (BlockPos pos : BlockPos.iterate(c.add(-r, -r, -r), c.add(r, r + 3, r))) {
            double d = Math.sqrt(pos.getSquaredDistance(c));
            if (d <= r) la.setBlockState(pos, Blocks.AIR.getDefaultState(), 18);
            else if (d <= r + 1.5 && pos.getY() < c.getY() && !la.getBlockState(pos).isAir())
                la.setBlockState(pos, la.random.nextInt(5) == 0 ? Blocks.MAGMA_BLOCK.getDefaultState()
                        : Blocks.BLACKSTONE.getDefaultState(), 18);
        }
    }

    /** Fila de colunas a destruir, das mais próximas para as mais distantes. */
    private static void prepararRuinas(BlockPos centro) {
        List<BlockPos> lista = new ArrayList<>();
        for (int x = -64; x <= 96; x++) for (int z = -96; z <= 96; z++)
            if (x * x + z * z <= 9216 && x * x + z * z > 30) lista.add(centro.add(x, 0, z));
        lista.sort(Comparator.comparingDouble(p -> p.getSquaredDistance(centro)));
        ruinas.addAll(lista);
    }

    private static void arruinar(ServerWorld la) {
        for (int i = 0; i < 350 && !ruinas.isEmpty(); i++) {
            BlockPos coluna = ruinas.poll();
            if (!la.isChunkLoaded(coluna) || !Multiverso.longeDaVila(coluna)) continue;
            BlockPos topo = la.getTopPosition(Heightmap.Type.MOTION_BLOCKING, coluna).down();
            while (la.getBlockState(topo).isIn(net.minecraft.registry.tag.BlockTags.LEAVES)
                    || la.getBlockState(topo).isAir() && topo.getY() > 62
                    || la.getBlockState(topo).isIn(net.minecraft.registry.tag.BlockTags.LOGS) && la.random.nextInt(4) != 0) {
                la.setBlockState(topo, Blocks.AIR.getDefaultState(), 18);
                topo = topo.down();
            }
            if (la.getBlockState(topo).isOf(Blocks.GRASS_BLOCK)) {
                la.setBlockState(topo, Blocks.COARSE_DIRT.getDefaultState(), 18);
                la.setBlockState(topo.up(), la.random.nextInt(90) == 0 ? Blocks.FIRE.getDefaultState()
                        : Blocks.AIR.getDefaultState(), 18);
            }
        }
    }

    static void iniciar(MinecraftServer server, ServerPlayerEntity alvo) {
        ServerWorld aqui = server.getOverworld();
        origem = null;
        morada = 0;
        aberta = true;
        bombas.clear();
        Incursao.avisar(server, "§eCrie a bomba e o kit da nave. Use o kit no chão para construí-la.");
    }

    static void registrar() {
        UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
            if (world.isClient || !(player instanceof ServerPlayerEntity p)) return ActionResult.PASS;
            ItemStack item = p.getStackInHand(hand);
            boolean bomba = item.isOf(IncursaoMod.BOMBA);
            BlockPos pos = hit.getBlockPos();
            boolean la = world.getRegistryKey() == OUTRA;

            if (item.isOf(IncursaoMod.NAVE)) {
                if (world.getRegistryKey() == World.OVERWORLD) {
                    naveAqui = pos.up();
                    NaveVoadora.criar(p.getServerWorld(), naveAqui);
                    item.decrement(1);
                } else p.sendMessage(Text.literal("§7A nave só pode ser montada na sua Terra."), true);
                return ActionResult.FAIL;
            }
            if (!bomba) return ActionResult.PASS;
            int terra = la ? regiao(p.server, pos) : 0;
            if (!Incursao.aceitaBomba() || !aberta || !la || terra >= Incursao.terras() - 1 || Incursao.destruida(terra)) {
                p.sendMessage(Text.literal("§7A bomba só pode ser plantada em outra Terra."), true);
            } else if (temBomba(p.server, terra)) {
                p.sendMessage(Text.literal("§7Esta Terra já tem uma bomba."), true);
            } else {
                preparar(p.getServerWorld(), terra);
                if (pos.getSquaredDistance(base(p.getServerWorld(), terra)) < 40 * 40) {
                    p.sendMessage(Text.literal("§7Muito perto da chegada. Afaste-se pelo menos 40 blocos."), true);
                } else if (world.getBlockState(pos.offset(hit.getSide())).isReplaceable()) {
                    BlockPos onde = pos.offset(hit.getSide());
                    world.setBlockState(onde, Blocks.TNT.getDefaultState());
                    bombas.add(onde);
                    item.decrement(1);
                    travaControle = p.server.getTicks() + 40; // 2 s para armar: impede detonar no mesmo clique
                    p.getItemCooldownManager().set(IncursaoMod.CONTROLE_BOMBA, 40);
                    if (!p.getInventory().contains(new ItemStack(IncursaoMod.CONTROLE_BOMBA)))
                        p.giveItemStack(new ItemStack(IncursaoMod.CONTROLE_BOMBA));
                    Paz.quebrarTregua();
                    Incursao.avisar(p.server, "§a§lBomba plantada! §eO §bControle Remoto §edestrói as Terras com bomba.");
                }
            }
            p.playerScreenHandler.syncState();
            return ActionResult.CONSUME;
        });

        // Controle Remoto da Bomba: pode ser acionado na Outra Terra, no Espaço ou na Sua Terra!
        UseItemCallback.EVENT.register((player, world, hand) -> {
            ItemStack item = player.getStackInHand(hand);
            if (!item.isOf(IncursaoMod.CONTROLE_BOMBA)) return TypedActionResult.pass(item);
            if (world.isClient || !(player instanceof ServerPlayerEntity p)) return TypedActionResult.success(item);
            var dim = world.getRegistryKey();
            if (dim != World.OVERWORLD && dim != Cosmos.ESPACO && dim != OUTRA) {
                p.sendMessage(Text.literal("§7Sem sinal daqui. Use na sua Terra, no Espaço ou na outra Terra."), true);
                return TypedActionResult.fail(item);
            }
            if (!aberta || Incursao.progressoAtual() < 0) {
                p.sendMessage(Text.literal("§7Não há incursão ativa para detonar."), true);
                return TypedActionResult.fail(item);
            }
            if (bombas.isEmpty()) {
                p.sendMessage(Text.literal("§7Plante a bomba em outra Terra primeiro."), true);
                return TypedActionResult.fail(item);
            }
            if (p.server.getTicks() < travaControle) {
                return TypedActionResult.pass(item);
            }
            ServerWorld la = p.server.getWorld(OUTRA);
            if (la == null || !Incursao.aceitaBomba()) return TypedActionResult.fail(item);
            Set<Integer> alvos = new HashSet<>();
            var cargas = new java.util.ArrayList<BlockPos>();
            for (BlockPos b : bombas) {
                int i = regiao(p.server, b);
                if (Incursao.destruida(i) || !la.getBlockState(b).isOf(Blocks.TNT)) continue;
                alvos.add(i);
                cargas.add(b);
            }
            if (cargas.isEmpty()) return TypedActionResult.fail(item);
            // Retirar todas as cargas antes de qualquer explosão em cadeia.
            for (BlockPos b : cargas) la.setBlockState(b, Blocks.AIR.getDefaultState());
            bombas.clear();
            item.decrement(1);
            Incursao.avisar(p.server, "§a§lDETONAÇÃO REMOTA!");
            Incursao.destruirTerras(p.server, alvos);
            // Só aplicar dano depois que os ocupantes já foram evacuados.
            for (BlockPos b : cargas)
                la.createExplosion(null, b.getX()+0.5, b.getY()+0.5, b.getZ()+0.5, 8f,
                    la.getGameRules().getBoolean(IncursaoMod.DESTRUIR) ? World.ExplosionSourceType.TNT : World.ExplosionSourceType.NONE);
            return TypedActionResult.success(item);
        });
    }

    static boolean aberta() { return aberta; }

    static BlockPos moradia(MinecraftServer server) { return base(server.getWorld(OUTRA), morada); }

    static BlockPos chegarNaOutra(ServerPlayerEntity p, int terra) {
        ServerWorld la = p.server.getWorld(OUTRA);
        preparar(la, terra);
        // O tick avança a fila gradualmente. Não processe 27 mil colunas durante o teleporte.
        BlockPos chegada = base(la, terra);
        if (terra == 0) Multiverso.montarVila(la, chegada);
        guardar(la, p);
        p.addCommandTag("incursao_foi_la");
        return chegada;
    }

    static BlockPos pousoEmCasa(MinecraftServer server) {
        return naveAqui != null ? naveAqui : server.getOverworld().getSpawnPos();
    }

    static void voltouParaCasa(ServerPlayerEntity p) {
        if (p.removeScoreboardTag("incursao_foi_la") && !bombas.isEmpty() && aberta) Incursao.plantarBomba(p.server, p);
    }

    static void tick(MinecraftServer server) {
        ServerWorld aqui = server.getOverworld(), la = server.getWorld(OUTRA);
        if (la == null) return;
        relogio++;
        if (Incursao.moraNaOutra()) { // moram aqui, junto com os inimigos
            for (ServerPlayerEntity p : List.copyOf(la.getPlayers())) {
                if (!p.isAlive() || p.isSpectator() || regiao(server,p.getBlockPos()) == morada) continue;
                BlockPos b = moradia(server);
                NaveVoadora.transferir(p,la,new net.minecraft.util.math.Vec3d(b.getX()+4.5,180,b.getZ()+0.5));
            }
            if (relogio % 600 == 0) for (ServerPlayerEntity p : la.getPlayers()) guardar(la, p);
            return;
        }
        if (!aberta) { // ninguém fica preso do outro lado (nem após reiniciar o jogo)
            if (Incursao.fase == Fase.IMPACTO) return;
            for (ServerPlayerEntity p : List.copyOf(la.getPlayers())) {
                if (!p.isAlive()) continue;
                p.removeScoreboardTag(Viagem.NA_OUTRA);
                if (Incursao.semCasa()) Viagem.exilarNoEspaco(p);
                else voltar(server,p);
            }
            return;
        }
        for (ServerPlayerEntity p : List.copyOf(la.getPlayers())) {
            int i = regiao(server,p.getBlockPos());
            if (p.isAlive() && i < Incursao.terras()-1 && Incursao.destruida(i))
                Viagem.exilarPerto(p,Cosmos.outra(Incursao.progressoAtual(),i,Incursao.terras()).pos(),
                    "§cTerra destruída", "§bAguarde o resgate");
        }
        if (!la.getPlayers().isEmpty() && la.getGameRules().getBoolean(IncursaoMod.DESTRUIR)) arruinar(la);
        if (relogio % 5 == 0) for (ServerPlayerEntity p : la.getPlayers()) inferno(la, p);
        if (relogio % 900 == 0) for (ServerPlayerEntity p : la.getPlayers()) guardar(la, p);
    }

    /** Um overworld em ruínas: grama morta, árvores peladas, crateras e fogo. */
    private static void inferno(ServerWorld la, ServerPlayerEntity p) {
        int terra = regiao(la.getServer(), p.getBlockPos());
        preparar(la, terra);
        BlockPos chegada = base(la, terra);
        boolean destruir = la.getGameRules().getBoolean(IncursaoMod.DESTRUIR);
        for (int i = 0; destruir && i < 300; i++) {
            BlockPos ar = p.getBlockPos().add(la.random.nextBetween(-48, 48), 0, la.random.nextBetween(-48, 48));
            if (!la.isChunkLoaded(ar)) continue;
            BlockPos chao = la.getTopPosition(Heightmap.Type.MOTION_BLOCKING, ar).down();
            if (chao.getSquaredDistance(chegada) < 64 || !Multiverso.longeDaVila(chao)) continue;
            BlockState s = la.getBlockState(chao);
            if (s.isIn(net.minecraft.registry.tag.BlockTags.LEAVES))
                la.setBlockState(chao, Blocks.AIR.getDefaultState(), 18);
            else if (s.isOf(Blocks.GRASS_BLOCK)) {
                la.setBlockState(chao, Blocks.COARSE_DIRT.getDefaultState(), 18);
                if (la.random.nextInt(200) == 0) la.setBlockState(chao.up(), Blocks.FIRE.getDefaultState());
                else la.setBlockState(chao.up(), Blocks.AIR.getDefaultState(), 18);
            }
        }
        // fumaça e brasas: parecem um incêndio, sem custar blocos
        la.spawnParticles(net.minecraft.particle.ParticleTypes.LARGE_SMOKE, p.getX(), p.getY() + 6, p.getZ(), 12, 24, 6, 24, 0.02);
        la.spawnParticles(net.minecraft.particle.ParticleTypes.LAVA, p.getX(), p.getY(), p.getZ(), 6, 20, 1, 20, 0);
        if (relogio % 40 == 0) // trovões ao longe
            p.playSound(net.minecraft.sound.SoundEvents.ENTITY_LIGHTNING_BOLT_THUNDER, net.minecraft.sound.SoundCategory.WEATHER, 0.7f, 0.5f);
        if (relogio % 80 == 0) {
            BlockPos c = Incursao.posicaoPerto(la, p.getBlockPos(), 16, 64);
            if (c.getSquaredDistance(chegada) > 200 && Multiverso.longeDaVila(c))
                la.createExplosion(null, c.getX(), c.getY(), c.getZ(), 6f, destruir ? World.ExplosionSourceType.TNT : World.ExplosionSourceType.NONE);
        }
    }

    private static void guardar(ServerWorld la, ServerPlayerEntity p) {
        if (!Paz.hostis() && !Incursao.moraNaOutra()) return;
        guardas.removeIf(id -> la.getEntity(id) == null);
        for (int i = 0; i < 3 && guardas.size() < 7; i++) {
            EntityType<?> tipo = Invasor.TIPO;
            Entity e = tipo.spawn(la, Incursao.posicaoPerto(la, p.getBlockPos(), 16, 28), SpawnReason.EVENT);
            if (e instanceof MobEntity mob) {
                mob.setCustomName(Text.literal("§cDefensor do outro mundo"));
                mob.setTarget(p);
                guardas.add(mob.getUuid());
            }
        }
    }

    private static void voltar(MinecraftServer server, ServerPlayerEntity p) {
        ServerWorld aqui = server.getOverworld();
        BlockPos destino = naveAqui != null ? naveAqui : aqui.getSpawnPos();
        aqui.getChunk(destino);
        p.teleport(aqui, destino.getX() + 1.5, destino.getY(), destino.getZ() + 0.5, p.getYaw(), 0);
    }

    /** Sua Terra vai cair: quem está do outro lado fica lá. */
    static void prender(MinecraftServer server) {
        aberta = false;
        if (server.getWorld(OUTRA) == null) return;
        for (ServerPlayerEntity p : server.getWorld(OUTRA).getPlayers()) p.addCommandTag(Viagem.NA_OUTRA);
    }

    static void resgatar(MinecraftServer server) {
        for (ServerPlayerEntity p : List.copyOf(server.getPlayerManager().getPlayerList()))
            // quem está no espaço só fica livre e continua lá
            if ((p.removeScoreboardTag(Viagem.NA_OUTRA) | p.removeScoreboardTag(Viagem.NO_ESPACO))
                    && p.getWorld().getRegistryKey() != Cosmos.ESPACO) voltar(server, p);
    }

    /** Traz todos de volta e fecha a rota entre os mundos. */
    static void fechar(MinecraftServer server) {
        ServerWorld la = server.getWorld(OUTRA);
        aberta = false;
        if (la == null) return;
        for (ServerPlayerEntity p : List.copyOf(la.getPlayers()))
            if (!Incursao.moraNaOutra() && !p.getCommandTags().contains(Viagem.NA_OUTRA)) voltar(server, p);
        for (UUID id : guardas) {
            Entity e = la.getEntity(id);
            if (e != null) e.discard();
        }
        guardas.clear();
    }

    static void encerrar(MinecraftServer server) {
        fechar(server);
        ServerWorld la = server.getWorld(OUTRA);
        if (la != null) {
            Multiverso.desmontarVila(la);
            for (BlockPos b : bombas) if (la.getBlockState(b).isOf(Blocks.TNT)) la.setBlockState(b, Blocks.AIR.getDefaultState());
        }
        naveAqui = null;
        bombas.clear();
        preparadas = 0;
        limparSessao();
    }

    static void limparSessao() {
        relogio = travaControle = 0;
        ruinas.clear();
    }
}
