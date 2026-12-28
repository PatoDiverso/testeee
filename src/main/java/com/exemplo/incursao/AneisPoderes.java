package com.exemplo.incursao;

import dev.emi.trinkets.api.TrinketItem;
import dev.emi.trinkets.api.TrinketsApi;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.mob.Monster;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemGroups;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.particle.ParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.IntPredicate;

/** Dez Anéis: acessório (Trinkets) com cinco habilidades, a ultimate e o "segurar a incursão". */
public final class AneisPoderes {
    public static final Identifier PODER = new Identifier("incursao", "aneis_poder");
    public static final Identifier ESTADO = new Identifier("incursao", "aneis_estado");
    public static final Item DEZ_ANEIS = new TrinketItem(new Item.Settings().maxCount(1));
    private static final int[] RECARGA = {120, 160, 500, 300, 360, 1800}; // em ticks
    // o poder 6 (segurar a incursão) é o último da barra; a recarga dele fica em Aneis
    private static final int SEGURAR = RECARGA.length, CARGA_MAX = 60;
    private static final Map<UUID, Estado> estados = new HashMap<>();

    private static final class Estado {
        int poder, carga, agachado;
    }

    private record Acao(ServerPlayerEntity p, IntPredicate passo, int[] t) {}

    private static final List<Acao> acoes = new ArrayList<>();
    private static final Map<UUID, int[]> livre = new HashMap<>();
    // Modelos 3D reais do item Dez Anéis, sincronizados pelo próprio ItemEntity.
    private static final Map<UUID, List<ItemEntity>> modelosAtaque = new HashMap<>();

    static void registrar() {
        Registry.register(Registries.ITEM, new Identifier("incursao", "dez_aneis"), DEZ_ANEIS);
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.TOOLS).register(g -> g.add(DEZ_ANEIS));
        // 10+ escolhe o poder, 1 usa o escolhido
        ServerPlayNetworking.registerGlobalReceiver(PODER, (server, player, handler, buf, sender) -> {
            int n = buf.readInt();
            server.execute(() -> {
                if (!player.isAlive() || player.isSpectator() || !equipado(player)) return;
                Estado e = estados.computeIfAbsent(player.getUuid(), k -> new Estado());
                if (n >= 10 && n <= 10 + SEGURAR) e.poder = n - 10;
                else if (n == 1 && e.poder != SEGURAR) usar(player, e);
            });
        });
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            acoes.removeIf(a -> {
                boolean terminou = !a.p.isAlive() || a.p.isRemoved() || a.passo.test(a.t[0]++);
                if (terminou) limparModelos(a.p);
                return terminou;
            });
            atualizar(server);
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            acoes.clear();
            for (List<ItemEntity> lista : modelosAtaque.values()) for (ItemEntity item : lista) item.discard();
            modelosAtaque.clear();
            livre.clear();
            estados.clear();
        });
    }

    public static boolean equipado(PlayerEntity p) {
        return TrinketsApi.getTrinketComponent(p).map(c -> c.isEquipped(DEZ_ANEIS)).orElse(false);
    }

    /** Carga do shift e envio do estado para a barra. */
    private static void atualizar(MinecraftServer server) {
        int agora = server.getTicks();
        for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) {
            if (!equipado(p)) continue;
            Estado e = estados.computeIfAbsent(p.getUuid(), k -> new Estado());
            if (p.isSneaking()) {
                e.carga = Math.min(CARGA_MAX, e.carga + 1);
                e.agachado = agora;
            } else if (Math.abs(agora - e.agachado) > 200) e.carga = 0; // a carga dura 10s

            if (agora % 2 != 0) continue;
            PacketByteBuf buf = PacketByteBufs.create();
            buf.writeInt(e.poder);
            buf.writeInt(e.carga * 100 / CARGA_MAX);
            int[] quando = livre.get(p.getUuid());
            for (int i = 0; i < RECARGA.length; i++)
                buf.writeInt(quando == null ? 0 : (Math.max(0, quando[i] - agora) + 19) / 20);
            buf.writeInt(Aneis.falta(server, p.getUuid()));
            ServerPlayNetworking.send(p, ESTADO, buf);
        }
    }

    private static void usar(ServerPlayerEntity p, Estado e) {
        int id = e.poder;
        if (acoes.stream().anyMatch(a -> a.p == p)) return; // uma habilidade por vez
        int agora = p.getServer().getTicks();
        int[] quando = livre.computeIfAbsent(p.getUuid(), k -> new int[RECARGA.length]);
        if (quando[id] > agora) {
            p.sendMessage(Text.literal("§7Recarregando: " + ((quando[id] - agora) / 20 + 1) + " s"), true);
            return;
        }
        quando[id] = agora + RECARGA[id];
        float forca = 1 + e.carga / (float) CARGA_MAX; // shift carregado: até o dobro do dano
        e.carga = 0;
        IntPredicate passo = switch (id) {
            case 0 -> rajada(p, forca);
            case 1 -> punho(p, forca);
            case 2 -> escudo(p, forca);
            case 3 -> danca(p, forca);
            case 4 -> dragao(p, forca);
            default -> ultimate(p, forca);
        };
        som(p, SoundEvents.BLOCK_BEACON_ACTIVATE, 1.6f);
        acoes.add(new Acao(p, passo, new int[1]));
    }

    // 1: até cinco anéis perseguem os inimigos e voltam
    private static IntPredicate rajada(ServerPlayerEntity p, float forca) {
        List<LivingEntity> alvos = inimigos(p, 24);
        Vec3d[] pos = new Vec3d[5];
        boolean[] voltando = new boolean[5], fim = new boolean[5];
        Vec3d olhar = p.getRotationVector();
        for (int i = 0; i < 5; i++) pos[i] = p.getEyePos();
        som(p, SoundEvents.ITEM_TRIDENT_THROW, 1.3f);
        return t -> {
            boolean acabou = true;
            for (int i = 0; i < 5; i++) {
                if (fim[i]) continue;
                acabou = false;
                LivingEntity alvo = alvos.isEmpty() ? null : alvos.get(i % alvos.size());
                if (alvo != null && (!alvo.isAlive() || alvo.getWorld() != p.getWorld())) alvo = null;
                Vec3d destino = voltando[i] ? p.getEyePos()
                        : alvo != null ? alvo.getBoundingBox().getCenter() : p.getEyePos().add(olhar.multiply(20));
                Vec3d d = destino.subtract(pos[i]);
                if (d.length() < 1.6) {
                    if (voltando[i]) {
                        fim[i] = true;
                        som(p, SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME, 1.5f);
                    } else {
                        if (alvo != null) ferir(p, alvo, 6f * forca, 0.4);
                        anel(p, pos[i], 0.8, ParticleTypes.CRIT);
                        voltando[i] = true;
                    }
                    continue;
                }
                // curva aberta na ida, cada anel para um lado
                double curva = voltando[i] || t > 10 ? 0 : (i - 2) * 0.35 * (1 - t / 10.0);
                pos[i] = pos[i].add(d.normalize().multiply(1.4)).add(-olhar.z * curva, 0, olhar.x * curva);
                modelo3D(p, pos[i], i);
                anel(p, pos[i], 0.35, Aneis.OURO);
                ponto(p, pos[i], Aneis.CIANO, 3, 0.1);
            }
            return acabou || t > 100;
        };
    }

    // 2: carrega 0,6 s e soca com explosão de energia
    private static IntPredicate punho(ServerPlayerEntity p, float forca) {
        return t -> {
            Vec3d mao = p.getEyePos().add(p.getRotationVector().multiply(0.8)).add(0, -0.4, 0);
            if (t < 12) {
                for (int i = 0; i < 5; i++) {
                    double a = t * 0.18 + i * Math.PI * 2 / 5;
                    modelo3D(p, mao.add(Math.cos(a) * 0.48, Math.sin(a) * 0.22, Math.sin(a) * 0.48), i);
                }
                anel(p, mao, 1.2 - t * 0.08, Aneis.OURO);
                return false;
            }
            Vec3d alvo = p.getEyePos().add(p.getRotationVector().multiply(3));
            p.addVelocity(p.getRotationVector().x * 0.8, 0.1, p.getRotationVector().z * 0.8);
            p.velocityModified = true;
            for (LivingEntity e : inimigos(p, 8))
                if (e.getBoundingBox().getCenter().distanceTo(alvo) < 3.5) ferir(p, e, 14f * forca, 1.8);
            for (double r = 1; r <= 3; r++) anel(p, alvo, r, r % 2 == 0 ? Aneis.OURO : Aneis.CIANO);
            ponto(p, alvo, ParticleTypes.FLASH, 1, 0);
            som(p, SoundEvents.ENTITY_GENERIC_EXPLODE, 1.2f);
            return true;
        };
    }

    // 3: 8 s de resistência; cada golpe recebido solta uma onda
    private static IntPredicate escudo(ServerPlayerEntity p, float forca) {
        p.addStatusEffect(new StatusEffectInstance(StatusEffects.RESISTANCE, 160, 2, false, false));
        return t -> {
            for (int i = 0; i < 3; i++) {
                double y = 0.3 + ((t * 0.08 + i * 0.66) % 2);
                Vec3d centro = p.getPos().add(0, y, 0);
                modelo3D(p, centro.add(1.0, 0, 0), i);
                anel(p, centro, 1.3, i == 1 ? Aneis.CIANO : Aneis.OURO);
            }
            if (p.hurtTime == 9) {
                for (LivingEntity e : inimigos(p, 5)) ferir(p, e, 3f * forca, 1.2);
                anel(p, p.getPos().add(0, 1, 0), 3, ParticleTypes.END_ROD);
                som(p, SoundEvents.ITEM_SHIELD_BLOCK, 0.8f);
            }
            return t >= 160;
        };
    }

    // 4: 3 s girando, depois explode
    private static IntPredicate danca(ServerPlayerEntity p, float forca) {
        return t -> {
            Vec3d c = p.getPos().add(0, 1, 0);
            for (int i = 0; i < 10; i++) {
                double a = t * 0.5 + i * Math.PI / 5, r = 2.5 + Math.sin(t * 0.3 + i);
                Vec3d q = c.add(Math.cos(a) * r, Math.sin(a * 2) * 0.5, Math.sin(a) * r);
                modelo3D(p, q, i);
                ponto(p, q, i % 2 == 0 ? Aneis.OURO : Aneis.CIANO, 3, 0.1);
                if (i % 2 == 0) anel(p, q, 0.32, Aneis.OURO);
            }
            if (t % 10 == 0) {
                for (LivingEntity e : inimigos(p, 4)) ferir(p, e, 4f * forca, 0.3);
                som(p, SoundEvents.ENTITY_PLAYER_ATTACK_SWEEP, 1.2f);
            }
            if (t < 60) return false;
            explodir(p, c, 6, 8f * forca, 1.5);
            return true;
        };
    }

    // 5: alinha os anéis e sobe uma coluna de energia
    private static IntPredicate dragao(ServerPlayerEntity p, float forca) {
        return t -> {
            Vec3d base = p.getPos();
            if (t < 20) {
                for (int i = 0; i < 5; i++) {
                    Vec3d q = base.add(0, i * 0.5 * t / 20.0, 0);
                    modelo3D(p, q, i);
                    anel(p, q, 1.8 - t * 0.05, Aneis.OURO);
                }
                return false;
            }
            int h = t - 20;
            if (h == 0) {
                for (LivingEntity e : inimigos(p, 6)) {
                    ferir(p, e, 10f * forca, 0);
                    e.addVelocity(0, 1.4, 0);
                    e.velocityModified = true;
                }
                som(p, SoundEvents.ENTITY_ENDER_DRAGON_GROWL, 1.4f);
            }
            modelo3D(p, base.add(0, h, 0), 0);
            modelo3D(p, base.add(0, h + 0.5, 0), 1);
            anel(p, base.add(0, h, 0), 2, Aneis.CIANO);
            anel(p, base.add(0, h + 0.5, 0), 1, Aneis.OURO);
            if (h < 14) return false;
            explodir(p, base.add(0, 14, 0), 5, 0f, 0);
            return true;
        };
    }

    // ultimate: órbita, espiral em forma de dragão, onda de choque e retorno
    private static IntPredicate ultimate(ServerPlayerEntity p, float forca) {
        p.addStatusEffect(new StatusEffectInstance(StatusEffects.RESISTANCE, 140, 3, false, false));
        return t -> {
            Vec3d c = p.getPos().add(0, 1, 0);
            if (t < 60) { // carga: anéis se afastam e o céu brilha
                for (int i = 0; i < 10; i++) {
                    double a = t * (0.1 + t / 300.0) + i * Math.PI / 5, r = 0.5 + t / 15.0;
                    Vec3d q = c.add(Math.cos(a) * r, 0, Math.sin(a) * r);
                    modelo3D(p, q, i);
                    anel(p, q, 0.4, Aneis.OURO);
                }
                ponto(p, c.add(0, 2, 0), Aneis.CIANO, 30, 4);
                if (t % 10 == 0) som(p, SoundEvents.BLOCK_BEACON_AMBIENT, 0.6f + t / 40f);
                return false;
            }
            if (t < 100) { // o Grande Dragão sobe em espiral
                for (int k = 0; k < 10; k++) {
                    double s = (t - 60) - k * 0.6, a = s * 0.45, r = 3 + s * 0.12;
                    Vec3d segmento = c.add(Math.cos(a) * r, s * 0.35, Math.sin(a) * r);
                    ponto(p, segmento, k < 2 ? Aneis.OURO : Aneis.CIANO,
                            k < 2 ? 20 : 6, k < 2 ? 0.5 : 0.2);
                    if (k < 5) modelo3D(p, segmento, k);
                    if (k < 2) anel(p, segmento, 0.42, Aneis.OURO);
                }
                if (t == 60) som(p, SoundEvents.ENTITY_ENDER_DRAGON_GROWL, 0.8f);
                return false;
            }
            if (t == 100) {
                explodir(p, c, 16, 30f * forca, 2.5);
                som(p, SoundEvents.ENTITY_LIGHTNING_BOLT_THUNDER, 0.8f);
            }
            if (t <= 112) anel(p, c, (t - 99) * 1.3, ParticleTypes.END_ROD);
            else for (int i = 0; i < 10; i++) { // retorno lento
                double a = i * Math.PI / 5 + t * 0.2, r = Math.max(0.4, 6 - (t - 112) * 0.2);
                Vec3d q = c.add(Math.cos(a) * r, 0, Math.sin(a) * r);
                modelo3D(p, q, i);
                ponto(p, q, Aneis.OURO, 2, 0.05);
            }
            return t >= 140;
        };
    }

    private static void explodir(ServerPlayerEntity p, Vec3d c, double raio, float dano, double forca) {
        if (dano > 0) for (LivingEntity e : inimigos(p, raio)) ferir(p, e, dano, forca);
        for (double r = 1.5; r <= Math.min(raio, 8); r += 1.5) anel(p, c, r, r % 3 == 0 ? Aneis.OURO : Aneis.CIANO);
        ponto(p, c, ParticleTypes.EXPLOSION_EMITTER, 1, 0);
        ponto(p, c, ParticleTypes.FLASH, 1, 0);
        som(p, SoundEvents.ENTITY_GENERIC_EXPLODE, 0.7f);
    }

    /** Só monstros e quem está atacando o jogador: poupa aldeões, pets e outros jogadores. */
    private static List<LivingEntity> inimigos(ServerPlayerEntity p, double raio) {
        return p.getServerWorld().getEntitiesByClass(LivingEntity.class, p.getBoundingBox().expand(raio),
                e -> e.isAlive() && (e instanceof Monster || e instanceof MobEntity m && m.getTarget() == p));
    }

    private static void ferir(ServerPlayerEntity p, LivingEntity e, float dano, double forca) {
        e.damage(p.getServerWorld().getDamageSources().playerAttack(p), dano);
        if (forca > 0) {
            e.takeKnockback(forca, p.getX() - e.getX(), p.getZ() - e.getZ());
            e.velocityModified = true;
        }
    }

    /** Cria ou reposiciona um ItemEntity usando o modelo 3D real do item dez_aneis. */
    private static void modelo3D(ServerPlayerEntity p, Vec3d pos, int indice) {
        List<ItemEntity> lista = modelosAtaque.computeIfAbsent(p.getUuid(), k -> new ArrayList<>());
        while (lista.size() <= indice) {
            ItemEntity item = new ItemEntity(p.getWorld(), pos.x, pos.y, pos.z, new net.minecraft.item.ItemStack(DEZ_ANEIS));
            item.setNoGravity(true);
            item.setPickupDelay(32767);
            item.setVelocity(0, 0, 0);
            p.getWorld().spawnEntity(item);
            lista.add(item);
        }
        ItemEntity item = lista.get(indice);
        if (item.isRemoved() || item.getWorld() != p.getWorld()) {
            item.discard();
            item = new ItemEntity(p.getWorld(), pos.x, pos.y, pos.z, new net.minecraft.item.ItemStack(DEZ_ANEIS));
            item.setNoGravity(true);
            item.setPickupDelay(32767);
            item.setVelocity(0, 0, 0);
            p.getWorld().spawnEntity(item);
            lista.set(indice, item);
        }
        item.setPosition(pos.x, pos.y, pos.z);
        item.setVelocity(0, 0, 0);
    }

    private static void limparModelos(ServerPlayerEntity p) {
        List<ItemEntity> lista = modelosAtaque.remove(p.getUuid());
        if (lista != null) for (ItemEntity item : lista) if (!item.isRemoved()) item.discard();
    }

    /**
     * Desenha a silhueta quadrada do Dez Anéis com partículas nos quatro lados.
     * O formato substitui os antigos círculos durante todos os ataques, mantendo
     * o efeito no servidor e sem depender de renderização exclusiva do cliente.
     */
    private static void anel(ServerPlayerEntity p, Vec3d c, double raio, ParticleEffect tipo) {
        double r = Math.max(0.12, raio);
        int segmentos = Math.max(8, Math.min(32, (int) Math.ceil(r * 8)));
        for (int lado = 0; lado < 4; lado++) {
            for (int i = 0; i <= segmentos; i++) {
                double f = (double) i / segmentos;
                double x;
                double z;
                switch (lado) {
                    case 0 -> { x = -r + 2 * r * f; z = -r; }
                    case 1 -> { x = r; z = -r + 2 * r * f; }
                    case 2 -> { x = r - 2 * r * f; z = r; }
                    default -> { x = -r; z = r - 2 * r * f; }
                }
                Vec3d ponto = c.add(x, 0, z);
                ponto(p, ponto, tipo, 1, 0);
                // brilho branco-amarelado sobre cada vértice deixa o contorno legível à distância
                if (tipo == Aneis.OURO) ponto(p, ponto, ParticleTypes.END_ROD, 1, 0);
            }
        }
        // Um segundo contorno discreto dá profundidade ao símbolo quadrado.
        if (r >= 1.0) {
            double interno = r * 0.78;
            for (int canto = 0; canto < 4; canto++) {
                double x = (canto == 0 || canto == 3) ? -interno : interno;
                double z = (canto < 2) ? -interno : interno;
                ponto(p, c.add(x, 0.035, z), tipo, 2, 0.015);
            }
        }
    }

    private static void ponto(ServerPlayerEntity p, Vec3d q, ParticleEffect tipo, int n, double espalha) {
        p.getServerWorld().spawnParticles(tipo, q.x, q.y, q.z, n, espalha, espalha, espalha, 0);
    }

    private static void som(ServerPlayerEntity p, SoundEvent som, float tom) {
        p.getServerWorld().playSound(null, p.getX(), p.getY(), p.getZ(), som, SoundCategory.PLAYERS, 1.2f, tom);
    }
}
