package com.exemplo.incursao.client;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.sound.MovingSoundInstance;
import net.minecraft.client.sound.SoundInstance;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.util.Identifier;

/** Trilha própria: um tema calmo na árvore e um tenso na incursão. */
final class Trilha {
    private static Faixa calma, tensao;

    private static final class Faixa extends MovingSoundInstance {
        float alvo;

        Faixa(String nome) {
            super(SoundEvent.of(new Identifier("incursao", nome)), SoundCategory.MUSIC, SoundInstance.createRandom());
            repeat = true;
            repeatDelay = 0;
            relative = true;
            attenuationType = SoundInstance.AttenuationType.NONE;
            volume = 0.01f;
        }

        @Override
        public boolean shouldAlwaysPlay() {
            return true;
        }

        @Override
        public void tick() {
            volume += (alvo - volume) * 0.03f; // entra e sai devagar
            if (alvo == 0 && volume < 0.02f) setDone();
        }
    }

    static void tick(MinecraftClient client) {
        String onde = client.world == null ? "" : client.world.getRegistryKey().getValue().toString();
        boolean arvore = onde.equals("incursao:arquivo");
        float p = IncursaoClient.progresso;
        float volumeTensao = onde.equals("incursao:outra_terra") ? 0.8f : p >= 0 && !arvore ? 0.35f + 0.65f * p : 0;
        if (arvore) client.getMusicTracker().stop();
        calma = ajustar(client, calma, "calma", arvore ? 0.8f : 0);
        tensao = ajustar(client, tensao, "tensao", volumeTensao);
    }

    private static Faixa ajustar(MinecraftClient client, Faixa faixa, String nome, float alvo) {
        if (faixa != null && (faixa.isDone() || (client.world == null))) {
            client.getSoundManager().stop(faixa);
            faixa = null;
        }
        if (faixa == null && alvo > 0) {
            faixa = new Faixa(nome);
            faixa.alvo = alvo;
            client.getSoundManager().play(faixa);
        }
        if (faixa != null) faixa.alvo = alvo;
        return faixa;
    }
}
