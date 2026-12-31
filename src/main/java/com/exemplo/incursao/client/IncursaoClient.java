package com.exemplo.incursao.client;

import com.exemplo.incursao.IncursaoMod;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;

public class IncursaoClient implements ClientModInitializer {
    /** De 0 a 1 durante a incursão; -1 sem incursão. */
    public static float progresso = -1f;
    static int terras = 2; // quantas Terras há na incursão
    static boolean depois, semTerra, sobrou, luaPerdida;
    static boolean luaDestruida() {
        return luaPerdida || Colisao.choque >= com.exemplo.incursao.Lua.QUEBRA_LUA;
    }
    static final int CHEGADA = 120; // ticks da fenda até a outra Terra aparecer inteira
    static int surgindo = CHEGADA;

    /** 0 = ainda não saiu da fenda, 1 = inteira. */
    static float nasce(float delta) {
        float q = Math.max(0, Math.min(1, (surgindo + delta - 40) / (CHEGADA - 40)));
        return q * q * (3 - 2 * q);
    }

    /** A fenda que se abre no céu: raios convergindo e um clarão. */
    static void fenda(net.minecraft.client.render.BufferBuilder b, org.joml.Matrix4f m, org.joml.Vector3f c, float r, float delta) {
        if (surgindo >= CHEGADA) return;
        float t = surgindo + delta, forca = (float) Math.max(0, Math.sin(Math.PI * t / CHEGADA));
        for (int i = 0; i < 6; i++) {
            double g = i * Math.PI / 3 + t * 0.05;
            Colisao.raios(b, m, new org.joml.Vector3f(c).add((float) Math.cos(g) * r * 2.5f, (float) Math.sin(g) * r * 2.5f, 0),
                    c, r, t + i * 11, forca);
        }
        Colisao.clarao(b, m, c, r * forca, forca);
    }
    private static float pulso;

    @Override
    public void onInitializeClient() {
        MosaicoCliente.registrar();
        EspacoCliente.registrar();
        AneisCliente.registrar();
        AneisVfx.registrar();
        SegurarIncursaoVfx.registrar();
        MagnetoCliente.registrar();
        MagnetoVfx.registrar();
        TelaMachado.registrar();
        TeiaCliente.registrar();
        DoomCliente.registrar();
        Feixe.registrar();
        TelaRepulsor.registrar();
        Salto.registrar();
        net.fabricmc.fabric.api.client.rendering.v1.EntityModelLayerRegistry.registerModelLayer(
                NaveRenderer.CAMADA, NaveModel::getTexturedModelData);
        net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry.register(
                com.exemplo.incursao.NaveVoadora.TIPO, NaveRenderer::new);
        net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry.register(
                com.exemplo.incursao.Invasor.TIPO, InvasorRenderer::new);
        ClientPlayNetworking.registerGlobalReceiver(IncursaoMod.SYNC, (client, handler, buf, sender) -> {
            float p = buf.readFloat();
            client.execute(() -> {
                if (p >= com.exemplo.incursao.Lua.SYNC_IMPACTO) {
                    Colisao.choque = (int)p - com.exemplo.incursao.Lua.SYNC_IMPACTO;
                    progresso = 1;
                } else if (p >= 200) {
                    Feixe.destruidas = (int) p - 200;
                } else if (p >= 100) {
                    terras = (int) p - 100;
                } else if (p == 7) {
                    Colisao.vitoria = 0;
                    Colisao.ondeExplodiu = Math.max(0, progresso);
                } else if (p == 3) { // sua Terra destruída (vale para quem entrou depois)
                    luaPerdida = semTerra = true;
                    if (Colisao.choque < 0) Colisao.choque = 6000;
                } else if (p == 4 || p == 5) { // restaurada, ou achada em outro universo
                    luaPerdida = p == 5;
                    if (p == 5 && semTerra) Salto.chegar();
                    if (p == 4 || semTerra) Colisao.limpar();
                    semTerra = sobrou = false;
                }
                else if (p == 8) sobrou = true; // a Terra deles continua no céu
                else if (p == 2) Colisao.choque = 0;
                else {
                    depois = p > 1;
                    if (progresso < 0 && p >= 0 && p < 0.02f) surgindo = 0; // só no começo, não ao entrar no meio
                    progresso = depois ? 1 : p;
                    if (!depois && p >= 0 && p < 0.99f) Colisao.limpar(); // nova incursão
                    if (p >= 0 && p < 0.02f) Feixe.atacou = false;
                }
            });
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            progresso = -1f;
            terras = 2;
            Feixe.atacou = false;
            Feixe.destruidas = 0;
            luaPerdida = depois = semTerra = sobrou = false;
            Colisao.limpar();
        });
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.isPaused()) return;
            pulso = (pulso + 0.05f + 0.2f * Math.max(0, progresso)) % (float) (2 * Math.PI);
            if (surgindo < CHEGADA) surgindo++;
            Ventania.tick(client, depois || client.world != null
                    && client.world.getRegistryKey() == com.exemplo.incursao.Cosmos.ESPACO ? -1 : progresso);
            Trilha.tick(client);
            Colisao.tick();
            if (client.player != null) somDoImpacto(client.player);
        });
        net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback.EVENT.register(IncursaoClient::hud);
        // o mundo fica em silêncio
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (progresso >= 0) client.getMusicTracker().stop();
        });
        // depois do céu e antes do terreno: montanhas ficam na frente do planeta
        WorldRenderEvents.AFTER_SETUP.register(ctx -> {
            if (ctx.world().getRegistryKey() == com.exemplo.incursao.Cosmos.ESPACO) return;
            boolean la = ctx.world().getRegistryKey() == com.exemplo.incursao.Missao.OUTRA;
            TerraNoCeu.desenhar(ctx, la ? Math.max(0, progresso) : depois && Colisao.choque < 0 ? -1 : progresso, la); // lá, você vê a sua Terra
        });
    }

    private static void hud(net.minecraft.client.gui.DrawContext g, float delta) {
        int w = g.getScaledWindowWidth(), h = g.getScaledWindowHeight();
        // clarão curto no instante em que as Terras se partem; o jogo continua na sua mão
        float c = Colisao.choque - Colisao.QUEBRA + delta;
        if (Colisao.choque >= 0 && c >= 0 && c < 20)
            g.fill(0, 0, w, h, (int) (200 * (1 - c / 20)) << 24 | 0xFFF0D0);
        Atmosfera.tinta(g);
        if (progresso < 0.5f) return;
        if (depois) {
            g.fill(0, 0, w, h, 0x33202020); // o mundo perde a cor
            return;
        }
        var mc = net.minecraft.client.MinecraftClient.getInstance();
        if (mc.world == null || (mc.world.getRegistryKey() != net.minecraft.world.World.OVERWORLD
                && mc.world.getRegistryKey() != com.exemplo.incursao.Missao.OUTRA)) return;
        float onda = (float) Math.sin(pulso + delta * (0.05f + 0.2f * progresso));
        int alfa = (int) ((progresso - 0.5f) * 2 * (28 + 26 * onda * onda));
        int cor = alfa << 24 | 0xA7210E;
        g.fillGradient(0, 0, w, h / 6, cor, 0x00A7210E);
        g.fillGradient(0, h - h / 6, w, h, 0x00A7210E, cor);
        for (int i = 0; i < 8; i++) {
            int e = (8 - i) * h / 64;
            int lateral = (alfa / 8) << 24 | 0x901509;
            g.fill(0, 0, e, h, lateral);
            g.fill(w - e, 0, w, h, lateral);
        }
    }

    private static void somDoImpacto(net.minecraft.client.network.ClientPlayerEntity p) {
        var impacto = net.minecraft.sound.SoundEvents.ENTITY_GENERIC_EXPLODE;
        int c = Colisao.choque;
        if (c == 1) p.playSound(net.minecraft.sound.SoundEvents.ENTITY_WARDEN_SONIC_CHARGE, 1f, 0.5f);
        if (c == Colisao.QUEBRA || Colisao.vitoria == 1) {
            p.playSound(impacto, 1f, 0.5f);
            p.playSound(net.minecraft.sound.SoundEvents.ENTITY_LIGHTNING_BOLT_THUNDER, 1f, 0.5f);
        }
        if (c > Colisao.QUEBRA && c < 440 && c % 25 == 0) p.playSound(impacto, 0.7f, 0.6f);
    }
}
