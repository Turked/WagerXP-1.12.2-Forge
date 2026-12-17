package com.mechgaming.wagerxp.client;

import com.mechgaming.wagerxp.Game;
import mod.casinocraft.gui.other.GuiSlotGame;
import mod.casinocraft.tileentities.TileEntityBoard;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

final class SlotsScreen extends GuiSlotGame implements WagerScreen {
    private final WagerControls controls;
    private float scale;

    SlotsScreen(InventoryPlayer player, TileEntityBoard view, BlockPos pos, World world) {
        super(player, view, pos, world);
        controls = new WagerControls(Game.SLOTS, view.LOGIC, this);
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
        return Math.round(guiLeft * scale);
    }

    @Override
    public int getXSize() {
        return Math.round(256 * scale);
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        int x = controls.toBoard(mouseX);
        int y = controls.toBoard(mouseY);
        GlStateManager.pushMatrix();
        GlStateManager.scale(scale, scale, 1);
        try {
            bet = controls.stake();
            playerToken = logic().turnstate == 0 ? -1 : controls.available();
            super.drawScreen(x, y, partialTicks);
        } finally {
            GlStateManager.popMatrix();
        }
    }

    @Override
    protected void drawGuiContainerBackgroundLayer(float partial, int mouseX, int mouseY) {
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
        super.drawGuiContainerBackgroundLayer(partial, mouseX, mouseY);
        // The original cabinet includes two unused metal panels masked by alpha.
        // Reveal them in place for the stake field and result.
        mc.getTextureManager().bindTexture(mod.casinocraft.CasinoKeeper.TEXTURE_SLOTMACHINE);
        GlStateManager.disableBlend();
        GlStateManager.disableAlpha();
        drawTexturedModalRect(guiLeft, guiTop, 0, 0, 256, 21);
        drawTexturedModalRect(guiLeft, guiTop + 203, 0, 203, 123, 20);
        GlStateManager.enableAlpha();
    }

    @Override
    protected void drawGuiContainerForegroundLayer(int mouseX, int mouseY) {
        controls.draw();
    }

    @Override
    protected boolean isCurrentPlayer() {
        return controls.activeSeat();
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
