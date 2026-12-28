package com.exemplo.incursao;

import net.minecraft.util.math.random.Random;

/** Tudo o que os invasores dizem. */
final class Falas {
    static String uma(Random r, String[] lista) {
        return lista[r.nextInt(lista.length)];
    }

    static final String[] CHEGADA = {"cheguei", "é aqui a outra terra?", "nossa, o céu daqui ainda é azul em algum canto",
        "galera, atravessei", "alguém me ouve? tô do outro lado", "que mundo bonito... droga", "minha mãe ficou lá, vamo logo",
        "portal me deixou tonto", "ok, foco", "essa grama parece a lá de casa"};
    static final String[] ACHEI = {"achei vc", "ali! peguem", "vi vc, {j}", "{j} né? desculpa por isso", "não corre",
        "é você que tá com a bomba?", "parado aí, {j}", "achei o dono do mundo", "ei {j}, precisamos conversar (com a espada)",
        "encontrei um, venham"};
    static final String[] LUTA = {"é a minha casa ou a sua", "toma", "desculpa", "eu treinei pra isso", "para de pular!",
        "vc luta bem", "não é pessoal, {j}", "minha família tá contando comigo", "lag lag lag", "combo!", "cadê seu escudo?",
        "eu tbm não queria estar aqui", "se rende, {j}", "só mais um hit"};
    static final String[] DOR = {"aiii", "ei! essa doeu", "calma aí", "tá roubando?", "meu braço", "vc bate forte, {j}",
        "socorro galera", "isso vai deixar marca", "ok, mereci", "au"};
    static final String[] COMER = {"pera, comendo uma maçã", "preciso de 2 segundos", "recuando!", "me cubram",
        "maçã dourada, a última", "nom nom", "tô com meio coração, fui"};
    static final String[] RENDER = {"ok ok, me rendo", "não me mata, tenho um cachorro esperando", "larguei a espada, olha",
        "paz? por favor, {j}", "eu só queria voltar pra casa"};
    static final String[] POUPADO = {"vc me deixou viver... toma, é o que eu tenho", "lá no meu mundo vc seria gente boa. obrigado",
        "vou voltar e dizer que vcs não são monstros", "não vou esquecer disso, {j}"};
    static final String[] TRAIDO = {"eu tinha me rendido!!", "sabia que não dava pra confiar", "ah é assim?"};
    static final String[] MATEI = {"desculpa, {j}", "era vc ou a minha cidade", "gg... não me sinto bem", "um a menos. por que dói?",
        "guardei seu lugar na memória, {j}"};
    static final String[] MORTE = {"avisa minha mãe...", "gg", "a casa de vcs é bonita", "não destrói a bomba pfv...",
        "perdi meus itens", "cuida do meu mundo se ele sobrar", "tava quase...", "respawn não funciona aqui", "vcs venceram essa"};
    static final String[] LUTO = {"NÃO! {n}!", "{n} era meu amigo", "vc vai pagar por {n}", "{n}... eu falei pra ficar atrás de mim",
        "perdemos {n}", "isso foi pelo {n}? não, AGORA vai ser"};
    static final String[] CONSTRUIR = {"ponte, ponte, ponte", "alguém traz mais bloco", "subindo", "vc acha que altura me para?",
        "engenharia do outro mundo", "cuidado que eu caio"};
    static final String[] QUEBRAR = {"essa parede não vai te salvar", "toc toc", "vou quebrar só um pouquinho",
        "depois eu conserto", "tô entrando, {j}"};
    static final String[] FLECHA = {"mira em dia", "pega essa", "corre não, a flecha é mais rápida", "errar é do seu mundo"};
    static final String[] TOQUE = {"q foi?", "vc tá me cutucando no meio de uma guerra?", "se tiver comida eu converso",
        "vc tem o rosto de um amigo meu", "não encosta, {j}", "no meu mundo isso é um oi"};
    static final String[] COMIDA = {"pra mim?? ok, trégua por um tempo", "faz 3 dias que não como... valeu, {j}",
        "tá bom, não vi vc", "isso não muda a guerra. mas obrigado"};
    static final String[] FLOR = {"uma flor... as nossas morreram todas", "vou levar pra minha irmã", "vc é estranho. gostei"};
    static final String[] CARTA = {"essa letra... é da minha mãe", "onde vc achou isso? ...eu vou pra casa",
        "não consigo mais lutar. tchau, {j}"};
    static final String[] R_OI = {"oi {j}", "oi... isso é estranho", "e aí. ainda quero sua base", "olá, habitante da outra terra"};
    static final String[] R_DESCULPA = {"tbm peço desculpa", "a culpa não é sua nem minha", "tarde demais, mas valeu", "..."};
    static final String[] R_PAZ = {"me dá comida que eu penso", "paz não para planetas, {j}", "eu queria muito",
        "segura um pão na mão e clica em mim"};
    static final String[] R_QUEM = {"sou {n}. do outro lado", "alguém igual a vc, só que de lá", "{n}. lembra desse nome"};
    static final String[] R_BOMBA = {"não mexe na nossa bomba", "vcs tbm plantaram uma, não se faz de santo",
        "não vou contar onde tá"};
    static final String[] R_XINGO = {"noob é vc", "fala isso na minha cara", "reportado", "que feio, {j}"};
    static final String[] R_AJUDA = {"eu te ajudaria em outra vida", "quem precisa de ajuda sou eu", "corre. é a minha dica"};
    static final String[] R_TCHAU = {"já vai?", "tchau. se cuida, sério", "eu te acho depois"};
    static final String[] R_NADA = {"hã?", "conversa depois, luta agora", "o chat de vcs é engraçado", "não entendi, {j}",
        "kkk", "fala mais alto que tem um planeta caindo"};
    static final String[][] CONVERSAS = {
        {"vc acha que a gente volta?", "a gente tem que voltar"},
        {"tá com medo?", "muito. não conta pra ninguém"},
        {"o que vc vai fazer depois?", "dormir uma semana"},
        {"trouxe pão?", "comi no portal"},
        {"eles são iguais a gente", "por isso é tão difícil"},
        {"meu gato ficou sozinho", "então bora terminar isso logo"},
        {"quem montou esse plano?", "ninguém. foi desespero"},
        {"vc ouviu o rádio?", "desliguei. não aguentei"},
        {"se eu cair, fala de mim", "cala a boca, ninguém vai cair"}};
}
