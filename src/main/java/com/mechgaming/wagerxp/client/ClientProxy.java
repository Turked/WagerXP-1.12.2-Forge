package com.mechgaming.wagerxp.client;

import com.mechgaming.wagerxp.CommonProxy;
import com.mechgaming.wagerxp.Game;
import com.mechgaming.wagerxp.WagerNetwork;
import mod.casinocraft.tileentities.TileEntityBoard;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

public final class ClientProxy extends CommonProxy {
    @Override
    public Object createScreen(Game game, EntityPlayer player, World world, BlockPos pos) {
        TileEntity tile = world.getTileEntity(pos);
        if (!(tile instanceof TileEntityBoard)) {
            return null;
        }
        TileEntityBoard board = (TileEntityBoard) tile;
        // This tile belongs only to the screen. The normal tile and its item logic keep their own state.
        TileEntityBoard view = new TileEntityBoard(board.color, board.tableID);
        view.inventory.set(1, board.getStackInSlot(1).copy());
        view.LOGIC = game.createLogic(board.tableID);
        switch (game) {
            case ROULETTE: return new RouletteScreen(player.inventory, view, pos, world);
            case SLOTS: return new SlotsScreen(player.inventory, view, pos, world);
            case BLACKJACK: return new BlackjackScreen(player.inventory, view, pos, world);
            default: throw new AssertionError(game);
        }
    }

    @Override
    public void receiveState(WagerNetwork.State state) {
        Minecraft minecraft = Minecraft.getMinecraft();
        minecraft.addScheduledTask(() -> {
            GuiScreen screen = minecraft.currentScreen;
            if (screen instanceof WagerScreen) {
                ((WagerScreen) screen).wagerControls().accept(state);
            }
        });
    }
}
