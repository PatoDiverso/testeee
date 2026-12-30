package com.exemplo.incursao.client;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

/** Repelir ou atacar: a escolha ao usar o Repulsor. */
final class TelaRepulsor extends Screen {
    private TelaRepulsor() { super(Text.literal("Repulsor de Mundos")); }

    static void registrar() {
        ClientPlayNetworking.registerGlobalReceiver(new Identifier("incursao", "repulsor_abrir"),
                (client, handler, buf, sender) -> client.execute(() -> client.setScreen(new TelaRepulsor())));
    }

    @Override
    protected void init() {
        botao("Repelir as Terras", false, height / 2 - 14);
        botao("Atacar: elas se destroem", true, height / 2 + 10);
    }

    private void botao(String nome, boolean atacar, int y) {
        addDrawableChild(ButtonWidget.builder(Text.literal(nome), b -> {
            PacketByteBuf buf = PacketByteBufs.create();
            buf.writeBoolean(atacar);
            ClientPlayNetworking.send(new Identifier("incursao", "repulsor_escolha"), buf);
            close();
        }).dimensions(width / 2 - 100, y, 200, 20).build());
    }

    @Override
    public void render(DrawContext g, int x, int y, float delta) {
        renderBackground(g);
        Painel.menu(g, width / 2, height / 2 - 58, 224, 104, 0xFFFFA76A,
                title.getString(), "Escolha a ação orbital");
        super.render(g, x, y, delta);
    }

    @Override
    public boolean shouldPause() { return false; }
}
