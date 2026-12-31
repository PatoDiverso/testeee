package com.exemplo.incursao;

import java.util.*;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.*;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.minecraft.entity.*;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.*;
import net.minecraft.nbt.*;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.registry.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.*;
import net.minecraft.util.math.*;
import net.minecraft.world.*;
import static com.exemplo.incursao.MapaMosaico.*;

public final class Battleworld extends PersistentState {
    public static Identifier id(String k){return new Identifier("incursao",k);}
    public static final RegistryKey<World> MUNDO=RegistryKey.of(RegistryKeys.WORLD,id("battleworld"));
    public static final Identifier MENU=id("mosaico_menu"), ACAO=id("mosaico_acao"), CEU=id("mosaico_ceu");
    public static final Cosmos.Corpo PLANETA=new Cosmos.Corpo("Battleworld",new Vec3d(100000,1580,-4100),390,5);
    public record Lote(String chave,String nome,int tipo){}
    final List<Lote> lotes=new ArrayList<>();
    UUID dono;
    boolean armado, guerra=true, chuva;
    int idade=-1, versao, origem=128;
    final it.unimi.dsi.fastutil.longs.LongOpenHashSet prontos=new it.unimi.dsi.fastutil.longs.LongOpenHashSet();
    final Map<Long,Integer> parciais=new HashMap<>();
    int turno;
    final int[] casas=new int[8], estoque=new int[8];
    int reunirAte;
    public Battleworld(){}
    static Battleworld get(MinecraftServer s){
        return s.getOverworld().getPersistentStateManager().getOrCreate(Battleworld::ler,Battleworld::new,"incursao_mosaico");
    }
    static Battleworld ler(NbtCompound n){
        Battleworld b=new Battleworld();
        if(n.containsUuid("dono"))b.dono=n.getUuid("dono");
        b.armado=n.getBoolean("armado"); b.idade=n.getInt("idade"); b.versao=n.getInt("versao");
        b.origem=n.getInt("origem"); b.guerra=n.getBoolean("guerra"); b.chuva=n.getBoolean("chuva");
        NbtList lista=n.getList("lotes",NbtElement.COMPOUND_TYPE);
        for(int i=0;i<Math.min(8,lista.size());i++){
            var c=lista.getCompound(i);
            b.lotes.add(new Lote(c.getString("id"),c.getString("nome"),MathHelper.clamp(c.getInt("tipo"),0,CLIMAS.length-1)));
            b.casas[i]=c.getInt("obra");b.estoque[i]=c.getInt("estoque");
        }
        for(long k:n.getLongArray("prontos"))b.prontos.add(k);
        for(long k:n.getLongArray("incompletos")){
            int qtd=n.getInt("colunas_"+k);
            if(qtd>0 && qtd<256 && !b.prontos.contains(k))b.parciais.put(k,qtd);
        }
        return b;
    }
    @Override public NbtCompound writeNbt(NbtCompound n){
        if(dono!=null)n.putUuid("dono",dono);
        n.putBoolean("armado",armado);n.putBoolean("guerra",guerra);n.putBoolean("chuva",chuva);
        n.putInt("idade",idade);n.putInt("versao",versao);n.putInt("origem",origem);
        NbtList lista=new NbtList();
        for(int i=0;i<lotes.size();i++){
            Lote l=lotes.get(i);var c=new NbtCompound();
            c.putString("id",l.chave());c.putString("nome",l.nome());c.putInt("tipo",l.tipo());
            c.putInt("obra",casas[i]);c.putInt("estoque",estoque[i]);lista.add(c);
        }
        n.put("lotes",lista);n.putLongArray("prontos",prontos.toLongArray());
        n.putLongArray("incompletos",parciais.keySet().stream().mapToLong(Long::longValue).toArray());
        parciais.forEach((k,v)->n.putInt("colunas_"+k,v));
        return n;
    }
    public static final Item NUCLEO=new Item(new Item.Settings().maxCount(1).rarity(Rarity.EPIC)){
        @Override public TypedActionResult<ItemStack> use(World w,PlayerEntity user,Hand hand){
            if(user instanceof ServerPlayerEntity p)get(p.server).menu(p);
            return TypedActionResult.success(user.getStackInHand(hand),w.isClient);
        }
    };
    private static Map<String,String> arquivo(MinecraftServer s){
        var a=DoomArquivo.get(s);
        var op=new LinkedHashMap<String,String>();
        a.jogadores.forEach((uuid,nome)->op.put("@"+uuid,nome));
        for(String k:a.mobs){
            Identifier key=Identifier.tryParse(k);
            if(key==null || !Registries.ENTITY_TYPE.containsId(key))continue;
            var t=Registries.ENTITY_TYPE.get(key);
            if(t==EntityType.WITHER || t==EntityType.ENDER_DRAGON || t==Colono.TIPO || t==Invasor.TIPO)continue;
            op.put(k,t.getName().getString());
        }
        return op;
    }
    private static void escrever(PacketByteBuf buf,Lote l){
        buf.writeString(l.chave());buf.writeString(l.nome());buf.writeInt(l.tipo());
    }
    private void menu(ServerPlayerEntity p){
        var buf=PacketByteBufs.create();
        buf.writeBoolean(dono==null||dono.equals(p.getUuid()));
        buf.writeBoolean(armado);buf.writeBoolean(idade>=0);buf.writeBoolean(guerra);buf.writeBoolean(chuva);
        buf.writeInt(versao);buf.writeInt(lotes.size());for(var l:lotes)escrever(buf,l);
        var op=arquivo(p.server);
        buf.writeInt(Math.min(op.size(),512));
        op.entrySet().stream().limit(512).forEach(e->escrever(buf,new Lote(e.getKey(),e.getValue(),sugerir(e.getKey()))));
        ServerPlayNetworking.send(p,MENU,buf);
    }
    static void registrar(){
        Registry.register(Registries.ITEM,id("nucleo_mosaico"),NUCLEO);
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.TOOLS).register(g->g.add(NUCLEO));
        Colono.registrar();
        ServerPlayNetworking.registerGlobalReceiver(ACAO,(s,p,h,buf,sender)->{
            int rev=buf.readInt(),acao=buf.readInt(),arg=buf.readInt();
            List<Lote> pedido=new ArrayList<>();
            if(acao==0){
                int qtd=buf.readInt();if(qtd<1||qtd>8)return;
                for(int i=0;i<qtd;i++)pedido.add(new Lote(buf.readString(256),"",buf.readInt()));
            }
            s.execute(()->{
                if(!p.isAlive() || p.isSpectator() || !p.isHolding(NUCLEO))return;
                var b=get(s);
                if(rev!=b.versao || b.dono!=null&&!b.dono.equals(p.getUuid())){
                    p.sendMessage(Text.literal("§cPlano alterado ou reservado ao criador."),false);return;
                }
                if(acao==0)b.planejar(p,pedido);
                else if(b.dono!=null)b.comando(p,acao,arg);
            });
        });
        ServerPlayConnectionEvents.JOIN.register((h,sender,s)->get(s).sync(h.getPlayer()));
        ServerTickEvents.END_SERVER_TICK.register(s->get(s).tick(s));
    }
    private void planejar(ServerPlayerEntity p,List<Lote> pedido){
        var op=arquivo(p.server);Set<String> usados=new HashSet<>();
        List<Lote> novo=new ArrayList<>();
        for(var l:pedido){
            String k=l.chave();
            if(!op.containsKey(k)||!usados.add(k)||l.tipo()<0||l.tipo()>=CLIMAS.length){
                p.sendMessage(Text.literal("§cSeleção inválida ou removida da coleção."),false);return;
            }
            novo.add(new Lote(k,op.get(k),l.tipo()));
        }
        if(p.server.getWorld(MUNDO)==null){p.sendMessage(Text.literal("§cDimensão indisponível."),false);return;}
        if(idade>=0 && (p.getWorld().getRegistryKey()!=MUNDO || idade<FORMACAO || origem>29000000)){
            p.sendMessage(Text.literal("§ePouse no Battleworld antes de alterar os territórios."),false);return;
        }
        dono=p.getUuid();versao++;
        lotes.clear();lotes.addAll(novo);
        if(idade<0){
            armado=true;
            p.sendMessage(Text.literal("§aPlano salvo. O Battleworld surgirá na colisão total."),false);
        }else{
            // Nunca apagar construções. Cada reformulação usa uma área nova.
            origem+=2048; prontos.clear(); parciais.clear(); reunirAte=0;Arrays.fill(casas,0);Arrays.fill(estoque,0);
            ServerWorld w=p.server.getWorld(MUNDO);
            for(var online:p.server.getPlayerManager().getPlayerList())sync(online);
            for(var q:List.copyOf(w.getPlayers())){
                if(q.getVehicle() instanceof NaveVoadora) NaveVoadora.transferir(q,w,new Vec3d(origem+.5,116,137.5));
                else ir(q,-1);
            }
            p.sendMessage(Text.literal("§aTerritórios reorganizados. O castelo mudou de região."),false);
        }
        markDirty();
    }
    private void comando(ServerPlayerEntity p,int acao,int arg){
        if(acao==6 && armado){armado=false;dono=null;lotes.clear();versao++;markDirty();return;}
        if(idade<FORMACAO || p.getWorld().getRegistryKey()!=MUNDO){
            p.sendMessage(Text.literal("§ePouse no Battleworld para governar."),false);return;
        }
        ServerWorld w=p.getServerWorld();
        if(acao==1 && arg>=-1 && arg<lotes.size()){ir(p,arg);return;}
        if(acao==2)guerra=!guerra;
        else if(acao==3){
            chuva=!chuva;
            for(var q:w.getPlayers())sync(q);
        }
        else if(acao==4 || acao==5){
            reunirAte=acao==4?p.server.getTicks()+400:0;
            for(var m:w.getEntitiesByClass(MobEntity.class,p.getBoundingBox().expand(44),e->e.getCommandTags().contains("bw_morador"))){
                m.setTarget(null);
                m.setAiDisabled(acao==5);
                if(acao==4)m.getNavigation().startMovingTo(p,1.15);
                else m.getNavigation().stop();
                m.removeScoreboardTag("bw_paz");
                if(acao==5)m.addCommandTag("bw_paz");
            }
        }else return;
        versao++;markDirty();menu(p);
    }
    void ir(ServerPlayerEntity p,int i){
        ServerWorld w=p.server.getWorld(MUNDO);if(w==null)return;
        int x=origem+(i<0?0:X[i]*256),z=128+(i<0?0:Z[i]*256);
        // Uma plataforma mínima, sem construir a vizinhança no teleporte.
        int topo=i>=0 && lotes.get(i).tipo()==7 && !lotes.get(i).chave().startsWith("@") ? 67 : 64;
        if(!prontos.contains(ChunkPos.toLong(x>>4,z>>4))){
            for(int y=64;y<=topo;y++)if(w.isAir(new BlockPos(x,y,z+4)))
                Terrenos.por(w,x,y,z+4,net.minecraft.block.Blocks.POLISHED_ANDESITE);
        }
        p.stopRiding();NaveVoadora.cancelarEspera(p.getUuid());
        p.teleport(w,x+.5,topo+1,z+4.5,180,0);
        p.setVelocity(Vec3d.ZERO);p.fallDistance=0;p.velocityModified=true;
    }
    static void colisao(MinecraftServer s){
        Battleworld b=get(s);
        if(!b.armado||b.lotes.isEmpty()||s.getWorld(MUNDO)==null)return;
        b.armado=false;b.idade=0;b.versao++;b.markDirty();
        Incursao.avisar(s,"§a§lBATTLEWORLD §fOs fragmentos estão se unindo. Observe o céu no espaço!");
        for(var p:s.getPlayerManager().getPlayerList())b.sync(p);
    }
    private void sync(ServerPlayerEntity p){
        var buf=PacketByteBufs.create();buf.writeInt(idade);buf.writeInt(lotes.size());
        for(var l:lotes)buf.writeInt(l.tipo());
        buf.writeBoolean(chuva);ServerPlayNetworking.send(p,CEU,buf);
    }
    static boolean existe(MinecraftServer s){return get(s).idade>=0;}
    static boolean pronto(MinecraftServer s){return get(s).idade>=FORMACAO;}
    private void tick(MinecraftServer s){
        if(idade<0)return;
        ServerWorld w=s.getWorld(MUNDO);if(w==null)return;
        if(idade<FORMACAO){
            idade++;markDirty();
            if(idade%20==0)for(var p:s.getPlayerManager().getPlayerList()){
                sync(p);
                if(p.getWorld().getRegistryKey()==Cosmos.ESPACO){
                    if(idade==20 || idade==120)p.playSound(net.minecraft.sound.SoundEvents.ENTITY_WARDEN_SONIC_CHARGE,
                        net.minecraft.sound.SoundCategory.MASTER,.55f,idade==20?.6f:1.25f);
                    if(idade==FORMACAO)p.playSound(net.minecraft.sound.SoundEvents.ENTITY_ENDERMAN_TELEPORT,
                        net.minecraft.sound.SoundCategory.MASTER,1f,.65f);
                }
            }
            if(idade==FORMACAO)Incursao.avisar(s,"§aBattleworld formado! §fUse V na nave e escolha Battleworld. Aproxime-se para pousar.");
        }
        if(!w.getPlayers().isEmpty())Terrenos.tick(w,this);
    }
}
