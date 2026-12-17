package com.mechgaming.wagerxp;

import mod.casinocraft.CasinoKeeper;
import mod.casinocraft.tileentities.TileEntityBoard;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.inventory.Container;
import net.minecraft.inventory.Slot;
import net.minecraft.item.ItemStack;

/** XP-only setup. Token storage is never exposed to clicks or shift transfers. */
public final class SetupMenu extends Container {
    static final int ID = 3;
    private final TileEntityBoard board;

    public SetupMenu(InventoryPlayer player, TileEntityBoard board) {
        this.board = board;
        addSlotToContainer(new Slot(board, 0, 8, 9));
        addSlotToContainer(new Slot(board, 1, 152, 9) {
            @Override
            public boolean isItemValid(ItemStack stack) {
                int mask = board.getWorld().isRemote ? GamePolicy.clientMask : GamePolicy.serverMask();
                return board.tableID != 3 && ((stack.getItem() == CasinoKeeper.MODULE_MINO_RED && (mask & 1) != 0)
                        || (stack.getItem() == CasinoKeeper.MODULE_CARD_BLACK && (mask & 4) != 0));
            }
        });
        for (int i = 0; i < 27; i++) {
            addSlotToContainer(new Slot(player, i + 9, 8 + 18 * (i % 9), 32 + 18 * (i / 9)));
        }
        for (int i = 0; i < 9; i++) addSlotToContainer(new Slot(player, i, 8 + 18 * i, 90));
    }

    public boolean fixedGame() {
        return board.tableID == 3 && board.getStackInSlot(1).isEmpty();
    }

    @Override
    public boolean canInteractWith(EntityPlayer player) {
        return !player.isSpectator() && board.isUsableByPlayer(player);
    }

    @Override
    public ItemStack transferStackInSlot(EntityPlayer player, int index) {
        Slot slot = getSlot(index);
        if (!slot.getHasStack()) return ItemStack.EMPTY;
        ItemStack stack = slot.getStack();
        ItemStack original = stack.copy();
        if (index < 2) {
            if (!mergeItemStack(stack, 2, inventorySlots.size(), true)) return ItemStack.EMPTY;
        } else {
            int target = getSlot(1).isItemValid(stack) ? 1 : 0;
            if (!mergeItemStack(stack, target, target + 1, false)) return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) slot.putStack(ItemStack.EMPTY);
        else slot.onSlotChanged();
        slot.onTake(player, stack);
        return original;
    }

    @Override
    public void onContainerClosed(EntityPlayer player) {
        super.onContainerClosed(player);
        if (!player.world.isRemote && board.isUsableByPlayer(player)) {
            board.changeLogic();
            board.markDirty();
            net.minecraft.block.state.IBlockState state = player.world.getBlockState(board.getPos());
            player.world.notifyBlockUpdate(board.getPos(), state, state, 2);
        }
    }
}
