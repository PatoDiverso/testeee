package com.exemplo.incursao.client;

import com.exemplo.incursao.Cosmos;
import com.exemplo.incursao.Battleworld;
import com.exemplo.incursao.Lua;
import com.exemplo.incursao.NaveVoadora;
import com.mojang.blaze3d.systems.RenderSystem;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.render.*;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

/** Céu do espaço, planetas, asteroides, painel e tecla da dobra. */
final class EspacoCliente {
    private static final Vector3f SOL = new Vector3f(-0.7f, 0.4f, -0.6f).normalize();
    private static final List<Cosmos.Corpo> TODOS_CACHE = new ArrayList<>();
    private static final List<Vec3d> INIMIGAS_CACHE = new ArrayList<>();
    private static int alertaAtacante = -1, alertaAlvo = -1, alertaTempo;
    private static KeyBinding dobra, descer;
    private static boolean pilotando;
    private static net.minecraft.client.option.Perspective antes;

    static void registrar() {
        dobra = KeyBindingHelper.registerKeyBinding(
                new KeyBinding("Motor de dobra", GLFW.GLFW_KEY_V, "key.categories.misc"));
        descer = KeyBindingHelper.registerKeyBinding(
                new KeyBinding("Nave: descer", GLFW.GLFW_KEY_C, "key.categories.misc"));
        ClientTickEvents.END_CLIENT_TICK.register(c -> {
            boolean agora = c.player != null && c.player.getVehicle() instanceof NaveVoadora;
            NaveVoadora.subir = (c.options.jumpKey.isPressed() ? 1 : 0) - (descer.isPressed() ? 1 : 0);
            if (agora && !pilotando) { // câmera por fora ao entrar; volta ao normal ao sair
                antes = c.options.getPerspective();
                c.options.setPerspective(net.minecraft.client.option.Perspective.THIRD_PERSON_BACK);
            } else if (!agora && pilotando && antes != null) c.options.setPerspective(antes);
            pilotando = agora;
            NaveVoadora.incursao = IncursaoClient.progresso;
            NaveVoadora.terras = IncursaoClient.terras;
            NaveVoadora.turbo = c.options.sprintKey.isPressed();
            if (agora) {
                net.minecraft.network.PacketByteBuf buf = net.fabricmc.fabric.api.networking.v1.PacketByteBufs.create();
                buf.writeBoolean(NaveVoadora.turbo);
                buf.writeFloat(NaveVoadora.subir);
                net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(NaveVoadora.CONTROLE, buf);
            }
            while (dobra.wasPressed())
                if (c.player != null && c.player.getVehicle() instanceof NaveVoadora n && n.noEspaco())
                    c.setScreen(new TelaDobra());
        });
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.registerGlobalReceiver(
                com.exemplo.incursao.Guerra.ALERTA, (client, handler, buf, sender) -> {
                    int atk = buf.readInt(), alv = buf.readInt(), t = buf.readInt();
                    client.execute(() -> {
                        alertaAtacante = atk;
                        alertaAlvo = alv;
                        alertaTempo = t;
                    });
                });
        WorldRenderEvents.AFTER_SETUP.register(EspacoCliente::ceu);
        HudRenderCallback.EVENT.register(EspacoCliente::painel);
    }

    private static void ceu(WorldRenderContext ctx) {
        if (ctx.world().getRegistryKey() != Cosmos.ESPACO) return;
        Matrix4f m = ctx.matrixStack().peek().getPositionMatrix();
        Vec3d cam = ctx.camera().getPos();
        RenderSystem.setShader(GameRenderer::getPositionColorProgram);
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.enableBlend(); // para as auras
        RenderSystem.defaultBlendFunc();
        Tessellator tess = Tessellator.getInstance();
        BufferBuilder b = tess.getBuffer();
        float tempo = (ctx.world().getTime() % 240000) + ctx.tickDelta();

        // 1) Domo cósmico profundo com Via Láctea e nebulosas sutis
        b.begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR);
        ceuCosmico(b, m, tempo * 0.0005f);
        tess.draw();

        // 2) Estrelas, poeira galáctica e coroa solar aditiva
        RenderSystem.blendFunc(com.mojang.blaze3d.platform.GlStateManager.SrcFactor.SRC_ALPHA,
                com.mojang.blaze3d.platform.GlStateManager.DstFactor.ONE);
        b.begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR);
        estrelas(b, m, tempo);
        solBrilhante(b, m, tempo);
        tess.draw();

        // 3) Planetas, luas, asteroides e eventos (blend padrão)
        RenderSystem.defaultBlendFunc();
        b.begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR);

        if (Lua.noSolo(cam.x)) { // no chão da Lua o mapa do espaço não vale
            ceuDaLua(b, m, ctx.tickDelta(), tempo);
            terminar(tess);
            return;
        }
        List<Cosmos.Corpo> todos = TODOS_CACHE;
        todos.clear();
        todos.addAll(Cosmos.ASTEROIDES);
        todos.addAll(List.of(Cosmos.corpos(IncursaoClient.progresso, ctx.world().getTime() + ctx.tickDelta(), IncursaoClient.terras)));
        if (IncursaoClient.nasce(ctx.tickDelta()) < 1) todos.removeIf(c -> c.nome().equals("Lua deles"));
        int choque = Colisao.choque, vitoria = Colisao.vitoria;
        float tick = ctx.tickDelta();
        // a inimiga avança até atravessar a sua; depois as duas se partem
        double avanco = Math.min(1, Math.max(0, choque + tick) / Colisao.QUEBRA) * 0.34;
        List<Vec3d> inimigas = INIMIGAS_CACHE;
        inimigas.clear();
        for (int i = 0; i < IncursaoClient.terras - 1; i++)
            if (Feixe.caiu(i, 0) < 0)
                inimigas.add(Cosmos.outra(1, i, IncursaoClient.terras).pos().lerp(Cosmos.CASA.pos(), avanco));
        if (inimigas.isEmpty()) inimigas.add(Cosmos.outra(1).pos());
        Vec3d inimiga = inimigas.get(0);
        if (choque >= 0 || vitoria >= 0) todos.removeIf(c -> c.tipo() == 1 || choque >= Colisao.QUEBRA && c.tipo() == 0);
        if (choque >= 0 && choque < Colisao.QUEBRA)
            for (Vec3d pos : inimigas) todos.add(new Cosmos.Corpo("", pos, 300, 1));
        Feixe.encolher(todos);
        if (IncursaoClient.sobrou) {
            todos.add(Cosmos.outra(1));
            todos.add(Cosmos.luaOutra(1, ctx.world().getTime() + tick));
        }
        if (vitoria >= 0 || (choque >= Colisao.QUEBRA && !IncursaoClient.sobrou))
            todos.removeIf(c -> c.nome().equals("Lua deles"));
        if (IncursaoClient.luaDestruida()) todos.removeIf(c -> c.nome().equals("Lua"));
        todos.sort(Comparator.comparingDouble((Cosmos.Corpo c) -> -c.pos().distanceTo(cam)));
        for (Cosmos.Corpo c : todos) {
            Vec3d rel = c.pos().subtract(cam);
            double d = rel.length(), k = d > 90 ? 90 / d : 1;
            if (c.raio() / d < 0.002) continue;
            Vector3f o = new Vector3f((float) (rel.x * k), (float) (rel.y * k), (float) (rel.z * k));
            float lado = (float) (c.raio() * k);
            if (c.tipo() == 1 && choque < 0) {
                float n = IncursaoClient.nasce(tick);
                if (n > 0) planeta(b, m, o, lado * n, 1);
                IncursaoClient.fenda(b, m, o, lado * 6, tick); // longe ela é um ponto: efeito bem maior
                continue;
            }
            if (c.tipo() < 3) {
                if (c.tipo() < 2) planeta(b, m, o, lado, c.tipo());
                else if (choque >= Colisao.QUEBRA && c.nome().equals("Lua")) luaRachada(b, m, o, lado);
                else cubo(b, m, o, lado, c.tipo(), 0); // Lua
                continue;
            }
            // asteroide: um bloco grande com pedaços grudados
            RNG.setSeed((long) c.pos().x * 31 + (long) c.pos().z);
            Random q = RNG;
            cubo(b, m, o, lado * 0.65f, 3, q.nextInt(999));
            for (int i = 0; i < 4; i++)
                cubo(b, m, new Vector3f(o).add((q.nextFloat() - 0.5f) * lado, (q.nextFloat() - 0.5f) * lado,
                        (q.nextFloat() - 0.5f) * lado), lado * 0.35f, 3, q.nextInt(999));
        }
        if (IncursaoClient.semTerra && !IncursaoClient.sobrou) { // a fenda para outro universo (só quando não sobrou nenhuma Terra)
            Vec3d rel = Cosmos.FENDA.subtract(cam);
            float k = (float) Math.min(1, 90 / rel.length());
            Vector3f o = new Vector3f((float) rel.x, (float) rel.y, (float) rel.z).mul(k);
            float fr = 180 * k, gira = ctx.world().getTime() + tick;
            for (int i = 0; i < 8; i++) {
                double g = i * Math.PI / 4 + gira * 0.04;
                Colisao.raios(b, m, new Vector3f(o).add((float) Math.cos(g) * fr * 2, (float) Math.sin(g) * fr * 2, 0),
                        o, fr, gira + i * 11, 0.8f);
            }
            Colisao.clarao(b, m, o, fr * (0.8f + 0.1f * (float) Math.sin(gira * 0.2f)), 1);
            Colisao.bloco(b, m, o, fr * 0.45f, gira * 0.05f, 0x6A20C0, 0.9f);
        }
        if (IncursaoClient.progresso >= 0)
            for (int i = 0; i < IncursaoClient.terras - 1; i++) {
                float queda = Feixe.caiu(i, tick);
                if (queda < 0 || queda >= 300) continue;
                Vec3d r = Cosmos.outra(IncursaoClient.progresso, i, IncursaoClient.terras).pos().subtract(cam);
                float k = (float) Math.min(1, 90 / r.length());
                Vector3f o = new Vector3f((float) r.x, (float) r.y, (float) r.z).mul(k);
                float opac = Colisao.some(queda, 300);
                Colisao.estilhacos(b, m, o, 300 * k, queda, 1, new Vector3f(0, -1, 0), opac);
                Colisao.explosao(b, m, o, 330 * k, queda);
                // a Lua pertencente a esta Terra inimiga se parte junto
                Vec3d rl = Cosmos.luaOutra(IncursaoClient.progresso, ctx.world().getTime() + tick - queda, i, IncursaoClient.terras).pos().subtract(cam);
                luaEmPedacos(b, m, rl, queda, opac);
            }
        if (alertaTempo > 0 && alertaAtacante >= 0 && alertaAlvo >= 0 && IncursaoClient.progresso >= 0) {
            Vec3d pAtk = Cosmos.outra(IncursaoClient.progresso, alertaAtacante, IncursaoClient.terras).pos();
            Vec3d pAlv = Cosmos.outra(IncursaoClient.progresso, alertaAlvo, IncursaoClient.terras).pos();
            float forca = Math.min(1f, (100f - alertaTempo) / 40f + 0.35f);
            Colisao.raios(b, m, naTela(pAtk, cam), naTela(pAlv, cam), 5f, tempo * 2f, forca);
        }
        if (Feixe.ligado() && IncursaoClient.progresso >= 0) { // os raios vistos do espaço
            int n = IncursaoClient.terras;
            for (int i = 0; i < n - 1; i++) {
                Vec3d alvo = Cosmos.outra(IncursaoClient.progresso, i, n).pos();
                if (Feixe.caiu(i, 0) >= 0) continue;
                Vec3d saida = Cosmos.CASA.pos().add(alvo.subtract(Cosmos.CASA.pos()).normalize().multiply(Cosmos.CASA.raio()));
                Feixe.raio(b, m, naTela(saida, cam), naTela(alvo, cam));
                if (Feixe.guerra() >= 0)
                    for (int j = i + 1; j < n - 1; j++)
                        if (Feixe.caiu(j, 0) < 0)
                            Colisao.raios(b, m, naTela(alvo, cam), naTela(Cosmos.outra(IncursaoClient.progresso, j, n).pos(), cam),
                                    3, tempo + i * 13 + j * 7, 0.8f);
            }
        }
        if (choque >= 0) {
            // com várias inimigas o centro de tudo é a sua Terra
            Vec3d meio = Cosmos.CASA.pos().lerp(inimiga, inimigas.size() == 1 ? 0.5 : 0);
            Vec3d rel = meio.subtract(cam);
            float k = (float) Math.min(1, 90 / rel.length());
            Vector3f o = new Vector3f((float) rel.x, (float) rel.y, (float) rel.z).mul(k);
            if (choque >= Colisao.QUEBRA) {
                float t = choque - Colisao.QUEBRA + tick;
                if (t < 600) { // apaga e some
                    float opac = Colisao.some(t, 600);
                    estilhacar(b, m, cam, Cosmos.CASA.pos(), inimiga, k, t, 0, opac);
                    for (Vec3d pos : inimigas) estilhacar(b, m, cam, pos, Cosmos.CASA.pos(), k, t, 1, opac);
                    float idadeLua = choque + tick - Lua.QUEBRA_LUA;
                    if (idadeLua >= 0) luaEmPedacos(b,m,Cosmos.lua(ctx.world().getTime()+tick-idadeLua).pos().subtract(cam),idadeLua,opac);
                    // cada Lua inimiga ainda inteira se parte junto com a própria Terra
                    for (int i = 0; i < IncursaoClient.terras - 1; i++)
                        if (!Feixe.morta(i))
                            luaEmPedacos(b, m, Cosmos.luaOutra(1, ctx.world().getTime() + tick - t, i, IncursaoClient.terras).pos().subtract(cam), t, opac);
                }
                Colisao.explosao(b, m, o, 330 * k, t);
            } else if (choque > 40) { // raios entre as Terras e o contato começando a queimar
                for (Vec3d pos : inimigas) {
                    Vec3d a = Cosmos.CASA.pos().lerp(pos, 0.2).subtract(cam), z = pos.lerp(Cosmos.CASA.pos(), 0.2).subtract(cam);
                    Colisao.raios(b, m, new Vector3f((float) a.x, (float) a.y, (float) a.z).mul(k),
                            new Vector3f((float) z.x, (float) z.y, (float) z.z).mul(k), 330 * k, choque + tick,
                            (choque - 40) / 60f);
                }
            }
            if (choque > 70 && choque < Colisao.QUEBRA) {
                Colisao.clarao(b, m, o, 110 * k * (choque - 70) / 70, (choque - 70) / 70f);
            }
        } else if (vitoria >= 0) {
            int quantas = IncursaoClient.terras - 1;
            if (Feixe.atacou) quantas = Math.min(2, quantas);
            for (int i = 0; i < quantas; i++) {
                if (Feixe.morta(i)) continue;
                Vec3d rel = Cosmos.outra(Colisao.ondeExplodiu, i, IncursaoClient.terras).pos().subtract(cam); // onde ela estava
                float k = (float) Math.min(1, 90 / rel.length());
                Vector3f o = new Vector3f((float) rel.x, (float) rel.y, (float) rel.z).mul(k);
                Colisao.estilhacos(b, m, o, 300 * k, vitoria + tick, 1, new Vector3f(0, 1, 0), Colisao.some(vitoria + tick, 600));
                Colisao.explosao(b, m, o, 330 * k, vitoria + tick);
            }
            // todas as Luas inimigas ainda inteiras vão junto
            for (int i = 0; i < quantas; i++)
                if (!Feixe.morta(i))
                    luaEmPedacos(b, m, Cosmos.luaOutra(Colisao.ondeExplodiu, ctx.world().getTime() + tick - (vitoria + tick), i, IncursaoClient.terras).pos().subtract(cam),
                            vitoria + tick, Colisao.some(vitoria + tick, 600));
        }
        if(MosaicoCliente.idade>=0){
            Vec3d frente=Vec3d.fromPolar(ctx.camera().getPitch(),ctx.camera().getYaw());
            Vec3d alvo=Battleworld.PLANETA.pos().subtract(cam);
            double margem=MosaicoCliente.pronto()?850:3400;
            if(frente.dotProduct(alvo)>-margem)Nascimento.desenhar(b,m,cam,tick,tempo);
        }
        terminar(tess);
    }

    /** Ponto do espaço trazido para dentro do alcance de desenho, relativo à câmera. */
    private static Vector3f naTela(Vec3d p, Vec3d cam) {
        Vec3d r = p.subtract(cam);
        r = r.multiply(Math.min(1, 90 / r.length()));
        return new Vector3f((float) r.x, (float) r.y, (float) r.z);
    }

    private static void terminar(Tessellator tess) {
        tess.draw();
        RenderSystem.disableBlend();
        RenderSystem.enableCull();
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
    }

    /** Um planeta se partindo no espaço, a partir do lado virado para "batida". */
    private static void estilhacar(BufferBuilder b, Matrix4f m, Vec3d cam, Vec3d pos, Vec3d batida,
                                   float k, float t, int tipo, float opac) {
        Vec3d r = pos.subtract(cam), lado = batida.subtract(pos);
        Colisao.estilhacos(b, m, new Vector3f((float) r.x, (float) r.y, (float) r.z).mul(k), 300 * k, t, tipo,
                new Vector3f((float) lado.x, (float) lado.y, (float) lado.z), opac);
    }

    private static void luaEmPedacos(BufferBuilder b, Matrix4f m, Vec3d rel, float t, float opac) {
        float k = (float) Math.min(1, 90 / rel.length());
        Colisao.estilhacos(b, m, new Vector3f((float) rel.x, (float) rel.y, (float) rel.z).mul(k),
                150 * k, t, 2, new Vector3f(0, -1, 0), opac);
    }

    /** O céu visto do chão da Lua: a outra Terra realmente se aproxima até colidir com a sua. */
    private static void ceuDaLua(BufferBuilder b, Matrix4f m, float tick, float tempo) {
        if (IncursaoClient.luaDestruida()) return;
        int choque = Colisao.choque;
        boolean vitoria = Colisao.vitoria >= 0;
        boolean evento = choque >= 0 || vitoria || IncursaoClient.progresso >= 0;
        float p = choque >= 0 ? 1 : Math.max(0,Math.min(1,vitoria ? Colisao.ondeExplodiu : IncursaoClient.progresso));
        float curso = Lua.curva(p);
        float pressao = choque < 0 ? 0 : Lua.curva((choque+tick)/Colisao.QUEBRA);
        float t = choque < 0 ? -1 : choque - Colisao.QUEBRA + tick;
        int n = Math.max(1,IncursaoClient.terras-1);
        float r = n <= 2 ? 12.5f : 9.5f;
        Vector3f casa = new Vector3f(n==1 ? 12 : 0,39,-57);
        if (!evento) { planeta(b,m,casa,r,0); return; }
        float recuo = Feixe.empurrao();
        float distancia = (1-curso)*57 + curso*(2*r+5) - pressao*9 + recuo*65;
        float lado = (4+(r-4)*curso)*(1-0.88f*recuo);
        if (t >= 0) Colisao.estilhacos(b,m,casa,r,t,0,new Vector3f(-1,0,0),1);
        else planeta(b,m,casa,r,0);
        for (int i=0;i<n;i++) {
            // Distribuição no plano perpendicular à direção de observação.
            double ang = Math.PI*2*i/n;
            float x = -(float)Math.cos(ang)*distancia;
            float y = (float)Math.sin(ang)*distancia + (n==1 ? 6*(float)Math.sin(p*Math.PI) : 0);
            Vector3f pos = new Vector3f(casa).add(x,0.82f*y,0.57f*y);
            float queda = Feixe.caiu(i,tick);
            if (queda >= 0 || vitoria) {
                float idade = queda >= 0 ? queda : Colisao.vitoria+tick;
                if (idade < 180) {
                    Colisao.estilhacos(b,m,pos,lado,idade,1,new Vector3f(0,1,0),Colisao.some(idade,180));
                    Colisao.explosao(b,m,pos,lado,idade);
                }
                continue;
            }
            if (t >= 0) {
                Colisao.estilhacos(b,m,pos,lado,t,1,new Vector3f(casa).sub(pos),1);
                Colisao.explosao(b,m,new Vector3f(casa).lerp(pos,0.5f),lado,t);
                continue;
            }
            float abertura = choque >= 0 ? 1 : IncursaoClient.nasce(tick);
            if (abertura < 1) IncursaoClient.fenda(b,m,pos,lado*2,tick);
            if (abertura <= 0) continue;
            planeta(b,m,pos,lado*abertura,1);
            if (Feixe.ligado()) Feixe.raio(b,m,casa,pos);
            else if (p > 0.78f) {
                float forca = (0.35f*Lua.curva((p-0.78f)/0.22f)+0.65f*pressao);
                Vector3f a = new Vector3f(casa).lerp(pos,0.32f);
                Vector3f z = new Vector3f(casa).lerp(pos,0.68f);
                Colisao.raios(b,m,a,z,5+5*pressao,tempo+i*13,forca);
                Colisao.clarao(b,m,new Vector3f(a).lerp(z,0.5f),3+7*pressao,forca);
            }
        }
        // Fragmentos em trajetórias contínuas, sem sortear posições a cada quadro.
        if (p > 0.68f && !vitoria) {
            int qtd = (int)(18*Lua.curva((p-0.68f)/0.32f)) + (choque>=0 ? 12 : 0);
            for (int i=0;i<qtd;i++) {
                float u = (tempo/(65+i%5*11)+i*0.618034f)%1;
                float x = i*37%96-48;
                Vector3f origem = new Vector3f(x+10*u,65-62*u,-63+36*u);
                Colisao.meteoro(b,m,origem,new Vector3f(10,-62,36).normalize(),
                    (0.11f+0.045f*(i%5))*(float)Math.sin(Math.PI*u));
            }
        }
    }

    /** Sem a sua Terra para segurar, a Lua se parte em oito e o miolo fica exposto. */
    private static void luaRachada(BufferBuilder b, Matrix4f m, Vector3f c, float r) {
        Colisao.clarao(b, m, c, r * 0.5f, 0.8f);
        List<Vector3f> partes = new ArrayList<>();
        for (int i = 0; i < 8; i++)
            partes.add(new Vector3f((i & 1) * 2 - 1, (i >> 1 & 1) * 2 - 1, (i >> 2) * 2 - 1).mul(r * 0.68f).add(c));
        partes.sort(Comparator.comparingDouble((Vector3f v) -> -v.lengthSquared()));
        for (Vector3f v : partes) cubo(b, m, v, r * 0.48f, 2, 0);
        Random q = new Random(3);
        for (int i = 0; i < 60; i++) { // anel de pedras
            double g = i * Math.PI / 30 + q.nextFloat() * 0.1;
            Colisao.bloco(b, m, new Vector3f(c).add((float) Math.cos(g) * r * 2, (q.nextFloat() - 0.5f) * r * 0.3f,
                    (float) Math.sin(g) * r * 2), r * (0.03f + q.nextFloat() * 0.07f), i, 0x8E8E94, 1);
        }
    }

    /** Domo esférico com fundo abissal, faixa inclinada da Via Láctea e nebulosas sutis. */
    private static void ceuCosmico(BufferBuilder b, Matrix4f m, float t) {
        int fatias = 48, faixas = 24;
        for (int i = 0; i < fatias; i++) {
            for (int j = 0; j < faixas; j++) {
                verticeCeu(b, m, i, j, fatias, faixas, t);
                verticeCeu(b, m, i + 1, j, fatias, faixas, t);
                verticeCeu(b, m, i + 1, j + 1, fatias, faixas, t);
                verticeCeu(b, m, i, j + 1, fatias, faixas, t);
            }
        }
    }

    private static void verticeCeu(BufferBuilder b, Matrix4f m, int i, int j, int fatias, int faixas, float t) {
        double a = Math.PI * 2.0 * (i % fatias) / fatias;
        double e = Math.PI * j / faixas - Math.PI / 2.0;
        float x = (float) (Math.cos(e) * Math.cos(a));
        float y = (float) Math.sin(e);
        float z = (float) (Math.cos(e) * Math.sin(a));

        // Faixa inclinada da Via Láctea atravessando o céu
        float plano = y * 0.82f - x * 0.42f + z * 0.38f;
        float via = (float) Math.exp(-plano * plano * 14.0);
        float nuvem = (float) Math.max(0.0, 0.5 + 0.5 * Math.sin(x * 3.8f + Math.sin(z * 2.7f + t) * 1.4f)
                * Math.cos(y * 4.4f - z * 2.1f));
        float poeira = (float) Math.max(0.0, Math.sin(z * 6.5f + x * 4.2f) * Math.cos(y * 5.2f));
        float nebAzul = via * nuvem;
        float nebRoxa = via * (float) Math.pow(nuvem, 1.8) * (0.6f + 0.4f * poeira);
        float nebQuente = (float) Math.exp(-Math.pow(plano - 0.05f, 2) * 32.0) * poeira * 0.5f;

        float cr = 0.008f + 0.045f * nebRoxa + 0.055f * nebQuente + 0.015f * via;
        float cg = 0.010f + 0.032f * nebAzul + 0.018f * nebRoxa + 0.032f * nebQuente + 0.022f * via;
        float cb = 0.028f + 0.095f * nebAzul + 0.085f * nebRoxa + 0.042f * via;
        b.vertex(m, x * 98f, y * 98f, z * 98f)
                .color(Math.min(1f, cr), Math.min(1f, cg), Math.min(1f, cb), 1f).next();
    }

    /** Campo de estrelas colorido, banda galáctica densa e estrelas principais cintilantes. */
    private static void estrelas(BufferBuilder b, Matrix4f m, float tempo) {
        Random r = new Random(7);
        int[] paleta = { 0xDCE8FF, 0xFFFFFF, 0xC6DCFF, 0xFFE6C2, 0xFFD0A0, 0xE6D8FF };

        // Estrelas de fundo distribuídas por toda a esfera
        for (int i = 0; i < 1600; i++) {
            Vector3f d = new Vector3f((float) r.nextGaussian(), (float) r.nextGaussian(), (float) r.nextGaussian()).normalize();
            float brilho = 0.35f + r.nextFloat() * 0.65f;
            float tam = 0.0007f + r.nextFloat() * 0.0017f;
            int cor = paleta[r.nextInt(paleta.length)];
            if (i % 7 == 0) brilho *= 0.72f + 0.28f * (float) Math.sin(tempo * 0.08f + i * 1.7f);
            discoAlfa(b, m, d, tam, cor, brilho);
        }

        // Poeira estelar mais densa concentrada na faixa da Via Láctea
        for (int i = 0; i < 650; i++) {
            Vector3f d = new Vector3f((float) r.nextGaussian(), (float) r.nextGaussian() * 0.16f, (float) r.nextGaussian()).normalize();
            // Inclina para acompanhar o plano da Via Láctea
            d.rotateX(0.55f).rotateZ(0.45f).normalize();
            float tam = 0.0005f + r.nextFloat() * 0.0012f;
            int cor = i % 3 == 0 ? 0xD8E6FF : (i % 5 == 0 ? 0xFFE2BE : 0xB8C8FF);
            discoAlfa(b, m, d, tam, cor, 0.25f + r.nextFloat() * 0.45f);
        }

        // Estrelas brilhantes com leve cruz de difração
        for (int i = 0; i < 40; i++) {
            Vector3f d = new Vector3f((float) r.nextGaussian(), (float) r.nextGaussian(), (float) r.nextGaussian()).normalize();
            float cintila = 0.75f + 0.25f * (float) Math.sin(tempo * 0.06f + i * 2.9f);
            int cor = i % 4 == 0 ? 0xFFD9A6 : (i % 3 == 0 ? 0xA8D4FF : 0xFFFFFF);
            discoAlfa(b, m, d, 0.011f, cor, 0.18f * cintila);
            discoAlfa(b, m, d, 0.0032f, 0xFFFFFF, 0.92f * cintila);
            raioEstrela(b, m, d, 0.016f, 0.0009f, cor, 0.42f * cintila);
        }
    }

    /** Sol distante com coroa atmosférica aditiva suave e raios discretos. */
    private static void solBrilhante(BufferBuilder b, Matrix4f m, float tempo) {
        float pulso = 1f + 0.03f * (float) Math.sin(tempo * 0.05f);
        discoAlfa(b, m, SOL, 0.28f * pulso, 0xFF7B28, 0.10f);
        discoAlfa(b, m, SOL, 0.18f * pulso, 0xFFB04A, 0.22f);
        discoAlfa(b, m, SOL, 0.105f * pulso, 0xFFE08C, 0.48f);
        raioEstrela(b, m, SOL, 0.34f * pulso, 0.006f, 0xFFD27D, 0.26f);
        discoAlfa(b, m, SOL, 0.052f, 0xFFFBE8, 0.98f);
    }

    private static void raioEstrela(BufferBuilder b, Matrix4f m, Vector3f d, float comp, float larg, int cor, float alfa) {
        Vector3f u = new Vector3f(0, 1, 0).orthogonalize(d, new Vector3f());
        if (u.lengthSquared() < 1e-5f) u.set(1, 0, 0);
        else u.normalize();
        Vector3f w = new Vector3f(d).cross(u).normalize();
        Vector3f o = new Vector3f(d).mul(50f);
        int cr = cor >> 16 & 255, cg = cor >> 8 & 255, cb = cor & 255;
        int ca = (int) (Math.min(1f, alfa) * 255);
        float c = comp * 50f, l = larg * 50f;
        for (int eixo = 0; eixo < 2; eixo++) {
            Vector3f dir = eixo == 0 ? u : w;
            Vector3f perp = eixo == 0 ? w : u;
            b.vertex(m, o.x - dir.x * c, o.y - dir.y * c, o.z - dir.z * c).color(cr, cg, cb, 0).next();
            b.vertex(m, o.x + perp.x * l, o.y + perp.y * l, o.z + perp.z * l).color(cr, cg, cb, ca).next();
            b.vertex(m, o.x + dir.x * c, o.y + dir.y * c, o.z + dir.z * c).color(cr, cg, cb, 0).next();
            b.vertex(m, o.x - perp.x * l, o.y - perp.y * l, o.z - perp.z * l).color(cr, cg, cb, ca).next();
        }
    }

    private static void discoAlfa(BufferBuilder b, Matrix4f m, Vector3f d, float tam, int cor, float alfa) {
        Vector3f a = new Vector3f(0, 1, 0).orthogonalize(d, new Vector3f());
        if (a.lengthSquared() < 1e-5f) a.set(1, 0, 0);
        else a.normalize();
        a.mul(tam * 50f);
        Vector3f c = new Vector3f(d).cross(a);
        Vector3f o = new Vector3f(d).mul(50f);
        int cr = cor >> 16 & 255, cg = cor >> 8 & 255, cb = cor & 255;
        int ca = (int) (Math.min(1f, alfa) * 255);
        for (int i = 0; i < 8; i++) {
            double g = i * Math.PI / 4, h = (i + 1) * Math.PI / 4;
            b.vertex(m, o.x, o.y, o.z).color(cr, cg, cb, ca).next();
            for (double ang : new double[]{g, h, h}) {
                Vector3f p = new Vector3f(o).add(new Vector3f(a).mul((float) Math.cos(ang)))
                        .add(new Vector3f(c).mul((float) Math.sin(ang)));
                b.vertex(m, p.x, p.y, p.z).color(cr, cg, cb, 0).next();
            }
        }
    }

    private static void disco(BufferBuilder b, Matrix4f m, Vector3f d, float tam, int cor) {
        Vector3f a = new Vector3f(0, 1, 0).orthogonalize(d, new Vector3f()).mul(tam * 50);
        Vector3f c = new Vector3f(d).cross(a);
        Vector3f o = new Vector3f(d).mul(50);
        for (int i = 0; i < 8; i++) {
            double g = i * Math.PI / 4, h = (i + 1) * Math.PI / 4;
            v(b, m, o.x, o.y, o.z, cor, 1);
            for (double ang : new double[]{g, h, h}) {
                Vector3f p = new Vector3f(o).add(new Vector3f(a).mul((float) Math.cos(ang)))
                        .add(new Vector3f(c).mul((float) Math.sin(ang)));
                v(b, m, p.x, p.y, p.z, cor, 1);
            }
        }
    }

    /** Uma das duas Terras, com nuvens e aura: azul na nossa (tipo 0), vermelha na inimiga (tipo 1). */
    private static void planeta(BufferBuilder b, Matrix4f m, Vector3f c, float r, int tipo) {
        int aura = tipo == 0 ? 0x3FA0FF : 0xFF2A1A;
        Vector3f[] cantos = Aura.cantos(c, r * 1.035f, 0, 0, 0);
        Aura.fora(b, m, c, cantos, aura, 0.85f);
        cubo(b, m, c, r, tipo, 0);
        cubo(b, m, c, r * 1.035f, 4, tipo * 5); // nuvens
        Aura.borda(b, m, c, cantos, aura, 0.75f);
    }

    /** Planeta ou rocha em cubo, pintado em blocos. Só as faces viradas para a câmera. */
    private static void cubo(BufferBuilder b, Matrix4f m, Vector3f c, float r, int tipo, int semente) {
        int lados = tipo == 3 ? 4 : 40;
        Vector3f p = new Vector3f();
        float dano = Math.max(0, IncursaoClient.progresso)
                + 1.8f * Math.max(0, Math.min(1, Colisao.choque / (float) Colisao.QUEBRA)); // as fendas se abrem
        for (int face = 0; face < 6; face++) {
            int eixo = face / 2, sinal = face % 2 * 2 - 1;
            if (c.get(eixo) * sinal + r >= 0) continue;
            float luz = eixo == 1 ? (sinal > 0 ? 1f : 0.4f) : eixo == 0 ? (sinal < 0 ? 0.8f : 0.55f) : (sinal < 0 ? 0.7f : 0.5f);
            for (int i = 0; i < lados; i++)
                for (int j = 0; j < lados; j++) {
                    p.setComponent(eixo, sinal);
                    p.setComponent((eixo + 1) % 3, (i + 0.5f) * 2 / lados - 1);
                    p.setComponent((eixo + 2) % 3, (j + 0.5f) * 2 / lados - 1);
                    if (tipo == 4 && Math.sin(p.x * 7 + semente) + Math.sin(p.y * 9 - p.z * 5)
                            + Math.sin(p.z * 8 + p.x * 3) < 1.5) continue;
                    int cor = tipo == 4 ? 0xE6E8EE : cor(p, tipo, Math.floorMod((i * 73 + j * 179 + face * 283 + semente) ^ (i * j * 7), 11));
                    // rachaduras de lava se abrem nas duas Terras
                    if (tipo < 2 && Math.abs(Math.sin(p.x * 6 + Math.sin(p.y * 9)) + Math.sin(p.z * 7 + Math.sin(p.x * 8)))
                            < dano * dano * 0.22f) cor = 0xFF5A14;
                    for (int k = 0; k < 4; k++) {
                        Vector3f q = new Vector3f();
                        q.setComponent(eixo, sinal);
                        q.setComponent((eixo + 1) % 3, (i + (k == 1 || k == 2 ? 1 : 0)) * 2f / lados - 1);
                        q.setComponent((eixo + 2) % 3, (j + k / 2) * 2f / lados - 1);
                        q.mul(r).add(c);
                        v(b, m, q.x, q.y, q.z, cor, luz);
                    }
                }
        }
    }

    private static final Random RNG = new Random();
    private static final float[][] CRATERAS_LUA = new float[22][4];
    static {
        Random r = new Random();
        for (int i = 0; i < 22; i++) {
            r.setSeed(i * 97L);
            CRATERAS_LUA[i][0] = 0.08f + r.nextFloat() * 0.22f;
            CRATERAS_LUA[i][1] = r.nextFloat() * 2 - 1;
            CRATERAS_LUA[i][2] = r.nextFloat() * 2 - 1;
            CRATERAS_LUA[i][3] = r.nextFloat() * 2 - 1;
        }
    }

    private static int cor(Vector3f p, int tipo, int grao) {
        double h = Math.sin(p.x * 4 + p.y * 2) + Math.sin(p.y * 5 - p.z * 3) + Math.sin(p.z * 4.5 + p.x * 3)
                + 0.6 * Math.sin(p.x * 11 + p.z * 9) * Math.sin(p.y * 10 + p.x * 4);
        if (tipo == 3) return grao < 2 ? 0x55555A : grao < 7 ? 0x6E6E72 : 0x84848A;
        if (tipo == 2) { // Lua com crateras quadradas (pré-calculadas)
            for (int i = 0; i < 22; i++) {
                float[] cr = CRATERAS_LUA[i];
                float raio = cr[0];
                float dx = Math.abs(p.x - cr[1]), dy = Math.abs(p.y - cr[2]);
                float d = Math.max(Math.max(dx, dy), Math.abs(p.z - cr[3]));
                if (d < raio * 0.7f) return 0x6A6A70;
                if (d < raio) return 0xC4C4C8;
            }
            return grao < 3 ? 0x8E8E94 : 0xA2A2A8;
        }
        if (Math.abs(p.y) > 0.82f + grao * 0.006f) return 0xEEF4F8;
        if (tipo == 0) return h > 1.7 ? (grao < 4 ? 0x7A7A7A : 0x929292) : h > 0.9 ? 0x2F6B24
                : h > 0.35 ? (grao < 4 ? 0x4C8C33 : 0x5FA23E) : h > 0.15 ? 0xDDCF8E : grao < 2 ? 0x2A5FB4 : 0x2456A8;
        return h > 1.5 ? 0xFF6A1F : h > 0.8 ? 0x2B2220 : h > 0.2 ? (grao < 4 ? 0x5A4436 : 0x6E5A4A)
                : h > 0 ? 0x8A6A3A : 0x1D2F55;
    }

    private static void v(BufferBuilder b, Matrix4f m, float x, float y, float z, int cor, float luz) {
        b.vertex(m, x, y, z).color((int) ((cor >> 16 & 255) * luz), (int) ((cor >> 8 & 255) * luz),
                (int) ((cor & 255) * luz), 255).next();
    }

    private static void painel(DrawContext g, float delta) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null || mc.options.hudHidden) return;
        if (mc.world != null && mc.world.getRegistryKey() == Cosmos.ESPACO && Lua.noSolo(mc.player.getX())
                && IncursaoClient.progresso >= 0 && Colisao.choque < 0 && !IncursaoClient.luaDestruida()) {
            Vec3d olhar = mc.player.getRotationVector();
            if (olhar.dotProduct(new Vec3d(0,0.57,-0.82)) < 0.80)
                g.drawCenteredTextWithShadow(mc.textRenderer,"Incursão • Olhe para o norte, acima do horizonte",g.getScaledWindowWidth()/2,14,0xFFFFCA8A);
        }
        if(mc.world!=null && mc.world.getRegistryKey()==Cosmos.ESPACO && MosaicoCliente.idade>=0 && !MosaicoCliente.pronto()){
            Vec3d rumo=Battleworld.PLANETA.pos().subtract(mc.player.getPos()).normalize();
            float alvo=(float)Math.toDegrees(Math.atan2(-rumo.x,rumo.z));
            float virar=net.minecraft.util.math.MathHelper.wrapDegrees(alvo-mc.player.getYaw());
            String aviso=Math.abs(virar)>24?(virar>0?" • Vire à direita":" • Vire à esquerda"):
                (Math.abs(rumo.y-mc.player.getRotationVector().y)>.35?(rumo.y>mc.player.getRotationVector().y?" • Olhe acima":" • Olhe abaixo"):"");
            g.drawCenteredTextWithShadow(mc.textRenderer,"§aBATTLEWORLD §f"+(100*MosaicoCliente.idade/220)+"%"+aviso,g.getScaledWindowWidth()/2,34,0xFFFFFF);
        }
        if (!(mc.player.getVehicle() instanceof NaveVoadora n)) return;
        int w = g.getScaledWindowWidth(), h = g.getScaledWindowHeight();
        double vel = new Vec3d(n.getX() - n.prevX, n.getY() - n.prevY, n.getZ() - n.prevZ).length() * 20;
        g.drawTextWithShadow(mc.textRenderer, Math.round(vel) + " m/s", w / 2 - 90, h - 62, 0xFF7FE8FF);
        g.fill(w / 2 - 90, h - 51, w / 2 + 90, h - 49, 0x80101820);
        g.fill(w / 2 - 90, h - 51, w / 2 - 90 + (int) Math.min(180, vel * 180 / 600), h - 49, 0xFF6FE090);
        if (!n.noEspaco()) {
            g.drawTextWithShadow(mc.textRenderer, "Altitude " + (int) n.getY() + " / 220", w / 2 + 2, h - 62, 0xFF7FE8FF);
            return;
        }
        if (vel > 100) { // riscos de velocidade nas bordas
            RNG.setSeed(n.age / 2);
            Random r = RNG;
            for (int i = 0; i < 40; i++) {
                int y = r.nextInt(h), x = r.nextInt(w / 4), comp = 10 + r.nextInt(30);
                g.fill(x, y, x + comp, y + 1, 0x60BFE8FF);
                g.fill(w - x - comp, y, w - x, y + 1, 0x60BFE8FF);
            }
        }
        g.drawCenteredTextWithShadow(mc.textRenderer, "Espaço: subir  C: descer  Ctrl: turbo  V: dobra", w / 2, h - 76, 0xFFAAB0B8);

        desenharStatusMultiverso(g, mc, w, h, n, delta);

        Camera cam = mc.gameRenderer.getCamera();
        double f = h / 2.0 / Math.tan(Math.toRadians(mc.options.getFov().getValue()) / 2);
        float prog = IncursaoClient.progresso;
        List<Cosmos.Corpo> marcas = new ArrayList<>(List.of(Cosmos.corpos(prog, mc.world.getTime() + delta, IncursaoClient.terras)));
        Feixe.encolher(marcas);
        if (MosaicoCliente.idade>=0) marcas.add(Battleworld.PLANETA);
        if (IncursaoClient.luaDestruida()) marcas.removeIf(c -> c.nome().equals("Lua"));
        if (IncursaoClient.semTerra) {
            marcas.removeIf(c -> c.tipo() == 0 || c.nome().equals("Lua"));
        }
        if (IncursaoClient.sobrou) {
            marcas.add(Cosmos.outra(1));
            marcas.add(Cosmos.luaOutra(1, mc.world.getTime() + delta));
        }
        if (IncursaoClient.semTerra && !IncursaoClient.sobrou) {
            marcas.add(new Cosmos.Corpo("Outro universo", Cosmos.FENDA, 150, 4));
        }
        if (Colisao.choque >= Colisao.QUEBRA) marcas.removeIf(c -> c.tipo() == 0);
        for (Cosmos.Corpo c : marcas) {
            Vec3d rel = c.pos().subtract(cam.getPos());
            Vector3f p = new Quaternionf(cam.getRotation()).conjugate()
                    .transform(new Vector3f((float) rel.x, (float) rel.y, (float) rel.z));
            int cor = c.tipo()==5 ? 0xFF52F7AD : c.tipo() == 1 ? 0xFFFF5A4A : 0xFF7FE8FF;
            String km = String.format("%.1f km", Math.max(0, rel.length() - c.raio()) / 1000);
            double sx = p.z > 0 ? -p.x / p.z * f : 0, sy = p.z > 0 ? -p.y / p.z * f : 0;
            boolean naTela = p.z > 0 && Math.abs(sx) < w / 2.0 - 10 && Math.abs(sy) < h / 2.0 - 10;
            if (naTela) {
                int x = (int) (w / 2.0 + sx), y = (int) (h / 2.0 + sy);
                g.drawBorder(x - 8, y - 8, 16, 16, cor);
                g.drawCenteredTextWithShadow(mc.textRenderer, c.nome(), x, y + 11, cor);
                g.drawCenteredTextWithShadow(mc.textRenderer, km, x, y + 21, 0xFFAAAAAA);
            } else { // fora da tela: indicador na borda, do lado para onde virar
                double ang = Math.atan2(-p.y, -p.x);
                int x = (int) (w / 2.0 + Math.cos(ang) * (w / 2.0 - 40));
                int y = (int) (h / 2.0 + Math.sin(ang) * (h / 2.0 - 40));
                g.fill(x - 3, y - 3, x + 3, y + 3, cor);
                g.drawCenteredTextWithShadow(mc.textRenderer, c.nome() + " " + km, x, y + 6, cor);
            }
        }
        if (prog >= 0) {
            double entre = Cosmos.outra(prog).pos().distanceTo(Cosmos.CASA.pos()) - 600;
            g.drawCenteredTextWithShadow(mc.textRenderer,
                    String.format("Distância entre as Terras: %.1f km", Math.max(0, entre) / 1000),
                    w / 2, 34, prog > 0.8f ? 0xFFFF5A4A : 0xFFFFC07A);
        }
    }

    /** Painel tático da nave no espaço: status das Terras, distância ao portal roxo e radar giratório. */
    private static void desenharStatusMultiverso(DrawContext g, MinecraftClient mc, int w, int h, NaveVoadora n, float delta) {
        if (mc.world == null) return;
        float prog = IncursaoClient.progresso;
        int totalTerras = (prog >= 0 || IncursaoClient.sobrou) ? Math.max(2, IncursaoClient.terras) : 1;
        boolean suaViva = !IncursaoClient.semTerra && Colisao.choque < Colisao.QUEBRA;
        int vivas = suaViva ? 1 : 0;
        if (IncursaoClient.sobrou) vivas = Math.max(vivas, 1);
        else if (prog >= 0) {
            for (int i = 0; i < totalTerras - 1; i++)
                if (!Feixe.morta(i) && Feixe.caiu(i, 0) < 0) vivas++;
        }

        // 1) Painel de status do Multiverso (canto superior esquerdo)
        int linhas = (prog >= 0 ? totalTerras : (IncursaoClient.sobrou ? 2 : 1))
                + (IncursaoClient.semTerra && !IncursaoClient.sobrou ? 1 : 0);
        int pw = 148, ph = 20 + linhas * 11;
        int px = 8, py = 8;
        g.fill(px, py, px + pw, py + ph, 0xB007101A);
        g.drawBorder(px, py, pw, ph, 0xFF2E6B8A);
        g.drawTextWithShadow(mc.textRenderer, "§bMULTIVERSO §7(" + vivas + "/" + totalTerras + " vivas)",
                px + 6, py + 5, 0xFFFFFFFF);
        int ly = py + 17;
        // Linha da Sua Terra
        g.fill(px + 6, ly + 2, px + 11, ly + 7, suaViva ? 0xFF3FA0FF : 0xFF4A4A52);
        g.drawTextWithShadow(mc.textRenderer, suaViva ? "Sua Terra §aVIVA" : "§8Sua Terra DESTRUÍDA",
                px + 15, ly, suaViva ? 0xFFBCE6FF : 0xFF777780);
        ly += 11;
        // Linhas das Terras inimigas
        if (prog >= 0) {
            for (int i = 0; i < totalTerras - 1; i++) {
                boolean morta = Feixe.morta(i) || Feixe.caiu(i, 0) >= 0;
                String nome = i == 0 ? "Outra Terra" : "Terra " + (i + 2);
                g.fill(px + 6, ly + 2, px + 11, ly + 7, morta ? 0xFF4A4A52 : 0xFFFF4A3A);
                g.drawTextWithShadow(mc.textRenderer,
                        morta ? "§8" + nome + " CAÍDA" : nome + " §cHOSTIL",
                        px + 15, ly, morta ? 0xFF777780 : 0xFFFFB0A8);
                ly += 11;
            }
        } else if (IncursaoClient.sobrou) {
            g.fill(px + 6, ly + 2, px + 11, ly + 7, 0xFFFF7A40);
            g.drawTextWithShadow(mc.textRenderer, "Outra Terra §eVIVA", px + 15, ly, 0xFFFFD0B0);
            ly += 11;
        }
        // Distância até o Portal Roxo (quando sem nenhuma Terra viva)
        if (IncursaoClient.semTerra && !IncursaoClient.sobrou) {
            double distPortal = n.getPos().distanceTo(Cosmos.FENDA) / 1000.0;
            g.fill(px + 6, ly + 2, px + 11, ly + 7, 0xFFB040FF);
            g.drawTextWithShadow(mc.textRenderer, String.format("Portal Roxo §d%.1f km", distPortal),
                    px + 15, ly, 0xFFE0A8FF);
        }

        // 2) Radar espacial giratório (canto superior direito)
        int rRaio = 32;
        int rcx = w - rRaio - 10;
        int rcy = rRaio + 10;
        g.fill(rcx - rRaio, rcy - rRaio, rcx + rRaio, rcy + rRaio, 0xB007101A);
        g.drawBorder(rcx - rRaio, rcy - rRaio, rRaio * 2, rRaio * 2, 0xFF2E6B8A);
        // Cruz central e anel de alcance
        g.fill(rcx - rRaio + 2, rcy, rcx + rRaio - 2, rcy + 1, 0x40306070);
        g.fill(rcx, rcy - rRaio + 2, rcx + 1, rcy + rRaio - 2, 0x40306070);
        double alcance = prog >= 0 ? 18000.0 : 9000.0;
        double radYaw = Math.toRadians(mc.gameRenderer.getCamera().getYaw());
        double cosY = Math.cos(radYaw), sinY = Math.sin(radYaw);

        List<Cosmos.Corpo> alvos = TODOS_CACHE;
        alvos.clear();
        alvos.addAll(List.of(Cosmos.corpos(prog, mc.world.getTime() + delta, IncursaoClient.terras)));
        Feixe.encolher(alvos);
        if (MosaicoCliente.idade>=0) alvos.add(Battleworld.PLANETA);
        if (IncursaoClient.luaDestruida()) alvos.removeIf(c -> c.nome().equals("Lua"));
        if (IncursaoClient.semTerra) alvos.removeIf(c -> c.tipo() == 0 || c.nome().equals("Lua"));
        if (IncursaoClient.sobrou) {
            alvos.add(Cosmos.outra(1));
            alvos.add(Cosmos.luaOutra(1, mc.world.getTime() + delta));
        }
        if (IncursaoClient.semTerra && !IncursaoClient.sobrou)
            alvos.add(new Cosmos.Corpo("Portal", Cosmos.FENDA, 150, 4));

        Vec3d np = n.getPos();
        for (Cosmos.Corpo c : alvos) {
            if (c.tipo() == 3) continue; // ignora asteroides para manter o radar limpo
            double dx = c.pos().x - np.x;
            double dz = c.pos().z - np.z;
            // Rotaciona relativo à direção da câmera/nave
            double rx = (-dx * cosY - dz * sinY) / alcance * (rRaio - 4);
            double ry = (dx * sinY - dz * cosY) / alcance * (rRaio - 4);
            double len = Math.hypot(rx, ry);
            if (len > rRaio - 4) {
                rx = rx / len * (rRaio - 4);
                ry = ry / len * (rRaio - 4);
            }
            int bx = (int) Math.round(rcx + rx);
            int by = (int) Math.round(rcy - ry);
            int cor = c.tipo() == 0 ? 0xFF3FA0FF : c.tipo() == 1 ? 0xFFFF4A3A
                    : c.tipo() == 4 ? 0xFFC048FF : 0xFFD0D8E0;
            int tam = c.tipo() == 2 ? 1 : 2;
            g.fill(bx - tam, by - tam, bx + tam, by + tam, cor);
        }
        // Marcador da própria nave no centro
        g.fill(rcx - 1, rcy - 2, rcx + 2, rcy + 2, 0xFFFFFFFF);
        g.drawCenteredTextWithShadow(mc.textRenderer, "§7RADAR", rcx, rcy + rRaio + 3, 0xFF88A8B8);
    }
}
