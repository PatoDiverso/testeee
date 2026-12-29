package com.exemplo.incursao;

import dev.emi.trinkets.api.TrinketItem;
import dev.emi.trinkets.api.TrinketsApi;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LightningEntity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.mob.Monster;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.projectile.ProjectileEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemGroups;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.particle.DustParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.IntPredicate;

/**
 * Luvas do Magneto (Trinkets): manipulação de metais, campos magnéticos e Ultimate Domínio Magnético.
 * Habilidades:
 * 0 - Controle Magnético
 * 1 - Campo de Repulsão
 * 2 - Prisão Magnética
 * 3 - Chuva de Metal
 * 4 - Manipulação Gravitacional Magnética
 * 5 - Domínio Magnético (Ultimate)
 */
public final class MagnetoPoderes {
    public static final Identifier PODER = new Identifier("incursao", "magneto_poder");
    public static final Identifier ESTADO = new Identifier("incursao", "magneto_estado");
    public static final Identifier VFX = new Identifier("incursao", "magneto_vfx");
    public static final Item LUVAS_MAGNETO = new TrinketItem(new Item.Settings().maxCount(1));

    static final DustParticleEffect ROXO = new DustParticleEffect(new Vector3f(0.72f, 0.25f, 1.0f), 1.3f);
    static final DustParticleEffect AZUL = new DustParticleEffect(new Vector3f(0.28f, 0.72f, 1.0f), 1.3f);

    private static final int[] RECARGA = {100, 120, 200, 240, 360, 1500}; // ticks
    private static final int CARGA_MAX = 60;

    private static final class Estado {
        int poder, carga, agachado;
    }

    private record Acao(ServerPlayerEntity p, IntPredicate passo, int[] t, int tipo) {}

    private static final Map<UUID, Estado> estados = new HashMap<>();
    private static final Map<UUID, int[]> livre = new HashMap<>();
    private static final List<Acao> acoes = new ArrayList<>();
    private static final Set<UUID> disparar = new HashSet<>(); // apertou de novo no Controle Magnético

    static void registrar() {
        Registry.register(Registries.ITEM, new Identifier("incursao", "luvas_magneto"), LUVAS_MAGNETO);
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.TOOLS).register(g -> g.add(LUVAS_MAGNETO));

        ServerPlayNetworking.registerGlobalReceiver(PODER, (server, player, handler, buf, sender) -> {
            int n = buf.readInt();
            server.execute(() -> {
                if (!player.isAlive() || player.isSpectator() || !equipado(player)) return;
                Estado e = estados.computeIfAbsent(player.getUuid(), k -> new Estado());
                if (n >= 10 && n < 10 + RECARGA.length) e.poder = n - 10;
                else if (n == 1) usar(player, e);
            });
        });

        ServerTickEvents.END_SERVER_TICK.register(server -> {
            acoes.removeIf(a -> {
                boolean fim = !a.p.isAlive() || a.p.isRemoved() || a.passo.test(a.t[0]++);
                if (fim) enviarVfx(a.p, a.tipo, false);
                return fim;
            });
            atualizar(server);
        });

        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            acoes.clear();
            livre.clear();
            estados.clear();
        });
    }

    public static boolean equipado(PlayerEntity p) {
        return TrinketsApi.getTrinketComponent(p).map(c -> c.isEquipped(LUVAS_MAGNETO)).orElse(false);
    }

    private static void atualizar(MinecraftServer server) {
        int agora = server.getTicks();
        for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) {
            if (!equipado(p)) continue;
            Estado e = estados.computeIfAbsent(p.getUuid(), k -> new Estado());
            if (p.isSneaking()) {
                e.carga = Math.min(CARGA_MAX, e.carga + 1);
                e.agachado = agora;
            } else if (Math.abs(agora - e.agachado) > 200) e.carga = 0;

            // Efeito discreto permanente de energia magnética nas mãos enquanto equipado
            if (agora % 12 == 0) {
                double rad = Math.toRadians(p.bodyYaw);
                double lado = (agora % 24 == 0) ? 1 : -1;
                p.getServerWorld().spawnParticles(lado > 0 ? ROXO : AZUL,
                        p.getX() + Math.cos(rad) * 0.42 * lado,
                        p.getY() + 1.05,
                        p.getZ() + Math.sin(rad) * 0.42 * lado,
                        1, 0.08, 0.08, 0.08, 0.0);
            }

            if (agora % 2 != 0) continue;
            PacketByteBuf buf = PacketByteBufs.create();
            buf.writeInt(e.poder);
            buf.writeInt(e.carga * 100 / CARGA_MAX);
            int[] quando = livre.get(p.getUuid());
            for (int i = 0; i < RECARGA.length; i++)
                buf.writeInt(quando == null ? 0 : (Math.max(0, quando[i] - agora) + 19) / 20);
            ServerPlayNetworking.send(p, ESTADO, buf);
        }
    }

    private static void usar(ServerPlayerEntity p, Estado e) {
        int id = e.poder;
        for (Acao a : acoes) {
            if (a.p != p) continue;
            if (id == 0 && a.tipo == 0) disparar.add(p.getUuid());
            return;
        }
        int agora = p.getServer().getTicks();
        int[] quando = livre.computeIfAbsent(p.getUuid(), k -> new int[RECARGA.length]);
        if (quando[id] > agora) {
            p.sendMessage(Text.literal("§7Recarregando: " + ((quando[id] - agora) / 20 + 1) + " s"), true);
            return;
        }
        if (id == 2 && inimigos(p, 16).isEmpty()) { // não gasta a recarga sem alvo
            p.sendMessage(Text.literal("§7Nenhum inimigo por perto."), true);
            return;
        }
        quando[id] = agora + RECARGA[id];
        float forca = 1f + e.carga / (float) CARGA_MAX;
        e.carga = 0;
        IntPredicate passo = switch (id) {
            case 0 -> controleMagnetico(p, forca);
            case 1 -> campoRepulsao(p, forca);
            case 2 -> prisaoMagnetica(p, forca);
            case 3 -> chuvaDeMetal(p, forca);
            case 4 -> manipulacaoGravitacional(p, forca);
            default -> dominioMagnetico(p, forca);
        };
        som(p, SoundEvents.BLOCK_BEACON_ACTIVATE, 0.7f);
        enviarVfx(p, id, true);
        acoes.add(new Acao(p, passo, new int[1], id));
    }

    // 0: Controle Magnético — atrai e levita itens/projéteis e inimigos metálicos à frente do jogador
    private static IntPredicate controleMagnetico(ServerPlayerEntity p, float forca) {
        disparar.remove(p.getUuid());
        return t -> {
            boolean lancar = t == 55 || (t >= 5 && disparar.remove(p.getUuid()));
            Vec3d foco = p.getEyePos().add(p.getRotationVector().multiply(4.2));
            for (Entity e : p.getServerWorld().getEntitiesByClass(Entity.class, p.getBoundingBox().expand(15 * forca),
                    x -> agarravel(p, x))) {
                Vec3d dir = foco.subtract(e.getPos());
                if (dir.length() > 0.6) {
                    e.setVelocity(dir.normalize().multiply(Math.min(0.8, dir.length() * 0.2)));
                    e.velocityModified = true;
                    e.fallDistance = 0;
                }
            }
            if (t % 5 == 0) {
                p.getServerWorld().spawnParticles(t % 10 == 0 ? ROXO : AZUL, foco.x, foco.y, foco.z, 4, 0.6, 0.6, 0.6, 0);
            }
            if (lancar) {
                Vec3d chute = p.getRotationVector().multiply(2.5 * forca).add(0, 0.9, 0);
                for (Entity e : p.getServerWorld().getEntitiesByClass(Entity.class, p.getBoundingBox().expand(15),
                        x -> agarravel(p, x))) {
                    if (e.getPos().squaredDistanceTo(foco) < 16) {
                        // o dano vem antes: o recuo dele cortaria o arremesso pela metade
                        if (e instanceof LivingEntity l) ferir(p, l, 6f * forca, 0);
                        e.setVelocity(chute);
                        e.velocityModified = true;
                    }
                }
                som(p, SoundEvents.BLOCK_ANVIL_LAND, 0.65f);
            }
            return lancar;
        };
    }

    // 1: Campo de Repulsão — poderosa onda magnética circular que empurra inimigos e projéteis
    private static IntPredicate campoRepulsao(ServerPlayerEntity p, float forca) {
        return t -> {
            if (t == 4) {
                Vec3d c = p.getPos();
                double raio = 14.0 * forca;
                for (Entity e : p.getServerWorld().getEntitiesByClass(Entity.class, p.getBoundingBox().expand(raio),
                        x -> x != p && x.isAlive() && (x instanceof ProjectileEntity || x instanceof ItemEntity || ehInimigo(p, x)))) {
                    Vec3d fora = e.getPos().subtract(c);
                    if (fora.lengthSquared() < 1e-4) fora = p.getRotationVector();
                    fora = fora.normalize();
                    e.setVelocity(fora.x * 3.0 * forca, 0.55, fora.z * 3.0 * forca);
                    e.velocityModified = true;
                    if (e instanceof LivingEntity l && ehInimigo(p, l)) {
                        ferir(p, l, 8f * forca, 0);
                        relampago(p, l);
                    }
                }
                p.getServerWorld().spawnParticles(ParticleTypes.SONIC_BOOM, p.getX(), p.getY() + 1, p.getZ(), 1, 0, 0, 0, 0);
                som(p, SoundEvents.ENTITY_GENERIC_EXPLODE, 0.85f);
                som(p, SoundEvents.BLOCK_BEACON_DEACTIVATE, 1.3f);
            }
            if (t > 4) { // o campo continua ativo e devolve o que vier na sua direção
                for (ProjectileEntity tiro : p.getServerWorld().getEntitiesByClass(ProjectileEntity.class,
                        p.getBoundingBox().expand(6), x -> x.isAlive() && x.getOwner() != p)) {
                    Vec3d v = tiro.getVelocity();
                    if (v.dotProduct(tiro.getPos().subtract(p.getPos())) >= 0) continue;
                    tiro.setOwner(p);
                    tiro.setVelocity(v.multiply(-1.5));
                    tiro.velocityModified = true;
                    som(p, SoundEvents.ITEM_SHIELD_BLOCK, 1.5f);
                }
            }
            return t >= 60;
        };
    }

    // 2: Prisão Magnética — suspende até 3 inimigos no ar ligados às mãos do Magneto, depois explode em repulsão
    private static IntPredicate prisaoMagnetica(ServerPlayerEntity p, float forca) {
        List<LivingEntity> presos = inimigos(p, 16);
        presos.sort(Comparator.comparingDouble(p::squaredDistanceTo)); // os 3 mais próximos
        if (presos.size() > 6) presos = new ArrayList<>(presos.subList(0, 6));
        List<LivingEntity> alvos = presos;
        return t -> {
            Vec3d base = p.getEyePos().add(p.getRotationVector().multiply(4.5)).add(0, 1.2, 0);
            for (int i = 0; i < alvos.size(); i++) {
                LivingEntity e = alvos.get(i);
                if (!e.isAlive() || e.getWorld() != p.getWorld()) continue;
                Vec3d alvoPos = base.add((i - (alvos.size() - 1) / 2.0) * 1.8, Math.sin(t * 0.18 + i) * 0.35, 0);
                Vec3d dir = alvoPos.subtract(e.getPos());
                e.setVelocity(dir.multiply(0.32));
                e.velocityModified = true;
                e.fallDistance = 0;
                e.addStatusEffect(new StatusEffectInstance(StatusEffects.GLOWING, 10, 0, false, false));
                if (t % 12 == 0) ferir(p, e, 2f * forca, 0);
            }
            if (t == 65) {
                for (LivingEntity e : alvos) {
                    if (!e.isAlive()) continue;
                    Vec3d fora = e.getPos().subtract(p.getPos()).normalize();
                    e.setVelocity(fora.x * 2.1 * forca, 0.65, fora.z * 2.1 * forca);
                    e.velocityModified = true;
                    ferir(p, e, 10f * forca, 0);
                    relampago(p, e);
                }
                som(p, SoundEvents.ENTITY_GENERIC_EXPLODE, 1.0f);
            }
            return t >= 70 || alvos.isEmpty();
        };
    }

    // 3: Chuva de Metal — 4 saraivadas de ferro que caem sobre até 6 inimigos de uma vez
    private static IntPredicate chuvaDeMetal(ServerPlayerEntity p, float forca) {
        return t -> {
            if (t < 24) {
                if (t % 6 == 0) som(p, SoundEvents.BLOCK_IRON_DOOR_CLOSE, 0.7f + t * 0.03f);
                return false;
            }
            // intervalo de 12 ticks: maior que a invulnerabilidade, então todo golpe conta
            if (t <= 60 && (t - 24) % 12 == 0) {
                List<LivingEntity> alvos = inimigos(p, 22);
                alvos.sort(Comparator.comparingDouble(p::squaredDistanceTo));
                for (LivingEntity alvo : alvos.subList(0, Math.min(12, alvos.size()))) {
                    for (int i = 0; i < 6; i++) soltarBarra(p, alvo);
                    p.getServerWorld().spawnParticles(ParticleTypes.CRIT,
                            alvo.getX(), alvo.getY() + 1, alvo.getZ(), 8, 0.3, 0.3, 0.3, 0.15);
                    ferir(p, alvo, 7f * forca, 0);
                    if (t == 60) relampago(p, alvo);
                }
                som(p, SoundEvents.BLOCK_ANVIL_LAND, 1.4f);
            }
            return t >= 72;
        };
    }

    /** Barra de ferro só de enfeite: não pode ser pega e some em 1 s. */
    private static void soltarBarra(ServerPlayerEntity p, LivingEntity alvo) {
        ItemEntity barra = new ItemEntity(p.getServerWorld(),
                alvo.getX() + (p.getRandom().nextDouble() - 0.5) * 1.6,
                alvo.getY() + 3 + p.getRandom().nextDouble() * 2,
                alvo.getZ() + (p.getRandom().nextDouble() - 0.5) * 1.6,
                new ItemStack(Items.IRON_INGOT), 0, -0.8, 0) {
            @Override
            public void tick() {
                super.tick();
                if (age > 20) discard();
            }
        };
        barra.setPickupDelayInfinite(); // também impede que as barras se juntem numa pilha
        p.getServerWorld().spawnEntity(barra);
    }

    // 4: Manipulação Gravitacional — prende os inimigos num anel no ar e esmaga todos no chão
    private static IntPredicate manipulacaoGravitacional(ServerPlayerEntity p, float forca) {
        p.addStatusEffect(new StatusEffectInstance(StatusEffects.RESISTANCE, 90, 1, false, false));
        List<LivingEntity> esmagados = new ArrayList<>();
        return t -> {
            if (t < 70) {
                for (LivingEntity e : inimigos(p, 14)) {
                    double ang = t * 0.08 + (e.getId() % 12) * Math.PI / 6;
                    Vec3d d = p.getPos().add(Math.cos(ang) * 3.5, 3, Math.sin(ang) * 3.5).subtract(e.getPos());
                    Vec3d v = d.multiply(0.25);
                    if (v.length() > 0.9) v = v.normalize().multiply(0.9);
                    e.setVelocity(v);
                    e.velocityModified = true;
                    e.fallDistance = 0;
                    if (t % 14 == 0) ferir(p, e, 2.5f * forca, 0);
                }
                if (t % 15 == 0) som(p, SoundEvents.BLOCK_BEACON_AMBIENT, 0.6f + t / 120f);
                return false;
            }
            if (t == 70) {
                esmagados.addAll(inimigos(p, 14));
                for (LivingEntity e : esmagados) {
                    e.setVelocity(0, -1.6, 0);
                    e.velocityModified = true;
                }
                som(p, SoundEvents.ENTITY_LIGHTNING_BOLT_THUNDER, 0.7f);
            }
            if (t == 76) {
                for (LivingEntity e : esmagados) {
                    if (!e.isAlive() || e.getWorld() != p.getWorld()) continue;
                    p.getServerWorld().spawnParticles(ParticleTypes.EXPLOSION, e.getX(), e.getY() + 0.3, e.getZ(), 1, 0, 0, 0, 0);
                    ferir(p, e, 16f * forca, 0);
                    relampago(p, e);
                }
                som(p, SoundEvents.ENTITY_GENERIC_EXPLODE, 0.8f);
            }
            return t >= 92;
        };
    }

    // 5: ULTIMATE — Domínio Magnético (sequência cinematográfica de 8 fases)
    private static IntPredicate dominioMagnetico(ServerPlayerEntity p, float forca) {
        p.addStatusEffect(new StatusEffectInstance(StatusEffects.RESISTANCE, 170, 3, false, false));
        p.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOW_FALLING, 170, 0, false, false));
        return t -> {
            Vec3d c = p.getPos().add(0, 1.5, 0);
            // Fases 1-3: Magneto ergue as mãos, flutua levemente e levita inimigos + itens ao redor
            if (t < 85) {
                if (t < 45) {
                    p.setVelocity(p.getVelocity().x * 0.5, 0.06, p.getVelocity().z * 0.5);
                    p.velocityModified = true;
                } else {
                    p.setVelocity(0, 0, 0);
                    p.velocityModified = true;
                }
                for (Entity e : p.getServerWorld().getEntitiesByClass(Entity.class, p.getBoundingBox().expand(27),
                        x -> x != p && x.isAlive() && (x instanceof ItemEntity || ehInimigo(p, x)))) {
                    double ang = t * 0.06 + (e.getId() % 12) * Math.PI / 6;
                    Vec3d orbita = c.add(Math.cos(ang) * 7.5, 2.2 + Math.sin(t * 0.1 + e.getId()) * 0.8, Math.sin(ang) * 7.5);
                    e.setVelocity(orbita.subtract(e.getPos()).multiply(0.18));
                    e.velocityModified = true;
                    e.fallDistance = 0;
                }
                if (t == 1) som(p, net.minecraft.sound.SoundEvent.of(new net.minecraft.util.Identifier("incursao", "dominio")), 1f);
                if (t % 16 == 0) som(p, SoundEvents.BLOCK_BEACON_AMBIENT, 0.5f + t / 110f);
                return false;
            }
            // Fases 6-8: Grande explosão magnética e arremesso radial de todos os alvos levitados
            if (t == 85) {
                // sozinho não mexe na incursão: só ajuda quem está segurando com os Dez Anéis
                if (p.getWorld().getRegistryKey() == World.OVERWORLD && Aneis.alguemSegurando() && Incursao.podeSegurarComAneis()) {
                    Incursao.atrasar(60 * 20);
                    Aneis.ajudaMagnetica(p.getServer(), p.getUuid());
                    for (ServerPlayerEntity j : p.getServer().getPlayerManager().getPlayerList())
                        j.playSound(net.minecraft.sound.SoundEvent.of(new net.minecraft.util.Identifier("incursao", "magneto_ajuda")), SoundCategory.PLAYERS, 1f, 1f);
                    p.getServer().getPlayerManager().broadcast(
                            Text.literal("§5O Domínio Magnético ajudou os Dez Anéis: +1 minuto!"), false);
                }
                for (Entity e : p.getServerWorld().getEntitiesByClass(Entity.class, p.getBoundingBox().expand(33),
                        x -> x != p && x.isAlive() && (x instanceof ItemEntity || ehInimigo(p, x)))) {
                    Vec3d fora = e.getPos().subtract(p.getPos());
                    if (fora.lengthSquared() < 1e-4) fora = p.getRotationVector();
                    fora = fora.normalize();
                    e.setVelocity(fora.x * 2.8 * forca, 1.0, fora.z * 2.8 * forca);
                    e.velocityModified = true;
                    if (e instanceof LivingEntity l && ehInimigo(p, l)) {
                        ferir(p, l, 32f * forca, 0);
                        relampago(p, l);
                    }
                }
                p.getServerWorld().spawnParticles(ParticleTypes.EXPLOSION_EMITTER, c.x, c.y, c.z, 2, 1.5, 1, 1.5, 0);
                p.getServerWorld().spawnParticles(ParticleTypes.FLASH, c.x, c.y, c.z, 1, 0, 0, 0, 0);
                som(p, SoundEvents.ENTITY_GENERIC_EXPLODE, 0.55f);
                som(p, SoundEvents.ENTITY_LIGHTNING_BOLT_THUNDER, 0.65f);
            }
            return t >= 145;
        };
    }

    /** O que o Controle Magnético agarra: itens, projéteis, inimigos e, com PvP ligado, jogadores. */
    private static boolean agarravel(ServerPlayerEntity p, Entity x) {
        if (x == p || !x.isAlive()) return false;
        if (x instanceof PlayerEntity j)
            return p.getServer().isPvpEnabled() && !j.isSpectator() && !j.isCreative() && p.shouldDamagePlayer(j);
        return x instanceof ItemEntity || x instanceof ProjectileEntity || ehInimigo(p, x);
    }

    private static boolean ehInimigo(ServerPlayerEntity p, Entity e) {
        return e instanceof Monster || (e instanceof MobEntity m && m.getTarget() == p) || Pvp.alvo(p, e);
    }

    private static List<LivingEntity> inimigos(ServerPlayerEntity p, double raio) {
        return p.getServerWorld().getEntitiesByClass(LivingEntity.class, p.getBoundingBox().expand(raio * 1.5),
                e -> e.isAlive() && ehInimigo(p, e));
    }

    private static void ferir(ServerPlayerEntity p, LivingEntity e, float dano, double knock) {
        Vec3d arremesso = e.getVelocity();
        // 1,25x contra mobs; contra jogadores o dano fica igual, para o PvP não virar golpe único
        e.damage(p.getServerWorld().getDamageSources().playerAttack(p), e instanceof PlayerEntity ? dano : dano * 1.25f);
        e.setVelocity(arremesso); // o recuo do dano cortava o arremesso pela metade
        e.velocityModified = true;
        if (knock > 0) {
            e.takeKnockback(knock, p.getX() - e.getX(), p.getZ() - e.getZ());
            e.velocityModified = true;
        }
    }

    /** Só visual: não queima nem causa dano. */
    private static void relampago(ServerPlayerEntity p, LivingEntity e) {
        LightningEntity raio = EntityType.LIGHTNING_BOLT.create(p.getServerWorld());
        if (raio == null) return;
        raio.refreshPositionAfterTeleport(e.getPos());
        raio.setCosmetic(true);
        p.getServerWorld().spawnEntity(raio);
    }

    private static void enviarVfx(ServerPlayerEntity p, int tipo, boolean iniciar) {
        if (p.getServer() == null) return;
        for (ServerPlayerEntity alvo : p.getServer().getPlayerManager().getPlayerList()) {
            if (alvo.getWorld() != p.getWorld()) continue;
            PacketByteBuf buf = PacketByteBufs.create();
            buf.writeUuid(p.getUuid());
            buf.writeInt(tipo);
            buf.writeBoolean(iniciar);
            ServerPlayNetworking.send(alvo, VFX, buf);
        }
    }

    private static void som(ServerPlayerEntity p, SoundEvent som, float tom) {
        p.getServerWorld().playSound(null, p.getX(), p.getY(), p.getZ(), som, SoundCategory.PLAYERS, 1.3f, tom);
    }
}
