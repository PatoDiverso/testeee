package com.exemplo.incursao.client;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

final class TelaMachado extends Screen {
    // a ordem precisa ser a mesma de Poderes
    private static final String[] NOMES = {"Raio", "Salto Trovejante", "Rajada Elétrica",
            "§6ESPECIAL: Tempestade", "§bBifrost (shift: destinos)"};

    private TelaMachado() { super(Text.literal("Machado da Bifrost")); }

    static void registrar() {
        ClientPlayNetworking.registerGlobalReceiver(new Identifier("incursao", "abrir_machado"),
                (client, handler, buf, sender) -> client.execute(() -> client.setScreen(new TelaMachado())));
    }

    private static void enviar(int poder) {
        PacketByteBuf buf = PacketByteBufs.create();
        buf.writeInt(poder);
        ClientPlayNetworking.send(new Identifier("incursao", "poder"), buf);
        net.minecraft.client.MinecraftClient.getInstance().setScreen(null);
    }

    private static final class Destinos extends Screen {
        Destinos() { super(Text.literal("Destinos da Bifrost")); }

        @Override
        protected void init() {
            addDrawableChild(ButtonWidget.builder(Text.literal("Árvore da Vida"), b -> enviar(5))
                    .dimensions(width / 2 - 100, height / 2 - 24, 200, 20).build());
            addDrawableChild(ButtonWidget.builder(Text.literal("Mundo normal"), b -> enviar(6))
                    .dimensions(width / 2 - 100, height / 2, 200, 20).build());
        }

        @Override
        public void render(DrawContext g, int x, int y, float delta) {
            renderBackground(g);
            g.drawCenteredTextWithShadow(textRenderer, title, width / 2, height / 2 - 46, 0xFF7FE8FF);
            super.render(g, x, y, delta);
        }

        @Override
        public boolean shouldPause() { return false; }
    }

    @Override
    protected void init() {
        for (int i = 0; i < NOMES.length; i++) {
            int poder = i;
            addDrawableChild(ButtonWidget.builder(Text.literal(NOMES[i]), botao -> {
                if (poder == 4 && hasShiftDown()) client.setScreen(new Destinos());
                else enviar(poder);
            }).dimensions(width / 2 - 100, height / 2 - 55 + i * 24, 200, 20).build());
        }
    }

    @Override
    public void render(DrawContext g, int x, int y, float delta) {
        renderBackground(g);
        g.drawCenteredTextWithShadow(textRenderer, title, width / 2, height / 2 - 76, 0xFF7FE8FF);
        super.render(g, x, y, delta);
    }

    @Override
    public boolean shouldPause() { return false; }
}
