package com.exemplo.incursao;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** A Yggdrasil: planejada uma vez como lista de segmentos e construída pedaço a pedaço. */
final class Yggdrasil {
    private static final RegistryKey<World> ARQUIVO =
            RegistryKey.of(RegistryKeys.WORLD, new Identifier("incursao", "arquivo"));
    private static final int CASCA = 0, GALHO = 1, RAIZ = 2, RAMPA = 3, LUZ = 4;
    private static final int RAIO_TOTAL = 215;

    private record Seg(Vec3d a, Vec3d b, double ra, double rb, int tipo, int cor) {}
    private record Mundo(BlockPos c, int raio, int tema) {}

    private static final List<Seg> SEGS = new ArrayList<>();
    private static final List<Mundo> MUNDOS = new ArrayList<>();
    private static final List<Vec3d> PONTAS = new ArrayList<>();

    static void registrar() {
        planejar();
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            ServerWorld w = server.getWorld(ARQUIVO);
            if (w == null || w.getPlayers().isEmpty()) return;
            long limite = System.nanoTime() + 4_000_000L; // no máximo ~4 ms por tick para não congelar ao chegar
            int visao = Math.min(server.getPlayerManager().getViewDistance(), 6);
            for (ServerPlayerEntity p : w.getPlayers()) construirPerto(w, p, visao, limite);
            if (server.getTicks() % 4 == 0)
                for (ServerPlayerEntity p : w.getPlayers()) energia(w, p);
        });
    }

    private static Vec3d polar(double ang, double d, double y) {
        return new Vec3d(Math.cos(ang) * d, y, Math.sin(ang) * d);
    }

    /* ---------- planta ---------- */

    private static void planejar() {
        SEGS.clear();
        MUNDOS.clear();
        PONTAS.clear();
        Random r = new Random(9137);

        // três troncos torcidos, abertos na frente (+z) para o altar, inclinados para um lado
        double[] base = {3.49, 4.71, 5.93};
        for (int t = 0; t < 3; t++) {
            Vec3d ant = polar(base[t], 22, 98);
            double ra = 9.5;
            for (int k = 1; k <= 24; k++) {
                double f = k / 24.0;
                double d = 6 + 14 * Math.pow(1 - f, 2) + 10 * Math.sin(f * Math.PI) * (t == 1 ? 1 : 0.4);
                Vec3d p = polar(base[t] + f * (2.4 + t * 0.5), d, 98 + f * (88 + t * 9))
                        .add(18 * f * f, 0, -10 * f * f);
                double rb = 9.5 - 5.5 * f + r.nextDouble() * 1.4;
                SEGS.add(new Seg(ant, p, ra, rb, CASCA, t));
                ant = p;
                ra = rb;
            }
            // cada tronco se abre em três braços desiguais na copa
            for (int i = 0; i < 3; i++) {
                double ang = base[t] + 2.6 + (i - 1) * 0.9 + r.nextDouble() * 0.5;
                ramo(r, ant, new Vec3d(Math.cos(ang), 0.45 + r.nextDouble() * 0.7, Math.sin(ang)),
                        45 + r.nextInt(50), ra * 1.25, 3, GALHO, t);
            }
        }

        // rampa em espiral das raízes até o alto
        Vec3d ant = polar(1.75, 40, 100);
        List<Vec3d> rampa = new ArrayList<>();
        for (int k = 1; k <= 96; k++) {
            double f = k / 96.0;
            Vec3d p = polar(1.75 + f * Math.PI * 3.2, 38 - 14 * f, 100 + f * 76).add(14 * f * f, 0, -8 * f * f);
            SEGS.add(new Seg(ant, p, 2.8, 2.8, RAMPA, 0));
            rampa.add(p);
            ant = p;
        }

        // seis grandes galhos caminháveis, cada um sustentando um mundo
        int[] saida = {18, 32, 46, 60, 74, 90};
        double[] dist = {135, 112, 168, 125, 182, 98};
        for (int i = 0; i < 6; i++) {
            Vec3d ini = rampa.get(saida[i]);
            double ang = Math.atan2(ini.z, ini.x) + (r.nextDouble() - 0.5) * 0.5;
            Vec3d fim = polar(ang, dist[i], ini.y + 8 + r.nextInt(30));
            Vec3d p = ini;
            double ra = 6;
            for (int k = 1; k <= 20; k++) {
                double f = k / 20.0, torce = Math.sin(f * Math.PI * (2 + i % 3)) * 14;
                Vec3d q = ini.lerp(fim, f).add(-Math.sin(ang) * torce, 0, Math.cos(ang) * torce);
                double rb = 6 - 3.5 * f;
                SEGS.add(new Seg(p, q, ra, rb, GALHO, i % 3));
                if (k % 4 == 2)
                    ramo(r, q, new Vec3d(r.nextDouble() - 0.5, 0.9, r.nextDouble() - 0.5),
                            22 + r.nextInt(30), rb * 0.55, 2, GALHO, (i + k) % 3);
                p = q;
                ra = rb;
            }
            int raio = 11 + r.nextInt(6);
            MUNDOS.add(new Mundo(BlockPos.ofFloored(fim.x, fim.y, fim.z), raio, i));
        }

        // raízes longas, mais densas de um lado
        for (int i = 0; i < 17; i++) {
            double ang = 1.9 + i * 0.335 + r.nextDouble() * 0.2; // deixa a frente livre
            ramo(r, polar(ang, 16, 108 + r.nextInt(8)), new Vec3d(Math.cos(ang), -0.12, Math.sin(ang)),
                    45 + r.nextInt(i % 4 == 0 ? 110 : 55), 5.5, 2, RAIZ, i % 3);
        }
    }

    /** Ramo torto que se divide de novo até virar um graveto de luz. */
    private static void ramo(Random r, Vec3d p, Vec3d dir, double comp, double raio, int nivel, int tipo, int cor) {
        dir = dir.normalize();
        int partes = 7;
        for (int k = 1; k <= partes; k++) {
            dir = dir.add((r.nextDouble() - 0.5) * 0.75, (r.nextDouble() - 0.5) * 0.5,
                    (r.nextDouble() - 0.5) * 0.75).normalize();
            Vec3d q = p.add(dir.multiply(comp / partes));
            double min = tipo == RAIZ ? 100 : 104, max = 256;
            q = new Vec3d(q.x, Math.max(min, Math.min(max, q.y)), q.z);
            double ra = raio * (1 - 0.65 * (k - 1) / partes), rb = raio * (1 - 0.65 * k / partes);
            SEGS.add(new Seg(p, q, ra, rb, nivel == 0 && tipo == GALHO ? LUZ : tipo, cor));
            p = q;
            if (nivel > 0 && (k == 3 || k == 5 || k == 7)) {
                double lado = r.nextBoolean() ? 1 : -1;
                Vec3d novo = dir.rotateY((float) (lado * (0.6 + r.nextDouble() * 0.8)))
                        .add(0, tipo == RAIZ ? -0.05 : r.nextDouble() * 0.6, 0);
                ramo(r, q, novo, comp * (0.4 + r.nextDouble() * 0.25), rb * 0.75, nivel - 1, tipo, cor);
            }
        }
        if (tipo == GALHO && nivel <= 1) PONTAS.add(p);
    }

    /* ---------- construção ---------- */

    private static void construirPerto(ServerWorld w, ServerPlayerEntity p, int visao, long limite) {
        int px = p.getBlockX() >> 4, pz = p.getBlockZ() >> 4;
        for (int anel = 0; anel <= visao; anel++)
            for (int dx = -anel; dx <= anel; dx++)
                for (int dz = -anel; dz <= anel; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != anel) continue;
                    int cx = px + dx, cz = pz + dz;
                    if (Math.hypot(cx * 16 + 8, cz * 16 + 8) > RAIO_TOTAL || !w.isChunkLoaded(cx, cz)) continue;
                    BlockPos marca = new BlockPos(cx * 16 + 1, 1, cz * 16);
                    if (w.getBlockState(marca).isOf(Blocks.BEDROCK)) continue;
                    if (System.nanoTime() > limite) return;
                    pedaco(w, cx * 16, cz * 16);
                    w.setBlockState(marca, Blocks.BEDROCK.getDefaultState(), 18);
                }
    }

    /** Altar e caminho do coração nunca são sobrescritos. */
    private static boolean protegido(int x, int y, int z) {
        if (y < 100 || y > 112) return false;
        return (Math.abs(x) <= 3 && z >= 11 && z <= 182) || (Math.abs(x) <= 5 && z >= 11 && z <= 17);
    }

    private static void pedaco(ServerWorld w, int ox, int oz) {
        BlockPos.Mutable m = new BlockPos.Mutable();
        int topo = Math.min(w.getTopY() - 1, 262);
        // apaga a árvore antiga
        if (Math.hypot(ox + 8, oz + 8) < 135)
            for (int x = ox; x < ox + 16; x++) for (int z = oz; z < oz + 16; z++)
                for (int y = 101; y <= topo; y++)
                    if (!protegido(x, y, z) && !w.getBlockState(m.set(x, y, z)).isAir())
                        w.setBlockState(m, Blocks.AIR.getDefaultState(), 18);
        // madeira primeiro, rampas por último para abrirem passagem
        for (Seg s : SEGS) if (s.tipo != RAMPA) segmento(w, s, ox, oz, topo);
        camara(w, ox, oz, topo); // antes da rampa, que abre a entrada
        for (Seg s : SEGS) if (s.tipo == RAMPA) segmento(w, s, ox, oz, topo);
        for (Mundo mu : MUNDOS) mundo(w, mu, ox, oz, topo);
        // folhagem de luz: rala e irregular, nunca uma copa fechada
        for (Vec3d v : PONTAS) {
            Random r = new Random((long) (v.x * 31 + v.y * 1009 + v.z * 9973));
            for (int i = 0; i < 38; i++) {
                int x = (int) Math.floor(v.x + r.nextGaussian() * 4);
                int y = (int) Math.floor(v.y + r.nextGaussian() * 2.5);
                int z = (int) Math.floor(v.z + r.nextGaussian() * 4);
                if (x < ox || x > ox + 15 || z < oz || z > oz + 15 || y > topo || y < 101) continue;
                Block b = i % 13 == 0 ? Blocks.SEA_LANTERN : i % 17 == 0 ? Blocks.PEARLESCENT_FROGLIGHT
                        : i % 3 == 0 ? Blocks.CYAN_STAINED_GLASS : Blocks.LIGHT_BLUE_STAINED_GLASS;
                if (w.getBlockState(m.set(x, y, z)).isAir()) w.setBlockState(m, b.getDefaultState(), 18);
            }
        }
    }

    private static void segmento(ServerWorld w, Seg s, int ox, int oz, int topo) {
        double mr = Math.max(s.ra, s.rb) + 1;
        int x0 = Math.max(ox, (int) Math.floor(Math.min(s.a.x, s.b.x) - mr));
        int x1 = Math.min(ox + 15, (int) Math.ceil(Math.max(s.a.x, s.b.x) + mr));
        int z0 = Math.max(oz, (int) Math.floor(Math.min(s.a.z, s.b.z) - mr));
        int z1 = Math.min(oz + 15, (int) Math.ceil(Math.max(s.a.z, s.b.z) + mr));
        if (x0 > x1 || z0 > z1) return;
        boolean rampa = s.tipo == RAMPA;
        int y0 = Math.max(100, (int) Math.floor(Math.min(s.a.y, s.b.y) - mr));
        int y1 = Math.min(topo, (int) Math.ceil(Math.max(s.a.y, s.b.y) + mr + (rampa ? 4 : 0)));
        Vec3d d = s.b.subtract(s.a);
        double len2 = Math.max(0.001, d.lengthSquared());
        BlockPos.Mutable m = new BlockPos.Mutable();
        for (int x = x0; x <= x1; x++) for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) {
            if (protegido(x, y, z)) continue;
            double vx = x + 0.5 - s.a.x, vy = y + 0.5 - s.a.y, vz = z + 0.5 - s.a.z;
            double t = Math.max(0, Math.min(1, (vx * d.x + vy * d.y + vz * d.z) / len2));
            double qx = vx - d.x * t, qy = vy - d.y * t, qz = vz - d.z * t;
            m.set(x, y, z);
            if (rampa) {
                if (qx * qx + qz * qz > 10) continue;
                if (qy <= 0 && qy > -2)
                    w.setBlockState(m, (noise(x, y, z) % 11 == 0 ? Blocks.OCHRE_FROGLIGHT
                            : Blocks.STRIPPED_WARPED_HYPHAE).getDefaultState(), 18);
                else if (qy > 0 && qy <= 3.5) w.setBlockState(m, Blocks.AIR.getDefaultState(), 18);
                continue;
            }
            double raio = s.ra + (s.rb - s.ra) * t;
            // sulcos na casca: o contorno não é um cilindro liso
            raio *= 1 + 0.18 * Math.sin(Math.atan2(qz, qx) * 5 + y * 0.23);
            double dist = Math.sqrt(qx * qx + qy * qy + qz * qz);
            if (dist > Math.max(0.75, raio)) continue;
            w.setBlockState(m, material(s, x, y, z, dist > raio - 1.3), 18);
        }
    }

    private static int noise(int x, int y, int z) {
        int h = x * 374761393 + y * 668265263 + z * 1274126177;
        return ((h ^ (h >>> 13)) * 1103515245 >>> 8) & 0xffff;
    }

    private static BlockState material(Seg s, int x, int y, int z, boolean superficie) {
        int n = noise(x, y, z) % 20;
        if (s.tipo == LUZ)
            return (n < 3 ? Blocks.SEA_LANTERN : Blocks.CYAN_STAINED_GLASS).getDefaultState();
        // veios de energia sinuosos
        double veio = Math.sin((x + z) * 0.23 + Math.sin(y * 0.11 + s.cor * 2) * 3 + (x - z) * 0.07);
        if (superficie && Math.abs(veio) < 0.11)
            return (s.cor == 0 ? Blocks.VERDANT_FROGLIGHT : s.cor == 1 ? Blocks.OCHRE_FROGLIGHT
                    : Blocks.SEA_LANTERN).getDefaultState();
        Block b;
        if (s.tipo == RAIZ) b = n < 10 ? Blocks.MANGROVE_WOOD : n < 16 ? Blocks.DARK_OAK_WOOD : Blocks.MOSS_BLOCK;
        else b = n < 9 ? Blocks.DARK_OAK_WOOD : n < 13 ? Blocks.STRIPPED_WARPED_HYPHAE
                : n < 17 ? Blocks.WARPED_HYPHAE : n < 19 ? Blocks.WARPED_WART_BLOCK : Blocks.MOSS_BLOCK;
        return b.getDefaultState();
    }

    /** Ilhas penduradas nas pontas: cada uma é um pedaço de outro mundo. */
    private static void mundo(ServerWorld w, Mundo mu, int ox, int oz, int topo) {
        Block[][] temas = {
                {Blocks.GRASS_BLOCK, Blocks.DIRT, Blocks.OAK_LOG}, {Blocks.SNOW_BLOCK, Blocks.PACKED_ICE, Blocks.BLUE_ICE},
                {Blocks.SAND, Blocks.SANDSTONE, Blocks.CUT_SANDSTONE}, {Blocks.CRIMSON_NYLIUM, Blocks.NETHERRACK, Blocks.SHROOMLIGHT},
                {Blocks.END_STONE, Blocks.END_STONE, Blocks.PURPUR_BLOCK}, {Blocks.CALCITE, Blocks.DEEPSLATE, Blocks.AMETHYST_BLOCK}};
        Block[] t = temas[mu.tema];
        BlockPos.Mutable m = new BlockPos.Mutable();
        BlockPos c = mu.c;
        for (int x = Math.max(ox, c.getX() - mu.raio); x <= Math.min(ox + 15, c.getX() + mu.raio); x++)
            for (int z = Math.max(oz, c.getZ() - mu.raio); z <= Math.min(oz + 15, c.getZ() + mu.raio); z++) {
                double d = Math.hypot(x - c.getX(), z - c.getZ()) + noise(x, 0, z) % 3;
                if (d > mu.raio) continue;
                int fundo = (int) ((mu.raio - d) * 0.9) + noise(x, 1, z) % 3;
                for (int y = 0; y <= fundo && c.getY() - y > 101; y++)
                    w.setBlockState(m.set(x, c.getY() - y, z), (y == 0 ? t[0] : t[1]).getDefaultState(), 18);
                for (int y = 1; y <= 4; y++)
                    w.setBlockState(m.set(x, Math.min(topo, c.getY() + y), z), Blocks.AIR.getDefaultState(), 18);
                if (noise(x, 2, z) % 29 == 0)
                    for (int y = 1; y <= 2 + noise(x, 3, z) % 6 && c.getY() + y <= topo; y++)
                        w.setBlockState(m.set(x, c.getY() + y, z), t[2].getDefaultState(), 18);
            }
    }

    /** Área escondida: um ninho oco no alto, no fim da rampa. */
    private static void camara(ServerWorld w, int ox, int oz, int topo) {
        Vec3d c = polar(1.75 + Math.PI * 3.2, 24, 180).add(14, 0, -8);
        BlockPos.Mutable m = new BlockPos.Mutable();
        for (int x = Math.max(ox, (int) c.x - 9); x <= Math.min(ox + 15, (int) c.x + 9); x++)
            for (int z = Math.max(oz, (int) c.z - 9); z <= Math.min(oz + 15, (int) c.z + 9); z++)
                for (int y = 175; y <= Math.min(topo, 189); y++) {
                    double d = Math.sqrt(Math.pow(x - c.x, 2) + Math.pow((y - 181) * 1.3, 2) + Math.pow(z - c.z, 2));
                    if (d > 9) continue;
                    m.set(x, y, z);
                    Block b = y == 175 ? Blocks.GOLD_BLOCK : d < 7.5 ? Blocks.AIR
                            : noise(x, y, z) % 7 == 0 ? Blocks.AMETHYST_BLOCK : Blocks.WARPED_HYPHAE;
                    w.setBlockState(m, b.getDefaultState(), 18);
                }
    }

    /** Luz correndo pelos galhos e poeira ao redor do jogador. */
    private static void energia(ServerWorld w, ServerPlayerEntity p) {
        for (int i = 0; i < 40; i++) {
            Seg s = SEGS.get(w.random.nextInt(SEGS.size()));
            if (s.tipo == RAMPA) continue;
            Vec3d v = s.a.lerp(s.b, w.random.nextDouble());
            w.spawnParticles(p, s.cor == 1 ? ParticleTypes.WAX_ON : ParticleTypes.END_ROD, true,
                    v.x, v.y + s.ra + 1, v.z, 2, 1.5, 1, 1.5, 0.01);
        }
        w.spawnParticles(p, ParticleTypes.GLOW, false, p.getX(), p.getY() + 4, p.getZ(), 6, 12, 6, 12, 0);
    }
}
