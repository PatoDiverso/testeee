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

/** Traje 3D completo do Homem-Aranha (cabeça com olhos brancos emissivos, tronco, braços e pernas). */
public final class AranhaTrajeModelo {
    private static final Identifier TEXTURA = new Identifier("incursao", "textures/entity/skin_traje_aranha.png");
    private static final Identifier OLHOS = new Identifier("incursao", "textures/entity/skin_traje_aranha_olhos.png");

    private static final ModelPart CABECA, TRONCO, BRACO_DIR, BRACO_ESQ, PERNA_DIR, PERNA_ESQ, OLHOS_PARTE;

    static {
        Dilation d = new Dilation(0.26f);
        Dilation dOlhos = new Dilation(0.30f);

        ModelData mc = new ModelData();
        mc.getRoot().addChild("cabeca", ModelPartBuilder.create().uv(0, 0)
                .cuboid(-4f, -8f, -4f, 8f, 8f, 8f, d), ModelTransform.NONE);
        CABECA = TexturedModelData.of(mc, 64, 64).createModel();

        ModelData mo = new ModelData();
        mo.getRoot().addChild("olhos", ModelPartBuilder.create().uv(0, 0)
                .cuboid(-4f, -8f, -4f, 8f, 8f, 8f, dOlhos), ModelTransform.NONE);
        OLHOS_PARTE = TexturedModelData.of(mo, 64, 64).createModel();

        ModelData mt = new ModelData();
        mt.getRoot().addChild("tronco", ModelPartBuilder.create().uv(16, 16)
                .cuboid(-4f, 0f, -2f, 8f, 12f, 4f, d), ModelTransform.NONE);
        TRONCO = TexturedModelData.of(mt, 64, 64).createModel();

        ModelData mbd = new ModelData();
        mbd.getRoot().addChild("bd", ModelPartBuilder.create().uv(40, 16)
                .cuboid(-3f, -2f, -2f, 4f, 12f, 4f, d), ModelTransform.NONE);
        BRACO_DIR = TexturedModelData.of(mbd, 64, 64).createModel();

        ModelData mbe = new ModelData();
        mbe.getRoot().addChild("be", ModelPartBuilder.create().uv(32, 48)
                .cuboid(-1f, -2f, -2f, 4f, 12f, 4f, d), ModelTransform.NONE);
        BRACO_ESQ = TexturedModelData.of(mbe, 64, 64).createModel();

        ModelData mpd = new ModelData();
        mpd.getRoot().addChild("pd", ModelPartBuilder.create().uv(0, 16)
                .cuboid(-2f, 0f, -2f, 4f, 12f, 4f, d), ModelTransform.NONE);
        PERNA_DIR = TexturedModelData.of(mpd, 64, 64).createModel();

        ModelData mpe = new ModelData();
        mpe.getRoot().addChild("pe", ModelPartBuilder.create().uv(16, 48)
                .cuboid(-2f, 0f, -2f, 4f, 12f, 4f, d), ModelTransform.NONE);
        PERNA_ESQ = TexturedModelData.of(mpe, 64, 64).createModel();
    }

    public static void desenhar(PlayerEntityModel<?> modelo, AbstractClientPlayerEntity p,
                                MatrixStack m, VertexConsumerProvider v, int luz) {
        var vc = v.getBuffer(RenderLayer.getEntityCutoutNoCull(TEXTURA));
        var vcOlhos = v.getBuffer(RenderLayer.getEyes(OLHOS));

        parte(modelo.head, CABECA, m, vc, luz);
        parte(modelo.head, OLHOS_PARTE, m, vcOlhos, LightmapTextureManager.MAX_LIGHT_COORDINATE);
        parte(modelo.body, TRONCO, m, vc, luz);
        parte(modelo.rightArm, BRACO_DIR, m, vc, luz);
        parte(modelo.leftArm, BRACO_ESQ, m, vc, luz);
        parte(modelo.rightLeg, PERNA_DIR, m, vc, luz);
        parte(modelo.leftLeg, PERNA_ESQ, m, vc, luz);
    }

    private static void parte(ModelPart ref, ModelPart alvo, MatrixStack m,
                              net.minecraft.client.render.VertexConsumer vc, int luz) {
        m.push();
        ref.rotate(m);
        alvo.render(m, vc, luz, OverlayTexture.DEFAULT_UV);
        m.pop();
    }
}
