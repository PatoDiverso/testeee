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
        UUID magneto; // quem está ajudando com o Domínio Magnético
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
                && p.getWorld().getRegistryKey() == World.OVERWORLD && Incursao.podeEmpurrar();
    }

    private static void comecar(MinecraftServer server, ServerPlayerEntity p) {
        if (usando.containsKey(p.getUuid())) return;
        if (Incursao.jaSegurou && Incursao.podeEmpurrar()) {
            if (AneisPoderes.equipado(p))
                p.sendMessage(Text.literal("§7Os Dez Anéis já seguraram esta incursão."), true);
            return;
        }
        if (!pode(p) || !Incursao.podeSegurarComAneis()) {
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
        Incursao.jaSegurou = true;
        sincronizarEstado(server, p.getUuid(), true, 0);
        som(p, net.minecraft.sound.SoundEvent.of(new Identifier("incursao", "aneis_segurar")), 1f);
    }

    /** Há alguém segurando a incursão com os anéis agora? */
    static boolean alguemSegurando() {
        return !usando.isEmpty();
    }

    /** Liga o efeito magnético em quem está segurando. */
    static void ajudaMagnetica(MinecraftServer server, UUID magneto) {
        usando.forEach((id, uso) -> {
            uso.magneto = magneto;
            sincronizarEstado(server, id, true, uso.tempo);
        });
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
        double giro = t * (0.25 + t / 450.0);

        // Partículas discretas nas mãos (o efeito principal agora é o VFX 3D cósmico do cliente).
        if (t % 3 == 0) {
            for (int lado = -1; lado <= 1; lado += 2) {
                double bx = p.getX() + Math.cos(frente) * 0.45 * lado;
                double bz = p.getZ() + Math.sin(frente) * 0.45 * lado;
                double a = giro + lado * 1.2;
                mundo.spawnParticles(OURO, bx + Math.cos(a) * 0.18, p.getY() + 0.9 + Math.sin(a) * 0.08,
                        bz + Math.sin(a) * 0.18, 1, 0, 0, 0, 0);
            }
        }

        // Destaque sutil no ponto em que os anéis convergem no céu.
        if (t % 6 == 0) {
            double altura = p.getY() + 34 + Math.sin(t * 0.035) * 2.0;
            mundo.spawnParticles(ParticleTypes.END_ROD, p.getX(), altura, p.getZ(), 2, 0.4, 0.3, 0.4, 0.01);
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
        Uso uso = usando.get(id);
        UUID magneto = uso == null ? null : uso.magneto;
        for (ServerPlayerEntity alvo : server.getPlayerManager().getPlayerList()) {
            net.minecraft.network.PacketByteBuf buf = net.fabricmc.fabric.api.networking.v1.PacketByteBufs.create();
            buf.writeUuid(id);
            buf.writeBoolean(ativo);
            buf.writeInt(tempo);
            buf.writeBoolean(magneto != null);
            if (magneto != null) buf.writeUuid(magneto);
            ServerPlayNetworking.send(alvo, SEGURAR_ESTADO, buf);
        }
    }

    private static void som(ServerPlayerEntity p, net.minecraft.sound.SoundEvent som, float tom) {
        p.getServerWorld().playSound(null, p.getX(), p.getY(), p.getZ(), som, SoundCategory.PLAYERS, 1.5f, tom);
    }
}
