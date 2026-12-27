package com.exemplo.incursao;

import dev.emi.trinkets.api.TrinketItem;
import dev.emi.trinkets.api.TrinketsApi;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.mob.Monster;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.projectile.ProjectileUtil;
import net.minecraft.item.Item;
import net.minecraft.item.ItemGroups;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.Identifier;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Vec3d;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Lançador de teia: acessório de pulso (Trinkets) com poderes no mesmo sistema do machado. */
public final class Teia {
    public static final Identifier ACAO = new Identifier("incursao", "teia");
    public static final Identifier ESTADO = new Identifier("incursao", "teia_estado");
    private static final Item LANCADOR = new TrinketItem(new Item.Settings().maxCount(1));
    // ordem: 0 balanço, 1 prender, 2 puxar inimigo, 3 explosão de teia. Recarga em segundos.
    private static final int[] RECARGA = {1, 4, 4, 20};
    private static final int CARGA_MAX = 60;
    private static final Map<UUID, Estado> ESTADOS = new HashMap<>();

    private static final class Estado {
        int poder, carga, agachado, voo = -1;
        final long[] pronto = new long[RECARGA.length];
    }

    static void registrar() {
        Registry.register(Registries.ITEM, new Identifier("incursao", "lancador_teia"), LANCADOR);
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.TOOLS).register(g -> g.add(LANCADOR));
        ServerTickEvents.END_SERVER_TICK.register(Teia::tick);
        // 0 troca de poder, 1 atira
        ServerPlayNetworking.registerGlobalReceiver(ACAO, (server, p, handler, buf, sender) -> {
            int n = buf.readInt();
            server.execute(() -> {
                if (!p.isAlive() || p.isSpectator() || !equipado(p)) return;
                Estado e = ESTADOS.computeIfAbsent(p.getUuid(), k -> new Estado());
                if (n == 0) e.poder = (e.poder + 1) % RECARGA.length;
                else if (n == 1) usar(p, e);
            });
        });
    }

    public static boolean equipado(PlayerEntity p) {
        return TrinketsApi.getTrinketComponent(p).map(c -> c.isEquipped(LANCADOR)).orElse(false);
    }

    private static void usar(ServerPlayerEntity p, Estado e) {
        long agora = System.currentTimeMillis();
        if (agora < e.pronto[e.poder]) return;
        float forca = 1 + e.carga / (float) CARGA_MAX;
        boolean acertou = switch (e.poder) {
            case 0 -> balanco(p, e, forca);
            case 1, 2 -> noAlvo(p, e.poder, forca);
            default -> explosao(p, forca);
        };
        if (!acertou) return; // errar não gasta carga nem recarga
        e.carga = 0;
        e.pronto[e.poder] = agora + RECARGA[e.poder] * 1000L;
        p.getServerWorld().playSound(null, p.getBlockPos(), SoundEvents.ENTITY_FISHING_BOBBER_THROW,
                SoundCategory.PLAYERS, 1f, 0.6f);
    }

    private static boolean balanco(ServerPlayerEntity p, Estado e, float forca) {
        HitResult alvo = p.raycast(48 * forca, 1f, false);
        if (alvo.getType() != HitResult.Type.BLOCK) return false;
        Vec3d fio = alvo.getPos().subtract(p.getEyePos());
        p.stopRiding();
        p.setVelocity(fio.normalize().multiply(Math.min(2.5 * forca, 0.6 + fio.length() * 0.06)).add(0, 0.3, 0));
        p.velocityModified = true;
        e.voo = 0;
        linha(p, alvo.getPos());
        return true;
    }

    /** Prende (1) ou puxa (2) o monstro na mira. */
    private static boolean noAlvo(ServerPlayerEntity p, int poder, float forca) {
        Vec3d olho = p.getEyePos(), fim = p.raycast(32, 1f, false).getPos(); // para na parede
        EntityHitResult mira = ProjectileUtil.raycast(p, olho, fim, p.getBoundingBox().stretch(fim.subtract(olho)).expand(1),
                x -> x instanceof Monster && x.isAlive(), olho.squaredDistanceTo(fim));
        if (mira == null || !(mira.getEntity() instanceof LivingEntity m)) return false;
        linha(p, m.getPos().add(0, m.getHeight() / 2, 0));
        if (poder == 1) prender(p, m, forca);
        else {
            Vec3d volta = p.getPos().subtract(m.getPos());
            m.setVelocity(volta.normalize().multiply(Math.min(2.5, 0.4 + volta.length() * 0.08) * forca).add(0, 0.35, 0));
            m.velocityModified = true;
            m.damage(p.getDamageSources().playerAttack(p), 4 * forca);
        }
        return true;
    }

    private static boolean explosao(ServerPlayerEntity p, float forca) {
        var perto = p.getServerWorld().getEntitiesByClass(LivingEntity.class, p.getBoundingBox().expand(8 * forca, 4, 8 * forca),
                x -> x instanceof Monster && x.isAlive());
        for (LivingEntity m : perto) {
            linha(p, m.getPos().add(0, m.getHeight() / 2, 0));
            prender(p, m, forca);
        }
        return !perto.isEmpty();
    }

    private static void prender(ServerPlayerEntity p, Entity alvo, float forca) {
        if (alvo instanceof LivingEntity m)
            m.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, (int) (80 * forca), 6), p);
        p.getServerWorld().spawnParticles(ParticleTypes.ITEM_SNOWBALL, alvo.getX(), alvo.getY() + 1, alvo.getZ(),
                30, 0.4, 0.6, 0.4, 0);
    }

    private static void linha(ServerPlayerEntity p, Vec3d ate) {
        Vec3d olho = p.getEyePos(), fio = ate.subtract(olho);
        for (double d = 1; d < fio.length(); d += 0.5) {
            Vec3d q = olho.add(fio.multiply(d / fio.length()));
            p.getServerWorld().spawnParticles(ParticleTypes.END_ROD, q.x, q.y - 0.3, q.z, 1, 0, 0, 0, 0);
        }
    }

    private static void tick(MinecraftServer server) {
        int agora = server.getTicks();
        for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) {
            Estado e = ESTADOS.get(p.getUuid());
            boolean usa = equipado(p);
            if (e == null) {
                if (!usa) continue;
                ESTADOS.put(p.getUuid(), e = new Estado());
            }
            if (e.voo >= 0) { // sem dano de queda até pousar
                p.fallDistance = 0;
                if (++e.voo > 100 || !p.isAlive() || (e.voo > 5 && (p.isOnGround() || p.isTouchingWater()))) e.voo = -1;
            }
            if (!usa) continue;
            if (p.isSneaking()) {
                e.carga = Math.min(CARGA_MAX, e.carga + 1);
                e.agachado = agora;
            } else if (Math.abs(agora - e.agachado) > 200) e.carga = 0; // a carga dura 10s

            if (agora % 2 != 0) continue;
            PacketByteBuf buf = PacketByteBufs.create();
            buf.writeInt(e.poder);
            buf.writeInt(e.carga * 100 / CARGA_MAX);
            for (long quando : e.pronto)
                buf.writeInt((int) Math.max(0, (quando - System.currentTimeMillis() + 999) / 1000));
            ServerPlayNetworking.send(p, ESTADO, buf);
        }
    }
}
