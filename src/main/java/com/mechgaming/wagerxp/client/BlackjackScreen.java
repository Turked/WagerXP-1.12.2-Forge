package com.mechgaming.wagerxp.client;

import com.mechgaming.wagerxp.Game;
import mod.casinocraft.gui.card.GuiCardBlack;
import mod.casinocraft.tileentities.TileEntityBoard;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

final class BlackjackScreen extends GuiCardBlack implements WagerScreen {
    private final WagerControls controls;
    private float scale;

    BlackjackScreen(InventoryPlayer player, TileEntityBoard view, BlockPos pos, World world) {
        super(player, view, pos, world);
        controls = new WagerControls(Game.BLACKJACK, view.LOGIC, this);
    }

    @Override
    public WagerControls wagerControls() {
        return controls;
    }

    @Override
    public void initGui() {
        scale = controls.fit(width, height);
        width = Math.round(width / scale);
        height = Math.round(height / scale);
        super.initGui();
        controls.init(fontRenderer, guiLeft, guiTop);
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        int x = controls.toBoard(mouseX);
        int y = controls.toBoard(mouseY);
        GlStateManager.pushMatrix();
        GlStateManager.scale(scale, scale, 1);
        try {
            super.drawScreen(x, y, partialTicks);
            controls.draw(x, y);
        } finally {
            GlStateManager.popMatrix();
        }
    }

    @Override
    protected void drawGuiContainerForegroundLayer(int mouseX, int mouseY) {
        if (logic().turnstate >= 2) {
            super.drawGuiContainerForegroundLayer2(mouseX, mouseY);
        }
    }

    @Override
    protected void drawGuiContainerBackgroundLayer3(float partialTicks, int mouseX, int mouseY) {
    }

    @Override
    protected boolean isCurrentPlayer() {
        // The wager controls draw the appropriate actions for each server-assigned seat.
        return true;
    }

    @Override
    public void updateScreen() {
        super.updateScreen();
        controls.tick();
    }

    @Override
    protected void keyTyped(char typed, int key) {
        controls.key(typed, key);
    }

    @Override
    protected void mouseClicked(int x, int y, int button) {
        controls.click(x, y, button);
    }
}
