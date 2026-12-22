package com.exemplo.incursao;

import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Identifier;
import net.minecraft.util.TypedActionResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import java.util.HashMap;

/** Machado da Bifrost, Árvore da Vida e exílio. */
final class Viagem {
    static final String NO_ESPACO = "incursao_preso_espaco", NA_OUTRA = "incursao_preso_outra";
    private static final RegistryKey<World> ARQUIVO = chave("arquivo"), ESPACO = chave("espaco");
    private static final BlockPos CORACAO_POS = new BlockPos(0, 101, 14);
    private static Item machado, coracao;

    private static RegistryKey<World> chave(String n) {
        return RegistryKey.of(RegistryKeys.WORLD, new Identifier("incursao", n));
    }

    private static Item item(String nome) {
        return Registry.register(Registries.ITEM, new Identifier("incursao", nome), new Item(new Item.Settings().maxCount(1)));
    }

    static void registrar() {
        machado = item("machado");
        coracao = item("coracao");
        // nas abas do criativo, para aparecerem também no JEI
        net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents.modifyEntriesEvent(net.minecraft.item.ItemGroups.TOOLS)
                .register(aba -> {
                    aba.add(IncursaoMod.BOMBA);
                    aba.add(IncursaoMod.NAVE);
                    aba.add(machado);
                    aba.add(coracao);
                });
        UseItemCallback.EVENT.register((player, world, hand) -> {
            ItemStack s = player.getStackInHand(hand);
            if (world.isClient || !s.isOf(machado) || !(player instanceof ServerPlayerEntity p))
                return TypedActionResult.pass(s);
            if (world.getRegistryKey() == World.OVERWORLD) irAoArquivo(p);
            else if (world.getRegistryKey() == ARQUIVO) voltarDoArquivo(p);
            else p.sendMessage(Text.literal("§7A Bifrost não responde. Não há caminho de volta."), true);
            p.getItemCooldownManager().set(machado, 100);
            return TypedActionResult.success(s);
        });
        UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
            if (world.isClient || world.getRegistryKey() != ARQUIVO || !hit.getBlockPos().equals(CORACAO_POS))
                return ActionResult.PASS;
            ItemStack c = new ItemStack(coracao);
            if (!player.getInventory().contains(c)) player.giveItemStack(c);
            return ActionResult.SUCCESS;
        });
        // pétalas e poeira de luz no ar
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(server -> {
            ServerWorld a = server.getWorld(ARQUIVO);
            if (a == null || server.getTicks() % 5 != 0) return;
            for (ServerPlayerEntity p : a.getPlayers()) {
                a.spawnParticles(net.minecraft.particle.ParticleTypes.CHERRY_LEAVES,
                        p.getX(), p.getY() + 8, p.getZ(), 12, 14, 4, 14, 0);
                a.spawnParticles(net.minecraft.particle.ParticleTypes.END_ROD,
                        p.getX(), p.getY() + 6, p.getZ(), 4, 18, 8, 18, 0.005);
            }
        });
        // morrer não serve de fuga para quem ficou preso
        ServerPlayerEvents.AFTER_RESPAWN.register((velho, novo, vivo) -> {
            if (velho.getCommandTags().contains(NO_ESPACO)) exilarNoEspaco(novo);
            else if (velho.getCommandTags().contains(NA_OUTRA)) {
                novo.addCommandTag(NA_OUTRA);
                ServerWorld la = novo.server.getWorld(Missao.OUTRA);
                la.getChunk(0, 0);
                novo.teleport(la, 0.5, 4, 0.5, 0, 0);
            }
        });
    }

    private static void irAoArquivo(ServerPlayerEntity p) {
        ServerWorld a = p.server.getWorld(ARQUIVO);
        a.getChunk(0, 0);
        if (!a.getBlockState(MARCA).isOf(Blocks.BEDROCK)) arvore(a);
        p.teleport(a, 0.5, 101, 180.5, 180, -15);
        p.sendMessage(Text.literal("§7§oA árvore está longe. Siga o caminho."), false);
    }

    private static final BlockPos MARCA = new BlockPos(0, 42, 0); // indica a versão nova da árvore

    private static BlockState b(net.minecraft.block.Block bloco) {
        return bloco.getDefaultState();
    }

    private static void por(ServerWorld a, double x, double y, double z, BlockState s) {
        a.setBlockState(BlockPos.ofFloored(x, y, z), s, 18);
    }

    private static void arvore(ServerWorld a) {
        java.util.Random r = new java.util.Random(11);
        // abre a clareira onde a árvore vai crescer
        boolean antiga = a.getBlockState(new BlockPos(0, 41, 0)).isOf(Blocks.BEDROCK);
        int lado = antiga ? 116 : 84, teto = antiga ? 240 : 130;
        for (BlockPos pos : BlockPos.iterate(-lado, 101, -lado, lado, teto, lado))
            if (!a.getBlockState(pos).isAir()) a.setBlockState(pos, b(Blocks.AIR), 18);
        ilha(a, r);
        raizes(a, r);
        tronco(a);
        universos(a, r);
        anel(a, 126, 32, 0.22);
        anel(a, 148, 44, -0.18);
        for (int i = 0; i < 7; i++) {
            double ang = i * 0.8976 + 0.45;
            ilhota(a, r, BlockPos.ofFloored(Math.cos(ang) * 98, 104 + r.nextInt(50), Math.sin(ang) * 98), 7 + r.nextInt(5));
        }
        mirante(a);
        escada(a);
        caminho(a);
        altar(a);
        por(a, 0, 42, 0, b(Blocks.BEDROCK));
    }

    private static void ilha(ServerWorld a, java.util.Random r) {
        for (int x = -80; x <= 80; x++) for (int z = -80; z <= 80; z++) {
            double ang = Math.atan2(z, x), d = Math.sqrt(x * x + z * z);
            double borda = 74 + 4 * Math.sin(ang * 5) + 2 * Math.sin(ang * 13);
            if (d > borda) continue;
            por(a, x, 100, z, b(r.nextInt(5) == 0 ? Blocks.GRASS_BLOCK : Blocks.MOSS_BLOCK));
            if (d > 25 && d < borda - 2 && r.nextInt(14) == 0)
                por(a, x, 101, z, b(r.nextBoolean() ? Blocks.PINK_PETALS : Blocks.GRASS));
            // espelho d'água em volta do tronco
            if (d > 17 && d < 24) por(a, x, 100, z, b(Blocks.WATER));
        }
    }

    private static void tronco(ServerWorld a) {
        for (int y = 101; y <= 170; y++) {
            double f = (y - 101) / 69.0;
            double base = 4.5 + 6.5 * Math.pow(1 - f, 3);
            for (int x = -14; x <= 14; x++) for (int z = -14; z <= 14; z++) {
                double d = Math.sqrt(x * x + z * z), sulco = Math.sin(Math.atan2(z, x) * 6 + y * 0.14);
                double raio = base + 1.4 * sulco;
                if (d > raio || d < raio - 2.5) continue;
                BlockState s = sulco < -0.93 ? b(Blocks.OCHRE_FROGLIGHT)
                        : sulco < -0.6 ? b(Blocks.STRIPPED_CHERRY_WOOD)
                        : sulco > 0.6 ? b(Blocks.CALCITE) : b(Blocks.STRIPPED_BIRCH_WOOD);
                por(a, x, y, z, s);
            }
        }
    }

    private static void raizes(ServerWorld a, java.util.Random r) {
        for (int i = 0; i < 11; i++) {
            double ang = i * 0.5712 + 0.2;
            if (Math.abs(ang - 1.5708) < 0.45) continue; // deixa a entrada livre
            int tam = 34 + r.nextInt(26);
            for (int k = 7; k < tam; k++) {
                double f = k / (double) tam, c = ang + 0.3 * Math.sin(k * 0.13 + i);
                double y = 101 + 9 * Math.max(0, 0.35 - f) + 4 * Math.max(0, Math.sin(f * 9.4)) * (1 - f);
                bola(a, Math.cos(c) * k, y, Math.sin(c) * k, 3.4 * (1 - f) + 0.8,
                        b(k % 9 == 0 ? Blocks.CALCITE : Blocks.STRIPPED_BIRCH_WOOD));
            }
        }
    }

    /** 18 ramos, um por universo: 5 vivos e brilhantes, o resto apagado. */
    private static void universos(ServerWorld a, java.util.Random r) {
        net.minecraft.block.Block[] vivos = {Blocks.SEA_LANTERN, Blocks.SHROOMLIGHT, Blocks.OCHRE_FROGLIGHT,
                Blocks.PEARLESCENT_FROGLIGHT, Blocks.VERDANT_FROGLIGHT};
        int aceso = 0;
        for (int i = 0; i < 18; i++) {
            boolean vivo = i == 1 || i == 5 || i == 8 || i == 12 || i == 15;
            net.minecraft.block.Block luz = vivo ? vivos[aceso++] : null;
            double ang = i * Math.PI / 9;
            net.minecraft.util.math.Vec3d base = new net.minecraft.util.math.Vec3d(
                    Math.cos(ang) * 4, 122 + (i * 7) % 46, Math.sin(ang) * 4);
            net.minecraft.util.math.Vec3d meio = ramo(a, base, ang, 0.6, vivo ? 34 : 24 + r.nextInt(8),
                    vivo ? 3.4 : 2.4, luz);
            for (int k = -1; k <= 1; k += 2) {
                net.minecraft.util.math.Vec3d fim = ramo(a, meio, ang + k * 0.5, 0.2 + r.nextDouble() * 0.6,
                        vivo ? 22 : 14, 1.6, luz);
                BlockPos ponta = BlockPos.ofFloored(fim.x, fim.y, fim.z);
                if (vivo) copa(a, r, ponta, 7);
                if (k == 1) universo(a, ponta, vivo ? 6 : 3, luz);
            }
        }
    }

    private static net.minecraft.util.math.Vec3d ramo(ServerWorld a, net.minecraft.util.math.Vec3d p, double ang,
                                                     double subida, int tam, double grossura,
                                                     net.minecraft.block.Block luz) {
        for (int k = 0; k < tam; k++) {
            double curva = ang + 0.3 * Math.sin(k * 0.22);
            double s = subida * (1 - 0.6 * k / tam);
            p = p.add(Math.cos(curva) * Math.cos(s), Math.sin(s), Math.sin(curva) * Math.cos(s));
            double g = grossura * (1 - 0.5 * k / tam);
            bola(a, p.x, p.y, p.z, g, b(luz == null ? (k % 5 == 0 ? Blocks.BLACKSTONE : Blocks.DARK_OAK_WOOD)
                    : Blocks.STRIPPED_BIRCH_WOOD));
            // veio de luz correndo por cima do ramo vivo
            if (luz != null) por(a, p.x, p.y + g, p.z, b(luz));
        }
        return p;
    }

    /** A esfera pendurada na ponta do ramo. */
    private static void universo(ServerWorld a, BlockPos ponta, int raio, net.minecraft.block.Block luz) {
        BlockPos c = ponta.down(12 + raio);
        for (int y = c.getY() + raio; y < ponta.getY(); y++) por(a, c.getX(), y, c.getZ(), b(Blocks.CHAIN));
        for (int x = -raio; x <= raio; x++) for (int y = -raio; y <= raio; y++) for (int z = -raio; z <= raio; z++) {
            int d = x * x + y * y + z * z;
            if (d > raio * raio + 1) continue;
            net.minecraft.block.Block bloco = luz == null
                    ? ((x * 7 + y * 3 + z * 5) % 4 == 0 ? Blocks.CRACKED_DEEPSLATE_BRICKS : Blocks.BLACK_CONCRETE)
                    : ((x + y * 2 + z) % 3 == 0 ? Blocks.WHITE_STAINED_GLASS : luz);
            por(a, c.getX() + x, c.getY() + y, c.getZ() + z, b(bloco));
        }
    }

    private static void copa(ServerWorld a, java.util.Random r, BlockPos c, int raio) {
        net.minecraft.block.Block cor = r.nextInt(4) == 0 ? Blocks.FLOWERING_AZALEA_LEAVES : Blocks.CHERRY_LEAVES;
        BlockState folha = cor.getDefaultState().with(net.minecraft.block.LeavesBlock.PERSISTENT, true);
        for (int x = -raio; x <= raio; x++) for (int y = -raio / 2; y <= raio / 2 + 1; y++)
            for (int z = -raio; z <= raio; z++) {
                double d = Math.sqrt(x * x + y * y * 3.5 + z * z) / raio;
                if (d > 1 || r.nextInt(100) > (d > 0.6 ? 55 : 25)) continue;
                BlockPos pos = c.add(x, y, z);
                if (!a.getBlockState(pos).isAir()) continue;
                a.setBlockState(pos, r.nextInt(70) == 0 ? b(Blocks.PEARLESCENT_FROGLIGHT) : folha, 18);
            }
    }

    /** Cada fruto é um universo, preso ao galho por uma corrente. */
    private static void mundos(ServerWorld a, java.util.Random r, java.util.List<BlockPos> pontas) {
        net.minecraft.block.Block[][] tipos = {
            {Blocks.BLUE_CONCRETE, Blocks.GREEN_CONCRETE}, {Blocks.BLACKSTONE, Blocks.SHROOMLIGHT},
            {Blocks.PACKED_ICE, Blocks.SNOW_BLOCK}, {Blocks.PURPUR_BLOCK, Blocks.AMETHYST_BLOCK},
            {Blocks.RED_TERRACOTTA, Blocks.ORANGE_TERRACOTTA}, {Blocks.GRAY_CONCRETE, Blocks.CRYING_OBSIDIAN}};
        for (int i = 0; i < 12; i++) {
            BlockPos p = pontas.get(i * pontas.size() / 12);
            int raio = 3 + r.nextInt(3), corda = 10 + r.nextInt(18);
            BlockPos c = p.down(corda + raio);
            for (int y = c.getY() + raio; y < p.getY(); y++) por(a, p.getX(), y, p.getZ(), b(Blocks.CHAIN));
            net.minecraft.block.Block[] t = tipos[i % tipos.length];
            for (int x = -raio; x <= raio; x++) for (int y = -raio; y <= raio; y++) for (int z = -raio; z <= raio; z++) {
                if (x * x + y * y + z * z > raio * raio + 1) continue;
                double manchas = Math.sin(x * 0.9 + i) + Math.sin(y * 1.1) + Math.sin(z * 0.8 + x * 0.4);
                por(a, c.getX() + x, c.getY() + y, c.getZ() + z, b(manchas > 0.6 ? t[1] : t[0]));
            }
        }
    }

    private static void soAr(ServerWorld a, double x, double y, double z, BlockState s) {
        BlockPos pos = BlockPos.ofFloored(x, y, z);
        if (a.getBlockState(pos).isAir()) a.setBlockState(pos, s, 18);
    }

    private static void lanterna(ServerWorld a, java.util.Random r, BlockPos p) {
        for (int k = 0; k < 4; k++) {
            int x = p.getX() + r.nextInt(9) - 4, z = p.getZ() + r.nextInt(9) - 4, fio = 4 + r.nextInt(6);
            for (int y = 0; y < fio; y++) soAr(a, x, p.getY() - 2 - y, z, b(Blocks.CHAIN));
            soAr(a, x, p.getY() - 2 - fio, z, b(Blocks.PEARLESCENT_FROGLIGHT));
        }
    }

    /** Anéis de cristal inclinados, girando em volta do tronco. */
    private static void anel(ServerWorld a, int altura, int raio, double inclina) {
        for (int k = 0; k < 720; k++) {
            double g = k * Math.PI / 360, x = Math.cos(g) * raio, z = Math.sin(g) * raio;
            soAr(a, x, altura + x * inclina, z, b(k % 30 < 3 ? Blocks.OCHRE_FROGLIGHT : Blocks.PURPLE_STAINED_GLASS));
        }
    }

    private static void ilhota(ServerWorld a, java.util.Random r, BlockPos c, int raio) {
        for (int x = -raio; x <= raio; x++) for (int z = -raio; z <= raio; z++) {
            double d = Math.sqrt(x * x + z * z) / raio;
            if (d > 1) continue;
            int fundo = 1 + (int) ((1 - d) * raio) + r.nextInt(3);
            for (int k = 0; k <= fundo; k++)
                por(a, c.getX() + x, c.getY() - k, c.getZ() + z, b(k == 0 ? Blocks.MOSS_BLOCK
                        : r.nextInt(12) == 0 ? Blocks.AMETHYST_BLOCK : Blocks.DEEPSLATE));
        }
        for (int y = 1; y <= 7; y++) por(a, c.getX(), c.getY() + y, c.getZ(), b(Blocks.STRIPPED_BIRCH_WOOD));
        copa(a, r, c.up(8), 5);
    }

    /** Plataforma no alto da árvore, para ver todos os universos. */
    private static void mirante(ServerWorld a) {
        for (int x = -11; x <= 11; x++) for (int z = -11; z <= 11; z++) {
            double d = Math.sqrt(x * x + z * z);
            if (d > 11) continue;
            for (int y = 171; y <= 175; y++) por(a, x, y, z, b(Blocks.AIR));
            por(a, x, 170, z, b(d > 9.5 ? Blocks.QUARTZ_BRICKS : Blocks.SMOOTH_QUARTZ));
        }
        for (int y = 171; y <= 176; y++) por(a, 0, y, 0, b(Blocks.AMETHYST_BLOCK));
        por(a, 0, 177, 0, b(Blocks.PEARLESCENT_FROGLIGHT));
    }

    /** Escada em espiral de meio em meio bloco, dá para subir sem pular. */
    private static void escada(ServerWorld a) {
        int passos = 139; // do chão (101) até o mirante (170)
        for (int i = 0; i <= passos; i++) {
            double altura = 101 + i * 0.5, f = (altura - 101) / 69.0;
            double dentro = 4.5 + 6.5 * Math.pow(Math.max(0, 1 - f), 3) + 1.4;
            int y = (int) altura;
            BlockState s = Blocks.SMOOTH_QUARTZ_SLAB.getDefaultState().with(net.minecraft.block.SlabBlock.TYPE,
                    i % 2 == 0 ? net.minecraft.block.enums.SlabType.BOTTOM : net.minecraft.block.enums.SlabType.DOUBLE);
            for (int j = 0; j < 3; j++) {
                double g = Math.PI + (i + j / 3.0) * 0.11;
                for (double raio = dentro; raio <= dentro + 3; raio += 0.5) {
                    double x = Math.cos(g) * raio, z = Math.sin(g) * raio;
                    por(a, x, y, z, s);
                    for (int k = 1; k <= 3; k++) por(a, x, y + k, z, b(Blocks.AIR));
                }
            }
            if (i % 12 == 0) {
                double g = Math.PI + i * 0.11;
                por(a, Math.cos(g) * (dentro + 3.5), y + 1, Math.sin(g) * (dentro + 3.5), b(Blocks.OCHRE_FROGLIGHT));
            }
        }
    }

    private static void caminho(ServerWorld a) {
        for (int z = 14; z <= 182; z++) for (int x = -3; x <= 3; x++) {
            por(a, x, 100, z, b(Math.abs(x) == 3 ? Blocks.QUARTZ_BRICKS : Blocks.SMOOTH_QUARTZ));
            for (int y = 101; y <= 112; y++) por(a, x, y, z, b(Blocks.AIR));
            if (Math.abs(x) == 3 && z % 8 == 0 && z > 20) {
                for (int y = 101; y <= 103; y++) por(a, x, y, z, b(Blocks.QUARTZ_PILLAR));
                por(a, x, 104, z, b(Blocks.PEARLESCENT_FROGLIGHT));
            }
        }
    }

    private static void altar(ServerWorld a) {
        for (int x = -3; x <= 3; x++) for (int z = 11; z <= 17; z++)
            por(a, x, 100, z, b(Math.abs(x) + Math.abs(z - 14) <= 2 ? Blocks.GOLD_BLOCK : Blocks.SMOOTH_QUARTZ));
        // arco de cristal atrás do coração
        for (int k = 0; k <= 24; k++) {
            double g = Math.PI * k / 24;
            por(a, Math.cos(g) * 5, 101 + Math.sin(g) * 7, 12, b(Blocks.AMETHYST_BLOCK));
        }
        a.setBlockState(CORACAO_POS, b(Blocks.OCHRE_FROGLIGHT));
    }

    private static void bola(ServerWorld a, double cx, double cy, double cz, double r, BlockState s) {
        BlockPos c = BlockPos.ofFloored(cx, cy, cz);
        int i = (int) Math.ceil(r);
        for (BlockPos pos : BlockPos.iterate(c.add(-i, -i, -i), c.add(i, i, i)))
            if (pos.getSquaredDistance(c) <= r * r) a.setBlockState(pos, s, 18);
    }

    private static void voltarDoArquivo(ServerPlayerEntity p) {
        MinecraftServer server = p.server;
        ServerWorld mundo = server.getOverworld();
        BlockPos pos = p.getSpawnPointPosition() != null && p.getSpawnPointDimension() == World.OVERWORLD
                ? p.getSpawnPointPosition() : mundo.getSpawnPos();
        mundo.getChunk(pos);
        p.teleport(mundo, pos.getX() + 0.5, pos.getY() + 1, pos.getZ() + 0.5, p.getYaw(), 0);
        if (p.getInventory().contains(new ItemStack(coracao))) {
            for (int i = 0; i < p.getInventory().size(); i++)
                if (p.getInventory().getStack(i).isOf(coracao)) p.getInventory().removeStack(i);
            mundo.getGameRules().get(IncursaoMod.ALEATORIA).set(true, server);
            Incursao.avisar(server, "§a§lO Coração do Multiverso despertou. §cUma incursão pode começar a qualquer momento.");
        }
    }

    static void exilarNoEspaco(ServerPlayerEntity p) {
        ServerWorld e = p.server.getWorld(ESPACO);
        e.getChunk(0, 0);
        Missao.construir(e, new BlockPos(0, 100, 0), new HashMap<>());
        p.addCommandTag(NO_ESPACO);
        p.teleport(e, 1.5, 100, 0.5, 0, 0);
        p.sendMessage(Text.literal("§8Só restam a nave e o vazio."), false);
    }
}
