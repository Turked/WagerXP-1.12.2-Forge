package com.mechgaming.wagerxp;

import java.io.IOException;
import java.security.SecureRandom;
import java.util.*;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.nbt.NBTTagString;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.text.*;
import net.minecraft.util.text.event.ClickEvent;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.PlayerEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

public final class Brackets {
    static final Brackets INSTANCE = new Brackets();
    private final SecureRandom random = new SecureRandom();
    private final Map<UUID, View> views = new HashMap<>();
    // A space and '#' distinguish these labels from Minecraft usernames.
    // Published brackets store their own copy of each participant name.
    private final Set<String> dummies = new LinkedHashSet<>();
    private MinecraftServer server;
    private BracketStore store;

    void start(MinecraftServer server) {
        this.server = server;
        try {
            store = new BracketStore(server.getWorld(0).getSaveHandler().getWorldDirectory().toPath());
        } catch (IOException | RuntimeException failure) {
            WagerXP.log.error("Unable to restore tournament file. Tournament commands disabled.", failure);
        }
    }

    void stop() {
        views.clear();
        dummies.clear();
        store = null;
        server = null;
    }

    Tournament find(String name) {
        Tournament latest = null;
        if (store != null) for (Tournament t : store.tournaments.values()) {
            if (name.equalsIgnoreCase(t.name)) return t;
            latest = t;
        }
        return name.isEmpty() ? latest : null;
    }

    static void tell(EntityPlayerMP player, String message) {
        player.sendMessage(new TextComponentString(message));
    }

    void addDummy(EntityPlayerMP player) {
        String label = String.format(Locale.ROOT, "Dummy #%02d", dummies.size() + 1);
        dummies.add(label);
        tell(player, label + " added for this server session. Use /wagerXP bracket create to select participants.");
    }

    void claim(EntityPlayerMP player, Tournament t) {
        if (t == null || !BracketCommand.admin(player) || !store.claim(t, player.getUniqueID())) {
            tell(player, "Only a saved tournament without an owner can be claimed.");
            return;
        }
        WagerXP.log.info("Migrated tournament {} to owner {}", t.name, player.getUniqueID());
        tell(player, "You now own " + t.name + ".");
        open(player, t);
    }

    void open(EntityPlayerMP player, Tournament t) {
        if (store == null || store.failed()) {
            tell(player, "Tournament data is unavailable. Check the server log.");
            return;
        }
        View view = new View(t);
        views.put(player.getUniqueID(), view);
        send(player, view, true, "");
    }

    private void send(EntityPlayerMP player, View view, boolean open, String notice) {
        NBTTagCompound tag = view.event == null ? new NBTTagCompound() : view.event.write(player.getUniqueID());
        if (view.event == null) {
            NBTTagList online = new NBTTagList();
            for (EntityPlayerMP p : server.getPlayerList().getPlayers()) online.appendTag(new NBTTagString(p.getName()));
            for (String dummy : dummies) online.appendTag(new NBTTagString(dummy));
            tag.setTag("online", online);
        }
        if (open || view.event != null) view.token = random.nextLong();
        view.xp = Experience.balance(player);
        tag.setLong("token", view.token);
        tag.setInteger("balance", view.xp);
        tag.setBoolean("owner", view.event != null && view.event.ownedBy(player.getUniqueID()));
        tag.setBoolean("open", open);
        tag.setString("notice", notice);
        WagerNetwork.panel(player, tag);
    }

    void act(EntityPlayerMP player, BracketPacket packet) {
        UUID id = player.getUniqueID();
        View view = views.get(id);
        if (store == null || store.failed() || view == null || !player.connection.netManager.isChannelOpen()
                || server.getPlayerList().getPlayerByUUID(id) != player) return;
        if (packet.action == BracketPacket.CLOSE) {
            views.remove(id);
            return;
        }
        if (!player.isEntityAlive()) return;
        if (packet.token != view.token) {
            tell(player, "The bracket changed. Check the latest pool before confirming.");
            return;
        }
        Tournament t = view.event;
        if (t == null) {
            if (packet.action == BracketPacket.PUBLISH) publish(player, view, packet);
            return;
        }
        boolean ok;
        if (packet.action == BracketPacket.BET) {
            ok = store.place(player, t, packet.match, packet.side, packet.xp);
        } else if (packet.action == BracketPacket.PULL) {
            ok = store.pull(player, t, packet.match, packet.side);
        } else {
            ok = store.manage(id, t, packet.action, packet.match, packet.side);
        }
        if (!ok) {
            send(player, view, false, store.failed() ? "Save failed. See server log." : "Action unavailable. Check the match and XP.");
            return;
        }
        for (EntityPlayerMP online : server.getPlayerList().getPlayers()) {
            store.deliver(online);
            View other = views.get(online.getUniqueID());
            if (other != null && other.event == t) send(online, other, false, online == player
                    ? packet.action == BracketPacket.BET ? "Wager confirmed"
                    : packet.action == BracketPacket.PULL ? "Wager pulled" : "Bracket updated" : "");
        }
        if (t.ended()) server.getPlayerList().sendMessage(new TextComponentString(t.name
                + (t.cancelled ? " was cancelled." : " champion  " + t.entry(t.champion))));
    }

    private void publish(EntityPlayerMP player, View view, BracketPacket packet) {
        String name = packet.name.trim().replaceAll(" +", " ");
        if (!name.matches("[A-Za-z0-9][A-Za-z0-9 _.'-]{0,39}") || find(name) != null) {
            send(player, view, false, "Use a unique name starting with a letter or number.");
            return;
        }
        Set<UUID> people = new HashSet<>();
        List<String> seeds = new ArrayList<>();
        for (String seed : packet.players) {
            EntityPlayerMP online = server.getPlayerList().getPlayerByUsername(seed);
            if (dummies.contains(seed) && !seeds.contains(seed)) {
                seeds.add(seed);
                continue;
            }
            if (online == null || !people.add(online.getUniqueID())) {
                send(player, view, false, "Select distinct online players or registered dummies.");
                return;
            }
            seeds.add(online.getName());
        }
        if (seeds.size() < 2 || seeds.size() > Tournament.LIMIT || packet.side > 1) {
            send(player, view, false, "Select 2 to 32 participants.");
            return;
        }
        Tournament t = new Tournament(name, seeds, packet.side == 1);
        t.assignOwner(player.getUniqueID());
        store.publish(t);
        if (store.failed()) {
            tell(player, "Could not save the tournament.");
            return;
        }
        views.remove(player.getUniqueID());
        NBTTagCompound published = new NBTTagCompound();
        published.setLong("published", view.token);
        WagerNetwork.panel(player, published);
        ITextComponent link = new TextComponentString("[BET]");
        link.setStyle(new Style().setColor(TextFormatting.GREEN).setBold(true).setClickEvent(
                new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/wagerXP bracket view " + t.name)));
        server.getPlayerList().sendMessage(new TextComponentString("A new tournament has been created: "
                + t.name + "! ").appendSibling(link));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (store != null && event.player instanceof EntityPlayerMP) {
            store.deliver((EntityPlayerMP) event.player);
        }
    }

    @SubscribeEvent
    public void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.player instanceof EntityPlayerMP) views.remove(event.player.getUniqueID());
    }

    @SubscribeEvent
    public void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || server == null || store == null || store.failed()) return;
        long now = System.currentTimeMillis();
        for (Tournament t : store.tournaments.values()) {
            if (t.ended()) continue;
            for (Tournament.Match match : t.matches) {
                if (!match.countingDown() || !store.lock(t, match, now)) continue;
                NBTTagCompound announcement = new NBTTagCompound();
                announcement.setString("matchTitle", t.entry(match.a) + " vs " + t.entry(match.b));
                for (EntityPlayerMP recipient : server.getPlayerList().getPlayers()) {
                    View view = views.get(recipient.getUniqueID());
                    if (view != null && view.event == t) send(recipient, view, false, "");
                    WagerNetwork.panel(recipient, announcement);
                }
            }
        }
        if (server.getTickCounter() % 20 != 0) return;
        for (EntityPlayerMP p : server.getPlayerList().getPlayers()) {
            store.deliver(p);
            View view = views.get(p.getUniqueID());
            if (view != null && (view.xp != Experience.balance(p) || view.event == null)) send(p, view, false, "");
        }
    }

    private static final class View {
        final Tournament event;
        long token;
        int xp;
        View(Tournament event) { this.event = event; }
    }
}
