package com.mechgaming.wagerxp.client;

import com.mechgaming.wagerxp.CommonProxy;
import com.mechgaming.wagerxp.Game;
import com.mechgaming.wagerxp.WagerNetwork;
import mod.casinocraft.tileentities.TileEntityBoard;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiChat;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraftforge.client.event.GuiScreenEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

public final class ClientProxy extends CommonProxy {
    @Override
    public void registerClient() {
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(new ClientGames());
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(this);
    }

    @Override
    public void panel(net.minecraft.nbt.NBTTagCompound data) {
        Minecraft.getMinecraft().addScheduledTask(() -> {
            if (data.hasKey("policy")) ClientGames.apply(data.getInteger("policy"));
            else if (data.hasKey("matchTitle")) announce(data.getString("matchTitle"));
            else BracketScreen.receive(data);
        });
    }

    private String announcement;
    private int titleStart;
    private int titlePlayer;

    // Minecraft draws HUD titles before GUI screens. Mirror the same timed announcement
    // over a menu without restarting the HUD timer when the player closes it.
    @SubscribeEvent
    public void titleOverMenu(GuiScreenEvent.DrawScreenEvent.Post event) {
        Minecraft mc = Minecraft.getMinecraft();
        // Chat leaves the native HUD unobstructed.
        if (announcement == null || event.getGui() instanceof GuiChat) return;
        int age = mc.ingameGUI.getUpdateCounter() - titleStart;
        if (mc.player == null || titlePlayer != mc.player.getEntityId() || age < 0 || age >= 70) {
            announcement = null;
            return;
        }
        int alpha = (int) (255 * Math.min(1f, Math.min(age / 8f, (70 - age) / 12f)));
        if (alpha < 5) return;
        int width = event.getGui().width;
        int size = Math.max(1, mc.fontRenderer.getStringWidth(announcement));
        float factor = Math.min(3f, (width - 24f) / size);
        GlStateManager.pushMatrix();
        GlStateManager.translate(width / 2f, event.getGui().height * .34f, 400);
        GlStateManager.scale(factor, factor, 1);
        GlStateManager.disableDepth();
        Gui.drawRect(-size / 2 - 3, -3, size / 2 + 4, 12, (alpha * 3 / 4) << 24);
        mc.fontRenderer.drawStringWithShadow(announcement, -size / 2f, 0, (alpha << 24) | 0xffffff);
        GlStateManager.color(1, 1, 1, 1);
        GlStateManager.enableDepth();
        GlStateManager.popMatrix();
    }

    private void announce(String match) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.player == null) return;
        announcement = match;
        titlePlayer = mc.player.getEntityId();
        titleStart = mc.ingameGUI.getUpdateCounter();
        // Native titles are fixed at 4x and subtitles at 2x. Pick the line on the
        // recipient's client so GUI scale and resource pack font widths are respected.
        int width = new ScaledResolution(mc).getScaledWidth() - 12;
        boolean compact = 4 * mc.fontRenderer.getStringWidth(match) > width;
        mc.ingameGUI.displayTitle(null, null, 8, 50, 12);
        mc.ingameGUI.displayTitle(null, compact ? match : "", -1, -1, -1);
        mc.ingameGUI.displayTitle(compact ? "" : match, null, -1, -1, -1);
    }

    @Override
    public Object setup(com.mechgaming.wagerxp.SetupMenu menu) {
        return new SetupScreen(menu);
    }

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
