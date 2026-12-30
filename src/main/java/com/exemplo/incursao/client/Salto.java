package com.exemplo.incursao.client;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.RotationAxis;

import java.util.Random;

/** Animação do motor de dobra: as estrelas esticam, um clarão, e você chegou. */
final class Salto {
    private static final int PULO = 30, FIM = 60;
    private static final Random RNG = new Random();
    private static int t = -1, destino;

    static void iniciar(int para) {
        if (t >= 0) return;
        destino = para;
        t = 0;
        som(SoundEvents.ENTITY_WARDEN_SONIC_CHARGE);
    }

    /** Só o clarão de chegada (travessia da fenda). */
    static void chegar() {
        destino = -1;
        t = PULO;
        som(SoundEvents.ENTITY_ENDERMAN_TELEPORT);
    }

    private static void som(net.minecraft.sound.SoundEvent s) {
        var p = MinecraftClient.getInstance().player;
        if (p != null) p.playSound(s, 1f, 0.8f);
    }

    static void registrar() {
        ClientTickEvents.END_CLIENT_TICK.register(c -> {
            if (c.world == null) t = -1;
            if (t < 0 || c.isPaused()) return;
            if (++t == PULO && destino >= 0) {
                PacketByteBuf buf = PacketByteBufs.create();
                buf.writeInt(destino);
                ClientPlayNetworking.send(new Identifier("incursao", "dobra"), buf);
                som(SoundEvents.ENTITY_ENDERMAN_TELEPORT);
            }
            if (t > FIM) t = -1;
        });
        HudRenderCallback.EVENT.register(Salto::desenhar);
    }

    private static void desenhar(DrawContext g, float delta) {
        if (t < 0) return;
        float k = t + delta;
        float forca = Math.max(0, k < PULO ? k / PULO : 1 - (k - PULO) / (FIM - PULO));
        int w = g.getScaledWindowWidth(), h = g.getScaledWindowHeight();
        float raio = (float) Math.hypot(w, h) / 2;
        RNG.setSeed(5);
        Random r = RNG;
        for (int i = 0; i < 140; i++) {
            float ang = r.nextFloat() * 360, fase = (r.nextFloat() + k * (0.02f + 0.04f * forca)) % 1f;
            int de = (int) (20 + fase * raio), comp = (int) (4 + forca * forca * fase * raio * 0.8f);
            g.getMatrices().push();
            g.getMatrices().translate(w / 2f, h / 2f, 0);
            g.getMatrices().multiply(RotationAxis.POSITIVE_Z.rotationDegrees(ang));
            g.fill(de, 0, de + comp, 1 + i % 2, (int) (230 * forca * fase) << 24 | (i % 3 == 0 ? 0x7FE8FF : 0xFFFFFF));
            g.getMatrices().pop();
        }
        float clarao = Math.max(0, 1 - Math.abs(k - PULO) / 10);
        if (clarao > 0) g.fill(0, 0, w, h, (int) (255 * clarao) << 24 | 0xDDF6FF);
    }
}
