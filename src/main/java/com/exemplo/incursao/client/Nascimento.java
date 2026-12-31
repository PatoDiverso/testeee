package com.exemplo.incursao.client;

import com.exemplo.incursao.*;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import static com.exemplo.incursao.MapaMosaico.*;

final class Nascimento {
    static final int[] COR={0x89CF57,0xE4F7FF,0xFFCE79,0x3DA772,0xA25847,0xCA8EFF,0x68A996,0x48DDDC,0x97A2A9,0xEDAAEF};
    private static void placa(BufferBuilder b,Matrix4f m,Vector3f centro,float raio,int face,int cor){
        int eixo=face/2,sinal=face%2*2-1;
        float luz=.30f+.14f*face;
        int red=(int)((cor>>16&255)*luz),green=(int)((cor>>8&255)*luz),blue=(int)((cor&255)*luz);
        for(int v=0;v<4;v++){
            float u=(v==1||v==2)?raio:-raio, w=v>=2?raio:-raio;
            float x=eixo==0?sinal*raio:eixo==1?w:u;
            float y=eixo==1?sinal*raio:eixo==2?w:u;
            float z=eixo==2?sinal*raio:eixo==0?w:u;
            b.vertex(m,centro.x+x,centro.y+y,centro.z+z).color(red,green,blue,255).next();
        }
    }
    static void desenhar(BufferBuilder b,Matrix4f m,Vec3d cam,float delta,float relogio){
        if(MosaicoCliente.idade<0 || MosaicoCliente.partes.length==0)return;
        Vec3d vetor=Battleworld.PLANETA.pos().subtract(cam);
        double distancia=vetor.length();
        float escala=(float)Math.min(1,85/Math.max(1,distancia));
        boolean distante=distancia>2400;
        Vector3f q=new Vector3f();
        Vector3f o=new Vector3f((float)vetor.x,(float)vetor.y,(float)vetor.z).mul(escala);
        float r=390*escala,t=MosaicoCliente.idade+delta;
        float nucleo=curva(t/48);
        if(t<FORMACAO)Colisao.clarao(b,m,o,r*(.6f+1.7f*nucleo),.8f*nucleo);
        if(t<30)return;
        float giro=(1-curva(t/195))*1.2f;
        Colisao.bloco(b,m,o,r*.88f*curva((t-30)/135),giro,0x17443E,1);
        // Cada fragmento pertence a uma face e chega em espiral. A costura é dourada.
        for(int f=0;f<6;f++){
            int eixo=f/2,lado=f%2*2-1;
            if(o.get(eixo)*lado+r>=0 && t>=190)continue;
            for(int i=-4;i<=4;i++)for(int j=-4;j<=4;j++){
                int gi=(i+4)/3*3-3,gj=(j+4)/3*3-3;
                int h=Math.floorMod(61*i+113*j+73*f,97);
                int atraso=distante?Math.floorMod(61*gi+113*gj+73*f,97):h;
                float a=curva((t-32-atraso*.64f)/92);
                if(a<=0)continue;
                boolean grupo=distante && a<1;
                if(grupo && (i!=gi || j!=gj))continue;
                if(a>=1 && o.get(eixo)*lado+r>=0)continue;
                q.setComponent(eixo,lado*(grupo?.67f:.89f));
                q.setComponent((eixo+1)%3,i*.222f);
                q.setComponent((eixo+2)%3,j*.222f);
                float livre=1-a;
                if(livre>0)q.rotateY(livre*(2+atraso*.021f)).rotateX(livre*1.3f);
                q.mul(r*(1+livre*3.3f)).add(o);
                int n=MosaicoCliente.partes.length;
                int k=Math.floorMod(f*9+(i+4)/3+3*((j+4)/3),n);
                int cor=COR[MosaicoCliente.partes[k]];
                if(i==0 && j==0)cor=0xFFD34B;
                else if(h%7==0)cor=0xF2FDFF;
                if(livre==0)placa(b,m,q,r*.109f,f,cor);
                else Colisao.bloco(b,m,q,r*(grupo?.33f:.109f),livre*3.5f,cor,a);
            }
        }
        if(t>170 && t<220)Colisao.explosao(b,m,o,r*.65f,(t-170)*6);
        if(t>175){
            float f=curva((t-175)/45);
            var cantos=Aura.cantos(o,r*1.035f,0,0,0);
            Aura.borda(b,m,o,cantos,0x65FFD4,f*.85f);
            for(int i=0;i<56;i+=distante?2:1){
                double ang=i*Math.PI/28+relogio*.0025;
                Vector3f p=q.set((float)Math.cos(ang)*1.8f,.07f*(i%3-1),(float)Math.sin(ang)*1.8f)
                    .rotateX(.27f).rotateZ(-.32f).mul(r).add(o);
                if(p.lengthSquared()<o.lengthSquared() || Math.abs(Math.cos(ang))>.8)
                    Colisao.bloco(b,m,p,r*(.018f+i%4*.011f),i+relogio*.009f,i%6==0?0xFFD751:0x59CBB8,f);
            }
        }
    }
}
