package com.exemplo.incursao;

import dev.emi.trinkets.api.TrinketItem;
import dev.emi.trinkets.api.TrinketsApi;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.mob.Monster;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemGroups;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.particle.DustParticleEffect;
import net.minecraft.particle.ParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Arm;
import net.minecraft.util.Identifier;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import org.joml.Vector3f;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Manopla do Doom (Trinkets): 8 poderes reformulados com VFX místico verde, captura de espécies e Dimensão de Doom. */
public final class DoomPoderes {
    public static final String[] NOMES = {
            "Rajada Mística",
            "Campo de Força",
            "Tempestade",
            "Ascensão",
            "Fenda Arcana",
            "Colheita de Espécie",
            "Portal de Doom",
            "Punho de Latveria"
    };
    private static final int[] RECARGA = {25, 240, 180, 140, 320, 100, 80, 60}; // ticks
    private static final Map<UUID, int[]> LIVRE = new HashMap<>();
    private static final Map<UUID, Integer> CAMPOS_ATIVOS = new HashMap<>(); // player -> ticks restantes do escudo 3D
    private static final class Fenda {
        final ServerWorld world;
        final Vec3d pos;
        final UUID dono;
        int resta;
        Fenda(ServerWorld world, Vec3d pos, UUID dono, int resta) {
            this.world = world; this.pos = pos; this.dono = dono; this.resta = resta;
        }
    }
    private static final List<Fenda> FENDAS = new java.util.ArrayList<>();
    private static final DustParticleEffect VERDE = new DustParticleEffect(new Vector3f(0.1f, 1f, 0.28f), 1.9f);
    private static final DustParticleEffect ESMERALDA = new DustParticleEffect(new Vector3f(0.35f, 1f, 0.65f), 1.3f);
    private static final DustParticleEffect PRETO = new DustParticleEffect(new Vector3f(0.02f, 0.06f, 0.02f), 2.4f);
    private static final RegistryKey<World> ARQUIVO_YGG =
            RegistryKey.of(RegistryKeys.WORLD, new Identifier("incursao", "arquivo"));

    public static final Item MANOPLA = new TrinketItem(new Item.Settings().maxCount(1));
    private static final Map<UUID, Integer> PODER = new HashMap<>();

    public static boolean equipado(PlayerEntity p) {
        return TrinketsApi.getTrinketComponent(p).map(c -> c.isEquipped(MANOPLA)).orElse(false);
    }

    public static final Identifier ESTADO = new Identifier("incursao", "doom_estado");
    public static final Identifier TROCAR = new Identifier("incursao", "doom_trocar");
    public static final Identifier DEFINIR = new Identifier("incursao", "doom_definir");
    public static final Identifier USAR = new Identifier("incursao", "doom_usar");
    public static final Identifier ABRIR_MENU = new Identifier("incursao", "doom_menu");
    public static final Identifier TELEPORTAR = new Identifier("incursao", "doom_tp");
    public static final Identifier ARCO = new Identifier("incursao", "doom_arco");
    public static final Identifier CAMPO_SYNC = new Identifier("incursao", "doom_campo");
    public static final Identifier FENDA_SYNC = new Identifier("incursao", "doom_fenda");

    static void registrar() {
        DoomArquivo.registrar();
        ServerPlayNetworking.registerGlobalReceiver(TROCAR, (server, player, handler, buf, sender) -> server.execute(() -> {
            if (equipado(player)) trocar(player);
        }));
        ServerPlayNetworking.registerGlobalReceiver(DEFINIR, (server, player, handler, buf, sender) -> {
            int id = buf.readInt();
            server.execute(() -> {
                if (equipado(player) && id >= 0 && id < NOMES.length) PODER.put(player.getUuid(), id);
            });
        });
        ServerPlayNetworking.registerGlobalReceiver(USAR, (server, player, handler, buf, sender) -> server.execute(() -> {
            if (player.isAlive() && !player.isSpectator() && player.getMainHandStack().isEmpty() && equipado(player))
                acionar(player.getServerWorld(), player);
        }));
        ServerPlayNetworking.registerGlobalReceiver(TELEPORTAR, (server, player, handler, buf, sender) -> {
            int destino = buf.readInt(); // 0 = Árvore da Vida, 1 = Dimensão de Doom, 2 = Mundo Normal
            server.execute(() -> {
                if (!player.isAlive() || player.isSpectator() || !equipado(player)) return;
                teleportarMenu(server, player, destino);
            });
        });
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            int agora = server.getTicks();
            tickCampos(server, agora);
            tickFendas(server, agora);
            for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) {
                if (agora % 3 != 0 || !equipado(p)) continue;
                double a = Math.toRadians(p.bodyYaw), lado = p.getMainArm() == Arm.RIGHT ? -0.45 : 0.45;
                Vec3d mao = p.getPos().add(Math.cos(a) * lado, 0.85, Math.sin(a) * lado);
                nuvem(p.getServerWorld(), VERDE, mao, 2, 0.10);
                nuvem(p.getServerWorld(), PRETO, mao, 1, 0.08);
                int[] livre = LIVRE.get(p.getUuid());
                PacketByteBuf buf = PacketByteBufs.create();
                buf.writeInt(PODER.getOrDefault(p.getUuid(), 0));
                buf.writeInt(NOMES.length);
                for (int i = 0; i < NOMES.length; i++)
                    buf.writeInt(livre == null ? 0 : (Math.max(0, livre[i] - agora) + 19) / 20);
                ServerPlayNetworking.send(p, ESTADO, buf);
            }
        });
        Registry.register(Registries.ITEM, new Identifier("incursao", "manopla_doom"), MANOPLA);
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.TOOLS).register(g -> g.add(MANOPLA));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            LIVRE.clear();
            PODER.clear();
            CAMPOS_ATIVOS.clear();
            FENDAS.clear();
        });
    }

    private static void acionar(ServerWorld w, ServerPlayerEntity p) {
        int id = PODER.getOrDefault(p.getUuid(), 0);
        // No Portal de Doom, segurar Shift abre o menu de dimensões (igual à Bifrost do machado!)
        if (id == 6 && p.isSneaking()) {
            ServerPlayNetworking.send(p, ABRIR_MENU, PacketByteBufs.create());
            return;
        }
        if (p.isSneaking()) {
            trocar(p);
            return;
        }
        int agora = w.getServer().getTicks();
        int[] livre = LIVRE.computeIfAbsent(p.getUuid(), k -> new int[NOMES.length]);
        if (livre[id] > agora) {
            p.sendMessage(Text.literal("§7Recarregando: " + ((livre[id] - agora) / 20 + 1) + " s"), true);
            return;
        }
        switch (id) {
            case 0 -> {
                livre[id] = agora + RECARGA[id];
                rajada(w, p);
            }
            case 1 -> {
                livre[id] = agora + RECARGA[id];
                campo(w, p);
            }
            case 2 -> {
                livre[id] = agora + RECARGA[id];
                tempestade(w, p);
            }
            case 3 -> {
                livre[id] = agora + RECARGA[id];
                ascensao(w, p);
            }
            case 4 -> {
                livre[id] = agora + RECARGA[id];
                fendaArcana(w, p);
            }
            case 5 -> {
                if (colheita(w, p)) livre[id] = agora + RECARGA[id];
            }
            case 6 -> {
                livre[id] = agora + RECARGA[id];
                portalBlink(w, p);
            }
            default -> {
                livre[id] = agora + RECARGA[id];
                punhoLatveria(w, p);
            }
        }
    }

    private static void trocar(PlayerEntity p) {
        PODER.merge(p.getUuid(), 1, (a, b) -> (a + b) % NOMES.length);
    }

    /** 0: Rajada Mística — feixe duplo em hélice com anéis de choque e arco luminoso verde. */
    private static void rajada(ServerWorld w, ServerPlayerEntity p) {
        Vec3d olho = p.getEyePos(), fim = p.raycast(36, 0, false).getPos();
        Vec3d d = fim.subtract(olho);
        if (d.lengthSquared() < 0.01) return;
        Vec3d frente = d.normalize();
        Vec3d u = frente.crossProduct(Math.abs(frente.y) > 0.9 ? new Vec3d(1, 0, 0) : new Vec3d(0, 1, 0)).normalize();
        Vec3d v = frente.crossProduct(u);
        for (double t = 1; t < d.length(); t += 0.35) {
            Vec3d q = olho.add(frente.multiply(t)).add(0, -0.18, 0);
            Vec3d giro = u.multiply(Math.cos(t * 2.2) * 0.5).add(v.multiply(Math.sin(t * 2.2) * 0.5));
            nuvem(w, PRETO, q, 2, 0.04);
            nuvem(w, VERDE, q.add(giro), 1, 0.02);
            nuvem(w, ESMERALDA, q.subtract(giro), 1, 0.02);
            if (((int) t) % 5 == 0) nuvem(w, ParticleTypes.END_ROD, q, 1, 0.08);
        }
        enviarArco(w, olho.add(frente.multiply(0.8)).add(0, -0.2, 0), fim, 0x35FF60, 12);
        nuvem(w, ParticleTypes.SQUID_INK, fim, 30, 0.35);
        nuvem(w, VERDE, fim, 60, 0.7);
        anel(w, fim, 2.2, ESMERALDA);
        for (LivingEntity alvo : w.getEntitiesByClass(LivingEntity.class, p.getBoundingBox().stretch(d).expand(1.2),
                e -> e != p && e.isAlive() && e.getBoundingBox().expand(0.6).raycast(olho, fim).isPresent())) {
            ferir(w, p, alvo, 14);
            alvo.addStatusEffect(new StatusEffectInstance(StatusEffects.GLOWING, 60, 0, false, false));
            alvo.takeKnockback(1.2, p.getX() - alvo.getX(), p.getZ() - alvo.getZ());
        }
        som(w, p, SoundEvents.ENTITY_WARDEN_SONIC_BOOM, 0.9f, 1.15f);
    }

    /** 1: Campo de Força — escudo ativo de 8s com cúpula 3D, repulsão contínua e reflexão de projéteis. */
    private static void campo(ServerWorld w, ServerPlayerEntity p) {
        p.addStatusEffect(new StatusEffectInstance(StatusEffects.RESISTANCE, 180, 3, false, false));
        p.addStatusEffect(new StatusEffectInstance(StatusEffects.ABSORPTION, 180, 3, false, false));
        CAMPOS_ATIVOS.put(p.getUuid(), 160);
        enviarCampo(w, p.getUuid(), 160);
        for (LivingEntity alvo : inimigos(w, p, 8)) {
            alvo.takeKnockback(2.6, p.getX() - alvo.getX(), p.getZ() - alvo.getZ());
            ferir(w, p, alvo, 5);
        }
        anel(w, p.getPos().add(0, 0.25, 0), 4.5, ESMERALDA);
        nuvem(w, ParticleTypes.END_ROD, p.getPos().add(0, 1.2, 0), 25, 1.4);
        som(w, p, SoundEvents.ITEM_SHIELD_BLOCK, 1.2f, 0.7f);
        som(w, p, SoundEvents.BLOCK_BEACON_ACTIVATE, 1.0f, 1.25f);
    }

    private static void tickCampos(MinecraftServer server, int agora) {
        if (CAMPOS_ATIVOS.isEmpty()) return;
        var it = CAMPOS_ATIVOS.entrySet().iterator();
        while (it.hasNext()) {
            var entry = it.next();
            UUID id = entry.getKey();
            ServerPlayerEntity p = server.getPlayerManager().getPlayer(id);
            if (p == null || !p.isAlive() || p.isSpectator()) {
                it.remove();
                continue;
            }
            int resta = entry.getValue() - 1;
            if (resta <= 0) {
                it.remove();
                enviarCampo(p.getServerWorld(), id, 0);
                continue;
            }
            entry.setValue(resta);
            ServerWorld w = p.getServerWorld();
            // Reflete projéteis que encostarem na cúpula!
            for (var proj : w.getEntitiesByClass(net.minecraft.entity.projectile.ProjectileEntity.class,
                    p.getBoundingBox().expand(3.6), e -> e.isAlive() && e.getOwner() != p)) {
                Vec3d dir = proj.getPos().subtract(p.getPos().add(0, 1.0, 0)).normalize().multiply(1.5);
                proj.setVelocity(dir);
                proj.velocityModified = true;
                nuvem(w, ESMERALDA, proj.getPos(), 6, 0.15);
            }
            if (agora % 6 == 0) {
                for (LivingEntity alvo : inimigos(w, p, 4.2)) {
                    alvo.takeKnockback(1.1, p.getX() - alvo.getX(), p.getZ() - alvo.getZ());
                    ferir(w, p, alvo, 1.5f);
                }
            }
            if (agora % 20 == 0) enviarCampo(w, id, resta);
        }
    }

    private static void enviarCampo(ServerWorld w, UUID dono, int ticks) {
        for (ServerPlayerEntity obs : PlayerLookup.world(w)) {
            PacketByteBuf buf = PacketByteBufs.create();
            buf.writeUuid(dono);
            buf.writeInt(ticks);
            ServerPlayNetworking.send(obs, CAMPO_SYNC, buf);
        }
    }

    /** 2: Tempestade de Latveria — pilares de raios verdes caindo do céu nos inimigos. */
    private static void tempestade(ServerWorld w, ServerPlayerEntity p) {
        List<LivingEntity> alvos = inimigos(w, p, 18);
        for (LivingEntity alvo : alvos) {
            Vec3d topo = alvo.getPos().add((w.random.nextDouble() - 0.5) * 2, 16, (w.random.nextDouble() - 0.5) * 2);
            enviarArco(w, topo, alvo.getPos().add(0, 1, 0), 0x35FF60, 16);
            raio(w, alvo);
            ferir(w, p, alvo, 14);
            alvo.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 80, 1, false, false));
            alvo.addStatusEffect(new StatusEffectInstance(StatusEffects.GLOWING, 80, 0, false, false));
            anel(w, alvo.getPos().add(0, 0.2, 0), 2.5, VERDE);
        }
        anel(w, p.getPos().add(0, 10, 0), 10, PRETO);
        anel(w, p.getPos().add(0, 10, 0), 7, ESMERALDA);
        som(w, p, SoundEvents.ENTITY_LIGHTNING_BOLT_THUNDER, 1.1f, 0.85f);
    }

    /** 3: Ascensão Arcana — círculos mágicos duplos sob Doom, impulso aéreo e onda repulsiva. */
    private static void ascensao(ServerWorld w, ServerPlayerEntity p) {
        espiral(w, p.getPos(), 1.6, 4.0);
        anel(w, p.getPos().add(0, 0.15, 0), 3.5, VERDE);
        anel(w, p.getPos().add(0, 0.35, 0), 2.2, ESMERALDA);
        for (LivingEntity alvo : inimigos(w, p, 6))
            alvo.takeKnockback(1.8, p.getX() - alvo.getX(), p.getZ() - alvo.getZ());
        Vec3d olhar = p.getRotationVector();
        p.setVelocity(olhar.x * 1.7, Math.max(0.95, olhar.y * 1.9), olhar.z * 1.7);
        p.velocityModified = true;
        p.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOW_FALLING, 220, 0, false, false));
        p.addStatusEffect(new StatusEffectInstance(StatusEffects.SPEED, 120, 1, false, false));
        nuvem(w, ParticleTypes.SQUID_INK, p.getPos(), 45, 0.45);
        nuvem(w, VERDE, p.getPos(), 70, 0.65);
        som(w, p, SoundEvents.ENTITY_ENDER_DRAGON_FLAP, 1.0f, 0.8f);
        som(w, p, SoundEvents.ENTITY_ILLUSIONER_CAST_SPELL, 1.0f, 1.2f);
    }

    /** 4: Fenda Arcana (NOVA, no lugar de Decreto de Doom) — singularidade verde que puxa inimigos e detona no fim. */
    private static void fendaArcana(ServerWorld w, ServerPlayerEntity p) {
        Vec3d centro = p.raycast(28, 0, false).getPos().add(0, 1.8, 0);
        FENDAS.add(new Fenda(w, centro, p.getUuid(), 100));
        enviarFenda(w, centro, 100);
        nuvem(w, ParticleTypes.REVERSE_PORTAL, centro, 50, 0.8);
        nuvem(w, VERDE, centro, 40, 1.0);
        som(w, p, SoundEvents.ENTITY_WITHER_SPAWN, 0.9f, 1.3f);
    }

    private static void tickFendas(MinecraftServer server, int agora) {
        if (FENDAS.isEmpty()) return;
        var it = FENDAS.iterator();
        while (it.hasNext()) {
            Fenda f = it.next();
            ServerWorld w = f.world;
            ServerPlayerEntity dono = server.getPlayerManager().getPlayer(f.dono);
            f.resta--;
            if (f.resta <= 0) {
                it.remove();
                // Detonação final em onda de choque esmeralda!
                nuvem(w, ParticleTypes.EXPLOSION_EMITTER, f.pos, 2, 0.5);
                nuvem(w, VERDE, f.pos, 90, 2.5);
                anel(w, f.pos.add(0, -1.0, 0), 8.0, ESMERALDA);
                w.playSound(null, f.pos.x, f.pos.y, f.pos.z, SoundEvents.ENTITY_GENERIC_EXPLODE,
                        SoundCategory.PLAYERS, 1.4f, 0.7f);
                if (dono != null) {
                    Box caixa = new Box(f.pos.add(-9, -6, -9), f.pos.add(9, 6, 9));
                    for (LivingEntity alvo : w.getEntitiesByClass(LivingEntity.class, caixa,
                            e -> e.isAlive() && e != dono && (e instanceof Monster || Pvp.alvo(dono, e)))) {
                        ferir(w, dono, alvo, 18);
                        Vec3d fora = alvo.getPos().subtract(f.pos).normalize().multiply(1.8);
                        alvo.addVelocity(fora.x, 0.65, fora.z);
                        alvo.velocityModified = true;
                    }
                }
                continue;
            }
            // Puxa inimigos para o núcleo da fenda
            Box caixa = new Box(f.pos.add(-10, -7, -10), f.pos.add(10, 7, 10));
            for (LivingEntity alvo : w.getEntitiesByClass(LivingEntity.class, caixa,
                    e -> e.isAlive() && (dono == null || (e != dono && (e instanceof Monster || Pvp.alvo(dono, e)))))) {
                Vec3d puxao = f.pos.subtract(alvo.getPos()).normalize().multiply(0.18);
                alvo.addVelocity(puxao.x, puxao.y + 0.04, puxao.z);
                alvo.velocityModified = true;
                if (agora % 15 == 0 && dono != null) {
                    enviarArco(w, f.pos, alvo.getPos().add(0, alvo.getHeight() * 0.5, 0), 0x35FF60, 10);
                    ferir(w, dono, alvo, 4);
                    alvo.addStatusEffect(new StatusEffectInstance(StatusEffects.WITHER, 60, 0, false, false));
                    alvo.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 40, 1, false, false));
                }
            }
            if (agora % 4 == 0) {
                nuvem(w, VERDE, f.pos, 6, 0.9);
                nuvem(w, PRETO, f.pos, 4, 0.5);
            }
        }
    }

    private static void enviarFenda(ServerWorld w, Vec3d pos, int ticks) {
        for (ServerPlayerEntity obs : PlayerLookup.world(w)) {
            PacketByteBuf buf = PacketByteBufs.create();
            buf.writeDouble(pos.x); buf.writeDouble(pos.y); buf.writeDouble(pos.z);
            buf.writeInt(ticks);
            ServerPlayNetworking.send(obs, FENDA_SYNC, buf);
        }
    }

    /** 5: Colheita de Espécie (NOVA) — captura mob/invasor/player com < 25% de vida para a Dimensão de Doom. */
    private static boolean colheita(ServerWorld w, ServerPlayerEntity p) {
        Vec3d olho = p.getEyePos();
        Vec3d fim = olho.add(p.getRotationVector().multiply(16));
        Optional<LivingEntity> opt = w.getEntitiesByClass(LivingEntity.class,
                        p.getBoundingBox().stretch(p.getRotationVector().multiply(16)).expand(2.0),
                        e -> e != p && e.isAlive() && e.getBoundingBox().expand(0.9).raycast(olho, fim).isPresent())
                .stream()
                .min(Comparator.comparingDouble(e -> e.squaredDistanceTo(p)));

        if (opt.isEmpty()) {
            p.sendMessage(Text.literal("§7Mire em um mob, invasor ou jogador a até 16 blocos."), true);
            return false;
        }
        LivingEntity alvo = opt.get();
        if (alvo.getHealth() >= alvo.getMaxHealth() * 0.25f) {
            int pct = Math.round(100f * alvo.getHealth() / Math.max(1f, alvo.getMaxHealth()));
            p.sendMessage(Text.literal("§cO alvo precisa ter menos de 25% de vida! §7(Atual: " + pct + "%)"), true);
            return false;
        }

        Vec3d pos = alvo.getPos().add(0, alvo.getHeight() * 0.5, 0);
        enviarArco(w, olho.add(0, -0.2, 0), pos, 0x35FF60, 20);
        espiral(w, alvo.getPos(), 1.3, alvo.getHeight() + 1.5);
        nuvem(w, VERDE, pos, 80, 0.6);
        nuvem(w, ParticleTypes.REVERSE_PORTAL, pos, 50, 0.5);
        nuvem(w, ParticleTypes.SQUID_INK, pos, 30, 0.4);
        som(w, p, SoundEvents.ENTITY_ENDERMAN_TELEPORT, 1.2f, 0.6f);
        som(w, p, SoundEvents.BLOCK_BEACON_POWER_SELECT, 1.2f, 1.2f);

        if (alvo instanceof ServerPlayerEntity vitima) {
            boolean novo = DoomArquivo.registrarJogador(w.getServer(), vitima);
            String nick = vitima.getGameProfile().getName();
            // Jogador real MORRE ao ter sua essência colhida
            vitima.damage(w.getDamageSources().outOfWorld(), Float.MAX_VALUE);
            if (vitima.isAlive()) vitima.kill();
            p.sendMessage(Text.literal(novo
                    ? "§a§lESPÉCIE COLHIDA: §f" + nick + " §7(exibido na Dimensão de Doom)"
                    : "§a§lESSÊNCIA RECOLHIDA: §f" + nick), true);
        } else {
            boolean novo = DoomArquivo.registrarMob(w.getServer(), alvo.getType());
            String nome = alvo.getType().getName().getString();
            // Mob / Invasor DESAPARECE no efeito VFX
            alvo.discard();
            p.sendMessage(Text.literal(novo
                    ? "§a§lNOVA ESPÉCIE ARQUIVADA: §f" + nome
                    : "§aEspécie já arquivada (" + nome + ") — apenas 1 exemplar mantido."), true);
        }
        return true;
    }

    /** 6: Portal de Doom (NOVA) — clique normal faz blink curto; agachado + clique abre menu dimensional. */
    private static void portalBlink(ServerWorld w, ServerPlayerEntity p) {
        Vec3d origem = p.getPos();
        HitResult hit = p.raycast(24, 0, false);
        Vec3d destino = hit.getPos().subtract(p.getRotationVector().multiply(1.0));
        anel(w, origem.add(0, 0.2, 0), 1.8, VERDE);
        nuvem(w, ParticleTypes.REVERSE_PORTAL, origem.add(0, 1, 0), 40, 0.4);
        p.stopRiding();
        p.teleport(w, destino.x, destino.y, destino.z, p.getYaw(), p.getPitch());
        p.fallDistance = 0f;
        anel(w, destino.add(0, 0.2, 0), 1.8, ESMERALDA);
        nuvem(w, VERDE, destino.add(0, 1, 0), 50, 0.5);
        som(w, p, SoundEvents.ENTITY_ENDERMAN_TELEPORT, 1.0f, 0.85f);
    }

    private static void teleportarMenu(MinecraftServer server, ServerPlayerEntity p, int destino) {
        if (destino == 0) { // Árvore da Vida (incursao:arquivo)
            ServerWorld arq = server.getWorld(ARQUIVO_YGG);
            if (arq != null) {
                arq.getChunk(0, 0);
                p.stopRiding();
                p.teleport(arq, 0.5, 102, 22.5, 180, -10);
                p.sendMessage(Text.literal("§bVocê abriu um portal até a Árvore da Vida."), true);
            }
        } else if (destino == 1) { // Dimensão de Doom (Câmara das Espécies)
            DoomArquivo.teleportarParaDoom(p);
            p.sendMessage(Text.literal("§a§lBem-vindo à Câmara de Doom."), true);
        } else { // Mundo Normal (Overworld)
            ServerWorld ow = server.getOverworld();
            BlockPos spawn = ow.getSpawnPos();
            p.stopRiding();
            p.teleport(ow, spawn.getX() + 0.5, spawn.getY() + 1.0, spawn.getZ() + 0.5, p.getYaw(), 0f);
            p.sendMessage(Text.literal("§eVocê retornou ao Mundo Normal."), true);
        }
        p.playSound(SoundEvents.ENTITY_ENDERMAN_TELEPORT, SoundCategory.PLAYERS, 1.1f, 0.7f);
    }

    /** 7: Punho de Latveria (NOVA corpo a corpo) — avanço curto + soco de energia verde devastador em cone frontal. */
    private static void punhoLatveria(ServerWorld w, ServerPlayerEntity p) {
        Vec3d frente = p.getRotationVector().normalize();
        Vec3d horiz = new Vec3d(frente.x, 0, frente.z);
        if (horiz.lengthSquared() > 1e-4) horiz = horiz.normalize();
        // Avanço curto de impacto
        p.addVelocity(horiz.x * 0.75, 0.12, horiz.z * 0.75);
        p.velocityModified = true;

        Vec3d impacto = p.getEyePos().add(frente.multiply(2.8));
        Vec3d direita = horiz.crossProduct(new Vec3d(0, 1, 0)).normalize();
        // Arco luminoso de corte do soco na frente da manopla
        enviarArco(w, impacto.subtract(direita.multiply(2.2)), impacto.add(direita.multiply(2.2)), 0x45FF80, 10);
        nuvem(w, VERDE, impacto, 50, 1.2);
        nuvem(w, PRETO, impacto, 20, 0.7);
        nuvem(w, ParticleTypes.SWEEP_ATTACK, impacto, 4, 0.9);
        anel(w, p.getPos().add(horiz.multiply(2.5)).add(0, 0.2, 0), 2.8, ESMERALDA);

        int acertou = 0;
        for (LivingEntity alvo : w.getEntitiesByClass(LivingEntity.class, p.getBoundingBox().expand(5.5),
                e -> e != p && e.isAlive() && (e instanceof Monster || Pvp.alvo(p, e)))) {
            Vec3d dirAlvo = alvo.getPos().subtract(p.getPos());
            Vec3d dirN = new Vec3d(dirAlvo.x, 0, dirAlvo.z).normalize();
            if (horiz.dotProduct(dirN) < 0.15) continue; // apenas cone frontal
            acertou++;
            ferir(w, p, alvo, 18);
            alvo.addVelocity(horiz.x * 1.65, 0.65, horiz.z * 1.65);
            alvo.velocityModified = true;
            alvo.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 40, 2, false, false));
            alvo.addStatusEffect(new StatusEffectInstance(StatusEffects.MINING_FATIGUE, 60, 1, false, false));
            nuvem(w, ParticleTypes.END_ROD, alvo.getPos().add(0, 1.0, 0), 12, 0.35);
        }
        som(w, p, SoundEvents.ENTITY_PLAYER_ATTACK_KNOCKBACK, 1.2f, 0.7f);
        som(w, p, acertou > 0 ? SoundEvents.BLOCK_ANVIL_LAND : SoundEvents.ENTITY_GENERIC_EXPLODE,
                acertou > 0 ? 0.9f : 0.6f, 0.85f);
    }

    private static List<LivingEntity> inimigos(ServerWorld w, PlayerEntity p, double raio) {
        return w.getEntitiesByClass(LivingEntity.class, p.getBoundingBox().expand(raio),
                e -> e.isAlive() && (e instanceof Monster || Pvp.alvo(p, e)));
    }

    private static void ferir(ServerWorld w, PlayerEntity p, LivingEntity alvo, float dano) {
        alvo.damage(alvo instanceof PlayerEntity ? w.getDamageSources().playerAttack(p)
                : w.getDamageSources().indirectMagic(p, p), Pvp.dano(alvo, dano));
    }

    private static void enviarArco(ServerWorld w, Vec3d de, Vec3d ate, int cor, int duracao) {
        for (ServerPlayerEntity obs : PlayerLookup.world(w)) {
            if (obs.squaredDistanceTo(de) > 96 * 96 && obs.squaredDistanceTo(ate) > 96 * 96) continue;
            PacketByteBuf buf = PacketByteBufs.create();
            buf.writeDouble(de.x); buf.writeDouble(de.y); buf.writeDouble(de.z);
            buf.writeDouble(ate.x); buf.writeDouble(ate.y); buf.writeDouble(ate.z);
            buf.writeInt(cor); buf.writeInt(duracao);
            ServerPlayNetworking.send(obs, ARCO, buf);
        }
    }

    private static void raio(ServerWorld w, LivingEntity alvo) {
        Vec3d q = alvo.getPos();
        for (double h = 9; h >= 0; h -= 0.45) {
            q = alvo.getPos().add((w.random.nextDouble() - 0.5) * 0.8, h, (w.random.nextDouble() - 0.5) * 0.8);
            nuvem(w, VERDE, q, 3, 0.08);
            nuvem(w, PRETO, q, 1, 0.2);
        }
        nuvem(w, ParticleTypes.SQUID_INK, q, 20, 0.4);
    }

    private static void nuvem(ServerWorld w, ParticleEffect tipo, Vec3d q, int qtd, double espalha) {
        w.spawnParticles(tipo, q.x, q.y, q.z, qtd, espalha, espalha, espalha, 0.01);
    }

    private static void anel(ServerWorld w, Vec3d centro, double r, ParticleEffect tipo) {
        int n = Math.max(10, Math.min(64, (int) (r * 7))); // mantém o visual circular com menos pacotes de rede
        for (int i = 0; i < n; i++) {
            double a = Math.PI * 2 * i / n;
            nuvem(w, tipo, centro.add(Math.cos(a) * r, 0, Math.sin(a) * r), 1, 0.04);
        }
    }

    private static void espiral(ServerWorld w, Vec3d base, double r, double altura) {
        for (double t = 0; t < 1; t += 0.045) { // metade dos pacotes, mesmo formato de espiral
            double a = t * Math.PI * 6;
            Vec3d q = base.add(Math.cos(a) * r, t * altura, Math.sin(a) * r);
            nuvem(w, VERDE, q, 2, 0.05);
            nuvem(w, PRETO, base.add(-Math.cos(a) * r, t * altura, -Math.sin(a) * r), 1, 0.05);
        }
    }

    private static void som(ServerWorld w, PlayerEntity p, SoundEvent s, float vol, float pitch) {
        w.playSound(null, p.getX(), p.getY(), p.getZ(), s, SoundCategory.PLAYERS, vol, pitch);
    }
}
