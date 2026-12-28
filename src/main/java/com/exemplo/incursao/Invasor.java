package com.exemplo.incursao;

import net.fabricmc.fabric.api.message.v1.ServerMessageEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricEntityTypeBuilder;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.*;
import net.minecraft.entity.ai.FuzzyTargeting;
import net.minecraft.entity.ai.goal.*;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.projectile.ArrowEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.registry.tag.ItemTags;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameRules;
import net.minecraft.world.LocalDifficulty;
import net.minecraft.world.ServerWorldAccess;
import net.minecraft.world.World;

import java.util.EnumSet;
import java.util.List;
import java.util.UUID;

/** Um "jogador" da outra Terra: luta, recua, constrói, conversa e às vezes desiste. */
public class Invasor extends HostileEntity {
    public static EntityType<Invasor> TIPO;
    public static final String[] NOMES = {"Alex_77", "PedroMG", "Lia", "xX_Rafa_Xx", "BiaCraft",
            "JoaoGamer", "vovo_Zeca", "NinjaSombra", "Duda_pvp", "steve"};
    private static final int ARQUEIRA = 2, ARQUEIRA_2 = 8;
    private static final TrackedData<Integer> PERSONA =
            DataTracker.registerData(Invasor.class, TrackedDataHandlerRegistry.INTEGER);
    private static final TrackedData<java.util.Optional<UUID>> JOGADOR_SKIN =
            DataTracker.registerData(Invasor.class, TrackedDataHandlerRegistry.OPTIONAL_UUID);
    private static long proximaFala;

    private boolean nomeado, rendido, jaSeRendeu, jaFalouAchei;
    private int macas = 2, fugindo, tregua, rendicao, atraso;
    private UUID amigo;
    private String pendente;
    private Vec3d ultimaPos = Vec3d.ZERO;

    public Invasor(EntityType<? extends HostileEntity> tipo, World mundo) {
        super(tipo, mundo);
    }

    static void registrar() {
        TIPO = Registry.register(Registries.ENTITY_TYPE, new Identifier("incursao", "invasor"),
                FabricEntityTypeBuilder.create(SpawnGroup.MONSTER, Invasor::new)
                        .dimensions(EntityDimensions.fixed(0.6f, 1.8f)).build());
        FabricDefaultAttributeRegistry.register(TIPO, HostileEntity.createHostileAttributes()
                .add(EntityAttributes.GENERIC_MAX_HEALTH, 24)
                .add(EntityAttributes.GENERIC_MOVEMENT_SPEED, 0.3)
                .add(EntityAttributes.GENERIC_FOLLOW_RANGE, 48)
                .add(EntityAttributes.GENERIC_ATTACK_DAMAGE, 3));
        ServerMessageEvents.CHAT_MESSAGE.register((msg, jogador, params) ->
                responder(jogador, msg.getContent().getString().toLowerCase()));
    }

    /** O invasor mais próximo responde ao que o jogador escreveu. */
    private static void responder(ServerPlayerEntity p, String texto) {
        Invasor perto = null;
        for (Invasor i : p.getServerWorld().getEntitiesByClass(Invasor.class,
                p.getBoundingBox().expand(32), i2 -> i2.isAlive() && !i2.isAiDisabled()))
            if (perto == null || i.squaredDistanceTo(p) < perto.squaredDistanceTo(p)) perto = i;
        if (perto == null) return;
        String limpo = " " + texto.replaceAll("[^\\p{L}0-9]+", " ") + " ";
        String[] lista = tem(limpo, "desculpa", "perdão", "foi mal") ? Falas.R_DESCULPA
                : tem(limpo, "paz", "trégua", "tregua") ? Falas.R_PAZ
                : tem(limpo, "quem") ? Falas.R_QUEM
                : tem(limpo, "bomba") ? Falas.R_BOMBA
                : tem(limpo, "noob", "lixo", "ruim", "burro") ? Falas.R_XINGO
                : tem(limpo, "ajuda", "socorro") ? Falas.R_AJUDA
                : tem(limpo, "tchau", "flw") ? Falas.R_TCHAU
                : tem(limpo, "oi", "olá", "ola", "eae", "salve") ? Falas.R_OI : Falas.R_NADA;
        perto.depois(30, perto.frase(lista, p));
    }

    private static boolean tem(String texto, String... palavras) {
        for (String s : palavras) if (texto.contains(" " + s + " ")) return true;
        return false;
    }

    private String nick() {
        var skin = dataTracker.get(JOGADOR_SKIN);
        if (skin.isPresent() && getWorld() instanceof ServerWorld mundo) {
            var p = mundo.getServer().getPlayerManager().getPlayer(skin.get());
            if (p != null) return p.getName().getString();
        }
        return NOMES[persona()];
    }

    public int persona() {
        return Math.floorMod(dataTracker.get(PERSONA), NOMES.length);
    }

    private String frase(String[] lista, PlayerEntity p) {
        return Falas.uma(random, lista).replace("{n}", nick())
                .replace("{j}", p == null ? "vc" : p.getName().getString());
    }

    private void depois(int ticks, String texto) {
        atraso = ticks;
        pendente = texto;
    }

    private void enviar(String texto) {
        if (!(getWorld() instanceof ServerWorld mundo)) return;
        Text msg = Text.literal("<" + nick() + "> " + texto);
        for (ServerPlayerEntity p : mundo.getPlayers())
            if (p.squaredDistanceTo(this) < 64 * 64) p.sendMessage(msg, false);
    }

    /** Fala comum: há um intervalo entre elas para o chat não virar bagunça. */
    private void falar(String[] lista, PlayerEntity p) {
        long agora = getWorld().getTime();
        if (agora < proximaFala && proximaFala - agora < 200) return;
        proximaFala = agora + 50;
        enviar(frase(lista, p));
    }

    private List<Invasor> aliados(double raio) {
        return getWorld().getEntitiesByClass(Invasor.class, getBoundingBox().expand(raio),
                i -> i != this && i.isAlive());
    }

    private boolean chefe() {
        return getMaxHealth() > 100;
    }

    /** Emissário traído vira um invasor de verdade. */
    void enfurecer() {
        setAiDisabled(false);
        setInvulnerable(false);
        jaSeRendeu = true; // este não desiste
        equipStack(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        setEquipmentDropChance(EquipmentSlot.MAINHAND, 0f);
        setCustomName(Text.literal("§cEmissário traído"));
    }

    /** Emissários parados não somem no modo pacífico. */
    @Override
    protected boolean isDisallowedInPeaceful() {
        return !isAiDisabled();
    }

    public void definirSkinJogador(UUID id) {
        dataTracker.set(JOGADOR_SKIN, java.util.Optional.ofNullable(id));
        nomeado = true; // evita sobrescrever o nick real do jogador com um apelido aleatório
    }

    public java.util.Optional<UUID> skinJogador() {
        return dataTracker.get(JOGADOR_SKIN);
    }

    @Override
    protected void initDataTracker() {
        super.initDataTracker();
        dataTracker.startTracking(PERSONA, 0);
        dataTracker.startTracking(JOGADOR_SKIN, java.util.Optional.empty());
    }

    @Override
    public EntityData initialize(ServerWorldAccess mundo, LocalDifficulty dificuldade, SpawnReason motivo,
                                 EntityData dados, NbtCompound nbt) {
        // evita dois invasores com o mesmo nome por perto
        List<Integer> usados = aliados(96).stream().map(Invasor::persona).toList();
        List<Integer> livres = new java.util.ArrayList<>();
        for (int i = 0; i < NOMES.length; i++) if (!usados.contains(i)) livres.add(i);
        dataTracker.set(PERSONA, livres.isEmpty() ? random.nextInt(NOMES.length)
                : livres.get(random.nextInt(livres.size())));
        boolean arco = persona() == ARQUEIRA || persona() == ARQUEIRA_2;
        equipStack(EquipmentSlot.MAINHAND, new ItemStack(arco ? Items.BOW
                : random.nextBoolean() ? Items.STONE_SWORD : Items.IRON_AXE));
        if (random.nextInt(3) == 0) equipStack(EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET));
        for (EquipmentSlot s : EquipmentSlot.values()) setEquipmentDropChance(s, 0f);
        return super.initialize(mundo, dificuldade, motivo, dados, nbt);
    }

    @Override
    public void writeCustomDataToNbt(NbtCompound nbt) {
        super.writeCustomDataToNbt(nbt);
        nbt.putInt("Persona", persona());
        nbt.putBoolean("Nomeado", nomeado);
        dataTracker.get(JOGADOR_SKIN).ifPresent(id -> nbt.putUuid("SkinJogador", id));
    }

    @Override
    public void readCustomDataFromNbt(NbtCompound nbt) {
        super.readCustomDataFromNbt(nbt);
        dataTracker.set(PERSONA, nbt.getInt("Persona"));
        nomeado = nbt.getBoolean("Nomeado");
        if (nbt.containsUuid("SkinJogador")) dataTracker.set(JOGADOR_SKIN, java.util.Optional.of(nbt.getUuid("SkinJogador")));
    }

    @Override
    protected void initGoals() {
        goalSelector.add(0, new SwimGoal(this));
        goalSelector.add(1, new Recuar());
        goalSelector.add(2, new ManterDistancia());
        goalSelector.add(2, new Cercar());
        goalSelector.add(3, new MeleeAttackGoal(this, 1.15, true) {
            @Override
            public boolean canStart() {
                return !arqueiro() && super.canStart();
            }

            @Override
            public boolean shouldContinue() {
                return !arqueiro() && super.shouldContinue();
            }
        });
        goalSelector.add(5, new WanderAroundFarGoal(this, 0.8));
        goalSelector.add(6, new LookAtEntityGoal(this, PlayerEntity.class, 16f));
        goalSelector.add(7, new LookAroundGoal(this));
        targetSelector.add(1, new RevengeGoal(this, Invasor.class).setGroupRevenge());
        targetSelector.add(2, new ActiveTargetGoal<>(this, PlayerEntity.class, true));
    }

    @Override
    public boolean canTarget(LivingEntity alvo) {
        if (rendido || (tregua > 0 && alvo.getUuid().equals(amigo))) return false;
        if (Paz.ehEmissario(getUuid()) && !Paz.hostis()) return false;
        return super.canTarget(alvo);
    }

    private boolean arqueiro() {
        return getMainHandStack().isOf(Items.BOW);
    }

    /** Arqueiro: recua se chegam perto, avança se perde a visão. */
    private final class ManterDistancia extends Goal {
        ManterDistancia() {
            setControls(EnumSet.of(Goal.Control.MOVE, Goal.Control.LOOK));
        }

        @Override
        public boolean canStart() {
            return arqueiro() && getTarget() != null;
        }

        @Override
        public void tick() {
            LivingEntity alvo = getTarget();
            if (alvo == null) return;
            getLookControl().lookAt(alvo, 30f, 30f);
            double d = squaredDistanceTo(alvo);
            if (d < 64) {
                if (!getNavigation().isIdle()) return;
                Vec3d v = FuzzyTargeting.findFrom(Invasor.this, 10, 4, alvo.getPos());
                if (v != null) getNavigation().startMovingTo(v.x, v.y, v.z, 1.2);
            } else if (d > 256 || !canSee(alvo)) {
                getNavigation().startMovingTo(alvo, 1.0);
            } else {
                getNavigation().stop();
            }
        }
    }

    /** Parte do grupo ataca pelos lados antes de fechar o cerco. */
    private final class Cercar extends Goal {
        Cercar() {
            setControls(EnumSet.of(Goal.Control.MOVE));
        }

        @Override
        public boolean canStart() {
            LivingEntity alvo = getTarget();
            if (arqueiro() || fugindo > 0 || alvo == null || getId() % 3 == 0) return false;
            double d = squaredDistanceTo(alvo);
            return d > 25 && d < 400 && !aliados(16).isEmpty();
        }

        @Override
        public void tick() {
            LivingEntity alvo = getTarget();
            if (alvo == null) return;
            Vec3d lado = getPos().subtract(alvo.getPos()).normalize()
                    .rotateY(getId() % 3 == 1 ? 1.1f : -1.1f).multiply(3.5);
            Vec3d ponto = alvo.getPos().add(lado);
            getNavigation().startMovingTo(ponto.x, ponto.y, ponto.z, 1.25);
        }
    }

    /** Foge quando está ferido. */
    private final class Recuar extends Goal {
        Recuar() {
            setControls(EnumSet.of(Goal.Control.MOVE));
        }

        @Override
        public boolean canStart() {
            return fugindo > 0 && getTarget() != null;
        }

        @Override
        public void tick() {
            LivingEntity alvo = getTarget();
            if (alvo == null || !getNavigation().isIdle()) return;
            Vec3d v = FuzzyTargeting.findFrom(Invasor.this, 12, 5, alvo.getPos());
            if (v != null) getNavigation().startMovingTo(v.x, v.y, v.z, 1.35);
        }
    }

    @Override
    protected void mobTick() {
        super.mobTick();
        ServerWorld mundo = (ServerWorld) getWorld();
        if (!nomeado && hasCustomName()) {
            setCustomName(Text.literal("§f" + nick() + " §7| ").append(getCustomName()));
            nomeado = true;
            falar(Falas.CHEGADA, null);
        }
        if (atraso > 0 && --atraso == 0 && pendente != null) enviar(pendente);
        if (tregua > 0) tregua--;
        if (fugindo > 0) fugindo--;

        if (rendido) {
            setTarget(null);
            getNavigation().stop();
            if (--rendicao <= 0) {
                enviar(frase(Falas.POUPADO, getWorld().getClosestPlayer(this, 16)));
                dropStack(new ItemStack(random.nextInt(4) == 0 ? Items.DIAMOND : Items.GOLDEN_APPLE));
                sumir(mundo);
            }
            return;
        }

        LivingEntity alvo = getTarget();
        if (alvo != null && !canTarget(alvo)) {
            setTarget(null);
            alvo = null;
        }
        if (alvo == null) {
            jaFalouAchei = false;
            setSprinting(false);
            if (age % 300 == 150 && random.nextInt(3) == 0) conversar();
            return;
        }
        PlayerEntity jogador = alvo instanceof PlayerEntity pl ? pl : null;
        if (!jaFalouAchei) {
            jaFalouAchei = true;
            falar(Falas.ACHEI, jogador);
            for (Invasor i : aliados(24)) if (i.getTarget() == null && i.canTarget(alvo)) i.setTarget(alvo);
        }
        double dist = squaredDistanceTo(alvo);
        setSprinting(dist > 36 && fugindo == 0);
        // pula no golpe e desvia para os lados
        if (dist < 9 && isOnGround() && random.nextInt(20) == 0) jump();
        if (dist < 25 && isOnGround() && random.nextInt(30) == 0) {
            Vec3d lado = alvo.getPos().subtract(getPos()).normalize().rotateY(random.nextBoolean() ? 1.57f : -1.57f);
            addVelocity(lado.x * 0.4, 0.15, lado.z * 0.4);
        }
        if (age % 30 == 0 && getMainHandStack().isOf(Items.BOW) && dist > 9 && dist < 900 && canSee(alvo))
            atirar(mundo, alvo);
        if (age % 200 == 0 && random.nextBoolean()) falar(Falas.LUTA, jogador);
        if (age % 10 == 0 && fugindo == 0) construir(mundo, alvo);
        if (age % 20 == 0) {
            if (getPos().squaredDistanceTo(ultimaPos) < 0.3 && dist > 9 && !getMainHandStack().isOf(Items.BOW))
                quebrar(mundo, alvo, jogador);
            ultimaPos = getPos();
        }
    }

    private void atirar(ServerWorld mundo, LivingEntity alvo) {
        ArrowEntity flecha = new ArrowEntity(mundo, this);
        double dx = alvo.getX() - getX(), dz = alvo.getZ() - getZ();
        double dy = alvo.getBodyY(0.33) - flecha.getY() + Math.sqrt(dx * dx + dz * dz) * 0.2;
        flecha.setVelocity(dx, dy, dz, 1.6f, 6f);
        mundo.spawnEntity(flecha);
        swingHand(Hand.MAIN_HAND);
        playSound(SoundEvents.ENTITY_ARROW_SHOOT, 1f, 1f);
        if (random.nextInt(5) == 0) falar(Falas.FLECHA, null);
    }

    private void construir(ServerWorld mundo, LivingEntity alvo) {
        if (!isOnGround()) return;
        BlockPos frente = getBlockPos().offset(getHorizontalFacing()).down();
        if (alvo.getY() > getY() + 2 && squaredDistanceTo(alvo.getX(), getY(), alvo.getZ()) < 16
                && mundo.getBlockState(getBlockPos().up(2)).isAir()) {
            BlockPos pe = getBlockPos(); // pilar para alcançar o alvo
            requestTeleport(getX(), getY() + 1, getZ());
            colocar(mundo, pe);
            if (random.nextInt(6) == 0) falar(Falas.CONSTRUIR, null);
        } else if (alvo.getY() >= getY() - 1 && mundo.getBlockState(frente).isAir()
                && mundo.getBlockState(frente.down()).isAir() && mundo.getBlockState(frente.down(2)).isAir()) {
            colocar(mundo, frente); // ponte
            if (random.nextInt(8) == 0) falar(Falas.CONSTRUIR, null);
        }
    }

    /** Preso? Abre caminho pelos blocos comuns (nunca os da nave ou da bomba). */
    private void quebrar(ServerWorld mundo, LivingEntity alvo, PlayerEntity jogador) {
        if (!mundo.getGameRules().getBoolean(GameRules.DO_MOB_GRIEFING)) return;
        Direction dir = Direction.getFacing(alvo.getX() - getX(), 0, alvo.getZ() - getZ());
        for (BlockPos pos : new BlockPos[]{getBlockPos().up().offset(dir), getBlockPos().offset(dir)}) {
            BlockState s = mundo.getBlockState(pos);
            if (!(s.isIn(BlockTags.DIRT) || s.isIn(BlockTags.PLANKS) || s.isIn(BlockTags.LOGS)
                    || s.isIn(BlockTags.LEAVES) || s.isOf(Blocks.STONE) || s.isOf(Blocks.COBBLESTONE)
                    || s.isOf(Blocks.SAND) || s.isOf(Blocks.GLASS))) continue;
            swingHand(Hand.MAIN_HAND);
            mundo.syncWorldEvent(2001, pos, net.minecraft.block.Block.getRawIdFromState(s));
            trocar(mundo, pos, Blocks.AIR.getDefaultState());
            if (random.nextInt(4) == 0) falar(Falas.QUEBRAR, jogador);
            return;
        }
    }

    private void colocar(ServerWorld mundo, BlockPos pos) {
        if (!mundo.getBlockState(pos).isReplaceable()) return;
        swingHand(Hand.MAIN_HAND);
        trocar(mundo, pos, Blocks.COBBLESTONE.getDefaultState());
    }

    private void trocar(ServerWorld mundo, BlockPos pos, BlockState novo) {
        if (mundo.getRegistryKey() == World.OVERWORLD) Melancolia.trocar(mundo, pos, novo); // desfeito no fim
        else mundo.setBlockState(pos, novo);
    }

    private void conversar() {
        List<Invasor> perto = aliados(10);
        if (perto.isEmpty()) return;
        String[] par = Falas.CONVERSAS[random.nextInt(Falas.CONVERSAS.length)];
        enviar(par[0]);
        perto.get(0).depois(50, par[1]);
    }

    @Override
    public boolean damage(DamageSource fonte, float quanto) {
        boolean ferido = super.damage(fonte, quanto);
        if (!ferido || !isAlive() || getWorld().isClient) return ferido;
        PlayerEntity p = fonte.getAttacker() instanceof PlayerEntity pl ? pl : null;
        if (p != null && Paz.ehEmissario(getUuid()) && !Paz.hostis()) {
            Paz.quebrarTregua();
            enfurecer();
        }
        if (p != null && arqueiro()) {
            for (Invasor i : aliados(20)) if (!i.arqueiro() && i.canTarget(p)) i.setTarget(p);
        }
        if (p != null && rendido) {
            rendido = false;
            tregua = 0;
            equipStack(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_SWORD));
            enviar(frase(Falas.TRAIDO, p));
        } else if (p != null && p.getUuid().equals(amigo) && tregua > 0) {
            tregua = 0;
            enviar(frase(Falas.TRAIDO, p));
        } else if (getHealth() < getMaxHealth() * 0.4f) {
            if (!jaSeRendeu && !chefe() && random.nextInt(4) == 0) {
                jaSeRendeu = rendido = true;
                rendicao = 200;
                setTarget(null);
                equipStack(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
                enviar(frase(Falas.RENDER, p));
            } else if (macas > 0 && fugindo == 0) {
                macas--;
                fugindo = 60;
                getNavigation().stop();
                heal(10);
                playSound(SoundEvents.ENTITY_GENERIC_EAT, 1f, 1f);
                falar(Falas.COMER, p);
            }
        } else if (random.nextInt(3) == 0) falar(Falas.DOR, p);
        return true;
    }

    @Override
    protected ActionResult interactMob(PlayerEntity p, Hand mao) {
        if (mao != Hand.MAIN_HAND) return ActionResult.PASS;
        if (getWorld().isClient) return ActionResult.SUCCESS;
        ItemStack item = p.getStackInHand(mao);
        ServerWorld mundo = (ServerWorld) getWorld();
        if (chefe()) {
            enviar("nada que vc me der vai me fazer parar");
        } else if (item.isOf(Items.PAPER) && item.hasCustomName()) {
            item.decrement(1);
            enviar(frase(Falas.CARTA, p));
            sumir(mundo);
        } else if (item.isFood()) {
            item.decrement(1);
            amigo = p.getUuid();
            tregua = 1800;
            setTarget(null);
            heal(8);
            mundo.spawnParticles(ParticleTypes.HEART, getX(), getY() + 2, getZ(), 6, 0.4, 0.3, 0.4, 0);
            enviar(frase(Falas.COMIDA, p));
        } else if (item.isIn(ItemTags.SMALL_FLOWERS)) {
            item.decrement(1);
            enviar(frase(Falas.FLOR, p));
        } else falar(Falas.TOQUE, p);
        return ActionResult.SUCCESS;
    }

    private void sumir(ServerWorld mundo) {
        mundo.spawnParticles(ParticleTypes.POOF, getX(), getY() + 1, getZ(), 30, 0.3, 0.6, 0.3, 0.02);
        discard();
    }

    @Override
    public boolean onKilledOther(ServerWorld mundo, LivingEntity outro) {
        if (outro instanceof PlayerEntity p) enviar(frase(Falas.MATEI, p));
        return super.onKilledOther(mundo, outro);
    }

    @Override
    public void onDeath(DamageSource fonte) {
        if (!getWorld().isClient) {
            enviar(frase(Falas.MORTE, null));
            List<Invasor> perto = aliados(16);
            if (!perto.isEmpty())
                perto.get(0).depois(25, Falas.uma(random, Falas.LUTO).replace("{n}", nick()));
        }
        super.onDeath(fonte);
    }

    @Override
    public boolean canImmediatelyDespawn(double distancia) {
        return false;
    }
}
