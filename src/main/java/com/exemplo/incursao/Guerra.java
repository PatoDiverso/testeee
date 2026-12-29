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
import java.util.List;

/** Com duas ou mais inimigas, cada uma manda soldados para a sua Terra, e eles lutam entre si. */
final class Guerra {
    private static final String TAG = "incursao_guerra", TIME = "incursao_time_";
    private static final int ONDA = 600, MAXIMO = 16; // uma onda a cada 30 s

    static void tick(ServerWorld mundo, int tempo, int total) {
        if (tempo >= total || tempo % 20 != 0 || mundo.getPlayers().isEmpty()) return;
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

    private static List<Invasor> soldados(ServerWorld mundo) {
        List<Invasor> lista = new ArrayList<>();
        for (Entity e : mundo.iterateEntities())
            if (e instanceof Invasor v && v.isAlive() && v.getCommandTags().contains(TAG)) lista.add(v);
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
        v.setCustomName(Text.literal("§cSoldado da Terra " + (terra + 2)));
        v.setGlowing(true);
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
    }
}
