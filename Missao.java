package com.exemplo.incursao;

import net.fabricmc.fabric.api.event.player.UseBlockCallback;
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
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.Heightmap;
import net.minecraft.world.World;

import java.util.*;

/** Naves, viagem entre mundos e a sua bomba. */
public final class Missao {
    public static final RegistryKey<World> OUTRA =
            RegistryKey.of(RegistryKeys.WORLD, new Identifier("incursao", "outra_terra"));
    private static BlockPos naveAqui, naveLa, minhaBomba;
    private static boolean aberta, plantada;
    private static int relogio;
    private static final Map<UUID, Integer> viagens = new HashMap<>();
    private static final List<UUID> guardas = new ArrayList<>();
    private static final Map<BlockPos, BlockState> antesAqui = new LinkedHashMap<>(), antesLa = new LinkedHashMap<>();

    private static final ArrayDeque<BlockPos> ruinas = new ArrayDeque<>();

    private static void preparar(ServerWorld la) {
        la.getChunk(naveAqui);
        naveLa = la.getTopPosition(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, naveAqui);
        for (int i = 0; i < 35; i++) cratera(la, naveLa);
        construir(la, naveLa, antesLa);
        prepararRuinas(naveLa);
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
        ruinas.clear();
        List<BlockPos> lista = new ArrayList<>();
        for (int x = -64; x <= 96; x++) for (int z = -96; z <= 96; z++)
            if (x * x + z * z <= 9216 && x * x + z * z > 30) lista.add(centro.add(x, 0, z));
        lista.sort(Comparator.comparingDouble(p -> p.getSquaredDistance(centro)));
        ruinas.addAll(lista);
    }

    private static void arruinar(ServerWorld la) {
        for (int i = 0; i < 350 && !ruinas.isEmpty(); i++) {
            BlockPos topo = la.getTopPosition(Heightmap.Type.MOTION_BLOCKING, ruinas.poll()).down();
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
        naveAqui = null;
        aberta = true;
        plantada = false;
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
                if (aberta && !la && naveAqui == null && world.getRegistryKey() == World.OVERWORLD) {
                    naveAqui = pos.up();
                    construir(p.getServerWorld(), naveAqui, antesAqui);
                    NaveVoadora.garantir(p.getServerWorld(), naveAqui);
                    item.decrement(1);
                } else p.sendMessage(Text.literal("§7A nave só pode ser montada na sua Terra, durante uma incursão, e uma vez."), true);
                return ActionResult.FAIL;
            }
            if (aberta && pos.equals(la ? naveLa : naveAqui)) {
                if (!viagens.containsKey(p.getUuid())) decolar(p, la);
                return ActionResult.SUCCESS;
            }
            if (!bomba) return ActionResult.PASS;
            if (!aberta || !la || plantada) {
                p.sendMessage(Text.literal("§7A bomba só pode ser plantada na outra Terra."), true);
            } else if (pos.getSquaredDistance(naveLa) < 40 * 40) {
                p.sendMessage(Text.literal("§7Muito perto da nave. Afaste-se pelo menos 40 blocos."), true);
            } else if (world.getBlockState(pos.offset(hit.getSide())).isReplaceable()) {
                minhaBomba = pos.offset(hit.getSide());
                world.setBlockState(minhaBomba, Blocks.TNT.getDefaultState());
                item.decrement(1);
                plantada = true;
                Incursao.avisar(p.server, "§a§lBomba plantada! §eVolte para a nave. Eles vão revidar.");
            }
            p.playerScreenHandler.syncState();
            return ActionResult.FAIL;
        });
    }

    static boolean aberta() { return aberta; }

    static BlockPos chegarNaOutra(ServerPlayerEntity p) {
        ServerWorld la = p.server.getWorld(OUTRA);
        if (naveLa == null) preparar(la);
        while (!ruinas.isEmpty()) arruinar(la);
        guardar(la, p);
        p.addCommandTag("incursao_foi_la");
        return naveLa;
    }

    static BlockPos pousoEmCasa(MinecraftServer server) {
        return naveAqui != null ? naveAqui : server.getOverworld().getSpawnPos();
    }

    static void voltouParaCasa(ServerPlayerEntity p) {
        if (p.removeScoreboardTag("incursao_foi_la") && plantada && aberta) Incursao.plantarBomba(p.server, p);
    }

    private static void decolar(ServerPlayerEntity p, boolean voltando) {
        viagens.put(p.getUuid(), 100);
        // a outra Terra é destruída enquanto a nave voa
        if (!voltando && naveLa == null) preparar(p.server.getWorld(OUTRA));
        p.addStatusEffect(new StatusEffectInstance(StatusEffects.RESISTANCE, 160, 4));
        PacketByteBuf buf = PacketByteBufs.create();
        buf.writeFloat(voltando ? 5f : 4f);
        ServerPlayNetworking.send(p, IncursaoMod.SYNC, buf);
    }

    static void tick(MinecraftServer server) {
        ServerWorld aqui = server.getOverworld(), la = server.getWorld(OUTRA);
        if (la == null) return;
        relogio++;
        if (!aberta) { // ninguém fica preso do outro lado (nem após reiniciar o jogo)
            for (ServerPlayerEntity p : List.copyOf(la.getPlayers()))
                if (!p.getCommandTags().contains(Viagem.NA_OUTRA)) voltar(server, p);
            return;
        }
        for (UUID id : List.copyOf(viagens.keySet())) {
            int resto = viagens.get(id) - 1;
            viagens.put(id, resto);
            if (resto > 0) continue;
            viagens.remove(id);
            ServerPlayerEntity p = server.getPlayerManager().getPlayer(id);
            if (p == null || !p.isAlive()) continue;
            if (p.getWorld() == la) {
                voltar(server, p);
                if (naveAqui != null) NaveVoadora.garantir(aqui, naveAqui);
                if (plantada) Incursao.plantarBomba(server, p);
                continue;
            }
            if (naveLa == null) preparar(la);
            while (!ruinas.isEmpty()) arruinar(la); // nada intacto na chegada
            p.teleport(la, naveLa.getX() + 1.5, naveLa.getY(), naveLa.getZ() + 0.5, p.getYaw(), 0);
            NaveVoadora.garantir(la, naveLa);
            guardar(la, p);
        }
        if (relogio % 20 == 0) { // o console volta se for destruído
            if (naveAqui != null && !aqui.getBlockState(naveAqui).isOf(Blocks.LODESTONE))
                aqui.setBlockState(naveAqui, Blocks.LODESTONE.getDefaultState());
            if (naveLa != null && !la.getPlayers().isEmpty() && !la.getBlockState(naveLa).isOf(Blocks.LODESTONE))
                la.setBlockState(naveLa, Blocks.LODESTONE.getDefaultState());
        }
        if (!la.getPlayers().isEmpty()) arruinar(la);
        if (relogio % 5 == 0) for (ServerPlayerEntity p : la.getPlayers()) inferno(la, p);
        if (relogio % 900 == 0) for (ServerPlayerEntity p : la.getPlayers()) guardar(la, p);
    }

    /** Um overworld em ruínas: grama morta, árvores peladas, crateras e fogo. */
    private static void inferno(ServerWorld la, ServerPlayerEntity p) {
        for (int i = 0; i < 300; i++) {
            BlockPos ar = p.getBlockPos().add(la.random.nextBetween(-48, 48), 0, la.random.nextBetween(-48, 48));
            BlockPos chao = la.getTopPosition(Heightmap.Type.MOTION_BLOCKING, ar).down();
            if (chao.getSquaredDistance(naveLa) < 64) continue;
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
            if (c.getSquaredDistance(naveLa) > 200)
                la.createExplosion(null, c.getX(), c.getY(), c.getZ(), 6f, World.ExplosionSourceType.TNT);
        }
    }

    private static void guardar(ServerWorld la, ServerPlayerEntity p) {
        guardas.removeIf(id -> la.getEntity(id) == null);
        for (int i = 0; i < 2 && guardas.size() < 4; i++) {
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
        viagens.clear();
        for (ServerPlayerEntity p : server.getWorld(OUTRA).getPlayers()) p.addCommandTag(Viagem.NA_OUTRA);
    }

    static void resgatar(MinecraftServer server) {
        for (ServerPlayerEntity p : List.copyOf(server.getPlayerManager().getPlayerList()))
            if (p.removeScoreboardTag(Viagem.NA_OUTRA) | p.removeScoreboardTag(Viagem.NO_ESPACO)) voltar(server, p);
    }

    /** Traz todos de volta e fecha a rota entre os mundos. */
    static void fechar(MinecraftServer server) {
        ServerWorld la = server.getWorld(OUTRA);
        aberta = false;
        viagens.clear();
        if (la == null) return;
        for (ServerPlayerEntity p : List.copyOf(la.getPlayers()))
            if (!p.getCommandTags().contains(Viagem.NA_OUTRA)) voltar(server, p);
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
            if (minhaBomba != null) la.setBlockState(minhaBomba, Blocks.AIR.getDefaultState());
            antesLa.forEach(la::setBlockState);
        }
        antesAqui.forEach(server.getOverworld()::setBlockState);
        for (ServerWorld m : new ServerWorld[]{server.getOverworld(), la})
            if (m != null) m.getEntitiesByType(NaveVoadora.TIPO, e -> true).forEach(Entity::discard);
        antesLa.clear();
        antesAqui.clear();
        naveAqui = naveLa = minhaBomba = null;
        plantada = false;
    }

    static void construir(ServerWorld mundo, BlockPos c, Map<BlockPos, BlockState> antes) {
        for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) for (int y = -1; y <= 3; y++) {
            BlockPos pos = c.add(x, y, z);
            boolean canto = Math.abs(x) == 2 && Math.abs(z) == 2;
            BlockState novo = y == -1 ? Blocks.IRON_BLOCK.getDefaultState()
                    : x == 0 && z == 0 && y == 0 ? Blocks.LODESTONE.getDefaultState()
                    : y == 3 ? Blocks.LIGHT_BLUE_STAINED_GLASS.getDefaultState()
                    : canto ? Blocks.SEA_LANTERN.getDefaultState()
                    : Blocks.AIR.getDefaultState();
            antes.put(pos, mundo.getBlockState(pos));
            mundo.setBlockState(pos, novo);
        }
    }
}
