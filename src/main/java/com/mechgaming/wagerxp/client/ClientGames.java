package com.mechgaming.wagerxp.client;

import com.mechgaming.wagerxp.GamePolicy;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.inventory.GuiContainerCreative;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.crafting.IRecipe;
import net.minecraftforge.client.event.GuiScreenEvent;
import net.minecraftforge.fml.common.Loader;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.network.FMLNetworkEvent;
import net.minecraftforge.fml.common.registry.ForgeRegistries;
import org.apache.logging.log4j.LogManager;

public final class ClientGames {
    private static Object lastRegistry;
    private static int applied = -1;

    static void apply(int mask) {
        GamePolicy.clientMask = mask;
        if (!Loader.isModLoaded("jei")) return;
        // Optional runtime API only. A server switch can replace JEI's registry.
        try {
            Object registry = Class.forName("mezz.jei.Internal").getMethod("getIngredientRegistry").invoke(null);
            if (registry == null) return;
            if (lastRegistry != registry) applied = 0;
            if (applied == mask) return;
            List<ItemStack> remove = new ArrayList<>(), restore = new ArrayList<>();
            for (Item item : ForgeRegistries.ITEMS) {
                boolean hide = GamePolicy.hidden(item.getRegistryName(), mask);
                if (hide != GamePolicy.hidden(item.getRegistryName(), applied)) {
                    (hide ? remove : restore).add(new ItemStack(item));
                }
            }
            update(registry, "removeIngredientsAtRuntime", remove);
            update(registry, "addIngredientsAtRuntime", restore);
            // Hide the crafting page too, including lookups via a shared ingredient.
            updateRecipes(applied, mask);
            lastRegistry = registry;
            applied = mask;
        } catch (ReflectiveOperationException | RuntimeException failure) {
            LogManager.getLogger("wagerxp").warn("Ingredient visibility update failed", failure);
        }
    }

    private static void updateRecipes(int before, int after) throws ReflectiveOperationException {
        Object runtime = Class.forName("mezz.jei.Internal").getMethod("getRuntime").invoke(null);
        if (runtime == null) return;
        Object registry = Class.forName("mezz.jei.api.IJeiRuntime").getMethod("getRecipeRegistry").invoke(runtime);
        Class<?> api = Class.forName("mezz.jei.api.IRecipeRegistry");
        Class<?> type = Class.forName("mezz.jei.api.recipe.IRecipeWrapper");
        Method lookup = api.getMethod("getRecipeWrapper", Object.class, String.class);
        Method hide = api.getMethod("hideRecipe", type, String.class);
        Method show = api.getMethod("unhideRecipe", type, String.class);
        for (IRecipe recipe : ForgeRegistries.RECIPES) {
            boolean excluded = GamePolicy.hidden(recipe.getRegistryName(), after);
            if (excluded == GamePolicy.hidden(recipe.getRegistryName(), before)) continue;
            Object wrapper = lookup.invoke(registry, recipe, "minecraft.crafting");
            if (wrapper != null) (excluded ? hide : show).invoke(registry, wrapper, "minecraft.crafting");
        }
    }

    private static void update(Object registry, String name, List<ItemStack> stacks) throws ReflectiveOperationException {
        if (stacks.isEmpty()) return;
        Method method = Class.forName("mezz.jei.api.ingredients.IIngredientRegistry")
                .getMethod(name, Class.class, Collection.class);
        method.invoke(registry, ItemStack.class, stacks);
    }

    @SubscribeEvent
    public void disconnect(FMLNetworkEvent.ClientDisconnectionFromServerEvent event) {
        // JEI can reuse its registry across servers. Restore precisely what this
        // connection hid, even when the next server has no exclusions.
        Minecraft.getMinecraft().addScheduledTask(() -> apply(0));
    }

    @SubscribeEvent
    public void waitForSnapshot(GuiScreenEvent.DrawScreenEvent.Pre event) {
        if (event.getGui() instanceof WagerScreen && !((WagerScreen) event.getGui()).wagerControls().ready()) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public void creative(GuiScreenEvent.DrawScreenEvent.Pre event) {
        if (!(event.getGui() instanceof GuiContainerCreative)) return;
        GuiContainerCreative screen = (GuiContainerCreative) event.getGui();
        GuiContainerCreative.ContainerCreative items = (GuiContainerCreative.ContainerCreative) screen.inventorySlots;
        if (items.itemList.removeIf(stack -> GamePolicy.hidden(stack.getItem().getRegistryName(), GamePolicy.clientMask))) {
            items.scrollTo(0);
        }
    }
}
