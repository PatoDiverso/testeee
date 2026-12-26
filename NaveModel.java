package com.exemplo.incursao.client;

import net.minecraft.client.model.*;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.entity.model.EntityModel;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.Entity;

public class NaveModel<T extends Entity> extends EntityModel<T> {
    private final ModelPart root;

    public NaveModel(ModelPart root) { this.root = root; }

    public static TexturedModelData getTexturedModelData() {
        ModelData data = new ModelData();
        ModelPartData root = data.getRoot();
        root.addChild("quilha", ModelPartBuilder.create().uv(0, 0).cuboid(-6.0f, 20f, -17.0f, 12, 3, 34), ModelTransform.NONE);
        root.addChild("piso", ModelPartBuilder.create().uv(92, 0).cuboid(-8.0f, 17f, -18.0f, 16, 3, 36), ModelTransform.NONE);
        root.addChild("borda_e", ModelPartBuilder.create().uv(0, 39).cuboid(-11.0f, 8f, -16.0f, 4, 12, 32), ModelTransform.NONE);
        root.addChild("borda_d", ModelPartBuilder.create().uv(72, 39).cuboid(7.0f, 8f, -16.0f, 4, 12, 32), ModelTransform.NONE);
        root.addChild("ombro_e", ModelPartBuilder.create().uv(144, 39).cuboid(-9.5f, 6f, -11.0f, 3, 2, 22), ModelTransform.NONE);
        root.addChild("ombro_d", ModelPartBuilder.create().uv(194, 39).cuboid(6.5f, 6f, -11.0f, 3, 2, 22), ModelTransform.NONE);
        root.addChild("traseira", ModelPartBuilder.create().uv(0, 83).cuboid(-7.0f, 4f, 8.0f, 14, 13, 10), ModelTransform.NONE);
        root.addChild("dorso", ModelPartBuilder.create().uv(48, 83).cuboid(-4.0f, 1f, 8.0f, 8, 3, 10), ModelTransform.NONE);
        root.addChild("encosto", ModelPartBuilder.create().uv(84, 83).cuboid(-5.0f, 3f, 6.0f, 10, 14, 2), ModelTransform.NONE);
        root.addChild("painel", ModelPartBuilder.create().uv(108, 83).cuboid(-7.0f, 8f, -10.5f, 14, 9, 3), ModelTransform.NONE);
        root.addChild("tela", ModelPartBuilder.create().uv(142, 83).cuboid(-3.0f, 8f, -7.5f, 6, 3, 1), ModelTransform.NONE);
        root.addChild("nariz1", ModelPartBuilder.create().uv(156, 83).cuboid(-8.0f, 9f, -19.5f, 16, 10, 9), ModelTransform.NONE);
        root.addChild("nariz2", ModelPartBuilder.create().uv(206, 83).cuboid(-6.0f, 11f, -26.5f, 12, 8, 7), ModelTransform.NONE);
        root.addChild("nariz3", ModelPartBuilder.create().uv(0, 106).cuboid(-4.0f, 13f, -31.5f, 8, 5, 5), ModelTransform.NONE);
        root.addChild("bico", ModelPartBuilder.create().uv(26, 106).cuboid(-1.5f, 14f, -37.0f, 3, 3, 6), ModelTransform.NONE);
        root.addChild("parabrisa", ModelPartBuilder.create().uv(44, 106).cuboid(-6.0f, 4f, -11.5f, 12, 4, 1), ModelTransform.NONE);
        root.addChild("faixa", ModelPartBuilder.create().uv(70, 106).cuboid(-3.0f, 8f, -26.0f, 6, 1, 14), ModelTransform.NONE);
        root.addChild("asa1_e", ModelPartBuilder.create().uv(110, 106).cuboid(-21.0f, 15f, -3.0f, 10, 3, 20), ModelTransform.NONE);
        root.addChild("asa1_d", ModelPartBuilder.create().uv(170, 106).cuboid(11.0f, 15f, -3.0f, 10, 3, 20), ModelTransform.NONE);
        root.addChild("asa2_e", ModelPartBuilder.create().uv(0, 129).cuboid(-27.0f, 15f, 3.0f, 6, 2, 14), ModelTransform.NONE);
        root.addChild("asa2_d", ModelPartBuilder.create().uv(40, 129).cuboid(21.0f, 15f, 3.0f, 6, 2, 14), ModelTransform.NONE);
        root.addChild("ponta_e", ModelPartBuilder.create().uv(80, 129).cuboid(-29.0f, 11f, 5.0f, 2, 8, 12), ModelTransform.NONE);
        root.addChild("ponta_d", ModelPartBuilder.create().uv(108, 129).cuboid(27.0f, 11f, 5.0f, 2, 8, 12), ModelTransform.NONE);
        root.addChild("canhao_e", ModelPartBuilder.create().uv(136, 129).cuboid(-23.0f, 16f, -8.0f, 2, 2, 16), ModelTransform.NONE);
        root.addChild("canhao_d", ModelPartBuilder.create().uv(172, 129).cuboid(21.0f, 16f, -8.0f, 2, 2, 16), ModelTransform.NONE);
        root.addChild("leme_e", ModelPartBuilder.create().uv(208, 129).cuboid(-10.0f, -5f, 11.0f, 2, 11, 8), ModelTransform.NONE);
        root.addChild("leme_d", ModelPartBuilder.create().uv(228, 129).cuboid(8.0f, -5f, 11.0f, 2, 11, 8), ModelTransform.NONE);
        root.addChild("turbina_e", ModelPartBuilder.create().uv(0, 149).cuboid(-12.0f, 8f, 17.0f, 10, 10, 10), ModelTransform.NONE);
        root.addChild("turbina_d", ModelPartBuilder.create().uv(40, 149).cuboid(2.0f, 8f, 17.0f, 10, 10, 10), ModelTransform.NONE);
        root.addChild("bocal_e", ModelPartBuilder.create().uv(80, 149).cuboid(-11.0f, 9f, 27.0f, 8, 8, 2), ModelTransform.NONE);
        root.addChild("bocal_d", ModelPartBuilder.create().uv(100, 149).cuboid(3.0f, 9f, 27.0f, 8, 8, 2), ModelTransform.NONE);
        root.addChild("chama_e", ModelPartBuilder.create().uv(120, 149).cuboid(-9.0f, 11f, 29.0f, 4, 4, 2), ModelTransform.NONE);
        root.addChild("chama_d", ModelPartBuilder.create().uv(132, 149).cuboid(5.0f, 11f, 29.0f, 4, 4, 2), ModelTransform.NONE);
        return TexturedModelData.of(data, 256, 256);
    }

    @Override
    public void setAngles(T entity, float limbAngle, float limbDistance, float progress, float headYaw, float headPitch) {}

    @Override
    public void render(MatrixStack matrices, VertexConsumer vertices, int light, int overlay, float r, float g, float b, float a) {
        root.render(matrices, vertices, light, overlay, r, g, b, a);
    }
}
