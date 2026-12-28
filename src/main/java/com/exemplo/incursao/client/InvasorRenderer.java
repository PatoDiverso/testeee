package com.exemplo.incursao.client;

import com.exemplo.incursao.Invasor;
import net.minecraft.client.render.entity.BipedEntityRenderer;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.render.entity.feature.ArmorFeatureRenderer;
import net.minecraft.client.render.entity.model.ArmorEntityModel;
import net.minecraft.client.render.entity.model.EntityModelLayers;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.util.Identifier;

final class InvasorRenderer extends BipedEntityRenderer<Invasor, PlayerEntityModel<Invasor>> {
    InvasorRenderer(EntityRendererFactory.Context ctx) {
        super(ctx, new PlayerEntityModel<>(ctx.getPart(EntityModelLayers.PLAYER), false), 0.5f);
        addFeature(new ArmorFeatureRenderer<>(this,
                new ArmorEntityModel<>(ctx.getPart(EntityModelLayers.PLAYER_INNER_ARMOR)),
                new ArmorEntityModel<>(ctx.getPart(EntityModelLayers.PLAYER_OUTER_ARMOR)),
                ctx.getModelManager()));
    }

    @Override
    public Identifier getTexture(Invasor e) {
        int p = e.persona();
        // os dois últimos usam as skins padrão do jogo
        if (p == 8) return new Identifier("textures/entity/player/wide/alex.png");
        if (p == 9) return new Identifier("textures/entity/player/wide/steve.png");
        return new Identifier("incursao", "textures/entity/skin_" + p + ".png");
    }
}
