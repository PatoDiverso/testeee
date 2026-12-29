package com.exemplo.incursao;

import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.FallingBlockEntity;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.Heightmap;

/** Memória entre incursões, a vila da outra Terra e os destroços que caem na sua. */
final class Multiverso {
    static final int SALVAS = 1, CAIU = 2, DESTRUIU = 3; // como a última incursão acabou
    private static final String TAG = "incursao_morador";
    private static final String[] NOMES = {"Lia", "Tomé", "Rosa"};
    private static final String[] FALAS = {
        "Guardei uma carta caso a gente não esteja aqui amanhã.",
        "Meu filho pergunta se o céu de vocês também está vermelho.",
        "Plantei a horta mesmo assim. Alguém pode colher, né?"
    };

    private static int ultimo, contagem;
    private static BlockPos vila;

    static void registrar() {
        UseEntityCallback.EVENT.register((player, world, hand, entity, hit) -> {
            if (world.isClient || !entity.getCommandTags().contains(TAG)) return ActionResult.PASS;
            if (hand == Hand.MAIN_HAND)
                for (int i = 0; i < NOMES.length; i++)
                    if (entity.getName().getString().endsWith(NOMES[i]))
                        player.sendMessage(Text.literal("§e" + NOMES[i] + ": §f" + FALAS[i]), false);
            return ActionResult.SUCCESS; // sem troca de aldeão
        });
    }

    // ---- memória ----

    static void terminou(int resultado) {
        ultimo = resultado;
        contagem++;
    }

    static boolean desconfiados() { return ultimo == DESTRUIU; }

    static String saudacao() {
        return ultimo == DESTRUIU ? "Soubemos o que vocês fizeram com a outra Terra. "
                : ultimo == CAIU ? "Já vimos um mundo cair. Não deixe ser o seu. "
                : ultimo == SALVAS ? "Contam que vocês salvaram dois mundos. " : "";
    }

    /** Aplica o passado à nova incursão e devolve os ticks a somar na contagem. */
    static int aoIniciar(MinecraftServer server, int total) {
        boolean finalDoCiclo = contagem % 4 == 3;
        if (ultimo == SALVAS && !server.getOverworld().getPlayers().isEmpty()) {
            ServerPlayerEntity p = server.getOverworld().getPlayers().get(0);
            p.giveItemStack(new ItemStack(Items.BREAD, 8));
            p.giveItemStack(new ItemStack(Items.IRON_INGOT, 8));
            p.giveItemStack(new ItemStack(Items.REDSTONE, 8));
            Incursao.avisar(server, "§bUm povo que vocês salvaram mandou suprimentos.");
        }
        if (ultimo == DESTRUIU) Incursao.avisar(server, "§cDo outro lado, já sabem o que vocês fizeram da última vez.");
        if (!finalDoCiclo) return 0;
        Incursao.avisar(server, "§4§lINCURSÃO FINAL DO CICLO!");
        if (ultimo != SALVAS) return -total / 5;
        Incursao.avisar(server, "§bVelhos aliados seguram o céu: +5 minutos.");
        return 5 * 60 * 20;
    }

    // ---- vila ----

    static boolean longeDaVila(BlockPos pos) {
        return vila == null || pos.getSquaredDistance(vila) > 24 * 24;
    }

    static void montarVila(ServerWorld la, BlockPos nave) {
        if (vila != null) return;
        BlockPos alvo = nave.add(45, 0, 0);
        la.getChunk(alvo);
        vila = la.getTopPosition(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, alvo);
        for (int i = 0; i < NOMES.length; i++) {
            BlockPos c = vila.add(0, 0, (i - 1) * 9);
            casa(la, c);
            VillagerEntity v = EntityType.VILLAGER.spawn(la, c, SpawnReason.EVENT);
            if (v == null) continue;
            v.setCustomName(Text.literal("§e" + NOMES[i]));
            v.setCustomNameVisible(true);
            v.setInvulnerable(true);
            v.setPersistent();
            v.addCommandTag(TAG);
        }
    }

    /** Casa 5x5 de pedra, que o fogo não leva. */
    private static void casa(ServerWorld la, BlockPos c) {
        for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) for (int y = -1; y <= 3; y++) {
            boolean parede = Math.abs(x) == 2 || Math.abs(z) == 2;
            boolean porta = x == -2 && z == 0 && y < 2;
            Block b = y == -1 || y == 3 ? Blocks.COBBLESTONE : parede && !porta ? Blocks.STONE_BRICKS : Blocks.AIR;
            la.setBlockState(c.add(x, y, z), b.getDefaultState());
        }
        la.setBlockState(c.add(1, 0, 1), Blocks.LANTERN.getDefaultState());
    }

    static void desmontarVila(ServerWorld la) {
        if (vila == null) return;
        la.getChunk(vila);
        for (Entity e : la.getEntitiesByClass(VillagerEntity.class, new Box(vila).expand(64),
                v -> v.getCommandTags().contains(TAG))) e.discard();
        vila = null;
    }

    // ---- destroços ----

    /** No último quarto, pedaços da outra Terra caem perto dos jogadores a cada 10 s. */
    static void destrocos(ServerWorld mundo, int tempo, float progresso) {
        if (progresso < 0.75f || tempo % 200 != 0 || !mundo.getGameRules().getBoolean(IncursaoMod.DESTRUIR)) return;
        Random r = mundo.random;
        Block[] tipos = {Blocks.STONE_BRICKS, Blocks.OAK_PLANKS, Blocks.BOOKSHELF, Blocks.HAY_BLOCK, Blocks.COBBLESTONE};
        for (ServerPlayerEntity p : mundo.getPlayers()) {
            BlockPos alto = Incursao.posicaoPerto(mundo, p.getBlockPos(), 10, 28).up(30);
            for (BlockPos pos : BlockPos.iterate(alto, alto.add(2, 1, 2)))
                if (mundo.isAir(pos) && r.nextInt(3) != 0)
                    FallingBlockEntity.spawnFromBlock(mundo, pos.toImmutable(), tipos[r.nextInt(tipos.length)].getDefaultState());
            if (r.nextInt(4) != 0) continue;
            VillagerEntity v = EntityType.VILLAGER.spawn(mundo, alto.up(3), SpawnReason.EVENT);
            if (v == null) continue;
            v.setCustomName(Text.literal("§bSobrevivente da outra Terra"));
            v.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOW_FALLING, 600));
        }
    }
}
