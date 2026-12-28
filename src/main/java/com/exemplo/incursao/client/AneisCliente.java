package com.exemplo.incursao.client;

import com.exemplo.incursao.Aneis;
import com.exemplo.incursao.AneisPoderes;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import org.lwjgl.glfw.GLFW;

final class AneisCliente {
    private static boolean antes;

    static void registrar() {
        KeyBinding tecla = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "Segurar a incursão", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_G, "Dez Anéis"));
        String[] nomes = {"Rajada dos Anéis", "Punho Energizado", "Escudo dos Anéis",
                "Dança dos Anéis", "Dragão Ascendente", "Grande Dragão (ultimate)"};
        int[] teclas = {GLFW.GLFW_KEY_Z, GLFW.GLFW_KEY_X, GLFW.GLFW_KEY_H,
                GLFW.GLFW_KEY_B, GLFW.GLFW_KEY_N, GLFW.GLFW_KEY_J};
        KeyBinding[] poderes = new KeyBinding[6];
        for (int i = 0; i < 6; i++)
            poderes[i] = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                    nomes[i], InputUtil.Type.KEYSYM, teclas[i], "Dez Anéis"));
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.player == null) {
                antes = false;
                return;
            }
            for (int i = 0; i < 6; i++)
                while (poderes[i].wasPressed()) {
                    var pacote = PacketByteBufs.create();
                    pacote.writeByte(i);
                    ClientPlayNetworking.send(AneisPoderes.PODER, pacote);
                }
            boolean agora = tecla.isPressed();
            if (agora == antes) return;
            antes = agora;
            var buf = PacketByteBufs.create();
            buf.writeBoolean(agora);
            ClientPlayNetworking.send(Aneis.SEGURAR, buf);
        });
    }
}
