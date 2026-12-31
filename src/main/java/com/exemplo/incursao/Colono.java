package com.exemplo.incursao;

import java.util.Optional;
import java.util.UUID;
import net.fabricmc.fabric.api.object.builder.v1.entity.*;
import net.minecraft.entity.*;
import net.minecraft.entity.ai.goal.*;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.data.*;
import net.minecraft.entity.mob.*;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.*;
import net.minecraft.world.World;

public final class Colono extends PathAwareEntity {
    public static EntityType<Colono> TIPO;
    private static final TrackedData<Optional<UUID>> ORIGINAL=DataTracker.registerData(Colono.class,TrackedDataHandlerRegistry.OPTIONAL_UUID);
    public Colono(EntityType<? extends PathAwareEntity> t,World w){super(t,w);}
    static void registrar(){
        TIPO=Registry.register(Registries.ENTITY_TYPE,Battleworld.id("colono"),
            FabricEntityTypeBuilder.create(SpawnGroup.CREATURE,Colono::new).dimensions(EntityDimensions.fixed(.6f,1.8f)).build());
        FabricDefaultAttributeRegistry.register(TIPO,MobEntity.createMobAttributes()
            .add(EntityAttributes.GENERIC_MAX_HEALTH,22).add(EntityAttributes.GENERIC_MOVEMENT_SPEED,.27)
            .add(EntityAttributes.GENERIC_FOLLOW_RANGE,40).add(EntityAttributes.GENERIC_ATTACK_DAMAGE,3));
    }
    @Override protected void initDataTracker(){super.initDataTracker();dataTracker.startTracking(ORIGINAL,Optional.empty());}
    public Optional<UUID> original(){return dataTracker.get(ORIGINAL);}
    void identificar(UUID u){dataTracker.set(ORIGINAL,Optional.of(u));}
    @Override protected void initGoals(){
        goalSelector.add(0,new SwimGoal(this));
        goalSelector.add(1,new MeleeAttackGoal(this,1.15,true));
        goalSelector.add(6,new LookAroundGoal(this));
    }
    @Override public void writeCustomDataToNbt(NbtCompound n){super.writeCustomDataToNbt(n);original().ifPresent(u->n.putUuid("Original",u));}
    @Override public void readCustomDataFromNbt(NbtCompound n){super.readCustomDataFromNbt(n);if(n.containsUuid("Original"))identificar(n.getUuid("Original"));}
}
