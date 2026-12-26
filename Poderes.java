package com.exemplo.incursao;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LightningEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.Monster;
import net.minecraft.particle.ParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.world.World;
import net.minecraft.util.math.Vec3d;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Poderes do Machado da Bifrost. */
final class Poderes {
    // ordem: 0 raio, 1 salto, 2 feixe, 3 tempestade, 4 bifrost. Recarga em segundos (o feixe usa energia).
    private static final int[] RECARGA = {3, 6, 0, 60, 5};
    private static final Map<UUID, long[]> PRONTO = new HashMap<>();
    private static final int CARGA_MAX = 60, ENERGIA_MAX = 100;
    private static final Map<UUID, Estado> ESTADOS = new HashMap<>();

    private static final class Estado {
        int poder, carga, agachado, energia = ENERGIA_MAX, feixe = -100;
        float forcaFeixe = 1;
        float[] salto; // {ticks no ar, multiplicador}
    }

    private static Estado estado(ServerPlayerEntity p) {
        return ESTADOS.computeIfAbsent(p.getUuid(), k -> new Estado());
    }

    static void registrar() {
        ServerTickEvents.END_SERVER_TICK.register(Poderes::tick);
        // 0 troca de poder, 1 segurando o botão do feixe, 5 Árvore da Vida, 6 mundo normal
        ServerPlayNetworking.registerGlobalReceiver(new Identifier("incursao", "poder"), (server, p, handler, buf, sender) -> {
            int n = buf.readInt();
            server.execute(() -> {
                if (!p.isAlive() || p.isSpectator() || !segura(p)) return;
                Estado e = estado(p);
                if (n == 0) e.poder = (e.poder + 1) % 5;
                else if (n == 1 && e.poder == 2) e.feixe = -1; // o tick anota o momento
                else if ((n == 5 || n == 6) && pronto(p, 4)) {
                    if (p.getWorld().getRegistryKey().equals(World.OVERWORLD) == (n == 5)) Viagem.viajar(p);
                    else p.sendMessage(Text.literal("§7A Bifrost não leva até lá daqui."), true);
                }
            });
        });
    }

    /** Se a recarga acabou, começa outra e devolve true. */
    private static boolean pronto(ServerPlayerEntity p, int n) {
        long agora = System.currentTimeMillis();
        long[] quando = PRONTO.computeIfAbsent(p.getUuid(), k -> new long[RECARGA.length]);
        if (agora < quando[n]) return false;
        quando[n] = agora + RECARGA[n] * 1000L;
        return true;
    }

    private static float gastarCarga(Estado e) {
        float forca = 1 + e.carga / (float) CARGA_MAX;
        e.carga = 0;
        return forca;
    }

    /** Botão direito com o machado. */
    static void usar(ServerPlayerEntity p) {
        Estado e = estado(p);
        if (p.isSpectator() || e.poder == 2) return; // o feixe é segurado, ver tick
        if (e.poder == 4 && p.isSneaking()) {
            ServerPlayNetworking.send(p, new Identifier("incursao", "destinos"), PacketByteBufs.create());
            return;
        }
        if (!pronto(p, e.poder)) return;
        ServerWorld w = (ServerWorld) p.getWorld();
        switch (e.poder) {
            case 0 -> raio(p, w, gastarCarga(e));
            case 1 -> salto(p, gastarCarga(e));
            case 3 -> tempestade(p, w, gastarCarga(e));
            default -> piscar(p, w);
        }
    }

    private static boolean segura(ServerPlayerEntity p) {
        return p.getMainHandStack().isOf(Viagem.machado) || p.getOffHandStack().isOf(Viagem.machado);
    }

    private static void tick(MinecraftServer server) {
        int agora = server.getTicks();
        for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) {
            Estado e = ESTADOS.get(p.getUuid());
            if (e == null) {
                if (!segura(p)) continue;
                e = estado(p);
            }
            ServerWorld w = (ServerWorld) p.getWorld();
            boolean vivo = p.isAlive() && !p.isSpectator(), naMao = vivo && segura(p);

            if (naMao && p.isSneaking() && e.poder != 4) {
                e.carga = Math.min(CARGA_MAX, e.carga + 1);
                e.agachado = agora;
                if (agora % 3 == 0) { // faíscas em volta do corpo
                    Vec3d a = p.getPos().add(w.random.nextDouble() - 0.5, w.random.nextDouble() * 2,
                            w.random.nextDouble() - 0.5);
                    arco(w, a, a.add(0, 0.8, 0), cor(1 + e.carga / (float) CARGA_MAX), 3);
                }
            } else if (Math.abs(agora - e.agachado) > 200) e.carga = 0; // a carga dura 10s

            if (e.feixe == -1) e.feixe = agora;
            if (naMao && e.poder == 2 && Math.abs(agora - e.feixe) <= 3 && e.energia > 0) {
                if (e.carga > 0) e.forcaFeixe = gastarCarga(e);
                e.energia--;
                feixe(p, w, e.forcaFeixe, agora);
            } else if (Math.abs(agora - e.feixe) > 3) {
                e.forcaFeixe = 1;
                if (agora % 2 == 0) e.energia = Math.min(ENERGIA_MAX, e.energia + 1);
            }

            if (e.salto != null) {
                e.salto[0]++;
                p.fallDistance = 0;
                if (!vivo || e.salto[0] > 100) e.salto = null;
                else if (e.salto[0] > 5 && (p.isOnGround() || p.isTouchingWater())) {
                    impacto(p, w, e.salto[1]);
                    e.salto = null;
                } else if (e.salto[0] == 12) { // mergulha de volta
                    p.setVelocity(p.getVelocity().x, -1.6, p.getVelocity().z);
                    p.velocityModified = true;
                }
            }

            if (naMao && agora % 2 == 0) enviarEstado(p, e);
        }
    }

    private static void enviarEstado(ServerPlayerEntity p, Estado e) {
        PacketByteBuf buf = PacketByteBufs.create();
        buf.writeInt(e.poder);
        buf.writeInt(e.carga * 100 / CARGA_MAX);
        buf.writeInt(e.energia * 100 / ENERGIA_MAX);
        long[] quando = PRONTO.get(p.getUuid());
        for (int i = 0; i < RECARGA.length; i++)
            buf.writeInt(quando == null ? 0 : (int) Math.max(0, (quando[i] - System.currentTimeMillis() + 999) / 1000));
        ServerPlayNetworking.send(p, new Identifier("incursao", "estado"), buf);
    }

    private static List<LivingEntity> monstros(ServerWorld w, Box area) {
        return w.getEntitiesByClass(LivingEntity.class, area, e -> e instanceof Monster && e.isAlive());
    }

    private static void ferir(ServerPlayerEntity p, LivingEntity e, float dano) {
        e.damage(p.getDamageSources().playerAttack(p), dano);
    }

    private static void som(ServerPlayerEntity p, SoundEvent s) {
        p.getWorld().playSound(null, p.getBlockPos(), s, SoundCategory.PLAYERS, 1f, 1f);
    }

    private static void particulas(ServerWorld w, ParticleEffect tipo, Vec3d v, int qtd, double espalha) {
        w.spawnParticles(tipo, v.x, v.y, v.z, qtd, espalha, espalha, espalha, 0.05);
    }

    /** Relâmpago só visual: não põe fogo nem fere o dono; o dano é aplicado à parte. */
    private static void relampago(ServerWorld w, Vec3d v) {
        LightningEntity l = EntityType.LIGHTNING_BOLT.create(w);
        if (l == null) return;
        l.refreshPositionAfterTeleport(v);
        l.setCosmetic(true);
        w.spawnEntity(l);
    }

    private static int cor(float forca) {
        return forca > 1.5f ? 0xA040FF : 0x3C78FF; // roxo quando carregado
    }

    /** Pede aos clientes por perto que desenhem um raio entre dois pontos. */
    private static void arco(ServerWorld w, Vec3d de, Vec3d ate, int cor, int duracao) {
        for (ServerPlayerEntity p : PlayerLookup.around(w, de, 128)) {
            PacketByteBuf buf = PacketByteBufs.create();
            buf.writeDouble(de.x);
            buf.writeDouble(de.y);
            buf.writeDouble(de.z);
            buf.writeDouble(ate.x);
            buf.writeDouble(ate.y);
            buf.writeDouble(ate.z);
            buf.writeInt(cor);
            buf.writeInt(duracao);
            ServerPlayNetworking.send(p, new Identifier("incursao", "arco"), buf);
        }
    }

    private static void raio(ServerPlayerEntity p, ServerWorld w, float forca) {
        Vec3d alvo = p.raycast(40, 0, false).getPos();
        relampago(w, alvo);
        arco(w, alvo.add(0, 30, 0), alvo, cor(forca), 8);
        arco(w, p.getEyePos().add(p.getRotationVector()).add(0, -0.3, 0), alvo, cor(forca), 6);
        for (LivingEntity e : monstros(w, new Box(alvo, alvo).expand(3 * forca))) ferir(p, e, 14 * forca);
    }

    private static void salto(ServerPlayerEntity p, float forca) {
        Vec3d olhar = p.getRotationVector();
        p.setVelocity(olhar.x * 0.9, 1.0, olhar.z * 0.9);
        p.velocityModified = true;
        estado(p).salto = new float[]{0, forca};
    }

    private static void impacto(ServerPlayerEntity p, ServerWorld w, float forca) {
        relampago(w, p.getPos());
        particulas(w, ParticleTypes.EXPLOSION, p.getPos().add(0, 0.5, 0), 12, 3);
        som(p, SoundEvents.ENTITY_GENERIC_EXPLODE);
        for (int i = 0; i < 8; i++) {
            double g = i * Math.PI / 4;
            arco(w, p.getPos().add(0, 0.3, 0), p.getPos().add(Math.cos(g) * 6, 0.3, Math.sin(g) * 6), cor(forca), 10);
        }
        for (LivingEntity e : monstros(w, p.getBoundingBox().expand(6, 3, 6))) {
            ferir(p, e, (e.squaredDistanceTo(p) <= 6.25 ? 18 : 8) * forca); // acerto em cheio até 2,5 blocos
            e.takeKnockback(1.8, p.getX() - e.getX(), p.getZ() - e.getZ());
        }
    }

    /** Um tick de feixe: desenha a cada 2 ticks e fere a cada 10. */
    private static void feixe(ServerPlayerEntity p, ServerWorld w, float forca, int agora) {
        Vec3d olho = p.getEyePos(), olhar = p.getRotationVector();
        double alcance = olho.distanceTo(p.raycast(20, 0, false).getPos()); // para na parede
        Vec3d fim = olho.add(olhar.multiply(alcance));
        if (agora % 2 == 0) {
            Vec3d inicio = olho.add(olhar).add(0, -0.35, 0);
            for (int i = 0; i < 3; i++) arco(w, inicio, fim, cor(forca), 3);
            particulas(w, ParticleTypes.ELECTRIC_SPARK, fim, 6, 0.3);
        }
        if (agora % 10 == 0) {
            java.util.Set<LivingEntity> atingidos = new java.util.HashSet<>();
            for (double d = 1; d <= alcance; d++) {
                Vec3d v = olho.add(olhar.multiply(d));
                atingidos.addAll(monstros(w, new Box(v, v).expand(1)));
            }
            for (LivingEntity alvo : atingidos) ferir(p, alvo, 5 * forca);
            som(p, SoundEvents.ENTITY_LIGHTNING_BOLT_IMPACT);
        }
    }

    private static void tempestade(ServerPlayerEntity p, ServerWorld w, float forca) {
        for (LivingEntity e : monstros(w, p.getBoundingBox().expand(16, 8, 16))) {
            relampago(w, e.getPos());
            arco(w, e.getPos().add(0, 30, 0), e.getPos(), cor(forca), 12);
            arco(w, p.getEyePos(), e.getPos().add(0, 1, 0), cor(forca), 12);
            ferir(p, e, 30 * forca);
        }
        particulas(w, ParticleTypes.ELECTRIC_SPARK, p.getPos().add(0, 1, 0), 200, 4);
        som(p, SoundEvents.ITEM_TRIDENT_THUNDER);
    }

    /** Teleporte curto para onde o jogador olha, com rastro arco-íris. */
    private static void piscar(ServerPlayerEntity p, ServerWorld w) {
        HitResult mira = p.raycast(48, 0, false);
        Vec3d destino = mira.getPos();
        if (mira instanceof BlockHitResult b && mira.getType() == HitResult.Type.BLOCK) {
            BlockPos livre = b.getBlockPos().offset(b.getSide());
            destino = Vec3d.ofBottomCenter(livre);
        }
        if (!w.isSpaceEmpty(p, p.getBoundingBox().offset(destino.subtract(p.getPos())))) {
            p.sendMessage(Text.literal("§7Não há espaço ali."), true);
            PRONTO.get(p.getUuid())[4] = 0; // não gasta a recarga
            return;
        }
        int[] cores = {0xFF2020, 0xFF9000, 0xFFFF20, 0x20FF40, 0x20C0FF, 0xB030FF};
        Vec3d origem = p.getPos().add(0, 0.2, 0);
        for (int i = 0; i < cores.length; i++)
            arco(w, origem.add(0, i * 0.25, 0), destino.add(0, i * 0.25, 0), cores[i], 15);
        p.teleport(w, destino.x, destino.y, destino.z, p.getYaw(), p.getPitch());
        p.fallDistance = 0;
        som(p, SoundEvents.ENTITY_ENDERMAN_TELEPORT);
    }
}
