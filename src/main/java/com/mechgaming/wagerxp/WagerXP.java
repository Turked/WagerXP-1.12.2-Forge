package com.mechgaming.wagerxp;

import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.SidedProxy;
import net.minecraftforge.fml.common.event.FMLInitializationEvent;
import net.minecraftforge.fml.common.event.FMLPreInitializationEvent;
import net.minecraftforge.fml.common.event.FMLServerStoppingEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.network.NetworkRegistry;
import org.apache.logging.log4j.Logger;

@Mod(modid = WagerXP.ID, name = "WagerXP", version = "1.0", acceptedMinecraftVersions = "[1.12.2]",
        dependencies = "required-after:forge@[14.23.5.2768,);required-after:casinocraft@[v11]")
public final class WagerXP {
    public static final String ID = "wagerxp";

    @Mod.Instance(ID)
    public static WagerXP instance;

    @SidedProxy(clientSide = "com.mechgaming.wagerxp.client.ClientProxy",
            serverSide = "com.mechgaming.wagerxp.CommonProxy")
    public static CommonProxy proxy;

    static Logger log;
    static WagerTables tables;

    @Mod.EventHandler
    public void preInit(FMLPreInitializationEvent event) {
        log = event.getModLog();
        tables = new WagerTables(Game.loadWhitelist(event.getSuggestedConfigurationFile()));
        WagerNetwork.register();
        MinecraftForge.EVENT_BUS.register(new GamePolicy());
    }

    @Mod.EventHandler
    public void init(FMLInitializationEvent event) {
        NetworkRegistry.INSTANCE.registerGuiHandler(instance, new WagerGuiHandler());
        MinecraftForge.EVENT_BUS.register(tables);
        GamePolicy.guardChannel();
        proxy.registerClient();
        MinecraftForge.EVENT_BUS.register(Brackets.INSTANCE);
    }

    @Mod.EventHandler
    public void start(net.minecraftforge.fml.common.event.FMLServerStartingEvent event) {
        Brackets.INSTANCE.start(event.getServer());
        event.registerServerCommand(new BracketCommand());
    }

    @Mod.EventHandler
    public void stop(FMLServerStoppingEvent event) {
        tables.finishAll();
        Brackets.INSTANCE.stop();
    }
}
