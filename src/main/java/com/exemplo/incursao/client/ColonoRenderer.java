package com.exemplo.incursao.client;

import com.exemplo.incursao.Colono;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.entity.BipedEntityRenderer;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.render.entity.model.*;
import net.minecraft.util.Identifier;

final class ColonoRenderer extends BipedEntityRenderer<Colono,PlayerEntityModel<Colono>> {
    ColonoRenderer(EntityRendererFactory.Context c){
        super(c,new PlayerEntityModel<>(c.getPart(EntityModelLayers.PLAYER),false),.5f);
    }
    @Override public Identifier getTexture(Colono c){
        var rede=MinecraftClient.getInstance().getNetworkHandler();
        if(rede!=null && c.original().isPresent()){
            var e=rede.getPlayerListEntry(c.original().get());
            if(e!=null)return e.getSkinTexture();
        }
        return net.minecraft.client.util.DefaultSkinHelper.getTexture(c.original().orElse(c.getUuid()));
    }
}
