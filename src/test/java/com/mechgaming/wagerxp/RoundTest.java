package com.mechgaming.wagerxp;

import java.util.HashSet;
import java.util.Set;
import mod.casinocraft.logic.card.LogicCardBlack;
import mod.casinocraft.logic.other.LogicSlotGame;
import net.minecraft.nbt.NBTTagCompound;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class RoundTest {
    @Test
    public void unattendedReelsSettleOnEveryPossibleSymbol() {
        Set<Integer> positions0 = new HashSet<>();
        Set<Integer> positions1 = new HashSet<>();
        Set<Integer> positions2 = new HashSet<>();
        for (int seed = 1; seed <= 256; seed++) {
            WagerRound round = new WagerRound(Game.SLOTS, 3, seed * 92821L);
            LogicSlotGame slots = (LogicSlotGame) round.logic;
            for (int tick = 0; tick < 1000 && slots.turnstate < 4; tick++) {
                round.tick(seat -> false);
            }
            assertEquals(4, slots.turnstate);
            assertEquals(0, slots.wheelPos[0] % 48);
            assertEquals(0, slots.wheelPos[1] % 48);
            assertEquals(0, slots.wheelPos[2] % 48);
            positions0.add(slots.wheelPos[0] / 48);
            positions1.add(slots.wheelPos[1] / 48);
            positions2.add(slots.wheelPos[2] / 48);
        }
        assertEquals(9, positions0.size());
        assertEquals(9, positions1.size());
        assertEquals(9, positions2.size());
    }

    @Test
    public void blackjackSnapshotsKeepTheDealerHoleCardPrivate() {
        int privateHands = 0;
        for (int seed = 0; seed < 50; seed++) {
            WagerRound round = new WagerRound(Game.BLACKJACK, 1, seed);
            LogicCardBlack cards = (LogicCardBlack) round.logic;
            if (cards.turnstate == 2) {
                NBTTagCompound view = round.snapshot();
                int[] dealer = view.getIntArray("cardstack2");
                assertEquals(0, dealer[3]);
                assertEquals(0, dealer[4]);
                assertEquals(1, dealer[5]);
                assertEquals(0, view.getInteger("valuedealer"));
                assertTrue(cards.cards_dealer.get(1).hidden);
                privateHands++;
            }
        }
        assertTrue(privateHands > 40);
    }
}
