package com.mechgaming.wagerxp;

import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import java.util.ArrayList;
import mod.casinocraft.blocks.BlockArcade;
import mod.casinocraft.blocks.BlockDice;
import mod.casinocraft.blocks.BlockCardTableBase;
import mod.casinocraft.blocks.BlockCardTableWide;
import mod.casinocraft.blocks.BlockSlotMachine;
import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.inventory.InventoryCrafting;
import net.minecraft.item.ItemStack;
import net.minecraft.item.crafting.Ingredient;
import net.minecraft.util.NonNullList;
import net.minecraftforge.fml.common.FMLCommonHandler;
import net.minecraft.item.crafting.IRecipe;
import net.minecraft.item.crafting.ShapedRecipes;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.EnumActionResult;
import net.minecraft.util.ResourceLocation;
import net.minecraft.world.World;
import net.minecraftforge.event.RegistryEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.PlayerEvent;
import net.minecraftforge.fml.common.network.FMLEmbeddedChannel;
import net.minecraftforge.fml.common.network.NetworkRegistry;
import net.minecraftforge.fml.common.network.simpleimpl.SimpleIndexedCodec;
import net.minecraftforge.fml.relauncher.Side;


public final class GamePolicy {
    static boolean restrict;
    private static final int STRICT = 8;
    public static int clientMask;

    public static int serverMask() {
        int mask = restrict ? STRICT : 0;
        for (Game game : Game.values()) if (WagerXP.tables.enabled(game)) mask |= 1 << game.guiId;
        return mask;
    }

    public static boolean hidden(ResourceLocation id, int mask) {
        if ((mask & STRICT) == 0 || id == null || !"casinocraft".equals(id.getResourceDomain())) return false;
        String path = id.getResourcePath();
        if (path.startsWith("arcade_slot_")) return (mask & 2) == 0;
        if (path.startsWith("cardtable_")) return (mask & 5) == 0;
        if (path.equals("module_mino_red")) return (mask & 1) == 0;
        if (path.equals("module_card_black")) return (mask & 4) == 0;
        return path.startsWith("arcade_base_") || path.startsWith("module_") || path.startsWith("dice_basic_");
    }

    @SubscribeEvent
    public void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.player instanceof EntityPlayerMP) {
            NBTTagCompound data = new NBTTagCompound();
            data.setInteger("policy", serverMask());
            WagerNetwork.panel((EntityPlayerMP) event.player, data);
        }
    }

    // The first update packet can precede the board's first tick. Initialize
    // its grid before Forge copies dummy logic into the slot-machine packet.
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void placed(net.minecraftforge.event.world.BlockEvent.EntityPlaceEvent event) {
        if (event.getPlacedBlock().getBlock() instanceof BlockSlotMachine) {
            mod.casinocraft.tileentities.TileEntityBoard board = Game.clickedBoard(event.getWorld(), event.getPos());
            if (board != null) board.changeLogic();
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void interact(PlayerInteractEvent.RightClickBlock event) {
        int mask = event.getWorld().isRemote ? clientMask : serverMask();
        if ((mask & STRICT) == 0) return;
        Block block = event.getWorld().getBlockState(event.getPos()).getBlock();
        if (block instanceof BlockArcade || block instanceof BlockDice
                || (block instanceof BlockSlotMachine && (mask & 2) == 0)
                || ((block instanceof BlockCardTableBase || block instanceof BlockCardTableWide) && (mask & 5) == 0)
                || hidden(event.getItemStack().getItem().getRegistryName(), mask)) {
            event.setCancellationResult(EnumActionResult.FAIL);
            event.setCanceled(true);
        }
    }

    // In XP-only mode setup uses vanilla container clicks. No legacy
    // token, reset or client-supplied inventory messages are needed.
    static void guardChannel() {
        if (!restrict) return;
        FMLEmbeddedChannel channel = NetworkRegistry.INSTANCE.getChannel("casinocraft", Side.SERVER);
        channel.pipeline().addAfter(channel.findChannelHandlerNameForType(SimpleIndexedCodec.class),
                "wagerxp_policy", new ChannelInboundHandlerAdapter() {
            @Override
            public void channelRead(ChannelHandlerContext ctx, Object message) {
                io.netty.util.ReferenceCountUtil.release(message);
            }
        });
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void recipes(RegistryEvent.Register<IRecipe> event) {
        for (IRecipe recipe : new ArrayList<>(event.getRegistry().getValuesCollection())) {
            ResourceLocation output = recipe.getRecipeOutput().getItem().getRegistryName();
            if (hidden(output, STRICT) && recipe instanceof ShapedRecipes) {
                event.getRegistry().register(new MachineRecipe((ShapedRecipes) recipe, output));
            }
        }
    }

    // Replace the original craft with an inert recipe when excluded. Keep its
    // registry ID because advancement rewards reference these IDs in groups,
    // including both disabled and allowed games in a single reward.
    private static final class MachineRecipe extends ShapedRecipes {
        private final ResourceLocation output;

        MachineRecipe(ShapedRecipes recipe, ResourceLocation output) {
            // JEI 4 discovers shaped crafts by their vanilla class. Keep the
            // original pattern, group and ingredients available during indexing.
            super(recipe.getGroup(), recipe.getRecipeWidth(), recipe.getRecipeHeight(),
                    recipe.getIngredients(), recipe.getRecipeOutput());
            setRegistryName(recipe.getRegistryName());
            this.output = output;
        }

        private boolean disabled() {
            return hidden(output, FMLCommonHandler.instance().getEffectiveSide().isServer() ? serverMask() : clientMask);
        }

        @Override
        public boolean matches(InventoryCrafting inv, World world) {
            return !hidden(output, world.isRemote ? clientMask : serverMask()) && super.matches(inv, world);
        }

        @Override
        public ItemStack getCraftingResult(InventoryCrafting inv) {
            return disabled() ? ItemStack.EMPTY : super.getCraftingResult(inv);
        }

        @Override
        public ItemStack getRecipeOutput() {
            return disabled() ? ItemStack.EMPTY : super.getRecipeOutput();
        }

        @Override
        public NonNullList<Ingredient> getIngredients() {
            return disabled() ? NonNullList.create() : super.getIngredients();
        }

        @Override public boolean canFit(int w, int h) { return !disabled() && super.canFit(w, h); }
        @Override public boolean isDynamic() { return disabled() || super.isDynamic(); }
    }
}
