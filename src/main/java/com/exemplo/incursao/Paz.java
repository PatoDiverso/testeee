package com.exemplo.incursao;

import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.block.Block;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.BlockItem;
import net.minecraft.server.MinecraftServer;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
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

/** Final de paz: três emissários negociam e entregam o Repulsor de Mundos (30% de funcionar). */
final class Paz {
    private static final Block BLOCO = new RepulsorBlock();
    private static final Item REPULSOR = new BlockItem(BLOCO, new Item.Settings().maxCount(1));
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
    private static BlockPos blocoAqui;
    private static boolean hostis, respondeu, desistiram, falhou;
    private static boolean ataque; // escolhido no Repulsor
    private static int espera, disparo, proximaEntrega;
    private static final int CARGA = 100; // 5 s de raio antes do resultado
    private static final float CHANCE = 0.3f;
    private static final int PACIENCIA = 600; // 30 s para responder

    /** Enquanto for falso, ninguém da outra Terra ataca. */
    static void limparSessao() { proximaEntrega = 0; }

    static boolean hostis() { return hostis; }

    static boolean ehEmissario(UUID id) { return emissarios.contains(id); }

    static void quebrarTregua() { hostis = true; }

    static final Identifier ABRIR = new Identifier("incursao", "repulsor_abrir");
    static final Identifier ESCOLHA = new Identifier("incursao", "repulsor_escolha");

    static void registrar() {
        ServerPlayNetworking.registerGlobalReceiver(ESCOLHA, (server, p, handler, buf, sender) -> {
            boolean atacar = buf.readBoolean();
            server.execute(() -> escolher(p, atacar));
        });
        Registry.register(Registries.BLOCK, new Identifier("incursao", "repulsor"), BLOCO);
        Registry.register(Registries.ITEM, new Identifier("incursao", "repulsor"), REPULSOR);
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.TOOLS).register(g -> g.add(REPULSOR));

        UseEntityCallback.EVENT.register((player, world, hand, entity, hit) -> {
            if (world.isClient || !(player instanceof ServerPlayerEntity p)) return ActionResult.PASS;
            int i = emissarios.indexOf(entity.getUuid());
            if (i < 0 || falhou) return ActionResult.PASS;
            if (hand == Hand.MAIN_HAND && Incursao.progressoAtual() >= 0) negociar(p, i);
            return ActionResult.SUCCESS; // não abre a troca de aldeão
        });

    }

    static void plantado(World w, BlockPos pos) {
        blocoAqui = pos.toImmutable();
    }

    static void removido(World w, BlockPos pos) {
        if (w.getRegistryKey() == World.OVERWORLD && pos.equals(blocoAqui)) blocoAqui = null;
    }

    static BlockPos bloco() { return blocoAqui; }

    static boolean ataque() { return ataque; }

    /** Botão direito no Repulsor: começa o disparo. */
    static void ativar(MinecraftServer server, PlayerEntity p) {
        if (desistiram || falhou)
            p.sendMessage(Text.literal("§7Eles desistiram do plano."), true);
        else if (blocoAqui == null)
            p.sendMessage(Text.literal("§7Plante o Repulsor na sua Terra."), true);
        else if (disparo == 0) {
            if (!Incursao.podeEmpurrar()) {
                p.sendMessage(Text.literal("§7O Repulsor não responde agora."), true);
                return;
            }
            ServerPlayNetworking.send((ServerPlayerEntity) p, ABRIR, PacketByteBufs.create());
        }
    }

    /** Resposta da tela do Repulsor. Confere tudo de novo: o pacote vem do cliente. */
    private static void escolher(ServerPlayerEntity p, boolean atacar) {
        if (desistiram || falhou || disparo != 0 || blocoAqui == null || !Incursao.podeEmpurrar()
                || p.getWorld().getRegistryKey() != World.OVERWORLD || p.getBlockPos().getSquaredDistance(blocoAqui) > 100) return;
        ataque = atacar;
        disparo = 1;
        p.getServerWorld().playSound(null, blocoAqui, SoundEvents.BLOCK_BEACON_ACTIVATE, SoundCategory.BLOCKS, 4f, 0.6f);
        Incursao.avisar(p.server, atacar ? "§cO Repulsor vai virar as Terras umas contra as outras..."
                : "§bO Repulsor mira as outras Terras...");
    }

    private static void disparar(ServerWorld mundo) {
        if (blocoAqui == null) { // quebraram no meio da carga
            disparo = 0;
            return;
        }
        Incursao.feixe(mundo.getServer(), blocoAqui, 0f);
        if (++disparo <= CARGA) return;
        disparo = 0;
        if (mundo.random.nextFloat() < CHANCE) {
            Incursao.empurrar(mundo.getServer());
            return;
        }
        falhou = hostis = true;
        BlockPos pos = blocoAqui;
        mundo.removeBlock(pos, false); // antes da explosão: o bloco é à prova dela
        mundo.createExplosion(null, pos.getX() + 1, pos.getY() + 1, pos.getZ() + 1, 4f,
                mundo.getGameRules().getBoolean(IncursaoMod.DESTRUIR)
                        ? World.ExplosionSourceType.TNT : World.ExplosionSourceType.NONE);
        Incursao.avisar(mundo.getServer(), "§cO Repulsor explodiu. Os emissários acham que foi traição!");
        for (ServerPlayerEntity p : mundo.getPlayers()) Incursao.invadir(mundo, p);
    }

    private static void negociar(ServerPlayerEntity p, int i) {
        respondeu = true;
        ItemStack mao = p.getMainHandStack();
        if ((pagos & 1 << i) == 0) {
            if (!mao.isOf(PEDE[i]) || mao.getCount() < QUANTO[i]) {
                falar(p, i, Multiverso.saudacao() + PEDIDO[i]);
                return;
            }
            mao.decrement(QUANTO[i]);
            pagos |= 1 << i;
            falar(p, i, pagos == TODOS ? "Está feito. Plante o Repulsor na sua Terra e ligue. Pode não funcionar."
                    : "Aceito. Agora convença os outros.");
        } else if (pagos != TODOS) {
            falar(p, i, "Já tenho a sua palavra. Fale com os outros.");
            return;
        }
        // quem perdeu o item recebe outro (com recarga de 30 s para evitar duplicação)
        int agora = p.server.getTicks();
        if (pagos == TODOS && blocoAqui == null && agora >= proximaEntrega
                && !p.getInventory().contains(new ItemStack(REPULSOR))) {
            p.giveItemStack(new ItemStack(REPULSOR));
            proximaEntrega = agora + 600;
        }
    }

    private static void falar(ServerPlayerEntity p, int i, String texto) {
        p.sendMessage(Text.literal("§b" + NOMES[i] + ": §f" + texto), false);
    }

    /** Aos 10% da contagem (3 min de 30) os três chegam; espera haver alguém no Overworld. */
    static void tick(ServerWorld mundo, int tempo, int total) {
        if (desistiram) return;
        if (disparo > 0) {
            disparar(mundo);
            return;
        }
        // faltando 1/6 (5 min de 30) com alguém no Overworld, eles desistem e plantam a bomba
        if (tempo >= total - total / 6 && !mundo.getPlayers().isEmpty()) {
            desistiram = hostis = true;
            if (!falhou) { // depois da falha os emissários continuam lutando
                tirar(mundo);
                Incursao.avisar(mundo.getServer(), "§cOs emissários desistiram do plano. Agora é vocês ou eles.");
            }
            Incursao.plantarBomba(mundo.getServer(), mundo.getPlayers().get(0));
            return;
        }
        if (falhou) { // também pega os que estavam em chunk descarregado
            for (UUID id : emissarios)
                if (mundo.getEntity(id) instanceof Invasor v && (v.isAiDisabled() || v.isInvulnerable())) v.enfurecer();
            return;
        }
        if (!emissarios.isEmpty()) {
            // se algum emissário existente ainda veio salvo como preso/invulnerável, solta agora
            for (UUID id : emissarios) {
                if (mundo.getEntity(id) instanceof Invasor v) {
                    if (v.isAiDisabled()) v.setAiDisabled(false);
                    if (v.isInvulnerable()) v.setInvulnerable(false);
                }
            }
            if (!respondeu && !hostis && ++espera >= (Multiverso.desconfiados() ? PACIENCIA / 2 : PACIENCIA)) {
                hostis = true;
                Incursao.avisar(mundo.getServer(), "§cSem resposta. A outra Terra começou a atacar. §7Ainda dá para negociar.");
                for (ServerPlayerEntity p : mundo.getPlayers()) Incursao.invadir(mundo, p);
            }
            return;
        }
        if (tempo < total / 10 || mundo.getPlayers().isEmpty()) return;
        BlockPos centro = mundo.getPlayers().get(0).getBlockPos();
        BlockPos base = Incursao.posicaoPerto(mundo, centro, 8, 12);
        for (int i = 0; i < NOMES.length; i++) {
            // Espaça os três emissários para não nascerem empilhados no mesmo bloco
            int dx = (i - 1) * 3;
            int dz = i == 1 ? 2 : -1;
            BlockPos posEm = mundo.getTopPosition(net.minecraft.world.Heightmap.Type.MOTION_BLOCKING_NO_LEAVES,
                    base.add(dx, 0, dz));
            Invasor v = Invasor.TIPO.spawn(mundo, posEm, SpawnReason.EVENT);
            if (v == null) continue;
            v.equipStack(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
            v.equipStack(EquipmentSlot.HEAD, ItemStack.EMPTY);
            v.setCustomName(Text.literal("§b" + NOMES[i]));
            v.setCustomNameVisible(true);
            v.setAiDisabled(false);
            v.setInvulnerable(false);
            v.setPersistent();
            v.setGlowing(true);
            emissarios.add(v.getUuid());
        }
        Incursao.avisar(mundo.getServer(), "§bTrês emissários da outra Terra querem negociar. §7(X "
                + base.getX() + " Y " + base.getY() + " Z " + base.getZ() + ")");
    }

    static void encerrar(ServerWorld mundo) {
        tirar(mundo);
        hostis = respondeu = desistiram = falhou = ataque = false;
        espera = disparo = proximaEntrega = 0;
    }

    /** Remove os emissários; o Repulsor plantado continua no mundo. */
    private static void tirar(ServerWorld mundo) {
        for (UUID id : emissarios) {
            Entity e = mundo.getEntity(id);
            if (e != null) e.discard();
        }
        emissarios.clear();
        pagos = 0;
    }
}
