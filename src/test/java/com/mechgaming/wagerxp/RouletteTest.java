package com.mechgaming.wagerxp;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class RouletteTest {
    private static final Set<Integer> RED = new HashSet<>(Arrays.asList(
            1,3,5,7,9,12,14,16,18,19,21,23,25,27,30,32,34,36));

    // Enumerate the numbers touching a bet, independently of the wheel's
    // number-to-coordinate lookup. Include the spacer cells as negative tests.
    private static Set<Integer> covered(int x, int y) {
        Set<Integer> set = new HashSet<>();
        if (x == 24 && y >= 5) set.add(0);
        if (x <= 22 && y < 5) {
            for (int col = x / 2; col <= (x + 1) / 2; col++)
                for (int row = y / 2; row <= (y + 1) / 2; row++)
                    set.add(3 * (col + 1) - row);
        } else if (x == 24 && y < 5 && y % 2 == 0) {
            for (int i = 3 - y / 2; i <= 36; i += 3) set.add(i);
        } else if (x < 23 && y == 5 && x != 7 && x != 15) {
            int start = x < 7 ? 1 : x < 15 ? 13 : 25;
            for (int n = start; n < start + 12; n++) set.add(n);
        } else if (x < 23 && y == 6) {
            for (int n = 1; n <= 36; n++) {
                if (x <= 2 && n <= 18 || x >= 4 && x <= 6 && n % 2 == 0
                        || x >= 8 && x <= 10 && RED.contains(n)
                        || x >= 12 && x <= 14 && !RED.contains(n)
                        || x >= 16 && x <= 18 && n % 2 == 1 || x >= 20 && n > 18) set.add(n);
            }
        }
        return set;
    }

    @Test public void everyCellAgainstEveryLanding() {
        int straights = 0, splits = 0, corners = 0;
        for (int x = 0; x < 25; x++) for (int y = 0; y < 7; y++) {
            Set<Integer> set = covered(x, y);
            if (set.size() == 1 && x != 24) straights++;
            if (set.size() == 2) splits++;
            if (set.size() == 4) corners++;
            for (int n = 0; n <= 36; n++) {
                int expected = set.contains(n) ? 36 / set.size() : 0;
                assertEquals(x + "," + y + " vs " + n, expected, RouletteLogic.multiplier(x, y, n));
            }
        }
        assertEquals(36, straights);
        assertEquals(57, splits);
        assertEquals(22, corners);
    }

    @Test public void nativeSpinsPreserveLandingAndCreditOnlyWinningSeats() {
        Set<Integer> pockets = new HashSet<>();
        for (int timer = 100; timer < 250; timer++) {
            RouletteLogic wheel = new RouletteLogic(2);
            mod.casinocraft.logic.mino.LogicMinoRed original = new mod.casinocraft.logic.mino.LogicMinoRed(2);
            for (mod.casinocraft.logic.mino.LogicMinoRed game : Arrays.asList(original, wheel)) {
                game.start2();
                game.turnstate = 3;
                game.timer = timer;
                while (game.timer > 0) game.updateLogic();
            }
            int[] amounts = new int[wheel.reward.length];
            for (int x = 0; x < 25; x++) for (int y = 0; y < 7; y++) {
                if (!covered(x,y).isEmpty()) wheel.grid[x][y] = 1 + (7*x+y) % 6;
            }
            original.result();
            wheel.result();
            assertEquals(original.result, wheel.result);
            pockets.add(wheel.result);
            for (int x = 0; x < 25; x++) for (int y = 0; y < 7; y++) {
                Set<Integer> numbers = covered(x,y);
                int seat = (7*x+y) % 6;
                boolean won = numbers.contains(wheel.result);
                assertEquals(won ? seat+1 : 0, wheel.grid[x][y]);
                if (won) amounts[seat] += 36 / numbers.size();
            }
            assertArrayEquals(amounts, wheel.reward);
        }
        assertEquals(37, pockets.size());
    }
}
