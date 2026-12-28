package com.exemplo.incursao.mixin;

import com.exemplo.incursao.NaveVoadora;
import com.exemplo.incursao.client.Colisao;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** Afasta a câmera em terceira pessoa para a nave caber na tela. */
@Mixin(Camera.class)
public abstract class CameraMixin {
    @Shadow protected abstract void setRotation(float yaw, float pitch);
    @Shadow public abstract float getYaw();
    @Shadow public abstract float getPitch();

    /** A tela treme durante a colisão; você continua no controle. */
    @Inject(method = "update", at = @At("TAIL"))
    private void tremer(CallbackInfo ci) {
        float f = Colisao.tremor();
        if (f <= 0 || MinecraftClient.getInstance().isPaused()) return;
        double t = System.nanoTime() / 1.0e9;
        setRotation(getYaw() + f * 1.3f * (float) Math.sin(t * 47),
                getPitch() + f * 1.1f * (float) Math.sin(t * 61 + 2));
    }

    @ModifyArg(method = "update", require = 0,
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/Camera;clipToSpace(D)D"))
    private double maisLonge(double distancia) {
        var p = MinecraftClient.getInstance().player;
        return p != null && p.getVehicle() instanceof NaveVoadora ? 9.0 : distancia;
    }
}
