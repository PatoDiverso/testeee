package com.exemplo.incursao;

import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.command.argument.EntityArgumentType;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.mob.CaveSpiderEntity;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.entity.mob.SpiderEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemGroups;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtList;
import net.minecraft.nbt.NbtString;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.particle.DustParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.TypedActionResult;
import net.minecraft.world.PersistentState;
import net.minecraft.world.World;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Poderes biológicos do Homem-Aranha (inspirado em FiskHeroes / HeroesExpansion / Palladium):
 * Separados do lançador de teia (tecnologia). Você adquire pela Aranha Radioativa
 * (drop raro de aranhas ou craft) e eles ficam salvos permanentemente no jogador.
 */
public final class AranhaPoderes extends PersistentState {
    public static final Identifier SYNC = new Identifier("incursao", "aranha_sync");
    public static final Identifier DUPLO_PULO = new Identifier("incursao", "aranha_duplo_pulo");
    private static final String STATE_KEY = "incursao_aranha_poderes";
    private static final DustParticleEffect VERDE_RAD = new DustParticleEffect(new Vector3f(0.2f, 1.0f, 0.25f), 1.4f);
    private static final DustParticleEffect VERMELHO = new DustParticleEffect(new Vector3f(1.0f, 0.15f, 0.15f), 1.4f);
    private static final Map<UUID, Integer> SENTIDO_CD = new HashMap<>();

    public static final Item TRAJE_ARANHA = new dev.emi.trinkets.api.TrinketItem(new Item.Settings().maxCount(1));

    /** Remove os poderes biológicos do Homem-Aranha sem precisar de OP. */
    public static final Item LIMPADOR_GENETICO = new Item(new Item.Settings().maxCount(1)) {
        @Override
        public TypedActionResult<ItemStack> use(World world, PlayerEntity user, Hand hand) {
            ItemStack stack = user.getStackInHand(hand);
            if (!world.isClient && user instanceof ServerPlayerEntity sp) {
                if (!temPoder(sp.getServer(), sp.getUuid())) {
                    sp.sendMessage(Text.literal("§7Você não possui poderes do Homem-Aranha para remover."), true);
                    return TypedActionResult.fail(stack);
                }
                remover(sp);
                ServerWorld w = sp.getServerWorld();
                w.spawnParticles(ParticleTypes.END_ROD, sp.getX(), sp.getY() + 1.0, sp.getZ(), 30, 0.45, 0.65, 0.45, 0.08);
                w.spawnParticles(ParticleTypes.CLOUD, sp.getX(), sp.getY() + 1.0, sp.getZ(), 20, 0.4, 0.6, 0.4, 0.05);
                w.playSound(null, sp.getBlockPos(), SoundEvents.BLOCK_BEACON_DEACTIVATE, SoundCategory.PLAYERS, 1.0f, 1.3f);
                if (!sp.isCreative()) stack.decrement(1);
                return TypedActionResult.success(stack);
            }
            return TypedActionResult.success(stack);
        }
    };

    public static boolean trajeEquipado(PlayerEntity p) {
        return dev.emi.trinkets.api.TrinketsApi.getTrinketComponent(p)
                .map(c -> c.isEquipped(TRAJE_ARANHA)).orElse(false);
    }

    public static final Item ARANHA_RADIOATIVA = new Item(new Item.Settings().maxCount(1)) {
        @Override
        public TypedActionResult<ItemStack> use(World world, PlayerEntity user, Hand hand) {
            ItemStack stack = user.getStackInHand(hand);
            if (!world.isClient && user instanceof ServerPlayerEntity sp) {
                if (temPoder(sp.getServer(), sp.getUuid())) {
                    sp.sendMessage(Text.literal("§7Seu DNA já possui os poderes do Homem-Aranha."), true);
                    return TypedActionResult.fail(stack);
                }
                conceder(sp);
                if (!sp.isCreative()) stack.decrement(1);
                return TypedActionResult.success(stack);
            }
            return TypedActionResult.success(stack);
        }
    };

    private final Set<UUID> jogadores = new HashSet<>();

    public AranhaPoderes() {}

    public static AranhaPoderes get(MinecraftServer server) {
        return server.getOverworld().getPersistentStateManager()
                .getOrCreate(AranhaPoderes::fromNbt, AranhaPoderes::new, STATE_KEY);
    }

    public static AranhaPoderes fromNbt(NbtCompound nbt) {
        AranhaPoderes st = new AranhaPoderes();
        NbtList list = nbt.getList("jogadores", NbtString.STRING_TYPE);
        for (int i = 0; i < list.size(); i++) {
            try {
                st.jogadores.add(UUID.fromString(list.getString(i)));
            } catch (IllegalArgumentException ignored) {}
        }
        return st;
    }

    @Override
    public NbtCompound writeNbt(NbtCompound nbt) {
        NbtList list = new NbtList();
        for (UUID id : jogadores) list.add(NbtString.of(id.toString()));
        nbt.put("jogadores", list);
        return nbt;
    }

    public static boolean temPoder(MinecraftServer server, UUID uuid) {
        return server != null && get(server).jogadores.contains(uuid);
    }

    private static void conceder(ServerPlayerEntity sp) {
        MinecraftServer server = sp.getServer();
        if (server == null) return;
        AranhaPoderes st = get(server);
        st.jogadores.add(sp.getUuid());
        st.markDirty();
        sincronizar(sp, true);

        // Sequência dramática da picada / mutação genética
        sp.addStatusEffect(new StatusEffectInstance(StatusEffects.NAUSEA, 120, 0, false, false));
        sp.addStatusEffect(new StatusEffectInstance(StatusEffects.DARKNESS, 40, 0, false, false));
        ServerWorld w = sp.getServerWorld();
        w.spawnParticles(VERDE_RAD, sp.getX(), sp.getY() + 1.0, sp.getZ(), 35, 0.5, 0.7, 0.5, 0.05);
        w.spawnParticles(VERMELHO, sp.getX(), sp.getY() + 1.0, sp.getZ(), 25, 0.4, 0.6, 0.4, 0.05);
        w.playSound(null, sp.getBlockPos(), SoundEvents.ENTITY_SPIDER_HURT, SoundCategory.PLAYERS, 1.0f, 0.6f);
        w.playSound(null, sp.getBlockPos(), SoundEvents.ENTITY_WARDEN_HEARTBEAT, SoundCategory.PLAYERS, 1.0f, 1.2f);
        sp.sendMessage(Text.literal("§c§lPICADA RADIOATIVA! §fSeu DNA mudou: você agora é o §c§lHomem-Aranha§f!"), false);
        sp.sendMessage(Text.literal("§7Habilidades: escalar paredes (W/Espaço ou Shift para grudar), sem dano de queda, Força II, Velocidade II, Pulo III e Sentido-Aranha."), false);
    }

    private static void remover(ServerPlayerEntity sp) {
        MinecraftServer server = sp.getServer();
        if (server == null) return;
        AranhaPoderes st = get(server);
        st.jogadores.remove(sp.getUuid());
        st.markDirty();
        sincronizar(sp, false);
        sp.sendMessage(Text.literal("§7Seus poderes do Homem-Aranha foram removidos."), false);
    }

    private static void sincronizar(ServerPlayerEntity sp, boolean tem) {
        PacketByteBuf buf = PacketByteBufs.create();
        buf.writeBoolean(tem);
        ServerPlayNetworking.send(sp, SYNC, buf);
    }

    static void registrar() {
        Registry.register(Registries.ITEM, new Identifier("incursao", "aranha_radioativa"), ARANHA_RADIOATIVA);
        Registry.register(Registries.ITEM, new Identifier("incursao", "traje_aranha"), TRAJE_ARANHA);
        Registry.register(Registries.ITEM, new Identifier("incursao", "limpador_genetico"), LIMPADOR_GENETICO);
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.TOOLS).register(g -> {
            g.add(ARANHA_RADIOATIVA);
            g.add(TRAJE_ARANHA);
            g.add(LIMPADOR_GENETICO);
        });

        // Duplo pulo acrobático com cambalhota: sincroniza VFX e som para os outros jogadores!
        ServerPlayNetworking.registerGlobalReceiver(DUPLO_PULO, (server, p, handler, buf, sender) -> server.execute(() -> {
            if (!p.isAlive() || p.isSpectator() || !temPoder(server, p.getUuid())) return;
            p.fallDistance = 0f;
            ServerWorld w = p.getServerWorld();
            w.spawnParticles(ParticleTypes.CLOUD, p.getX(), p.getY() + 0.2, p.getZ(), 12, 0.35, 0.08, 0.35, 0.05);
            w.spawnParticles(ParticleTypes.END_ROD, p.getX(), p.getY() + 0.3, p.getZ(), 6, 0.25, 0.1, 0.25, 0.04);
            w.playSound(null, p.getBlockPos(), SoundEvents.ENTITY_ENDER_DRAGON_FLAP, SoundCategory.PLAYERS, 0.45f, 1.45f);
            for (ServerPlayerEntity obs : net.fabricmc.fabric.api.networking.v1.PlayerLookup.world(w)) {
                PacketByteBuf out = PacketByteBufs.create();
                out.writeUuid(p.getUuid());
                ServerPlayNetworking.send(obs, DUPLO_PULO, out);
            }
        }));

        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPED.register(server -> SENTIDO_CD.clear());

        // Sincroniza ao entrar no servidor
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) ->
                sincronizar(handler.getPlayer(), temPoder(server, handler.getPlayer().getUuid())));

        // Drop raro de aranhas (inspirado nos mods de super-heróis!)
        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
            if (entity.getWorld().isClient) return;
            if (!(entity instanceof SpiderEntity)) return;
            float chance = (entity instanceof CaveSpiderEntity) ? 0.12f : 0.05f;
            if (entity.getRandom().nextFloat() < chance) {
                entity.dropItem(ARANHA_RADIOATIVA);
            }
        });

        // Comando admin para dar/remover poderes
        CommandRegistrationCallback.EVENT.register((dispatcher, registry, env) ->
                dispatcher.register(CommandManager.literal("aranha")
                        .requires(s -> s.hasPermissionLevel(2))
                        .then(CommandManager.literal("dar")
                                .then(CommandManager.argument("player", EntityArgumentType.player())
                                        .executes(c -> {
                                            ServerPlayerEntity alvo = EntityArgumentType.getPlayer(c, "player");
                                            conceder(alvo);
                                            return 1;
                                        })))
                        .then(CommandManager.literal("tirar")
                                .then(CommandManager.argument("player", EntityArgumentType.player())
                                        .executes(c -> {
                                            ServerPlayerEntity alvo = EntityArgumentType.getPlayer(c, "player");
                                            remover(alvo);
                                            return 1;
                                        })))));

        // Tick: aplica imunidade a queda, força, velocidade, pulo e Sentido-Aranha
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            int agora = server.getTicks();
            AranhaPoderes st = get(server);
            for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) {
                if (!st.jogadores.contains(p.getUuid())) continue;
                p.fallDistance = 0f;
                if (agora % 20 == 0) {
                    p.addStatusEffect(new StatusEffectInstance(StatusEffects.STRENGTH, 60, 1, true, false, false));
                    p.addStatusEffect(new StatusEffectInstance(StatusEffects.SPEED, 60, 1, true, false, false));
                    p.addStatusEffect(new StatusEffectInstance(StatusEffects.JUMP_BOOST, 60, 2, true, false, false));
                }
                // Sentido-Aranha: avisa quando um inimigo está muito perto mirando em você
                if (agora % 15 == 0 && p.isAlive()) {
                    int ult = SENTIDO_CD.getOrDefault(p.getUuid(), -200);
                    if (agora - ult >= 100) {
                        var ameacas = p.getServerWorld().getEntitiesByClass(HostileEntity.class,
                                p.getBoundingBox().expand(7.5),
                                e -> e.isAlive() && e.getTarget() == p);
                        if (!ameacas.isEmpty()) {
                            SENTIDO_CD.put(p.getUuid(), agora);
                            p.sendMessage(Text.literal("§e⚡ Sentido-Aranha!"), true);
                            p.playSound(SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value(), SoundCategory.PLAYERS, 0.7f, 1.8f);
                            p.getServerWorld().spawnParticles(ParticleTypes.ELECTRIC_SPARK,
                                    p.getX(), p.getEyeY() + 0.45, p.getZ(), 6, 0.25, 0.1, 0.25, 0.02);
                        }
                    }
                }
            }
        });
    }
}
