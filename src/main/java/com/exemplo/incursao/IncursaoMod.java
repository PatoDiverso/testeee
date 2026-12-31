package com.exemplo.incursao;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.gamerule.v1.GameRuleFactory;
import net.fabricmc.fabric.api.gamerule.v1.GameRuleRegistry;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.world.GameRules;

import static net.minecraft.server.command.CommandManager.argument;
import static net.minecraft.server.command.CommandManager.literal;

public class IncursaoMod implements ModInitializer {
    public static final Identifier SYNC = new Identifier("incursao", "sync");

    public static final Identifier FEIXE = new Identifier("incursao", "feixe");

    public static final GameRules.Key<GameRules.BooleanRule> DESTRUIR = GameRuleRegistry.register(
            "incursaoDestroiMundo", GameRules.Category.MISC, GameRuleFactory.createBooleanRule(true));
    public static final GameRules.Key<GameRules.BooleanRule> ALEATORIA = GameRuleRegistry.register(
            "incursaoAleatoria", GameRules.Category.MISC, GameRuleFactory.createBooleanRule(false));

    public static final net.minecraft.item.Item BOMBA =
            new net.minecraft.item.Item(new net.minecraft.item.Item.Settings().maxCount(1));

    public static final net.minecraft.item.Item CONTROLE_BOMBA =
            new net.minecraft.item.Item(new net.minecraft.item.Item.Settings().maxCount(1));

    public static final net.minecraft.item.Item NAVE =
            new net.minecraft.item.Item(new net.minecraft.item.Item.Settings().maxCount(1));

    @Override
    public void onInitialize() {
        net.minecraft.registry.Registry.register(net.minecraft.registry.Registries.ITEM,
                new Identifier("incursao", "bomba"), BOMBA);
        net.minecraft.registry.Registry.register(net.minecraft.registry.Registries.ITEM,
                new Identifier("incursao", "controle_bomba"), CONTROLE_BOMBA);
        net.minecraft.registry.Registry.register(net.minecraft.registry.Registries.ITEM,
                new Identifier("incursao", "nave"), NAVE);
        Aneis.registrar();
        AneisPoderes.registrar();
        MagnetoPoderes.registrar();
        Teia.registrar();
        AranhaPoderes.registrar();
        DoomPoderes.registrar();
        Battleworld.registrar();
        Invasor.registrar();
        NaveVoadora.registrar();
        Viagem.registrar();
        Missao.registrar();
        Paz.registrar();
        Multiverso.registrar();
        ServerTickEvents.END_SERVER_TICK.register(Incursao::tick);
        Salvar.registrar(); // salva em vez de apagar ao sair
        Ruina.registrar();
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            Melancolia.esquecer();
            NaveVoadora.esquecer();
            Poderes.esquecer();
            Teia.esquecer();
        });

        CommandRegistrationCallback.EVENT.register((dispatcher, registry, env) -> dispatcher.register(
            literal("incursao").requires(s -> s.hasPermissionLevel(2))
                .then(literal("iniciar")
                    .executes(c -> iniciar(c.getSource(), 1800, 2))
                    .then(argument("segundos", IntegerArgumentType.integer(30, 3600))
                        .executes(c -> iniciar(c.getSource(), IntegerArgumentType.getInteger(c, "segundos"), 2))
                        .then(argument("terras", IntegerArgumentType.integer(2, Incursao.MAX_TERRAS))
                            .executes(c -> iniciar(c.getSource(), IntegerArgumentType.getInteger(c, "segundos"),
                                    IntegerArgumentType.getInteger(c, "terras"))))))
                .then(literal("parar").executes(c -> {
                    Incursao.encerrar(c.getSource().getServer());
                    Missao.resgatar(c.getSource().getServer());
                    Incursao.restaurar(c.getSource().getServer());
                    c.getSource().sendFeedback(() -> Text.literal("Incursão cancelada."), true);
                    return 1;
                }))));
    }

    private static int iniciar(ServerCommandSource source, int segundos, int terras) {
        if (Incursao.iniciar(source.getServer(), segundos, terras)) return 1;
        source.sendError(Text.literal("Há uma incursão ativa, ou não há jogadores no Overworld."));
        return 0;
    }
}
