package com.exemplo.incursao;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LightningEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.Monster;
import net.minecraft.particle.ParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.particle.DustParticleEffect;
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
import org.joml.Vector3f;
import net.minecraft.util.math.Vec3d;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Poderes do Machado da Bifrost. */
final class Poderes {
    // recarga em segundos: raio, salto, rajada, tempestade, teleporte
    private static final int[] RECARGA = {3, 6, 5, 60, 5};
    private static final Map<UUID, long[]> PRONTO = new HashMap<>();

    private static final int CARGA_MAX = 60; // 3 segundos segurando shift
    private static final Map<UUID, int[]> CARGA = new HashMap<>(); // {carga, último tick agachado}
    private static final Map<UUID, float[]> SALTO = new HashMap<>(); // {ticks no ar, multiplicador}

    static void registrar() {
        ServerTickEvents.END_SERVER_TICK.register(Poderes::tick);
        ServerPlayNetworking.registerGlobalReceiver(new Identifier("incursao", "poder"), (server, p, handler, buf, sender) -> {
            int n = buf.readInt();
            server.execute(() -> usar(p, n));
        });
    }

    private static void usar(ServerPlayerEntity p, int n) {
        // 0-3 ataques, 4 pulo curto, 5 Árvore da Vida, 6 mundo normal
        if (n < 0 || n > 6 || !p.isAlive() || p.isSpectator() || !segura(p)) return;
        int r = Math.min(n, 4); // os três teleportes dividem a recarga
        long agora = System.currentTimeMillis();
        long[] pronto = PRONTO.computeIfAbsent(p.getUuid(), k -> new long[RECARGA.length]);
        if (agora < pronto[r]) {
            p.sendMessage(Text.literal("§7Recarregando: " + ((pronto[r] - agora) / 1000 + 1) + "s"), true);
            return;
        }
        pronto[r] = agora + RECARGA[r] * 1000L;
        ServerWorld w = (ServerWorld) p.getWorld();
        float forca = 1;
        if (n < 4) { // ataques gastam a carga: até o dobro de dano
            int[] c = CARGA.remove(p.getUuid());
            if (c != null) forca += c[0] / (float) CARGA_MAX;
        }
        switch (n) {
            case 0 -> raio(p, w, forca);
            case 1 -> salto(p, forca);
            case 2 -> rajada(p, w, forca);
            case 3 -> tempestade(p, w, forca);
            case 4 -> piscar(p, w);
            default -> {
                if (w.getRegistryKey().equals(World.OVERWORLD) == (n == 5)) Viagem.viajar(p);
                else p.sendMessage(Text.literal("§7A Bifrost não leva até lá daqui."), true);
            }
        }
    }

    private static boolean segura(ServerPlayerEntity p) {
        return p.getMainHandStack().isOf(Viagem.machado) || p.getOffHandStack().isOf(Viagem.machado);
    }

    private static void tick(MinecraftServer server) {
        int agora = server.getTicks();
        for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) {
            UUID id = p.getUuid();
            ServerWorld w = (ServerWorld) p.getWorld();
            int[] c = CARGA.get(id);
            if (p.isSneaking() && p.isAlive() && segura(p)) {
                if (c == null) CARGA.put(id, c = new int[2]);
                c[0] = Math.min(CARGA_MAX, c[0] + 1);
                c[1] = agora;
                if (agora % 4 == 0) {
                    int barras = c[0] * 10 / CARGA_MAX;
                    p.sendMessage(Text.literal("§bCarga " + "■".repeat(barras) + "§8" + "■".repeat(10 - barras)), true);
                    particulas(w, ParticleTypes.ELECTRIC_SPARK, p.getPos().add(0, 1, 0), 2 + barras, 0.5);
                }
            } else if (c != null && Math.abs(agora - c[1]) > 200) CARGA.remove(id); // a carga dura 10s

            float[] s = SALTO.get(id);
            if (s == null) continue;
            s[0]++;
            p.fallDistance = 0;
            if (!p.isAlive() || s[0] > 100) SALTO.remove(id);
            else if (s[0] > 5 && p.isOnGround()) {
                SALTO.remove(id);
                impacto(p, w, s[1]);
            } else if (s[0] == 12) { // mergulha de volta
                p.setVelocity(p.getVelocity().x, -1.6, p.getVelocity().z);
                p.velocityModified = true;
            }
        }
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

    /** Linha quebrada de faíscas entre dois pontos. Azul; roxa quando carregada. */
    private static void arco(ServerWorld w, Vec3d de, Vec3d ate, boolean carregado) {
        DustParticleEffect cor = new DustParticleEffect(
                carregado ? new Vector3f(0.65f, 0.2f, 1f) : new Vector3f(0.3f, 0.55f, 1f), 1f);
        int trechos = (int) Math.ceil(de.distanceTo(ate) / 2) + 1;
        Vec3d antes = de;
        for (int i = 1; i <= trechos; i++) {
            Vec3d ponto = de.lerp(ate, i / (double) trechos);
            if (i < trechos) ponto = ponto.add(w.random.nextDouble() - 0.5, w.random.nextDouble() - 0.5,
                    w.random.nextDouble() - 0.5);
            for (double f = 0; f < 1; f += 0.15) particulas(w, cor, antes.lerp(ponto, f), 1, 0.03);
            particulas(w, ParticleTypes.ELECTRIC_SPARK, ponto, 3, 0.2);
            antes = ponto;
        }
    }

    private static void raio(ServerPlayerEntity p, ServerWorld w, float forca) {
        Vec3d alvo = p.raycast(40, 0, false).getPos();
        relampago(w, alvo);
        for (LivingEntity e : monstros(w, new Box(alvo, alvo).expand(3 * forca))) ferir(p, e, 14 * forca);
    }

    private static void salto(ServerPlayerEntity p, float forca) {
        Vec3d olhar = p.getRotationVector();
        p.setVelocity(olhar.x * 0.9, 1.0, olhar.z * 0.9);
        p.velocityModified = true;
        SALTO.put(p.getUuid(), new float[]{0, forca});
    }

    private static void impacto(ServerPlayerEntity p, ServerWorld w, float forca) {
        relampago(w, p.getPos());
        particulas(w, ParticleTypes.EXPLOSION, p.getPos().add(0, 0.5, 0), 12, 3);
        som(p, SoundEvents.ENTITY_GENERIC_EXPLODE);
        for (int i = 0; i < 8; i++) {
            double g = i * Math.PI / 4;
            arco(w, p.getPos().add(0, 0.2, 0), p.getPos().add(Math.cos(g) * 6, 0.2, Math.sin(g) * 6), forca > 1.5f);
        }
        for (LivingEntity e : monstros(w, p.getBoundingBox().expand(6, 3, 6))) {
            ferir(p, e, (e.squaredDistanceTo(p) <= 6.25 ? 18 : 8) * forca); // acerto em cheio até 2,5 blocos
            e.takeKnockback(1.8, p.getX() - e.getX(), p.getZ() - e.getZ());
        }
    }

    private static void rajada(ServerPlayerEntity p, ServerWorld w, float forca) {
        Vec3d olho = p.getEyePos(), olhar = p.getRotationVector();
        double alcance = olho.distanceTo(p.raycast(20, 0, false).getPos()); // para na parede
        java.util.Set<LivingEntity> atingidos = new java.util.HashSet<>();
        for (double d = 1; d <= alcance; d++) {
            Vec3d v = olho.add(olhar.multiply(d));
            atingidos.addAll(monstros(w, new Box(v, v).expand(1)));
        }
        Vec3d inicio = olho.add(olhar).add(0, -0.3, 0), fim = olho.add(olhar.multiply(alcance));
        for (int i = 0; i < 3; i++) arco(w, inicio, fim, forca > 1.5f);
        for (LivingEntity e : atingidos) ferir(p, e, 10 * forca);
        som(p, SoundEvents.ITEM_TRIDENT_THUNDER);
    }

    private static void tempestade(ServerPlayerEntity p, ServerWorld w, float forca) {
        for (LivingEntity e : monstros(w, p.getBoundingBox().expand(16, 8, 16))) {
            relampago(w, e.getPos());
            arco(w, p.getEyePos(), e.getPos().add(0, 1, 0), forca > 1.5f);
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
            PRONTO.get(p.getUuid())[4] = 0;
            return;
        }
        float[][] cores = {{1, 0.1f, 0.1f}, {1, 0.55f, 0}, {1, 1, 0.1f}, {0.1f, 1, 0.2f}, {0.1f, 0.8f, 1}, {0.7f, 0.2f, 1}};
        Vec3d origem = p.getPos().add(0, 0.2, 0);
        for (int i = 0; i < cores.length; i++) {
            DustParticleEffect cor = new DustParticleEffect(new Vector3f(cores[i][0], cores[i][1], cores[i][2]), 1.2f);
            for (double f = 0; f <= 1; f += 0.03)
                particulas(w, cor, origem.lerp(destino, f).add(0, i * 0.18, 0), 1, 0.05);
        }
        p.teleport(w, destino.x, destino.y, destino.z, p.getYaw(), p.getPitch());
        p.fallDistance = 0;
        som(p, SoundEvents.ENTITY_ENDERMAN_TELEPORT);
    }
}
