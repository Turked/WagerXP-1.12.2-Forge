package com.mechgaming.wagerxp;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

public class CommonProxy {
    public void registerClient() {}

    public void panel(net.minecraft.nbt.NBTTagCompound data) {}

    public Object setup(SetupMenu menu) { return null; }

    public Object createScreen(Game game, EntityPlayer player, World world, BlockPos pos) {
        return null;
    }

    public void receiveState(WagerNetwork.State state) {
    }
}
