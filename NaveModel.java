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
        root.addChild("casco", ModelPartBuilder.create().uv(0, 0).cuboid(-9.0f, 10f, -18.0f, 18, 10, 36), ModelTransform.NONE);
        root.addChild("barriga", ModelPartBuilder.create().uv(108, 0).cuboid(-7.0f, 20f, -16.0f, 14, 3, 32), ModelTransform.NONE);
        root.addChild("nariz1", ModelPartBuilder.create().uv(200, 0).cuboid(-7.0f, 12f, -24.0f, 14, 8, 6), ModelTransform.NONE);
        root.addChild("nariz2", ModelPartBuilder.create().uv(0, 46).cuboid(-4.0f, 14f, -28.0f, 8, 5, 4), ModelTransform.NONE);
        root.addChild("cabine", ModelPartBuilder.create().uv(24, 46).cuboid(-6.0f, 5f, -15.0f, 12, 5, 14), ModelTransform.NONE);
        root.addChild("cabine_topo", ModelPartBuilder.create().uv(76, 46).cuboid(-4.0f, 2f, -12.5f, 8, 3, 9), ModelTransform.NONE);
        root.addChild("dorso", ModelPartBuilder.create().uv(110, 46).cuboid(-5.0f, 7f, 1.0f, 10, 3, 16), ModelTransform.NONE);
        root.addChild("leme", ModelPartBuilder.create().uv(162, 46).cuboid(-1.0f, -4f, 11.0f, 2, 11, 8), ModelTransform.NONE);
        root.addChild("asa_e", ModelPartBuilder.create().uv(182, 46).cuboid(-21.0f, 16f, -2.0f, 12, 2, 18), ModelTransform.NONE);
        root.addChild("asa_d", ModelPartBuilder.create().uv(0, 66).cuboid(9.0f, 16f, -2.0f, 12, 2, 18), ModelTransform.NONE);
        root.addChild("ponta_e", ModelPartBuilder.create().uv(60, 66).cuboid(-23.0f, 13f, 2.0f, 2, 7, 14), ModelTransform.NONE);
        root.addChild("ponta_d", ModelPartBuilder.create().uv(92, 66).cuboid(21.0f, 13f, 2.0f, 2, 7, 14), ModelTransform.NONE);
        root.addChild("turbina_e", ModelPartBuilder.create().uv(124, 66).cuboid(-9.0f, 11f, 18.0f, 8, 8, 6), ModelTransform.NONE);
        root.addChild("turbina_d", ModelPartBuilder.create().uv(152, 66).cuboid(1.0f, 11f, 18.0f, 8, 8, 6), ModelTransform.NONE);
        root.addChild("chama_e", ModelPartBuilder.create().uv(180, 66).cuboid(-7.0f, 13f, 24.0f, 4, 4, 2), ModelTransform.NONE);
        root.addChild("chama_d", ModelPartBuilder.create().uv(192, 66).cuboid(3.0f, 13f, 24.0f, 4, 4, 2), ModelTransform.NONE);
        return TexturedModelData.of(data, 256, 256);
    }

    @Override
    public void setAngles(T entity, float limbAngle, float limbDistance, float progress, float headYaw, float headPitch) {}

    @Override
    public void render(MatrixStack matrices, VertexConsumer vertices, int light, int overlay, float r, float g, float b, float a) {
        root.render(matrices, vertices, light, overlay, r, g, b, a);
    }
}
