package com.mechgaming.wagerxp;

import mod.casinocraft.logic.other.LogicSlotGame;
import org.junit.Test;

import static org.junit.Assert.*;

public class ForcedOutcomeTest {
    @Test
    public void cycleMiddleLineAndWrap() {
        PayoutTest session = new PayoutTest();
        int[] returns = {1, 6, 10, 20, 35, 78, 1};
        int[] symbols = {0, 2, 3, 4, 5, 1, 0};
        for (int i = 0; i < returns.length; i++) {
            WagerRound round = PayoutTest.deal(Game.SLOTS, 3, i, session);
            LogicSlotGame slots = (LogicSlotGame) round.logic;
            for (int t = 0; t < 1500 && slots.turnstate < 4; t++) round.tick(seat -> false);
            assertEquals(returns[i], slots.reward[0]);
            for (int reel = 0; reel < (symbols[i] == 0 ? 1 : 3); reel++) {
                assertEquals(symbols[i], slots.grid[(slots.wheelPos[reel] / 48 + 1) % 9][reel]);
            }
            session.advance();
        }
    }

    @Test
    public void nativeWinningDeals() {
        for (int i = 0; i < 100; i++) {
            WagerRound round = PayoutTest.deal(Game.BLACKJACK, 1, i, new PayoutTest());
            assertTrue(round.logic.turnstate >= 4);
            assertEquals(3, round.logic.reward[0]);
        }
    }

    @Test
    public void nativeWheelCanPayAllSelectableCells() {
        for (int y = 0; y < 7; y++) {
            for (int x = 0; x < 25; x++) {
                if (x == 23 || x == 24 && (y == 1 || y == 3)
                        || y == 5 && x % 8 == 7 || y == 6 && x % 4 == 3) continue;
                int timer = PayoutTest.winningTimer(1, x, y);
                assertTrue(x + "," + y, timer > 0);
                RouletteLogic wheel = new RouletteLogic(1);
                wheel.start2();
                wheel.turnstate = 3;
                wheel.grid[x][y] = 1;
                wheel.timer = timer;
                while (wheel.timer > 0) wheel.updateLogic();
                wheel.result();
                assertTrue(wheel.reward[0] > 0);
                assertEquals(RouletteLogic.multiplier(x, y, wheel.result), wheel.reward[0]);
                if (x < 23 && y < 5) {
                    assertTrue(Math.abs(2 * ((wheel.result - 1) / 3) - x) <= 1);
                    assertTrue(Math.abs(4 - 2 * ((wheel.result - 1) % 3) - y) <= 1);
                    if (x % 2 == 0 && y % 2 == 0) assertEquals(36, wheel.reward[0]);
                }
                if (x == 24 && y >= 5) assertEquals(0, wheel.result);
            }
        }
    }
}
