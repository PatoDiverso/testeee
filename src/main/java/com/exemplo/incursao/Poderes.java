package com.exemplo.incursao;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LightningEntity;
import net.minecraft.entity.LivingEntity;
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
import net.minecraft.world.RaycastContext;
import net.minecraft.world.World;
import net.minecraft.util.math.Vec3d;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Poderes do Machado da Bifrost. */
final class Poderes {
    // ordem: 0 raio, 1 salto, 2 feixe, 3 tempestade, 4 bifrost, 5 arremesso. Recarga em segundos (o feixe usa energia).
    private static final int[] RECARGA = {3, 6, 0, 60, 5, 2};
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

    static void esquecer() {
        PRONTO.clear();
        ESTADOS.clear();
        VOOS.clear();
    }

    static void registrar() {
        ServerTickEvents.END_SERVER_TICK.register(Poderes::tick);
        // 10+ escolhe o poder, 1 segurando o botão do feixe, 5 Árvore da Vida, 6 mundo normal
        ServerPlayNetworking.registerGlobalReceiver(new Identifier("incursao", "poder"), (server, p, handler, buf, sender) -> {
            int n = buf.readInt();
            server.execute(() -> {
                if (!p.isAlive() || p.isSpectator() || !segura(p)) return;
                Estado e = estado(p);
                if (n >= 10 && n < 10 + RECARGA.length) e.poder = n - 10;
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
        if (e.poder == 5 && VOOS.containsKey(p.getUuid())) return; // o machado ainda não voltou
        if (!pronto(p, e.poder)) return;
        ServerWorld w = (ServerWorld) p.getWorld();
        switch (e.poder) {
            case 0 -> raio(p, w, gastarCarga(e));
            case 1 -> salto(p, gastarCarga(e));
            case 3 -> tempestade(p, w, gastarCarga(e));
            case 5 -> lancar(p, w, gastarCarga(e));
            default -> piscar(p, w);
        }
    }

    private static boolean segura(ServerPlayerEntity p) {
        return p.getMainHandStack().isOf(Viagem.machado) || p.getOffHandStack().isOf(Viagem.machado);
    }

    private static void tick(MinecraftServer server) {
        int agora = server.getTicks();
        VOOS.entrySet().removeIf(v -> {
            ServerPlayerEntity dono = server.getPlayerManager().getPlayer(v.getKey());
            return dono == null || !dono.isAlive() || dono.getWorld() != v.getValue().w || voar(dono, v.getValue());
        });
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

    private static final Map<UUID, Voo> VOOS = new HashMap<>();
    private static final int QUIQUES_MAX = 6;

    /** Machado arremessado. É só uma projeção: o item continua no inventário, então nunca se perde. */
    private static final class Voo {
        final ServerWorld w;
        final Vec3d dir;
        final float forca;
        final Set<UUID> atingidos = new HashSet<>();
        Vec3d pos;
        LivingEntity alvo;
        int ticks, quiques;
        boolean voltando;

        Voo(ServerWorld w, Vec3d pos, Vec3d dir, float forca) {
            this.w = w;
            this.pos = pos;
            this.dir = dir;
            this.forca = forca;
        }
    }

    private static void lancar(ServerPlayerEntity p, ServerWorld w, float forca) {
        VOOS.put(p.getUuid(), new Voo(w, p.getEyePos(), p.getRotationVector(), forca));
        som(p, SoundEvents.ITEM_TRIDENT_THROW);
    }

    private static boolean livre(ServerPlayerEntity p, ServerWorld w, Vec3d de, Vec3d ate) {
        return w.raycast(new RaycastContext(de, ate, RaycastContext.ShapeType.COLLIDER,
                RaycastContext.FluidHandling.NONE, p)).getType() == HitResult.Type.MISS;
    }

    /** O mob visível mais perto que ainda não foi atingido, ou null. */
    private static LivingEntity proximo(ServerPlayerEntity p, Voo v, Vec3d de) {
        LivingEntity melhor = null;
        for (LivingEntity m : mobs(p, v.w, new Box(de, de).expand(14, 8, 14)))
            if (!v.atingidos.contains(m.getUuid()) && livre(p, v.w, de, m.getBoundingBox().getCenter())
                    && (melhor == null || m.squaredDistanceTo(de) < melhor.squaredDistanceTo(de))) melhor = m;
        return melhor;
    }

    /** Um tick de voo. @return true quando o machado chega de volta. */
    private static boolean voar(ServerPlayerEntity p, Voo v) {
        if (++v.ticks > 200) return true;
        if (v.alvo != null && !v.alvo.isAlive()) v.alvo = proximo(p, v, v.pos);
        if (v.alvo == null && v.ticks >= 14) v.voltando = true;
        Vec3d passo = v.voltando ? p.getEyePos().subtract(v.pos)
                : v.alvo != null ? v.alvo.getBoundingBox().getCenter().subtract(v.pos) : v.dir;
        // voltando, não passa do dono
        Vec3d prox = v.pos.add(passo.normalize().multiply(v.voltando ? Math.min(1.8, passo.length()) : 1.6));
        if (!v.voltando && !livre(p, v.w, v.pos, prox)) { // bateu na parede
            v.voltando = true;
            v.alvo = null;
            return false;
        }
        for (LivingEntity m : mobs(p, v.w, new Box(v.pos, prox).expand(1.5))) {
            Box caixa = m.getBoundingBox().expand(0.7);
            if (!(caixa.contains(v.pos) || caixa.raycast(v.pos, prox).isPresent()) || !v.atingidos.add(m.getUuid()))
                continue;
            ferir(p, m, 12 * v.forca);
            Vec3d centro = m.getBoundingBox().getCenter();
            particulas(v.w, ParticleTypes.ELECTRIC_SPARK, centro, 6, 0.4);
            for (int i = 0; i < 2; i++) // raios no impacto
                arco(v.w, centro, centro.add(Math.cos(i * Math.PI) * 1.2, v.w.random.nextDouble() * 1.6 - 0.8, Math.sin(i * Math.PI) * 1.2),
                        cor(v.forca), 3);
            v.w.playSound(null, m.getBlockPos(), SoundEvents.ITEM_TRIDENT_HIT, SoundCategory.PLAYERS, 1f, 1f);
            if (v.forca > 1.5f && !v.voltando) { // carregado: quica para o próximo
                prox = m.getBoundingBox().getCenter();
                v.alvo = ++v.quiques < QUIQUES_MAX ? proximo(p, v, prox) : null;
                if (v.alvo == null) v.voltando = true;
                else arco(v.w, prox, v.alvo.getBoundingBox().getCenter(), cor(v.forca), 3);
                break;
            }
        }
        v.pos = prox;
        for (ServerPlayerEntity perto : PlayerLookup.around(v.w, v.pos, 128)) {
            PacketByteBuf buf = PacketByteBufs.create();
            buf.writeUuid(p.getUuid());
            buf.writeDouble(v.pos.x);
            buf.writeDouble(v.pos.y);
            buf.writeDouble(v.pos.z);
            ServerPlayNetworking.send(perto, new Identifier("incursao", "machado_voo"), buf);
        }
        return v.voltando && v.pos.squaredDistanceTo(p.getEyePos()) < 2.25;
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

    private static List<LivingEntity> mobs(ServerPlayerEntity p, ServerWorld w, Box area) {
        return w.getEntitiesByClass(LivingEntity.class, area, e -> e.isAlive() && (e instanceof net.minecraft.entity.mob.MobEntity || Pvp.alvo(p, e)));
    }

    private static void ferir(ServerPlayerEntity p, LivingEntity e, float dano) {
        e.damage(p.getDamageSources().playerAttack(p), Pvp.dano(e, dano));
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
        for (LivingEntity e : mobs(p, w, new Box(alvo, alvo).expand(3 * forca))) ferir(p, e, 14 * forca);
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
        for (LivingEntity e : mobs(p, w, p.getBoundingBox().expand(6, 3, 6))) {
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
                atingidos.addAll(mobs(p, w, new Box(v, v).expand(1)));
            }
            for (LivingEntity alvo : atingidos) ferir(p, alvo, 5 * forca);
            som(p, SoundEvents.ENTITY_LIGHTNING_BOLT_IMPACT);
        }
    }

    private static void tempestade(ServerPlayerEntity p, ServerWorld w, float forca) {
        for (LivingEntity e : mobs(p, w, p.getBoundingBox().expand(16, 8, 16))) {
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
