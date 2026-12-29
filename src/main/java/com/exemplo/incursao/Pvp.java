package com.exemplo.incursao;

import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;

/** Jogadores que os poderes podem atingir: respeita PvP desligado, times, criativo e espectador. */
final class Pvp {
    static boolean alvo(PlayerEntity dono, Entity e) {
        return e instanceof PlayerEntity j && j != dono && j.isAlive() && !j.isSpectator() && !j.isCreative()
                && dono.shouldDamagePlayer(j);
    }
}
