package com.exemplo.incursao;

import net.minecraft.block.Block;
import net.minecraft.block.BlockRenderType;
import net.minecraft.block.BlockState;
import net.minecraft.block.piston.PistonBehavior;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemPlacementContext;
import net.minecraft.item.ItemStack;
import net.minecraft.state.StateManager;
import net.minecraft.state.property.IntProperty;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

/** Máquina 2x2x2: a parte 0 desenha o modelo, as outras 7 só ocupam o espaço. */
final class RepulsorBlock extends Block {
    // bit 0 = x, bit 1 = y, bit 2 = z
    private static final IntProperty PARTE = IntProperty.of("parte", 0, 7);

    RepulsorBlock() {
        super(Settings.create().strength(2f, 3600000f).nonOpaque().luminance(s -> 10)
                .pistonBehavior(PistonBehavior.BLOCK)); // à prova de explosão
    }

    private static BlockPos parte(BlockPos origem, int i) {
        return origem.add(i & 1, i >> 1 & 1, i >> 2);
    }

    @Override
    protected void appendProperties(StateManager.Builder<Block, BlockState> builder) {
        builder.add(PARTE);
    }

    @Override
    public BlockRenderType getRenderType(BlockState state) {
        return state.get(PARTE) == 0 ? BlockRenderType.MODEL : BlockRenderType.INVISIBLE;
    }

    @Override
    public BlockState getPlacementState(ItemPlacementContext ctx) {
        World w = ctx.getWorld();
        if (w.getRegistryKey() != World.OVERWORLD && w.getRegistryKey() != Missao.OUTRA) return null;
        for (int i = 0; i < 8; i++) {
            BlockPos q = parte(ctx.getBlockPos(), i);
            if (w.isOutOfHeightLimit(q) || !w.getBlockState(q).canReplace(ctx)) return null;
        }
        return getDefaultState();
    }

    @Override
    public void onPlaced(World w, BlockPos pos, BlockState state, LivingEntity quem, ItemStack item) {
        if (w.isClient) return;
        for (int i = 1; i < 8; i++) w.setBlockState(parte(pos, i), state.with(PARTE, i));
        Paz.plantado(w, pos);
    }

    @Override
    public void onStateReplaced(BlockState state, World w, BlockPos pos, BlockState novo, boolean movido) {
        if (!w.isClient && !novo.isOf(this)) {
            int p = state.get(PARTE);
            BlockPos origem = pos.add(-(p & 1), -(p >> 1 & 1), -(p >> 2));
            Paz.removido(w, origem);
            for (int i = 0; i < 8; i++)
                if (w.getBlockState(parte(origem, i)).isOf(this)) w.removeBlock(parte(origem, i), false);
        }
        super.onStateReplaced(state, w, pos, novo, movido);
    }

    @Override
    public ActionResult onUse(BlockState state, World w, BlockPos pos, PlayerEntity p, Hand hand, BlockHitResult hit) {
        if (!w.isClient) Paz.ativar(w.getServer(), p);
        return ActionResult.SUCCESS;
    }
}
