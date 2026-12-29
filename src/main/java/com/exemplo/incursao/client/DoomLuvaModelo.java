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

/**
 * Manopla do Doom detalhada:
 * - Luva de couro preta na mão com proteção nos nós dos dedos
 * - Braçadeira blindada metálica verde-aço com bordas e rebites
 * - Emblema hexagonal rúnico elevado no dorso do pulso
 * - Punho alargado estilo Latveria na base do antebraço
 * - Fenda de energia esmeralda emissiva (brilha no escuro)
 */
public final class DoomLuvaModelo {
    private static final Identifier TEXTURA = new Identifier("incursao", "textures/entity/skin_luva_doom.png");
    private static final Identifier TEXTURA_BRILHO = new Identifier("incursao", "textures/entity/skin_luva_doom_brilho.png");

    private static final ModelPart DIREITA = criarBase(-3f, 4f, true);
    private static final ModelPart DIREITA_FINA = criarBase(-2f, 3f, true);
    private static final ModelPart ESQUERDA = criarBase(-1f, 4f, false);
    private static final ModelPart ESQUERDA_FINA = criarBase(-1f, 3f, false);

    private static final ModelPart BRILHO_DIR = criarBrilho(-3f, 4f, true);
    private static final ModelPart BRILHO_DIR_FINA = criarBrilho(-2f, 3f, true);
    private static final ModelPart BRILHO_ESQ = criarBrilho(-1f, 4f, false);
    private static final ModelPart BRILHO_ESQ_FINA = criarBrilho(-1f, 3f, false);

    private static ModelPart criarBase(float x, float largura, boolean direita) {
        ModelData data = new ModelData();
        var root = data.getRoot();
        float xExterno = direita ? x - 0.68f : x + largura + 0.18f;

        // 1) Luva interna de couro preto cobrindo a mão
        root.addChild("luva", ModelPartBuilder.create().uv(0, 0)
                .cuboid(x, 7.6f, -2f, largura, 4.0f, 4f, new Dilation(0.28f)), ModelTransform.NONE);

        // 2) Nós dos dedos blindados (placa metálica esverdeada)
        root.addChild("nos", ModelPartBuilder.create().uv(32, 0)
                .cuboid(x, 8.6f, -2f, largura, 1.1f, 4f, new Dilation(0.45f, 0f, 0.45f)), ModelTransform.NONE);

        // 3) Braçadeira principal blindada do antebraço
        root.addChild("bracadeira", ModelPartBuilder.create().uv(0, 14)
                .cuboid(x, 1.9f, -2f, largura, 5.9f, 4f, new Dilation(0.42f)), ModelTransform.NONE);

        // 4) Placas laterais elevadas com rebites (frente e verso do braço)
        root.addChild("rebite_frente", ModelPartBuilder.create().uv(0, 30)
                .cuboid(x + 0.35f, 2.3f, -2.62f, largura - 0.7f, 5.1f, 0.45f), ModelTransform.NONE);
        root.addChild("rebite_tras", ModelPartBuilder.create().uv(0, 30)
                .cuboid(x + 0.35f, 2.3f, 2.17f, largura - 0.7f, 5.1f, 0.45f), ModelTransform.NONE);

        // 5) Punho alargado arredondado (cuff) com pinos laterais
        root.addChild("punho", ModelPartBuilder.create().uv(24, 14)
                .cuboid(x, 0.6f, -2f, largura, 1.5f, 4f, new Dilation(0.68f, 0.08f, 0.68f)), ModelTransform.NONE);

        // 6) Anel de transição no pulso
        root.addChild("anel_pulso", ModelPartBuilder.create().uv(24, 24)
                .cuboid(x, 7.1f, -2f, largura, 0.8f, 4f, new Dilation(0.54f, 0f, 0.54f)), ModelTransform.NONE);

        // 7) Placa do emblema hexagonal rúnico no lado externo do pulso
        root.addChild("emblema", ModelPartBuilder.create().uv(0, 42)
                .cuboid(xExterno, 6.2f, -1.5f, 0.5f, 2.8f, 3.0f), ModelTransform.NONE);

        // 8) Parafuso/pino lateral do punho alargado
        root.addChild("pino_punho", ModelPartBuilder.create().uv(16, 42)
                .cuboid(xExterno, 0.9f, -0.7f, 0.45f, 1.1f, 1.4f), ModelTransform.NONE);

        return TexturedModelData.of(data, 64, 64).createModel();
    }

    private static ModelPart criarBrilho(float x, float largura, boolean direita) {
        ModelData data = new ModelData();
        var root = data.getRoot();
        float xExterno = direita ? x - 0.60f : x + largura + 0.15f;

        // Fenda de energia esmeralda vertical no antebraço (emissiva!)
        root.addChild("fenda", ModelPartBuilder.create().uv(0, 0)
                .cuboid(xExterno, 3.1f, -0.45f, 0.45f, 2.6f, 0.9f), ModelTransform.NONE);

        // Núcleo brilhante do emblema hexagonal no pulso
        root.addChild("runa", ModelPartBuilder.create().uv(16, 0)
                .cuboid(xExterno + (direita ? -0.10f : 0.10f), 6.95f, -0.65f, 0.35f, 1.3f, 1.3f), ModelTransform.NONE);

        return TexturedModelData.of(data, 32, 16).createModel();
    }

    public static void desenhar(PlayerEntityModel<?> modelo, AbstractClientPlayerEntity p, boolean direita,
                                MatrixStack m, VertexConsumerProvider v, int luz) {
        boolean fina = p.getModel().equals("slim");
        ModelPart base = direita ? (fina ? DIREITA_FINA : DIREITA) : (fina ? ESQUERDA_FINA : ESQUERDA);
        ModelPart brilho = direita ? (fina ? BRILHO_DIR_FINA : BRILHO_DIR) : (fina ? BRILHO_ESQ_FINA : BRILHO_ESQ);
        m.push();
        (direita ? modelo.rightArm : modelo.leftArm).rotate(m);
        base.render(m, v.getBuffer(RenderLayer.getEntityCutoutNoCull(TEXTURA)), luz, OverlayTexture.DEFAULT_UV);
        brilho.render(m, v.getBuffer(RenderLayer.getEyes(TEXTURA_BRILHO)),
                LightmapTextureManager.MAX_LIGHT_COORDINATE, OverlayTexture.DEFAULT_UV);
        m.pop();
    }
}
