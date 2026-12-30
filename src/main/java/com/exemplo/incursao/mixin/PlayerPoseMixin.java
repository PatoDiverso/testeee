package com.exemplo.incursao.mixin;

import com.exemplo.incursao.client.MagnetoVfx;
import com.exemplo.incursao.client.SegurarIncursaoVfx;
import com.exemplo.incursao.client.TeiaCliente;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.render.entity.model.BipedEntityModel;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.entity.LivingEntity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Pose dramática ao segurar a incursão (inspirada na imagem de referência):
 * corpo inclinado observando o horizonte, pernas dobradas em postura firme/flutuante,
 * braços abertos/curvados canalizando a energia dos Dez Anéis.
 */
@Mixin(PlayerEntityModel.class)
public abstract class PlayerPoseMixin<T extends LivingEntity> extends BipedEntityModel<T> {
    @Shadow @Final public ModelPart leftSleeve;
    @Shadow @Final public ModelPart rightSleeve;
    @Shadow @Final public ModelPart leftPants;
    @Shadow @Final public ModelPart rightPants;
    @Shadow @Final public ModelPart jacket;

    protected PlayerPoseMixin(ModelPart root) {
        super(root);
    }

    @Inject(method = "setAngles(Lnet/minecraft/entity/LivingEntity;FFFFF)V", at = @At("TAIL"))
    private void poseSegurarIncursao(T entidade, float limbAngle, float limbDistance,
                                     float animationProgress, float headYaw, float headPitch, CallbackInfo ci) {
        // Cambalhota acrobática do duplo pulo do Homem-Aranha
        float flip = TeiaCliente.progressoCambalhota(entidade.getUuid());
        if (flip >= 0f) {
            float ang = flip * (float) (Math.PI * 2.0);
            this.body.pitch = ang * 0.25f;
            this.rightArm.pitch = -2.2f + (float) Math.sin(ang) * 0.8f;
            this.leftArm.pitch = -2.2f - (float) Math.sin(ang) * 0.8f;
            this.rightLeg.pitch = -0.95f;
            this.leftLeg.pitch = -0.95f;
            this.rightSleeve.copyTransform(this.rightArm);
            this.leftSleeve.copyTransform(this.leftArm);
            this.rightPants.copyTransform(this.rightLeg);
            this.leftPants.copyTransform(this.leftLeg);
            this.jacket.copyTransform(this.body);
            return;
        }
        if (MagnetoVfx.estaUsando(entidade.getUuid())) {
            int tipo = MagnetoVfx.tipoAtivo(entidade.getUuid());
            float respiro = (float) Math.sin(animationProgress * 0.25f) * 0.06f;
            boolean ult = tipo == 5 || tipo == 4;
            this.rightArm.pitch = (ult ? -2.25f : -1.45f) + respiro;
            this.rightArm.yaw = -0.25f;
            this.rightArm.roll = ult ? 0.65f : 0.28f;
            this.leftArm.pitch = (ult ? -2.25f : -1.45f) - respiro;
            this.leftArm.yaw = 0.25f;
            this.leftArm.roll = ult ? -0.65f : -0.28f;
            if (ult) {
                this.body.pitch = -0.14f;
                this.head.pitch = -0.35f;
                this.leftLeg.pitch = 0.28f;
                this.rightLeg.pitch = -0.22f;
                this.hat.copyTransform(this.head);
                this.jacket.copyTransform(this.body);
                this.rightPants.copyTransform(this.rightLeg);
                this.leftPants.copyTransform(this.leftLeg);
            }
            this.rightSleeve.copyTransform(this.rightArm);
            this.leftSleeve.copyTransform(this.leftArm);
            return;
        }
        if (!SegurarIncursaoVfx.estaSegurando(entidade.getUuid())) return;

        float respiro = (float) Math.sin(animationProgress * 0.22f) * 0.06f;
        float vibra = (float) Math.sin(animationProgress * 0.55f) * 0.03f;

        // Torso inclinado levemente para frente encarando o impacto luminoso
        this.body.pitch = 0.26f + respiro * 0.5f;
        this.body.yaw = -0.22f;
        this.body.roll = 0.05f;

        // Cabeça erguida olhando para a colisão dos anéis no céu
        this.head.pitch = -0.30f + respiro * 0.3f;
        this.head.yaw = (float) Math.toRadians(headYaw) * 0.3f + 0.16f;
        this.hat.copyTransform(this.head);

        // Braço direito pendente/curvado levemente ao lado, mão aberta diante da onda de choque
        this.rightArm.pitch = -0.32f + respiro + vibra;
        this.rightArm.yaw = -0.28f;
        this.rightArm.roll = 0.52f + vibra;

        // Braço esquerdo erguido à frente em direção ao núcleo da incursão (silhueta da foto)
        this.leftArm.pitch = -1.25f - respiro + vibra;
        this.leftArm.yaw = 0.32f;
        this.leftArm.roll = -0.28f - vibra;

        // Pernas dobradas em postura de equilíbrio/flutuação frente ao impacto
        this.leftLeg.pitch = -0.62f + respiro * 0.4f;
        this.leftLeg.yaw = -0.08f;
        this.leftLeg.roll = -0.05f;

        this.rightLeg.pitch = 0.44f - respiro * 0.4f;
        this.rightLeg.yaw = 0.10f;
        this.rightLeg.roll = 0.06f;

        // Mantém as camadas externas (mangas, calças e jaqueta) perfeitamente alinhadas
        this.rightSleeve.copyTransform(this.rightArm);
        this.leftSleeve.copyTransform(this.leftArm);
        this.rightPants.copyTransform(this.rightLeg);
        this.leftPants.copyTransform(this.leftLeg);
        this.jacket.copyTransform(this.body);
    }
}
