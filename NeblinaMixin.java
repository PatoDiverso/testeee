package com.exemplo.incursao.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.BackgroundRenderer;
import net.minecraft.client.render.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Neblina azul-esverdeada na dimensão da Árvore da Vida. */
@Mixin(BackgroundRenderer.class)
public class NeblinaMixin {
    @Inject(method = "applyFog", at = @At("TAIL"))
    private static void neblinaVerde(Camera camera, BackgroundRenderer.FogType tipo, float distancia,
                                     boolean densa, float delta, CallbackInfo ci) {
        var mundo = MinecraftClient.getInstance().world;
        if (mundo == null || !mundo.getRegistryKey().getValue().toString().equals("incursao:arquivo")) return;
        RenderSystem.setShaderFogStart(20);
        RenderSystem.setShaderFogEnd(300);
        RenderSystem.setShaderFogColor(0.07f, 0.36f, 0.42f);
    }
}
