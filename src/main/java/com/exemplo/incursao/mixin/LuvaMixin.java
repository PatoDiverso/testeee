package com.exemplo.incursao.mixin;

import com.exemplo.incursao.AneisPoderes;
import com.exemplo.incursao.DoomPoderes;
import com.exemplo.incursao.client.DoomLuvaModelo;
import com.exemplo.incursao.MagnetoPoderes;
import com.exemplo.incursao.Teia;
import com.exemplo.incursao.client.AneisModelo;
import com.exemplo.incursao.client.LuvaModelo;
import com.exemplo.incursao.client.MagnetoModelo;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.PlayerEntityRenderer;
import net.minecraft.client.util.math.MatrixStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Mostra a luva e os anéis também na mão em primeira pessoa. */
@Mixin(PlayerEntityRenderer.class)
public class LuvaMixin {
    @Inject(method = "renderRightArm", at = @At("TAIL"))
    private void direita(MatrixStack m, VertexConsumerProvider v, int luz, AbstractClientPlayerEntity p, CallbackInfo ci) {
        if (DoomPoderes.equipado(p))
            DoomLuvaModelo.desenhar(((PlayerEntityRenderer) (Object) this).getModel(), p, true, m, v, luz);
        if (Teia.equipado(p))
            LuvaModelo.desenhar(((PlayerEntityRenderer) (Object) this).getModel(), p, true, m, v, luz);
        if (AneisPoderes.equipado(p))
            AneisModelo.desenhar(((PlayerEntityRenderer) (Object) this).getModel(), p, true, m, v);
        if (MagnetoPoderes.equipado(p))
            MagnetoModelo.desenhar(((PlayerEntityRenderer) (Object) this).getModel(), p, true, m, v, luz);
    }

    @Inject(method = "renderLeftArm", at = @At("TAIL"))
    private void esquerda(MatrixStack m, VertexConsumerProvider v, int luz, AbstractClientPlayerEntity p, CallbackInfo ci) {
        if (DoomPoderes.equipado(p))
            DoomLuvaModelo.desenhar(((PlayerEntityRenderer) (Object) this).getModel(), p, false, m, v, luz);
        if (Teia.equipado(p))
            LuvaModelo.desenhar(((PlayerEntityRenderer) (Object) this).getModel(), p, false, m, v, luz);
        if (AneisPoderes.equipado(p))
            AneisModelo.desenhar(((PlayerEntityRenderer) (Object) this).getModel(), p, false, m, v);
        if (MagnetoPoderes.equipado(p))
            MagnetoModelo.desenhar(((PlayerEntityRenderer) (Object) this).getModel(), p, false, m, v, luz);
    }
}
