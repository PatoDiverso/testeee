package com.exemplo.incursao;

import it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.gamerule.v1.GameRuleFactory;
import net.fabricmc.fabric.api.gamerule.v1.GameRuleRegistry;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ChunkTicketType;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.WorldSavePath;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.GameRules;
import net.minecraft.world.Heightmap;
import net.minecraft.world.PersistentState;
import net.minecraft.world.World;
import net.minecraft.world.chunk.WorldChunk;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

/** Destruição global do Overworld, chunk por chunk, com orçamento por tick. */
final class Ruina {
    private static final int PARADA = 0, DESTRUINDO = 1, RESTAURANDO = 2;
    private static final float[] FRACAO = {0f, 0.35f, 0.7f, 1f, 1f};  // grama e plantas por nível
    private static final float[] FOLHAS = {0f, 0f, 0.7f, 1f, 1f};    // folhas e neve: só a partir dos 15 min
    private static final float[] MADEIRA = {0f, 0f, 0f, 0.6f, 1f};   // madeira: a partir dos 20 min
    private static final float[] CRATERAS = {0f, 0f, 0f, 0.12f, 0.30f}; // chance de cratera por chunk
    private static final int FLAGS = Block.NOTIFY_LISTENERS | Block.FORCE_STATE;

    private static final GameRules.Key<GameRules.IntRule> ORCAMENTO_MS = regra("incursaoOrcamentoMs", 4, 0, 40);
    private static final GameRules.Key<GameRules.IntRule> BLOCOS = regra("incursaoBlocosPorTick", 1500, 100, 20000);
    private static final GameRules.Key<GameRules.IntRule> DISTANTES = regra("incursaoChunksDistantes", 2, 1, 16);

    private static final ChunkTicketType<ChunkPos> TICKET =
            ChunkTicketType.create("incursao_ruina", Comparator.comparingLong((ChunkPos p) -> p.toLong()));

    private static GameRules.Key<GameRules.IntRule> regra(String nome, int padrao, int min, int max) {
        return GameRuleRegistry.register(nome, GameRules.Category.MISC,
                GameRuleFactory.createIntRule(padrao, min, max));
    }

    /** O que sobrevive a reinícios. */
    private static final class Estado extends PersistentState {
        int fase, nivel;
        long semente;
        /** chunk -> último nível concluído (0 = começada). Só entram chunks já tocadas. */
        final Long2ByteOpenHashMap feitas = new Long2ByteOpenHashMap();

        static Estado ler(NbtCompound nbt) {
            Estado e = new Estado();
            e.fase = nbt.getInt("fase");
            e.nivel = nbt.getInt("nivel");
            e.semente = nbt.getLong("semente");
            long[] chaves = nbt.getLongArray("chunks");
            byte[] niveis = nbt.getByteArray("niveis");
            for (int i = 0; i < Math.min(chaves.length, niveis.length); i++) e.feitas.put(chaves[i], niveis[i]);
            return e;
        }

        @Override
        public NbtCompound writeNbt(NbtCompound nbt) {
            long[] chaves = feitas.keySet().toLongArray();
            byte[] niveis = new byte[chaves.length];
            for (int i = 0; i < chaves.length; i++) niveis[i] = feitas.get(chaves[i]);
            nbt.putInt("fase", fase);
            nbt.putInt("nivel", nivel);
            nbt.putLong("semente", semente);
            nbt.putLongArray("chunks", chaves);
            nbt.putByteArray("niveis", niveis);
            return nbt;
        }
    }

    private static final class Tarefa {
        final ChunkPos pos;
        int cursor;                          // coluna (destruir) ou entrada do diário (restaurar)
        int idade;
        CompletableFuture<int[]> diario;     // só na restauração
        Tarefa(long chave) { pos = new ChunkPos(chave); }
    }

    /** Uma única thread de disco: mantém a ordem entre escrever, ler e apagar. */
    private static final ExecutorService DISCO = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "incursao-ruina-disco");
        t.setDaemon(true);
        return t;
    });

    private static Estado estado;
    private static Path pasta;
    private static final LongLinkedOpenHashSet carregadas = new LongLinkedOpenHashSet();
    private static final ArrayDeque<Long> perto = new ArrayDeque<>();
    private static final LongArrayFIFOQueue longe = new LongArrayFIFOQueue();
    private static final LongOpenHashSet ocupadas = new LongOpenHashSet();
    private static final List<Tarefa> distantes = new ArrayList<>();
    private static Tarefa proxima;
    private static CompletableFuture<long[]> descoberta;
    private static LongArrayList noDisco = new LongArrayList();
    private static int relogio, blocosRestantes;

    static void registrar() {
        // nos eventos de chunk só anotamos a posição; o mundo é alterado no fim do tick
        ServerChunkEvents.CHUNK_LOAD.register((mundo, chunk) -> {
            if (mundo.getRegistryKey() != World.OVERWORLD) return;
            long chave = chunk.getPos().toLong();
            carregadas.add(chave);
            if (estado != null && estado.fase != PARADA) perto.addFirst(chave);
        });
        ServerChunkEvents.CHUNK_UNLOAD.register((mundo, chunk) -> {
            if (mundo.getRegistryKey() == World.OVERWORLD) carregadas.remove(chunk.getPos().toLong());
        });
        ServerLifecycleEvents.SERVER_STARTED.register(Ruina::abrir);
        ServerTickEvents.END_SERVER_TICK.register(Ruina::tick);
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            soltarTudo(server.getOverworld());
            try {
                DISCO.submit(() -> {}).get(30, TimeUnit.SECONDS); // termina de gravar o diário
            } catch (Exception e) {
                System.err.println("[incursao] diario nao terminou de gravar: " + e);
            }
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            estado = null;
            carregadas.clear();
            perto.clear();
            longe.clear();
            noDisco.clear();
            descoberta = null;
        });
    }

    private static void abrir(MinecraftServer server) {
        estado = server.getOverworld().getPersistentStateManager()
                .getOrCreate(Estado::ler, Estado::new, "incursao_ruina");
        pasta = server.getSavePath(WorldSavePath.ROOT).resolve("data").resolve("incursao_ruina");
        if (estado.fase == DESTRUINDO) descobrir(server);
        if (estado.fase == RESTAURANDO) enfileirar(server.getOverworld(), estado.feitas.keySet().toLongArray());
    }

    static boolean restaurando() {
        return estado != null && estado.fase == RESTAURANDO;
    }

    /** Sobe o nível da destruição. Pode ser chamado todo tick. */
    static void nivel(MinecraftServer server, int nivel) {
        if (estado == null || estado.fase == RESTAURANDO || nivel <= 0) return;
        if (estado.fase == DESTRUINDO && nivel <= estado.nivel) return;
        boolean comecando = estado.fase == PARADA;
        if (comecando) estado.semente = server.getOverworld().random.nextLong();
        estado.fase = DESTRUINDO;
        estado.nivel = nivel;
        estado.markDirty();
        perto.clear();
        if (proxima != null) proxima.cursor = 0;
        for (Tarefa t : distantes) t.cursor = 0;
        if (comecando) descobrir(server);
        else enfileirar(server.getOverworld(), noDisco.toLongArray());
        relogio = 0; // refaz a fila próxima no próximo tick
    }

    static void restaurar(MinecraftServer server) {
        if (estado == null || estado.fase != DESTRUINDO) return;
        soltarTudo(server.getOverworld());
        descoberta = null;
        noDisco.clear();
        perto.clear();
        estado.fase = estado.feitas.isEmpty() ? PARADA : RESTAURANDO;
        estado.markDirty();
        enfileirar(server.getOverworld(), estado.feitas.keySet().toLongArray());
        relogio = 0;
    }

    // ---------------------------------------------------------------- fila

    /** Lista as chunks salvas lendo só o cabeçalho dos arquivos .mca, fora do thread principal. */
    private static void descobrir(MinecraftServer server) {
        Path regioes = server.getSavePath(WorldSavePath.ROOT).resolve("region");
        descoberta = CompletableFuture.supplyAsync(() -> {
            LongArrayList achadas = new LongArrayList();
            try (DirectoryStream<Path> arquivos = Files.newDirectoryStream(regioes, "r.*.mca")) {
                for (Path arquivo : arquivos) {
                    String[] nome = arquivo.getFileName().toString().split("\\.");
                    try (DataInputStream in = new DataInputStream(new BufferedInputStream(Files.newInputStream(arquivo)))) {
                        int rx = Integer.parseInt(nome[1]), rz = Integer.parseInt(nome[2]);
                        for (int i = 0; i < 1024; i++)
                            if (in.readInt() != 0) achadas.add(ChunkPos.toLong(rx * 32 + (i & 31), rz * 32 + (i >> 5)));
                    } catch (IOException | RuntimeException e) {
                        System.err.println("[incursao] regiao ignorada " + arquivo + ": " + e);
                    }
                }
            } catch (IOException e) {
                System.err.println("[incursao] nao foi possivel listar regioes: " + e);
            }
            return achadas.toLongArray();
        }, DISCO);
    }

    /** Coloca na fila distante, das mais próximas dos jogadores para as mais afastadas. */
    private static void enfileirar(ServerWorld mundo, long[] chaves) {
        longe.clear();
        for (long chave : ordenar(mundo, chaves)) longe.enqueue(chave);
    }

    private static long[] ordenar(ServerWorld mundo, long[] chaves) {
        List<ChunkPos> jogadores = new ArrayList<>();
        for (ServerPlayerEntity p : mundo.getPlayers()) jogadores.add(p.getChunkPos());
        if (jogadores.isEmpty()) jogadores.add(new ChunkPos(mundo.getSpawnPos()));
        // a distância é calculada uma vez por chunk, não a cada comparação
        long[][] pares = new long[chaves.length][];
        for (int i = 0; i < chaves.length; i++) {
            ChunkPos c = new ChunkPos(chaves[i]);
            long menor = Long.MAX_VALUE;
            for (ChunkPos j : jogadores) {
                long dx = c.x - j.x, dz = c.z - j.z;
                menor = Math.min(menor, dx * dx + dz * dz);
            }
            pares[i] = new long[]{menor, chaves[i]};
        }
        Arrays.sort(pares, Comparator.comparingLong(par -> par[0]));
        long[] saida = new long[chaves.length];
        for (int i = 0; i < saida.length; i++) saida[i] = pares[i][1];
        return saida;
    }

    private static boolean precisa(long chave) {
        return estado.fase == RESTAURANDO ? estado.feitas.containsKey(chave)
                : estado.feitas.get(chave) < estado.nivel;
    }

    private static Tarefa criar(long chave) {
        Tarefa t = new Tarefa(chave);
        ocupadas.add(chave);
        if (estado.fase == RESTAURANDO) {
            Path arquivo = diario(t.pos);
            t.diario = CompletableFuture.supplyAsync(() -> lerDiario(arquivo), DISCO);
        }
        return t;
    }

    private static void ticket(ServerWorld mundo, ChunkPos pos, boolean por) {
        // raio 0 = chunk completa, sem simular entidades
        if (por) mundo.getChunkManager().addTicket(TICKET, pos, 0, pos);
        else mundo.getChunkManager().removeTicket(TICKET, pos, 0, pos);
    }

    private static void soltarTudo(ServerWorld mundo) {
        for (Tarefa t : distantes) ticket(mundo, t.pos, false);
        distantes.clear();
        ocupadas.clear();
        proxima = null;
    }

    // ---------------------------------------------------------------- tick

    private static void tick(MinecraftServer server) {
        if (estado == null || estado.fase == PARADA) return;
        ServerWorld mundo = server.getOverworld();
        // a destruição pausa com o servidor vazio; a restauração não
        if (estado.fase == DESTRUINDO && server.getPlayerManager().getPlayerList().isEmpty()) return;

        if (descoberta != null && descoberta.isDone()) {
            noDisco = LongArrayList.wrap(descoberta.join());
            descoberta = null;
            enfileirar(mundo, noDisco.toLongArray());
        }
        if (relogio++ % 40 == 0) {
            perto.clear();
            long[] faltam = carregadas.longStream().filter(Ruina::precisa).toArray();
            for (long chave : ordenar(mundo, faltam)) perto.add(chave);
        }

        GameRules regras = mundo.getGameRules();
        long orcamento = regras.getInt(ORCAMENTO_MS) * 1_000_000L;
        if (server.getTickTime() > 45f) orcamento /= 2; // servidor atrasado: alivia
        if (orcamento <= 0) return;
        blocosRestantes = regras.getInt(BLOCOS);

        // pede novas chunks distantes (sem esperar por elas)
        int vagas = regras.getInt(DISTANTES);
        for (int olhadas = 0; distantes.size() < vagas && !longe.isEmpty() && olhadas < 256; olhadas++) {
            long chave = longe.dequeueLong();
            if (!precisa(chave) || ocupadas.contains(chave)) continue;
            Tarefa t = criar(chave);
            distantes.add(t);
            ticket(mundo, t.pos, true);
        }

        long inicio = System.nanoTime(), fim = inicio + orcamento;
        // metade do tempo é reservada para as distantes, para nunca ficarem de lado
        processarDistantes(mundo, inicio + orcamento / 2);

        while (System.nanoTime() < fim && blocosRestantes > 0) {
            if (proxima == null) {
                Long chave = perto.poll();
                if (chave == null) break;
                if (!precisa(chave) || ocupadas.contains((long) chave) || !carregadas.contains((long) chave)) continue;
                proxima = criar(chave);
            }
            WorldChunk chunk = mundo.getChunkManager().getWorldChunk(proxima.pos.x, proxima.pos.z);
            if (chunk == null) { // descarregou: volta depois pela fila distante
                ocupadas.remove(proxima.pos.toLong());
                longe.enqueue(proxima.pos.toLong());
                proxima = null;
                continue;
            }
            if (!processar(mundo, chunk, proxima, fim)) break;
            ocupadas.remove(proxima.pos.toLong());
            proxima = null;
        }
        processarDistantes(mundo, fim); // sobra de tempo

        if (estado.fase == RESTAURANDO && estado.feitas.isEmpty()) {
            soltarTudo(mundo);
            longe.clear();
            perto.clear();
            estado.fase = PARADA;
            estado.nivel = 0;
            estado.markDirty();
        }
    }

    private static void processarDistantes(ServerWorld mundo, long fim) {
        for (Iterator<Tarefa> it = distantes.iterator(); it.hasNext() && System.nanoTime() < fim && blocosRestantes > 0; ) {
            Tarefa t = it.next();
            WorldChunk chunk = mundo.getChunkManager().getWorldChunk(t.pos.x, t.pos.z); // nunca bloqueia
            boolean pronta = chunk != null && processar(mundo, chunk, t, fim);
            if (!pronta && (chunk != null || ++t.idade < 600)) continue;
            if (!pronta) longe.enqueue(t.pos.toLong()); // demorou demais: tenta mais tarde
            ticket(mundo, t.pos, false);
            ocupadas.remove(t.pos.toLong());
            it.remove();
        }
    }

    /** @return true quando a chunk terminou. */
    private static boolean processar(ServerWorld mundo, WorldChunk chunk, Tarefa t, long fim) {
        return estado.fase == RESTAURANDO ? restaurarChunk(mundo, t, fim) : destruirChunk(mundo, chunk, t, fim);
    }

    // ---------------------------------------------------------------- destruir

    private static boolean destruirChunk(ServerWorld mundo, WorldChunk chunk, Tarefa t, long fim) {
        long chave = t.pos.toLong();
        int anterior = estado.feitas.get(chave);
        if (!estado.feitas.containsKey(chave)) {
            estado.feitas.put(chave, (byte) 0);
            estado.markDirty();
        }
        IntArray mudou = new IntArray();
        float fracao = FRACAO[estado.nivel];
        BlockPos.Mutable pos = new BlockPos.Mutable();
        while (t.cursor < 256 && blocosRestantes > 0 && System.nanoTime() < fim) {
            int x = t.cursor & 15, z = t.cursor >> 4;
            t.cursor++;
            int topo = chunk.sampleHeightmap(Heightmap.Type.MOTION_BLOCKING, x, z);
            pos.set(t.pos.getStartX() + x, topo + 1, t.pos.getStartZ() + z);
            BlockState emCima = mundo.getBlockState(pos);
            if (sorteio(pos) < fracao) {
                if (emCima.isIn(BlockTags.SMALL_FLOWERS)) trocar(mundo, pos, Blocks.DEAD_BUSH.getDefaultState(), mudou);
                else if (emCima.isOf(Blocks.GRASS) || (FOLHAS[estado.nivel] > 0 && Melancolia.neve(emCima))) trocar(mundo, pos, Blocks.AIR.getDefaultState(), mudou);
            }
            pos.setY(topo);
            for (int y = 0; y < 48 && pos.getY() >= mundo.getBottomY(); y++, pos.move(0, -1, 0)) {
                BlockState s = mundo.getBlockState(pos);
                if (s.isIn(BlockTags.LEAVES) || Melancolia.neve(s)) {
                    if (sorteio(pos) < FOLHAS[estado.nivel]) trocar(mundo, pos, Blocks.AIR.getDefaultState(), mudou);
                } else if (s.isIn(BlockTags.LOGS)) {
                    if (sorteio(pos) < MADEIRA[estado.nivel]) trocar(mundo, pos, Blocks.AIR.getDefaultState(), mudou);
                } else if (s.isOf(Blocks.GRASS_BLOCK)) {
                    // sem neve em cima, a grama perde a lateral branca
                    if (sorteio(pos) < fracao) trocar(mundo, pos, Blocks.COARSE_DIRT.getDefaultState(), mudou);
                    else if (mundo.getBlockState(pos.up()).isAir())
                        trocar(mundo, pos, Blocks.GRASS_BLOCK.getDefaultState(), mudou);
                    break;
                } else if (!s.isAir() && !(s.isReplaceable() && s.getFluidState().isEmpty())) break;
            }
        }
        boolean terminou = t.cursor >= 256;
        if (terminou) {
            if (mundo.getGameRules().getBoolean(IncursaoMod.DESTRUIR)) cratera(mundo, chunk, anterior, mudou);
            estado.feitas.put(chave, (byte) estado.nivel);
            estado.markDirty();
        }
        gravar(diario(t.pos), mudou);
        return terminou;
    }

    /** Cratera inteira dentro da chunk, para nunca puxar vizinhas. */
    private static void cratera(ServerWorld mundo, WorldChunk chunk, int anterior, IntArray mudou) {
        java.util.Random r = new java.util.Random(estado.semente ^ chunk.getPos().toLong() * 0x9E3779B97F4A7C15L);
        float chance = r.nextFloat();
        // só abre no nível em que a chunk é sorteada pela primeira vez
        if (chance >= CRATERAS[estado.nivel] || chance < CRATERAS[anterior]) return;
        int raio = 3 + r.nextInt(3);
        int x = raio + r.nextInt(16 - 2 * raio), z = raio + r.nextInt(16 - 2 * raio);
        BlockPos c = new BlockPos(chunk.getPos().getStartX() + x,
                chunk.sampleHeightmap(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, x, z),
                chunk.getPos().getStartZ() + z);
        for (BlockPos p : BlockPos.iterate(c.add(-raio, -raio, -raio), c.add(raio, raio, raio))) {
            BlockState s = mundo.getBlockState(p);
            if (p.getSquaredDistance(c) > raio * raio || !(s.isIn(BlockTags.DIRT) || s.isIn(BlockTags.LOGS)
                    || s.isIn(BlockTags.LEAVES) || s.isOf(Blocks.STONE) || s.isOf(Blocks.SAND))) continue;
            trocar(mundo, p, (p.getY() < c.getY() - raio / 2 ? Blocks.MAGMA_BLOCK : Blocks.AIR).getDefaultState(), mudou);
        }
    }

    /** Sorteio fixo por posição: cada nível só acrescenta destruição ao anterior. */
    private static float sorteio(BlockPos pos) {
        long h = (pos.asLong() ^ estado.semente) * 0x9E3779B97F4A7C15L;
        h ^= h >>> 29;
        h *= 0xBF58476D1CE4E5B9L;
        return (h >>> 40) / (float) (1 << 24);
    }

    private static void trocar(ServerWorld mundo, BlockPos pos, BlockState novo, IntArray mudou) {
        BlockState atual = mundo.getBlockState(pos);
        if (atual == novo) return;
        // se os efeitos da Melancolia já mexeram aqui, o original é o dela
        BlockState original = Melancolia.original(pos.toImmutable(), atual);
        mundo.setBlockState(pos, novo, FLAGS);
        mudou.add((pos.getX() & 15) | (pos.getZ() & 15) << 4 | (pos.getY() + 2048) << 8);
        mudou.add(Block.getRawIdFromState(original));
        mudou.add(Block.getRawIdFromState(novo));
        blocosRestantes--;
    }

    // ---------------------------------------------------------------- restaurar

    private static boolean restaurarChunk(ServerWorld mundo, Tarefa t, long fim) {
        if (!t.diario.isDone()) return false;
        int[] d = t.diario.join();
        BlockPos.Mutable pos = new BlockPos.Mutable();
        int total = d.length / 3;
        // de trás para frente, e só onde ninguém mudou o bloco depois
        while (t.cursor < total) {
            if (blocosRestantes <= 0 || System.nanoTime() >= fim) return false;
            int i = (total - 1 - t.cursor++) * 3;
            pos.set(t.pos.getStartX() + (d[i] & 15), (d[i] >>> 8) - 2048, t.pos.getStartZ() + (d[i] >> 4 & 15));
            if (mundo.getBlockState(pos) == Block.getStateFromRawId(d[i + 2])) {
                mundo.setBlockState(pos, Block.getStateFromRawId(d[i + 1]), FLAGS);
                blocosRestantes--;
            }
        }
        Path arquivo = diario(t.pos);
        DISCO.execute(() -> {
            try {
                Files.deleteIfExists(arquivo);
            } catch (IOException e) {
                System.err.println("[incursao] nao foi possivel apagar " + arquivo + ": " + e);
            }
        });
        estado.feitas.remove(t.pos.toLong());
        estado.markDirty();
        return true;
    }

    // ---------------------------------------------------------------- diário

    private static final class IntArray {
        int[] dados = new int[48];
        int n;
        void add(int v) {
            if (n == dados.length) dados = Arrays.copyOf(dados, n * 2);
            dados[n++] = v;
        }
    }

    private static Path diario(ChunkPos pos) {
        return pasta.resolve(pos.x + "." + pos.z + ".bin");
    }

    private static void gravar(Path arquivo, IntArray mudou) {
        if (mudou.n == 0) return;
        DISCO.execute(() -> {
            try {
                Files.createDirectories(arquivo.getParent());
                try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(
                        arquivo, StandardOpenOption.CREATE, StandardOpenOption.APPEND)))) {
                    for (int i = 0; i < mudou.n; i++) out.writeInt(mudou.dados[i]);
                }
            } catch (IOException e) {
                System.err.println("[incursao] nao foi possivel gravar " + arquivo + ": " + e);
            }
        });
    }

    private static int[] lerDiario(Path arquivo) {
        try {
            if (!Files.exists(arquivo)) return new int[0];
            java.nio.IntBuffer b = java.nio.ByteBuffer.wrap(Files.readAllBytes(arquivo)).asIntBuffer();
            int[] d = new int[b.remaining()];
            b.get(d);
            return d;
        } catch (IOException e) {
            System.err.println("[incursao] nao foi possivel ler " + arquivo + ": " + e);
            return new int[0];
        }
    }
}
