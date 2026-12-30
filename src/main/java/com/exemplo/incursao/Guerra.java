package com.exemplo.incursao;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.LightningEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.SpawnReason;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Heightmap;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Com duas ou mais inimigas, cada uma manda soldados para a sua Terra, e eles lutam entre si. */
public final class Guerra {
    private static final String TAG = "incursao_guerra", TIME = "incursao_time_";
    private static final int ONDA = 600, MAXIMO = 16; // uma onda a cada 30 s
    private static final int GUERRA_TENTATIVA = 4800; // a cada 4 min tenta destruir outra Terra
    private static final int AVISO_TICKS = 100; // 5 s de alerta antes da destruição
    private static final Set<UUID> SOLDADOS = new HashSet<>();
    public static final net.minecraft.util.Identifier ALERTA =
            new net.minecraft.util.Identifier("incursao", "guerra_alerta");
    private static int ataqueTempo, ataqueAtacante = -1, ataqueAlvo = -1;

    private static void enviarAlerta(net.minecraft.server.MinecraftServer server) {
        for (ServerPlayerEntity sp : server.getPlayerManager().getPlayerList()) {
            var buf = net.fabricmc.fabric.api.networking.v1.PacketByteBufs.create();
            buf.writeInt(ataqueAtacante);
            buf.writeInt(ataqueAlvo);
            buf.writeInt(ataqueTempo);
            net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.send(sp, ALERTA, buf);
        }
    }

    static void tick(ServerWorld mundo, int tempo, int total) {
        if (tempo >= total || mundo.getPlayers().isEmpty()) return;
        // Contagem regressiva do alerta visual/sonoro antes de uma Terra destruir outra
        if (ataqueTempo > 0) {
            if (Incursao.destruida(ataqueAtacante) || Incursao.destruida(ataqueAlvo)) {
                cancelarAlerta(mundo);
                return;
            }
            ataqueTempo--;
            if (ataqueTempo % 10 == 0 || ataqueTempo == 0) enviarAlerta(mundo.getServer());
            if (ataqueTempo == 0 && ataqueAlvo >= 0 && !Incursao.destruida(ataqueAlvo)) {
                Incursao.avisar(mundo.getServer(),
                        "§4§lGUERRA MULTIVERSAL! §cA Terra " + (ataqueAtacante + 2)
                                + " destruiu a Terra " + (ataqueAlvo + 2) + "!");
                Incursao.destruirTerras(mundo.getServer(), Set.of(ataqueAlvo));
                ataqueAtacante = ataqueAlvo = -1;
                enviarAlerta(mundo.getServer());
            }
        }
        if (tempo % 20 != 0) return;
        List<Invasor> soldados = soldados(mundo);
        List<Integer> vivas = new ArrayList<>();
        for (int i = 0; i < Incursao.terras() - 1; i++)
            if (!Incursao.destruida(i)) vivas.add(i);
        if (vivas.size() >= 2 && tempo >= total / 10 && tempo % ONDA == 0) {
            ServerPlayerEntity p = mundo.getPlayers().get(mundo.random.nextInt(mundo.getPlayers().size()));
            int onda = tempo / ONDA, quantos = soldados.size();
            // até 4 Terras por onda, revezando
            for (int n = 0; n < Math.min(4, vivas.size()); n++)
                for (int k = 0; k < 2 && quantos < MAXIMO; k++, quantos++)
                    chegar(mundo, p, vivas.get((onda + n) % vivas.size()), k);
            Incursao.avisar(mundo.getServer(), "§c§lAs outras Terras estão atacando! §eOs exércitos lutam entre si.");
        }
        // Guerra real no espaço: a cada 4 min há uma chance de uma Terra inimiga destruir outra.
        // Quanto menos Terras vivas, menor a chance (7: 50%, 6: 40%, 5: 32%, 4: 24%, 3: 12%, 2: 4%).
        if (ataqueTempo == 0 && vivas.size() >= 2 && tempo >= total / 6 && tempo % GUERRA_TENTATIVA == 0) {
            float chance = switch (vivas.size()) {
                case 2 -> 0.04f;
                case 3 -> 0.12f;
                case 4 -> 0.24f;
                case 5 -> 0.32f;
                case 6 -> 0.40f;
                default -> 0.50f;
            };
            if (mundo.random.nextFloat() < chance) {
                int idxAtacante = mundo.random.nextInt(vivas.size());
                ataqueAtacante = vivas.get(idxAtacante);
                ataqueAlvo = vivas.get((idxAtacante + 1 + mundo.random.nextInt(vivas.size() - 1)) % vivas.size());
                ataqueTempo = AVISO_TICKS;
                enviarAlerta(mundo.getServer());
                Incursao.avisar(mundo.getServer(),
                        "§e§lALERTA! §cA Terra " + (ataqueAtacante + 2)
                                + " está carregando um ataque contra a Terra " + (ataqueAlvo + 2) + "! (5s)");
                for (ServerPlayerEntity sp : mundo.getServer().getPlayerManager().getPlayerList())
                    sp.playSound(net.minecraft.sound.SoundEvents.ENTITY_WARDEN_SONIC_CHARGE,
                            net.minecraft.sound.SoundCategory.MASTER, 1.0f, 0.7f);
            }
        }
        for (Invasor s : soldados) {
            LivingEntity alvo = s.getTarget();
            if (alvo != null && alvo.isAlive() && tempo % 100 != 0) continue;
            LivingEntity perto = null; // o mais próximo: soldado de outra Terra ou jogador
            for (Invasor o : soldados)
                if (!time(o).equals(time(s)) && (perto == null || s.squaredDistanceTo(o) < s.squaredDistanceTo(perto)))
                    perto = o;
            for (ServerPlayerEntity p : mundo.getPlayers())
                if (!p.isCreative() && !p.isSpectator()
                        && (perto == null || s.squaredDistanceTo(p) < s.squaredDistanceTo(perto))) perto = p;
            if (perto != null) s.setTarget(perto);
        }
    }

    /** Usa cache de UUIDs em vez de varrer iterateEntities() no mundo inteiro a cada segundo. */
    private static List<Invasor> soldados(ServerWorld mundo) {
        List<Invasor> lista = new ArrayList<>(SOLDADOS.size());
        Iterator<UUID> it = SOLDADOS.iterator();
        while (it.hasNext()) {
            Entity e = mundo.getEntity(it.next());
            if (e instanceof Invasor v && v.isAlive() && v.getCommandTags().contains(TAG)) lista.add(v);
            else it.remove();
        }
        return lista;
    }

    private static String time(Invasor v) {
        for (String t : v.getCommandTags()) if (t.startsWith(TIME)) return t;
        return "";
    }

    /** O soldado cai num raio, do lado em que a Terra dele está no céu. */
    private static void chegar(ServerWorld mundo, ServerPlayerEntity p, int terra, int k) {
        double a = terra * Math.PI * 2 / (Incursao.terras() - 1);
        BlockPos lado = p.getBlockPos().add((int) Math.round(Math.sin(a) * -16) + k * 2, 0,
                (int) Math.round(Math.cos(a) * -16));
        mundo.getChunk(lado);
        Invasor v = Invasor.TIPO.spawn(mundo, mundo.getTopPosition(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, lado),
                SpawnReason.EVENT);
        if (v == null) return;
        v.addCommandTag(TAG);
        v.addCommandTag(TIME + terra);
        SOLDADOS.add(v.getUuid());
        v.setCustomName(Text.literal("§cSoldado da Terra " + (terra + 2)));
        v.equipStack(EquipmentSlot.MAINHAND, new ItemStack(k == 0 ? Items.IRON_SWORD : Items.BOW));
        v.setEquipmentDropChance(EquipmentSlot.MAINHAND, 0f);
        LightningEntity raio = EntityType.LIGHTNING_BOLT.create(mundo);
        if (raio != null) {
            raio.refreshPositionAfterTeleport(Vec3d.ofBottomCenter(v.getBlockPos()));
            raio.setCosmetic(true);
            mundo.spawnEntity(raio);
        }
    }

    static void limpar(ServerWorld mundo) {
        for (Invasor v : soldados(mundo)) v.discard();
        SOLDADOS.clear();
        cancelarAlerta(mundo);
    }

    static void cancelarAlerta(ServerWorld mundo) {
        ataqueTempo = 0;
        ataqueAtacante = ataqueAlvo = -1;
        enviarAlerta(mundo.getServer());
    }
}
