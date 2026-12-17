package com.mechgaming.wagerxp;

import mod.casinocraft.tileentities.TileEntityBoard;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraftforge.fml.common.network.IGuiHandler;

final class WagerGuiHandler implements IGuiHandler {
    @Override
    public Object getServerGuiElement(int id, EntityPlayer player, World world, int x, int y, int z) {
        if (!(player instanceof EntityPlayerMP) || player.isSpectator()) {
            return null;
        }
        TileEntityBoard board = Game.boardAt(world, new BlockPos(x, y, z));
        if (id == SetupMenu.ID && GamePolicy.restrict && board != null && board.isUsableByPlayer(player)) {
            return new SetupMenu(player.inventory, board);
        }
        Game game = board == null ? null : Game.forBoard(board);
        if (game == null || game.guiId != id || !WagerXP.tables.enabled(game) || !board.isUsableByPlayer(player)) {
            return null;
        }
        return WagerXP.tables.open(game, board, (EntityPlayerMP) player);
    }

    @Override
    public Object getClientGuiElement(int id, EntityPlayer player, World world, int x, int y, int z) {
        if (id == SetupMenu.ID) {
            TileEntityBoard board = Game.boardAt(world, new BlockPos(x, y, z));
            return board == null ? null : WagerXP.proxy.setup(new SetupMenu(player.inventory, board));
        }
        for (Game game : Game.values()) {
            if (game.guiId == id) {
                return WagerXP.proxy.createScreen(game, player, world, new BlockPos(x, y, z));
            }
        }
        return null;
    }
}
