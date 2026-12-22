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
    private static final BlockPos CORACAO_POS = new BlockPos(0, 101, 3);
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
        p.teleport(a, 0.5, 101, 10.5, 180, -10);
    }

    private static void arvore(ServerWorld a) {
        BlockState folha = Blocks.AZALEA_LEAVES.getDefaultState().with(net.minecraft.block.LeavesBlock.PERSISTENT, true);
        for (int x = -14; x <= 14; x++) for (int z = -14; z <= 14; z++) {
            if (x * x + z * z <= 196) a.setBlockState(new BlockPos(x, 100, z), Blocks.MOSS_BLOCK.getDefaultState());
            for (int y = -6; y <= 8; y++) if (x * x + y * y * 3 + z * z <= 144)
                a.setBlockState(new BlockPos(x, 122 + y, z), (x * 7 + y * 3 + z * 5) % 11 == 0
                        ? Blocks.VERDANT_FROGLIGHT.getDefaultState() : folha);
        }
        for (int y = 101; y <= 122; y++) for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++)
            if (x * x + z * z <= (y < 106 ? 5 : 2))
                a.setBlockState(new BlockPos(x, y, z), Blocks.WARPED_HYPHAE.getDefaultState());
        a.setBlockState(CORACAO_POS, Blocks.OCHRE_FROGLIGHT.getDefaultState());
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
