package com.exemplo.incursao;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricEntityTypeBuilder;
import net.minecraft.entity.*;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.network.listener.ClientPlayPacketListener;
import net.minecraft.network.packet.Packet;
import net.minecraft.network.packet.s2c.play.EntitySpawnS2CPacket;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.text.Text;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import net.minecraft.block.Blocks;
import net.minecraft.util.math.MathHelper;
import java.util.UUID;

/** Nave pilotável: W voa para onde você olha, S dá ré, Shift sai. */
public class NaveVoadora extends Entity {
    public static final EntityType<NaveVoadora> TIPO = FabricEntityTypeBuilder
            .<NaveVoadora>create(SpawnGroup.MISC, NaveVoadora::new)
            .dimensions(EntityDimensions.fixed(2.4f, 1.3f))
            .trackRangeChunks(10)
            .build();
    private static final double ALTURA_ESPACO = 220;

    public NaveVoadora(EntityType<? extends NaveVoadora> tipo, World world) {
        super(tipo, world);
    }

    public static final Identifier CONTROLE = new Identifier("incursao", "nave_controle");
    private static final Map<UUID, float[]> CONTROLES = new HashMap<>(); // {turbo (0/1), subir (-1..1)}

    static void registrar() {
        Registry.register(Registries.ENTITY_TYPE, new Identifier("incursao", "nave_voadora"), TIPO);
        ServerTickEvents.END_SERVER_TICK.register(NaveVoadora::embarcar);
        net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            UUID id = handler.getPlayer().getUuid();
            ESPERA.remove(id);
            CONTROLES.remove(id);
        });
        ServerPlayNetworking.registerGlobalReceiver(new Identifier("incursao", "dobra"), (s, p, handler, buf, sender) -> {
            int destino = buf.readInt();
            s.execute(() -> dobrar(p, destino));
        });
        ServerPlayNetworking.registerGlobalReceiver(CONTROLE, (s, p, handler, buf, sender) -> {
            boolean t = buf.readBoolean();
            float sub = MathHelper.clamp(buf.readFloat(), -1f, 1f);
            if (!Float.isFinite(sub)) return;
            s.execute(() -> {
                if (p.getVehicle() instanceof NaveVoadora) CONTROLES.put(p.getUuid(), new float[]{t ? 1f : 0f, sub});
            });
        });
    }

    static boolean embarquePendente(UUID id) {
        return ESPERA.containsKey(id);
    }

    static void cancelarEspera(UUID id) {
        ESPERA.remove(id);
    }

    static void esquecer() {
        ESPERA.clear();
        CONTROLES.clear();
    }

    static void criar(ServerWorld mundo, BlockPos onde) {
        NaveVoadora nave = TIPO.create(mundo);
        if (nave == null) return;
        nave.refreshPositionAndAngles(onde.getX() + 0.5, onde.getY() + 1, onde.getZ() + 0.5, 0, 0);
        mundo.spawnEntity(nave);
    }

    /** Ligado pelo cliente enquanto a tecla de correr está apertada. */
    public static boolean turbo;
    /** 1 sobe, -1 desce; definido pelo cliente. */
    public static float subir;
    /** Andamento da incursão visto pelo cliente, para saber onde a outra Terra está. */
    public static float incursao = -1;
    public static int terras = 2; // ligado pelo cliente, como "incursao"

    private record Espera(ServerWorld mundo, int ticks, NaveVoadora nave, int tentativas) {
        Espera(ServerWorld mundo, int ticks, NaveVoadora nave) { this(mundo,ticks,nave,0); }

        void repetir(ServerPlayerEntity p) {
            if (tentativas < 3) ESPERA.put(p.getUuid(), new Espera(mundo,5,null,tentativas+1));
            else p.sendMessage(Text.literal("§eFalha no embarque. Proteção de queda ativada."),false);
        }
    }

    private static void estabilizar(ServerPlayerEntity p) {
        p.setVelocity(Vec3d.ZERO);
        p.velocityModified = true;
        p.fallDistance = 0;
    }
    private static final Map<UUID, Espera> ESPERA = new HashMap<>();

    public boolean noEspaco() { return getWorld().getRegistryKey() == Cosmos.ESPACO && getX() < SOLO_LUA; }

    private static final int SOLO_LUA = Lua.SOLO; // daqui em diante é o chão da Lua
    private static final BlockPos LUA_CENTRO = new BlockPos(200000, 100, 0);

    @Override
    public void tick() {
        super.tick();
        if (!getWorld().isClient && getCommandTags().contains(Resgate.BUSCANDO)) {
            if (Incursao.emResgate(getUuid())) return;
            if (!hasPassengers() && age > 5) { discard(); return; }
        }
        if (isLogicalSideForUpdatingMovement()) {
            if (getControllingPassenger() instanceof PlayerEntity p) {
                // a nave vira suavemente para onde você olha
                setYaw(getYaw() + MathHelper.wrapDegrees(p.getYaw() - getYaw()) * 0.15f);
                setPitch(getPitch() + (p.getPitch() - getPitch()) * 0.35f);
                // controles isolados por jogador: funciona tanto em singleplayer quanto em multiplayer/LAN
                boolean usaTurbo = getWorld().isClient && turbo;
                float usaSubir = getWorld().isClient ? subir : 0f;
                if (!getWorld().isClient) {
                    float[] ctrl = CONTROLES.get(p.getUuid());
                    if (ctrl != null) {
                        usaTurbo = ctrl[0] > 0.5f;
                        usaSubir = ctrl[1];
                    }
                }
                double max = usaTurbo ? 1.6 : 0.7;
                if (noEspaco()) max = usaTurbo ? hiper() : 3;
                // W vai para onde você olha, S dá ré; sem tecla, não anda
                Vec3d alvo = Vec3d.fromPolar(p.getPitch(), p.getYaw()).multiply(p.forwardSpeed > 0 ? 1 : p.forwardSpeed * 0.5)
                        .add(Vec3d.fromPolar(0, getYaw() - 90).multiply(p.sidewaysSpeed * 0.6))
                        .add(0, usaSubir * 0.7, 0);
                if (alvo.lengthSquared() > 1) alvo = alvo.normalize();
                // acelera aos poucos; soltando as teclas, desliza (mais no espaço)
                double resposta = alvo.lengthSquared() >= 0.01 ? 0.15 : noEspaco() ? 0.03 : 0.12;
                setVelocity(getVelocity().lerp(alvo.multiply(max), resposta));
            } else if (noEspaco()) {
                setVelocity(getVelocity().multiply(0.9));
            } else {
                setVelocity(getVelocity().x * 0.8, -0.12, getVelocity().z * 0.8);
            }
            if (noEspaco() && getVelocity().lengthSquared() > 64) setVelocity(getVelocity().normalize().multiply(8));
            move(MovementType.SELF, getVelocity());
            if (noEspaco()) bater();
        }
        if (getWorld().isClient) turbinas();
        else if (age > 40 && getControllingPassenger() instanceof ServerPlayerEntity p) viajar(p);
    }

    /** Turbo no espaço: até 160 m/s longe de tudo, freando sozinho perto de um planeta. */
    private double hiper() {
        double livre = Double.MAX_VALUE;
        float prog = getWorld().isClient ? incursao : Incursao.progressoOutra();
        for (Cosmos.Corpo c : Cosmos.corpos(prog, getWorld().getTime(), getWorld().isClient ? terras : Incursao.terras()))
            livre = Math.min(livre, Cosmos.distanciaCubo(getPos(), c) - c.raio());
        return MathHelper.clamp(livre / 50, 5, 8);
    }

    private void bater() {
        Vec3d antes = new Vec3d(prevX, prevY, prevZ), passo = getPos().subtract(antes);
        var rochas = new java.util.ArrayList<>(Cosmos.ASTEROIDES);
        float prog = getWorld().isClient ? incursao : Incursao.progressoOutra();
        if (prog >= 0) rochas.add(Cosmos.luaOutra(prog, getWorld().getTime()));
        for (Cosmos.Corpo a : rochas) {
            // confere o caminho todo do tick: no turbo a nave atravessava as rochas pequenas
            double t = passo.lengthSquared() == 0 ? 0 : MathHelper.clamp(a.pos().subtract(antes).dotProduct(passo) / passo.lengthSquared(), 0, 1);
            Vec3d d = antes.add(passo.multiply(t)).subtract(a.pos());
            double min = a.raio() + 1.5;
            if (d.lengthSquared() >= min * min) continue;
            Vec3d fora = d.normalize();
            double impacto = -getVelocity().dotProduct(fora);
            setPosition(a.pos().add(fora.multiply(min)));
            setVelocity(fora.multiply(0.8));
            if (impacto > 0.2) estrondo(fora, (float) Math.min(1, impacto / 3)); // só encostar não faz barulho
            break;
        }
    }

    /** Pancada na rocha: quanto mais rápido, mais alto e mais grave. */
    private void estrondo(Vec3d fora, float forca) {
        World w = getWorld();
        w.playSound(getX(), getY(), getZ(), SoundEvents.ENTITY_GENERIC_EXPLODE, SoundCategory.PLAYERS, 0.3f + forca, 1.4f - forca * 0.8f, false);
        w.playSound(getX(), getY(), getZ(), SoundEvents.BLOCK_ANVIL_LAND, SoundCategory.PLAYERS, 0.2f + forca * 0.6f, 0.5f, false);
        Vec3d o = getPos().subtract(fora.multiply(1.5));
        for (int i = 0; i < 10 + forca * 30; i++)
            w.addParticle(ParticleTypes.LARGE_SMOKE, o.x + random.nextGaussian(), o.y + random.nextGaussian(), o.z + random.nextGaussian(),
                    fora.x * 0.1, fora.y * 0.1, fora.z * 0.1);
    }

    private void turbinas() {
        double v = new Vec3d(getX() - prevX, getY() - prevY, getZ() - prevZ).length();
        if (v < 0.05) return;
        Vec3d frente = Vec3d.fromPolar(0, getYaw()); // o casco fica nivelado
        Vec3d lado = Vec3d.fromPolar(0, getYaw() + 90);
        for (int s = -1; s <= 1; s += 2) {
            Vec3d o = getPos().add(0, 0.7, 0).subtract(frente.multiply(2.0)).add(lado.multiply(s * 0.45));
            getWorld().addParticle(ParticleTypes.SOUL_FIRE_FLAME, o.x, o.y, o.z,
                    -frente.x * 0.2, -frente.y * 0.2, -frente.z * 0.2);
        }
    }

    private void viajar(ServerPlayerEntity p) {
        if (ESPERA.containsKey(p.getUuid())) return;
        MinecraftServer s = p.getServer();
        if (getWorld().getRegistryKey() == Cosmos.ESPACO && Lua.noSolo(p.getX()) && Incursao.luaDestruida()) return;
        if (noEspaco() && Incursao.semCasa() && !Incursao.moraNaOutra() && getPos().distanceTo(Cosmos.FENDA) < 200) { // atravessou a fenda
            ServerWorld nova = s.getWorld(Cosmos.NOVA);
            if (nova == null) return;
            Incursao.acharTerra(s);
            transferir(p, nova, new Vec3d(4.5,180,0.5));
            return;
        }
        if (p.getCommandTags().contains(Viagem.NO_ESPACO)) return;
        if (getWorld().getRegistryKey()==Battleworld.MUNDO) {
            if (getY()>=ALTURA_ESPACO)
                transferir(p,s.getWorld(Cosmos.ESPACO),Battleworld.PLANETA.pos().add(0,0,650));
            return;
        }
        if (noEspaco() && Battleworld.pronto(s) && Cosmos.distanciaCubo(getPos(),Battleworld.PLANETA)<430) {
            var bw=Battleworld.get(s);
            ServerWorld w=s.getWorld(Battleworld.MUNDO);
            if(w!=null){
                transferir(p,w,new Vec3d(bw.origem+.5,116,137.5));
                p.sendMessage(Text.literal("§6Battleworld §f• Castelo central. Suba até Y 220 para sair."),false);
            }
            return;
        }
        if (!noEspaco()) {
            if (getY() < ALTURA_ESPACO) return;
            if (getWorld().getRegistryKey() == Cosmos.ESPACO) { // decolando da Lua
                transferir(p, p.getServerWorld(), Cosmos.orbita(Cosmos.lua(getWorld().getTime())));
                return;
            }
            boolean la = getWorld().getRegistryKey() == Missao.OUTRA;
            if (!la && getWorld().getRegistryKey() != World.OVERWORLD && getWorld().getRegistryKey() != Cosmos.NOVA) return;
            transferir(p, s.getWorld(Cosmos.ESPACO), Cosmos.orbita(la ? Cosmos.outra(Incursao.progressoOutra(),
                    Incursao.moraNaOutra() ? 0 : Missao.regiao(s, getBlockPos()), Incursao.terras()) : Cosmos.CASA));
            return;
        }
        if (!Incursao.luaDestruida() && Cosmos.distanciaCubo(getPos(), Cosmos.lua(getWorld().getTime())) < Cosmos.LUA.raio() + 40) {
            for (int x = -3; x <= 3; x++)
                for (int z = -3; z <= 3; z++) gerarLua(p.getServerWorld(), (LUA_CENTRO.getX() >> 4) + x, z);
            transferir(p, p.getServerWorld(), new Vec3d(LUA_CENTRO.getX() + 4.5, 130, LUA_CENTRO.getZ() + 0.5));
            return;
        }
        if (Incursao.aguardaImpacto()) return;
        // -1 = a sua Terra; 0 em diante = as inimigas
        for (int i = -1; i < Incursao.terras() - 1; i++) {
            boolean la = i >= 0;
            boolean morada = i == 0 && Incursao.moraNaOutra();
            if (la && !morada && (!Missao.aberta() || Incursao.destruida(i)) || !la && Incursao.semCasa()) continue;
            Cosmos.Corpo c = la ? Cosmos.outra(Incursao.progressoOutra(), i, Incursao.terras()) : Cosmos.CASA;
            if (Cosmos.distanciaCubo(getPos(), c) > c.raio() + 40) continue;
            boolean nova = !la && Incursao.novaTerra();
            ServerWorld mundo = la ? s.getWorld(Missao.OUTRA) : nova ? s.getWorld(Cosmos.NOVA) : s.getOverworld();
            BlockPos base = la ? (morada ? Missao.moradia(s) : Missao.chegarNaOutra(p, i)) : nova ? BlockPos.ORIGIN : Missao.pousoEmCasa(s);
            transferir(p, mundo, new Vec3d(base.getX() + 4.5, 180, base.getZ() + 0.5));
            if (!la && !nova) Missao.voltouParaCasa(p);
            return;
        }
    }

    /** Relevo da Lua: ondulações e uma cratera possível em cada quadrado de 48 blocos. */
    private static int alturaLua(int x, int z) {
        double h = 2.5 * Math.sin(x * 0.045) * Math.cos(z * 0.038) + Math.sin((x + z) * 0.11);
        for (int i = -1; i <= 1; i++)
            for (int j = -1; j <= 1; j++) {
                int cx = Math.floorDiv(x, 48) + i, cz = Math.floorDiv(z, 48) + j;
                Random r = new Random(cx * 341873128712L + cz * 132897987541L);
                if (r.nextInt(3) == 0) continue;
                int raio = 5 + r.nextInt(18);
                double d = Math.hypot(x - (cx * 48 + r.nextInt(48)), z - (cz * 48 + r.nextInt(48))) / raio;
                if (d < 1) h -= (1 - d * d) * raio * 0.45;
                else if (d < 1.35) h += (1.35 - d) * raio * 0.3; // borda levantada
            }
        return (int) Math.round(h);
    }

    /** Gera um pedaço da Lua uma única vez. A Lua não tem borda. */
    private static boolean gerarLua(ServerWorld m, int cx, int cz) {
        BlockPos marca = new BlockPos(cx * 16, 70, cz * 16);
        if (m.getBlockState(marca).isOf(Blocks.BEDROCK)) return false;
        Random r = new Random(cx * 31L + cz * 17L);
        BlockPos.Mutable pos = new BlockPos.Mutable();
        for (int x = cx * 16; x < cx * 16 + 16; x++)
            for (int z = cz * 16; z < cz * 16 + 16; z++) {
                int topo = 100 + alturaLua(x - LUA_CENTRO.getX(), z);
                for (int y = topo - 4; y <= topo; y++)
                    m.setBlockState(pos.set(x, y, z), (y < topo - 2 ? Blocks.STONE : r.nextInt(5) == 0 ? Blocks.ANDESITE
                            : Blocks.LIGHT_GRAY_CONCRETE).getDefaultState(), 18);
            }
        m.setBlockState(marca, Blocks.BEDROCK.getDefaultState(), 18);
        return true;
    }

    private static void expandirLua(ServerPlayerEntity p) {
        int px = p.getBlockX() >> 4, pz = p.getBlockZ() >> 4, feitos = 0;
        for (int anel = 0; anel <= 6; anel++)
            for (int x = -anel; x <= anel; x++)
                for (int z = -anel; z <= anel; z++)
                    if (Math.max(Math.abs(x), Math.abs(z)) == anel
                            && gerarLua(p.getServerWorld(), px + x, pz + z) && ++feitos >= 2) return;
    }

    /** Leva piloto e nave para outro lugar; a nave reaparece meio segundo depois. */
    static void transferir(ServerPlayerEntity p, ServerWorld destino, Vec3d pos) {
        if (destino == null || !p.isAlive()) return;
        estabilizar(p);
        ESPERA.put(p.getUuid(), new Espera(destino, 10, null));
        Entity velha = p.getVehicle();
        p.stopRiding();
        if (velha instanceof NaveVoadora) velha.discard();
        p.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOW_FALLING, 300));
        p.addStatusEffect(new StatusEffectInstance(StatusEffects.RESISTANCE, 300, 4));
        destino.getChunk(BlockPos.ofFloored(pos));
        p.teleport(destino, pos.x, pos.y, pos.z, pos.equals(Battleworld.PLANETA.pos().add(0,0,650)) ? 180f : p.getYaw(), 0);
        estabilizar(p);
    }

    private static void embarcar(MinecraftServer s) {
        ServerWorld espaco = s.getWorld(Cosmos.ESPACO);
        if (espaco != null)
            for (ServerPlayerEntity p : espaco.getPlayers()) {
                if (!Incursao.luaDestruida() && p.getX() >= SOLO_LUA) expandirLua(p);
                // Sem transferência registrada, o resgate de Incursao cuida da deriva.
                // Isso inclui a recuperação depois de uma queda do servidor.
            }
        if (espaco != null && s.getTicks() % 10 == 0)
            for (ServerPlayerEntity p : espaco.getPlayers()) {
                if (Incursao.luaDestruida() || p.getX() < SOLO_LUA) continue; // gravidade baixa só na Lua
                p.addStatusEffect(new StatusEffectInstance(StatusEffects.JUMP_BOOST, 40, 2, true, false));
                p.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOW_FALLING, 40, 0, true, false));
            }
        for (UUID id : List.copyOf(ESPERA.keySet())) {
            Espera e = ESPERA.get(id);
            if (e == null) continue;
            ESPERA.remove(id);
            ServerPlayerEntity p = s.getPlayerManager().getPlayer(id);
            if (p == null || !p.isAlive() || p.isSpectator() || p.getWorld() != e.mundo() || p.getVehicle() != null) continue;
            estabilizar(p);
            if (e.ticks() > 0) {
                ESPERA.put(id, new Espera(e.mundo(), e.ticks()-1, e.nave(), e.tentativas()));
                continue;
            }
            NaveVoadora nave = e.nave();
            if (nave == null || nave.isRemoved() || nave.hasPassengers() || nave.getWorld() != e.mundo()) {
                nave = TIPO.create(e.mundo());
                if (nave == null) {
                    e.repetir(p);
                    continue;
                }
                nave.refreshPositionAndAngles(p.getX(), p.getY(), p.getZ(), p.getYaw(), 0);
                if (!e.mundo().spawnEntity(nave)) {
                    e.repetir(p);
                    continue;
                }
            }
            if (!p.startRiding(nave, true)) {
                if (!nave.hasPassengers()) nave.discard();
                e.repetir(p);
            }
        }
    }

    /** Motor de dobra (tecla V): 0 sua Terra, 1 outra Terra, 2 Lua. */
    private static void dobrar(ServerPlayerEntity p, int destino) {
        if (!(p.getVehicle() instanceof NaveVoadora n) || !n.noEspaco()) {
            p.sendMessage(Text.literal("§7A dobra só funciona pilotando no espaço."), true);
            return;
        }
        if (Incursao.emResgate(n.getUuid())) return;
        if (Incursao.aguardaImpacto()) return;
        if (destino == 9) {
            if(Battleworld.pronto(p.server))transferir(p,p.getServerWorld(),Battleworld.PLANETA.pos().add(0,0,650));
            return;
        }
        if (destino == 2 && Incursao.luaDestruida() && !Incursao.moraNaOutra()) return;
        if (destino == 0 && Incursao.semCasa()) return;
        if (destino == 3 && Incursao.semCasa() && !Incursao.moraNaOutra()) { // vale até para quem está exilado
            transferir(p, p.getServerWorld(), Cosmos.FENDA.add(0, 0, 900));
            return;
        }
        if (destino >= 10) { // 11 em diante = as Terras extras
            int i = destino - 10;
            if (Missao.aberta() && i < Incursao.terras() - 1 && !Incursao.destruida(i) && !p.getCommandTags().contains(Viagem.NO_ESPACO))
                transferir(p, p.getServerWorld(), Cosmos.orbita(Cosmos.outra(Incursao.progressoOutra(), i, Incursao.terras())));
            return;
        }
        if (destino < 0 || destino >= Cosmos.CORPOS.length) return;
        if (p.getCommandTags().contains(Viagem.NO_ESPACO) && !Incursao.moraNaOutra()) return;
        if (destino == 1 && !Incursao.moraNaOutra() && (!Missao.aberta() || Incursao.destruida(0))) {
            p.sendMessage(Text.literal("§7Sem incursão, não há rota até a outra Terra."), true);
            return;
        }
        if (destino == 2 && Incursao.moraNaOutra()) {
            transferir(p, p.getServerWorld(), Cosmos.orbita(Cosmos.luaOutra(1f, p.getWorld().getTime())));
            return;
        }
        transferir(p, p.getServerWorld(), Cosmos.orbita(destino == 1 ? Cosmos.outra(Incursao.progressoOutra()) : destino == 2 ? Cosmos.lua(p.getWorld().getTime()) : Cosmos.CASA));
    }

    @Override
    public ActionResult interact(PlayerEntity player, Hand hand) {
        // A nave em aproximação é reservada para o jogador do pedido de socorro.
        if (!getWorld().isClient && (Incursao.emResgate(getUuid()) || ESPERA.containsKey(player.getUuid())
                || ESPERA.values().stream().anyMatch(e -> e.nave() == this))) return ActionResult.FAIL;
        if (player.shouldCancelInteraction() || hasPassengers()) return ActionResult.PASS;
        if (!getWorld().isClient) player.startRiding(this);
        return ActionResult.success(getWorld().isClient);
    }

    @Override
    public LivingEntity getControllingPassenger() {
        return getFirstPassenger() instanceof LivingEntity l ? l : null;
    }

    @Override
    protected void removePassenger(Entity passageiro) {
        super.removePassenger(passageiro);
        if (getWorld().isClient || !(passageiro instanceof ServerPlayerEntity p)) return;
        if (noEspaco()) { // no vácuo ninguém sai da nave
            if (p.isAlive())
                ESPERA.putIfAbsent(p.getUuid(), new Espera(p.getServerWorld(), 2, this));
        } else p.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOW_FALLING, 200));
    }

    @Override
    public double getMountedHeightOffset() { return 0.55; }

    @Override
    public boolean canHit() { return !isRemoved(); }

    @Override
    public boolean isCollidable() { return true; }

    @Override
    public boolean damage(DamageSource fonte, float quanto) { return false; } // indestrutível

    @Override
    protected void initDataTracker() {}

    @Override
    protected void readCustomDataFromNbt(NbtCompound nbt) {}

    @Override
    protected void writeCustomDataToNbt(NbtCompound nbt) {}

    @Override
    public Packet<ClientPlayPacketListener> createSpawnPacket() { return new EntitySpawnS2CPacket(this); }
}
