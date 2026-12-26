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
    public static final Corpo OUTRA = new Corpo("Outra Terra", new Vec3d(100000, 1400, -4000), 300, 1);
    public static final Corpo LUA = new Corpo("Lua", new Vec3d(101500, 1300, -1300), 240, 2);
    public static final Corpo[] CORPOS = {CASA, OUTRA, LUA};

    public static final List<Corpo> ASTEROIDES = new ArrayList<>();
    static {
        Random r = new Random(616);
        while (ASTEROIDES.size() < 140) {
            Vec3d p = new Vec3d(100000 + r.nextGaussian() * 500, 1200 + r.nextGaussian() * 250, -800 - r.nextDouble() * 2600);
            boolean livre = true; // nada em cima dos planetas nem dos pontos de chegada
            for (Corpo c : CORPOS)
                if (p.distanceTo(c.pos()) < c.raio() * 1.8 + 80 || p.distanceTo(orbita(c)) < 120) livre = false;
            if (livre) ASTEROIDES.add(new Corpo("", p, 4 + Math.pow(r.nextDouble(), 3) * 30, 3));
        }
    }

    /** Distância "em cubo": os planetas são quadrados. */
    public static double distanciaCubo(Vec3d p, Corpo c) {
        Vec3d d = p.subtract(c.pos());
        return Math.max(Math.abs(d.x), Math.max(Math.abs(d.y), Math.abs(d.z)));
    }

    /** Ponto de chegada logo acima de um corpo, fora da zona de pouso. */
    public static Vec3d orbita(Corpo c) {
        return c.pos().add(0, c.raio() + 180, 0);
    }
}
