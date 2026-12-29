package com.exemplo.incursao;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.block.Blocks;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtList;
import net.minecraft.nbt.NbtString;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.particle.DustParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.Registries;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.PersistentState;
import net.minecraft.world.World;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Dimensão de Doom (Câmara das Espécies): armazena 1 exemplar de cada mob capturado e cada jogador único. */
public final class DoomArquivo extends PersistentState {
    public static final RegistryKey<World> DOOM =
            RegistryKey.of(RegistryKeys.WORLD, new Identifier("incursao", "doom"));
    public static final Identifier SYNC_ESPECIES = new Identifier("incursao", "doom_especies");
    private static final String STATE_KEY = "incursao_doom_arquivo";
    private static final String TAG_ESPECIME = "doom_especime";
    private static final String TAG_TIPO_PREFIX = "doom_tipo_";
    private static final BlockPos CENTRO = new BlockPos(0, 100, 0);
    private static final DustParticleEffect VERDE_BRILHO =
            new DustParticleEffect(new Vector3f(0.15f, 1f, 0.3f), 1.4f);

    final Set<String> mobs = new LinkedHashSet<>();
    final Map<UUID, String> jogadores = new LinkedHashMap<>();
    boolean camaraConstruida;

    public DoomArquivo() {}

    public static DoomArquivo get(MinecraftServer server) {
        return server.getOverworld().getPersistentStateManager()
                .getOrCreate(DoomArquivo::fromNbt, DoomArquivo::new, STATE_KEY);
    }

    public static DoomArquivo fromNbt(NbtCompound nbt) {
        DoomArquivo a = new DoomArquivo();
        a.camaraConstruida = nbt.getBoolean("camara");
        NbtList lm = nbt.getList("mobs", NbtString.STRING_TYPE);
        for (int i = 0; i < lm.size(); i++) a.mobs.add(lm.getString(i));
        NbtList lj = nbt.getList("jogadores", NbtCompound.COMPOUND_TYPE);
        for (int i = 0; i < lj.size(); i++) {
            NbtCompound c = lj.getCompound(i);
            if (c.containsUuid("uuid")) a.jogadores.put(c.getUuid("uuid"), c.getString("nick"));
        }
        return a;
    }

    @Override
    public NbtCompound writeNbt(NbtCompound nbt) {
        nbt.putBoolean("camara", camaraConstruida);
        NbtList lm = new NbtList();
        for (String s : mobs) lm.add(NbtString.of(s));
        nbt.put("mobs", lm);
        NbtList lj = new NbtList();
        for (Map.Entry<UUID, String> e : jogadores.entrySet()) {
            NbtCompound c = new NbtCompound();
            c.putUuid("uuid", e.getKey());
            c.putString("nick", e.getValue());
            lj.add(c);
        }
        nbt.put("jogadores", lj);
        return nbt;
    }

    static void registrar() {
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) ->
                sincronizar(server, handler.getPlayer()));
        // Sem OP: agachado + botão direito no pilar/espécime dentro da Câmara de Doom remove a espécie!
        net.fabricmc.fabric.api.event.player.UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
            if (world.isClient || world.getRegistryKey() != DOOM || !player.isSneaking()
                    || hand != net.minecraft.util.Hand.MAIN_HAND || !DoomPoderes.equipado(player))
                return net.minecraft.util.ActionResult.PASS;
            MinecraftServer server = player.getServer();
            if (server == null) return net.minecraft.util.ActionResult.PASS;
            DoomArquivo arq = get(server);
            BlockPos clicado = hit.getBlockPos();
            List<String> listaMobs = new ArrayList<>(arq.mobs);
            for (int i = 0; i < listaMobs.size(); i++) {
                if (slotPos(i).getSquaredDistance(clicado) <= 6.25) {
                    String id = listaMobs.get(i);
                    remover(server, id);
                    player.sendMessage(Text.literal("§aEspécie removida: §f" + id), true);
                    return net.minecraft.util.ActionResult.SUCCESS;
                }
            }
            int offset = listaMobs.size();
            List<String> listaNicks = new ArrayList<>(arq.jogadores.values());
            for (int j = 0; j < listaNicks.size(); j++) {
                if (slotPos(offset + j).getSquaredDistance(clicado) <= 6.25) {
                    String nick = listaNicks.get(j);
                    remover(server, nick);
                    player.sendMessage(Text.literal("§aEspécie removida: §f" + nick), true);
                    return net.minecraft.util.ActionResult.SUCCESS;
                }
            }
            return net.minecraft.util.ActionResult.PASS;
        });
        net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback.EVENT.register((dispatcher, registry, env) ->
                dispatcher.register(net.minecraft.server.command.CommandManager.literal("doom")
                        .requires(s -> s.hasPermissionLevel(2))
                        .then(net.minecraft.server.command.CommandManager.literal("limpar").executes(c -> {
                            limpar(c.getSource().getServer());
                            c.getSource().sendFeedback(() -> Text.literal("§aCâmara de Doom limpa."), true);
                            return 1;
                        }))
                        .then(net.minecraft.server.command.CommandManager.literal("remover")
                                .then(net.minecraft.server.command.CommandManager.argument("alvo",
                                        com.mojang.brigadier.arguments.StringArgumentType.greedyString())
                                        .executes(c -> {
                                            String alvo = com.mojang.brigadier.arguments.StringArgumentType.getString(c, "alvo");
                                            boolean ok = remover(c.getSource().getServer(), alvo);
                                            c.getSource().sendFeedback(() -> Text.literal(ok
                                                    ? "§aEspécie removida da Câmara de Doom: §f" + alvo
                                                    : "§cEspécie não encontrada: §f" + alvo), false);
                                            return ok ? 1 : 0;
                                        })))));
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            ServerWorld w = server.getWorld(DOOM);
            if (w == null || w.getPlayers().isEmpty()) return;
            int ticks = server.getTicks();
            DoomArquivo arq = get(server);
            if (!arq.camaraConstruida) {
                construirCamara(w);
                arq.camaraConstruida = true;
                arq.markDirty();
            }
            if (ticks % 40 == 0) {
                atualizarCamara(w, arq);
                for (ServerPlayerEntity p : w.getPlayers()) sincronizar(server, p);
            }
            // Partículas verdes subindo dentro de cada pilar ocupado + aura do altar central
            if (ticks % 6 == 0) {
                int total = arq.mobs.size() + arq.jogadores.size();
                for (int i = 0; i < total; i++) {
                    BlockPos pos = slotPos(i);
                    double ang = (ticks * 0.15 + i * 1.1);
                    w.spawnParticles(VERDE_BRILHO,
                            pos.getX() + 0.5 + Math.cos(ang) * 0.85,
                            pos.getY() + 0.3 + (ticks % 30) * 0.11,
                            pos.getZ() + 0.5 + Math.sin(ang) * 0.85,
                            1, 0.05, 0.05, 0.05, 0.01);
                }
                for (int k = 0; k < 4; k++) {
                    double a = ticks * 0.05 + k * Math.PI / 2;
                    w.spawnParticles(ParticleTypes.END_ROD,
                            0.5 + Math.cos(a) * 3.5, 102.0 + Math.sin(ticks * 0.08 + k) * 0.8,
                            0.5 + Math.sin(a) * 3.5, 1, 0, 0, 0, 0.01);
                }
            }
        });
    }

    /** Retorna true se for uma espécie nova registrada (para mobs, 2 porcos continuam sendo 1). */
    public static boolean registrarMob(MinecraftServer server, EntityType<?> tipo) {
        DoomArquivo arq = get(server);
        String id = Registries.ENTITY_TYPE.getId(tipo).toString();
        boolean novo = arq.mobs.add(id);
        arq.markDirty();
        ServerWorld w = server.getWorld(DOOM);
        if (w != null && arq.camaraConstruida) atualizarCamara(w, arq);
        return novo;
    }

    /** Cada jogador real é tratado como uma espécie única (nick + skin). */
    public static boolean registrarJogador(MinecraftServer server, ServerPlayerEntity alvo) {
        DoomArquivo arq = get(server);
        String nick = alvo.getGameProfile().getName();
        String antigo = arq.jogadores.put(alvo.getUuid(), nick);
        arq.markDirty();
        ServerWorld w = server.getWorld(DOOM);
        if (w != null && arq.camaraConstruida) atualizarCamara(w, arq);
        for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) sincronizar(server, p);
        return antigo == null;
    }

    public static void teleportarParaDoom(ServerPlayerEntity p) {
        MinecraftServer server = p.getServer();
        if (server == null) return;
        ServerWorld w = server.getWorld(DOOM);
        if (w == null) return;
        DoomArquivo arq = get(server);
        w.getChunk(0, 0);
        if (!arq.camaraConstruida) {
            construirCamara(w);
            arq.camaraConstruida = true;
            arq.markDirty();
        }
        atualizarCamara(w, arq);
        p.stopRiding();
        p.teleport(w, 0.5, 102.0, 5.5, 180f, -5f);
        sincronizar(server, p);
    }

    /** Posição de cada pilar de contenção na Câmara de Doom (dois níveis em arco). */
    public static BlockPos slotPos(int index) {
        if (index < 12) {
            // Anel inferior de 12 pilares ao redor da câmara
            double ang = Math.PI + (index * Math.PI * 2.0 / 12.0);
            int x = (int) Math.round(Math.cos(ang) * 13.0);
            int z = (int) Math.round(Math.sin(ang) * 13.0);
            return new BlockPos(x, 101, z);
        }
        // Galerias superiores flutuantes (16 pilares por andar)
        int rel = index - 12;
        int andar = rel / 16;
        int posNoAndar = rel % 16;
        double ang = Math.PI + (posNoAndar * Math.PI * 2.0 / 16.0) + (andar % 2) * (Math.PI / 16.0);
        double raio = 18.0;
        int x = (int) Math.round(Math.cos(ang) * raio);
        int z = (int) Math.round(Math.sin(ang) * raio);
        return new BlockPos(x, 106 + andar * 6, z);
    }

    public static void sincronizar(MinecraftServer server, ServerPlayerEntity destino) {
        DoomArquivo arq = get(server);
        PacketByteBuf buf = PacketByteBufs.create();
        int baseIndex = arq.mobs.size();
        buf.writeInt(arq.jogadores.size());
        int i = 0;
        for (Map.Entry<UUID, String> e : arq.jogadores.entrySet()) {
            BlockPos pos = slotPos(baseIndex + i);
            buf.writeUuid(e.getKey());
            buf.writeString(e.getValue());
            buf.writeBlockPos(pos);
            i++;
        }
        buf.writeInt(baseIndex);
        for (int m = 0; m < baseIndex; m++) buf.writeBlockPos(slotPos(m));
        ServerPlayNetworking.send(destino, SYNC_ESPECIES, buf);
    }

    public static boolean remover(MinecraftServer server, String alvo) {
        DoomArquivo arq = get(server);
        boolean mudou = arq.mobs.remove(alvo);
        if (!mudou) {
            mudou = arq.jogadores.entrySet().removeIf(e -> e.getValue().equalsIgnoreCase(alvo)
                    || e.getKey().toString().equalsIgnoreCase(alvo));
        }
        if (!mudou) return false;
        arq.markDirty();
        ServerWorld w = server.getWorld(DOOM);
        if (w != null) {
            String tag = TAG_TIPO_PREFIX + alvo;
            for (Entity e : new ArrayList<>(w.getEntitiesByClass(Entity.class, new Box(-32, 95, -32, 32, 130, 32),
                    en -> en.getCommandTags().contains(tag)))) e.discard();
            atualizarCamara(w, arq);
        }
        for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) sincronizar(server, p);
        return true;
    }

    public static void limpar(MinecraftServer server) {
        DoomArquivo arq = get(server);
        arq.mobs.clear();
        arq.jogadores.clear();
        arq.markDirty();
        ServerWorld w = server.getWorld(DOOM);
        if (w != null) {
            for (Entity e : new ArrayList<>(w.getEntitiesByClass(Entity.class, new Box(-32, 95, -32, 32, 130, 32),
                    en -> en.getCommandTags().contains(TAG_ESPECIME)))) e.discard();
        }
        for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) sincronizar(server, p);
    }

    private static void atualizarCamara(ServerWorld w, DoomArquivo arq) {
        // Garante pilares e mobs únicos (exatamente 1 por espécie capturada)
        List<String> listaMobs = new ArrayList<>(arq.mobs);
        for (int i = 0; i < listaMobs.size(); i++) {
            String tipoId = listaMobs.get(i);
            BlockPos base = slotPos(i);
            construirPilar(w, base);
            String tagTipo = TAG_TIPO_PREFIX + tipoId;
            Box caixa = new Box(base).expand(2.5, 4.0, 2.5);
            List<Entity> existentes = w.getEntitiesByClass(Entity.class, caixa,
                    e -> e.getCommandTags().contains(tagTipo));
            if (existentes.isEmpty()) {
                EntityType<?> tipo = Registries.ENTITY_TYPE.get(new Identifier(tipoId));
                if (tipo != null) {
                    Entity e = tipo.create(w);
                    if (e != null) {
                        double dx = 0.5 - (base.getX() + 0.5);
                        double dz = 0.5 - (base.getZ() + 0.5);
                        float yaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
                        e.refreshPositionAndAngles(base.getX() + 0.5, base.getY() + 0.3, base.getZ() + 0.5, yaw, 0f);
                        e.setInvulnerable(true);
                        e.setSilent(true);
                        e.setNoGravity(true);
                        e.addCommandTag(TAG_ESPECIME);
                        e.addCommandTag(tagTipo);
                        e.setCustomName(Text.literal("§a" + tipo.getName().getString()));
                        e.setCustomNameVisible(true);
                        if (e instanceof MobEntity mob) {
                            mob.setAiDisabled(true);
                            mob.setPersistent();
                        }
                        if (e instanceof LivingEntity liv) liv.setHealth(liv.getMaxHealth());
                        w.spawnEntity(e);
                    }
                }
            }
        }
        // Constrói os pilares dos jogadores capturados (os hologramas são renderizados no cliente com nick + skin)
        int offset = listaMobs.size();
        for (int j = 0; j < arq.jogadores.size(); j++) {
            construirPilar(w, slotPos(offset + j));
        }
    }

    /** Constrói a Câmara Vault de Doom inspirada na arquitetura escura e runas verdes. */
    private static void construirCamara(ServerWorld w) {
        int cy = CENTRO.getY();
        int R = 23;
        int H = 22;

        // Carrega chunks ao redor
        for (int cx = -2; cx <= 2; cx++)
            for (int cz = -2; cz <= 2; cz++)
                w.getChunk(cx, cz);

        for (int x = -R; x <= R; x++) {
            for (int z = -R; z <= R; z++) {
                double d = Math.sqrt(x * x + z * z);
                if (d > R + 0.6) continue;

                // Piso escuro circular
                if (d <= 22.4) {
                    w.setBlockState(new BlockPos(x, cy - 1, z), Blocks.OBSIDIAN.getDefaultState());
                    boolean anelLuz = (d >= 8.2 && d <= 9.0) || (d >= 12.6 && d <= 13.4);
                    if (anelLuz && ((Math.abs(x) + Math.abs(z)) % 2 == 0)) {
                        w.setBlockState(new BlockPos(x, cy - 1, z), Blocks.SEA_LANTERN.getDefaultState());
                        w.setBlockState(new BlockPos(x, cy, z), Blocks.LIME_STAINED_GLASS.getDefaultState());
                    } else if (d <= 4.2) {
                        // Altar central hexagonal/circular elevado
                        w.setBlockState(new BlockPos(x, cy, z),
                                d <= 2.2 ? Blocks.EMERALD_BLOCK.getDefaultState() : Blocks.POLISHED_BLACKSTONE.getDefaultState());
                        if (d <= 1.5) {
                            w.setBlockState(new BlockPos(x, cy, z), Blocks.SEA_LANTERN.getDefaultState());
                            w.setBlockState(new BlockPos(x, cy + 1, z), Blocks.LIME_STAINED_GLASS.getDefaultState());
                        }
                    } else {
                        w.setBlockState(new BlockPos(x, cy, z),
                                ((x + z) & 1) == 0 ? Blocks.DEEPSLATE_TILES.getDefaultState() : Blocks.POLISHED_BLACKSTONE.getDefaultState());
                    }
                }

                // Paredes e abóbada curva
                for (int y = 1; y <= H; y++) {
                    double fracH = (double) y / H;
                    double raioTopo = R * Math.sqrt(Math.max(0.0, 1.0 - fracH * fracH * 0.85));
                    if (d >= raioTopo - 1.1 && d <= raioTopo + 0.9) {
                        double ang = Math.atan2(z, x);
                        boolean costela = Math.abs(Math.sin(ang * 6.0)) < 0.12;
                        w.setBlockState(new BlockPos(x, cy + y, z),
                                costela ? Blocks.OBSIDIAN.getDefaultState()
                                        : (y % 4 == 0 ? Blocks.POLISHED_BLACKSTONE_BRICKS.getDefaultState()
                                        : Blocks.DEEPSLATE_BRICKS.getDefaultState()));
                    } else if (d < raioTopo - 1.1 && y > 0 && d > 4.2) {
                        // Garante interior limpo
                        w.setBlockState(new BlockPos(x, cy + y, z), Blocks.AIR.getDefaultState());
                    }
                }
            }
        }

        // Lustres/runas geométricas verdes no teto (como na referência)
        int[][] runas = {{0, 0}, {8, 8}, {-8, 8}, {8, -8}, {-8, -8}};
        for (int[] rp : runas) {
            int ry = cy + H - 4;
            w.setBlockState(new BlockPos(rp[0], ry + 1, rp[1]), Blocks.CHAIN.getDefaultState());
            w.setBlockState(new BlockPos(rp[0], ry, rp[1]), Blocks.SEA_LANTERN.getDefaultState());
            w.setBlockState(new BlockPos(rp[0], ry - 1, rp[1]), Blocks.EMERALD_BLOCK.getDefaultState());
            w.setBlockState(new BlockPos(rp[0] + 1, ry, rp[1]), Blocks.LIME_STAINED_GLASS.getDefaultState());
            w.setBlockState(new BlockPos(rp[0] - 1, ry, rp[1]), Blocks.LIME_STAINED_GLASS.getDefaultState());
            w.setBlockState(new BlockPos(rp[0], ry, rp[1] + 1), Blocks.LIME_STAINED_GLASS.getDefaultState());
            w.setBlockState(new BlockPos(rp[0], ry, rp[1] - 1), Blocks.LIME_STAINED_GLASS.getDefaultState());
        }
    }

    /** Pilar de contenção verde luminoso (base hexagonal escura + núcleo verde + tubo translúcido). */
    private static void construirPilar(ServerWorld w, BlockPos base) {
        // Base escura e luz verde sob o espécime
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                boolean canto = Math.abs(dx) == 1 && Math.abs(dz) == 1;
                w.setBlockState(base.add(dx, -1, dz),
                        canto ? Blocks.OBSIDIAN.getDefaultState() : Blocks.POLISHED_BLACKSTONE.getDefaultState());
                w.setBlockState(base.add(dx, 4, dz),
                        canto ? Blocks.OBSIDIAN.getDefaultState() : Blocks.POLISHED_BLACKSTONE_SLAB.getDefaultState());
            }
        }
        w.setBlockState(base.down(), Blocks.SEA_LANTERN.getDefaultState());
        w.setBlockState(base.down(2), Blocks.EMERALD_BLOCK.getDefaultState());
        w.setBlockState(base.add(0, 4, 0), Blocks.SEA_LANTERN.getDefaultState());
        w.setBlockState(base.add(0, 5, 0), Blocks.EMERALD_BLOCK.getDefaultState());

        // Coluna translúcida verde nos cantos (deixa ver o mob/jogador nitidamente por dentro!)
        for (int y = 0; y <= 3; y++) {
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (dx == 0 && dz == 0) {
                        w.setBlockState(base.add(dx, y, dz), Blocks.AIR.getDefaultState());
                    } else if (Math.abs(dx) == 1 && Math.abs(dz) == 1) {
                        w.setBlockState(base.add(dx, y, dz), Blocks.LIME_STAINED_GLASS_PANE.getDefaultState());
                    } else {
                        w.setBlockState(base.add(dx, y, dz),
                                y == 0 ? Blocks.GREEN_STAINED_GLASS.getDefaultState() : Blocks.AIR.getDefaultState());
                    }
                }
            }
        }
        // Chão verde translúcido embaixo do espécime
        w.setBlockState(base.add(0, 0, 0), Blocks.AIR.getDefaultState());
        w.setBlockState(base.add(0, -1, 0), Blocks.LIME_STAINED_GLASS.getDefaultState());
    }
}
