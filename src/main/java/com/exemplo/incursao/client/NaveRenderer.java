package com.exemplo.incursao.client;

import com.exemplo.incursao.NaveVoadora;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.EntityRenderer;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.render.entity.model.EntityModelLayer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.RotationAxis;

final class NaveRenderer extends EntityRenderer<NaveVoadora> {
    static final EntityModelLayer CAMADA = new EntityModelLayer(new Identifier("incursao", "nave"), "main");
    private static final Identifier TEXTURA = new Identifier("incursao", "textures/entity/skin_nave.png");
    private final NaveModel<NaveVoadora> modelo;

    NaveRenderer(EntityRendererFactory.Context ctx) {
        super(ctx);
        modelo = new NaveModel<>(ctx.getPart(CAMADA));
    }

    @Override
    public void render(NaveVoadora nave, float yaw, float delta, MatrixStack m, VertexConsumerProvider v, int luz) {
        m.push();
        m.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(180f - yaw));
        m.translate(0f, 0.7f, 0f);
        var mc = net.minecraft.client.MinecraftClient.getInstance();
        boolean reta = mc.options.getPerspective().isFirstPerson() && nave.getFirstPassenger() == mc.player;
        float inclina = reta ? 0 : Math.max(-35f, Math.min(35f, nave.getPitch(delta)));
        m.multiply(RotationAxis.POSITIVE_X.rotationDegrees(-inclina));
        // inclina nas curvas
        float curva = net.minecraft.util.math.MathHelper.wrapDegrees(nave.getYaw() - nave.prevYaw);
        m.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(reta ? 0 : Math.max(-25f, Math.min(25f, curva * 3f))));
        m.translate(0f, -0.7f, 0f);
        m.scale(-1f, -1f, 1f);
        m.translate(0f, -1.501f, 0f);
        modelo.render(m, v.getBuffer(modelo.getLayer(TEXTURA)), luz, OverlayTexture.DEFAULT_UV, 1f, 1f, 1f, 1f);
        m.pop();
        super.render(nave, yaw, delta, m, v, luz);
    }

    @Override
    public Identifier getTexture(NaveVoadora nave) { return TEXTURA; }
}
