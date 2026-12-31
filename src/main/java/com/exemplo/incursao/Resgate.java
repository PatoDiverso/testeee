package com.exemplo.incursao;

import java.util.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.Vec3d;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.text.Text;
import net.minecraft.entity.effect.*;
import static com.exemplo.incursao.Socorro.Etapa.*;

final class Resgate {
    static final String BUSCANDO = "incursao_socorro";
    private static final String PASSAGEIRO = "incursao_em_dobra";
    private static final Map<UUID, Resgate> ativos = new HashMap<>();
    private final Socorro curso;
    private NaveVoadora nave;

    private Resgate(ServerPlayerEntity p) { curso = new Socorro(p.getY()); }
    static void limpar() { ativos.clear(); }
    static boolean reservada(UUID id) {
        for (Resgate r : ativos.values())
            if (r.nave != null && id.equals(r.nave.getUuid())) return true;
        return false;
    }
    private void soltar() {
        if (nave != null && !nave.isRemoved() && !nave.hasPassengers()) nave.discard();
        nave = null;
    }
    static void preparar(ServerPlayerEntity p) {
        var veiculo = p.getVehicle();
        p.stopRiding();
        NaveVoadora.cancelarEspera(p.getUuid());
        if (veiculo instanceof NaveVoadora n && !n.hasPassengers()) n.discard();
        Resgate antigo = ativos.remove(p.getUuid());
        if (antigo != null) antigo.soltar();
        p.removeScoreboardTag(PASSAGEIRO);
    }
    static void iniciar(ServerPlayerEntity p) {
        ativos.put(p.getUuid(), new Resgate(p));
        p.fallDistance = 0;
    }
    static void tick(MinecraftServer s) {
        ServerWorld e = s.getWorld(Cosmos.ESPACO);
        if (e == null) return;
        for (UUID id : List.copyOf(ativos.keySet())) {
            var p = s.getPlayerManager().getPlayer(id);
            if (p == null || p.getWorld() != e || !p.isAlive() || p.isSpectator() || Lua.noSolo(p.getX())) {
                ativos.remove(id).soltar();
                if (p != null) {
                    p.removeScoreboardTag(PASSAGEIRO);
                    if (p.isAlive()) p.removeScoreboardTag(Viagem.NO_ESPACO);
                }
            }
        }
        for (var p : List.copyOf(e.getPlayers())) {
            UUID id = p.getUuid();
            if (!p.isAlive() || p.isSpectator() || Lua.noSolo(p.getX()) || NaveVoadora.embarquePendente(id)) continue;
            Resgate r = ativos.get(id);
            if (r == null) {
                if (p.getVehicle() != null && !p.getCommandTags().contains(PASSAGEIRO)) {
                    if (p.getVehicle() instanceof NaveVoadora) p.removeScoreboardTag(Viagem.NO_ESPACO);
                    continue;
                }
                r = new Resgate(p);
                if (p.getVehicle() instanceof NaveVoadora n) {
                    r.nave = n;
                    r.curso.entrar(DOBRA);
                }
                ativos.put(id,r);
            }
            if (r.avancar(s,e,p)) {
                ativos.remove(id);
                p.removeScoreboardTag(PASSAGEIRO);
                p.removeScoreboardTag(Viagem.NO_ESPACO);
                r.soltar();
            }
        }
    }

    // Não gravar NoGravity no jogador. A correção acaba assim que ele sai do resgate.
    private void flutuar(ServerPlayerEntity p) {
        p.fallDistance = 0;
        if (Math.abs(p.getY()-curso.altura) > 0.65)
            p.requestTeleport(p.getX(),curso.altura,p.getZ());
        // Pulso curto de descida para evitar voo contínuo em servidores de sobrevivência.
        double vy = curso.tempo % 24 == 12 ? -0.09 : curso.corrigir(p.getY());
        p.setVelocity(0,vy,0);
        p.velocityModified = true;
        if (curso.tempo % 10 == 0) {
            p.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOW_FALLING,30,0,false,false));
            p.addStatusEffect(new StatusEffectInstance(StatusEffects.RESISTANCE,30,4,false,false));
        }
    }

    private boolean avancar(MinecraftServer s, ServerWorld e, ServerPlayerEntity p) {
        if (curso.etapa == DOBRA || curso.etapa == PORTAL) {
            if (!(p.getVehicle() instanceof NaveVoadora atual)) {
                soltar();
                p.removeScoreboardTag(PASSAGEIRO);
                iniciar(p);
                return false;
            }
            nave = atual;
            if (!curso.venceu()) {
                if (curso.tempo % 3 == 0)
                    e.spawnParticles(curso.etapa == PORTAL ? ParticleTypes.REVERSE_PORTAL : ParticleTypes.END_ROD,
                        p.getX(),p.getY()+1,p.getZ(),12,2,1,2,0.18);
                return false;
            }
            if (Incursao.aguardaImpacto()) {
                if (curso.tempo % 20 == 0) p.sendMessage(Text.literal("§bAguardando a onda de choque passar..."),true);
                return false;
            }
            if (Incursao.semCasa() && !Incursao.moraNaOutra() && Battleworld.existe(s)) {
                nave.removeScoreboardTag(BUSCANDO);
                nave.setVelocity(Vec3d.ZERO);
                p.sendMessage(Text.literal("§bVocê está no comando. §fUse V quando o Battleworld terminar de se formar."),false);
                return true;
            }
            if (Incursao.semCasa() && !Incursao.moraNaOutra()) {
                if (curso.etapa == DOBRA) {
                    curso.entrar(PORTAL);
                    NaveVoadora.transferir(p,e,Cosmos.FENDA.add(0,0,900));
                    p.sendMessage(Text.literal("§dPortal encontrado. Atravessando..."),false);
                    return false;
                }
                if (s.getWorld(Cosmos.NOVA) == null) return false;
                Incursao.acharTerra(s);
            }
            boolean nova = Incursao.novaTerra();
            ServerWorld destino = nova ? s.getWorld(Cosmos.NOVA) : e;
            if (destino == null) return false;
            Vec3d chegada = nova ? new Vec3d(4.5,180,0.5)
                : Cosmos.orbita(Incursao.moraNaOutra() ? Cosmos.outra(1f) : Cosmos.CASA);
            NaveVoadora.transferir(p,destino,chegada);
            p.sendMessage(Text.literal(nova ? "§aNova Terra alcançada!" : "§aDobra concluída. Você está em órbita."),false);
            return true;
        }
        if (p.getVehicle() != null) return true;
        flutuar(p);
        boolean limite = curso.venceu();
        if (curso.etapa == SINAL) {
            if (!limite) return false;
            nave = NaveVoadora.TIPO.create(e);
            if (nave == null) { curso.tempo = 40; return false; }
            double ang = Math.toRadians(p.getYaw());
            Vec3d origem = p.getPos().add(-36*Math.sin(ang),3,36*Math.cos(ang));
            nave.refreshPositionAndAngles(origem.x,origem.y,origem.z,p.getYaw()+180,0);
            nave.addCommandTag(BUSCANDO);
            nave.setNoGravity(true);
            if (!e.spawnEntity(nave)) { nave = null; curso.tempo = 40; return false; }
            curso.entrar(BUSCA);
            p.sendMessage(Text.literal("§bSinal recebido. Nave a caminho!"),false);
            return false;
        }
        if (nave == null || nave.isRemoved() || nave.hasPassengers()) {
            soltar();
            curso.entrar(SINAL);
            curso.tempo = 40;
            return false;
        }
        Vec3d delta = p.getPos().subtract(nave.getPos());
        double dist = delta.length();
        if (dist <= 2.5 || limite) {
            if (limite) nave.refreshPositionAndAngles(p.getX(),p.getY(),p.getZ(),p.getYaw(),0);
            if (!p.startRiding(nave,true)) {
                soltar();
                curso.entrar(SINAL);
                return false;
            }
            p.addCommandTag(PASSAGEIRO);
            curso.entrar(DOBRA);
            p.sendMessage(Text.literal("§aResgate concluído. Preparando dobra..."),false);
            return false;
        }
        Vec3d pos = nave.getPos().add(delta.normalize().multiply(curso.passo(dist)));
        nave.refreshPositionAndAngles(pos.x,pos.y,pos.z,(float)Math.toDegrees(Math.atan2(-delta.x,delta.z)),0);
        nave.setVelocity(Vec3d.ZERO);
        e.spawnParticles(ParticleTypes.SOUL_FIRE_FLAME,pos.x,pos.y,pos.z,5,0.35,0.35,0.35,0.04);
        return false;
    }
}
