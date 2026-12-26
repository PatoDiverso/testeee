package com.exemplo.incursao;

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
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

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

    static void registrar() {
        Registry.register(Registries.ENTITY_TYPE, new Identifier("incursao", "nave_voadora"), TIPO);
    }

    /** Coloca uma nave ao lado do console, se não houver outra por perto. */
    static void garantir(ServerWorld mundo, BlockPos console) {
        if (!mundo.getEntitiesByType(TIPO, e -> e.squaredDistanceTo(Vec3d.ofCenter(console)) < 256).isEmpty()) return;
        NaveVoadora nave = TIPO.create(mundo);
        if (nave == null) return;
        nave.refreshPositionAndAngles(console.getX() + 4.5, console.getY() + 1, console.getZ() + 0.5, 0, 0);
        mundo.spawnEntity(nave);
    }

    @Override
    public void tick() {
        super.tick();
        if (isLogicalSideForUpdatingMovement()) {
            if (getControllingPassenger() instanceof PlayerEntity p) {
                setYaw(p.getYaw());
                Vec3d alvo = p.getRotationVector().multiply(p.forwardSpeed * 0.9);
                setVelocity(getVelocity().lerp(alvo, 0.15));
            } else {
                setVelocity(getVelocity().x * 0.8, -0.12, getVelocity().z * 0.8); // desce devagar
            }
            move(MovementType.SELF, getVelocity());
        }
        if (!getWorld().isClient && getY() > ALTURA_ESPACO
                && getControllingPassenger() instanceof ServerPlayerEntity p) {
            if (Missao.decolarDaNave(p)) {
                p.stopRiding();
                discard();
            } else if (age % 40 == 0) {
                p.sendMessage(net.minecraft.text.Text.literal("§7A rota para o espaço está fechada."), true);
            }
        }
    }

    @Override
    public ActionResult interact(PlayerEntity player, Hand hand) {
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
        if (!getWorld().isClient && passageiro instanceof LivingEntity l) // sair no ar não mata
            l.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOW_FALLING, 200));
    }

    @Override
    public double getMountedHeightOffset() { return 0.9; }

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
