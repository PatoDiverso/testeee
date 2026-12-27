package com.exemplo.incursao.client;

import com.exemplo.incursao.IncursaoMod;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;

public class IncursaoClient implements ClientModInitializer {
    /** De 0 a 1 durante a incursão; -1 sem incursão. */
    public static float progresso = -1f;
    private static int cena = -1;
    static boolean depois, voltando;
    private static int viagem = -1, tipo;
    private static int relogio;

    @Override
    public void onInitializeClient() {
        EspacoCliente.registrar();
        TelaMachado.registrar();
        TeiaCliente.registrar();
        net.fabricmc.fabric.api.client.rendering.v1.EntityModelLayerRegistry.registerModelLayer(
                NaveRenderer.CAMADA, NaveModel::getTexturedModelData);
        net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry.register(
                com.exemplo.incursao.NaveVoadora.TIPO, NaveRenderer::new);
        WorldRenderEvents.AFTER_SETUP.register(ctx -> {
            if (ctx.world().getRegistryKey().getValue().toString().equals("incursao:arquivo")) ceuVerde(ctx);
        });
        net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry.register(
                com.exemplo.incursao.Invasor.TIPO, InvasorRenderer::new);
        ClientPlayNetworking.registerGlobalReceiver(IncursaoMod.SYNC, (client, handler, buf, sender) -> {
            float p = buf.readFloat();
            client.execute(() -> {
                if (p >= 6) { cena = 0; viagem = -1; tipo = p == 6 ? 1 : 2; }
                else if (p >= 4) { viagem = 0; voltando = p == 5; }
                else if (p > 1.5f) { cena = 0; tipo = 0; } // sinal de colisão
                else {
                    depois = p > 1;
                    progresso = depois ? 1 : p;
                }
            });
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> progresso = -1f);
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.isPaused()) return;
            relogio++;
            Ventania.tick(client, depois || client.world != null
                    && client.world.getRegistryKey() == com.exemplo.incursao.Cosmos.ESPACO ? -1 : progresso);
            Trilha.tick(client);
            if (client.world == null || (viagem >= 0 && ++viagem > 110)) viagem = -1;
            if (client.world == null) cena = -1;
            else if (cena >= 0 && ++cena > (tipo == 0 ? 240 : 200)) cena = -1;
            if (cena >= 0 && client.player != null) somDaCena(client.player);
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
            TerraNoCeu.desenhar(ctx, la ? Math.max(0, progresso) : depois ? -1 : progresso, la); // lá, você vê a sua Terra
        });
    }

    /** Céu verde em degradê ao redor da câmera. */
    private static void ceuVerde(net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext ctx) {
        var m = ctx.matrixStack().peek().getPositionMatrix();
        com.mojang.blaze3d.systems.RenderSystem.setShader(net.minecraft.client.render.GameRenderer::getPositionColorProgram);
        com.mojang.blaze3d.systems.RenderSystem.disableDepthTest();
        com.mojang.blaze3d.systems.RenderSystem.depthMask(false);
        com.mojang.blaze3d.systems.RenderSystem.disableCull();
        var tess = net.minecraft.client.render.Tessellator.getInstance();
        var b = tess.getBuffer();
        b.begin(net.minecraft.client.render.VertexFormat.DrawMode.QUADS, net.minecraft.client.render.VertexFormats.POSITION_COLOR);
        for (int i = 0; i < 24; i++) {
            double a1 = i * Math.PI / 12, a2 = (i + 1) * Math.PI / 12;
            for (int lado = -1; lado <= 1; lado += 2) {
                b.vertex(m, (float) Math.cos(a1) * 100, 0, (float) Math.sin(a1) * 100).color(20, 97, 71, 255).next();
                b.vertex(m, (float) Math.cos(a2) * 100, 0, (float) Math.sin(a2) * 100).color(20, 97, 71, 255).next();
                b.vertex(m, 0, lado * 100, 0).color(2, 12, 20, 255).next();
                b.vertex(m, 0, lado * 100, 0).color(2, 12, 20, 255).next();
            }
        }
        tess.draw();
        com.mojang.blaze3d.systems.RenderSystem.enableCull();
        com.mojang.blaze3d.systems.RenderSystem.depthMask(true);
        com.mojang.blaze3d.systems.RenderSystem.enableDepthTest();
    }

    private static void hud(net.minecraft.client.gui.DrawContext g, float delta) {
        int w = g.getScaledWindowWidth(), h = g.getScaledWindowHeight();
        if (viagem >= 0) {
            nave(g, w, h, viagem + delta);
            return;
        }
        if (cena >= 0) {
            if (tipo == 0) cutscene(g, w, h, cena + delta);
            else destruicao(g, w, h, cena + delta, tipo == 1);
            return;
        }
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

    private static void somDaCena(net.minecraft.client.network.ClientPlayerEntity p) {
        var impacto = net.minecraft.sound.SoundEvents.ENTITY_GENERIC_EXPLODE;
        if (tipo != 0) { // um planeta só se parte no tick 130
            if (cena == 130) p.playSound(impacto, 1f, 0.5f);
            return;
        }
        if (cena == 1 || cena == 60) p.playSound(net.minecraft.sound.SoundEvents.ENTITY_WARDEN_HEARTBEAT, 1f, 0.5f);
        if (cena == 90) p.playSound(net.minecraft.sound.SoundEvents.ENTITY_WARDEN_SONIC_CHARGE, 1f, 0.5f);
        if (cena == 135) {
            p.playSound(impacto, 1f, 0.5f);
            p.playSound(net.minecraft.sound.SoundEvents.ENTITY_LIGHTNING_BOLT_THUNDER, 1f, 0.5f);
        }
        if (cena == 145 || cena == 158) p.playSound(impacto, 0.7f, 0.7f);
    }

    private static void nave(net.minecraft.client.gui.DrawContext g, int w, int h, float t) {
        g.fill(0, 0, w, h, 0xFF03030A);
        for (int i = 0; i < 120; i++) { // estrelas passando
            int x = Math.floorMod((int) (i * 7919 - t * (4 + i % 9)), w), y = (i * 3571) % h;
            g.fill(x, y, x + 3 + i % 9, y + 1, 0xFFB0B0C0);
        }
        int x = w / 2, y = h / 2 + (int) (Math.sin(t * 0.3) * 4);
        g.fill(x - 40, y - 8, x + 30, y + 8, 0xFFB8C0C8);
        g.fill(x + 30, y - 5, x + 46, y + 5, 0xFFD8DEE4);
        g.fill(x + 8, y - 15, x + 28, y - 8, 0xFF6FD8FF);
        g.fill(x - 32, y - 22, x - 14, y - 8, 0xFF8A2F2F);
        g.fill(x - 32, y + 8, x - 14, y + 22, 0xFF8A2F2F);
        g.fill(x - 56 - (int) t % 3 * 5, y - 5, x - 40, y + 5, 0xFFFF8A2A);
        g.drawCenteredTextWithShadow(net.minecraft.client.MinecraftClient.getInstance().textRenderer,
                voltando ? "Voltando para casa..." : "Rumo à outra Terra...", x, h - h / 6, 0xFFDDDDDD);
    }

    /** Um planeta só: o seu (vivo, sendo destruído) ou o outro (morto, em chamas). */
    private static void destruicao(net.minecraft.client.gui.DrawContext g, int w, int h, float t, boolean sua) {
        g.fill(0, 0, w, h, sua ? 0xFF03030A : 0xFF120303);
        for (int i = 0; i < 160; i++)
            g.fill((i * 7919) % w, (i * 3571) % h, (i * 7919) % w + 1, (i * 3571) % h + 1, 0xFFB0B0C0);
        int r = h / 4, cx = w / 2, cy = h / 2;
        if (t < 130) {
            int tremor = (int) (Math.sin(t * 2.7) * t / 25);
            planeta(g, cx + tremor, cy, r, sua ? 0x1F5FA8 : 0x1C1416, sua ? 0x3F7D3A : 0x35201C,
                    0, sua ? t / 130f : 1f);
            for (int i = 0; i < (sua ? (int) (t / 4) : 40); i++) { // focos de fogo e explosões
                double a = i * 2.39996, d = r * ((i * 37 % 100) / 110.0);
                int x = cx + tremor + (int) (Math.cos(a) * d), y = cy + (int) (Math.sin(a) * d);
                int s = 1 + (int) ((t + i * 7) % 24) / 4;
                g.fill(x - s, y - s, x + s, y + s, (t + i * 7) % 24 < 8 ? 0xFFFFE08A : 0xCCFF5A1F);
            }
            if (sua) for (int i = 0; i < 6; i++) { // meteoros
                float k = ((t + i * 13) % 40) / 40f;
                int x = cx + (int) ((1 - k) * w / 2), y = cy - r / 2 + i * r / 6 - (int) ((1 - k) * h / 3);
                g.fill(x, y, x + 5, y + 5, 0xFFFF8A2A);
            }
        } else if (t < 175) { // o planeta se parte
            for (int i = 0; i < 400; i++) {
                double a = i * 2.39996;
                float v = (0.4f + (i * 37 % 100) / 30f) * (t - 130);
                int x = cx + (int) (Math.cos(a) * v * 2), y = cy + (int) (Math.sin(a) * v), s = 1 + i % 6;
                g.fill(x, y, x + s, y + s, i % 3 == 0 ? 0xFFFFE08A : i % 3 == 1 ? 0xFFFF5A1F : 0xFF4A3A30);
            }
            if (t < 150) g.fill(0, 0, w, h, (int) (255 * (150 - t) / 20f) << 24 | 0xFFFFFF);
        } else g.fill(0, 0, w, h, 0xFF000000);
        g.fill(0, 0, w, h / 10, 0xFF000000);
        g.fill(0, h - h / 10, w, h, 0xFF000000);
        String frase = t < 130 ? (sua ? "A nossa casa está caindo." : "Um mundo que já estava morrendo.")
                : t < 175 ? "" : (sua ? "A Terra se foi." : "Você salvou o seu mundo. O deles acabou.");
        g.drawCenteredTextWithShadow(net.minecraft.client.MinecraftClient.getInstance().textRenderer,
                frase, cx, h - h / 7, 0xFFDDDDDD);
    }

    private static void cutscene(net.minecraft.client.gui.DrawContext g, int w, int h, float t) {
        g.fill(0, 0, w, h, 0xFF03030A);
        for (int i = 0; i < 160; i++)
            g.fill((i * 7919) % w, (i * 3571) % h, (i * 7919) % w + 1, (i * 3571) % h + 1, 0xFFB0B0C0);

        int r = h / 4, cy = h / 2;
        float k = Math.min(1f, t / 135f);
        // encostam no tick 135 e depois se esmagam um contra o outro
        int afastamento = (int) (r * 7 / 6f + (w / 2f) * (1 - k * k) - Math.max(0, t - 135) * r / 60f);
        int tremor = t > 90 && t < 190 ? (int) (Math.sin(t * 2.7) * (t - 90) / 12) : 0;

        if (t < 160) {
            g.enableScissor(0, 0, w / 2, h); // nenhum passa do plano da batida
            planeta(g, w / 2 - afastamento + tremor, cy, r, 0x1F5FA8, 0x3F7D3A, 0, k);
            g.disableScissor();
            g.enableScissor(w / 2, 0, w, h);
            planeta(g, w / 2 + afastamento - tremor, cy + tremor, r, 0x3A2630, 0x8A5A3C, 40, k);
            g.disableScissor();
        }
        if (t >= 135 && t < 160) { // rasgo de fogo e onda de choque
            int meia = (int) ((t - 135) * r / 12), brilho = 3 + (int) (t - 135) / 2;
            g.fill(w / 2 - brilho, cy - meia, w / 2 + brilho, cy + meia, 0xFFFF8A2A);
            g.fill(w / 2 - brilho / 3, cy - meia, w / 2 + brilho / 3, cy + meia, 0xFFFFF4D0);
            int onda = (int) ((t - 135) * w / 40);
            g.drawBorder(w / 2 - onda, cy - onda, onda * 2, onda * 2, 0x99FFE08A);
        }
        if (t >= 135 && t < 200) {
            // fogo no ponto de impacto e pedaços voando
            float boom = t - 135;
            for (int i = 0; i < 350; i++) {
                double ang = i * 2.39996;
                float vel = 0.5f + (i * 37 % 100) / 25f;
                int x = w / 2 + (int) (Math.cos(ang) * vel * boom * 1.6f);
                int y = cy + (int) (Math.sin(ang) * vel * boom);
                int s = 1 + i % 4;
                g.fill(x, y, x + s, y + s, i % 3 == 0 ? 0xFFFFE08A : i % 3 == 1 ? 0xFFFF5A1F : 0xFF5C4B3C);
            }
        }
        if (t >= 140 && t < 190) {
            float f = t < 155 ? (t - 140) / 15f : (190 - t) / 35f;
            g.fill(0, 0, w, h, (int) (255 * Math.max(0, Math.min(1, f))) << 24 | 0xFFFFFF);
        }
        if (t >= 200) g.fill(0, 0, w, h, 0xFF000000);

        g.fill(0, 0, w, h / 10, 0xFF000000);
        g.fill(0, h - h / 10, w, h, 0xFF000000);
        String frase = t < 70 ? "Dois mundos. Um só lugar."
                : t < 135 ? "Bilhões de pessoas olham para cima."
                : t >= 205 ? "Nós estivemos aqui." : "";
        g.drawCenteredTextWithShadow(net.minecraft.client.MinecraftClient.getInstance().textRenderer,
                frase, w / 2, h - h / 7, 0xFFDDDDDD);
    }

    private static void planeta(net.minecraft.client.gui.DrawContext g, int cx, int cy, int r,
                                int mar, int terra, int semente, float dano) {
        int c = Math.max(3, r / 22);
        for (int y = -r; y < r; y += c) {
            for (int x = -r; x < r; x += c) {
                double u = (x + semente) * 6.0 / r, v = y * 6.0 / r;
                boolean continente = Math.sin(u) + Math.sin(v * 1.3 + u * 0.5) + Math.sin((u - v) * 0.8) > 0.6;
                int cor = continente ? terra : mar;
                if (Math.abs(Math.sin(u * 1.7 + Math.sin(v * 2))) < 0.18 * dano * dano) cor = 0xFF6A1F;
                float luz = 1f - 0.7f * ((x + r * 0.4f) * (x + r * 0.4f) + (y + r * 0.4f) * (y + r * 0.4f)) / (3f * r * r);
                int rgb = (int) ((cor >> 16 & 255) * luz) << 16 | (int) ((cor >> 8 & 255) * luz) << 8
                        | (int) ((cor & 255) * luz);
                g.fill(cx + x, cy + y, Math.min(cx + r, cx + x + c), Math.min(cy + r, cy + y + c), 0xFF000000 | rgb);
            }
        }
        // topo claro e lateral escura: vira um cubo, como no espaço
        int topo = (terra >> 1 & 0x7F7F7F) + (mar >> 1 & 0x7F7F7F), lado = mar >> 1 & 0x7F7F7F;
        for (int i = 0; i < r / 3; i++) {
            g.fill(cx - r + i, cy - r - i - 1, cx + r + i, cy - r - i, 0xFF000000 | topo);
            g.fill(cx + r + i, cy - r - i - 1, cx + r + i + 1, cy + r - i - 1, 0xFF000000 | lado);
        }
    }
}
