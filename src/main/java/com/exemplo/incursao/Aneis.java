package com.exemplo.incursao;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.entity.boss.BossBar;
import net.minecraft.entity.boss.ServerBossBar;
import net.minecraft.particle.DustParticleEffect;
import net.minecraft.particle.ParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.world.World;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Dez Anéis: segurar a incursão. */
public final class Aneis {
    public static final Identifier SEGURAR = new Identifier("incursao", "segurar");
    public static final Identifier SEGURAR_ESTADO = new Identifier("incursao", "segurar_estado");
    private static final int MAXIMO = 200, RECARGA = 1200; // 10 s segurando, 60 s de recarga
    static final DustParticleEffect OURO = new DustParticleEffect(new Vector3f(1f, 0.72f, 0.08f), 1.5f);
    static final DustParticleEffect CIANO = new DustParticleEffect(new Vector3f(0.2f, 0.9f, 1f), 1.5f);

    private static final class Uso {
        int tempo;
        final ServerBossBar barra = new ServerBossBar(Text.literal("Dez Anéis"), BossBar.Color.BLUE, BossBar.Style.PROGRESS);
    }

    private static final Map<UUID, Uso> usando = new HashMap<>();
    private static final Map<UUID, Integer> recarga = new HashMap<>(); // tick do servidor em que libera

    static void registrar() {
        ServerPlayNetworking.registerGlobalReceiver(SEGURAR, (server, player, handler, buf, sender) -> {
            boolean apertou = buf.readBoolean();
            server.execute(() -> { if (apertou) comecar(server, player); else soltar(server, player); });
        });
        ServerTickEvents.END_SERVER_TICK.register(Aneis::tick);
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            usando.clear();
            recarga.clear();
        });
    }

    private static boolean pode(ServerPlayerEntity p) {
        return p.isAlive() && !p.isSpectator() && AneisPoderes.equipado(p)
                && p.getWorld().getRegistryKey() == World.OVERWORLD && Incursao.podeSegurarComAneis();
    }

    private static void comecar(MinecraftServer server, ServerPlayerEntity p) {
        if (usando.containsKey(p.getUuid())) return;
        if (!pode(p)) {
            if (AneisPoderes.equipado(p)) {
                int restantes = Incursao.ticksAteImpacto();
                if (restantes > 20 * 60) {
                    int segundos = (restantes + 19) / 20;
                    p.sendMessage(Text.literal("§7Os Dez Anéis só respondem no último minuto! Faltam "
                            + (segundos / 60) + " min " + (segundos % 60) + " s para a colisão."), true);
                } else {
                    p.sendMessage(Text.literal("§7Não há incursão ativa para segurar."), true);
                }
            }
            return;
        }
        int falta = falta(server, p.getUuid());
        if (falta > 0) {
            p.sendMessage(Text.literal("§7Os anéis recarregam em " + falta + " s"), true);
            return;
        }
        Uso uso = new Uso();
        uso.barra.addPlayer(p);
        usando.put(p.getUuid(), uso);
        sincronizarEstado(server, p.getUuid(), true, 0);
        som(p, SoundEvents.BLOCK_BEACON_ACTIVATE, 1.4f);
    }

    /** Segundos até poder segurar a incursão de novo. */
    static int falta(MinecraftServer server, UUID id) {
        return (Math.max(0, recarga.getOrDefault(id, 0) - server.getTicks()) + 19) / 20;
    }

    private static void tick(MinecraftServer server) {
        boolean segurando = false, forte = false;
        for (UUID id : usando.keySet().toArray(new UUID[0])) {
            ServerPlayerEntity p = server.getPlayerManager().getPlayer(id);
            Uso uso = usando.get(id);
            if (p == null || !pode(p) || uso.tempo >= MAXIMO) {
                soltar(server, id, p);
                continue;
            }
            uso.tempo++;
            segurando = true;
            forte |= uso.tempo > 60;
            uso.barra.setPercent(1f - (float) uso.tempo / MAXIMO);
            // flutua levemente sustentando o impacto energético
            p.setVelocity(0, Math.min(0.03, p.getVelocity().y * 0.5), 0);
            p.velocityModified = true;
            if (uso.tempo % 10 == 0) sincronizarEstado(server, id, true, uso.tempo);
            efeitos(p, uso.tempo);
        }
        // cada tick somado ao total é um tick a menos de aproximação; vários jogadores não acumulam
        if (segurando && (forte || server.getTicks() % 2 == 0)) Incursao.atrasar(1);
    }

    private static void efeitos(ServerPlayerEntity p, int t) {
        ServerWorld mundo = p.getServerWorld();
        double frente = Math.toRadians(p.bodyYaw);
        double giro = t * (0.3 + t / 400.0);

        // Energia dourada concentrada nas duas mãos; os dez anéis ficam visíveis no céu.
        for (int lado = -1; lado <= 1; lado += 2) {
            double bx = p.getX() + Math.cos(frente) * 0.45 * lado;
            double bz = p.getZ() + Math.sin(frente) * 0.45 * lado;
            for (int i = 0; i < 8; i++) {
                double a = giro + i * Math.PI / 4;
                double y = p.getY() + 0.82 + Math.sin(a * 2) * 0.10;
                mundo.spawnParticles(OURO, bx + Math.cos(a) * 0.20, y, bz + Math.sin(a) * 0.20,
                        1, 0, 0, 0, 0);
            }
        }

        // EXATAMENTE DEZ anéis cósmicos cruzados no céu, não apenas três.
        // Cada aro tem seu próprio plano, inclinação, rotação e cor para continuar distinguível.
        if (t % 2 == 0) {
            double altura = p.getY() + 34 + Math.sin(t * 0.035) * 2.5;
            double raioBase = 9.0 + Math.min(8.0, t * 0.035);
            DustParticleEffect rosa = new DustParticleEffect(new Vector3f(1.0f, 0.34f, 0.58f), 1.8f);
            for (int aro = 0; aro < 10; aro++) {
                double phi = aro * Math.PI * 2.0 / 10.0 + giro * 0.12;
                double inclinacao = 0.28 + (aro % 5) * 0.19;
                double raio = raioBase * (0.78 + (aro % 3) * 0.10);
                double nx = Math.sin(inclinacao) * Math.cos(phi);
                double ny = Math.cos(inclinacao);
                double nz = Math.sin(inclinacao) * Math.sin(phi);
                // Vetores perpendiculares que definem o plano de cada círculo.
                double ux = -Math.sin(phi), uy = 0, uz = Math.cos(phi);
                double vx = ny * uz - nz * uy;
                double vy = nz * ux - nx * uz;
                double vz = nx * uy - ny * ux;
                double fase = t * (0.012 + aro * 0.0007);
                ParticleEffect cor = aro % 3 == 0 ? rosa : (aro % 2 == 0 ? OURO : CIANO);
                for (int i = 0; i < 40; i++) {
                    double a = i * Math.PI * 2.0 / 40.0 + fase;
                    double ca = Math.cos(a), sa = Math.sin(a);
                    double x = raio * (ux * ca + vx * sa);
                    double y = altura + raio * (uy * ca + vy * sa);
                    double z = raio * (uz * ca + vz * sa);
                    mundo.spawnParticles(cor, p.getX() + x, y, p.getZ() + z, 1, 0, 0, 0, 0);
                }
            }
            // Núcleo branco-azulado no ponto em que os dez anéis se cruzam.
            mundo.spawnParticles(ParticleTypes.END_ROD, p.getX(), altura, p.getZ(), 8, 0.35, 0.25, 0.35, 0.015);
        }

        // Coluna de energia em dupla hélice, ligando o jogador aos aros no céu.
        if (t % 2 == 0) {
            for (int h = 3; h < 35; h += 2) {
                double a = h * 0.48 - giro;
                double r = 0.35 + h * 0.025;
                for (int lado = -1; lado <= 1; lado += 2) {
                    mundo.spawnParticles(lado < 0 ? CIANO : OURO,
                            p.getX() + Math.cos(a) * r * lado, p.getY() + h,
                            p.getZ() + Math.sin(a) * r * lado, 1, 0, 0, 0, 0);
                }
            }
        }

        if (t % 20 == 0) {
            mundo.spawnParticles(ParticleTypes.SONIC_BOOM, p.getX(), p.getY() + 34, p.getZ(), 1, 0, 0, 0, 0);
            som(p, SoundEvents.BLOCK_BEACON_AMBIENT, 0.8f + t / 200f);
        }
    }

    private static void soltar(MinecraftServer server, ServerPlayerEntity p) {
        soltar(server, p.getUuid(), p);
    }

    private static void soltar(MinecraftServer server, UUID id, ServerPlayerEntity p) {
        Uso uso = usando.remove(id);
        if (uso == null) return;
        uso.barra.clearPlayers();
        sincronizarEstado(server, id, false, 0);
        recarga.put(id, server.getTicks() + RECARGA);
        if (p == null || !pode(p)) return;
        Incursao.atrasar(uso.tempo / 2); // descarga: até 5 s extras
        ServerWorld mundo = p.getServerWorld();
        for (int h = 2; h < 48; h += 4)
            mundo.spawnParticles(ParticleTypes.FLASH, p.getX(), p.getY() + h, p.getZ(), 1, 0, 0, 0, 0);
        for (int i = 0; i < 64; i++) {
            double a = i * Math.PI / 32;
            mundo.spawnParticles(ParticleTypes.END_ROD, p.getX(), p.getY() + 1, p.getZ(),
                    0, Math.cos(a), 0, Math.sin(a), 0.8);
        }
        som(p, SoundEvents.ENTITY_GENERIC_EXPLODE, 0.6f);
    }

    private static void sincronizarEstado(MinecraftServer server, UUID id, boolean ativo, int tempo) {
        for (ServerPlayerEntity alvo : server.getPlayerManager().getPlayerList()) {
            net.minecraft.network.PacketByteBuf buf = net.fabricmc.fabric.api.networking.v1.PacketByteBufs.create();
            buf.writeUuid(id);
            buf.writeBoolean(ativo);
            buf.writeInt(tempo);
            ServerPlayNetworking.send(alvo, SEGURAR_ESTADO, buf);
        }
    }

    private static void som(ServerPlayerEntity p, net.minecraft.sound.SoundEvent som, float tom) {
        p.getServerWorld().playSound(null, p.getX(), p.getY(), p.getZ(), som, SoundCategory.PLAYERS, 1.5f, tom);
    }
}
