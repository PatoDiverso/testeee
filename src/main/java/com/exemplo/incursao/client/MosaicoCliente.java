package com.exemplo.incursao.client;

import com.exemplo.incursao.*;
import com.exemplo.incursao.Battleworld.Lote;
import java.util.*;
import net.fabricmc.fabric.api.client.networking.v1.*;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.text.Text;
import static com.exemplo.incursao.MapaMosaico.*;

final class MosaicoCliente extends Screen {
    static int idade=-1;
    static boolean molhado;
    static int[] partes={};
    final boolean dono,armado,vivo,guerra,chuva;
    final int versao;
    final List<Lote> plano,arquivo;
    int pagina,selecionado,tipo;
    boolean governar,confirmar;
    MosaicoCliente(PacketByteBuf b){
        super(Text.literal("Battleworld"));
        dono=b.readBoolean();armado=b.readBoolean();vivo=b.readBoolean();guerra=b.readBoolean();chuva=b.readBoolean();
        versao=b.readInt();plano=ler(b);arquivo=ler(b);
        governar=vivo;
        if(!arquivo.isEmpty())tipo=arquivo.get(0).tipo();
    }
    static List<Lote> ler(PacketByteBuf b){
        List<Lote> lista=new ArrayList<>();int n=b.readInt();
        for(int i=0;i<n;i++)lista.add(new Lote(b.readString(),b.readString(),b.readInt()));
        return lista;
    }
    static void registrar(){
        EntityRendererRegistry.register(Colono.TIPO,ColonoRenderer::new);
        ClientPlayNetworking.registerGlobalReceiver(Battleworld.MENU,(c,h,b,s)->{
            var tela=new MosaicoCliente(b);c.execute(()->c.setScreen(tela));
        });
        ClientPlayNetworking.registerGlobalReceiver(Battleworld.CEU,(c,h,b,s)->{
            int t=b.readInt();int[] cores=new int[b.readInt()];
            for(int i=0;i<cores.length;i++)cores[i]=b.readInt();
            boolean clima=b.readBoolean();c.execute(()->{idade=t;partes=cores;molhado=clima;});
        });
        ClientPlayConnectionEvents.DISCONNECT.register((h,c)->{idade=-1;partes=new int[0];});
        ClientTickEvents.END_CLIENT_TICK.register(c->{
            if(c.isPaused())return;
            if(idade>=0 && idade<FORMACAO-1)idade++;
            if(c.world!=null && c.world.getRegistryKey()==Battleworld.MUNDO){
                c.world.setRainGradient(molhado?1f:0f);
                c.world.setThunderGradient(0f);
            }
        });
    }
    static boolean pronto(){return idade>=FORMACAO;}
    void enviar(int acao,int valor){
        var b=PacketByteBufs.create();b.writeInt(versao);b.writeInt(acao);b.writeInt(valor);
        if(acao==0){
            b.writeInt(plano.size());
            for(var l:plano){b.writeString(l.chave());b.writeInt(l.tipo());}
        }
        ClientPlayNetworking.send(Battleworld.ACAO,b);close();
    }
    void botao(int x,int y,int w,String str,Runnable tarefa){
        addDrawableChild(ButtonWidget.builder(Text.literal(str),bt->tarefa.run())
            .dimensions(width/2+x,height/2+y,w,17).build());
    }
    void atualizar(){clearChildren();init();}
    @Override protected void init(){
        botao(123,-103,23,"×",this::close);
        if(!dono)return;
        if(vivo)botao(-145,-80,290,governar?"Editar territórios":"Voltar ao governo",()->{governar=!governar;confirmar=false;atualizar();});
        if(governar){
            botao(-145,-59,140,"Trono",()->enviar(1,-1));
            botao(0,-59,145,guerra?"Suspender guerras":"Ativar guerras",()->enviar(2,0));
            botao(-145,-39,94,chuva?"Céu limpo":"Precipitação",()->enviar(3,0));
            botao(-47,-39,94,"Reunir",()->enviar(4,0));
            botao(51,-39,94,"Parar",()->enviar(5,0));
            for(int i=0;i<plano.size();i++){
                int j=i;
                botao(-145+147*(i%2),-10+21*(i/2),143,textRenderer.trimToWidth(DIRECOES[i]+" · "+plano.get(i).nome(),131),()->enviar(1,j));
            }
            return;
        }
        if(armado)botao(-145,-80,290,"Cancelar plano e liberar núcleo",()->enviar(6,0));
        for(int i=0;i<5 && pagina*5+i<arquivo.size();i++){
            int j=pagina*5+i;
            Lote l=arquivo.get(j);
            String label=(selecionado==j?"§a› ":"")+(l.chave().startsWith("@")?"◆ ":"")+l.nome();
            botao(-145,-47+19*i,138,textRenderer.trimToWidth(label,128),()->{
                selecionado=j;tipo=l.tipo();for(var a:plano)if(a.chave().equals(l.chave()))tipo=a.tipo();atualizar();
            });
        }
        if(pagina>0)botao(-145,50,65,"Anterior",()->{pagina--;selecionado=pagina*5;tipo=arquivo.get(selecionado).tipo();atualizar();});
        if((pagina+1)*5<arquivo.size())botao(-75,50,68,"Próxima",()->{pagina++;selecionado=pagina*5;tipo=arquivo.get(selecionado).tipo();atualizar();});
        for(int i=0;i<plano.size();i++){
            int j=i;Lote l=plano.get(i);
            botao(0,-50+i*17,145,"§c− §f"+textRenderer.trimToWidth(l.nome()+" · "+CLIMAS[l.tipo()],128),()->{plano.remove(j);confirmar=false;atualizar();});
        }
        if(!arquivo.isEmpty()){
            botao(-145,69,83,CLIMAS[tipo]+" ›",()->{tipo=(tipo+1)%CLIMAS.length;atualizar();});
            botao(-59,69,52,"Incluir",()->{
                Lote a=arquivo.get(selecionado);
                Lote l=new Lote(a.chave(),a.nome(),tipo);
                for(int i=0;i<plano.size();i++)if(plano.get(i).chave().equals(a.chave())){plano.set(i,l);confirmar=false;atualizar();return;}
                if(plano.size()<8)plano.add(l);confirmar=false;atualizar();
            });
        }
        if(!plano.isEmpty())botao(-145,90,290,vivo?(confirmar?"Confirmar e mover jogadores ao novo mapa":"Reformar em nova região"): "Criar Battleworld na colisão",()->{
            if(vivo&&!confirmar){confirmar=true;atualizar();}else enviar(0,0);
        });
    }
    @Override public void render(DrawContext g,int mx,int my,float dt){
        renderBackground(g);
        int x=width/2,y=height/2;
        g.fill(x-153,y-111,x+153,y+112,0xFB0C151B);
        g.drawBorder(x-153,y-111,306,223,0xFF45DFB5);
        g.drawTextWithShadow(textRenderer,"§a◆  §fBATTLEWORLD  §7/  "+(governar?"GOVERNO":"NÚCLEO EXPERIMENTAL"),x-144,y-99,0xFFFFFF);
        if(!dono)g.drawCenteredTextWithShadow(textRenderer,"Somente o criador pode alterar o mundo.",x,y,0xFFEBCF92);
        else if(!governar){
            g.drawTextWithShadow(textRenderer,"Coleção do Doom",x-144,y-59,0xFF87FFDC);
            g.drawTextWithShadow(textRenderer,"Territórios  "+plano.size()+" / 8",x+2,y-59,0xFFFFDD83);
            if(arquivo.isEmpty())g.drawTextWithShadow(textRenderer,"Nenhuma captura",x-144,y-36,0xFFDDEEEE);
            if(!armado&&!vivo)g.drawTextWithShadow(textRenderer,"Escolha uma espécie, alterne o bioma e adicione.",x-144,y-77,0xFFCCCCCC);
        }else g.drawCenteredTextWithShadow(textRenderer,"Pouse primeiro para exercer seus poderes.",x,y+87,0xFF99D9BE);
        super.render(g,mx,my,dt);
    }
    @Override public boolean shouldPause(){return false;}
}
