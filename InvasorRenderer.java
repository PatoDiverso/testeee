package com.exemplo.incursao.client;

import com.exemplo.incursao.Invasor;
import net.minecraft.client.render.entity.BipedEntityRenderer;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.render.entity.model.EntityModelLayers;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.util.Identifier;

final class InvasorRenderer extends BipedEntityRenderer<Invasor, PlayerEntityModel<Invasor>> {
    InvasorRenderer(EntityRendererFactory.Context ctx) {
        super(ctx, new PlayerEntityModel<>(ctx.getPart(EntityModelLayers.PLAYER), false), 0.5f);
    }

    @Override
    public Identifier getTexture(Invasor e) {
        return new Identifier("textures/entity/player/wide/steve.png");
    }
}
