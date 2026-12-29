package com.exemplo.incursao;

import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Mapa do espaço, usado pelo servidor e pelo cliente. */
public final class Cosmos {
    public static final RegistryKey<World> ESPACO =
            RegistryKey.of(RegistryKeys.WORLD, new Identifier("incursao", "espaco"));

    /** A Terra de outro universo, e a fenda no espaço que leva até ela. */
    public static final RegistryKey<World> NOVA =
            RegistryKey.of(RegistryKeys.WORLD, new Identifier("incursao", "nova_terra"));
    public static final Vec3d FENDA = new Vec3d(94000, 2500, 4000);

    public record Corpo(String nome, Vec3d pos, double raio, int tipo) {}

    // longe da nave do exílio
    public static final Corpo CASA = new Corpo("Sua Terra", new Vec3d(100000, 1000, 0), 300, 0);
    public static final Corpo OUTRA = new Corpo("Outra Terra", new Vec3d(100000, 2500, -30000), 300, 1);
    public static final Corpo LUA = new Corpo("Lua", new Vec3d(101500, 1300, -1300), 240, 2);
    public static final Corpo[] CORPOS = {CASA, OUTRA, LUA};

    private static final double VOLTA_LUA = 12000, ORBITA_LUA = 2000; // 10 min por volta

    /** A sua Lua gira em volta da sua Terra; o tempo do mundo é o mesmo no cliente e no servidor. */
    public static Corpo lua(double tempo) {
        double a = tempo / VOLTA_LUA * Math.PI * 2;
        return new Corpo(LUA.nome(), CASA.pos().add(Math.cos(a) * ORBITA_LUA, 300, Math.sin(a) * ORBITA_LUA), LUA.raio(), 2);
    }

    /** A Lua deles acompanha a outra Terra principal, girando ao contrário. */
    public static Corpo luaOutra(float progresso, double tempo) {
        return luaOutra(progresso, tempo, 0, 2);
    }

    /** Nome único da Lua pertencente à Terra inimiga i. */
    public static String nomeLuaOutra(int i) {
        return i == 0 ? "Lua deles" : "Lua " + (i + 2);
    }

    /** A Lua da Terra inimiga i acompanha a própria Terra, girando em fase própria. */
    public static Corpo luaOutra(float progresso, double tempo, int i, int terras) {
        double a = -tempo / (7000 + i * 450.0) * Math.PI * 2 + i * 1.1;
        Corpo terra = outra(progresso, i, terras);
        return new Corpo(nomeLuaOutra(i),
                terra.pos().add(Math.cos(a) * 800, Math.sin(a) * 250, Math.sin(a) * 800), 150, 2);
    }

    public static final List<Corpo> ASTEROIDES = new ArrayList<>();
    static {
        Random r = new Random(616);
        for (int tentativa = 0; tentativa < 5000 && ASTEROIDES.size() < 260; tentativa++) {
            double ang = r.nextDouble() * Math.PI * 2;
            double d = Math.sqrt(r.nextDouble()) * 9000; // raiz: mesma densidade perto e longe
            Vec3d p = CASA.pos().add(Math.cos(ang) * d, (r.nextDouble() - 0.5) * 1800, Math.sin(ang) * d);
            double raio = 6 + Math.pow(r.nextDouble(), 3) * 45;
            boolean livre = true; // nada em cima dos planetas, das chegadas nem de outra rocha
            Corpo c = CASA;
                if (p.distanceTo(c.pos()) < c.raio() * 1.8 + 80 || p.distanceTo(orbita(c)) < 120) livre = false;
            // e nada no caminho por onde a Lua passa
            if (Math.abs(d - ORBITA_LUA) < LUA.raio() + raio + 50 && Math.abs(p.y - 1300) < LUA.raio() + raio + 50) livre = false;
            for (Corpo a : ASTEROIDES)
                if (p.distanceTo(a.pos()) < raio + a.raio() + 350) livre = false;
            if (livre) ASTEROIDES.add(new Corpo("", p, raio, 3));
        }
    }

    /** Distância "em cubo": os planetas são quadrados. */
    public static double distanciaCubo(Vec3d p, Corpo c) {
        Vec3d d = p.subtract(c.pos());
        return Math.max(Math.abs(d.x), Math.max(Math.abs(d.y), Math.abs(d.z)));
    }

    /** A outra Terra começa a 30 km e só para quando encosta na sua. */
    public static Corpo outra(float progresso) {
        double p = Math.max(0, Math.min(1, progresso));
        double dist = 650 + (30000 - 650) * (1 - p);
        Vec3d direcao = new Vec3d(0, 0.05, -1).normalize();
        return new Corpo(OUTRA.nome(), CASA.pos().add(direcao.multiply(dist)), OUTRA.raio(), 1);
    }

    /** A Terra inimiga i (0 = a principal) de um total de "terras", em anel em volta da sua. */
    public static Corpo outra(float progresso, int i, int terras) {
        Corpo c = outra(progresso);
        if (i == 0) return c;
        Vec3d rel = c.pos().subtract(CASA.pos()).rotateY((float) (i * Math.PI * 2 / (terras - 1)));
        return new Corpo("Terra " + (i + 2), CASA.pos().add(rel), c.raio(), 1);
    }

    /** Quando a inimiga i (de m) cai no ataque, de 0 a 1. As duas últimas se matam juntas, no fim. */
    public static float morte(int i, int m) {
        return i < 2 ? 1 : (m - i) / (float) (m - 1);
    }

    public static Corpo[] corpos(float progresso, double tempo, int terras) {
        if (progresso < 0) return new Corpo[]{CASA, lua(tempo)};
        List<Corpo> todos = new ArrayList<>();
        todos.add(CASA);
        todos.add(lua(tempo));
        for (int i = 0; i < terras - 1; i++) {
            todos.add(outra(progresso, i, terras));
            todos.add(luaOutra(progresso, tempo, i, terras));
        }
        return todos.toArray(new Corpo[0]);
    }

    /** Ponto de chegada logo acima de um corpo, fora da zona de pouso. */
    public static Vec3d orbita(Corpo c) {
        return c.pos().add(0, c.raio() + 180, 0);
    }
}
