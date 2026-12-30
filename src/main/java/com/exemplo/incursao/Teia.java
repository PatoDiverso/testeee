package com.exemplo.incursao;

import dev.emi.trinkets.api.TrinketItem;
import dev.emi.trinkets.api.TrinketsApi;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.mob.Monster;
import net.minecraft.entity.player.PlayerEntity;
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
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Lançador de teia: acessório de pulso (Trinkets) com poderes no mesmo sistema do machado. */
public final class Teia {
    public static final Identifier ACAO = new Identifier("incursao", "teia");
    public static final Identifier ESTADO = new Identifier("incursao", "teia_estado");
    public static final Identifier BALANCO_SYNC = new Identifier("incursao", "teia_balanco");
    private static final Item LANCADOR = new Item(new Item.Settings().maxCount(1)); // peça: só funciona na luva
    private static final Item LUVA = new Item(new Item.Settings().maxCount(1));
    public static final Item LUVA_TEIA = new TrinketItem(new Item.Settings().maxCount(1));
    // ordem: 0 balanço, 1 prender, 2 puxar inimigo, 3 explosão de teia, 4 chute de teia, 5 teia de impacto. Recarga em segundos.
    private static final int[] RECARGA = {1, 4, 4, 20, 8, 6};
    private static final int CARGA_MAX = 60;
    private static final Map<UUID, Estado> ESTADOS = new HashMap<>();

    private static final class Estado {
        int poder, carga, agachado, voo = -1;
        LivingEntity alvo; // puxão ou chute em andamento
        int acao;
        boolean chute;
        float forca;
        final long[] pronto = new long[RECARGA.length];
    }

    static void esquecer() { ESTADOS.clear(); }

    static void registrar() {
        Registry.register(Registries.ITEM, new Identifier("incursao", "lancador_teia"), LANCADOR);
        Registry.register(Registries.ITEM, new Identifier("incursao", "luva_vermelha"), LUVA);
        Registry.register(Registries.ITEM, new Identifier("incursao", "luva_teia"), LUVA_TEIA);
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.TOOLS).register(g -> {
            g.add(LANCADOR);
            g.add(LUVA);
            g.add(LUVA_TEIA);
        });
        ServerTickEvents.END_SERVER_TICK.register(Teia::tick);
        // 10+ escolhe o poder, 1 atira, 2 está balançando
        ServerPlayNetworking.registerGlobalReceiver(ACAO, (server, p, handler, buf, sender) -> {
            int n = buf.readInt();
            server.execute(() -> {
                if (!p.isAlive() || p.isSpectator() || !equipado(p)) return;
                Estado e = ESTADOS.computeIfAbsent(p.getUuid(), k -> new Estado());
                if (n >= 10 && n < 10 + RECARGA.length) e.poder = n - 10;
                else if (n == 1 && e.poder != 0) usar(p, e);
                else if (n == 2 && e.poder == 0) { e.voo = 0; p.fallDistance = 0; } // o movimento é do cliente
            });
        });
        // Sincroniza a teia de balanço para que outros jogadores também vejam!
        ServerPlayNetworking.registerGlobalReceiver(BALANCO_SYNC, (server, p, handler, buf, sender) -> {
            boolean ativa = buf.readBoolean();
            double x = ativa ? buf.readDouble() : 0;
            double y = ativa ? buf.readDouble() : 0;
            double z = ativa ? buf.readDouble() : 0;
            server.execute(() -> enviarBalanco(p, ativa, x, y, z));
        });
    }

    private static void enviarBalanco(ServerPlayerEntity dono, boolean ativa, double x, double y, double z) {
        for (ServerPlayerEntity obs : net.fabricmc.fabric.api.networking.v1.PlayerLookup.world(dono.getServerWorld())) {
            if (obs == dono) continue;
            PacketByteBuf out = PacketByteBufs.create();
            out.writeUuid(dono.getUuid());
            out.writeBoolean(ativa);
            if (ativa) {
                out.writeDouble(x);
                out.writeDouble(y);
                out.writeDouble(z);
            }
            ServerPlayNetworking.send(obs, BALANCO_SYNC, out);
        }
    }

    public static boolean equipado(PlayerEntity p) {
        return TrinketsApi.getTrinketComponent(p).map(c -> c.isEquipped(LUVA_TEIA)).orElse(false);
    }

    private static void usar(ServerPlayerEntity p, Estado e) {
        long agora = System.currentTimeMillis();
        if (agora < e.pronto[e.poder]) return;
        float forca = 1 + e.carga / (float) CARGA_MAX;
        boolean acertou = e.poder == 3 ? explosao(p, forca) : noAlvo(p, e, forca);
        if (!acertou) return; // errar não gasta carga nem recarga
        e.carga = 0;
        e.pronto[e.poder] = agora + RECARGA[e.poder] * 1000L;
        p.getServerWorld().playSound(null, p.getBlockPos(), SoundEvents.ENTITY_FISHING_BOBBER_THROW,
                SoundCategory.PLAYERS, 1f, 0.6f);
    }

    /** Prende (1), puxa (2) ou chuta (4) o mob na mira. */
    private static boolean noAlvo(ServerPlayerEntity p, Estado e, float forca) {
        Vec3d olho = p.getEyePos(), fim = p.raycast(32, 1f, false).getPos(); // para na parede
        LivingEntity m = null;
        // folga de 0.6 bloco em volta do alvo: não precisa mirar no pixel
        for (LivingEntity x : p.getServerWorld().getEntitiesByClass(LivingEntity.class,
                new Box(olho, fim).expand(1), x -> x.isAlive() && (x instanceof MobEntity || Pvp.alvo(p, x)))) {
            Box caixa = x.getBoundingBox().expand(0.6);
            if ((caixa.contains(olho) || caixa.raycast(olho, fim).isPresent())
                    && (m == null || x.squaredDistanceTo(p) < m.squaredDistanceTo(p))) m = x;
        }
        if (m == null) {
            p.sendMessage(Text.literal("§7Nenhum alvo na mira."), true);
            return false;
        }
        linha(p, m.getPos().add(0, m.getHeight() / 2, 0));
        if (e.poder == 1) prender(p, m, forca);
        else if (e.poder == 5) {
            // Teia de Impacto: disparo rápido com empurrão forte, cegueira breve e lentidão pesada
            if (m instanceof Monster || Pvp.alvo(p, m))
                m.damage(p.getDamageSources().playerAttack(p), Pvp.dano(m, 10 * forca));
            m.takeKnockback(2.4 * forca, p.getX() - m.getX(), p.getZ() - m.getZ());
            m.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, (int) (80 * forca), 4), p);
            m.addStatusEffect(new StatusEffectInstance(StatusEffects.BLINDNESS, 45, 0), p);
            p.getServerWorld().spawnParticles(ParticleTypes.ITEM_SNOWBALL, m.getX(), m.getY() + 1, m.getZ(), 45, 0.5, 0.7, 0.5, 0.08);
            p.getServerWorld().spawnParticles(ParticleTypes.CLOUD, m.getX(), m.getY() + 1, m.getZ(), 18, 0.4, 0.5, 0.4, 0.06);
            p.getServerWorld().playSound(null, m.getBlockPos(), SoundEvents.ENTITY_GENERIC_EXPLODE,
                    SoundCategory.PLAYERS, 0.65f, 1.7f);
        } else {
            // o dano vem ANTES do movimento: o empurrão dele anulava o puxão
            if (e.poder == 2 && (m instanceof Monster || Pvp.alvo(p, m))) m.damage(p.getDamageSources().playerAttack(p), Pvp.dano(m, 6 * forca)); // bicho manso não se fere
            e.alvo = m;
            e.acao = 30;
            e.chute = e.poder == 4;
            e.forca = forca;
            if (e.chute) e.voo = 0; // sem dano de queda
        }
        return true;
    }

    /** Um tick do puxão (o alvo vem) ou do chute (você vai). */
    private static void mover(ServerPlayerEntity p, Estado e) {
        LivingEntity m = e.alvo;
        e.acao--;
        if (!p.isAlive() || !m.isAlive() || m.getWorld() != p.getWorld()) {
            e.acao = 0;
            return;
        }
        Vec3d caminho = e.chute ? m.getPos().subtract(p.getPos()) : p.getPos().subtract(m.getPos());
        double dist = caminho.length();
        if (dist < 2.5) {
            e.acao = 0;
            if (e.chute) {
                m.damage(p.getDamageSources().playerAttack(p), Pvp.dano(m, 16 * e.forca));
                m.takeKnockback(1.5 * e.forca, p.getX() - m.getX(), p.getZ() - m.getZ());
                p.setVelocity(0, 0.4, 0);
                p.velocityModified = true;
                p.getServerWorld().spawnParticles(ParticleTypes.EXPLOSION, m.getX(), m.getY() + 1, m.getZ(), 1, 0, 0, 0, 0);
                p.getServerWorld().playSound(null, p.getBlockPos(), SoundEvents.ENTITY_PLAYER_ATTACK_CRIT,
                        SoundCategory.PLAYERS, 1f, 0.8f);
            } else {
                m.setVelocity(Vec3d.ZERO);
                m.velocityModified = true;
                m.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 20, 6), p);
            }
            return;
        }
        Entity movido = e.chute ? p : m;
        movido.setVelocity(caminho.normalize().multiply(Math.min(1.6, dist * 0.4)).add(0, 0.15, 0));
        movido.velocityModified = true;
        movido.fallDistance = 0;
        if (e.acao % 3 == 0) linha(p, m.getPos().add(0, m.getHeight() / 2, 0));
    }

    private static boolean explosao(ServerPlayerEntity p, float forca) {
        var perto = p.getServerWorld().getEntitiesByClass(LivingEntity.class, p.getBoundingBox().expand(8 * forca, 4, 8 * forca),
                x -> x.isAlive() && (x instanceof Monster || Pvp.alvo(p, x)));
        for (LivingEntity m : perto) {
            linha(p, m.getPos().add(0, m.getHeight() / 2, 0));
            prender(p, m, forca);
        }
        return !perto.isEmpty();
    }

    private static void prender(ServerPlayerEntity p, LivingEntity alvo, float forca) {
        if (alvo instanceof Monster || Pvp.alvo(p, alvo)) alvo.damage(p.getDamageSources().playerAttack(p), Pvp.dano(alvo, 5 * forca));
        boolean jogador = alvo instanceof net.minecraft.entity.player.PlayerEntity; // preso por menos tempo, ainda anda
        int duracao = (int) ((jogador ? 30 : 120) * forca);
        alvo.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, duracao, jogador ? 3 : 6), p);
        if (!jogador) alvo.addStatusEffect(new StatusEffectInstance(StatusEffects.WEAKNESS, duracao, 1), p);
        alvo.setVelocity(0, Math.min(0, alvo.getVelocity().y), 0);
        alvo.velocityModified = true;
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
            if (e.acao > 0) {
                if (usa) mover(p, e);
                else e.acao = 0;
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
