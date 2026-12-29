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
    static boolean depois, semTerra, sobrou;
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
    private static int relogio;

    @Override
    public void onInitializeClient() {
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
                if (p >= 200) {
                    Feixe.destruidas = (int) p - 200;
                } else if (p >= 100) {
                    terras = (int) p - 100;
                } else if (p == 7) {
                    Colisao.vitoria = 0;
                    Colisao.ondeExplodiu = Math.max(0, progresso);
                } else if (p == 3) { // sua Terra destruída (vale para quem entrou depois)
                    semTerra = true;
                    if (Colisao.choque < 0) Colisao.choque = 6000;
                } else if (p == 4 || p == 5) { // restaurada, ou achada em outro universo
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
            depois = semTerra = sobrou = false;
            Colisao.limpar();
        });
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.isPaused()) return;
            relogio++;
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
        // bordas vermelhas que batem como um coração, cada vez mais rápido
        float batida = (float) Math.pow(Math.abs(Math.sin(relogio * (0.05 + 0.2 * progresso))), 4);
        int alfa = (int) ((progresso - 0.5f) * 2 * (25 + 45 * batida));
        for (int i = 0; i < 6; i++) {
            int e = (6 - i) * h / 40, cor = (alfa / 3) << 24 | 0x8B0000;
            g.fill(0, 0, w, e, cor);
            g.fill(0, h - e, w, h, cor);
            g.fill(0, e, e, h - e, cor);
            g.fill(w - e, e, w, h - e, cor);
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
