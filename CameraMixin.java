package com.exemplo.incursao.mixin;

import com.exemplo.incursao.NaveVoadora;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** Afasta a câmera em terceira pessoa para a nave caber na tela. */
@Mixin(Camera.class)
public class CameraMixin {
    @ModifyArg(method = "update", require = 0,
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/Camera;clipToSpace(D)D"))
    private double maisLonge(double distancia) {
        var p = MinecraftClient.getInstance().player;
        return p != null && p.getVehicle() instanceof NaveVoadora ? 9.0 : distancia;
    }
}
