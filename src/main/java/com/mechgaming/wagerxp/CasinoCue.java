package com.mechgaming.wagerxp;

import java.util.Locale;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.SoundEvent;
import net.minecraftforge.event.RegistryEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

@Mod.EventBusSubscriber(modid = WagerXP.ID)
public enum CasinoCue {
    DEAL, PLACE, REVEAL, WAGER, REELS("tick"), STOP("lock"), ROLL, BOUNCE, LAND("result"), WHEEL, JACKPOT;

    public final SoundEvent sound;

    CasinoCue() {
        this(null);
    }

    // Preserve registry IDs in existing Forge worlds when changing the recordings.
    CasinoCue(String oldId) {
        ResourceLocation key = new ResourceLocation(WagerXP.ID, name().toLowerCase(Locale.ROOT));
        sound = new SoundEvent(key).setRegistryName(oldId == null ? key : new ResourceLocation(WagerXP.ID, oldId));
    }

    @SubscribeEvent
    public static void register(RegistryEvent.Register<SoundEvent> event) {
        for (CasinoCue cue : values()) event.getRegistry().register(cue.sound);
    }
}
