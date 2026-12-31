package com.exemplo.incursao;

public final class MapaMosaico {
    public static final String[] CLIMAS={"Campina","Neve","Dunas","Bosque","Basalto","Cristais","Mangue","Coral","Ruínas","Prisma"};
    public static final String[] DIRECOES={"Norte","Leste","Sul","Oeste","Nordeste","Sudeste","Sudoeste","Noroeste"};
    public static final int[] X={0,1,0,-1,1,1,-1,-1}, Z={-1,0,1,0,-1,1,1,-1};
    public static final int FORMACAO=220;
    static final int COLUNAS=128;
    static final int[] ANEL_X=new int[169],ANEL_Z=new int[169];
    static {
        int n=0;
        for(int r=0;r<=6;r++)for(int i=-r;i<=r;i++)for(int j=-r;j<=r;j++){
            if(Math.max(Math.abs(i),Math.abs(j))==r){ANEL_X[n]=i;ANEL_Z[n++]=j;}
        }
    }
    static boolean vez(int t,int s){return Math.floorMod(t,20)==s*2;}
    static boolean ataque(int t,int s){return Math.floorMod(t,1800)==s*2;}
    static int reforcos(int total){return Math.max(0,Math.min(3,15-total));}
    public static int setor(int x,int z){
        int a=Math.floorDiv(x+128,256), b=Math.floorDiv(z+128,256);
        if(a==0 && b==0)return -1;
        for(int i=0;i<8;i++)if(a==X[i] && b==Z[i])return i;
        return -2;
    }
    public static int altura(int x,int z,int tipo){
        int d=Math.max(Math.abs(x),Math.abs(z));
        if(d>=125 || d<24 || Math.min(Math.abs(x),Math.abs(z))<4)return 64;
        double f=Math.min(1,Math.min((d-23)/16d,(125-d)/16d));
        double h=2+Math.sin(x*.074+tipo)*1.4+Math.cos(z*.09)*1.2+Math.sin((x-z)*.19)*.7;
        return 64+(int)Math.max(0,h*f*(tipo==1||tipo==4?1.6:1));
    }
    public static int sugerir(String id){
        if(id.startsWith("@"))return 8;
        if(id.contains("fish") || id.contains("salmon") || id.contains("cod") || id.contains("squid") || id.contains("dolphin") || id.contains("axolotl") || id.contains("guardian") || id.contains("turtle") || id.contains("tadpole"))return 7;
        if(id.contains("polar") || id.contains("snow") || id.contains("stray") || id.contains("goat"))return 1;
        if(id.contains("blaze") || id.contains("magma") || id.contains("strider") || id.contains("piglin") || id.contains("ghast") || id.contains("hoglin"))return 4;
        if(id.contains("camel") || id.contains("husk"))return 2;
        if(id.contains("frog") || id.contains("slime") || id.contains("witch"))return 6;
        if(id.contains("fox") || id.contains("wolf") || id.contains("panda") || id.contains("bee"))return 3;
        if(id.contains("enderman") || id.contains("shulker") || id.contains("allay"))return 5;
        if(id.contains("cow") || id.contains("pig") || id.contains("sheep") || id.contains("chicken") || id.contains("horse") || id.contains("rabbit"))return 0;
        return 9;
    }
    public static float curva(float t){t=Math.max(0,Math.min(1,t));return t*t*(3-2*t);}
}
