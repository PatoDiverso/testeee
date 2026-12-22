package com.exemplo.incursao.mixin;

import com.exemplo.incursao.client.IncursaoClient;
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
        float p = IncursaoClient.progresso;
        if (p >= 0) cir.setReturnValue(cir.getReturnValue().lerp(new Vec3d(0.12, 0.11, 0.11), p));
    }

    @Inject(method = "getSkyColor", at = @At("RETURN"), cancellable = true)
    private void ceuVermelho(Vec3d camera, float delta, CallbackInfoReturnable<Vec3d> cir) {
        float p = IncursaoClient.progresso;
        if (p < 0) return;
        Vec3d fim = new Vec3d(0.35, 0.04, 0.05).lerp(new Vec3d(0.09, 0.09, 0.10), p);
        cir.setReturnValue(cir.getReturnValue().lerp(fim, 0.4 + 0.6 * p));
    }
}
