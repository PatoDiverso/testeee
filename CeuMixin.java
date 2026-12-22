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
    @Inject(method = "getSkyColor", at = @At("RETURN"), cancellable = true)
    private void ceuVermelho(Vec3d camera, float delta, CallbackInfoReturnable<Vec3d> cir) {
        float p = IncursaoClient.progresso;
        if (p >= 0) cir.setReturnValue(cir.getReturnValue().lerp(new Vec3d(0.55, 0.05, 0.08), 0.25 + 0.75 * p));
    }
}
