package com.exemplo.incursao;

import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.minecraft.block.Block;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.BlockItem;
import net.minecraft.server.MinecraftServer;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemGroups;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Final de paz: três emissários negociam e entregam o Repulsor de Mundos. */
final class Paz {
    private static final Block BLOCO = new RepulsorBlock();
    private static final Item REPULSOR = new BlockItem(BLOCO, new Item.Settings().maxCount(2));
    private static final String[] NOMES = {"Emissária Ana", "Emissário Bento", "Emissária Clara"};
    private static final Item[] PEDE = {Items.BREAD, Items.IRON_INGOT, Items.REDSTONE};
    private static final int[] QUANTO = {8, 16, 16};
    private static final String[] PEDIDO = {
        "Meu povo está com fome. Traga 8 pães e eu confio em você.",
        "O Repulsor precisa de um corpo forte. Traga 16 barras de ferro.",
        "Sem energia ele não liga. Traga 16 pós de redstone."
    };
    private static final int TODOS = 7; // um bit por emissário pago

    private static final List<UUID> emissarios = new ArrayList<>();
    private static int pagos;
    private static BlockPos blocoAqui, blocoLa;
    private static boolean hostis, respondeu, desistiram;
    private static int espera;
    private static final int PACIENCIA = 600; // 30 s para responder

    /** Enquanto for falso, ninguém da outra Terra ataca. */
    static boolean hostis() { return hostis; }

    static void quebrarTregua() { hostis = true; }

    static void registrar() {
        Registry.register(Registries.BLOCK, new Identifier("incursao", "repulsor"), BLOCO);
        Registry.register(Registries.ITEM, new Identifier("incursao", "repulsor"), REPULSOR);
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.TOOLS).register(g -> g.add(REPULSOR));

        UseEntityCallback.EVENT.register((player, world, hand, entity, hit) -> {
            if (world.isClient || !(player instanceof ServerPlayerEntity p)) return ActionResult.PASS;
            int i = emissarios.indexOf(entity.getUuid());
            if (i < 0) return ActionResult.PASS;
            if (hand == Hand.MAIN_HAND && Incursao.progressoAtual() >= 0) negociar(p, i);
            return ActionResult.SUCCESS; // não abre a troca de aldeão
        });

    }

    static void plantado(World w, BlockPos pos) {
        if (w.getRegistryKey() == World.OVERWORLD) blocoAqui = pos.toImmutable();
        else blocoLa = pos.toImmutable();
    }

    static void removido(World w, BlockPos pos) {
        if (w.getRegistryKey() == World.OVERWORLD && pos.equals(blocoAqui)) blocoAqui = null;
        if (w.getRegistryKey() == Missao.OUTRA && pos.equals(blocoLa)) blocoLa = null;
    }

    /** Botão direito em qualquer um dos dois: só liga com um plantado em cada Terra. */
    static void ativar(MinecraftServer server, PlayerEntity p) {
        if (desistiram)
            p.sendMessage(Text.literal("§7Eles desistiram do plano."), true);
        else if (blocoAqui == null || blocoLa == null)
            p.sendMessage(Text.literal("§7Plante um Repulsor em cada Terra. Falta o da "
                    + (blocoAqui == null ? "sua Terra." : "outra Terra.")), true);
        else if (!Incursao.empurrar(server))
            p.sendMessage(Text.literal("§7O Repulsor não responde agora."), true);
    }

    private static void negociar(ServerPlayerEntity p, int i) {
        respondeu = true;
        ItemStack mao = p.getMainHandStack();
        if ((pagos & 1 << i) == 0) {
            if (!mao.isOf(PEDE[i]) || mao.getCount() < QUANTO[i]) {
                falar(p, i, PEDIDO[i]);
                return;
            }
            mao.decrement(QUANTO[i]);
            pagos |= 1 << i;
            falar(p, i, pagos == TODOS ? "Está feito. São dois Repulsores: plante um em cada Terra e ligue."
                    : "Aceito. Agora convença os outros.");
        } else if (pagos != TODOS) {
            falar(p, i, "Já tenho a sua palavra. Fale com os outros.");
            return;
        }
        // quem perdeu o item recebe outro
        if (pagos == TODOS && !p.getInventory().contains(new ItemStack(REPULSOR))) p.giveItemStack(new ItemStack(REPULSOR, 2));
    }

    private static void falar(ServerPlayerEntity p, int i, String texto) {
        p.sendMessage(Text.literal("§b" + NOMES[i] + ": §f" + texto), false);
    }

    /** Aos 10% da contagem (3 min de 30) os três chegam; espera haver alguém no Overworld. */
    static void tick(ServerWorld mundo, int tempo, int total) {
        if (desistiram) return;
        // faltando 1/6 (5 min de 30) com alguém no Overworld, eles desistem e plantam a bomba
        if (tempo >= total - total / 6 && !mundo.getPlayers().isEmpty()) {
            desistiram = hostis = true;
            tirar(mundo);
            Incursao.avisar(mundo.getServer(), "§cOs emissários desistiram do plano. Agora é vocês ou eles.");
            Incursao.plantarBomba(mundo.getServer(), mundo.getPlayers().get(0));
            return;
        }
        if (!emissarios.isEmpty()) {
            if (!respondeu && !hostis && ++espera >= PACIENCIA) {
                hostis = true;
                Incursao.avisar(mundo.getServer(), "§cSem resposta. A outra Terra começou a atacar. §7Ainda dá para negociar.");
                for (ServerPlayerEntity p : mundo.getPlayers()) Incursao.invadir(mundo, p);
            }
            return;
        }
        if (tempo < total / 10 || mundo.getPlayers().isEmpty()) return;
        BlockPos centro = mundo.getPlayers().get(0).getBlockPos();
        BlockPos base = Incursao.posicaoPerto(mundo, centro, 6, 10);
        for (int i = 0; i < NOMES.length; i++) {
            VillagerEntity v = EntityType.VILLAGER.spawn(mundo, Incursao.posicaoPerto(mundo, base, 1, 3), SpawnReason.EVENT);
            if (v == null) continue;
            v.setCustomName(Text.literal("§b" + NOMES[i]));
            v.setCustomNameVisible(true);
            v.setAiDisabled(true);
            v.setInvulnerable(true);
            v.setPersistent();
            v.setGlowing(true);
            emissarios.add(v.getUuid());
        }
        Incursao.avisar(mundo.getServer(), "§bTrês emissários da outra Terra querem negociar. §7(X "
                + base.getX() + " Y " + base.getY() + " Z " + base.getZ() + ")");
    }

    static void encerrar(ServerWorld mundo) {
        tirar(mundo);
        hostis = respondeu = desistiram = false;
        espera = 0;
    }

    /** Remove os emissários e os Repulsores plantados. */
    private static void tirar(ServerWorld mundo) {
        for (UUID id : emissarios) {
            Entity e = mundo.getEntity(id);
            if (e != null) e.discard();
        }
        emissarios.clear();
        pagos = 0;
        BlockPos aqui = blocoAqui, la = blocoLa;
        if (aqui != null) mundo.removeBlock(aqui, false);
        if (la != null) mundo.getServer().getWorld(Missao.OUTRA).removeBlock(la, false);
        blocoAqui = blocoLa = null;
    }
}
