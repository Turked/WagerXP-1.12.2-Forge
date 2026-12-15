package com.mechgaming.wagerxp;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

public class CommonProxy {
    public Object createScreen(Game game, EntityPlayer player, World world, BlockPos pos) {
        return null;
    }

    public void receiveState(WagerNetwork.State state) {
    }
}
