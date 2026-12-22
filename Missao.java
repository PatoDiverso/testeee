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

    private static void decolar(ServerPlayerEntity p, boolean voltando) {
        viagens.put(p.getUuid(), 100);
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
                if (plantada) Incursao.plantarBomba(server, p);
                continue;
            }
            if (naveLa == null) {
                la.getChunk(naveAqui);
                naveLa = la.getTopPosition(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, naveAqui);
                construir(la, naveLa, antesLa);
            }
            p.teleport(la, naveLa.getX() + 1.5, naveLa.getY(), naveLa.getZ() + 0.5, p.getYaw(), 0);
            guardar(la, p);
        }
        if (relogio % 20 == 0) { // o console volta se for destruído
            if (naveAqui != null && !aqui.getBlockState(naveAqui).isOf(Blocks.LODESTONE))
                aqui.setBlockState(naveAqui, Blocks.LODESTONE.getDefaultState());
            if (naveLa != null && !la.getPlayers().isEmpty() && !la.getBlockState(naveLa).isOf(Blocks.LODESTONE))
                la.setBlockState(naveLa, Blocks.LODESTONE.getDefaultState());
        }
        if (relogio % 5 == 0) for (ServerPlayerEntity p : la.getPlayers()) inferno(la, p);
        if (relogio % 400 == 0) for (ServerPlayerEntity p : la.getPlayers()) guardar(la, p);
    }

    /** O mundo morto: fogo, magma e explosões ao redor de quem chega. */
    private static void inferno(ServerWorld la, ServerPlayerEntity p) {
        for (int i = 0; i < 8; i++) {
            BlockPos ar = Incursao.posicaoPerto(la, p.getBlockPos(), 6, 32);
            BlockState chao = la.getBlockState(ar.down());
            if (ar.getSquaredDistance(naveLa) < 64 || !la.getBlockState(ar).isAir()
                    || !(chao.isOf(Blocks.BASALT) || chao.isOf(Blocks.BLACKSTONE))) continue;
            if (i == 0) la.setBlockState(ar.down(), Blocks.MAGMA_BLOCK.getDefaultState());
            la.setBlockState(ar, Blocks.FIRE.getDefaultState());
        }
        if (relogio % 30 == 0) {
            BlockPos alvo = Incursao.posicaoPerto(la, p.getBlockPos(), 14, 36);
            if (alvo.getSquaredDistance(naveLa) > 100)
                la.createExplosion(null, alvo.getX(), alvo.getY(), alvo.getZ(), 4f, World.ExplosionSourceType.NONE);
        }
        la.spawnParticles(net.minecraft.particle.ParticleTypes.LAVA, p.getX(), p.getY(), p.getZ(), 6, 12, 1, 12, 0);
    }

    private static void guardar(ServerWorld la, ServerPlayerEntity p) {
        guardas.removeIf(id -> la.getEntity(id) == null);
        for (int i = 0; i < 3 && guardas.size() < 9; i++) {
            EntityType<?> tipo = i == 0 ? EntityType.VINDICATOR : EntityType.PILLAGER;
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
