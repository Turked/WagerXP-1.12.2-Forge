package com.mechgaming.wagerxp;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;
import mod.casinocraft.CasinoKeeper;
import mod.casinocraft.logic.LogicBase;
import mod.casinocraft.logic.card.LogicCardBlack;
import mod.casinocraft.logic.mino.LogicMinoRed;
import mod.casinocraft.logic.other.LogicSlotGame;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.nbt.NBTTagCompound;

import static com.mechgaming.wagerxp.WagerNetwork.*;

public final class WagerRound {
    static final int MAX_TICKS = 18000;
    private static final int SLOT_IDLE = 200;
    private static final int BLACKJACK_IDLE = 600;

    final Game game;
    final LogicBase logic;
    final List<Seat> seats = new ArrayList<>();
    boolean settled;
    private int idle;
    private int reelTarget = -1;

    WagerRound(Game game, int tableId, long seed) {
        this.game = game;
        logic = game.createLogic(tableId);
        logic.RANDOM.setSeed(seed);
        logic.turnstate = 2;
        logic.start2();
    }

    boolean canJoin() {
        return game == Game.ROULETTE && logic.turnstate == 2
                && seats.size() < (logic.tableID == 1 ? 4 : 6);
    }

    Seat join(EntityPlayerMP player, int stake) {
        Seat seat = new Seat(seats.size(), player, stake);
        if (game != Game.ROULETTE && !seat.charge()) {
            return null;
        }
        seats.add(seat);
        logic.currentPlayer[seat.index] = player.getName();
        return seat;
    }

    Seat find(UUID player) {
        for (Seat seat : seats) {
            if (seat.uuid.equals(player)) {
                return seat;
            }
        }
        return null;
    }

    int act(Seat seat, int action, int value) {
        if (settled || seat.forfeit) {
            return INVALID;
        }
        int response;
        switch (game) {
            case ROULETTE:
                return roulette(seat, action, value);
            case SLOTS:
                response = slots(seat, action);
                break;
            case BLACKJACK:
                response = blackjack(seat, action);
                break;
            default:
                throw new AssertionError(game);
        }
        if (response == OK) {
            idle = 0;
        }
        return response;
    }

    private int roulette(Seat seat, int action, int position) {
        if (logic.turnstate != 2 || logic.activePlayer != seat.index) {
            return INVALID;
        }
        if (action == SELECT && position >= 0 && position < 25 * 7) {
            int timeout = logic.timeout;
            logic.command(position);
            logic.timeout = timeout;
            return OK;
        }
        if (action == PLACE) {
            return place(seat);
        }
        if (action == END_TURN) {
            advanceRoulette();
            return OK;
        }
        return INVALID;
    }

    private int place(Seat seat) {
        int x = logic.selector.X;
        int y = logic.selector.Y;
        if (x < 0 || y < 0 || logic.grid[x][y] != 0) {
            return INVALID;
        }
        if (!seat.canCharge()) {
            return NO_XP;
        }
        int timeout = logic.timeout;
        logic.command(-1);
        if (logic.grid[x][y] != seat.index + 1) {
            logic.timeout = timeout;
            return INVALID;
        }
        if (!seat.charge()) {
            logic.grid[x][y] = 0;
            logic.selector.set(x, y);
            logic.timeout = timeout;
            return SAVE_FAILED;
        }
        return OK;
    }

    private void advanceRoulette() {
        logic.selector.set(-1, -1);
        logic.command(-2);
        idle = 0;
    }

    private int slots(Seat seat, int action) {
        LogicSlotGame slots = (LogicSlotGame) logic;
        if (action == PAYLINE && slots.turnstate == 2 && slots.multiplier < 5) {
            if (!seat.canCharge()) {
                return NO_XP;
            }
            if (!seat.charge()) {
                return SAVE_FAILED;
            }
            slots.command(0);
            return OK;
        }
        if (action == SPIN && (slots.turnstate == 2 || canHold())) {
            requestSpinOrHold(slots);
            return OK;
        }
        return INVALID;
    }

    boolean canHold() {
        if (game != Game.SLOTS) {
            return false;
        }
        LogicSlotGame slots = (LogicSlotGame) logic;
        return slots.turnstate == 3 && slots.wheel < 3 && reelTarget < 0;
    }

    private void requestSpinOrHold(LogicSlotGame slots) {
        if (slots.turnstate == 2) {
            slots.command(1);
        } else {
            reelTarget = slots.RANDOM.nextInt(9);
        }
    }

    public static boolean canSplit(LogicCardBlack cards) {
        if (cards.turnstate != 2 || cards.split != 0 || cards.cards_player1.size() != 2) {
            return false;
        }
        int first = cards.cards_player1.get(0).number;
        int second = cards.cards_player1.get(1).number;
        return first == second || (first >= 9 && second >= 9);
    }

    private int blackjack(Seat seat, int action) {
        LogicCardBlack cards = (LogicCardBlack) logic;
        if (cards.turnstate != 2) {
            return INVALID;
        }
        switch (action) {
            case HIT: cards.command(0); return OK;
            case STAND: cards.command(1); return OK;
            case SPLIT:
                if (!canSplit(cards)) {
                    return INVALID;
                }
                if (!seat.canCharge()) {
                    return NO_XP;
                }
                if (!seat.charge()) {
                    return SAVE_FAILED;
                }
                cards.command(2);
                return OK;
            case DOUBLE:
                if (!seat.canCharge()) {
                    return NO_XP;
                }
                if (!seat.charge()) {
                    return SAVE_FAILED;
                }
                cards.command(3);
                return OK;
            default: return INVALID;
        }
    }

    void tick(Predicate<Seat> playing) {
        if (logic.turnstate >= 4) {
            return;
        }
        idle++;
        switch (game) {
            case ROULETTE:
                LogicMinoRed roulette = (LogicMinoRed) logic;
                if (roulette.turnstate == 2) {
                    Seat active = seats.get(roulette.activePlayer);
                    int timeout = Math.max(1, CasinoKeeper.config_timeout);
                    int limit = (int) Math.max(300, Math.min(2400, (long) timeout * 4));
                    if (!playing.test(active) || roulette.timeout >= timeout - 1 || idle >= limit) {
                        advanceRoulette();
                        return;
                    }
                } else if (!roulette.spinning || roulette.timer == 0) {
                    roulette.command(-2);
                }
                break;
            case SLOTS:
                LogicSlotGame slots = (LogicSlotGame) logic;
                if (idle >= SLOT_IDLE && (slots.turnstate == 2 || canHold())) {
                    requestSpinOrHold(slots);
                    idle = 0;
                }
                // Leave the original reel motion and stop on the selected symbol.
                if (reelTarget >= 0 && ((slots.wheelPos[slots.wheel] + 47) / 48) % 9 == reelTarget) {
                    slots.command(1);
                    reelTarget = -1;
                }
                break;
            case BLACKJACK:
                if (logic.turnstate == 2 && (idle >= BLACKJACK_IDLE || !playing.test(seats.get(0)))) {
                    logic.command(1);
                    idle = 0;
                }
                break;
            default:
                throw new AssertionError(game);
        }
        if (logic.turnstate < 4) {
            logic.update();
        }
    }

    NBTTagCompound snapshot() {
        NBTTagCompound board = logic.save(new NBTTagCompound());
        if (game == Game.BLACKJACK && logic.turnstate == 2) {
            int[] dealer = board.getIntArray("cardstack2");
            for (int i = 0; i < dealer.length; i += 3) {
                if (dealer[i + 2] != 0) {
                    dealer[i] = 0;
                    dealer[i + 1] = 0;
                }
            }
            board.setIntArray("cardstack2", dealer);
            board.removeTag("valuedealer");
        }
        return board;
    }

    static final class Seat {
        final int index;
        final UUID uuid;
        final int stake;
        EntityPlayerMP player;
        long spent;
        long net;
        boolean forfeit;
        boolean settled;
        int retryAt;

        Seat(int index, EntityPlayerMP player, int stake) {
            this.index = index;
            this.uuid = player.getUniqueID();
            this.player = player;
            this.stake = stake;
        }

        boolean canCharge() {
            return Experience.balance(player) >= stake;
        }

        boolean charge() {
            if (!Experience.setAndSave(player, Experience.balance(player) - stake)) {
                return false;
            }
            spent += stake;
            return true;
        }
    }
}
