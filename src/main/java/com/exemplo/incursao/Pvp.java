package com.exemplo.incursao;

import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;

/** Jogadores que os poderes podem atingir: respeita PvP desligado, times, criativo e espectador. */
final class Pvp {
    static boolean alvo(PlayerEntity dono, Entity e) {
        return e instanceof PlayerEntity j && j != dono && j.isAlive() && !j.isSpectator() && !j.isCreative()
                && dono.shouldDamagePlayer(j);
    }

    /** Contra jogadores: 40% do dano, no máximo 12 (6 corações antes da armadura). */
    static float dano(Entity e, float dano) {
        return e instanceof PlayerEntity ? Math.min(dano * 0.4f, 12f) : dano;
    }

    /** Arremesso limitado em jogadores, para a queda não matar. */
    static void lancar(Entity e, double x, double y, double z) {
        if (e instanceof PlayerEntity) {
            double h = Math.hypot(x, z), k = h > 1.2 ? 1.2 / h : 1;
            x *= k;
            z *= k;
            y = Math.min(y, 0.5);
        }
        e.setVelocity(x, y, z);
        e.velocityModified = true;
    }
}
