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

    public record Corpo(String nome, Vec3d pos, double raio, int tipo) {}

    // longe da nave do exílio
    public static final Corpo CASA = new Corpo("Sua Terra", new Vec3d(100000, 1000, 0), 300, 0);
    public static final Corpo OUTRA = new Corpo("Outra Terra", new Vec3d(100000, 2500, -30000), 300, 1);
    public static final Corpo LUA = new Corpo("Lua", new Vec3d(101500, 1300, -1300), 240, 2);
    public static final Corpo[] CORPOS = {CASA, OUTRA, LUA};

    public static final List<Corpo> ASTEROIDES = new ArrayList<>();
    static {
        Random r = new Random(616);
        for (int tentativa = 0; tentativa < 5000 && ASTEROIDES.size() < 260; tentativa++) {
            double ang = r.nextDouble() * Math.PI * 2;
            double d = Math.sqrt(r.nextDouble()) * 9000; // raiz: mesma densidade perto e longe
            Vec3d p = CASA.pos().add(Math.cos(ang) * d, (r.nextDouble() - 0.5) * 1800, Math.sin(ang) * d);
            double raio = 6 + Math.pow(r.nextDouble(), 3) * 45;
            boolean livre = true; // nada em cima dos planetas, das chegadas nem de outra rocha
            for (Corpo c : new Corpo[]{CASA, LUA})
                if (p.distanceTo(c.pos()) < c.raio() * 1.8 + 80 || p.distanceTo(orbita(c)) < 120) livre = false;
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

    public static Corpo[] corpos(float progresso) {
        if (progresso < 0) return new Corpo[]{CASA, LUA};
        return new Corpo[]{CASA, outra(progresso), LUA};
    }

    /** Ponto de chegada logo acima de um corpo, fora da zona de pouso. */
    public static Vec3d orbita(Corpo c) {
        return c.pos().add(0, c.raio() + 180, 0);
    }
}
