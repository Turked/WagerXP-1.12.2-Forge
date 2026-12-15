package com.mechgaming.wagerxp;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.inventory.ClickType;
import net.minecraft.inventory.Container;
import net.minecraft.item.ItemStack;

final class WagerMenu extends Container {
    final WagerTables.Table table;
    final EntityPlayerMP owner;
    final long token;
    long sequence;
    int error;
    WagerRound.Seat lastResult;

    WagerMenu(WagerTables.Table table, EntityPlayerMP owner, long token) {
        this.table = table;
        this.owner = owner;
        this.token = token;
    }

    @Override
    public boolean canInteractWith(EntityPlayer player) {
        return player == owner && player.isEntityAlive() && !player.isSpectator()
                && player.world == table.board.getWorld() && table.valid() && table.board.isUsableByPlayer(player);
    }

    @Override
    public ItemStack slotClick(int slot, int button, ClickType click, EntityPlayer player) {
        return ItemStack.EMPTY;
    }

    boolean acceptRequest(EntityPlayerMP player, int window, long menuToken, long nextSequence) {
        if (player.openContainer != this || window != windowId || menuToken != token
                || nextSequence <= sequence || !canInteractWith(player)) {
            return false;
        }
        sequence = nextSequence;
        return true;
    }

    @Override
    public void onContainerClosed(EntityPlayer player) {
        super.onContainerClosed(player);
        table.viewers.remove(this);
    }
}
