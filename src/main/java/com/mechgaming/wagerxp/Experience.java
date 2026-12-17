package com.mechgaming.wagerxp;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.play.server.SPacketSetExperience;
import net.minecraft.server.MinecraftServer;
import net.minecraftforge.event.ForgeEventFactory;

final class Experience {
    private static final String CHECKPOINT = "WagerXPCheckpoint";

    static final String RECEIPT = "WagerXPReceipt";

    static long receipt(EntityPlayer player) {
        return checkpoints(player).getLong(RECEIPT);
    }

    static boolean transfer(EntityPlayerMP player, long id, int delta) {
        long old = receipt(player);
        if (old >= id) return true;
        long balance = (long) balance(player) + delta;
        if (balance < 0) return false;
        checkpoints(player).setLong(RECEIPT, id);
        if (setAndSave(player, (int) Math.min(balance, Integer.MAX_VALUE))) return true;
        checkpoints(player).setLong(RECEIPT, old);
        return false;
    }

    private Experience() {
    }

    static long levelStart(int level) {
        long l = level;
        if (level < 17) {
            return l * (l + 6);
        }
        if (level < 32) {
            return (5 * l * l - 81 * l + 720) / 2;
        }
        return (9 * l * l - 325 * l + 4440) / 2;
    }

    static int levelFor(int points) {
        int low = 0;
        int high = 22000;
        while (low < high) {
            int middle = (low + high + 1) / 2;
            if (levelStart(middle) <= points) {
                low = middle;
            } else {
                high = middle - 1;
            }
        }
        return low;
    }

    static int balance(EntityPlayer player) {
        return balance(player.experienceLevel, player.experience);
    }

    static int balance(int experienceLevel, float fraction) {
        int level = Math.max(experienceLevel, 0);
        if (level >= 22000) {
            return Integer.MAX_VALUE;
        }
        long start = levelStart(level);
        long cap = levelStart(level + 1) - start;
        int progress = Math.round(fraction * cap);
        return (int) Math.min(Integer.MAX_VALUE, start + Math.max(0, Math.min(cap - 1, progress)));
    }

    static float fraction(int points, int level) {
        long start = levelStart(level);
        return (float) (points - start) / (levelStart(level + 1) - start);
    }

    static int credit(int balance, int stake, int multiplier) {
        long prize = (long) stake * multiplier;
        return (int) Math.max(0, Math.min(prize, Integer.MAX_VALUE - (long) balance));
    }

    static int lastStake(EntityPlayer player, Game game) {
        return Math.max(1, checkpoints(player).getInteger("wagerxp.stake." + game.configName));
    }

    static boolean commitStake(EntityPlayerMP player, Game game, int stake, int remaining) {
        NBTTagCompound data = checkpoints(player);
        String key = "wagerxp.stake." + game.configName;
        int previous = data.getInteger(key);
        data.setInteger(key, stake);
        if (setAndSave(player, remaining)) return true;
        if (previous == 0) data.removeTag(key);
        else data.setInteger(key, previous);
        return false;
    }

    static boolean setAndSave(EntityPlayerMP player, int points) {
        Path file = playerFile(player);
        int oldLevel = player.experienceLevel;
        float oldFraction = player.experience;
        int oldTotal = player.experienceTotal;
        NBTTagCompound data = checkpoints(player);
        long lastCheckpoint = data.getLong(CHECKPOINT);

        player.experienceLevel = levelFor(points);
        player.experience = fraction(points, player.experienceLevel);
        player.experienceTotal = points;
        data.setLong(CHECKPOINT, lastCheckpoint + 1);

        Path temporary = null;
        try {
            // Commit the XP fields and checkpoint together in the vanilla player record.
            temporary = Files.createTempFile(file.getParent(), "wagerxp-", ".tmp");
            try (OutputStream stream = Files.newOutputStream(temporary)) {
                CompressedStreamTools.writeCompressed(player.writeToNBT(new NBTTagCompound()), stream);
            }
            try (FileChannel staged = FileChannel.open(temporary, StandardOpenOption.WRITE)) {
                staged.force(true);
            }
            Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException | RuntimeException e) {
            player.experienceLevel = oldLevel;
            player.experience = oldFraction;
            player.experienceTotal = oldTotal;
            data.setLong(CHECKPOINT, lastCheckpoint);
            if (temporary != null) {
                try {
                    Files.deleteIfExists(temporary);
                } catch (IOException cleanup) {
                    e.addSuppressed(cleanup);
                }
            }
            WagerXP.log.error("Could not commit XP for {}", player.getUniqueID(), e);
            return false;
        }
        try {
            ForgeEventFactory.firePlayerSavingEvent(player, file.getParent().toFile(), player.getCachedUniqueIdString());
        } catch (RuntimeException e) {
            WagerXP.log.error("Player save listener failed after committing XP for {}", player.getUniqueID(), e);
        }
        sync(player);
        return true;
    }

    static void recoverIntegratedHost(EntityPlayerMP player) {
        MinecraftServer server = player.getServer();
        if (server.isDedicatedServer() || !player.getName().equals(server.getServerOwner())) {
            return;
        }
        // Integrated worlds keep another copy of the host in level.dat. A forced exit
        // can leave that copy older than the player record committed by a wager.
        Path file = playerFile(player);
        if (!Files.isRegularFile(file)) {
            return;
        }
        try (InputStream stream = Files.newInputStream(file)) {
            NBTTagCompound saved = CompressedStreamTools.readCompressed(stream);
            long checkpoint = saved.getCompoundTag("ForgeData")
                    .getCompoundTag(EntityPlayer.PERSISTED_NBT_TAG).getLong(CHECKPOINT);
            if (checkpoint > checkpoints(player).getLong(CHECKPOINT)) {
                NBTTagCompound persisted = saved.getCompoundTag("ForgeData").getCompoundTag(EntityPlayer.PERSISTED_NBT_TAG);
                for (Game game : Game.values()) {
                    String key = "wagerxp.stake." + game.configName;
                    if (persisted.hasKey(key)) checkpoints(player).setInteger(key, persisted.getInteger(key));
                }
                player.experienceLevel = saved.getInteger("XpLevel");
                player.experience = saved.getFloat("XpP");
                player.experienceTotal = saved.getInteger("XpTotal");
                checkpoints(player).setLong(CHECKPOINT, checkpoint);
                checkpoints(player).setLong(RECEIPT, saved.getCompoundTag("ForgeData")
                        .getCompoundTag(EntityPlayer.PERSISTED_NBT_TAG).getLong(RECEIPT));
                sync(player);
            }
        } catch (IOException e) {
            WagerXP.log.error("Could not read the host's XP checkpoint", e);
        }
    }

    private static Path playerFile(EntityPlayerMP player) {
        return player.getServer().getWorld(0).getSaveHandler().getWorldDirectory().toPath()
                .resolve("playerdata").resolve(player.getCachedUniqueIdString() + ".dat");
    }

    private static NBTTagCompound checkpoints(EntityPlayer player) {
        NBTTagCompound data = player.getEntityData();
        if (!data.hasKey(EntityPlayer.PERSISTED_NBT_TAG, 10)) {
            data.setTag(EntityPlayer.PERSISTED_NBT_TAG, new NBTTagCompound());
        }
        return data.getCompoundTag(EntityPlayer.PERSISTED_NBT_TAG);
    }

    private static void sync(EntityPlayerMP player) {
        if (player.connection != null && player.connection.netManager.isChannelOpen()) {
            try {
                player.connection.sendPacket(new SPacketSetExperience(
                        player.experience, player.experienceTotal, player.experienceLevel));
            } catch (RuntimeException e) {
                WagerXP.log.debug("XP sync failed for {}", player.getUniqueID(), e);
            }
        }
    }
}
