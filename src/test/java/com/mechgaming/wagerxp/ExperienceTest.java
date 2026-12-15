package com.mechgaming.wagerxp;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class ExperienceTest {
    @Test
    public void usesVanillaThresholdsAcrossBothFormulaChanges() {
        assertEquals(0, Experience.levelStart(0));
        assertEquals(7, Experience.levelStart(1));
        assertEquals(352, Experience.levelStart(16));
        assertEquals(394, Experience.levelStart(17));
        assertEquals(1507, Experience.levelStart(31));
        assertEquals(1628, Experience.levelStart(32));
        assertEquals(2920, Experience.levelStart(40));
    }

    @Test
    public void roundTripsPartiallyFilledBarsAndIntegerBoundaries() {
        int[] points = {0, 1, 6, 7, 14, 351, 352, 393, 394, 415, 1506, 1507, 1547,
                1627, 1628, 1703, 123456, 5000000, 2000000000, Integer.MAX_VALUE - 1, Integer.MAX_VALUE};
        for (int balance : points) {
            int level = Experience.levelFor(balance);
            assertEquals(balance, Experience.balance(level, Experience.fraction(balance, level)));
        }

        for (int level = 0; level < 21800; level++) {
            int start = (int) Experience.levelStart(level);
            assertEquals(level, Experience.levelFor(start));
            int last = (int) Experience.levelStart(level + 1) - 1;
            assertEquals(level, Experience.levelFor(last));
            assertEquals(last, Experience.balance(level, Experience.fraction(last, level)));
        }
    }

    @Test
    public void creditsOnlyRepresentablePoints() {
        assertEquals(36 * 150, Experience.credit(415, 150, 36));
        assertEquals(500, Experience.credit(Integer.MAX_VALUE - 500, Integer.MAX_VALUE, 390));
        assertEquals(0, Experience.credit(Integer.MAX_VALUE, 1, 78));
        assertEquals(0, Experience.credit(400, 200, 0));
    }
}
