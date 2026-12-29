package com.exemplo.incursao.client;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.model.json.ModelTransformationMode;
import net.minecraft.util.math.RotationAxis;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.util.InputUtil;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.List;
import java.util.Random;

/** Lado do cliente do Machado da Bifrost: tecla, barra de poderes, destinos e desenho dos raios. */
final class TelaMachado extends Screen {
    // a ordem precisa ser a mesma de Poderes
    static final String[] NOMES = {"Raio", "Salto Trovejante", "Feixe Elétrico", "Tempestade", "Bifrost", "Arremesso"};

    private static int poder, carga, energia = 100;
    private static final int[] recargas = new int[6];
    private static int relogio;

    private record Arco(Vec3d de, Vec3d ate, int cor, int fim, long semente) {}
    private static final List<Arco> ARCOS = new ArrayList<>();

    private record Voando(Vec3d antes, Vec3d agora, int visto) {}
    private static final Map<UUID, Voando> VOANDO = new HashMap<>();

    private TelaMachado() { super(Text.literal("Destinos da Bifrost")); }

    /** Canto direito: o chat fica à esquerda. Sobe se for bater na hotbar. */
    static int hudX(DrawContext g) { return g.getScaledWindowWidth() - 77; }

    static int hudY(DrawContext g) {
        boolean cabe = g.getScaledWindowWidth() - 148 > g.getScaledWindowWidth() / 2 + 95;
        return g.getScaledWindowHeight() - (cabe ? 36 : 92);
    }

    static void registrar() {
        OrdemAtaques.carregar(TelaOrdem.arquivo());
        KeyBinding ordenar = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "Ordem dos ataques", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_O, "Machado da Bifrost"));
        KeyBinding trocar = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "Trocar poder (machado/teia/anéis)", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_R, "Machado da Bifrost"));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (!client.isPaused()) relogio++;
            ARCOS.removeIf(a -> relogio >= a.fim());
            VOANDO.values().removeIf(v -> relogio - v.visto() > 2); // parou de chegar posição: sumiu
            while (trocar.wasPressed()) {
                if (segura(client)) {
                    poder = OrdemAtaques.proximo(OrdemAtaques.machado, poder);
                    enviar(10 + poder);
                } else if (DoomCliente.segura(client)) {
                    DoomCliente.trocar();
                } else {
                    TeiaCliente.trocar(client); // mesma tecla para a teia
                    AneisCliente.trocar(client); // e para os anéis
                    MagnetoCliente.trocar(client); // e para o Magneto
                }
            }
            while (ordenar.wasPressed()) client.setScreen(new TelaOrdem());
            if (segura(client) && poder == 2 && client.currentScreen == null && client.options.useKey.isPressed())
                enviar(1);
        });

        ClientPlayNetworking.registerGlobalReceiver(new Identifier("incursao", "estado"), (client, handler, buf, sender) -> {
            int[] v = new int[9];
            for (int i = 0; i < v.length; i++) v[i] = buf.readInt();
            client.execute(() -> {
                poder = v[0];
                carga = v[1];
                energia = v[2];
                System.arraycopy(v, 3, recargas, 0, 6);
            });
        });
        ClientPlayNetworking.registerGlobalReceiver(new Identifier("incursao", "destinos"),
                (client, handler, buf, sender) -> client.execute(() -> client.setScreen(new TelaMachado())));
        ClientPlayNetworking.registerGlobalReceiver(new Identifier("incursao", "arco"), (client, handler, buf, sender) -> {
            Vec3d de = new Vec3d(buf.readDouble(), buf.readDouble(), buf.readDouble());
            Vec3d ate = new Vec3d(buf.readDouble(), buf.readDouble(), buf.readDouble());
            int cor = buf.readInt(), duracao = buf.readInt();
            client.execute(() -> {
                ARCOS.add(new Arco(de, ate, cor, relogio + duracao, RNG.nextLong()));
                faiscas(client, ate, 4); // faíscas onde o raio bate
            });
        });
        ClientPlayNetworking.registerGlobalReceiver(new Identifier("incursao", "machado_voo"), (client, handler, buf, sender) -> {
            UUID dono = buf.readUuid();
            Vec3d pos = new Vec3d(buf.readDouble(), buf.readDouble(), buf.readDouble());
            client.execute(() -> {
                Voando v = VOANDO.get(dono);
                Vec3d antes = v == null ? pos : v.agora();
                VOANDO.put(dono, new Voando(antes, pos, relogio));
                ARCOS.add(new Arco(antes, pos, 0x3C78FF, relogio + 3, RNG.nextLong())); // rastro
                faiscas(client, pos, 1);
            });
        });
        WorldRenderEvents.AFTER_ENTITIES.register(TelaMachado::desenharMachados);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            ARCOS.clear();
            VOANDO.clear();
        });

        HudRenderCallback.EVENT.register((g, delta) -> barra(g));
        WorldRenderEvents.AFTER_ENTITIES.register(TelaMachado::desenharRaios);
    }

    private static final Identifier MACHADO_ID = new Identifier("incursao", "machado");
    private static final Random RNG = new Random();
    private static net.minecraft.item.Item machadoItem;
    private static ItemStack machadoStack;
    private static ItemStack[] iconesCache;

    private static net.minecraft.item.Item machado() {
        if (machadoItem == null) machadoItem = Registries.ITEM.get(MACHADO_ID);
        return machadoItem;
    }

    private static ItemStack machadoStack() {
        if (machadoStack == null) machadoStack = new ItemStack(machado());
        return machadoStack;
    }

    private static ItemStack[] icones() {
        if (iconesCache == null) {
            iconesCache = new ItemStack[]{new ItemStack(Items.LIGHTNING_ROD), new ItemStack(Items.IRON_BOOTS),
                    new ItemStack(Items.END_ROD), new ItemStack(Items.NETHER_STAR), new ItemStack(Items.ENDER_PEARL),
                    machadoStack()};
        }
        return iconesCache;
    }

    static boolean segura(MinecraftClient client) {
        if (client.player == null) return false;
        var machado = machado();
        return client.player.getMainHandStack().isOf(machado) || client.player.getOffHandStack().isOf(machado);
    }

    private static void enviar(int acao) {
        PacketByteBuf buf = PacketByteBufs.create();
        buf.writeInt(acao);
        ClientPlayNetworking.send(new Identifier("incursao", "poder"), buf);
    }

    private static void barra(DrawContext g) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (!segura(client) || client.options.hudHidden) return;
        ItemStack[] icones = icones();
        int meio = hudX(g), y = hudY(g);
        g.drawCenteredTextWithShadow(client.textRenderer, "[" + (OrdemAtaques.posicao(OrdemAtaques.machado, poder) + 1) + "/6] " + NOMES[poder], meio, y - 11, 0xFF7FD0FF);
        for (int i = 0; i < 6; i++) {
            int x = meio - 71 + i * 24, k = OrdemAtaques.machado[i];
            g.fill(x, y, x + 22, y + 22, 0xB0000820);
            g.drawBorder(x, y, 22, 22, k == poder ? 0xFF7FD0FF : 0xFF304060);
            g.drawItem(icones[k], x + 3, y + 3);
            if (recargas[k] > 0) {
                g.getMatrices().push();
                g.getMatrices().translate(0, 0, 200); // por cima do ícone
                g.fill(x + 1, y + 1, x + 21, y + 21, 0xC0000000);
                g.drawCenteredTextWithShadow(client.textRenderer, recargas[k] + "s", x + 11, y + 7, 0xFFFFFFFF);
                g.getMatrices().pop();
            }
        }
        g.fill(meio - 71, y + 24, meio + 71, y + 28, 0xB0000000); // carga do shift
        g.fill(meio - 71, y + 24, meio - 71 + 142 * carga / 100, y + 28, carga > 50 ? 0xFFA040FF : 0xFF3C78FF);
        if (poder == 2) { // energia do feixe
            g.fill(meio - 71, y + 29, meio + 71, y + 32, 0xB0000000);
            g.fill(meio - 71, y + 29, meio - 71 + 142 * energia / 100, y + 32, 0xFF7FE8FF);
        }
    }

    private static void faiscas(MinecraftClient client, Vec3d p, int quantas) {
        if (client.world == null) return;
        var r = client.world.random;
        for (int i = 0; i < quantas; i++)
            client.world.addParticle(ParticleTypes.ELECTRIC_SPARK, p.x, p.y, p.z,
                    r.nextGaussian() * 0.6, r.nextGaussian() * 0.6, r.nextGaussian() * 0.6);
    }

    private static void desenharMachados(WorldRenderContext ctx) {
        if (VOANDO.isEmpty() || ctx.consumers() == null) return;
        MinecraftClient client = MinecraftClient.getInstance();
        ItemStack machado = machadoStack();
        Vec3d camera = ctx.camera().getPos();
        var m = ctx.matrixStack();
        for (Voando v : VOANDO.values()) {
            Vec3d p = v.antes().lerp(v.agora(), ctx.tickDelta()).subtract(camera);
            m.push();
            m.translate(p.x, p.y, p.z);
            m.multiply(RotationAxis.POSITIVE_Y.rotationDegrees((relogio + ctx.tickDelta()) * 60)); // gira deitado
            m.multiply(RotationAxis.POSITIVE_X.rotationDegrees(90));
            m.scale(1.6f, 1.6f, 1.6f);
            client.getItemRenderer().renderItem(machado, ModelTransformationMode.FIXED,
                    LightmapTextureManager.MAX_LIGHT_COORDINATE, OverlayTexture.DEFAULT_UV, m, ctx.consumers(), client.world, 0);
            m.pop();
        }
    }

    private static void desenharRaios(WorldRenderContext ctx) {
        if (ARCOS.isEmpty() || ctx.consumers() == null) return;
        Vec3d camera = ctx.camera().getPos();
        Matrix4f m = ctx.matrixStack().peek().getPositionMatrix();
        VertexConsumer vc = ctx.consumers().getBuffer(RenderLayer.getLightning());
        for (Arco a : ARCOS) {
            RNG.setSeed(a.semente() + relogio / 2); // muda de forma: o raio tremula
            Random r = RNG;
            Vec3d de = a.de().subtract(camera), ate = a.ate().subtract(camera);
            float brilho = Math.min(1f, (a.fim() - relogio) / 4f);
            List<Vec3d> pontos = new ArrayList<>();
            pontos.add(de);
            quebrar(pontos, de, ate, Math.min(2.5, de.distanceTo(ate) * 0.12), 5, r);
            for (int i = 1; i < pontos.size(); i++) {
                trecho(vc, m, pontos.get(i - 1), pontos.get(i), a.cor(), 1f, brilho);
                if (r.nextInt(4) == 0) { // ramificação
                    Vec3d ponta = pontos.get(i).add(r.nextGaussian() * 0.7, r.nextGaussian() * 0.7, r.nextGaussian() * 0.7);
                    List<Vec3d> ramo = new ArrayList<>();
                    ramo.add(pontos.get(i));
                    quebrar(ramo, pontos.get(i), ponta, 0.3, 2, r);
                    for (int j = 1; j < ramo.size(); j++) trecho(vc, m, ramo.get(j - 1), ramo.get(j), a.cor(), 0.5f, brilho);
                }
            }
        }
    }

    /** Divide a linha ao meio várias vezes, desviando o ponto central cada vez menos. */
    private static void quebrar(List<Vec3d> pontos, Vec3d de, Vec3d ate, double desvio, int nivel, Random r) {
        if (nivel == 0) {
            pontos.add(ate);
            return;
        }
        Vec3d meio = de.lerp(ate, 0.5).add((r.nextDouble() - 0.5) * desvio,
                (r.nextDouble() - 0.5) * desvio, (r.nextDouble() - 0.5) * desvio);
        quebrar(pontos, de, meio, desvio / 2, nivel - 1, r);
        quebrar(pontos, meio, ate, desvio / 2, nivel - 1, r);
    }

    /** Halo colorido e miolo branco, sempre virados para a câmera (que está na origem). */
    private static void trecho(VertexConsumer vc, Matrix4f m, Vec3d a, Vec3d b, int cor, float escala, float brilho) {
        Vec3d lado = b.subtract(a).crossProduct(a).normalize();
        faixa(vc, m, a, b, lado.multiply(0.36 * escala), cor, (int) (28 * brilho));
        faixa(vc, m, a, b, lado.multiply(0.15 * escala), cor, (int) (80 * brilho));
        faixa(vc, m, a, b, lado.multiply(0.065 * escala), cor, (int) (190 * brilho));
        faixa(vc, m, a, b, lado.multiply(0.025 * escala), 0xFFFFFF, (int) (255 * brilho));
    }

    static void faixa(VertexConsumer vc, Matrix4f m, Vec3d a, Vec3d b, Vec3d l, int cor, int alfa) {
        Vec3d[] q = {a.add(l), b.add(l), b.subtract(l), a.subtract(l)};
        for (int i = 0; i < 8; i++) { // frente e verso
            Vec3d v = q[i < 4 ? i : 7 - i];
            vc.vertex(m, (float) v.x, (float) v.y, (float) v.z)
                    .color(cor >> 16 & 255, cor >> 8 & 255, cor & 255, alfa).next();
        }
    }

    @Override
    protected void init() {
        String[] destinos = {"Árvore da Vida", "Mundo normal"};
        for (int i = 0; i < destinos.length; i++) {
            int acao = 5 + i;
            addDrawableChild(ButtonWidget.builder(Text.literal(destinos[i]), botao -> {
                enviar(acao);
                close();
            }).dimensions(width / 2 - 100, height / 2 - 24 + i * 24, 200, 20).build());
        }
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
