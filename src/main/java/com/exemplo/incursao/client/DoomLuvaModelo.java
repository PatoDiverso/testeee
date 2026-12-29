package com.exemplo.incursao.client;

import net.minecraft.client.model.Dilation;
import net.minecraft.client.model.ModelData;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.model.ModelPartBuilder;
import net.minecraft.client.model.ModelTransform;
import net.minecraft.client.model.TexturedModelData;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;

/** A luva cinza de anéis amarelos, desenhada por cima da mão da skin. */
public final class DoomLuvaModelo {
    private static final Identifier TEXTURA = new Identifier("incursao", "textures/entity/skin_luva_doom.png");
    private static final ModelPart DIREITA = mao(-3f, 4f), DIREITA_FINA = mao(-2f, 3f),
            ESQUERDA = mao(-1f, 4f), ESQUERDA_FINA = mao(-1f, 3f);

    private static ModelPart mao(float x, float largura) {
        ModelData data = new ModelData();
        data.getRoot().addChild("luva", ModelPartBuilder.create().uv(0, 0)
                .cuboid(x, 6f, -2f, largura, 4f, 4f, new Dilation(0.35f)), ModelTransform.NONE);
        for (int i = 0; i < 3; i++) // anéis
            data.getRoot().addChild("anel" + i, ModelPartBuilder.create().uv(0, 16)
                    .cuboid(x, 6.2f + i * 1.5f, -2f, largura, 0.6f, 4f, new Dilation(0.6f, 0f, 0.6f)), ModelTransform.NONE);
        return TexturedModelData.of(data, 32, 32).createModel();
    }

    public static void desenhar(PlayerEntityModel<?> modelo, AbstractClientPlayerEntity p, boolean direita,
                                MatrixStack m, VertexConsumerProvider v, int luz) {
        boolean fina = p.getModel().equals("slim");
        ModelPart luva = direita ? (fina ? DIREITA_FINA : DIREITA) : (fina ? ESQUERDA_FINA : ESQUERDA);
        m.push();
        (direita ? modelo.rightArm : modelo.leftArm).rotate(m);
        luva.render(m, v.getBuffer(RenderLayer.getEntityCutoutNoCull(TEXTURA)), luz, OverlayTexture.DEFAULT_UV);
        m.pop();
    }
}
