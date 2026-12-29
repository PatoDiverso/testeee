package com.exemplo.incursao;

import dev.emi.trinkets.api.TrinketItem;
import dev.emi.trinkets.api.TrinketsApi;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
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
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Arm;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Vec3d;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Luva do Doom (Trinkets): botão direito com a mão vazia usa o poder, agachado + botão direito troca. */
public final class DoomPoderes {
    public static final String[] NOMES = {"Rajada Mística", "Campo de Força", "Tempestade", "Ascensão", "Decreto de Doom"};
    private static final int[] RECARGA = {30, 300, 200, 160, 1200}; // ticks
    private static final Map<UUID, int[]> LIVRE = new HashMap<>();
    private static final DustParticleEffect VERDE = new DustParticleEffect(new Vector3f(0.1f, 1f, 0.25f), 1.8f);
    private static final DustParticleEffect PRETO = new DustParticleEffect(new Vector3f(0.02f, 0.05f, 0.02f), 2.5f);

    public static final Item MANOPLA = new TrinketItem(new Item.Settings().maxCount(1));
    private static final Map<UUID, Integer> PODER = new HashMap<>();

    public static boolean equipado(PlayerEntity p) {
        return TrinketsApi.getTrinketComponent(p).map(c -> c.isEquipped(MANOPLA)).orElse(false);
    }

    public static final Identifier ESTADO = new Identifier("incursao", "doom_estado");
    public static final Identifier TROCAR = new Identifier("incursao", "doom_trocar");
    public static final Identifier USAR = new Identifier("incursao", "doom_usar");

    static void registrar() {
        ServerPlayNetworking.registerGlobalReceiver(TROCAR, (server, player, handler, buf, sender) -> server.execute(() -> {
            if (equipado(player)) trocar(player);
        }));
        ServerPlayNetworking.registerGlobalReceiver(USAR, (server, player, handler, buf, sender) -> server.execute(() -> {
            if (player.isAlive() && !player.isSpectator() && player.getMainHandStack().isEmpty() && equipado(player))
                acionar(player.getServerWorld(), player);
        }));
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            int agora = server.getTicks();
            for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) {
                if (agora % 3 != 0 || !equipado(p)) continue;
                double a = Math.toRadians(p.bodyYaw), lado = p.getMainArm() == Arm.RIGHT ? -0.45 : 0.45;
                Vec3d mao = p.getPos().add(Math.cos(a) * lado, 0.8, Math.sin(a) * lado);
                nuvem(p.getServerWorld(), VERDE, mao, 2, 0.12);
                nuvem(p.getServerWorld(), PRETO, mao, 1, 0.1);
                int[] livre = LIVRE.get(p.getUuid());
                PacketByteBuf buf = PacketByteBufs.create();
                buf.writeInt(PODER.getOrDefault(p.getUuid(), 0));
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

    private static void acionar(ServerWorld w, PlayerEntity p) {
        if (p.isSneaking()) {
            trocar(p);
            return;
        }
        int id = PODER.getOrDefault(p.getUuid(), 0);
        int agora = w.getServer().getTicks();
        int[] livre = LIVRE.computeIfAbsent(p.getUuid(), k -> new int[NOMES.length]);
        if (livre[id] > agora) {
            p.sendMessage(Text.literal("§7Recarregando: " + ((livre[id] - agora) / 20 + 1) + " s"), true);
            return;
        }
        livre[id] = agora + RECARGA[id];
        switch (id) {
            case 0 -> rajada(w, p);
            case 1 -> campo(w, p);
            case 2 -> {
                for (LivingEntity alvo : inimigos(w, p, 16)) {
                    raio(w, alvo);
                    ferir(w, p, alvo, 10);
                }
                som(w, p, SoundEvents.ENTITY_LIGHTNING_BOLT_THUNDER);
            }
            case 3 -> {
                espiral(w, p.getPos(), 1.2, 3);
                Vec3d olhar = p.getRotationVector();
                p.setVelocity(olhar.x * 1.5, Math.max(0.8, olhar.y * 1.8), olhar.z * 1.5);
                p.velocityModified = true;
                p.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOW_FALLING, 200, 0, false, false));
                nuvem(w, ParticleTypes.SQUID_INK, p.getPos(), 40, 0.4);
                nuvem(w, VERDE, p.getPos(), 60, 0.6);
                som(w, p, SoundEvents.ENTITY_ENDER_DRAGON_FLAP);
            }
            default -> {
                for (LivingEntity alvo : inimigos(w, p, 24)) {
                    alvo.addStatusEffect(new StatusEffectInstance(StatusEffects.LEVITATION, alvo instanceof PlayerEntity ? 20 : 60, 1, false, false));
                    alvo.addStatusEffect(new StatusEffectInstance(StatusEffects.WEAKNESS, 200, 1, false, false));
                    raio(w, alvo);
                    ferir(w, p, alvo, 20);
                }
                for (int r = 3; r <= 24; r += 3) anel(w, p.getPos().add(0, 0.2, 0), r, r % 2 == 0 ? PRETO : VERDE);
                espiral(w, p.getPos(), 2, 6);
                som(w, p, SoundEvents.ENTITY_WITHER_SPAWN);
            }
        }
    }

    private static void trocar(PlayerEntity p) {
        PODER.merge(p.getUuid(), 1, (a, b) -> (a + b) % NOMES.length);
    }

    private static void rajada(ServerWorld w, PlayerEntity p) {
        Vec3d olho = p.getEyePos(), fim = p.raycast(32, 0, false).getPos(); // para na primeira parede
        Vec3d d = fim.subtract(olho);
        Vec3d frente = d.normalize();
        Vec3d u = frente.crossProduct(Math.abs(frente.y) > 0.9 ? new Vec3d(1, 0, 0) : new Vec3d(0, 1, 0)).normalize();
        Vec3d v = frente.crossProduct(u);
        for (double t = 1; t < d.length(); t += 0.35) {
            Vec3d q = olho.add(frente.multiply(t)).add(0, -0.2, 0);
            Vec3d giro = u.multiply(Math.cos(t * 2) * 0.45).add(v.multiply(Math.sin(t * 2) * 0.45));
            nuvem(w, PRETO, q, 2, 0.05);
            nuvem(w, VERDE, q.add(giro), 1, 0.02);
            nuvem(w, VERDE, q.subtract(giro), 1, 0.02);
        }
        nuvem(w, ParticleTypes.SQUID_INK, fim, 25, 0.3);
        nuvem(w, VERDE, fim, 50, 0.6);
        for (LivingEntity alvo : w.getEntitiesByClass(LivingEntity.class, p.getBoundingBox().stretch(d).expand(1),
                e -> e != p && e.isAlive() && e.getBoundingBox().expand(0.5).raycast(olho, fim).isPresent()))
            ferir(w, p, alvo, 12);
        som(w, p, SoundEvents.ENTITY_WARDEN_SONIC_BOOM);
    }

    private static void campo(ServerWorld w, PlayerEntity p) {
        p.addStatusEffect(new StatusEffectInstance(StatusEffects.RESISTANCE, 160, 3, false, false));
        p.addStatusEffect(new StatusEffectInstance(StatusEffects.ABSORPTION, 160, 2, false, false));
        for (LivingEntity alvo : inimigos(w, p, 6))
            alvo.takeKnockback(2, p.getX() - alvo.getX(), p.getZ() - alvo.getZ());
        for (double h = 0; h <= 2.5; h += 0.5)
            anel(w, p.getPos().add(0, h, 0), Math.sqrt(7.5 - h * h), h % 1 == 0 ? VERDE : PRETO);
        som(w, p, SoundEvents.ITEM_SHIELD_BLOCK);
    }

    private static List<LivingEntity> inimigos(ServerWorld w, PlayerEntity p, double raio) {
        return w.getEntitiesByClass(LivingEntity.class, p.getBoundingBox().expand(raio),
                e -> e.isAlive() && (e instanceof Monster || Pvp.alvo(p, e)));
    }

    private static void ferir(ServerWorld w, PlayerEntity p, LivingEntity alvo, float dano) {
        // magia ignora armadura: em jogadores vira golpe comum
        alvo.damage(alvo instanceof PlayerEntity ? w.getDamageSources().playerAttack(p)
                : w.getDamageSources().indirectMagic(p, p), Pvp.dano(alvo, dano));
    }

    private static void raio(ServerWorld w, LivingEntity alvo) {
        Vec3d q = alvo.getPos();
        for (double h = 8; h >= 0; h -= 0.4) {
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
        int n = (int) (r * 12);
        for (int i = 0; i < n; i++) {
            double a = Math.PI * 2 * i / n;
            nuvem(w, tipo, centro.add(Math.cos(a) * r, 0, Math.sin(a) * r), 1, 0.05);
        }
    }

    private static void espiral(ServerWorld w, Vec3d base, double r, double altura) {
        for (double t = 0; t < 1; t += 0.02) {
            double a = t * Math.PI * 6;
            Vec3d q = base.add(Math.cos(a) * r, t * altura, Math.sin(a) * r);
            nuvem(w, VERDE, q, 2, 0.05);
            nuvem(w, PRETO, base.add(-Math.cos(a) * r, t * altura, -Math.sin(a) * r), 1, 0.05);
        }
    }

    private static void som(ServerWorld w, PlayerEntity p, SoundEvent s) {
        w.playSound(null, p.getX(), p.getY(), p.getZ(), s, SoundCategory.PLAYERS, 1f, 1f);
    }
}
