package com.exemplo.incursao;

import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricEntityTypeBuilder;
import net.minecraft.block.Blocks;
import net.minecraft.entity.EntityDimensions;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.entity.ai.goal.*;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

/** Um "jogador" da outra Terra: persegue, faz pontes, sobe e fala no chat. */
public class Invasor extends HostileEntity {
    public static EntityType<Invasor> TIPO;
    private static final String[] NOMES = {"Alex_77", "PedroMG", "Lia", "xX_Rafa_Xx", "BiaCraft"};
    private static final String[] FALAS = {"achei vc", "desculpa, é a minha casa ou a sua",
            "não destrói a bomba pfv", "alguém traz mais bloco", "minha base já era, a sua tbm vai"};

    public Invasor(EntityType<? extends HostileEntity> tipo, World mundo) {
        super(tipo, mundo);
    }

    static void registrar() {
        TIPO = Registry.register(Registries.ENTITY_TYPE, new Identifier("incursao", "invasor"),
                FabricEntityTypeBuilder.create(SpawnGroup.MONSTER, Invasor::new)
                        .dimensions(EntityDimensions.fixed(0.6f, 1.8f)).build());
        FabricDefaultAttributeRegistry.register(TIPO, HostileEntity.createHostileAttributes()
                .add(EntityAttributes.GENERIC_MOVEMENT_SPEED, 0.3)
                .add(EntityAttributes.GENERIC_ATTACK_DAMAGE, 4));
    }

    @Override
    protected void initGoals() {
        goalSelector.add(0, new SwimGoal(this));
        goalSelector.add(2, new MeleeAttackGoal(this, 1.0, true));
        goalSelector.add(5, new WanderAroundFarGoal(this, 0.8));
        goalSelector.add(6, new LookAtEntityGoal(this, PlayerEntity.class, 16f));
        targetSelector.add(1, new ActiveTargetGoal<>(this, PlayerEntity.class, false));
    }

    @Override
    protected void mobTick() {
        super.mobTick();
        ServerWorld mundo = (ServerWorld) getWorld();
        LivingEntity alvo = getTarget();
        if (alvo != null && age % 10 == 0) {
            BlockPos frente = getBlockPos().offset(getHorizontalFacing()).down();
            if (alvo.getY() > getY() + 2 && isOnGround() && squaredDistanceTo(alvo.getX(), getY(), alvo.getZ()) < 16) {
                BlockPos pe = getBlockPos(); // pilar para alcançar o alvo
                requestTeleport(getX(), getY() + 1, getZ());
                colocar(mundo, pe);
            } else if (alvo.getY() >= getY() - 1 && isOnGround()
                    && mundo.getBlockState(frente).isAir() && mundo.getBlockState(frente.down()).isAir()) {
                colocar(mundo, frente); // ponte
            }
        }
        if (age % 600 == 100) {
            String nome = NOMES[Math.floorMod(getUuid().hashCode(), NOMES.length)];
            Text msg = Text.literal("<" + nome + "> " + FALAS[random.nextInt(FALAS.length)]);
            for (ServerPlayerEntity p : mundo.getPlayers())
                if (p.squaredDistanceTo(this) < 64 * 64) p.sendMessage(msg, false);
        }
    }

    private void colocar(ServerWorld mundo, BlockPos pos) {
        if (!mundo.getBlockState(pos).isReplaceable()) return;
        swingHand(Hand.MAIN_HAND);
        if (mundo.getRegistryKey() == World.OVERWORLD) // é desfeito no fim da incursão
            Melancolia.trocar(mundo, pos, Blocks.COBBLESTONE.getDefaultState());
        else mundo.setBlockState(pos, Blocks.COBBLESTONE.getDefaultState());
    }

    @Override
    public boolean canImmediatelyDespawn(double distancia) {
        return false;
    }
}
