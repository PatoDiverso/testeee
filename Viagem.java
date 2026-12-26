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
    static Item machado;
    private static Item coracao;

    private static RegistryKey<World> chave(String n) {
        return RegistryKey.of(RegistryKeys.WORLD, new Identifier("incursao", n));
    }

    private static Item item(String nome) {
        return Registry.register(Registries.ITEM, new Identifier("incursao", nome), new Item(new Item.Settings().maxCount(1)));
    }

    static void registrar() {
        machado = item("machado");
        coracao = item("coracao");
        Poderes.registrar();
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
            net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.send(p, new Identifier("incursao", "abrir_machado"),
                    net.fabricmc.fabric.api.networking.v1.PacketByteBufs.create());
            return TypedActionResult.success(s);
        });
        UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
            if (world.isClient || world.getRegistryKey() != ARQUIVO || !hit.getBlockPos().equals(CORACAO_POS))
                return ActionResult.PASS;
            ItemStack c = new ItemStack(coracao);
            if (!player.getInventory().contains(c)) player.giveItemStack(c);
            return ActionResult.SUCCESS;
        });
        // o ermo infinito e sua tempestade
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(server -> {
            ServerWorld a = server.getWorld(ARQUIVO);
            if (a == null) return;
            for (ServerPlayerEntity p : a.getPlayers()) {
                povoar(a, p);
                if (a.random.nextInt(160) != 0) continue;
                net.minecraft.entity.LightningEntity raio = net.minecraft.entity.EntityType.LIGHTNING_BOLT.create(a);
                if (raio == null) continue;
                double g = a.random.nextDouble() * Math.PI * 2;
                raio.refreshPositionAfterTeleport(p.getX() + Math.cos(g) * 70, 101, p.getZ() + Math.sin(g) * 70);
                raio.setCosmetic(true);
                a.spawnEntity(raio);
            }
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
                if (server.getTicks() % 4 == 0) nevoa(a, p);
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

    /** Nuvens azuis, verdes e escuras em volta da árvore, visíveis de longe. */
    private static void nevoa(ServerWorld a, ServerPlayerEntity p) {
        float[][] cores = {{0.35f, 0.75f, 0.95f}, {0.3f, 0.8f, 0.5f}, {0.03f, 0.08f, 0.1f}};
        for (int n = 0; n < 24; n++) {
            float[] cor = cores[n % 3];
            double g = a.random.nextDouble() * Math.PI * 2, d = 35 + a.random.nextInt(45);
            double y = n % 3 == 0 ? 160 + a.random.nextInt(65) : 101 + a.random.nextInt(35);
            a.spawnParticles(p, new net.minecraft.particle.DustParticleEffect(
                            new org.joml.Vector3f(cor[0], cor[1], cor[2]), 4f), true,
                    Math.cos(g) * d, y, Math.sin(g) * d, 6, 4, 2.5, 4, 0);
        }
    }

    static void viajar(ServerPlayerEntity p) {
        if (p.getWorld().getRegistryKey() == World.OVERWORLD) irAoArquivo(p);
        else if (p.getWorld().getRegistryKey() == ARQUIVO) voltarDoArquivo(p);
        else p.sendMessage(Text.literal("§7A Bifrost não responde. Não há caminho de volta."), true);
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

    /** Povoa o ermo infinito conforme o jogador anda: no máximo 2 pedaços por tick. */
    private static void povoar(ServerWorld a, ServerPlayerEntity p) {
        int px = p.getBlockX() >> 4, pz = p.getBlockZ() >> 4, feitos = 0;
        for (int anel = 0; anel <= 7; anel++)
            for (int dx = -anel; dx <= anel; dx++) for (int dz = -anel; dz <= anel; dz++) {
                if (Math.max(Math.abs(dx), Math.abs(dz)) != anel) continue;
                int cx = px + dx, cz = pz + dz;
                if (!a.isChunkLoaded(cx, cz)) continue;
                BlockPos marca = new BlockPos(cx * 16, 1, cz * 16); // lembra o que já foi feito
                if (a.getBlockState(marca).isOf(Blocks.BEDROCK)) continue;
                a.setBlockState(marca, b(Blocks.BEDROCK), 18);
                decorar(a, cx * 16, cz * 16, new java.util.Random(cx * 341873128712L + cz * 132897987541L));
                if (++feitos >= 2) return;
            }
    }

    private static void noChao(ServerWorld a, int x, int y, int z, BlockState s) {
        // não mexe na clareira da árvore nem no caminho
        if (x * x + z * z < 66 * 66 || (Math.abs(x) < 7 && z > 0 && z < 190)) return;
        por(a, x, y, z, s);
    }

    private static void decorar(ServerWorld a, int ox, int oz, java.util.Random r) {
        for (int i = 0; i < 4; i++) { // manchas de terra rachada
            int x = ox + r.nextInt(16), z = oz + r.nextInt(16), raio = 2 + r.nextInt(3);
            for (int dx = -raio; dx <= raio; dx++) for (int dz = -raio; dz <= raio; dz++)
                if (dx * dx + dz * dz <= raio * raio && r.nextInt(5) > 0)
                    noChao(a, x + dx, 100, z + dz, b(r.nextInt(3) == 0 ? Blocks.PACKED_MUD : Blocks.COARSE_DIRT));
        }
        for (int i = 0; i < 45; i++) { // capim alto e galhos secos
            int x = ox + r.nextInt(16), z = oz + r.nextInt(16);
            noChao(a, x, 101, z, b(r.nextInt(3) == 0 ? Blocks.DEAD_BUSH : Blocks.GRASS));
        }
        for (int i = 0, n = 3 + r.nextInt(5); i < n; i++) arbusto(a, ox + r.nextInt(16), oz + r.nextInt(16), r);
        int sorte = r.nextInt(30), x = ox + 8, z = oz + 8;
        if (sorte < 3) { // colunas quebradas
            for (int c = 0; c < 5; c++)
                for (int y = 101, topo = 102 + r.nextInt(7); y < topo; y++)
                    noChao(a, x - 6 + c * 3, y, z, b(r.nextInt(3) == 0 ? Blocks.CRACKED_STONE_BRICKS : Blocks.STONE_BRICKS));
        } else if (sorte == 3) { // casco de um barco encalhado
            for (int k = -7; k <= 7; k++) {
                int larg = 4 - Math.abs(k) / 2;
                for (int w = -larg; w <= larg; w++) {
                    int alto = Math.abs(w) == larg ? 3 + r.nextInt(2) : 1;
                    for (int y = 0; y < alto; y++) noChao(a, x + k, 100 + y + (k + 7) / 5, z + w, b(Blocks.SPRUCE_PLANKS));
                }
            }
            for (int y = 101; y < 111; y++) noChao(a, x, y, z, b(Blocks.STRIPPED_SPRUCE_LOG));
        } else if (sorte == 4) { // arco que não leva a lugar nenhum
            for (int k = 0; k <= 40; k++) {
                double g = Math.PI * k / 40;
                noChao(a, x + (int) Math.round(Math.cos(g) * 6), 101 + (int) Math.round(Math.sin(g) * 9), z,
                        b(Blocks.MOSSY_STONE_BRICKS));
            }
        } else if (sorte == 5) { // um mundo caído, meio enterrado
            for (int dx = -5; dx <= 5; dx++) for (int y = -3; y <= 5; y++) for (int dz = -5; dz <= 5; dz++)
                if (dx * dx + y * y + dz * dz <= 26)
                    noChao(a, x + dx, 101 + y, z + dz, b(r.nextInt(12) == 0 ? Blocks.CRYING_OBSIDIAN
                            : Blocks.CRACKED_DEEPSLATE_TILES));
        }
    }

    private static void arbusto(ServerWorld a, int cx, int cz, java.util.Random r) {
        net.minecraft.block.Block[] tipos = {Blocks.OAK_LEAVES, Blocks.AZALEA_LEAVES, Blocks.ACACIA_LEAVES, Blocks.MANGROVE_ROOTS};
        net.minecraft.block.Block tipo = tipos[r.nextInt(tipos.length)];
        BlockState s = tipo.getDefaultState();
        if (tipo != Blocks.MANGROVE_ROOTS) s = s.with(net.minecraft.block.LeavesBlock.PERSISTENT, true);
        int raio = 1 + r.nextInt(3);
        for (int x = -raio; x <= raio; x++) for (int y = 0; y <= raio; y++) for (int z = -raio; z <= raio; z++)
            if (x * x + y * y * 2 + z * z <= raio * raio && r.nextInt(5) > 0) noChao(a, cx + x, 101 + y, cz + z, s);
    }

    private static void arvore(ServerWorld a) {
        java.util.Random r = new java.util.Random(23);
        for (BlockPos pos : BlockPos.iterate(-116, 101, -116, 116, 240, 116))
            if (!a.getBlockState(pos).isAir()) a.setBlockState(pos, b(Blocks.AIR), 18);
        solo(a, r);
        raizes(a, r);
        tronco(a);
        copaGigante(a, r);
        universos(a, r);
        caminho(a);
        altar(a);
        por(a, 0, 42, 0, b(Blocks.BEDROCK));
    }

    private static void solo(ServerWorld a, java.util.Random r) {
        for (int x = -60; x <= 60; x++) for (int z = -60; z <= 60; z++) {
            double d = Math.sqrt(x * x + z * z);
            if (d > 60) continue;
            por(a, x, 100, z, b(d > 19 && d < 30 ? Blocks.WATER
                    : r.nextInt(30) == 0 ? Blocks.OCHRE_FROGLIGHT : Blocks.MOSS_BLOCK));
        }
    }

    /** Cinco troncos trançados que se abrem no alto. */
    private static void tronco(ServerWorld a) {
        for (int y = 101; y <= 182; y++) {
            double f = (y - 101) / 81.0;
            double afasta = 3 + 8 * Math.pow(1 - f, 3) + 12 * f * f * f, grosso = 5.2 - 2.4 * f;
            for (int i = 0; i < 5; i++) {
                double g = i * 1.2566 + f * 4.2;
                double x = Math.cos(g) * afasta, z = Math.sin(g) * afasta;
                bola(a, x, y, z, grosso, b(y % 11 < 3 ? Blocks.LIME_CONCRETE : Blocks.VERDANT_FROGLIGHT));
                // veio de luz no lado de fora de cada tronco
                por(a, x + Math.cos(g) * grosso, y, z + Math.sin(g) * grosso, b(Blocks.SEA_LANTERN));
            }
            bola(a, 0, y, 0, 2.5, b(Blocks.VERDANT_FROGLIGHT));
        }
    }

    private static void raizes(ServerWorld a, java.util.Random r) {
        for (int i = 0; i < 26; i++) {
            double ang = i * 0.2417 + r.nextDouble() * 0.2, fase = r.nextDouble() * 6;
            int tam = 28 + r.nextInt(34);
            for (int k = 8; k < tam; k++) {
                double f = k / (double) tam, c = ang + 0.35 * Math.sin(k * 0.16 + fase);
                double y = 101 + 14 * Math.pow(Math.max(0, 0.45 - f), 1.3) * 2.2 + 3 * Math.abs(Math.sin(k * 0.22 + fase)) * (1 - f);
                bola(a, Math.cos(c) * k, y, Math.sin(c) * k, 2.8 * (1 - f) + 0.6,
                        b(i % 3 == 0 ? Blocks.DARK_PRISMARINE : Blocks.GREEN_CONCRETE));
            }
        }
    }

    /** Copa única e cheia, formada por dezenas de tufos. */
    private static void copaGigante(ServerWorld a, java.util.Random r) {
        for (int i = 0; i < 110; i++) {
            // pontos espalhados de modo uniforme numa cúpula
            double h = 1 - (i + 0.5) / 110 * 1.15, anel = Math.sqrt(Math.max(0, 1 - h * h)), g = i * 2.39996;
            double x = Math.cos(g) * anel * 52, z = Math.sin(g) * anel * 52, y = 185 + h * 32;
            // galho do topo do tronco até o tufo
            for (int k = 0; k <= 50; k++) {
                double f = k / 50.0;
                if (i % 3 == 0) bola(a, x * f, 170 + (y - 170) * Math.sqrt(f), z * f, 2.2 - 1.7 * f, b(Blocks.DARK_PRISMARINE));
            }
            tufo(a, r, BlockPos.ofFloored(x, y, z), 8 + r.nextInt(4));
        }
        for (int i = 0; i < 14; i++) // miolo, para não ficar oco
            tufo(a, r, BlockPos.ofFloored(r.nextInt(60) - 30, 184 + r.nextInt(24), r.nextInt(60) - 30), 10);
    }

    private static void tufo(ServerWorld a, java.util.Random r, BlockPos c, int raio) {
        BlockState rosa = Blocks.CHERRY_LEAVES.getDefaultState().with(net.minecraft.block.LeavesBlock.PERSISTENT, true);
        BlockState[] azuis = {b(Blocks.PACKED_ICE), b(Blocks.LIGHT_BLUE_STAINED_GLASS), b(Blocks.LIGHT_BLUE_WOOL)};
        boolean tufoRosa = r.nextInt(7) == 0;
        BlockState azul = azuis[r.nextInt(azuis.length)];
        for (int x = -raio; x <= raio; x++) for (int y = -raio; y <= raio; y++) for (int z = -raio; z <= raio; z++) {
            double d = Math.sqrt(x * x + y * y * 2.2 + z * z) / raio;
            if (d > 1 || r.nextInt(100) > (d > 0.65 ? 48 : 9)) continue;
            soAr(a, c.getX() + x, c.getY() + y, c.getZ() + z,
                    r.nextInt(28) == 0 ? b(Blocks.SEA_LANTERN) : tufoRosa || r.nextInt(12) == 0 ? rosa : azul);
        }
    }

    /** Galhos secos e retorcidos ao redor do tronco. */
    private static void universos(ServerWorld a, java.util.Random r) {
        for (int i = 0; i < 18; i++) {
            if (i == 1 || i == 5 || i == 8 || i == 12 || i == 15) continue;
            double ang = i * Math.PI / 9 + 0.17, fase = r.nextDouble() * 6;
            int tam = 30 + r.nextInt(14), alto = 128 + (i * 11) % 30;
            for (int k = 6; k < tam; k++) {
                double f = k / (double) tam, c = ang + 0.28 * Math.sin(k * 0.19 + fase);
                double x = Math.cos(c) * k, z = Math.sin(c) * k;
                double y = alto + 10 * f + 4 * Math.sin(k * 0.3 + fase);
                bola(a, x, y, z, 1.7 * (1 - f) + 0.6, b(Blocks.GREEN_CONCRETE));
                if (k % 9 == 0)
                    for (int n = 1; n < 7; n++)
                        soAr(a, x + n * Math.cos(c + 1.6), y - n * 0.7, z + n * Math.sin(c + 1.6), b(Blocks.GREEN_CONCRETE));
            }
        }
    }

    private static void soAr(ServerWorld a, double x, double y, double z, BlockState s) {
        BlockPos pos = BlockPos.ofFloored(x, y, z);
        if (a.getBlockState(pos).isAir()) a.setBlockState(pos, s, 18);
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
