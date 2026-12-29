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
            "Decreto de Doom",
            "Colheita de Espécie",
            "Portal de Doom",
            "Correntes de Latveria"
    };
    private static final int[] RECARGA = {25, 240, 180, 140, 1000, 100, 80, 180}; // ticks
    private static final Map<UUID, int[]> LIVRE = new HashMap<>();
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
                decreto(w, p);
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
                correntes(w, p);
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

    /** 1: Campo de Força — cúpula geodésica de Latveria com empurrão e onda de choque. */
    private static void campo(ServerWorld w, ServerPlayerEntity p) {
        p.addStatusEffect(new StatusEffectInstance(StatusEffects.RESISTANCE, 180, 3, false, false));
        p.addStatusEffect(new StatusEffectInstance(StatusEffects.ABSORPTION, 180, 3, false, false));
        for (LivingEntity alvo : inimigos(w, p, 8)) {
            alvo.takeKnockback(2.6, p.getX() - alvo.getX(), p.getZ() - alvo.getZ());
            ferir(w, p, alvo, 4);
        }
        for (double h = 0; h <= 2.8; h += 0.45) {
            double r = Math.sqrt(Math.max(0.1, 9.0 - h * h));
            anel(w, p.getPos().add(0, h, 0), r, h % 0.9 < 0.45 ? VERDE : PRETO);
        }
        anel(w, p.getPos().add(0, 0.2, 0), 6.5, ESMERALDA);
        nuvem(w, ParticleTypes.END_ROD, p.getPos().add(0, 1.2, 0), 25, 1.2);
        som(w, p, SoundEvents.ITEM_SHIELD_BLOCK, 1.2f, 0.7f);
        som(w, p, SoundEvents.BLOCK_BEACON_ACTIVATE, 0.9f, 1.3f);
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

    /** 4: Decreto de Doom — ondas rúnicas maciças, raios verdes e levitação de inimigos em 26 blocos. */
    private static void decreto(ServerWorld w, ServerPlayerEntity p) {
        for (LivingEntity alvo : inimigos(w, p, 26)) {
            alvo.addStatusEffect(new StatusEffectInstance(StatusEffects.LEVITATION, alvo instanceof PlayerEntity ? 25 : 70, 1, false, false));
            alvo.addStatusEffect(new StatusEffectInstance(StatusEffects.WEAKNESS, 220, 1, false, false));
            alvo.addStatusEffect(new StatusEffectInstance(StatusEffects.WITHER, 100, 0, false, false));
            enviarArco(w, alvo.getPos().add(0, 20, 0), alvo.getPos().add(0, 1, 0), 0x20FF50, 22);
            raio(w, alvo);
            ferir(w, p, alvo, 22);
        }
        for (int r = 3; r <= 26; r += 3)
            anel(w, p.getPos().add(0, 0.25, 0), r, r % 2 == 0 ? PRETO : VERDE);
        espiral(w, p.getPos(), 2.5, 7.5);
        nuvem(w, ParticleTypes.REVERSE_PORTAL, p.getPos().add(0, 1.5, 0), 80, 2.5);
        som(w, p, SoundEvents.ENTITY_WITHER_SPAWN, 1.0f, 0.7f);
        som(w, p, SoundEvents.ENTITY_GENERIC_EXPLODE, 0.9f, 0.6f);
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

    /** 7: Correntes de Latveria (NOVA) — prende até 6 inimigos com correntes verdes místicas e puxa levemente. */
    private static void correntes(ServerWorld w, ServerPlayerEntity p) {
        List<LivingEntity> alvos = inimigos(w, p, 16);
        int limite = Math.min(6, alvos.size());
        if (limite == 0) {
            anel(w, p.getPos().add(0, 1.0, 0), 3.0, VERDE);
            som(w, p, SoundEvents.BLOCK_CHAIN_PLACE, 1.0f, 0.6f);
            return;
        }
        Vec3d mao = p.getEyePos().add(0, -0.35, 0);
        for (int i = 0; i < limite; i++) {
            LivingEntity alvo = alvos.get(i);
            Vec3d alvoPos = alvo.getPos().add(0, alvo.getHeight() * 0.5, 0);
            enviarArco(w, mao, alvoPos, 0x45FF80, 20);
            Vec3d puxao = p.getPos().subtract(alvo.getPos()).normalize().multiply(0.85);
            alvo.addVelocity(puxao.x, 0.25, puxao.z);
            alvo.velocityModified = true;
            alvo.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 80, 5, false, false));
            alvo.addStatusEffect(new StatusEffectInstance(StatusEffects.GLOWING, 80, 0, false, false));
            ferir(w, p, alvo, 8);
            anel(w, alvo.getPos().add(0, 1.0, 0), 1.3, VERDE);
        }
        som(w, p, SoundEvents.BLOCK_CHAIN_PLACE, 1.2f, 0.6f);
        som(w, p, SoundEvents.ENTITY_ILLUSIONER_PREPARE_MIRROR, 1.0f, 0.8f);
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
