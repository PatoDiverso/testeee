package com.exemplo.incursao;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.block.BlockState;
import net.minecraft.entity.boss.ServerBossBar;
import net.minecraft.nbt.*;
import net.minecraft.registry.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.WorldSavePath;
import net.minecraft.util.math.BlockPos;

import java.io.File;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.*;

/**
 * Guarda a incursão em incursao.dat, na pasta do mundo.
 * Tipos: I int, Z boolean, P posição, S bloco, U uuid.
 * Uma letra = valor único; "*X" = lista de X; duas letras = mapa.
 */
final class Salvar {
    private static final String[][] CAMPOS = {
        {"Incursao", "destruida:Z", "novaTerra:Z", "tempo:I", "total:I", "depois:I", "jaSegurou:Z", "empurrao:I", "terras:I", "destruidas:I", "nucleo:P", "blocoOriginal:S", "bombaTempo:I", "bombaUsada:Z", "quebrando:I", "outraSobrou:Z", "bombaTotal:I", "invasores:*U",
            "RACHAS:UP"},
        {"Missao", "origem:P", "morada:I", "naveAqui:P", "preparadas:I", "bombas:*P", "aberta:Z", "guardas:*U"},
        {"Paz", "emissarios:*U", "pagos:I", "blocoAqui:P", "hostis:Z", "respondeu:Z", "desistiram:Z", "falhou:Z", "ataque:Z", "disparo:I", "espera:I"},
        {"Multiverso", "ultimo:I", "contagem:I", "vila:P"},
        {"Melancolia", "ecos:*U", "inimigos:*U", "chefeVeio:Z", "rochas:UI", "chefesSpawnados:*U"},
        {"Guerra", "SOLDADOS:*U", "ataqueTempo:I", "ataqueAtacante:I", "ataqueAlvo:I"}
    };

    static void registrar() {
        ServerLifecycleEvents.SERVER_STARTED.register(Salvar::carregar);
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            salvar(server);
            limpar(); // para o estado não vazar para outro mundo
        });
        // salva a cada 30 s, para sobreviver a travamentos
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (server.getTicks() % 600 == 0) salvar(server);
        });
    }

    private static File arquivo(MinecraftServer server) {
        return server.getSavePath(WorldSavePath.ROOT).resolve("incursao.dat").toFile();
    }

    private static Field campo(String classe, String nome) throws Exception {
        Field f = Class.forName("com.exemplo.incursao." + classe).getDeclaredField(nome);
        f.setAccessible(true);
        return f;
    }

    private static boolean bloquearGravacao;

    private static void salvar(MinecraftServer server) {
        if (bloquearGravacao) return;
        try {
            NbtCompound tudo = new NbtCompound();
            tudo.putString("fase", Incursao.fase.name());
            for (String[] grupo : CAMPOS) {
                for (int i = 1; i < grupo.length; i++) {
                    String[] c = grupo[i].split(":");
                    Object valor = campo(grupo[0], c[0]).get(null);
                    if (valor == null) continue;
                    String chave = grupo[0] + "." + c[0];
                    if (valor instanceof Map<?, ?> mapa) {
                        NbtList lista = new NbtList();
                        for (Map.Entry<?, ?> e : mapa.entrySet()) {
                            NbtCompound par = new NbtCompound();
                            par.put("k", escrever(e.getKey(), c[1].charAt(0)));
                            par.put("v", escrever(e.getValue(), c[1].charAt(1)));
                            lista.add(par);
                        }
                        tudo.put(chave, lista);
                    } else if (valor instanceof Collection<?> itens) {
                        NbtList lista = new NbtList();
                        for (Object o : itens) lista.add(escrever(o, c[1].charAt(1)));
                        tudo.put(chave, lista);
                    } else {
                        tudo.put(chave, escrever(valor, c[1].charAt(0)));
                    }
                }
            }
            // grava num temporário e troca, para não corromper o arquivo
            File destino = arquivo(server), tmp = new File(destino.getPath() + ".tmp");
            NbtIo.writeCompressed(tudo, tmp);
            try {
                Files.move(tmp.toPath(), destino.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (java.nio.file.AtomicMoveNotSupportedException ex) {
                Files.move(tmp.toPath(), destino.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (Exception e) {
            System.err.println("[incursao] nao foi possivel salvar: " + e);
        }
    }

    @SuppressWarnings("unchecked")
    private static void carregar(MinecraftServer server) {
        limpar();
        bloquearGravacao = false;
        File origem = arquivo(server);
        if (!origem.exists()) return;
        try {
            NbtCompound tudo = NbtIo.readCompressed(origem);
            Incursao.fase = tudo.contains("fase") ? Fase.valueOf(tudo.getString("fase"))
                : Fase.legado(tudo.getBoolean("Incursao.ativa"), tudo.getBoolean("Incursao.empurrando"),
                  tudo.getInt("Incursao.quebrando"), tudo.getInt("Incursao.depois"),
                  tudo.getInt("Incursao.tempo"), tudo.getInt("Incursao.total"));
            for (String[] grupo : CAMPOS) {
                for (int i = 1; i < grupo.length; i++) {
                    String[] c = grupo[i].split(":");
                    NbtElement dado = tudo.get(grupo[0] + "." + c[0]);
                    if (dado == null) continue;
                    Field f = campo(grupo[0], c[0]);
                    if (c[1].length() == 1) {
                        f.set(null, ler(dado, c[1].charAt(0)));
                    } else if (c[1].charAt(0) == '*') {
                        Collection<Object> itens = (Collection<Object>) f.get(null);
                        for (NbtElement e : (NbtList) dado) itens.add(ler(e, c[1].charAt(1)));
                    } else {
                        Map<Object, Object> mapa = (Map<Object, Object>) f.get(null);
                        for (NbtElement e : (NbtList) dado) {
                            NbtCompound par = (NbtCompound) e;
                            mapa.put(ler(par.get("k"), c[1].charAt(0)), ler(par.get("v"), c[1].charAt(1)));
                        }
                    }
                }
            }
        } catch (Exception e) {
            // Nunca execute uma incursão parcialmente lida. Preserve os bytes para recuperação.
            limpar();
            try {
                Files.copy(origem.toPath(), origem.toPath().resolveSibling("incursao.dat.invalido-" + System.currentTimeMillis()));
            } catch (java.io.IOException falha) {
                bloquearGravacao = true;
                e.addSuppressed(falha);
            }
            System.err.println("[incursao] nao foi possivel carregar: " + e);
            e.printStackTrace();
        }
    }

    private static void limpar() {
        try {
            for (String[] grupo : CAMPOS) {
                for (int i = 1; i < grupo.length; i++) {
                    String[] c = grupo[i].split(":");
                    Field f = campo(grupo[0], c[0]);
                    Object valor = f.get(null);
                    if (valor instanceof Map<?, ?> mapa) mapa.clear();
                    else if (valor instanceof Collection<?> itens) itens.clear();
                    else f.set(null, c[1].equals("I") ? (Object) 0 : c[1].equals("Z") ? (Object) false : null);
                }
            }
            ((ServerBossBar) campo("Incursao", "barra").get(null)).clearPlayers();
            ((ServerBossBar) campo("Incursao", "barraBomba").get(null)).clearPlayers();
            Incursao.fase = Fase.REPOUSO;
            Resgate.limpar();
            Missao.limparSessao();
            Paz.limparSessao();
        } catch (Exception e) {
            System.err.println("[incursao] nao foi possivel limpar: " + e);
        }
    }

    private static NbtElement escrever(Object o, char tipo) throws Exception {
        switch (tipo) {
            case 'I': return NbtInt.of((Integer) o);
            case 'Z': return NbtByte.of((Boolean) o);
            case 'P': return NbtLong.of(((BlockPos) o).asLong());
            case 'S': return NbtHelper.fromBlockState((BlockState) o);
            case 'U': return NbtString.of(o.toString());
            default: throw new IllegalArgumentException("tipo " + tipo);
        }
    }

    private static Object ler(NbtElement e, char tipo) throws Exception {
        switch (tipo) {
            case 'I': return ((NbtInt) e).intValue();
            case 'Z': return ((NbtByte) e).byteValue() != 0;
            case 'P': return BlockPos.fromLong(((NbtLong) e).longValue());
            case 'S': return NbtHelper.toBlockState(Registries.BLOCK.getReadOnlyWrapper(), (NbtCompound) e);
            case 'U': return UUID.fromString(e.asString());
            default: throw new IllegalArgumentException("tipo " + tipo);
        }
    }
}
