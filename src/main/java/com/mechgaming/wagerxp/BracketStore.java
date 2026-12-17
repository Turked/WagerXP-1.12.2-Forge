package com.mechgaming.wagerxp;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.util.*;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.nbt.*;

final class BracketStore {
    final Map<String, Tournament> tournaments = new LinkedHashMap<>();
    private final List<Payment> payments = new ArrayList<>();
    private final Path file;
    private long serial;
    private boolean failed;

    BracketStore(Path world) throws IOException {
        file = world.resolve("wagerxp-brackets.dat");
        if (Files.notExists(file)) return;
        NBTTagCompound root = read(file);
        if (root.getInteger("format") != 1) throw new IOException("Unknown bracket data format");
        serial = root.getLong("serial");
        NBTTagList events = root.getTagList("events", 10);
        for (int i = 0; i < events.tagCount(); i++) {
            Tournament t = Tournament.read(events.getCompoundTagAt(i));
            tournaments.put(t.name, t);
        }
        NBTTagList due = root.getTagList("due", 10);
        for (int i = 0; i < due.tagCount(); i++) {
            NBTTagCompound tag = due.getCompoundTagAt(i);
            payments.add(new Payment(tag.getUniqueId("id"), tag.getInteger("xp"), tag.getLong("serial")));
        }
        if (root.hasKey("debit")) {
            NBTTagCompound debit = root.getCompoundTag("debit");
            UUID id = debit.getUniqueId("id");
            Path player = world.resolve("playerdata").resolve(id + ".dat");
            long receipt = Files.notExists(player) ? 0 : read(player).getCompoundTag("ForgeData")
                    .getCompoundTag(EntityPlayer.PERSISTED_NBT_TAG).getLong(Experience.RECEIPT);
            if (receipt < serial) {
                Tournament.Match m = tournaments.get(debit.getString("name")).matches.get(debit.getInteger("match"));
                int side = debit.hasKey("side") ? debit.getInteger("side") : (m.bets.get(id)[0] > 0 ? 0 : 1);
                m.rollback(id, side);
            }
            save(null);
        }
    }

    private static NBTTagCompound read(Path path) throws IOException {
        try (InputStream input = Files.newInputStream(path)) {
            return CompressedStreamTools.readCompressed(input);
        }
    }

    boolean failed() { return failed; }

    void publish(Tournament tournament) {
        tournaments.put(tournament.name, tournament);
        save(null);
    }

    boolean place(EntityPlayerMP player, Tournament tournament, int index, int side, int xp) {
        if (failed || tournament.ended() || index < 0 || index >= tournament.matches.size()) return false;
        Tournament.Match m = tournament.matches.get(index);
        UUID id = player.getUniqueID();
        if (!m.accepts(id, side, xp) || !deliver(player) || xp > Experience.balance(player)
                || !m.bettingOpen(System.currentTimeMillis())) return false;
        // Write ahead. A crash between files is resolved from the receipt saved
        // atomically with the player's XP, before the bracket accepts new actions.
        serial = Math.addExact(Math.max(serial, Experience.receipt(player)), 1);
        NBTTagCompound debit = new NBTTagCompound();
        debit.setUniqueId("id", id);
        debit.setString("name", tournament.name);
        debit.setInteger("match", index);
        debit.setInteger("side", side);
        m.put(id, side, xp);
        tournament.revision++;
        if (!save(debit)) return false;
        boolean charged = Experience.transfer(player, serial, -xp);
        if (!charged) {
            m.rollback(id, side);
        }
        return save(null) && charged;
    }

    boolean pull(EntityPlayerMP player, Tournament tournament, int index, int side) {
        if (failed || tournament.ended() || index < 0 || index >= tournament.matches.size()) return false;
        UUID id = player.getUniqueID();
        int amount = tournament.matches.get(index).pull(id, side, System.currentTimeMillis());
        if (amount == 0) return false;
        // Persist removal and refund together. Replays cannot refund an empty position.
        serial = Math.addExact(Math.max(serial, Experience.receipt(player)), 1);
        payments.add(new Payment(id, amount, serial));
        tournament.revision++;
        return save(null);
    }

    boolean lock(Tournament tournament, Tournament.Match match, long now) {
        if (failed || tournament.ended() || !match.lock(now)) return false;
        tournament.revision++;
        return save(null);
    }

    boolean claim(Tournament tournament, UUID player) {
        return !failed && tournament.assignOwner(player) && save(null);
    }

    boolean manage(UUID player, Tournament tournament, int action, int index, int side) {
        if (failed || !tournament.ownedBy(player)) return false;
        return tournament.manage(action, index, side, (id, xp) ->
                payments.add(new Payment(id, xp, ++serial))) && save(null);
    }

    // Commit results and payment instructions together before touching player XP.
    // Per-player serials are applied in order, even after a failed write or reconnect.
    boolean deliver(EntityPlayerMP player) {
        if (failed || !player.isEntityAlive()) return false;
        boolean changed = false;
        Iterator<Payment> iterator = payments.iterator();
        while (iterator.hasNext()) {
            Payment payment = iterator.next();
            if (!payment.id.equals(player.getUniqueID())) continue;
            boolean fresh = Experience.receipt(player) < payment.serial;
            int before = Experience.balance(player);
            // Keep the whole payment pending until the player has room for it.
            if (fresh && payment.xp > Integer.MAX_VALUE - before) return false;
            if (!Experience.transfer(player, payment.serial, payment.xp)) return false;
            iterator.remove();
            changed = true;
            if (fresh) Brackets.tell(player, "Tournament payment  +" + (Experience.balance(player) - before) + " XP");
        }
        return !changed || save(null);
    }

    private boolean save(NBTTagCompound debit) {
        if (failed) return false;
        NBTTagCompound root = new NBTTagCompound();
        root.setInteger("format", 1);
        root.setLong("serial", serial);
        NBTTagList events = new NBTTagList(), due = new NBTTagList();
        for (Tournament tournament : tournaments.values()) events.appendTag(tournament.write(null));
        for (Payment payment : payments) {
            NBTTagCompound tag = new NBTTagCompound();
            tag.setUniqueId("id", payment.id);
            tag.setInteger("xp", payment.xp);
            tag.setLong("serial", payment.serial);
            due.appendTag(tag);
        }
        root.setTag("events", events);
        root.setTag("due", due);
        if (debit != null) root.setTag("debit", debit);
        Path temp = file.resolveSibling(file.getFileName() + ".tmp");
        try {
            try (OutputStream stream = Files.newOutputStream(temp)) {
                CompressedStreamTools.writeCompressed(root, stream);
            }
            try (FileChannel channel = FileChannel.open(temp, StandardOpenOption.WRITE)) {
                channel.force(true);
            }
            Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            return true;
        } catch (IOException | RuntimeException e) {
            failed = true;
            WagerXP.log.error("Tournament writes suspended until restart", e);
            return false;
        }
    }

    private static final class Payment {
        final UUID id;
        final int xp;
        final long serial;
        Payment(UUID id, int xp, long serial) {
            this.id = id;
            this.xp = xp;
            this.serial = serial;
        }
    }
}
