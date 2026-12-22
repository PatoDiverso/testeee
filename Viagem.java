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
        if (!a.getBlockState(CORACAO_POS).isOf(Blocks.OCHRE_FROGLIGHT)) arvore(a);
        p.teleport(a, 0.5, 101, 72.5, 180, -35);
    }

    private static void arvore(ServerWorld a) {
        java.util.Random r = new java.util.Random(7);
        for (int x = -80; x <= 80; x++) for (int z = -80; z <= 80; z++) {
            double d = Math.sqrt(x * x + z * z);
            if (d > 80) continue;
            for (int y = 100; y >= 100 - (int) ((80 - d) / 9); y--)
                a.setBlockState(new BlockPos(x, y, z), (y == 100 ? Blocks.MOSS_BLOCK : Blocks.DEEPSLATE).getDefaultState(), 18);
        }
        BlockState luz = Blocks.VERDANT_FROGLIGHT.getDefaultState();
        BlockState casca = Blocks.STRIPPED_WARPED_HYPHAE.getDefaultState();
        BlockState escuro = Blocks.DARK_OAK_WOOD.getDefaultState();
        // três troncos entrelaçados em volta de um núcleo de luz
        for (int y = 101; y <= 168; y++) {
            double f = (y - 101) / 67.0, abre = 3 + 9 * Math.pow(2 * f - 1, 2);
            bola(a, 0, y, 0, 2.5, luz);
            for (int t = 0; t < 3; t++) {
                double ang = t * 2.094 + y * 0.07;
                bola(a, Math.cos(ang) * abre, y, Math.sin(ang) * abre, 3.6 - f, t == 0 && y % 7 < 3 ? luz : casca);
            }
        }
        // raízes retorcidas e escuras
        for (int i = 0; i < 16; i++) {
            double ang = i * 0.3927 + r.nextDouble() * 0.3;
            int tam = 32 + r.nextInt(30);
            for (int k = 6; k < tam; k++) {
                double curva = ang + 0.35 * Math.sin(k * 0.17 + i), f = k / (double) tam;
                bola(a, Math.cos(curva) * k, 101 + 12 * Math.max(0, 0.4 - f) + 2 * Math.abs(Math.sin(k * 0.25 + i)),
                        Math.sin(curva) * k, 3 * (1 - f) + 0.6, escuro);
            }
        }
        // galhos longos, cada um com uma massa de copa
        for (int i = 0; i < 30; i++) {
            double ang = i * 2.39996, dist = 10 + 48 * Math.sqrt((i + 0.5) / 30), topo = 214 - dist * 0.7 + r.nextInt(10);
            for (int k = 0; k <= 40; k++) {
                double f = k / 40.0;
                bola(a, Math.cos(ang) * dist * f, 160 + (topo - 160) * Math.sqrt(f), Math.sin(ang) * dist * f,
                        2.6 - 2 * f, escuro);
            }
            copa(a, r, Math.cos(ang) * dist, topo, Math.sin(ang) * dist, 9 + r.nextInt(5));
        }
        copa(a, r, 0, 216, 0, 18);
        for (BlockPos pos : BlockPos.iterate(-2, 101, 9, 2, 104, 24)) a.setBlockState(pos, Blocks.AIR.getDefaultState(), 18);
        a.setBlockState(CORACAO_POS, Blocks.OCHRE_FROGLIGHT.getDefaultState());
    }

    private static void copa(ServerWorld a, java.util.Random r, double cx, double cy, double cz, int raio) {
        BlockPos c = BlockPos.ofFloored(cx, cy, cz);
        for (BlockPos pos : BlockPos.iterate(c.add(-raio, -raio / 2, -raio), c.add(raio, raio / 2, raio))) {
            int x = pos.getX() - c.getX(), y = (pos.getY() - c.getY()) * 2, z = pos.getZ() - c.getZ();
            if (x * x + y * y + z * z > raio * raio || r.nextInt(100) > 34) continue;
            int n = r.nextInt(100);
            a.setBlockState(pos, (n < 55 ? Blocks.LIGHT_BLUE_STAINED_GLASS : n < 85 ? Blocks.CYAN_STAINED_GLASS
                    : n < 94 ? Blocks.SEA_LANTERN : Blocks.PEARLESCENT_FROGLIGHT).getDefaultState(), 18);
        }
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
