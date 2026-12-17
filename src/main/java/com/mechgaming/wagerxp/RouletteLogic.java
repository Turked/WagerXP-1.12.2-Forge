package com.mechgaming.wagerxp;

import java.util.Arrays;
import mod.casinocraft.logic.mino.LogicMinoRed;

/** Keep the native wheel and map its landing to the painted betting grid. */
final class RouletteLogic extends LogicMinoRed {
    RouletteLogic(int table) { super(table); }

    @Override
    public void result() {
        // Native result() also erases losing markers. Isolate that pass from the bets.
        int[][] bets = grid;
        grid = new int[25][7];
        try {
            super.result();
        } finally {
            grid = bets;
        }
        Arrays.fill(reward, 0);
        for (int x = 0; x < 25; x++) {
            for (int y = 0; y < 7; y++) {
                int seat = bets[x][y] - 1;
                if (seat < 0) continue;
                int units = multiplier(x, y, result);
                if (units == 0 || seat >= reward.length) bets[x][y] = 0;
                else reward[seat] += units;
            }
        }
    }

    static int multiplier(int x, int y, int number) {
        if (number < 0 || number > 36 || x < 0 || x > 24 || x == 23 || y < 0 || y > 6) return 0;
        if (number == 0) return x == 24 && y >= 5 ? 36 : 0;
        int row = 4 - 2 * ((number - 1) % 3);
        if (x == 24) return y == row ? 3 : 0;
        if (y < 5) {
            int column = 2 * ((number - 1) / 3);
            if (Math.abs(x - column) > 1 || Math.abs(y - row) > 1) return 0;
            // Odd coordinates straddle two adjacent columns or rows.
            return 36 >> ((x & 1) + (y & 1));
        }
        if (y == 5) return x % 8 != 7 && x / 8 == (number - 1) / 12 ? 3 : 0;
        if (x % 4 == 3) return 0;
        boolean odd = number % 2 != 0;
        boolean red = (number <= 10 || number >= 19 && number <= 28) == odd;
        switch (x / 4) {
            case 0: return number <= 18 ? 2 : 0;
            case 1: return !odd ? 2 : 0;
            case 2: return red ? 2 : 0;
            case 3: return !red ? 2 : 0;
            case 4: return odd ? 2 : 0;
            default: return number >= 19 ? 2 : 0;
        }
    }
}
