package com.exemplo.incursao.client;

import net.minecraft.client.model.Dilation;
import net.minecraft.client.model.ModelData;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.model.ModelPartBuilder;
import net.minecraft.client.model.ModelTransform;
import net.minecraft.client.model.TexturedModelData;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;

/** Cinco anéis dourados em cada braço, por cima da skin. */
public final class AneisModelo {
    private static final Identifier TEXTURA = new Identifier("incursao", "textures/entity/skin_aneis.png");
    private static final ModelPart DIREITA = braco(-3f, 4f), DIREITA_FINA = braco(-2f, 3f),
            ESQUERDA = braco(-1f, 4f), ESQUERDA_FINA = braco(-1f, 3f);

    private static ModelPart braco(float x, float largura) {
        ModelData data = new ModelData();
        for (int i = 0; i < 5; i++)
            data.getRoot().addChild("anel" + i, ModelPartBuilder.create().uv(0, 0)
                    .cuboid(x, 2.4f + i * 1.5f, -2f, largura, 0.3f, 4f, new Dilation(0.4f)), ModelTransform.NONE);
        return TexturedModelData.of(data, 32, 32).createModel();
    }

    public static void desenhar(PlayerEntityModel<?> modelo, AbstractClientPlayerEntity p, boolean direita,
                                MatrixStack m, VertexConsumerProvider v) {
        boolean fina = p.getModel().equals("slim");
        ModelPart aneis = direita ? (fina ? DIREITA_FINA : DIREITA) : (fina ? ESQUERDA_FINA : ESQUERDA);
        m.push();
        (direita ? modelo.rightArm : modelo.leftArm).rotate(m);
        // luz máxima: os anéis brilham no escuro
        aneis.render(m, v.getBuffer(RenderLayer.getEntityCutoutNoCull(TEXTURA)),
                LightmapTextureManager.MAX_LIGHT_COORDINATE, OverlayTexture.DEFAULT_UV);
        m.pop();
    }
}
