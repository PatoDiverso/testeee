package com.exemplo.incursao.client;

import com.exemplo.incursao.Cosmos;
import com.exemplo.incursao.IncursaoMod;
import com.mojang.blaze3d.systems.RenderSystem;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.render.*;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.List;

/** O raio do Repulsor e o quanto a outra Terra já foi empurrada. */
final class Feixe {
    private static BlockPos bloco;
    private static float empurrao;
    private static int vida; // ticks até sumir sem notícia do servidor
    private static boolean atacando;
    static int destruidas; // um bit por Terra que a bomba já destruiu
    private static final int[] quebrada = new int[8]; // ticks desde que caiu
    static boolean atacou; // vale até a próxima incursão: quem já caiu não explode de novo

    static boolean ligado() { return vida > 0; }

    /** 0 = no lugar, 1 = sumiu. */
    static float empurrao() {
        if (vida <= 0 || atacando) return 0;
        return empurrao * empurrao * (3 - 2 * empurrao);
    }

    /** De 0 a 1 enquanto as Terras guerreiam; -1 fora disso. */
    static float guerra() { return vida > 0 && atacando ? empurrao : -1; }

    static boolean morta(int i) { return (destruidas >> i & 1) != 0; }

    /** Ticks desde que a inimiga i caiu (bomba ou guerra); -1 se ainda está inteira. */
    static float caiu(int i, float delta) {
        if (morta(i)) return quebrada[i] + delta;
        float g = guerra(), quando = Cosmos.morte(i, IncursaoClient.terras - 1);
        return g < 0 || quando >= 1 || g < quando ? -1 : (g - quando) * 400 + delta;
    }

    /** A outra Terra encolhe no lugar; a Lua dela vai junto (para qualquer Terra inimiga). */
    static void encolher(List<Cosmos.Corpo> corpos) {
        for (int i = 0; i < IncursaoClient.terras - 1; i++)
            if (caiu(i, 0) >= 0) {
                String nome = i == 0 ? Cosmos.OUTRA.nome() : "Terra " + (i + 2);
                String luaNome = Cosmos.nomeLuaOutra(i);
                corpos.removeIf(c -> c.nome().equals(nome) || c.nome().equals(luaNome));
            }
        float resta = 1 - empurrao();
        if (resta == 1) return;
        float prog = Math.max(0, IncursaoClient.progresso);
        corpos.replaceAll(c -> {
            if (c.tipo() == 1) return new Cosmos.Corpo(c.nome(), c.pos(), c.raio() * resta, 1);
            if (c.nome().startsWith("Lua ") && !c.nome().equals("Lua")) {
                int idx = c.nome().equals("Lua deles") ? 0 : Math.max(0, Integer.parseInt(c.nome().substring(4)) - 2);
                Vec3d terra = Cosmos.outra(prog, idx, IncursaoClient.terras).pos();
                return new Cosmos.Corpo(c.nome(), terra.lerp(c.pos(), resta), c.raio() * resta, c.tipo());
            }
            return c;
        });
        if (resta < 0.05f) corpos.removeIf(c -> c.tipo() == 1 || (c.nome().startsWith("Lua ") && !c.nome().equals("Lua")));
    }

    static void registrar() {
        ClientPlayNetworking.registerGlobalReceiver(IncursaoMod.FEIXE, (client, handler, buf, sender) -> {
            BlockPos pos = buf.readBlockPos();
            float e = buf.readFloat();
            boolean ataque = buf.readBoolean();
            client.execute(() -> {
                atacando = ataque;
                atacou |= ataque;
                bloco = pos;
                empurrao = Math.min(1, e);
                vida = 20;
            });
        });
        ClientTickEvents.END_CLIENT_TICK.register(c -> {
            if (c.world == null) vida = 0;
            else if (vida > 0 && !c.isPaused()) vida--;
            if (!c.isPaused())
                for (int i = 0; i < quebrada.length; i++) quebrada[i] = morta(i) ? quebrada[i] + 1 : 0;
        });
        WorldRenderEvents.AFTER_ENTITIES.register(Feixe::noChao);
    }

    /** Na sua Terra: do Repulsor até o planeta no céu. */
    private static void noChao(WorldRenderContext ctx) {
        if (!ligado() || ctx.world().getRegistryKey() != World.OVERWORLD) return;
        Vec3d rel = Vec3d.of(bloco).add(1, 2, 1).subtract(ctx.camera().getPos());
        if (rel.length() > 200) rel = rel.normalize().multiply(200); // mesma direção, sem cortar
        RenderSystem.setShader(GameRenderer::getPositionColorProgram);
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        Tessellator tess = Tessellator.getInstance();
        BufferBuilder b = tess.getBuffer();
        b.begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR);
        // um raio para cada Terra ainda inteira
        int inimigas = IncursaoClient.progresso < 0 ? 1 : IncursaoClient.terras - 1;
        for (int i = 0; i < inimigas; i++)
            if (caiu(i, 0) < 0)
                raio(b, ctx.matrixStack().peek().getPositionMatrix(), new Vector3f((float) rel.x, (float) rel.y, (float) rel.z),
                        TerraNoCeu.centro().rotateY((float) (i * Math.PI * 2 / inimigas)));
        tess.draw();
        RenderSystem.disableBlend();
        RenderSystem.enableCull();
        RenderSystem.depthMask(true);
    }

    /** Raio entre dois pontos relativos à câmera, com largura constante na tela. */
    static void raio(BufferBuilder b, Matrix4f m, Vector3f de, Vector3f ate) {
        camada(b, m, de, ate, 0.012f, 0x4FD8FF, 90);
        camada(b, m, de, ate, 0.004f, 0xF0FFFF, 230);
    }

    private static void camada(BufferBuilder b, Matrix4f m, Vector3f de, Vector3f ate, float larg, int cor, int alfa) {
        Vector3f dir = new Vector3f(ate).sub(de);
        for (int i = 0; i < 16; i++) {
            Vector3f a = new Vector3f(dir).mul(i / 16f).add(de), z = new Vector3f(dir).mul((i + 1) / 16f).add(de);
            Vector3f la = new Vector3f(dir).cross(a).normalize().mul(a.length() * larg);
            Vector3f lz = new Vector3f(dir).cross(z).normalize().mul(z.length() * larg);
            for (Vector3f p : new Vector3f[]{new Vector3f(a).add(la), new Vector3f(a).sub(la),
                    new Vector3f(z).sub(lz), new Vector3f(z).add(lz)})
                b.vertex(m, p.x, p.y, p.z).color(cor >> 16 & 255, cor >> 8 & 255, cor & 255, alfa).next();
        }
    }
}
