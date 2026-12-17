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
        int w = width, h = height;
        scale = controls.fit(width, height);
        width = Math.round(width / scale);
        height = Math.round(height / scale);
        super.initGui();
        width = w;
        height = h;
        controls.init(fontRenderer);
    }

    // Report the rendered extent to inventory sidebars. The native container
    // keeps 256 logical pixels even for a two-panel table.
    @Override
    public int getGuiLeft() {
        return Math.round(guiLeft * scale) - Math.round((tableID == 2 ? 128 : 0) * scale);
    }

    @Override
    public int getXSize() {
        return Math.round((tableID == 2 ? 512 : 256) * scale);
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        int x = controls.toBoard(mouseX);
        int y = controls.toBoard(mouseY);
        GlStateManager.pushMatrix();
        GlStateManager.scale(scale, scale, 1);
        try {
            // The native Split button also checks whether the machine is free.
            CONTAINER.inventory.bet_storage = logic().turnstate == 2 ? 1 : 0;
            bet = controls.stake();
            playerToken = logic().turnstate == 0 ? -1 : controls.available();
            super.drawScreen(x, y, partialTicks);
        } finally {
            GlStateManager.popMatrix();
        }
    }

    @Override
    protected void drawGuiContainerForegroundLayer(int mouseX, int mouseY) {
        if (logic().turnstate >= 2) super.drawGuiContainerForegroundLayer2(mouseX, mouseY);
        controls.draw();
    }

    @Override
    protected boolean isCurrentPlayer() {
        return controls.activeSeat();
    }

    @Override
    protected void start() {
        controls.start();
    }

    @Override
    protected void collectBet() {
        // The server charges XP as part of the action.
    }

    @Override
    protected void action(int command) {
        controls.action(command);
    }

    @Override
    public void drawTexturedModalRect(int x, int y, int u, int v, int w, int h) {
        // Keep the native Finish sprite and use its blank companion for Restart.
        if (u == 156 && v == 22 && w == 78 && h == 22 && y == guiTop + 206) {
            super.drawTexturedModalRect(guiLeft + 46, y, u, v, w, h);
            if (controls.canReplay()) super.drawTexturedModalRect(guiLeft + 132, y, 0, 110, w, h);
            return;
        }
        super.drawTexturedModalRect(x, y, u, v, w, h);
    }

    @Override
    public void onGuiClosed() {
        controls.close();
        super.onGuiClosed();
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
    protected void mouseClicked(int x, int y, int button) throws java.io.IOException {
        x = controls.toBoard(x);
        y = controls.toBoard(y);
        if (!controls.consume(x - guiLeft, y - guiTop, button)) super.mouseClicked(x, y, button);
    }
}
