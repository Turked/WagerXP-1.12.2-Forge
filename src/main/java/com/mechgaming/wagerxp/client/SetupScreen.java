package com.mechgaming.wagerxp.client;

import com.mechgaming.wagerxp.SetupMenu;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.util.ResourceLocation;

final class SetupScreen extends GuiContainer {
    private static final ResourceLocation INVENTORY = new ResourceLocation("casinocraft", "textures/gui/inventory.png");
    private final SetupMenu menu;

    SetupScreen(SetupMenu menu) {
        super(menu);
        this.menu = menu;
        ySize = 114;
    }

    @Override
    public void drawScreen(int x, int y, float partialTicks) {
        drawDefaultBackground();
        super.drawScreen(x, y, partialTicks);
        renderHoveredToolTip(x, y);
    }

    @Override
    protected void drawGuiContainerBackgroundLayer(float partialTicks, int x, int y) {
        GlStateManager.color(1, 1, 1, 1);
        mc.getTextureManager().bindTexture(INVENTORY);
        // Only sample the rim, plain panel, socket and player inventory.
        drawTexturedModalRect(guiLeft, guiTop, 0, 0, xSize, 10);
        drawTexturedModalRect(guiLeft, guiTop + 10, 0, 35, xSize, 20);
        drawTexturedModalRect(guiLeft, guiTop + 30, 0, 82, xSize, 84);
        drawTexturedModalRect(guiLeft + 7, guiTop + 8, 7, 61, 18, 18);
        if (!menu.fixedGame()) drawTexturedModalRect(guiLeft + 151, guiTop + 8, 151, 61, 18, 18);
    }

    @Override
    protected void drawGuiContainerForegroundLayer(int x, int y) {
        fontRenderer.drawString("Key", 30, 13, 0x404040);
        String game = menu.fixedGame() ? "Game: Slots" : "Game";
        fontRenderer.drawString(game, (menu.fixedGame() ? 168 : 146) - fontRenderer.getStringWidth(game), 13, 0x404040);
    }
}
