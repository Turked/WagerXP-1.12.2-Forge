package com.mechgaming.wagerxp;

import mod.casinocraft.logic.other.LogicSlotGame;

/** Per-operator session. Choose inputs to the original engine before accepting a wager. */
final class PayoutTest {
    private static final int[][] TARGETS = {
        {0, 3, 4}, {2, 2, 2}, {3, 3, 3}, {4, 4, 4}, {5, 5, 5}, {1, 1, 1}
    };
    private int step;

    int stop(LogicSlotGame slots) {
        int reel = slots.wheel;
        for (int i = 0; i < 9; i++) {
            if (slots.grid[(i + 1) % 9][reel] == TARGETS[step][reel]) return i;
        }
        throw new IllegalStateException("Missing test symbol on reel " + reel);
    }

    void advance() {
        step = (step + 1) % TARGETS.length;
    }

    static WagerRound deal(Game game, int table, long seed, PayoutTest test) {
        for (int i = 0; i < 1024; i++) {
            WagerRound round = new WagerRound(game, table, seed);
            if (test == null || game != Game.BLACKJACK ||
                    (round.logic.turnstate >= 4 && round.logic.reward[0] > 1)) {
                round.test = test;
                return round;
            }
            seed += 0x9e3779b97f4a7c15L;
        }
        return null; // Fail before the debit if the engine cannot deal a natural.
    }

    static int winningTimer(int table, int x, int y) {
        for (int timer = 100; timer < 250; timer++) {
            RouletteLogic trial = new RouletteLogic(table);
            trial.start2();
            trial.turnstate = 3;
            trial.grid[x][y] = 1;
            trial.timer = timer;
            while (trial.timer > 20) trial.updateLogic();
            trial.result();
            if (trial.reward[0] > 0) return timer;
        }
        return -1;
    }
}
