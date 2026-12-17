package com.mechgaming.wagerxp;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import mod.casinocraft.CasinoCraft;
import mod.casinocraft.tileentities.TileEntityBoard;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.EnumActionResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.fml.common.eventhandler.Event;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.PlayerEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

import static com.mechgaming.wagerxp.WagerNetwork.*;

public final class WagerTables {
    private final EnumSet<Game> whitelist;
    private final SecureRandom random = new SecureRandom();
    private final Map<TileEntityBoard, Table> tables = new IdentityHashMap<>();
    private final Map<UUID, WagerRound.Seat> active = new HashMap<>();
    private final Map<UUID, PayoutTest> tests = new HashMap<>();
    private int ticks;

    void toggleTest(EntityPlayerMP player) {
        if (!BracketCommand.admin(player)) return;
        UUID id = player.getUniqueID();
        boolean enable = tests.remove(id) == null;
        if (enable) tests.put(id, new PayoutTest());
        WagerXP.log.info("Payout testing {} for {} ({})", enable ? "enabled" : "disabled", player.getName(), id);
        player.sendMessage(new net.minecraft.util.text.TextComponentString(enable
                ? "Payout testing enabled for new rounds. One middle payline or one private Roulette bet."
                : "Payout testing disabled for new rounds."));
    }

    WagerTables(EnumSet<Game> whitelist) {
        this.whitelist = whitelist;
    }

    boolean enabled(Game game) {
        return whitelist.contains(game);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void openTable(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntityPlayer() instanceof EntityPlayerMP)
                || event.getUseBlock() == Event.Result.DENY || event.getEntityPlayer().isSpectator()) {
            return;
        }
        TileEntityBoard board = Game.clickedBoard(event.getWorld(), event.getPos());
        Game game = board == null ? null : Game.forBoard(board);
        if (board == null || (!GamePolicy.restrict && !enabled(game))) return;
        EntityPlayerMP player = (EntityPlayerMP) event.getEntityPlayer();
        ItemStack key = board.getStackInSlot(0);
        boolean hasKey = !key.isEmpty() && key.getItem() == event.getItemStack().getItem();
        boolean setup = hasKey || (key.isEmpty() && (player.isSneaking() || !enabled(game)));
        BlockPos pos = board.getPos();
        event.setCanceled(true);
        event.setCancellationResult(EnumActionResult.FAIL);
        if (!board.isUsableByPlayer(player) || (!setup && !enabled(game))) return;
        if (setup && !GamePolicy.restrict) {
            player.openGui(CasinoCraft.instance, game == Game.SLOTS ? 50 : 49,
                    event.getWorld(), pos.getX(), pos.getY(), pos.getZ());
        } else {
            player.openGui(WagerXP.instance, setup ? SetupMenu.ID : game.guiId,
                    event.getWorld(), pos.getX(), pos.getY(), pos.getZ());
            // Forge has now assigned the window ID and queued the open packet.
            // Deliver the initial snapshot without waiting for the idle refresh.
            if (player.openContainer instanceof WagerMenu) {
                send(((WagerMenu) player.openContainer).table, true);
            }
        }
        event.setCancellationResult(EnumActionResult.SUCCESS);
    }

    WagerMenu open(Game game, TileEntityBoard board, EntityPlayerMP player) {
        Table table = tables.get(board);
        if (table != null && table.game != game) {
            finish(table);
            if (table.round != null && !table.round.settled) {
                return null;
            }
            tables.remove(board);
            table = null;
        }
        if (table == null) {
            table = new Table(game, board);
            tables.put(board, table);
        }
        WagerMenu menu = new WagerMenu(table, player, random.nextLong());
        WagerRound.Seat previous = table.seat(player);
        if (previous != null && previous.settled) menu.lastResult = previous;
        table.viewers.add(menu);
        return menu;
    }

    void act(WagerMenu menu, int action, int value) {
        Table table = menu.table;
        WagerRound round = table.round;
        WagerRound.Seat seat = table.seat(menu.owner);
        if (action == START) {
            menu.error = start(menu, value, 1, false);
        } else if (action == REPLAY && menu.lastResult != null && menu.lastResult.settled) {
            menu.error = start(menu, menu.lastResult.stake, value, true);
        } else if (round == null || seat == null || round.settled || seat.player != menu.owner) {
            menu.error = INVALID;
        } else {
            menu.error = round.act(seat, action, value);
        }
        settle(table);
        send(table, true);
    }

    private int start(WagerMenu menu, int wager, int lines, boolean replay) {
        Table table = menu.table;
        WagerRound round = table.round;
        UUID uuid = menu.owner.getUniqueID();
        if (wager <= 0 || lines < 1 || lines > (table.game == Game.SLOTS ? 5 : 1)) {
            return INVALID;
        }
        if (active.containsKey(uuid)) {
            return table.seat(menu.owner) == active.get(uuid) ? BUSY : OTHER_TABLE;
        }
        if (tests.containsKey(uuid) && !BracketCommand.admin(menu.owner)) tests.remove(uuid);
        PayoutTest test = tests.get(uuid);
        if (test != null && table.game == Game.SLOTS) lines = 1;
        if (!table.canStart() || (test != null && round != null && !round.settled)) {
            return BUSY;
        }
        if (Experience.balance(menu.owner) < (long) wager * lines) {
            return NO_XP;
        }
        if (round == null || round.settled) {
            round = PayoutTest.deal(table.game, table.board.tableID, random.nextLong(), test);
            if (round == null) return INVALID;
        }
        WagerRound.Seat seat = round.join(menu.owner, wager, lines);
        if (seat == null) {
            return SAVE_FAILED;
        }
        if (replay && table.game == Game.SLOTS) round.act(seat, SPIN, 0);
        if (replay && table.game == Game.ROULETTE) {
            seat.selection = menu.lastResult.selection;
            if (seat.selection >= 0 && seat.index == round.logic.activePlayer) round.act(seat, SELECT, seat.selection);
        }
        if (table.round != round) table.roundNumber++;
        table.round = round;
        menu.lastResult = null;
        active.put(uuid, seat);
        return OK;
    }

    @SubscribeEvent
    public void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        ticks++;
        Iterator<Table> iterator = tables.values().iterator();
        while (iterator.hasNext()) {
            Table table = iterator.next();
            if (!table.valid()) {
                finish(table);
                if (table.round == null || table.round.settled) {
                    iterator.remove();
                }
                continue;
            }
            WagerRound round = table.round;
            if (round != null && !round.settled) {
                round.tick(table::playing);
                settle(table);
                if (round.settled) send(table, true);
            }
            if (table.viewers.isEmpty() && (round == null || round.settled)) {
                iterator.remove();
            } else {
                send(table, round != null && !round.settled);
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void death(LivingDeathEvent event) {
        if (event.getEntityLiving() instanceof EntityPlayerMP) {
            WagerRound.Seat seat = active.get(event.getEntityLiving().getUniqueID());
            if (seat != null) {
                seat.forfeit = true;
            }
        }
    }

    @SubscribeEvent
    public void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.player instanceof EntityPlayerMP) {
            EntityPlayerMP player = (EntityPlayerMP) event.player;
            Experience.recoverIntegratedHost(player);
            rememberPlayer(player);
        }
    }

    @SubscribeEvent
    public void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        tests.remove(event.player.getUniqueID());
        if (event.player instanceof EntityPlayerMP) {
            EntityPlayerMP player = (EntityPlayerMP) event.player;
            rememberPlayer(player);
            if (player.openContainer instanceof WagerMenu) {
                WagerMenu menu = (WagerMenu) player.openContainer;
                menu.table.viewers.remove(menu);
            }
        }
    }

    private void rememberPlayer(EntityPlayerMP player) {
        WagerRound.Seat seat = active.get(player.getUniqueID());
        if (seat != null) {
            seat.player = player;
        }
    }

    void finishAll() {
        for (Table table : tables.values()) {
            finish(table);
        }
        tables.clear();
        active.clear();
        tests.clear();
    }

    private void finish(Table table) {
        WagerRound round = table.round;
        if (round == null || round.settled) {
            return;
        }
        for (int i = 0; i < WagerRound.MAX_TICKS && round.logic.turnstate < 4; i++) {
            round.tick(seat -> false);
        }
        if (round.logic.turnstate < 4) {
            WagerXP.log.error("A {} round could not finish at {}", table.game.configName, table.board.getPos());
            round.logic.turnstate = 4;
            for (WagerRound.Seat seat : round.seats) {
                seat.forfeit = true;
            }
        }
        settle(table);
    }

    private void settle(Table table) {
        WagerRound round = table.round;
        if (round == null || round.settled || round.logic.turnstate < 4) {
            return;
        }
        boolean complete = true;
        for (WagerRound.Seat seat : round.seats) {
            if (seat.settled) {
                continue;
            }
            EntityPlayerMP player = seat.player;
            int credited = 0;
            if (!seat.forfeit && seat.spent > 0) {
                int balance = Experience.balance(player);
                credited = Experience.credit(balance, seat.stake, round.logic.reward[seat.index]);
                if (credited != 0 && (ticks < seat.retryAt || !Experience.setAndSave(player, balance + credited))) {
                    if (ticks >= seat.retryAt) {
                        seat.retryAt = ticks + 20;
                    }
                    complete = false;
                    continue;
                }
            }
            active.remove(seat.uuid, seat);
            seat.settled = true;
            seat.net = credited - seat.spent;
            if (round.test != null && seat.spent > 0) {
                WagerXP.log.info("FORCED payout {} for {} ({}) spent={} multiplier={} credited={}",
                        round.game, player.getName(), seat.uuid, seat.spent, round.logic.reward[seat.index], credited);
                if (round.game == Game.SLOTS) round.test.advance();
            }
            for (WagerMenu viewer : table.viewers) {
                if (viewer.owner.getUniqueID().equals(seat.uuid)) {
                    viewer.lastResult = seat;
                    viewer.error = OK;
                }
            }
            if (seat.spent > 0 && player.connection != null && player.connection.netManager.isChannelOpen()) {
                player.sendMessage(new TextComponentTranslation("wagerxp.result." + (seat.net >= 0 ? "win" : "loss"),
                        Math.abs(seat.net)));
            }
        }
        round.settled = complete;
    }

    private void send(Table table, boolean immediate) {
        if (!immediate && ticks % 10 != 0) {
            return;
        }
        WagerRound round = table.round;
        NBTTagCompound snapshot = null;
        for (WagerMenu viewer : new ArrayList<>(table.viewers)) {
            if (viewer.owner.openContainer != viewer || viewer.owner.connection == null
                    || !viewer.owner.connection.netManager.isChannelOpen() || !viewer.canInteractWith(viewer.owner)) {
                continue;
            }
            if (snapshot == null) {
                snapshot = round == null ? table.idleBoard : round.snapshot();
                // Blackjack can be dealt and settled in a single snapshot, even on replay.
                if (round != null) snapshot.setLong("wagerRound", table.roundNumber);
            }
            WagerNetwork.State state = new WagerNetwork.State();
            state.window = viewer.windowId;
            state.token = viewer.token;
            state.xp = Experience.balance(viewer.owner);
            state.canStart = table.canStart() && !active.containsKey(viewer.owner.getUniqueID());
            state.canHold = round != null && round.canHold();
            WagerRound.Seat seat = table.seat(viewer.owner);
            state.seat = seat == null ? -1 : seat.index;
            WagerRound.Seat wager = seat == null ? viewer.lastResult : seat;
            if (wager != null) {
                state.spent = wager.spent;
                state.stake = wager.stake;
                state.net = wager.net;
                state.settled = wager.settled;
            }
            state.error = viewer.error != OK ? viewer.error
                    : (seat == null && active.containsKey(viewer.owner.getUniqueID()) ? OTHER_TABLE : OK);
            state.board = snapshot.copy();
            state.board.setInteger("lastStake", Experience.lastStake(viewer.owner, table.game));
            state.board.setBoolean("singleLine", seat != null && !seat.settled
                    ? round.test != null : tests.containsKey(viewer.owner.getUniqueID()));
            // Distinguish repeated rejected actions from periodic copies of the same error.
            if (viewer.error != OK) {
                state.board.setLong("rejected", viewer.sequence);
            }
            CHANNEL.sendTo(state, viewer.owner);
        }
    }

    static final class Table {
        final Game game;
        final TileEntityBoard board;
        final NBTTagCompound idleBoard;
        final Set<WagerMenu> viewers = new HashSet<>();
        WagerRound round;
        long roundNumber;

        Table(Game game, TileEntityBoard board) {
            this.game = game;
            this.board = board;
            idleBoard = game.createLogic(board.tableID).save(new NBTTagCompound());
        }

        boolean valid() {
            return !board.isInvalid() && Game.forBoard(board) == game
                    && Game.boardAt(board.getWorld(), board.getPos()) == board;
        }

        boolean canStart() {
            return round == null || round.settled || round.canJoin();
        }

        WagerRound.Seat seat(EntityPlayerMP player) {
            return round == null ? null : round.find(player.getUniqueID());
        }

        boolean playing(WagerRound.Seat seat) {
            return !seat.forfeit && seat.player.connection != null && seat.player.connection.netManager.isChannelOpen()
                    && seat.player.openContainer instanceof WagerMenu
                    && viewers.contains((WagerMenu) seat.player.openContainer)
                    && ((WagerMenu) seat.player.openContainer).canInteractWith(seat.player);
        }
    }
}
