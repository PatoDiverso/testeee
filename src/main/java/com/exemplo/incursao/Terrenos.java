package com.exemplo.incursao;

import java.util.*;
import net.minecraft.block.*;
import net.minecraft.entity.*;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.effect.*;
import net.minecraft.item.*;
import net.minecraft.network.packet.s2c.play.ChunkBiomeDataS2CPacket;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.*;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.*;
import net.minecraft.world.Heightmap;
import static com.exemplo.incursao.MapaMosaico.*;

final class Terrenos {
    static final Block[] CHAO={Blocks.GRASS_BLOCK,Blocks.SNOW_BLOCK,Blocks.SAND,Blocks.GRASS_BLOCK,
        Blocks.BLACKSTONE,Blocks.AMETHYST_BLOCK,Blocks.MUD,Blocks.PRISMARINE,Blocks.MOSSY_STONE_BRICKS,Blocks.CALCITE};
    static final Block[] DETALHE={Blocks.POPPY,Blocks.BLUE_ICE,Blocks.CUT_SANDSTONE,Blocks.OAK_LOG,
        Blocks.BASALT,Blocks.BUDDING_AMETHYST,Blocks.MANGROVE_ROOTS,Blocks.SEA_LANTERN,Blocks.CRACKED_STONE_BRICKS,Blocks.PURPUR_PILLAR};
    static void por(ServerWorld w,int x,int y,int z,Block bloco){
        w.setBlockState(new BlockPos(x,y,z),bloco.getDefaultState(),18);
    }
    private static boolean proximo(ServerWorld w,Battleworld b,int cx,int cz){
        for(int i=0;i<ANEL_X.length;i++){
            int x=cx+ANEL_X[i],z=cz+ANEL_Z[i];
            if(b.prontos.contains(ChunkPos.toLong(x,z)))continue;
            int setor=setor(x*16-b.origem,z*16-128);
            if(setor< -1 || setor>=b.lotes.size() || !w.isChunkLoaded(new BlockPos(x*16,64,z*16)))continue;
            gerar(w,b,x,z);
            return true;
        }
        return false;
    }
    private static boolean centroPronto(ServerWorld w,Battleworld b,int x,int z){
        for(int a=-1;a<=1;a++)for(int c=-1;c<=1;c++){
            if(!b.prontos.contains(ChunkPos.toLong((x>>4)+a,(z>>4)+c))
                    || !w.isChunkLoaded(new BlockPos(x+16*a,64,z+16*c)))return false;
        }
        return true;
    }
    private static void gerar(ServerWorld w,Battleworld b,int cx,int cz){
        long k=ChunkPos.toLong(cx,cz);
        if(b.prontos.contains(k))return;
        int setor=setor(cx*16-b.origem,cz*16-128);
        if(setor< -1 || setor>=b.lotes.size())return;
        var chunk=w.getChunk(cx,cz);
        int tipo=setor<0?8:b.lotes.get(setor).tipo();
        int mx=b.origem+(setor<0?0:X[setor]*256),mz=128+(setor<0?0:Z[setor]*256);
        int inicio=b.parciais.getOrDefault(k,0);
        int fim=Math.min(256,inicio+COLUNAS);
        long limite=System.nanoTime()+2_000_000L;
        for(int col=inicio;col<fim;col++){
            if(col>inicio && (col&15)==0 && System.nanoTime()>=limite){fim=col;break;}
            int x=cx*16+(col>>4),z=cz*16+(col&15);
            int a=x-mx,c=z-mz,d=Math.max(Math.abs(a),Math.abs(c));
            int h=altura(a,c,tipo);
            // A superfície ainda pode estar subindo debaixo de quem chegou primeiro.
            int teto=setor==-1 && d<=18 ? 80 : h+5;
            boolean ocupada=false;
            for(var p:w.getPlayers()){
                if(p.getY()>teto || p.getY()+2<64 || Math.abs(p.getX()-(x+.5))>.82
                        || Math.abs(p.getZ()-(z+.5))>.82)continue;
                if(p.getY()>=65)por(w,x,64,z,Blocks.POLISHED_ANDESITE);
                ocupada=true;
                break;
            }
            if(ocupada)continue;
            boolean rua=Math.abs(a)<=2 || Math.abs(c)<=2;
            boolean ilha=tipo==7 && a>=-16 && a<=24 && c>=-16 && c<=16 && b.lotes.get(setor).chave().startsWith("@");
            boolean agua=tipo==7 && !rua || tipo==6 && d>26 && !rua && Math.sin(a*.18)+Math.cos(c*.2)>.9;
            if(agua)h=64;
            for(int y=64;y<h;y++)por(w,x,y,z,tipo==2?Blocks.SANDSTONE:Blocks.STONE);
            Block piso=rua?Blocks.POLISHED_ANDESITE:CHAO[tipo];
            if(d>=126)piso=rua?Blocks.GOLD_BLOCK:(d==127?Blocks.SEA_LANTERN:Blocks.CRYING_OBSIDIAN);
            if(setor==-1 && d<=18)piso=Blocks.POLISHED_BLACKSTONE_BRICKS;
            por(w,x,h,z,piso);
            if(ilha && (a==-16||a==24||c==-16||c==16)){
                for(int l=1;l<=3;l++)por(w,x,h+l,z,Blocks.PRISMARINE_BRICKS);
            }else if(agua && d<125 && !ilha){
                for(int l=1;l<=3;l++)por(w,x,h+l,z,Blocks.WATER);
            }else if(tipo==7 && d<125 && !ilha){
                for(int l=1;l<=3;l++)por(w,x,h+l,z,Blocks.PRISMARINE_BRICKS);
            }
            if(setor==-1 && d<=18){castelo(w,x,z,a,c,d);continue;}
            if(d<24 || d>=124 || rua || agua || ilha)continue;
            int hash=Math.floorMod(x*73428767 ^ z*912367 ^ (x*z*91),997);
            if(hash<(tipo==3?26:9)){
                if(tipo==3 || tipo==0 && hash==0){
                    for(int l=1;l<=4;l++)por(w,x,h+l,z,Blocks.OAK_LOG);
                    for(int u=-2;u<=2;u++)for(int v=-2;v<=2;v++){
                        if((x+u)>>4!=cx || (z+v)>>4!=cz || Math.abs(u)+Math.abs(v)>3)continue;
                        w.setBlockState(new BlockPos(x+u,h+5,z+v),Blocks.OAK_LEAVES.getDefaultState().with(LeavesBlock.PERSISTENT,true),18);
                    }
                }else for(int l=1;l<=(tipo==0?1:1+hash%4);l++)por(w,x,h+l,z,DETALHE[tipo]);
            }
        }
        if(fim<256){b.parciais.put(k,fim);b.markDirty();return;}
        b.parciais.remove(k);
        var bioma=w.getRegistryManager().get(RegistryKeys.BIOME).entryOf(RegistryKey.of(RegistryKeys.BIOME,Battleworld.id("retalho_"+tipo)));
        chunk.populateBiomes((x,y,z,noise)->bioma,w.getChunkManager().getNoiseConfig().getMultiNoiseSampler());
        chunk.setNeedsSaving(true);
        b.prontos.add(k);b.markDirty();
        var pkt=ChunkBiomeDataS2CPacket.create(List.of(chunk));
        for(var p:net.fabricmc.fabric.api.networking.v1.PlayerLookup.tracking(w,new ChunkPos(cx,cz)))p.networkHandler.sendPacket(pkt);
    }
    private static void castelo(ServerWorld w,int x,int z,int a,int c,int d){
        int u=Math.abs(a),v=Math.abs(c);
        boolean torre=u>=14 && v>=14;
        if(torre && (u==14||v==14||d==18) || d==16 && Math.min(u,v)>2){
            int fim=torre?79:72;
            for(int y=65;y<=fim;y++)por(w,x,y,z,y==fim?Blocks.GOLD_BLOCK:Blocks.DEEPSLATE_BRICKS);
            if((u+v)%2==0)por(w,x,fim+1,z,torre?Blocks.SEA_LANTERN:Blocks.POLISHED_BLACKSTONE);
        }
        if(u<=4 && c>=-10 && c<=-4)por(w,x,65,z,Blocks.QUARTZ_BLOCK);
        if(u<=2 && c>=-9 && c<=-7){
            int altura=c==-9?71-u: u==2?68:66;
            for(int y=66;y<=altura;y++)por(w,x,y,z,y==altura?Blocks.GOLD_BLOCK:Blocks.EMERALD_BLOCK);
        }
        if(u<=1 && c>=-3 && c<16)por(w,x,64,z,Blocks.RED_CONCRETE);
    }
    static void tick(ServerWorld w,Battleworld b){
        int t=w.getServer().getTicks();
        var jogadores=List.copyOf(w.getPlayers());
        int n=jogadores.size();
        if(n==0)return;
        boolean gerou=false,simulou=false;
        int inicio=Math.floorMod(b.turno,n);
        for(int indice=0;indice<n;indice++){
            int atual=(inicio+indice)%n;
            var p=jogadores.get(atual);
            int x=p.getBlockX(),z=p.getBlockZ(),s=setor(x-b.origem,z-128);
            if(s< -1 || s>=b.lotes.size()){
                b.ir(p,-1);p.sendMessage(Text.literal("§dFronteira dimensional • Retorno ao castelo"),true);continue;
            }
            if(!gerou && proximo(w,b,x>>4,z>>4)){gerou=true;b.turno=(atual+1)%n;}
            if(t%60==0){
                String nome=s<0?"Castelo do Mosaico":b.lotes.get(s).nome()+" • "+CLIMAS[b.lotes.get(s).tipo()];
                p.sendMessage(Text.literal("§6"+nome+(s>=0?" §7| "+DIRECOES[s]:"")),true);
            }

            if(s<0 || simulou || !vez(t,s))continue;
            int mx=b.origem+X[s]*256,mz=128+Z[s]*256;
            if(Math.abs(mx-x)<=84 && Math.abs(mz-z)<=84){
                if(!centroPronto(w,b,mx,mz))continue;
                simulou=true;
                povoado(w,b,s,mx,mz,t);
            }
        }
    }
    private static MobEntity criar(ServerWorld w,Battleworld b,int s,int x,int z,boolean incursora){
        var l=b.lotes.get(s);
        MobEntity m;
        if(l.chave().startsWith("@")){
            Colono c=Colono.TIPO.create(w);if(c==null)return null;
            c.identificar(UUID.fromString(l.chave().substring(1)));c.setCustomName(Text.literal(l.nome()));c.setCustomNameVisible(true);m=c;
        }else{
            Entity e=Registries.ENTITY_TYPE.get(new Identifier(l.chave())).create(w);
            if(!(e instanceof MobEntity mob))return null;
            m=mob;
        }
        boolean aquatico=sugerir(l.chave())==7;
        if(aquatico && l.tipo()!=7){
            int cx=b.origem+X[s]*256,cz=128+Z[s]*256;
            if(!incursora){
                x=cx-10+(x&3);z=cz+8+(z&3);
                if(!w.getBlockState(new BlockPos(cx-9,63,cz+10)).isOf(Blocks.WATER))
                for(int u=-13;u<=-5;u++)for(int v=6;v<=14;v++)for(int h=62;h<=64;h++)
                    if(!w.getBlockState(new BlockPos(cx+u,h,cz+v)).isOf(Blocks.WATER) &&
                        (h<64?w.getBlockState(new BlockPos(cx+u,h,cz+v)).isOf(h==63?Blocks.POLISHED_BLACKSTONE:Blocks.STONE):
                        w.getBlockState(new BlockPos(cx+u,h,cz+v)).isOf(CHAO[l.tipo()])))
                        por(w,cx+u,h,cz+v,Blocks.WATER);
            }
        }
        int y=w.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES,x,z);
        if(aquatico && !incursora)y=l.tipo()==7?65:63;
        m.refreshPositionAndAngles(x+.5,y,z+.5,0,0);
        m.addCommandTag("bw_morador");m.addCommandTag("bw_"+s);
        if(incursora)m.addCommandTag("bw_ataque");
        if(m instanceof net.minecraft.entity.mob.ZombieEntity || m instanceof net.minecraft.entity.mob.AbstractSkeletonEntity)
            m.equipStack(EquipmentSlot.HEAD,new ItemStack(Items.IRON_HELMET));
        m.setPersistent();
        return w.spawnEntity(m)?m:null;
    }
    private static void povoado(ServerWorld w,Battleworld b,int s,int x,int z,int t){
        Box area=new Box(new BlockPos(x,65,z)).expand(88);
        var povo=w.getEntitiesByClass(MobEntity.class,area,m->m.getCommandTags().contains("bw_morador") && m.isAlive());
        String tag="bw_"+s;
        List<MobEntity> locais=new ArrayList<>(),rivais=new ArrayList<>();
        for(var m:povo)(m.getCommandTags().contains(tag)?locais:rivais).add(m);
        int total=povo.size();
        if(locais.size()<10 && total<15){
            int j=locais.size();
            if(criar(w,b,s,x+5+j%4*2,z+5+j/4*2,false)!=null)total++;
        }
        if(b.guerra && b.lotes.size()>1 && ataque(t,s) && total<15){
            int rival=(s+1+(t/1800)%(b.lotes.size()-1))%b.lotes.size();
            for(int k=0;k<reforcos(total);k++)criar(w,b,rival,x-12,z+3+k*2,true);
            for(var p:w.getPlayers())p.sendMessage(Text.literal("§c"+b.lotes.get(rival).nome()+" invadiu "+DIRECOES[s]+"!"),false);
        }
        int j=0;
        for(MobEntity m:povo){
            boolean inimigo=!m.getCommandTags().contains(tag);
            if(t<b.reunirAte){
                var lider=w.getServer().getPlayerManager().getPlayer(b.dono);
                if(lider!=null && lider.getWorld()==w && m.squaredDistanceTo(lider)<44*44){
                    m.setTarget(null);m.getNavigation().startMovingTo(lider,1.15);continue;
                }
            }
            if(m.getCommandTags().contains("bw_paz")){m.setTarget(null);m.getNavigation().stop();continue;}
            if(!b.guerra && inimigo && m.getCommandTags().contains("bw_ataque")){m.discard();continue;}
            MobEntity alvo=null;double dist=48*48;
            if(b.guerra)for(var outro:(inimigo?locais:rivais))if(outro.isAlive()){
                double q=m.squaredDistanceTo(outro);if(q<dist){dist=q;alvo=outro;}
            }
            if(alvo!=null){
                boolean mudou=m.getTarget()!=alvo;
                if(mudou)m.setTarget(alvo);
                if(!(m instanceof Colono) && (mudou || m.getNavigation().isIdle()))m.getNavigation().startMovingTo(alvo,1.15);
                if(!(m instanceof Colono) && dist<5)alvo.damage(w.getDamageSources().mobAttack(m),2);
            }else if(m instanceof Colono c){
                c.setTarget(null);
                trabalho(w,b,s,c,x,z,j++%3,t);
            }else if(m.squaredDistanceTo(x,65,z)>32*32)m.getNavigation().startMovingTo(x,65,z,1);
        }
    }
    private static void trabalho(ServerWorld w,Battleworld b,int s,Colono m,int x,int z,int papel,int t){
        boolean minerar=papel==0 && b.estoque[s]<48;
        boolean erguer=papel==1 && b.estoque[s]>0 && b.casas[s]<3*125;
        if(!minerar&&!erguer){
            double a=(t/100+m.getId())*1.8;
            if(m.getNavigation().isIdle())m.getNavigation().startMovingTo(x+14*Math.sin(a),65,z+14*Math.cos(a),.85);
            return;
        }
        int passo=b.casas[s],i=passo%125,ax=x+5+7*(passo/125),az=z-12;
        int dx=i%5,dz=i/5%5,h=i/25;
        BlockPos pos=minerar?new BlockPos(x-9,65,z-7):new BlockPos(ax+dx,65+h,az+dz);
        Item ferramenta=minerar?Items.IRON_PICKAXE:Items.OAK_PLANKS;
        if(!m.getMainHandStack().isOf(ferramenta))m.equipStack(EquipmentSlot.MAINHAND,new ItemStack(ferramenta));
        if(m.squaredDistanceTo(pos.getX(),65,pos.getZ())>36){
            if(m.getNavigation().isIdle())m.getNavigation().startMovingTo(minerar?x-8:ax+2,65,minerar?z-6:az+5,1);return;
        }
        m.swingHand(net.minecraft.util.Hand.MAIN_HAND);
        if(minerar){
            if(w.isAir(pos))por(w,pos.getX(),65,pos.getZ(),Blocks.IRON_ORE);
            else if(w.getBlockState(pos).isOf(Blocks.IRON_ORE)){
                w.breakBlock(pos,false);b.estoque[s]+=6;
            }
        }else{
            boolean parede=dx==0||dz==0||dx==4||dz==4;
            if((h==4 || parede && !(dz==4&&dx==2&&h<2)) && w.isAir(pos)){
                Block bloco=h==4?Blocks.DEEPSLATE_TILES:h==1&&(dx==2||dz==2)?Blocks.GLASS:Blocks.OAK_PLANKS;
                por(w,pos.getX(),pos.getY(),pos.getZ(),bloco);b.estoque[s]--;
            }
            b.casas[s]++;
        }
        b.markDirty();
    }
}
