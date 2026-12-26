package com.exemplo.incursao.mixin;

import com.exemplo.incursao.client.Atmosfera;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.math.Vec3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ClientWorld.class)
public class CeuMixin {
    @Inject(method = "getCloudsColor", at = @At("RETURN"), cancellable = true)
    private void nuvensDeCinza(float delta, CallbackInfoReturnable<Vec3d> cir) {
        cir.setReturnValue(Atmosfera.nuvens(cir.getReturnValue()));
    }

    @Inject(method = "getSkyColor", at = @At("RETURN"), cancellable = true)
    private void ceuVermelho(Vec3d camera, float delta, CallbackInfoReturnable<Vec3d> cir) {
        cir.setReturnValue(Atmosfera.ceu(cir.getReturnValue()));
    }
}
