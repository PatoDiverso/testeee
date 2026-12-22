package com.exemplo.incursao.client;

import com.exemplo.incursao.IncursaoMod;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;

public class IncursaoClient implements ClientModInitializer {
    /** De 0 a 1 durante a incursão; -1 sem incursão. */
    public static float progresso = -1f;

    @Override
    public void onInitializeClient() {
        ClientPlayNetworking.registerGlobalReceiver(IncursaoMod.SYNC, (client, handler, buf, sender) -> {
            float p = buf.readFloat();
            client.execute(() -> progresso = p);
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> progresso = -1f);
        // o mundo fica em silêncio
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (progresso >= 0) client.getMusicTracker().stop();
        });
        // depois do céu e antes do terreno: montanhas ficam na frente do planeta
        WorldRenderEvents.AFTER_SETUP.register(ctx -> TerraNoCeu.desenhar(ctx, progresso));
    }
}
