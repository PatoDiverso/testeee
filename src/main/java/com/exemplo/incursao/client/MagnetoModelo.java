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

/** Luvas tecnológicas do Magneto em 3D, com placas metálicas e núcleo energético roxo/azul. */
public final class MagnetoModelo {
    private static final Identifier TEXTURA = new Identifier("incursao", "textures/entity/skin_magneto.png");
    private static final ModelPart DIREITA = criar(-3f, 4f), DIREITA_FINA = criar(-2f, 3f),
            ESQUERDA = criar(-1f, 4f), ESQUERDA_FINA = criar(-1f, 3f);

    private static ModelPart criar(float x, float largura) {
        ModelData data = new ModelData();
        data.getRoot().addChild("manopla", ModelPartBuilder.create()
                // corpo blindado da luva / antebraço
                .uv(0, 0).cuboid(x, 3.0f, -2.0f, largura, 7.2f, 4.0f, new Dilation(0.42f))
                // faixa energética central (brilho roxo/azul)
                .uv(0, 12).cuboid(x - 0.15f, 5.6f, -2.15f, largura + 0.3f, 1.5f, 4.3f, new Dilation(0.28f))
                // placa dorsal elevada no antebraço
                .uv(0, 20).cuboid(x + 0.5f, 3.6f, -2.75f, largura - 1.0f, 3.8f, 0.7f, new Dilation(0.1f))
                // reforço nos nós dos dedos
                .uv(8, 22).cuboid(x - 0.1f, 8.7f, -2.2f, largura + 0.2f, 1.4f, 4.4f, new Dilation(0.15f)),
                ModelTransform.NONE);
        return TexturedModelData.of(data, 32, 32).createModel();
    }

    public static void desenhar(PlayerEntityModel<?> modelo, AbstractClientPlayerEntity p, boolean direita,
                                MatrixStack m, VertexConsumerProvider v, int luz) {
        boolean fina = p.getModel().equals("slim");
        ModelPart luva = direita ? (fina ? DIREITA_FINA : DIREITA) : (fina ? ESQUERDA_FINA : ESQUERDA);
        boolean ativo = MagnetoVfx.estaUsando(p.getUuid());
        int luzFinal = ativo ? LightmapTextureManager.MAX_LIGHT_COORDINATE : luz;
        m.push();
        (direita ? modelo.rightArm : modelo.leftArm).rotate(m);
        if (ativo) {
            float pulso = 1.0f + 0.07f * (float) Math.sin((p.age + p.getId()) * 0.7);
            m.scale(pulso, 1.0f, pulso);
        }
        luva.render(m, v.getBuffer(RenderLayer.getEntityCutoutNoCull(TEXTURA)), luzFinal, OverlayTexture.DEFAULT_UV);
        m.pop();
    }
}
